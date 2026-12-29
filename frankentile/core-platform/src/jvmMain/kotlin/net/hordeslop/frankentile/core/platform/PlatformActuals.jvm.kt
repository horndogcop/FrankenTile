// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.hordeslop.frankentile.core.model.ExportConfig
import net.hordeslop.frankentile.core.model.ImageMetadata
import net.hordeslop.frankentile.core.model.SaveLocationMode
import net.hordeslop.frankentile.core.model.UploadFormat
import net.hordeslop.frankentile.core.model.runSuspendCatching
import java.awt.Desktop
import java.awt.GraphicsEnvironment
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.atomic.AtomicBoolean
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import javax.imageio.stream.MemoryCacheImageOutputStream

private fun resolveJvmAppDir(): Path {
    val xdg = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() }
    val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
    val osName = System.getProperty("os.name").orEmpty().lowercase()
    val base = when {
        osName.contains("win") && appData != null -> Paths.get(appData, "FrankenTile")
        xdg != null -> Paths.get(xdg, "frankentile")
        else -> Paths.get(System.getProperty("user.home", "."), ".frankentile")
    }
    Files.createDirectories(base)
    return base
}

private fun writeBytesAtomically(target: Path, bytes: ByteArray) {
    val parent = target.parent ?: resolveJvmAppDir()
    Files.createDirectories(parent)
    val tmp = Files.createTempFile(parent, ".ft-", ".tmp")
    try {
        Files.write(tmp, bytes)
        try {
            Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
        }
    } finally {
        Files.deleteIfExists(tmp)
    }
}

private fun applyOwnerOnlyPermissions(path: Path) {
    try {
        Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"))
    } catch (_: UnsupportedOperationException) {
        // Non-POSIX filesystem (e.g. Windows).
    }
}

internal class JvmImageCodec : ImageCodec {
    override suspend fun decodeMetadata(bytes: ByteArray, fileName: String?): ImageMetadata =
        withContext(Dispatchers.IO) {
            val format = PlatformCodecHelpers.detectUploadFormat(bytes)
            val orientation = if (format == UploadFormat.JPEG) ExifOrientation.parseJpeg(bytes) else 1
            val buffered = readBufferedImage(bytes)
            val swap = orientation in 5..8
            ImageMetadata(
                width = if (swap) buffered.height else buffered.width,
                height = if (swap) buffered.width else buffered.height,
                hasAlpha = buffered.colorModel.hasAlpha(),
                sourceFormat = format,
                fileName = fileName,
            )
        }

    override suspend fun decodeRgba(bytes: ByteArray): RawPixelImage =
        withContext(Dispatchers.IO) {
            val format = PlatformCodecHelpers.detectUploadFormat(bytes)
            val orientation = if (format == UploadFormat.JPEG) ExifOrientation.parseJpeg(bytes) else 1
            val raw = bufferedToRgba(readBufferedImage(bytes))
            ExifOrientation.apply(raw, orientation)
        }

    override suspend fun encode(image: RawPixelImage, format: UploadFormat, quality: Int): ByteArray =
        withContext(Dispatchers.IO) {
            val safeQuality = quality.coerceIn(1, 100)
            val buffered = rgbaToBuffered(image, flattenForJpeg = format == UploadFormat.JPEG)
            val out = ByteArrayOutputStream()
            when (format) {
                UploadFormat.JPEG -> {
                    val writer = ImageIO.getImageWritersByFormatName("jpeg").asSequence().firstOrNull()
                        ?: error("No JPEG ImageIO writer available.")
                    try {
                        val param = writer.defaultWriteParam.apply {
                            if (canWriteCompressed()) {
                                compressionMode = ImageWriteParam.MODE_EXPLICIT
                                compressionQuality = safeQuality / 100f
                            }
                        }
                        MemoryCacheImageOutputStream(out).use { ios ->
                            writer.output = ios
                            writer.write(null, IIOImage(buffered, null, null), param)
                        }
                    } finally {
                        writer.dispose()
                    }
                }
                UploadFormat.WEBP -> {
                    val webpWriter = ImageIO.getImageWritersByFormatName("webp").asSequence().firstOrNull()
                    if (webpWriter != null) {
                        try {
                            val param = webpWriter.defaultWriteParam.apply {
                                if (canWriteCompressed()) {
                                    compressionMode = ImageWriteParam.MODE_EXPLICIT
                                    compressionQuality = safeQuality / 100f
                                }
                            }
                            MemoryCacheImageOutputStream(out).use { ios ->
                                webpWriter.output = ios
                                webpWriter.write(null, IIOImage(buffered, null, null), param)
                            }
                        } finally {
                            webpWriter.dispose()
                        }
                    } else {
                        // Standard JDK ImageIO lacks a built-in WebP writer; fall back losslessly to PNG.
                        ImageIO.write(buffered, "png", out)
                    }
                }
                UploadFormat.PNG -> ImageIO.write(buffered, "png", out)
            }
            out.toByteArray()
        }

    override suspend fun encodeExport(
        image: RawPixelImage,
        config: ExportConfig,
        sourceFormat: UploadFormat,
    ): EncodedImage {
        val target = PlatformCodecHelpers.resolveExportFormat(config, sourceFormat)
        // Fresh BufferedImage encoding omits EXIF/IPTC metadata automatically.
        val bytes = encode(image, target, config.quality)
        return PlatformCodecHelpers.encodedImageFor(bytes, target)
    }

    private fun readBufferedImage(bytes: ByteArray): BufferedImage =
        ByteArrayInputStream(bytes).use { stream ->
            ImageIO.read(stream) ?: error("Unable to decode image bytes via ImageIO.")
        }

    private fun bufferedToRgba(source: BufferedImage): RawPixelImage {
        val w = source.width
        val h = source.height
        val argb = IntArray(w * h)
        source.getRGB(0, 0, w, h, argb, 0, w)
        val rgba = ByteArray(w * h * 4)
        var hasAlpha = false
        for (i in argb.indices) {
            val px = argb[i]
            val a = (px ushr 24) and 0xFF
            if (a < 255) hasAlpha = true
            val o = i * 4
            rgba[o] = ((px ushr 16) and 0xFF).toByte()
            rgba[o + 1] = ((px ushr 8) and 0xFF).toByte()
            rgba[o + 2] = (px and 0xFF).toByte()
            rgba[o + 3] = a.toByte()
        }
        return RawPixelImage(width = w, height = h, rgba = rgba, hasAlpha = hasAlpha)
    }

    private fun rgbaToBuffered(image: RawPixelImage, flattenForJpeg: Boolean): BufferedImage {
        val w = image.width
        val h = image.height
        val type = if (flattenForJpeg) BufferedImage.TYPE_INT_RGB else BufferedImage.TYPE_INT_ARGB
        val out = BufferedImage(w, h, type)
        val pixels = IntArray(w * h)
        for (i in pixels.indices) {
            val o = i * 4
            val r = image.rgba[o].toInt() and 0xFF
            val g = image.rgba[o + 1].toInt() and 0xFF
            val b = image.rgba[o + 2].toInt() and 0xFF
            val a = image.rgba[o + 3].toInt() and 0xFF
            pixels[i] = if (flattenForJpeg && a < 255) {
                val alpha = a / 255f
                val rr = (r * alpha + 255f * (1f - alpha)).toInt().coerceIn(0, 255)
                val gg = (g * alpha + 255f * (1f - alpha)).toInt().coerceIn(0, 255)
                val bb = (b * alpha + 255f * (1f - alpha)).toInt().coerceIn(0, 255)
                (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
            } else {
                (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        out.setRGB(0, 0, w, h, pixels, 0, w)
        return out
    }
}

internal class JvmFileBridge(
    private val privateDirProvider: () -> Path = {
        resolveJvmAppDir().resolve("exports")
    },
    private val exportDirProvider: () -> Path = {
        val home = System.getProperty("user.home", ".")
        Paths.get(home, "Downloads", "FrankenTile")
    },
) : FileBridge {
    override suspend fun saveImage(
        bytes: ByteArray,
        suggestedName: String,
        mimeType: String,
    ): Result<String> = saveImage(bytes, suggestedName, mimeType, SaveLocationMode.DOWNLOADS_SUBDIR)

    override suspend fun saveImage(
        bytes: ByteArray,
        suggestedName: String,
        mimeType: String,
        saveLocation: SaveLocationMode,
    ): Result<String> = withContext(Dispatchers.IO) {
        runSuspendCatching {
            val dir = when (saveLocation) {
                SaveLocationMode.DOWNLOADS_SUBDIR -> exportDirProvider()
                SaveLocationMode.PRIVATE_APP_DATA -> privateDirProvider()
                SaveLocationMode.SAF_CUSTOM -> throw UnsupportedOperationException(
                    "Custom SAF folders are only available on Android.",
                )
            }
            Files.createDirectories(dir)
            val safeName = PlatformCodecHelpers.sanitizeFileName(suggestedName)
            var candidate = dir.resolve(safeName)
            if (Files.exists(candidate)) {
                val dot = safeName.lastIndexOf('.')
                val stem = if (dot > 0) safeName.substring(0, dot) else safeName
                val ext = if (dot > 0) safeName.substring(dot) else ""
                var idx = 1
                while (Files.exists(candidate)) {
                    candidate = dir.resolve("${stem}_$idx$ext")
                    idx++
                }
            }
            writeBytesAtomically(candidate, bytes)
            candidate.toAbsolutePath().toString()
        }
    }

    override suspend fun shareImage(
        bytes: ByteArray,
        suggestedName: String,
        mimeType: String,
    ): Result<Unit> = saveImage(bytes, suggestedName, mimeType).map { }

    override suspend fun openImage(
        bytes: ByteArray,
        suggestedName: String,
        mimeType: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runSuspendCatching {
            if (GraphicsEnvironment.isHeadless() ||
                !Desktop.isDesktopSupported() ||
                !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)
            ) {
                throw UnsupportedOperationException("Opening images externally is not supported in this desktop environment.")
            }
            val viewerDir = resolveJvmAppDir().resolve("viewer")
            Files.createDirectories(viewerDir)
            pruneJvmViewerFiles(viewerDir, maxFiles = 6)
            val safeName = PlatformCodecHelpers.sanitizeFileName(suggestedName)
            val target = viewerDir.resolve(safeName)
            writeBytesAtomically(target, bytes)
            Desktop.getDesktop().open(target.toFile())
        }
    }

    private fun pruneJvmViewerFiles(dir: Path, maxFiles: Int) {
        val existing = Files.list(dir).use { stream ->
            stream.filter { Files.isRegularFile(it) }
                .toList()
                .sortedBy { runCatching { Files.getLastModifiedTime(it).toMillis() }.getOrDefault(0L) }
        }
        val excess = (existing.size - (maxFiles - 1)).coerceAtLeast(0)
        for (i in 0 until excess) {
            runCatching { Files.deleteIfExists(existing[i]) }
        }
    }
}

internal class JvmClipboardBridge : ClipboardBridge {
    override suspend fun readImage(): ByteArray? = withContext(Dispatchers.IO) {
        if (GraphicsEnvironment.isHeadless()) return@withContext null
        runSuspendCatching {
            val clipboard = Toolkit.getDefaultToolkit().systemClipboard
            if (!clipboard.isDataFlavorAvailable(DataFlavor.imageFlavor)) return@runSuspendCatching null
            val awtImage = clipboard.getData(DataFlavor.imageFlavor) as? java.awt.Image
                ?: return@runSuspendCatching null
            val w = awtImage.getWidth(null)
            val h = awtImage.getHeight(null)
            if (w <= 0 || h <= 0) return@runSuspendCatching null
            val buffered = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
            val g = buffered.createGraphics()
            try {
                g.drawImage(awtImage, 0, 0, null)
            } finally {
                g.dispose()
            }
            ByteArrayOutputStream().use { out ->
                ImageIO.write(buffered, "png", out)
                out.toByteArray()
            }
        }.getOrNull()
    }

    override suspend fun writeImage(bytes: ByteArray, mimeType: String): Boolean = withContext(Dispatchers.IO) {
        if (GraphicsEnvironment.isHeadless()) return@withContext false
        runSuspendCatching {
            val buffered = ByteArrayInputStream(bytes).use { ImageIO.read(it) }
                ?: return@runSuspendCatching false
            val transferable = object : Transferable {
                override fun getTransferDataFlavors(): Array<DataFlavor> = arrayOf(DataFlavor.imageFlavor)
                override fun isDataFlavorSupported(flavor: DataFlavor): Boolean = flavor == DataFlavor.imageFlavor
                override fun getTransferData(flavor: DataFlavor): Any {
                    if (!isDataFlavorSupported(flavor)) throw UnsupportedFlavorException(flavor)
                    return buffered
                }
            }
            Toolkit.getDefaultToolkit().systemClipboard.setContents(transferable, null)
            true
        }.getOrDefault(false)
    }
}

internal class JvmSecureKeyStore(
    private val keyFile: Path = resolveJvmAppDir().resolve("api.key"),
    private val credentialBackend: WindowsCredentialBackend? = defaultWindowsCredentialBackend,
    private val onFallbackStateChanged: ((Boolean) -> Unit)? = null,
) : SecureKeyStore {
    private val mutex = Mutex()

    private fun readLegacyFile(): String? {
        if (!Files.exists(keyFile)) return null
        return runCatching { Files.readString(keyFile, Charsets.UTF_8).trim().ifEmpty { null } }.getOrNull()
    }

    private fun deleteLegacyFileSafely() {
        runCatching { Files.deleteIfExists(keyFile) }
    }

    override suspend fun readApiKey(): String? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val backend = credentialBackend ?: return@withContext readLegacyFile()
            when (val result = backend.read()) {
                is CredentialReadResult.Found -> {
                    onFallbackStateChanged?.invoke(false)
                    val trimmed = result.secret.trim().ifEmpty { null }
                    if (trimmed != null && readLegacyFile() == trimmed) {
                        deleteLegacyFileSafely()
                    }
                    trimmed
                }
                CredentialReadResult.NotFound -> {
                    val legacy = readLegacyFile() ?: return@withContext null
                    if (backend.write(legacy)) {
                        onFallbackStateChanged?.invoke(false)
                        deleteLegacyFileSafely()
                    } else {
                        onFallbackStateChanged?.invoke(true)
                    }
                    legacy
                }
                CredentialReadResult.Unavailable -> {
                    onFallbackStateChanged?.invoke(true)
                    readLegacyFile()
                }
            }
        }
    }

    override suspend fun writeApiKey(key: String) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val trimmed = key.trim()
            if (trimmed.isEmpty()) {
                val clearedNative = credentialBackend?.let { backend ->
                    runCatching { backend.delete() }.getOrDefault(false)
                } ?: true
                deleteLegacyFileSafely()
                if (clearedNative) onFallbackStateChanged?.invoke(false)
                return@withContext
            }
            val backend = credentialBackend
            if (backend != null) {
                if (backend.write(trimmed)) {
                    onFallbackStateChanged?.invoke(false)
                    deleteLegacyFileSafely()
                    return@withContext
                }
                onFallbackStateChanged?.invoke(true)
            }
            writeBytesAtomically(keyFile, trimmed.toByteArray(Charsets.UTF_8))
            applyOwnerOnlyPermissions(keyFile)
        }
    }

    override suspend fun clearApiKey() = mutex.withLock {
        withContext(Dispatchers.IO) {
            credentialBackend?.let { backend -> runCatching { backend.delete() } }
            Files.deleteIfExists(keyFile)
            Unit
        }
    }
}

internal class JvmBlobStorage(
    private val rootDir: Path = resolveJvmAppDir().resolve("blobs"),
) : BlobStorage {
    private val indexFile: Path = rootDir.resolve(BlobKeyIndexCodec.INDEX_FILE_NAME)
    private val keyIndex = BoundedBlobKeyIndex(
        readRaw = { if (Files.isRegularFile(indexFile)) Files.readString(indexFile, Charsets.UTF_8) else null },
        writeRaw = { content -> writeBytesAtomically(indexFile, content.toByteArray(Charsets.UTF_8)) },
    )

    init {
        Files.createDirectories(rootDir)
    }

    private fun legacyTargetIfSafe(key: String, encoded: String): Path? {
        if (!BlobKeyIndexCodec.isHashedStorageKey(encoded)) return null
        val legacy = PlatformCodecHelpers.encodeLegacyHexStorageKey(key)
        return if (legacy.length <= BlobKeyIndexCodec.MAX_LEGACY_HEX_CHARS) rootDir.resolve(legacy) else null
    }

    override suspend fun put(key: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val encoded = PlatformCodecHelpers.encodeStorageKey(key)
        val target = rootDir.resolve(encoded)
        writeBytesAtomically(target, bytes)
        keyIndex.recordIfHashed(key, encoded)
        legacyTargetIfSafe(key, encoded)?.let { Files.deleteIfExists(it) }
        Unit
    }

    override suspend fun get(key: String): ByteArray? = withContext(Dispatchers.IO) {
        val encoded = PlatformCodecHelpers.encodeStorageKey(key)
        val target = rootDir.resolve(encoded)
        if (Files.isRegularFile(target)) return@withContext Files.readAllBytes(target)
        val legacy = legacyTargetIfSafe(key, encoded) ?: return@withContext null
        if (!Files.isRegularFile(legacy)) null else Files.readAllBytes(legacy)
    }

    override suspend fun sizeOf(key: String): Long? = withContext(Dispatchers.IO) {
        val encoded = PlatformCodecHelpers.encodeStorageKey(key)
        val target = rootDir.resolve(encoded)
        if (Files.isRegularFile(target)) return@withContext Files.size(target)
        val legacy = legacyTargetIfSafe(key, encoded) ?: return@withContext null
        if (!Files.isRegularFile(legacy)) null else Files.size(legacy)
    }

    override suspend fun delete(key: String) = withContext(Dispatchers.IO) {
        val encoded = PlatformCodecHelpers.encodeStorageKey(key)
        Files.deleteIfExists(rootDir.resolve(encoded))
        legacyTargetIfSafe(key, encoded)?.let { Files.deleteIfExists(it) }
        keyIndex.removeIfHashed(encoded)
    }

    override suspend fun keys(prefix: String): List<String> = withContext(Dispatchers.IO) {
        if (!Files.isDirectory(rootDir)) return@withContext emptyList()
        val names = Files.list(rootDir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) }
                .map { it.fileName.toString() }
                .toList()
        }
        BlobKeyIndexCodec.resolveKeys(names, keyIndex.snapshot(), prefix)
    }

    override suspend fun totalBytes(): Long = withContext(Dispatchers.IO) {
        if (!Files.isDirectory(rootDir)) return@withContext 0L
        Files.list(rootDir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) && !BlobKeyIndexCodec.isReservedIndexFile(it.fileName.toString()) }
                .mapToLong { Files.size(it) }
                .sum()
        }
    }
}

internal class JvmAtomicTextStore(
    private val rootDir: Path = resolveJvmAppDir().resolve("state"),
) : AtomicTextStore {
    init {
        Files.createDirectories(rootDir)
    }

    private fun resolve(name: String): Path =
        rootDir.resolve(PlatformCodecHelpers.sanitizeFileName(name, fallback = "state.json"))

    override suspend fun read(name: String): String? = withContext(Dispatchers.IO) {
        val target = resolve(name)
        if (!Files.isRegularFile(target)) return@withContext null
        Files.readString(target, Charsets.UTF_8)
    }

    override suspend fun write(name: String, content: String) = withContext(Dispatchers.IO) {
        writeBytesAtomically(resolve(name), content.toByteArray(Charsets.UTF_8))
    }

    override suspend fun delete(name: String) = withContext(Dispatchers.IO) {
        Files.deleteIfExists(resolve(name))
        Unit
    }
}

actual fun createPlatformImageCodec(): ImageCodec = JvmImageCodec()
actual fun createPlatformFileBridge(): FileBridge = JvmFileBridge()
actual fun createPlatformClipboardBridge(): ClipboardBridge = JvmClipboardBridge()
private val defaultWindowsCredentialBackend: WindowsCredentialBackend? by lazy {
    if (isWindowsOs()) JnaWindowsCredentialBackend() else null
}
private val windowsCredentialFallbackActive = AtomicBoolean(false)

actual fun createPlatformSecureKeyStore(): SecureKeyStore = JvmSecureKeyStore(
    credentialBackend = defaultWindowsCredentialBackend,
    onFallbackStateChanged = { windowsCredentialFallbackActive.set(it) },
)
actual fun createPlatformBlobStorage(): BlobStorage = JvmBlobStorage()
actual fun createPlatformAtomicTextStore(): AtomicTextStore = JvmAtomicTextStore()
actual fun createPlatformBackgroundGuard(): BackgroundGuard = NoOpBackgroundGuard
actual fun createPlatformKeepAwake(): KeepAwake = NoOpKeepAwake
actual fun createPlatformClock(): PlatformClock = object : PlatformClock {
    override fun nowEpochMillis(): Long = System.currentTimeMillis()
}
actual fun createPlatformLogger(): PlatformLogger = SimpleLogger("JVM")
actual fun platformKeyStorageNote(): String? = resolveJvmKeyStorageNote(
    isWindows = isWindowsOs(),
    windowsStoreAvailable = defaultWindowsCredentialBackend?.isAvailable == true &&
        !windowsCredentialFallbackActive.get(),
)
actual fun platformArtifactStorageDescription(): String = "Local application data directory"
