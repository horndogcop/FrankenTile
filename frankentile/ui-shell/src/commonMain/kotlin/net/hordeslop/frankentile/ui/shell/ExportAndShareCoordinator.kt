// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.shell

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.ExportMetadata
import net.hordeslop.frankentile.core.model.SaveLocationMode
import net.hordeslop.frankentile.core.model.UploadFormat
import net.hordeslop.frankentile.core.model.buildExportSettingsJson
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.core.platform.EncodedImage
import net.hordeslop.frankentile.core.platform.PlatformCodecHelpers
import net.hordeslop.frankentile.core.platform.RawPixelImage

internal class ExportAndShareCoordinator(
    private val container: AppContainer,
    private val scope: CoroutineScope,
    private val state: AppController,
) {
    private suspend fun encodeOutputPayload(
        current: JobRecord,
        preview: RawPixelImage,
        settings: AppSettings,
    ): Pair<String, EncodedImage> {
        val exportCfg = settings.defaultExportConfig
        val sourceFmt = current.plan.config.uploadFormat
        val metadata = ExportMetadata(
            software = ExportMetadata.DEFAULT_SOFTWARE,
            originalFileName = current.displayOriginalFileName,
            jobTitle = current.title,
            settingsJson = buildExportSettingsJson(
                mode = current.mode,
                tileConfig = current.plan.config,
                originalFileName = current.displayOriginalFileName,
                jobTitle = current.title,
            ),
        )
        val encoded = container.imageCodec.encodeExport(preview, exportCfg, sourceFmt, metadata)
        val base = current.title.substringBeforeLast('.').ifBlank { "frankentile" }
        return "$base-upscaled.${encoded.extension}" to encoded
    }

    private fun runOutputAction(
        failurePrefix: String,
        block: suspend () -> Unit,
    ) {
        scope.launch {
            state.editorBusy = true
            state.editorError = null
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                state.editorError = "$failurePrefix: ${t.message ?: "Unknown error"}"
            } finally {
                state.editorBusy = false
            }
        }
    }

    fun exportOutput(current: JobRecord, preview: RawPixelImage, settings: AppSettings) {
        runOutputAction("Export failed") {
            val (fileName, encoded) = encodeOutputPayload(current, preview, settings)
            val supported = container.fileBridge.supportedSaveLocations
            val location = settings.saveLocationMode.takeIf { it in supported }
                ?: supported.firstOrNull()
                ?: SaveLocationMode.DOWNLOADS_SUBDIR
            container.fileBridge.saveImage(
                bytes = encoded.bytes,
                suggestedName = fileName,
                mimeType = encoded.mimeType,
                saveLocation = location,
                customDirectoryUri = settings.customSaveUri,
                createNoMedia = settings.createNoMediaFile,
                saveToPhotos = settings.iosSaveToPhotos,
            )
                .onSuccess { savedAt -> state.editorStatus = "Exported to $savedAt" }
                .onFailure { err -> state.editorError = "Export failed: ${err.message}" }
        }
    }

    fun shareOutput(current: JobRecord, preview: RawPixelImage, settings: AppSettings) {
        runOutputAction("Share failed") {
            if (!container.fileBridge.supportsShare) {
                state.editorError = "Sharing is not supported on this platform."
                return@runOutputAction
            }
            val (fileName, encoded) = encodeOutputPayload(current, preview, settings)
            container.fileBridge.shareImage(encoded.bytes, fileName, encoded.mimeType)
                .onSuccess { state.editorStatus = "Shared $fileName" }
                .onFailure { err -> state.editorError = "Share failed: ${err.message}" }
        }
    }

    fun copyOutput(preview: RawPixelImage) {
        runOutputAction("Copy failed") {
            if (!container.clipboardBridge.supportsImageWrite) {
                state.editorError = "Direct image clipboard copy is unavailable on this platform."
                return@runOutputAction
            }
            val pngBytes = container.imageCodec.encode(preview, UploadFormat.PNG, quality = 100)
            val copied = container.clipboardBridge.writeImage(pngBytes, "image/png")
            if (copied) {
                state.editorStatus = "Copied upscaled output to clipboard."
            } else {
                state.editorError = "Could not copy image to clipboard on this system."
            }
        }
    }

    fun openInput(current: JobRecord) {
        runOutputAction("Open input failed") {
            if (!container.fileBridge.supportsOpenExternal) {
                state.editorError = "Opening images externally is unavailable on this platform."
                return@runOutputAction
            }
            val bytes = container.artifactCache.getBlob(current.sourceBlobKey)
                ?: error("Source image blob not found in cache.")
            val fmt = PlatformCodecHelpers.detectUploadFormat(bytes)
            val base = current.title.substringBeforeLast('.').ifBlank { "frankentile" }
            val fileName = "$base-input.${PlatformCodecHelpers.extensionFor(fmt)}"
            val mimeType = PlatformCodecHelpers.mimeTypeFor(fmt)
            container.fileBridge.openImage(bytes, fileName, mimeType)
                .onSuccess { state.editorStatus = "Opened $fileName" }
                .onFailure { err -> state.editorError = "Open input failed: ${err.message}" }
        }
    }

    fun openOutput(current: JobRecord, preview: RawPixelImage, settings: AppSettings) {
        runOutputAction("Open output failed") {
            if (!container.fileBridge.supportsOpenExternal) {
                state.editorError = "Opening images externally is unavailable on this platform."
                return@runOutputAction
            }
            val (fileName, encoded) = encodeOutputPayload(current, preview, settings)
            container.fileBridge.openImage(encoded.bytes, fileName, encoded.mimeType)
                .onSuccess { state.editorStatus = "Opened $fileName" }
                .onFailure { err -> state.editorError = "Open output failed: ${err.message}" }
        }
    }
}
