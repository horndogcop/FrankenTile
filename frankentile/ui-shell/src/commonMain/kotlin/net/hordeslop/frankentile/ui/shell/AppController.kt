// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import net.hordeslop.frankentile.core.horde.HordeCallException
import net.hordeslop.frankentile.core.horde.HordeModelCompatibility
import net.hordeslop.frankentile.core.imaging.LocalResampler
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.DryRunEstimate
import net.hordeslop.frankentile.core.model.ExportMetadata
import net.hordeslop.frankentile.core.model.HordeModelInfo
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.LocalResizeFilter
import net.hordeslop.frankentile.core.model.PreUpscaleConfig
import net.hordeslop.frankentile.core.model.SaveLocationMode
import net.hordeslop.frankentile.core.model.TileConfig
import net.hordeslop.frankentile.core.model.TileId
import net.hordeslop.frankentile.core.model.TileOverride
import net.hordeslop.frankentile.core.model.TileStatus
import net.hordeslop.frankentile.core.model.UploadFormat
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.UserQuota
import net.hordeslop.frankentile.core.model.buildExportSettingsJson
import net.hordeslop.frankentile.core.model.runSuspendCatching
import net.hordeslop.frankentile.core.orchestrator.DefaultJobOrchestrator
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.core.persistence.TileCheckpoint
import net.hordeslop.frankentile.core.platform.EncodedImage
import net.hordeslop.frankentile.core.platform.PlatformCodecHelpers
import net.hordeslop.frankentile.core.platform.RawPixelImage
import net.hordeslop.frankentile.ui.design.formatBytes
import net.hordeslop.frankentile.ui.design.formatDecimal
import net.hordeslop.frankentile.ui.design.formatFrankenTileError
import kotlin.math.max
import kotlin.math.roundToInt

private const val HISTORY_THUMB_MAX_SIDE = 192

/**
 * State holder coordinating Editor, History, and Settings actions outside the composable body.
 */
internal class AppController(
    private val container: AppContainer,
    private val scope: CoroutineScope,
) {
    var destination by mutableStateOf(FrankenTileDestination.EDITOR)
    var activeJobId by mutableStateOf<JobId?>(null)
    var outputReloadTick by mutableIntStateOf(0)
    var loadedSourceJobId by mutableStateOf<JobId?>(null)

    var sourcePreview by mutableStateOf<RawPixelImage?>(null)
    var outputPreview by mutableStateOf<RawPixelImage?>(null)
    var availableModels by mutableStateOf<List<HordeModelInfo>>(emptyList())
    var isLoadingModels by mutableStateOf(false)
    var dryRunEstimate by mutableStateOf<DryRunEstimate?>(null)

    var editorBusy by mutableStateOf(false)
    var editorStatus by mutableStateOf<String?>(null)
    var editorError by mutableStateOf<String?>(null)

    var historyQuota by mutableStateOf<UserQuota?>(null)
    var historyRefreshing by mutableStateOf(false)
    var historyStatus by mutableStateOf<String?>(null)
    var historyError by mutableStateOf<String?>(null)

    var storedApiKey by mutableStateOf("")
    var hasStoredApiKey by mutableStateOf(false)
    var settingsQuota by mutableStateOf<UserQuota?>(null)
    var cacheBytes by mutableLongStateOf(0L)
    var settingsVerifying by mutableStateOf(false)
    var apiKeyStatus by mutableStateOf<String?>(null)
    var apiKeyError by mutableStateOf<String?>(null)
    var showApiKeyDialog by mutableStateOf(false)
    var settingsStatus by mutableStateOf<String?>(null)
    var settingsError by mutableStateOf<String?>(null)

    private var nextSeq = 1L

    private fun readableError(t: Throwable): String {
        val hordeErr = (t as? HordeCallException)?.error
        return if (hordeErr != null) formatFrankenTileError(hordeErr) else (t.message ?: "Unexpected error.")
    }

    private fun launchJobAction(
        statusLabel: String,
        jobId: JobId? = null,
        action: suspend () -> Unit,
    ) {
        scope.launch {
            editorError = null
            editorStatus = statusLabel
            try {
                action()
                outputReloadTick++
                if (jobId != null) {
                    refreshThumbnailFromOutput(jobId)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                editorError = readableError(t)
            } finally {
                editorStatus = null
                refreshCacheBytes()
            }
        }
    }

    private fun downscaleForThumbnail(image: RawPixelImage): RawPixelImage {
        if (image.width <= 0 || image.height <= 0) return image
        val longest = max(image.width, image.height)
        if (longest <= HISTORY_THUMB_MAX_SIDE) return image
        val factor = HISTORY_THUMB_MAX_SIDE.toDouble() / longest.toDouble()
        val w = (image.width * factor).roundToInt().coerceAtLeast(1)
        val h = (image.height * factor).roundToInt().coerceAtLeast(1)
        return LocalResampler.resize(image, w, h, LocalResizeFilter.BILINEAR)
    }

    private suspend fun generateAndStoreThumbnail(
        jobId: JobId,
        image: RawPixelImage,
        suffix: String = "src",
    ): String? = runSuspendCatching {
        if (image.width <= 0 || image.height <= 0) return@runSuspendCatching null
        val thumb = downscaleForThumbnail(image)
        val bytes = container.imageCodec.encode(thumb, UploadFormat.PNG, quality = 90)
        val key = "job/${jobId.value}/thumb-$suffix.bin"
        container.artifactCache.putBlob(key, bytes)
        key
    }.getOrNull()

    suspend fun loadHistoryThumbnail(job: JobRecord): RawPixelImage? {
        val thumbKey = job.thumbnailBlobKey
        if (thumbKey != null) {
            val cached = runSuspendCatching {
                container.artifactCache.getBlob(thumbKey)?.let { container.imageCodec.decodeRgba(it) }
            }.getOrNull()
            if (cached != null) return cached
        }
        val fallbackBytes = runSuspendCatching {
            container.artifactCache.getBlob(DefaultJobOrchestrator.jobOutputBlobKey(job.id))
                ?: container.artifactCache.getBlob(job.sourceBlobKey)
        }.getOrNull() ?: return null
        return runSuspendCatching {
            val decoded = container.imageCodec.decodeRgba(fallbackBytes)
            downscaleForThumbnail(decoded)
        }.getOrNull()
    }

    private suspend fun refreshThumbnailFromOutput(jobId: JobId) {
        runSuspendCatching {
            val outKey = DefaultJobOrchestrator.jobOutputBlobKey(jobId)
            val outBytes = container.artifactCache.getBlob(outKey) ?: return@runSuspendCatching
            val decoded = container.imageCodec.decodeRgba(outBytes)
            val newKey = generateAndStoreThumbnail(
                jobId = jobId,
                image = decoded,
                suffix = "out-${container.clock.nowEpochMillis()}",
            ) ?: return@runSuspendCatching
            val latest = container.jobRepository.getById(jobId) ?: return@runSuspendCatching
            val previousKey = latest.thumbnailBlobKey
            container.jobRepository.upsert(
                latest.copy(
                    thumbnailBlobKey = newKey,
                    updatedAtEpochMs = container.clock.nowEpochMillis(),
                ),
            )
            if (previousKey != null && previousKey != newKey) {
                container.artifactCache.deleteBlob(previousKey)
            }
        }
    }

    suspend fun initialize() {
        val loadedKey = container.secureKeyStore.readApiKey().orEmpty()
        storedApiKey = loadedKey
        hasStoredApiKey = loadedKey.isNotBlank()
        cacheBytes = container.artifactCache.totalBytes()
        if (loadedKey.isNotBlank()) {
            markApiKeyInteracted()
            validateAndSaveApiKey(loadedKey, saveIfValid = false)
        }
    }

    private suspend fun markApiKeyInteracted() {
        container.settingsStore.update { current ->
            if (current.hasInteractedWithApiKey) current else current.copy(hasInteractedWithApiKey = true)
        }
    }

    suspend fun refreshCacheBytes() {
        cacheBytes = runSuspendCatching {
            container.artifactCache.totalBytes()
        }.getOrDefault(0L)
    }

    private suspend fun effectiveApiKey(overrideDraft: String? = null): String {
        val candidate = overrideDraft?.trim()?.takeIf { it.isNotEmpty() }
            ?: container.secureKeyStore.readApiKey()?.trim()?.takeIf { it.isNotEmpty() }
        return candidate ?: AppSettings.ANONYMOUS_API_KEY
    }

    suspend fun validateAndSaveApiKey(rawKey: String, saveIfValid: Boolean = true) {
        if (settingsVerifying) return
        settingsVerifying = true
        settingsError = null
        settingsStatus = null
        apiKeyError = null
        apiKeyStatus = null
        val trimmed = rawKey.trim()
        val lookupKey = trimmed.ifEmpty { AppSettings.ANONYMOUS_API_KEY }
        try {
            if (saveIfValid) {
                markApiKeyInteracted()
            }
            container.hordeClient.findUser(apiKey = lookupKey)
                .onSuccess { quota ->
                    settingsQuota = quota
                    historyQuota = quota
                    if (saveIfValid) {
                        try {
                            if (trimmed.isEmpty()) {
                                container.secureKeyStore.clearApiKey()
                                storedApiKey = ""
                                hasStoredApiKey = false
                            } else {
                                container.secureKeyStore.writeApiKey(trimmed)
                                storedApiKey = trimmed
                                hasStoredApiKey = true
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            val msg = "API key validated, but could not be saved: ${t.message ?: "storage error"}"
                            apiKeyStatus = null
                            settingsStatus = null
                            apiKeyError = msg
                            settingsError = msg
                            return@onSuccess
                        }
                    }
                    val name = quota.username?.takeIf { it.isNotBlank() } ?: "Anonymous#0"
                    val summary = "Validated $name (${formatDecimal(quota.kudos, 1)} kudos)."
                    apiKeyStatus = summary
                    settingsStatus = summary
                }
                .onFailure { err ->
                    settingsQuota = null
                    val msg = readableError(err)
                    apiKeyError = msg
                    settingsError = msg
                }
        } finally {
            settingsVerifying = false
        }
    }

    suspend fun loadImageModels(forceRefresh: Boolean) {
        if (isLoadingModels) return
        isLoadingModels = true
        editorError = null
        editorStatus = "Fetching i2i models from AI Horde & models.aihorde.net…"
        try {
            container.hordeClient.fetchImageModels(forceRefresh = forceRefresh)
                .onSuccess { models ->
                    availableModels = models
                    val i2iCount = HordeModelCompatibility.filterImg2ImgSupported(models).size
                    val hiddenCount = models.size - i2iCount
                    editorStatus = if (hiddenCount > 0) {
                        "Loaded $i2iCount i2i-compatible model(s) ($hiddenCount non-i2i hidden)."
                    } else {
                        "Loaded $i2iCount i2i-compatible model(s)."
                    }
                }
                .onFailure { err ->
                    editorError = readableError(err)
                    editorStatus = null
                }
        } finally {
            isLoadingModels = false
        }
    }

    suspend fun createJobFromImageBytes(
        bytes: ByteArray,
        title: String,
        settings: AppSettings,
        predecoded: RawPixelImage? = null,
    ) {
        editorBusy = true
        editorError = null
        editorStatus = "Decoding image…"
        dryRunEstimate = null
        try {
            val decoded = predecoded ?: container.imageCodec.decodeRgba(bytes)
            val now = container.clock.nowEpochMillis()
            val id = JobId("job-$now-${nextSeq++}")
            val sourceKey = "job/${id.value}/source.bin"
            container.artifactCache.putBlob(sourceKey, bytes)

            val effectiveSettings = runSuspendCatching { container.settingsStore.get() }.getOrDefault(settings)
            val initialMode = effectiveSettings.resolveInitialMode()
            val initialTileConfig = effectiveSettings.resolveInitialTileConfig(initialMode)
            val (mode, plan) = runSuspendCatching {
                initialMode to container.tilePlanner.plan(
                    sourceWidth = decoded.width,
                    sourceHeight = decoded.height,
                    config = initialTileConfig,
                    mode = initialMode,
                )
            }.getOrElse {
                val fallbackMode = UpscaleModeConfig.Alchemist()
                val fallbackConfig = effectiveSettings.defaultTileConfig.copy(scaleFactor = fallbackMode.scaleFactor)
                fallbackMode to container.tilePlanner.plan(
                    sourceWidth = decoded.width,
                    sourceHeight = decoded.height,
                    config = fallbackConfig,
                    mode = fallbackMode,
                )
            }
            val checkpoints = plan.tiles.associate { rect ->
                rect.id.value to TileCheckpoint(tileId = rect.id)
            }
            val thumbKey = generateAndStoreThumbnail(id, decoded, suffix = "src")
            val record = JobRecord(
                id = id,
                title = title,
                originalFileName = title,
                status = JobStatus.IDLE,
                mode = mode,
                plan = plan,
                sourceBlobKey = sourceKey,
                thumbnailBlobKey = thumbKey,
                createdAtEpochMs = now,
                updatedAtEpochMs = now,
                tiles = checkpoints,
            )
            container.jobRepository.upsert(record)
            sourcePreview = decoded
            outputPreview = null
            loadedSourceJobId = id
            activeJobId = id
            destination = FrankenTileDestination.EDITOR
            editorStatus = "Loaded $title (${decoded.width}×${decoded.height}, ${plan.totalTiles} tile(s))."
            refreshCacheBytes()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            editorError = "Failed to open image: ${t.message ?: "Unknown error"}"
            editorStatus = null
        } finally {
            editorBusy = false
        }
    }

    fun loadSyntheticSample(settings: AppSettings) {
        scope.launch {
            editorBusy = true
            editorError = null
            editorStatus = "Generating 640×480 synthetic test sample…"
            try {
                val sample = container.syntheticSampleGenerator.generate(width = 640, height = 480)
                val pngBytes = container.imageCodec.encode(sample, UploadFormat.PNG, 100)
                createJobFromImageBytes(
                    bytes = pngBytes,
                    title = "synthetic-sample-640x480.png",
                    settings = settings,
                    predecoded = sample,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                editorError = "Failed to generate synthetic sample: ${t.message}"
                editorStatus = null
            } finally {
                editorBusy = false
            }
        }
    }

    fun updateJobConfig(current: JobRecord, mode: UpscaleModeConfig, tileConfig: TileConfig) {
        scope.launch {
            editorError = null
            try {
                val latest = container.jobRepository.getById(current.id) ?: current
                if (latest.status == JobStatus.RUNNING) {
                    editorError = "Pause or cancel the active job before changing upscale or tile settings."
                    return@launch
                }
                val safeConfig = tileConfig.copy(scaleFactor = mode.scaleFactor)
                val plan = container.tilePlanner.plan(
                    sourceWidth = latest.plan.sourceWidth,
                    sourceHeight = latest.plan.sourceHeight,
                    config = safeConfig,
                    mode = mode,
                )
                val invalidated = mode != latest.mode ||
                    safeConfig.tileSize != latest.plan.config.tileSize ||
                    safeConfig.overlap != latest.plan.config.overlap ||
                    safeConfig.scaleFactor != latest.plan.config.scaleFactor ||
                    safeConfig.edgePaddingMode != latest.plan.config.edgePaddingMode ||
                    safeConfig.stripTransparentRgb != latest.plan.config.stripTransparentRgb
                val nextTiles = if (invalidated) {
                    latest.tiles.values.forEach { cp ->
                        cp.resultBlobKey?.let { key -> container.artifactCache.deleteBlob(key) }
                    }
                    container.artifactCache.deleteBlob(DefaultJobOrchestrator.jobOutputBlobKey(latest.id))
                    outputPreview = null
                    plan.tiles.associate { rect ->
                        rect.id.value to TileCheckpoint(tileId = rect.id)
                    }
                } else {
                    plan.tiles.associate { rect ->
                        rect.id.value to (latest.tiles[rect.id.value] ?: TileCheckpoint(tileId = rect.id))
                    }
                }
                val updated = latest.copy(
                    status = if (invalidated) JobStatus.IDLE else latest.status,
                    mode = mode,
                    plan = plan,
                    tiles = nextTiles,
                    updatedAtEpochMs = container.clock.nowEpochMillis(),
                )
                container.jobRepository.upsert(updated)
                container.settingsStore.update { it.rememberingEditorConfig(mode, safeConfig) }
                dryRunEstimate = null
                if (invalidated) {
                    refreshCacheBytes()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                editorError = "Invalid tile configuration: ${t.message}"
            }
        }
    }

    fun duplicateJob(sourceJob: JobRecord) {
        scope.launch {
            editorBusy = true
            editorError = null
            historyError = null
            try {
                val latest = container.jobRepository.getById(sourceJob.id) ?: sourceJob
                val sourceBytes = container.artifactCache.getBlob(latest.sourceBlobKey)
                if (sourceBytes == null) {
                    val msg = "Cannot duplicate '${latest.title}': cached source image is missing."
                    editorError = msg
                    historyError = msg
                    return@launch
                }
                val decoded = if (loadedSourceJobId == latest.id && sourcePreview != null) {
                    sourcePreview
                } else {
                    container.imageCodec.decodeRgba(sourceBytes)
                }
                val now = container.clock.nowEpochMillis()
                val newId = JobId("job-$now-${nextSeq++}")
                val newSourceKey = "job/${newId.value}/source.bin"
                container.artifactCache.putBlob(newSourceKey, sourceBytes)
                val copyThumbKey = decoded?.let { generateAndStoreThumbnail(newId, it, suffix = "src") }
                val copyRecord = latest.duplicateAsIdle(
                    newId = newId,
                    newSourceBlobKey = newSourceKey,
                    nowEpochMs = now,
                ).copy(thumbnailBlobKey = copyThumbKey)
                container.jobRepository.upsert(copyRecord)
                sourcePreview = decoded
                outputPreview = null
                loadedSourceJobId = newId
                activeJobId = newId
                dryRunEstimate = null
                destination = FrankenTileDestination.EDITOR
                editorStatus = "Duplicated '${latest.title}' as '${copyRecord.title}'. Adjust settings and start when ready."
                refreshCacheBytes()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val msg = "Could not duplicate job: ${t.message ?: "Unknown error"}"
                editorError = msg
                historyError = msg
            } finally {
                editorBusy = false
            }
        }
    }

    fun renameJob(jobId: JobId, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) {
            val msg = "Job name cannot be blank."
            editorError = msg
            historyError = msg
            return
        }
        scope.launch {
            editorError = null
            historyError = null
            try {
                val latest = container.jobRepository.getById(jobId) ?: return@launch
                val updated = latest.copy(
                    title = trimmed,
                    originalFileName = latest.displayOriginalFileName,
                    updatedAtEpochMs = container.clock.nowEpochMillis(),
                )
                container.jobRepository.upsert(updated)
                val msg = "Renamed job to '$trimmed'."
                if (activeJobId == jobId) {
                    editorStatus = msg
                }
                historyStatus = msg
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val msg = "Could not rename job: ${t.message ?: "Unknown error"}"
                editorError = msg
                historyError = msg
            }
        }
    }

    fun startUpscale(jobId: JobId) =
        launchJobAction("Starting upscale…", jobId) { container.jobOrchestrator.startJob(jobId) }

    fun resumeUpscale(jobId: JobId) =
        launchJobAction("Resuming job…", jobId) { container.jobOrchestrator.resumeJob(jobId) }

    fun testTile(jobId: JobId, tileId: TileId, override: TileOverride?) =
        launchJobAction("Testing tile ${tileId.value}…", jobId) {
            container.jobOrchestrator.testSingleTile(jobId, tileId, override)
        }

    fun retryTile(jobId: JobId, tileId: TileId, override: TileOverride?) =
        launchJobAction("Retrying tile ${tileId.value}…", jobId) {
            container.jobOrchestrator.retryTile(jobId, tileId, override)
        }

    fun pauseJob(jobId: JobId) {
        scope.launch {
            runSuspendCatching { container.jobOrchestrator.pauseJob(jobId) }
                .onSuccess { editorStatus = "Job paused. In-flight AI Horde tasks were kept alive." }
                .onFailure { err -> editorError = readableError(err) }
        }
    }

    fun cancelJob(jobId: JobId) {
        scope.launch {
            runSuspendCatching { container.jobOrchestrator.cancelJob(jobId) }
                .onSuccess {
                    editorStatus = "Job cancelled. Any partial results returned by AI Horde were saved."
                    refreshCacheBytes()
                }
                .onFailure { err -> editorError = readableError(err) }
        }
    }

    fun clearPreUpscaleCache(job: JobRecord) {
        scope.launch {
            val latest = container.jobRepository.getById(job.id) ?: job
            val pre = (latest.mode as? UpscaleModeConfig.Img2Img)
                ?.preUpscale as? PreUpscaleConfig.RemoteAlchemist
                ?: return@launch
            val forms = pre.extraForms.map { it.apiName }.distinct().sorted().joinToString(",").ifEmpty { "none" }
            val suffix = "/${pre.upscaler.apiName}/$forms"
            val matchingKeys = latest.preUpscaleCacheEntries.keys.filter { it.endsWith(suffix) }
            if (matchingKeys.isEmpty()) {
                container.jobOrchestrator.clearPreUpscaleCache(latest.id, null)
            } else {
                matchingKeys.forEach { key ->
                    container.jobOrchestrator.clearPreUpscaleCache(latest.id, key)
                }
            }
            refreshCacheBytes()
            editorStatus = "Cleared cached Remote Alchemist Pass-1 image. Next run will regenerate Pass 1."
        }
    }

    fun reStitchOffline(current: JobRecord) {
        scope.launch {
            editorBusy = true
            editorError = null
            editorStatus = "Re-stitching cached tiles offline…"
            try {
                container.jobOrchestrator.reStitchOffline(current.id, current.plan.config)
                outputReloadTick++
                refreshThumbnailFromOutput(current.id)
                editorStatus = "Offline re-stitch complete."
                refreshCacheBytes()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                editorError = "Re-stitch failed: ${t.message}"
                editorStatus = null
            } finally {
                editorBusy = false
            }
        }
    }

    fun estimateCost(activeJob: JobRecord?, i2iMode: UpscaleModeConfig.Img2Img, tileConfig: TileConfig) {
        scope.launch {
            editorError = null
            editorStatus = "Estimating kudos via dry_run…"
            val sampleTile = activeJob?.plan?.tiles?.firstOrNull()
            val result = container.hordeClient.estimateI2iCost(
                apiKey = effectiveApiKey(),
                width = sampleTile?.effectiveRequestWidth ?: tileConfig.tileSize,
                height = sampleTile?.effectiveRequestHeight ?: tileConfig.tileSize,
                mode = i2iMode,
            )
            result.onSuccess {
                dryRunEstimate = it
                editorStatus = null
            }.onFailure { err ->
                editorError = readableError(err)
                editorStatus = null
            }
        }
    }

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
            editorBusy = true
            editorError = null
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                editorError = "$failurePrefix: ${t.message ?: "Unknown error"}"
            } finally {
                editorBusy = false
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
                .onSuccess { savedAt -> editorStatus = "Exported to $savedAt" }
                .onFailure { err -> editorError = "Export failed: ${err.message}" }
        }
    }

    fun pickCustomSaveDirectory() {
        scope.launch {
            settingsError = null
            settingsStatus = null
            container.fileBridge.pickExportDirectory()
                .onSuccess { uri ->
                    if (!uri.isNullOrBlank()) {
                        container.settingsStore.update {
                            it.copy(
                                saveLocationMode = SaveLocationMode.SAF_CUSTOM,
                                customSaveUri = uri,
                            )
                        }
                        settingsStatus = "Saved custom export folder."
                    }
                }
                .onFailure { err ->
                    settingsError = "Could not select folder: ${err.message ?: "Unknown error"}"
                }
        }
    }

    fun clearCustomSaveDirectory() {
        scope.launch {
            settingsError = null
            container.settingsStore.update {
                it.copy(
                    customSaveUri = null,
                    saveLocationMode = SaveLocationMode.DOWNLOADS_SUBDIR,
                )
            }
            settingsStatus = "Cleared custom folder. Exports reset to Downloads / FrankenTile."
        }
    }

    fun shareOutput(current: JobRecord, preview: RawPixelImage, settings: AppSettings) {
        runOutputAction("Share failed") {
            if (!container.fileBridge.supportsShare) {
                editorError = "Sharing is not supported on this platform."
                return@runOutputAction
            }
            val (fileName, encoded) = encodeOutputPayload(current, preview, settings)
            container.fileBridge.shareImage(encoded.bytes, fileName, encoded.mimeType)
                .onSuccess { editorStatus = "Shared $fileName" }
                .onFailure { err -> editorError = "Share failed: ${err.message}" }
        }
    }

    fun copyOutput(preview: RawPixelImage) {
        runOutputAction("Copy failed") {
            if (!container.clipboardBridge.supportsImageWrite) {
                editorError = "Direct image clipboard copy is unavailable on this platform."
                return@runOutputAction
            }
            val pngBytes = container.imageCodec.encode(preview, UploadFormat.PNG, quality = 100)
            val copied = container.clipboardBridge.writeImage(pngBytes, "image/png")
            if (copied) {
                editorStatus = "Copied upscaled output to clipboard."
            } else {
                editorError = "Could not copy image to clipboard on this system."
            }
        }
    }

    fun openInput(current: JobRecord) {
        runOutputAction("Open input failed") {
            if (!container.fileBridge.supportsOpenExternal) {
                editorError = "Opening images externally is unavailable on this platform."
                return@runOutputAction
            }
            val bytes = container.artifactCache.getBlob(current.sourceBlobKey)
                ?: error("Source image blob not found in cache.")
            val fmt = PlatformCodecHelpers.detectUploadFormat(bytes)
            val base = current.title.substringBeforeLast('.').ifBlank { "frankentile" }
            val fileName = "$base-input.${PlatformCodecHelpers.extensionFor(fmt)}"
            val mimeType = PlatformCodecHelpers.mimeTypeFor(fmt)
            container.fileBridge.openImage(bytes, fileName, mimeType)
                .onSuccess { editorStatus = "Opened $fileName" }
                .onFailure { err -> editorError = "Open input failed: ${err.message}" }
        }
    }

    fun openOutput(current: JobRecord, preview: RawPixelImage, settings: AppSettings) {
        runOutputAction("Open output failed") {
            if (!container.fileBridge.supportsOpenExternal) {
                editorError = "Opening images externally is unavailable on this platform."
                return@runOutputAction
            }
            val (fileName, encoded) = encodeOutputPayload(current, preview, settings)
            container.fileBridge.openImage(encoded.bytes, fileName, encoded.mimeType)
                .onSuccess { editorStatus = "Opened $fileName" }
                .onFailure { err -> editorError = "Open output failed: ${err.message}" }
        }
    }

    fun refreshAccount() {
        scope.launch {
            historyRefreshing = true
            historyError = null
            historyStatus = null
            try {
                container.hordeClient.findUser(
                    apiKey = effectiveApiKey(),
                    fieldsOnly = "username,kudos,concurrency,active_generations",
                ).onSuccess { quota ->
                    historyQuota = quota
                    settingsQuota = quota
                    historyStatus = "Account status refreshed."
                }.onFailure { err ->
                    historyError = readableError(err)
                }
            } finally {
                historyRefreshing = false
            }
        }
    }

    fun reconcileJob(jobId: JobId) {
        scope.launch {
            historyError = null
            runSuspendCatching {
                container.jobOrchestrator.reconcileActiveGenerations(jobId)
            }.onSuccess {
                outputReloadTick++
                refreshThumbnailFromOutput(jobId)
                refreshCacheBytes()
                historyStatus = "Reconciled job ${jobId.value} against account active_generations."
            }.onFailure { err ->
                historyError = readableError(err)
            }
        }
    }

    fun deleteJob(jobId: JobId, jobs: List<JobRecord>) {
        scope.launch {
            val job = container.jobRepository.getById(jobId) ?: jobs.firstOrNull { it.id == jobId }
            if (job != null && (job.status == JobStatus.RUNNING ||
                    job.tiles.values.any { it.status == TileStatus.PENDING || it.status == TileStatus.DOWNLOADING })
            ) {
                container.jobOrchestrator.cancelJob(jobId)
            }
            container.jobRepository.delete(jobId)
            if (job != null) {
                job.referencedBlobKeys(DefaultJobOrchestrator.jobOutputBlobKey(jobId)).forEach { key ->
                    container.artifactCache.deleteBlob(key)
                }
            }
            if (activeJobId == jobId) {
                activeJobId = null
                sourcePreview = null
                outputPreview = null
            }
            refreshCacheBytes()
            historyStatus = "Deleted job ${jobId.value}."
        }
    }

    fun saveApiKeyWithoutCheck(rawKey: String) {
        scope.launch {
            settingsError = null
            apiKeyError = null
            markApiKeyInteracted()
            val trimmed = rawKey.trim()
            try {
                if (trimmed.isEmpty()) {
                    container.secureKeyStore.clearApiKey()
                    storedApiKey = ""
                    hasStoredApiKey = false
                    settingsQuota = null
                    val msg = "Cleared API key. Using anonymous access (0000000000)."
                    apiKeyStatus = msg
                    settingsStatus = msg
                } else {
                    container.secureKeyStore.writeApiKey(trimmed)
                    storedApiKey = trimmed
                    hasStoredApiKey = true
                    settingsQuota = null
                    val msg = "Saved API key locally (not yet validated)."
                    apiKeyStatus = msg
                    settingsStatus = msg
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val msg = "Could not save API key: ${t.message ?: "storage error"}"
                apiKeyStatus = null
                settingsStatus = null
                apiKeyError = msg
                settingsError = msg
            }
        }
    }

    fun useAnonymousKey() {
        scope.launch {
            markApiKeyInteracted()
            container.secureKeyStore.clearApiKey()
            storedApiKey = ""
            hasStoredApiKey = false
            validateAndSaveApiKey("", saveIfValid = false)
        }
    }

    fun saveBaseUrl(rawUrl: String) {
        scope.launch {
            settingsError = null
            container.endpointValidator.validate(rawUrl)
                .onSuccess { validated ->
                    container.settingsStore.update { it.copy(hordeBaseUrl = validated) }
                    settingsStatus = "Endpoint saved: $validated"
                }
                .onFailure { err ->
                    settingsError = readableError(err)
                }
        }
    }

    fun purgeUnusedCache(jobs: List<JobRecord>) {
        scope.launch {
            val referenced = buildSet {
                jobs.forEach { job ->
                    addAll(job.referencedBlobKeys(DefaultJobOrchestrator.jobOutputBlobKey(job.id)))
                }
            }
            val freed = container.artifactCache.purgeUnused(referenced)
            refreshCacheBytes()
            settingsStatus = "Purged ${formatBytes(freed)} of unused cached blobs."
        }
    }

    fun clearAllCache(jobs: List<JobRecord>) {
        scope.launch {
            jobs.forEach { job ->
                if (job.status == JobStatus.RUNNING) {
                    container.jobOrchestrator.cancelJob(job.id)
                }
            }
            container.artifactCache.clearAll()
            val now = container.clock.nowEpochMillis()
            jobs.forEach { job ->
                val resetTiles = job.plan.tiles.associate { rect ->
                    rect.id.value to TileCheckpoint(tileId = rect.id)
                }
                container.jobRepository.upsert(
                    job.copy(
                        status = JobStatus.IDLE,
                        thumbnailBlobKey = null,
                        tiles = resetTiles,
                        preUpscaleCacheEntries = emptyMap(),
                        updatedAtEpochMs = now,
                    ),
                )
            }
            sourcePreview = null
            outputPreview = null
            loadedSourceJobId = null
            dryRunEstimate = null
            refreshCacheBytes()
            settingsStatus = "Cleared all cached blobs and reset job checkpoints."
        }
    }
}
