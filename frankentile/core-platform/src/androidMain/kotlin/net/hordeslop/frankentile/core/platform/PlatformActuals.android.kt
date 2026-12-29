// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.platform

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.view.WindowManager
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import net.hordeslop.frankentile.core.model.ExportConfig
import net.hordeslop.frankentile.core.model.ImageMetadata
import net.hordeslop.frankentile.core.model.SaveLocationMode
import net.hordeslop.frankentile.core.model.UploadFormat
import net.hordeslop.frankentile.core.model.runSuspendCatching
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Holds the Android application context and a weak reference to the active Activity so
 * :core-platform actuals can stay parameterless in commonMain without leaking Activities.
 */
object AndroidPlatformContext {
    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var activityRef: WeakReference<Activity>? = null

    @Volatile
    private var safTreeLauncher: (() -> Unit)? = null

    @Volatile
    private var pendingSafCallback: ((Result<String?>) -> Unit)? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun attachActivity(activity: Activity) {
        appContext = activity.applicationContext
        activityRef = WeakReference(activity)
    }

    fun detachActivity(activity: Activity) {
        if (activityRef?.get() === activity) {
            activityRef = null
        }
    }

    fun registerSafTreePicker(launcher: () -> Unit) {
        safTreeLauncher = launcher
    }

    fun clearSafTreePicker() {
        safTreeLauncher = null
        val pending = pendingSafCallback
        pendingSafCallback = null
        pending?.invoke(Result.success(null))
    }

    fun deliverSafTreeResult(result: Result<String?>) {
        val pending = pendingSafCallback
        pendingSafCallback = null
        pending?.invoke(result)
    }

    internal suspend fun launchSafTreePicker(): String? = withContext(Dispatchers.Main) {
        val launcher = safTreeLauncher
            ?: error("Folder picker is unavailable right now. Return to the app and try again.")
        suspendCancellableCoroutine { cont ->
            pendingSafCallback?.invoke(Result.success(null))
            val callback: (Result<String?>) -> Unit = { result ->
                if (cont.isActive) {
                    result.fold(
                        onSuccess = { cont.resume(it) },
                        onFailure = { cont.resumeWithException(it) },
                    )
                }
            }
            pendingSafCallback = callback
            cont.invokeOnCancellation {
                if (pendingSafCallback === callback) {
                    pendingSafCallback = null
                }
            }
            try {
                launcher()
            } catch (t: Throwable) {
                if (pendingSafCallback === callback) {
                    pendingSafCallback = null
                }
                if (cont.isActive) {
                    cont.resumeWithException(t)
                }
            }
        }
    }

    internal fun appContextOrNull(): Context? = appContext

    internal fun requireAppContext(): Context =
        checkNotNull(appContext) { "AndroidPlatformContext.init(context) must be called in Application.onCreate()." }

    internal fun currentActivity(): Activity? = activityRef?.get()
}

private fun writeFileAtomically(target: File, bytes: ByteArray) {
    target.parentFile?.mkdirs()
    val tmp = File(target.parentFile, ".${target.name}.${System.nanoTime()}.tmp")
    try {
        FileOutputStream(tmp).use { it.write(bytes) }
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    } finally {
        if (tmp.exists()) tmp.delete()
    }
}

private class AndroidImageCodec : ImageCodec {
    override suspend fun decodeMetadata(bytes: ByteArray, fileName: String?): ImageMetadata =
        withContext(Dispatchers.IO) {
            val format = PlatformCodecHelpers.detectUploadFormat(bytes)
            val orientation = if (format == UploadFormat.JPEG) ExifOrientation.parseJpeg(bytes) else 1
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            require(opts.outWidth > 0 && opts.outHeight > 0) { "Unable to decode image metadata." }
            val swap = orientation in 5..8
            ImageMetadata(
                width = if (swap) opts.outHeight else opts.outWidth,
                height = if (swap) opts.outWidth else opts.outHeight,
                hasAlpha = format != UploadFormat.JPEG,
                sourceFormat = format,
                fileName = fileName,
            )
        }

    override suspend fun decodeRgba(bytes: ByteArray): RawPixelImage =
        withContext(Dispatchers.IO) {
            val format = PlatformCodecHelpers.detectUploadFormat(bytes)
            val orientation = if (format == UploadFormat.JPEG) ExifOrientation.parseJpeg(bytes) else 1
            val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                ?: error("Unable to decode image bytes via BitmapFactory.")
            val bitmap = if (decoded.config == Bitmap.Config.ARGB_8888) {
                decoded
            } else {
                decoded.copy(Bitmap.Config.ARGB_8888, false).also { decoded.recycle() }
            }
            val raw = try {
                bitmapToRgba(bitmap)
            } finally {
                bitmap.recycle()
            }
            ExifOrientation.apply(raw, orientation)
        }

    override suspend fun encode(image: RawPixelImage, format: UploadFormat, quality: Int): ByteArray =
        withContext(Dispatchers.IO) {
            val bitmap = rgbaToBitmap(image)
            try {
                val out = ByteArrayOutputStream()
                val compressFormat = when (format) {
                    UploadFormat.PNG -> Bitmap.CompressFormat.PNG
                    UploadFormat.JPEG -> Bitmap.CompressFormat.JPEG
                    UploadFormat.WEBP -> {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            Bitmap.CompressFormat.WEBP_LOSSY
                        } else {
                            @Suppress("DEPRECATION")
                            Bitmap.CompressFormat.WEBP
                        }
                    }
                }
                check(bitmap.compress(compressFormat, quality.coerceIn(1, 100), out)) {
                    "Bitmap.compress failed for $format."
                }
                out.toByteArray()
            } finally {
                bitmap.recycle()
            }
        }

    override suspend fun encodeExport(
        image: RawPixelImage,
        config: ExportConfig,
        sourceFormat: UploadFormat,
    ): EncodedImage {
        val target = PlatformCodecHelpers.resolveExportFormat(config, sourceFormat)
        // Fresh Bitmap compression drops EXIF/IPTC metadata automatically.
        val bytes = encode(image, target, config.quality)
        return PlatformCodecHelpers.encodedImageFor(bytes, target)
    }

    private fun bitmapToRgba(bitmap: Bitmap): RawPixelImage {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val rgba = ByteArray(w * h * 4)
        var hasAlpha = false
        for (i in pixels.indices) {
            val px = pixels[i]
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

    private fun rgbaToBitmap(image: RawPixelImage): Bitmap {
        val pixels = IntArray(image.width * image.height)
        for (i in pixels.indices) {
            val o = i * 4
            val r = image.rgba[o].toInt() and 0xFF
            val g = image.rgba[o + 1].toInt() and 0xFF
            val b = image.rgba[o + 2].toInt() and 0xFF
            val a = image.rgba[o + 3].toInt() and 0xFF
            pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(pixels, image.width, image.height, Bitmap.Config.ARGB_8888)
    }
}

private class AndroidFileBridge : FileBridge {
    override val supportsCustomDirectoryPicker: Boolean = true
    override val supportsNoMediaOption: Boolean = true
    override val supportedSaveLocations: List<SaveLocationMode> = listOf(
        SaveLocationMode.DOWNLOADS_SUBDIR,
        SaveLocationMode.PRIVATE_APP_DATA,
        SaveLocationMode.SAF_CUSTOM,
    )

    override suspend fun pickExportDirectory(): Result<String?> = runSuspendCatching {
        AndroidPlatformContext.launchSafTreePicker()
    }

    override suspend fun saveImage(
        bytes: ByteArray,
        suggestedName: String,
        mimeType: String,
    ): Result<String> = saveImage(
        bytes = bytes,
        suggestedName = suggestedName,
        mimeType = mimeType,
        saveLocation = SaveLocationMode.DOWNLOADS_SUBDIR,
        customDirectoryUri = null,
        createNoMedia = false,
    )

    override suspend fun saveImage(
        bytes: ByteArray,
        suggestedName: String,
        mimeType: String,
        saveLocation: SaveLocationMode,
    ): Result<String> = saveImage(
        bytes = bytes,
        suggestedName = suggestedName,
        mimeType = mimeType,
        saveLocation = saveLocation,
        customDirectoryUri = null,
        createNoMedia = false,
    )

    override suspend fun saveImage(
        bytes: ByteArray,
        suggestedName: String,
        mimeType: String,
        saveLocation: SaveLocationMode,
        customDirectoryUri: String?,
        createNoMedia: Boolean,
    ): Result<String> = withContext(Dispatchers.IO) {
        runSuspendCatching {
            val context = AndroidPlatformContext.requireAppContext()
            val safeName = PlatformCodecHelpers.sanitizeFileName(suggestedName)
            when (saveLocation) {
                SaveLocationMode.PRIVATE_APP_DATA -> {
                    val dir = File(context.filesDir, "exports").apply { mkdirs() }
                    val noMediaWarning = if (createNoMedia) ensureLocalNoMedia(dir) else null
                    val target = File(dir, safeName)
                    writeFileAtomically(target, bytes)
                    appendNoMediaWarning(target.absolutePath, noMediaWarning)
                }
                SaveLocationMode.SAF_CUSTOM -> {
                    val rawUri = customDirectoryUri?.trim()?.takeIf { it.isNotEmpty() }
                        ?: error("No custom folder selected. Pick a folder in Settings first.")
                    val treeUri = Uri.parse(rawUri)
                    val resolver = context.contentResolver
                    val hasWritePerm = resolver.persistedUriPermissions.any { perm ->
                        perm.uri == treeUri && perm.isWritePermission
                    }
                    check(hasWritePerm) {
                        "Permission for the selected folder was revoked or is unavailable. Please pick the folder again in Settings."
                    }
                    val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
                    val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
                    val noMediaWarning = if (createNoMedia) {
                        ensureSafNoMedia(resolver, treeUri, treeDocId, parentDocUri)
                    } else {
                        null
                    }
                    val docUri = DocumentsContract.createDocument(resolver, parentDocUri, mimeType, safeName)
                        ?: error("Could not create file in the selected folder. Please pick another folder in Settings.")
                    try {
                        resolver.openOutputStream(docUri)?.use { it.write(bytes) }
                            ?: error("Failed to open output stream for the selected folder.")
                    } catch (t: Throwable) {
                        runCatching { DocumentsContract.deleteDocument(resolver, docUri) }
                        throw t
                    }
                    appendNoMediaWarning(docUri.toString(), noMediaWarning)
                }
                SaveLocationMode.DOWNLOADS_SUBDIR -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                            put(MediaStore.Downloads.MIME_TYPE, mimeType)
                            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/FrankenTile")
                            put(MediaStore.Downloads.IS_PENDING, 1)
                        }
                        val resolver = context.contentResolver
                        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                            ?: error("MediaStore insert returned null.")
                        try {
                            resolver.openOutputStream(uri)?.use { it.write(bytes) }
                                ?: error("Failed to open MediaStore output stream.")
                            values.clear()
                            values.put(MediaStore.Downloads.IS_PENDING, 0)
                            val updatedRows = resolver.update(uri, values, null, null)
                            check(updatedRows > 0) { "Failed to finalize MediaStore pending entry." }
                        } catch (t: Throwable) {
                            runCatching { resolver.delete(uri, null, null) }
                            throw t
                        }
                        uri.toString()
                    } else {
                        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "FrankenTile")
                        dir.mkdirs()
                        val noMediaWarning = if (createNoMedia) ensureLocalNoMedia(dir) else null
                        val target = File(dir, safeName)
                        writeFileAtomically(target, bytes)
                        appendNoMediaWarning(target.absolutePath, noMediaWarning)
                    }
                }
            }
        }
    }

    private fun appendNoMediaWarning(savedAt: String, warning: String?): String =
        if (warning == null) savedAt else "$savedAt (Warning: $warning)"

    private fun ensureLocalNoMedia(dir: File): String? = try {
        val noMedia = File(dir, ".nomedia")
        if (noMedia.exists() || noMedia.createNewFile()) {
            null
        } else {
            "could not create .nomedia in this folder."
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val detail = e.message?.takeIf { it.isNotBlank() }
        if (detail != null) {
            "could not create .nomedia ($detail)."
        } else {
            "could not create .nomedia in this folder."
        }
    }

    private fun ensureSafNoMedia(
        resolver: ContentResolver,
        treeUri: Uri,
        treeDocId: String,
        parentDocUri: Uri,
    ): String? = try {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
        val exists = resolver.query(
            childrenUri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            if (nameIdx < 0) return@use false
            var found = false
            while (cursor.moveToNext()) {
                if (cursor.getString(nameIdx) == ".nomedia") {
                    found = true
                    break
                }
            }
            found
        } ?: false
        if (exists) {
            null
        } else {
            val created = DocumentsContract.createDocument(
                resolver,
                parentDocUri,
                "application/octet-stream",
                ".nomedia",
            )
            if (created == null) {
                "this folder provider did not allow creating .nomedia."
            } else {
                resolver.openOutputStream(created)?.use { }
                null
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val detail = e.message?.takeIf { it.isNotBlank() }
        if (detail != null) {
            "this folder provider did not allow creating .nomedia ($detail)."
        } else {
            "this folder provider did not allow creating .nomedia."
        }
    }

    override suspend fun shareImage(
        bytes: ByteArray,
        suggestedName: String,
        mimeType: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runSuspendCatching {
            val context = AndroidPlatformContext.requireAppContext()
            val uri = writeViewerCacheUri(context, bytes, suggestedName)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(context.contentResolver, suggestedName, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, suggestedName).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
        }
    }

    override suspend fun openImage(
        bytes: ByteArray,
        suggestedName: String,
        mimeType: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runSuspendCatching {
            val context = AndroidPlatformContext.requireAppContext()
            val uri = writeViewerCacheUri(context, bytes, suggestedName)
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(viewIntent)
        }
    }
}

private fun writeViewerCacheUri(
    context: Context,
    bytes: ByteArray,
    suggestedName: String,
): Uri {
    val viewerDir = File(context.cacheDir, "viewer").apply { mkdirs() }
    pruneViewerFiles(viewerDir, maxFiles = 6)
    val safeName = PlatformCodecHelpers.sanitizeFileName(suggestedName)
    val target = File(viewerDir, safeName)
    writeFileAtomically(target, bytes)
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        target,
    )
}

private fun pruneViewerFiles(dir: File, maxFiles: Int) {
    val existing = dir.listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() } ?: return
    val excess = (existing.size - (maxFiles - 1)).coerceAtLeast(0)
    for (i in 0 until excess) {
        existing[i].delete()
    }
}

private class AndroidClipboardBridge : ClipboardBridge {
    override suspend fun readImage(): ByteArray? = withContext(Dispatchers.IO) {
        runSuspendCatching {
            val context = AndroidPlatformContext.requireAppContext()
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return@runSuspendCatching null
            val item = cm.primaryClip?.getItemAt(0) ?: return@runSuspendCatching null
            val uri = item.uri ?: return@runSuspendCatching null
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
    }

    override suspend fun writeImage(bytes: ByteArray, mimeType: String): Boolean = withContext(Dispatchers.IO) {
        runSuspendCatching {
            val context = AndroidPlatformContext.requireAppContext()
            val ext = when (mimeType.lowercase()) {
                "image/jpeg" -> "jpg"
                "image/webp" -> "webp"
                else -> "png"
            }
            val uri = writeViewerCacheUri(context, bytes, "frankentile-clipboard.$ext")
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return@runSuspendCatching false
            val clip = ClipData.newUri(context.contentResolver, "FrankenTile Image", uri)
            cm.setPrimaryClip(clip)
            true
        }.getOrDefault(false)
    }
}

/**
 * Encrypts the AI Horde API key with an AES-256-GCM key held inside the hardware-backed
 * Android Keystore, avoiding deprecated androidx.security wrappers.
 */
private class AndroidSecureKeyStore : SecureKeyStore {
    private val prefsName = "frankentile_secure_prefs"
    private val prefKey = "ai_horde_api_key_gcm"
    private val alias = "frankentile_api_key_master"

    private fun getOrCreateMasterKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(alias, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    override suspend fun readApiKey(): String? = withContext(Dispatchers.IO) {
        val prefs = AndroidPlatformContext.requireAppContext().getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val stored = prefs.getString(prefKey, null) ?: return@withContext null
        runSuspendCatching {
            val parts = stored.split(':', limit = 2)
            if (parts.size != 2) return@runSuspendCatching null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ct = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), GCMParameterSpec(128, iv))
            cipher.doFinal(ct).toString(Charsets.UTF_8).trim().ifEmpty { null }
        }.getOrNull()
    }

    override suspend fun writeApiKey(key: String) = withContext(Dispatchers.IO) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        val ct = cipher.doFinal(key.trim().toByteArray(Charsets.UTF_8))
        val encoded = "${Base64.encodeToString(cipher.iv, Base64.NO_WRAP)}:${Base64.encodeToString(ct, Base64.NO_WRAP)}"
        AndroidPlatformContext.requireAppContext()
            .getSharedPreferences(prefsName, Context.MODE_PRIVATE)
            .edit()
            .putString(prefKey, encoded)
            .apply()
    }

    override suspend fun clearApiKey() = withContext(Dispatchers.IO) {
        AndroidPlatformContext.requireAppContext()
            .getSharedPreferences(prefsName, Context.MODE_PRIVATE)
            .edit()
            .remove(prefKey)
            .apply()
    }
}

private class AndroidBlobStorage : BlobStorage {
    private fun dir(): File = File(AndroidPlatformContext.requireAppContext().filesDir, "frankentile/blobs").apply {
        mkdirs()
    }

    private val keyIndex = BoundedBlobKeyIndex(
        readRaw = {
            val f = File(dir(), BlobKeyIndexCodec.INDEX_FILE_NAME)
            if (f.isFile) f.readText(Charsets.UTF_8) else null
        },
        writeRaw = { content ->
            writeFileAtomically(File(dir(), BlobKeyIndexCodec.INDEX_FILE_NAME), content.toByteArray(Charsets.UTF_8))
        },
    )

    private fun legacyFileIfSafe(key: String, encoded: String): File? {
        if (!BlobKeyIndexCodec.isHashedStorageKey(encoded)) return null
        val legacy = PlatformCodecHelpers.encodeLegacyHexStorageKey(key)
        return if (legacy.length <= BlobKeyIndexCodec.MAX_LEGACY_HEX_CHARS) File(dir(), legacy) else null
    }

    override suspend fun put(key: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val encoded = PlatformCodecHelpers.encodeStorageKey(key)
        writeFileAtomically(File(dir(), encoded), bytes)
        keyIndex.recordIfHashed(key, encoded)
        legacyFileIfSafe(key, encoded)?.delete()
        Unit
    }

    override suspend fun get(key: String): ByteArray? = withContext(Dispatchers.IO) {
        val encoded = PlatformCodecHelpers.encodeStorageKey(key)
        val file = File(dir(), encoded)
        if (file.isFile) return@withContext file.readBytes()
        val legacy = legacyFileIfSafe(key, encoded) ?: return@withContext null
        if (!legacy.isFile) null else legacy.readBytes()
    }

    override suspend fun sizeOf(key: String): Long? = withContext(Dispatchers.IO) {
        val encoded = PlatformCodecHelpers.encodeStorageKey(key)
        val file = File(dir(), encoded)
        if (file.isFile) return@withContext file.length()
        val legacy = legacyFileIfSafe(key, encoded) ?: return@withContext null
        if (!legacy.isFile) null else legacy.length()
    }

    override suspend fun delete(key: String) = withContext(Dispatchers.IO) {
        val encoded = PlatformCodecHelpers.encodeStorageKey(key)
        File(dir(), encoded).delete()
        legacyFileIfSafe(key, encoded)?.delete()
        keyIndex.removeIfHashed(encoded)
    }

    override suspend fun keys(prefix: String): List<String> = withContext(Dispatchers.IO) {
        val names = dir().listFiles()
            ?.asSequence()
            ?.filter { it.isFile }
            ?.map { it.name }
            ?.toList()
            .orEmpty()
        BlobKeyIndexCodec.resolveKeys(names, keyIndex.snapshot(), prefix)
    }

    override suspend fun totalBytes(): Long = withContext(Dispatchers.IO) {
        dir().listFiles()
            ?.filter { it.isFile && !BlobKeyIndexCodec.isReservedIndexFile(it.name) }
            ?.sumOf { it.length() }
            ?: 0L
    }
}

private class AndroidAtomicTextStore : AtomicTextStore {
    private fun file(name: String): File = File(
        File(AndroidPlatformContext.requireAppContext().filesDir, "frankentile/state").apply { mkdirs() },
        PlatformCodecHelpers.sanitizeFileName(name, fallback = "state.json"),
    )

    override suspend fun read(name: String): String? = withContext(Dispatchers.IO) {
        val target = file(name)
        if (!target.isFile) return@withContext null
        target.readText(Charsets.UTF_8)
    }

    override suspend fun write(name: String, content: String) = withContext(Dispatchers.IO) {
        writeFileAtomically(file(name), content.toByteArray(Charsets.UTF_8))
    }

    override suspend fun delete(name: String) = withContext(Dispatchers.IO) {
        file(name).delete()
        Unit
    }
}

private object AndroidKeepAwake : KeepAwake {
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun setEnabled(enabled: Boolean) {
        mainHandler.post {
            val window = AndroidPlatformContext.currentActivity()?.window ?: return@post
            if (enabled) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }
}

actual fun createPlatformImageCodec(): ImageCodec = AndroidImageCodec()
actual fun createPlatformFileBridge(): FileBridge = AndroidFileBridge()
actual fun createPlatformClipboardBridge(): ClipboardBridge = AndroidClipboardBridge()
actual fun createPlatformSecureKeyStore(): SecureKeyStore = AndroidSecureKeyStore()
actual fun createPlatformBlobStorage(): BlobStorage = AndroidBlobStorage()
actual fun createPlatformAtomicTextStore(): AtomicTextStore = AndroidAtomicTextStore()
actual fun createPlatformBackgroundGuard(): BackgroundGuard = AndroidBackgroundGuard
actual fun createPlatformKeepAwake(): KeepAwake = AndroidKeepAwake
actual fun createPlatformClock(): PlatformClock = object : PlatformClock {
    override fun nowEpochMillis(): Long = System.currentTimeMillis()
}
actual fun createPlatformLogger(): PlatformLogger = SimpleLogger("Android")
actual fun platformKeyStorageNote(): String? = null
actual fun platformArtifactStorageDescription(): String = "App-local storage"
