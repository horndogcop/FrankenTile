// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.platform

import net.hordeslop.frankentile.core.model.ExportConfig
import net.hordeslop.frankentile.core.model.ExportMetadata
import net.hordeslop.frankentile.core.model.ImageMetadata
import net.hordeslop.frankentile.core.model.SaveLocationMode
import net.hordeslop.frankentile.core.model.UploadFormat

data class RawPixelImage(
    val width: Int,
    val height: Int,
    val rgba: ByteArray,
    val hasAlpha: Boolean,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RawPixelImage) return false
        return width == other.width && height == other.height && hasAlpha == other.hasAlpha && rgba.contentEquals(other.rgba)
    }

    override fun hashCode(): Int {
        var result = width
        result = 31 * result + height
        result = 31 * result + hasAlpha.hashCode()
        result = 31 * result + rgba.contentHashCode()
        return result
    }
}

data class EncodedImage(
    val bytes: ByteArray,
    val format: UploadFormat,
    val mimeType: String,
    val extension: String,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EncodedImage) return false
        return format == other.format &&
            mimeType == other.mimeType &&
            extension == other.extension &&
            bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = bytes.contentHashCode()
        result = 31 * result + format.hashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + extension.hashCode()
        return result
    }
}

/**
 * Native codec bridge. EXIF orientation normalization executes solely inside platform actuals
 * before returning pixel buffers to :core-imaging.
 */
interface ImageCodec {
    suspend fun decodeMetadata(bytes: ByteArray, fileName: String? = null): ImageMetadata
    suspend fun decodeRgba(bytes: ByteArray): RawPixelImage
    suspend fun encode(image: RawPixelImage, format: UploadFormat, quality: Int): ByteArray
    suspend fun encodeExport(image: RawPixelImage, config: ExportConfig, sourceFormat: UploadFormat): EncodedImage
    suspend fun encodeExport(
        image: RawPixelImage,
        config: ExportConfig,
        sourceFormat: UploadFormat,
        metadata: ExportMetadata?,
    ): EncodedImage {
        val encoded = encodeExport(image, config, sourceFormat)
        if (metadata == null) return encoded
        return encoded.copy(
            bytes = ExportMetadataEmbedder.embed(encoded.bytes, encoded.format, metadata),
        )
    }
}

interface FileBridge {
    val supportsShare: Boolean get() = true
    val supportsOpenExternal: Boolean get() = true
    val supportsCustomDirectoryPicker: Boolean get() = false
    val supportsNoMediaOption: Boolean get() = false
    val supportsPhotosLibraryExport: Boolean get() = false
    val supportedSaveLocations: List<SaveLocationMode>
        get() = listOf(SaveLocationMode.DOWNLOADS_SUBDIR, SaveLocationMode.PRIVATE_APP_DATA)

    suspend fun pickExportDirectory(): Result<String?> = Result.success(null)

    suspend fun saveImage(bytes: ByteArray, suggestedName: String, mimeType: String): Result<String>
    suspend fun saveImage(
        bytes: ByteArray,
        suggestedName: String,
        mimeType: String,
        saveLocation: SaveLocationMode,
    ): Result<String> = saveImage(bytes, suggestedName, mimeType)

    suspend fun saveImage(
        bytes: ByteArray,
        suggestedName: String,
        mimeType: String,
        saveLocation: SaveLocationMode,
        customDirectoryUri: String?,
        createNoMedia: Boolean,
    ): Result<String> = saveImage(bytes, suggestedName, mimeType, saveLocation)

    suspend fun saveImage(
        bytes: ByteArray,
        suggestedName: String,
        mimeType: String,
        saveLocation: SaveLocationMode,
        customDirectoryUri: String?,
        createNoMedia: Boolean,
        saveToPhotos: Boolean,
    ): Result<String> = saveImage(
        bytes = bytes,
        suggestedName = suggestedName,
        mimeType = mimeType,
        saveLocation = saveLocation,
        customDirectoryUri = customDirectoryUri,
        createNoMedia = createNoMedia,
    )

    suspend fun shareImage(bytes: ByteArray, suggestedName: String, mimeType: String): Result<Unit>
    suspend fun openImage(bytes: ByteArray, suggestedName: String, mimeType: String): Result<Unit>
}

interface ClipboardBridge {
    val supportsImageWrite: Boolean get() = true
    suspend fun readImage(): ByteArray?
    suspend fun writeImage(bytes: ByteArray, mimeType: String): Boolean
}

interface SecureKeyStore {
    suspend fun readApiKey(): String?
    suspend fun writeApiKey(key: String)
    suspend fun clearApiKey()
}

interface BlobStorage {
    suspend fun put(key: String, bytes: ByteArray)
    suspend fun get(key: String): ByteArray?
    suspend fun sizeOf(key: String): Long?
    suspend fun delete(key: String)
    suspend fun keys(prefix: String = ""): List<String>
    suspend fun totalBytes(): Long
}

interface AtomicTextStore {
    suspend fun read(name: String): String?
    suspend fun write(name: String, content: String)
    suspend fun delete(name: String)
}

interface BackgroundGuard {
    fun beginActiveJob(jobTitle: String, progressFraction: Float)
    fun updateProgress(progressFraction: Float, subtitle: String)
    fun endActiveJob()
}

interface KeepAwake {
    fun setEnabled(enabled: Boolean)
}

interface PlatformClock {
    fun nowEpochMillis(): Long
    fun nowEpochSeconds(): Long = nowEpochMillis() / 1_000L
}

interface PlatformLogger {
    fun debug(tag: String, message: String)
    fun warn(tag: String, message: String)
    fun error(tag: String, message: String, throwable: Throwable? = null)
}

expect fun createPlatformImageCodec(): ImageCodec
expect fun createPlatformFileBridge(): FileBridge
expect fun createPlatformClipboardBridge(): ClipboardBridge
expect fun createPlatformSecureKeyStore(): SecureKeyStore
expect fun createPlatformBlobStorage(): BlobStorage
expect fun createPlatformAtomicTextStore(): AtomicTextStore
expect fun createPlatformBackgroundGuard(): BackgroundGuard
expect fun createPlatformKeepAwake(): KeepAwake
expect fun createPlatformClock(): PlatformClock
expect fun createPlatformLogger(): PlatformLogger
/** Optional platform caveat displayed next to API key inputs (e.g. unencrypted browser localStorage). */
expect fun platformKeyStorageNote(): String?
/** Human-readable description of the local artifact cache storage backend for this platform. */
expect fun platformArtifactStorageDescription(): String
