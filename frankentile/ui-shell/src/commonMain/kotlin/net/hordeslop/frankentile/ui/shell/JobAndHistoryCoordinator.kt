// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.shell

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import net.hordeslop.frankentile.core.horde.HordeModelCompatibility
import net.hordeslop.frankentile.core.imaging.BenchmarkSamplePreset
import net.hordeslop.frankentile.core.imaging.PreUpscalePipeline
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.PreUpscaleConfig
import net.hordeslop.frankentile.core.model.TileConfig
import net.hordeslop.frankentile.core.model.TileId
import net.hordeslop.frankentile.core.model.TileOverride
import net.hordeslop.frankentile.core.model.TileStatus
import net.hordeslop.frankentile.core.model.UploadFormat
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.preUpscaleCacheKey
import net.hordeslop.frankentile.core.model.runSuspendCatching
import net.hordeslop.frankentile.core.orchestrator.DefaultJobOrchestrator
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.core.persistence.TileCheckpoint
import net.hordeslop.frankentile.core.platform.RawPixelImage

internal class JobAndHistoryCoordinator(
    private val container: AppContainer,
    private val scope: CoroutineScope,
    private val state: AppController,
    private val thumbnails: PreviewThumbnailCoordinator,
    private val settingsController: SettingsAndKeyController,
) {
    private fun launchJobAction(
        statusLabel: String,
        jobId: JobId? = null,
        action: suspend () -> Unit,
    ) {
        scope.launch {
            state.editorError = null
            state.editorStatus = statusLabel
            try {
                action()
                state.outputReloadTick++
                if (jobId != null) {
                    thumbnails.refreshThumbnailFromOutput(jobId)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                state.editorError = state.readableError(t)
            } finally {
                state.editorStatus = null
                settingsController.refreshCacheBytes()
            }
        }
    }

    suspend fun loadImageModels(forceRefresh: Boolean) {
        if (state.isLoadingModels) return
        state.isLoadingModels = true
        state.editorError = null
        state.editorStatus = "Fetching i2i models from AI Horde & models.aihorde.net…"
        try {
            container.hordeClient.fetchImageModels(forceRefresh = forceRefresh)
                .onSuccess { models ->
                    state.availableModels = models
                    val i2iCount = HordeModelCompatibility.filterImg2ImgSupported(models).size
                    val hiddenCount = models.size - i2iCount
                    state.editorStatus = if (hiddenCount > 0) {
                        "Loaded $i2iCount i2i-compatible model(s) ($hiddenCount non-i2i hidden)."
                    } else {
                        "Loaded $i2iCount i2i-compatible model(s)."
                    }
                }
                .onFailure { err ->
                    state.editorError = state.readableError(err)
                    state.editorStatus = null
                }
        } finally {
            state.isLoadingModels = false
        }
    }

    suspend fun createJobFromImageBytes(
        bytes: ByteArray,
        title: String,
        settings: AppSettings,
        predecoded: RawPixelImage? = null,
    ) {
        state.editorBusy = true
        state.editorError = null
        state.editorStatus = "Decoding image…"
        state.dryRunEstimate = null
        try {
            val decoded = predecoded ?: container.imageCodec.decodeRgba(bytes)
            val now = container.clock.nowEpochMillis()
            val id = JobId("job-$now-${state.nextSeq++}")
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
            val thumbKey = thumbnails.generateAndStoreThumbnail(id, decoded, suffix = "src")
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
            state.sourcePreview = decoded
            state.outputPreview = null
            state.loadedSourceJobId = id
            state.activeJobId = id
            state.destination = FrankenTileDestination.EDITOR
            state.editorStatus = "Loaded $title (${decoded.width}×${decoded.height}, ${plan.totalTiles} tile(s))."
            settingsController.refreshCacheBytes()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            state.editorError = "Failed to open image: ${t.message ?: "Unknown error"}"
            state.editorStatus = null
        } finally {
            state.editorBusy = false
        }
    }

    fun loadSyntheticSample(settings: AppSettings) =
        loadBenchmarkSample(BenchmarkSamplePreset.SYNTHETIC_GRID, settings)

    fun loadBenchmarkSample(preset: BenchmarkSamplePreset, settings: AppSettings) {
        scope.launch {
            state.editorBusy = true
            state.editorError = null
            state.editorStatus = "Generating ${preset.displayName} (${preset.defaultWidth}×${preset.defaultHeight})…"
            try {
                val sample = container.syntheticSampleGenerator.generate(
                    preset = preset,
                    width = preset.defaultWidth,
                    height = preset.defaultHeight,
                )
                val pngBytes = container.imageCodec.encode(sample, UploadFormat.PNG, 100)
                createJobFromImageBytes(
                    bytes = pngBytes,
                    title = preset.fileName,
                    settings = settings,
                    predecoded = sample,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                state.editorError = "Failed to generate sample '${preset.displayName}': ${t.message}"
                state.editorStatus = null
            } finally {
                state.editorBusy = false
            }
        }
    }

    fun updateJobConfig(current: JobRecord, mode: UpscaleModeConfig, tileConfig: TileConfig) {
        scope.launch {
            state.editorError = null
            try {
                val latest = container.jobRepository.getById(current.id) ?: current
                if (latest.status == JobStatus.RUNNING) {
                    state.editorError = "Pause or cancel the active job before changing upscale or tile settings."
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
                    latest.pass2SourceBlobKey?.let { key -> container.artifactCache.deleteBlob(key) }
                    container.artifactCache.deleteBlob(DefaultJobOrchestrator.jobOutputBlobKey(latest.id))
                    state.outputPreview = null
                    plan.tiles.associate { rect ->
                        rect.id.value to TileCheckpoint(tileId = rect.id)
                    }
                } else {
                    plan.tiles.associate { rect ->
                        rect.id.value to (latest.tiles[rect.id.value] ?: TileCheckpoint(tileId = rect.id))
                    }
                }
                val nextCacheEntries = if (invalidated && latest.pass2SourceBlobKey != null) {
                    latest.preUpscaleCacheEntries.filterValues { it.blobKey != latest.pass2SourceBlobKey }
                } else {
                    latest.preUpscaleCacheEntries
                }
                val updated = latest.copy(
                    status = if (invalidated) JobStatus.IDLE else latest.status,
                    mode = mode,
                    plan = plan,
                    pass2Plan = if (invalidated) null else latest.pass2Plan,
                    pass2SourceBlobKey = if (invalidated) null else latest.pass2SourceBlobKey,
                    preUpscaleCacheEntries = nextCacheEntries,
                    tiles = nextTiles,
                    updatedAtEpochMs = container.clock.nowEpochMillis(),
                )
                container.jobRepository.upsert(updated)
                container.settingsStore.update { it.rememberingEditorConfig(mode, safeConfig) }
                state.dryRunEstimate = null
                if (invalidated) {
                    settingsController.refreshCacheBytes()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                state.editorError = "Invalid tile configuration: ${t.message}"
            }
        }
    }

    fun duplicateJob(sourceJob: JobRecord) {
        scope.launch {
            state.editorBusy = true
            state.editorError = null
            state.historyError = null
            try {
                val latest = container.jobRepository.getById(sourceJob.id) ?: sourceJob
                val sourceBytes = container.artifactCache.getBlob(latest.sourceBlobKey)
                if (sourceBytes == null) {
                    val msg = "Cannot duplicate '${latest.title}': cached source image is missing."
                    state.editorError = msg
                    state.historyError = msg
                    return@launch
                }
                val decoded = if (state.loadedSourceJobId == latest.id && state.sourcePreview != null) {
                    state.sourcePreview
                } else {
                    container.imageCodec.decodeRgba(sourceBytes)
                }
                val now = container.clock.nowEpochMillis()
                val newId = JobId("job-$now-${state.nextSeq++}")
                val newSourceKey = "job/${newId.value}/source.bin"
                container.artifactCache.putBlob(newSourceKey, sourceBytes)
                val copyThumbKey = decoded?.let { thumbnails.generateAndStoreThumbnail(newId, it, suffix = "src") }
                val copyRecord = latest.duplicateAsIdle(
                    newId = newId,
                    newSourceBlobKey = newSourceKey,
                    nowEpochMs = now,
                ).copy(thumbnailBlobKey = copyThumbKey)
                container.jobRepository.upsert(copyRecord)
                state.sourcePreview = decoded
                state.outputPreview = null
                state.loadedSourceJobId = newId
                state.activeJobId = newId
                state.dryRunEstimate = null
                state.destination = FrankenTileDestination.EDITOR
                state.editorStatus = "Duplicated '${latest.title}' as '${copyRecord.title}'. Adjust settings and start when ready."
                settingsController.refreshCacheBytes()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val msg = "Could not duplicate job: ${t.message ?: "Unknown error"}"
                state.editorError = msg
                state.historyError = msg
            } finally {
                state.editorBusy = false
            }
        }
    }

    fun renameJob(jobId: JobId, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) {
            val msg = "Job name cannot be blank."
            state.editorError = msg
            state.historyError = msg
            return
        }
        scope.launch {
            state.editorError = null
            state.historyError = null
            try {
                val latest = container.jobRepository.getById(jobId) ?: return@launch
                val updated = latest.copy(
                    title = trimmed,
                    originalFileName = latest.displayOriginalFileName,
                    updatedAtEpochMs = container.clock.nowEpochMillis(),
                )
                container.jobRepository.upsert(updated)
                val msg = "Renamed job to '$trimmed'."
                if (state.activeJobId == jobId) {
                    state.editorStatus = msg
                }
                state.historyStatus = msg
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val msg = "Could not rename job: ${t.message ?: "Unknown error"}"
                state.editorError = msg
                state.historyError = msg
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
                .onSuccess { state.editorStatus = "Job paused. In-flight AI Horde tasks were kept alive." }
                .onFailure { err -> state.editorError = state.readableError(err) }
        }
    }

    fun cancelJob(jobId: JobId) {
        scope.launch {
            runSuspendCatching { container.jobOrchestrator.cancelJob(jobId) }
                .onSuccess {
                    state.editorStatus = "Job cancelled. Any partial results returned by AI Horde were saved."
                    settingsController.refreshCacheBytes()
                }
                .onFailure { err -> state.editorError = state.readableError(err) }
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
            settingsController.refreshCacheBytes()
            state.editorStatus = "Cleared cached Remote Alchemist Pass-1 image. Next run will regenerate Pass 1."
        }
    }

    fun reStitchOffline(current: JobRecord) {
        scope.launch {
            state.editorBusy = true
            state.editorError = null
            state.editorStatus = "Re-stitching cached tiles offline…"
            try {
                container.jobOrchestrator.reStitchOffline(current.id, current.plan.config)
                state.outputReloadTick++
                thumbnails.refreshThumbnailFromOutput(current.id)
                state.editorStatus = "Offline re-stitch complete."
                settingsController.refreshCacheBytes()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                state.editorError = "Re-stitch failed: ${t.message}"
                state.editorStatus = null
            } finally {
                state.editorBusy = false
            }
        }
    }

    fun estimateCost(activeJob: JobRecord?, i2iMode: UpscaleModeConfig.Img2Img, tileConfig: TileConfig) {
        scope.launch {
            state.editorError = null
            state.editorStatus = "Estimating kudos via dry_run…"
            val settings = runSuspendCatching { container.settingsStore.get() }.getOrDefault(AppSettings())
            val safeTileConfig = tileConfig.copy(scaleFactor = i2iMode.scaleFactor)
            val basePlan = when {
                activeJob != null &&
                    activeJob.plan.config == safeTileConfig &&
                    activeJob.mode == i2iMode -> activeJob.plan
                activeJob != null -> runSuspendCatching {
                    container.tilePlanner.plan(
                        sourceWidth = activeJob.plan.sourceWidth,
                        sourceHeight = activeJob.plan.sourceHeight,
                        config = safeTileConfig,
                        mode = i2iMode,
                    )
                }.getOrNull()
                else -> null
            }
            val remotePre = i2iMode.preUpscale as? PreUpscaleConfig.RemoteAlchemist
            val workerMaxDim = container.hordeClient.fetchWorkerMaxI2iDimension(
                models = i2iMode.effectiveModels(),
                trustedWorkers = settings.trustedWorkers,
            ).getOrNull()
            val fullCacheEntry = if (activeJob != null && remotePre != null) {
                activeJob.preUpscaleCacheEntries[
                    preUpscaleCacheKey(activeJob.id, "full", remotePre.upscaler, remotePre.extraForms),
                ]
            } else {
                null
            }
            val preview = basePlan?.let { plan ->
                PreUpscalePipeline.planPass2DryRunPreview(
                    plan = plan,
                    mode = i2iMode,
                    tilePlanner = container.tilePlanner,
                    workerMaxDimension = workerMaxDim,
                    existingPass2Plan = if (activeJob?.plan == plan && activeJob.mode == i2iMode) {
                        activeJob.pass2Plan
                    } else {
                        null
                    },
                    cachedFullPass1Width = fullCacheEntry?.width,
                    cachedFullPass1Height = fullCacheEntry?.height,
                )
            }
            val sampleTile = basePlan?.tiles?.firstOrNull()
            val result = container.hordeClient.estimateI2iCost(
                apiKey = settingsController.effectiveApiKey(),
                width = preview?.requestWidth ?: sampleTile?.effectiveRequestWidth ?: safeTileConfig.tileSize,
                height = preview?.requestHeight ?: sampleTile?.effectiveRequestHeight ?: safeTileConfig.tileSize,
                mode = i2iMode,
            )
            result.onSuccess { estimate ->
                state.dryRunEstimate = estimate.copy(
                    tileCount = preview?.tileCount ?: basePlan?.totalTiles ?: 1,
                    resplitApplied = preview?.resplitApplied ?: false,
                    workerMaxDimension = workerMaxDim,
                )
                state.editorStatus = null
            }.onFailure { err ->
                state.editorError = state.readableError(err)
                state.editorStatus = null
            }
        }
    }

    fun refreshAccount() {
        scope.launch {
            state.historyRefreshing = true
            state.historyError = null
            state.historyStatus = null
            try {
                container.hordeClient.findUser(
                    apiKey = settingsController.effectiveApiKey(),
                    fieldsOnly = "username,kudos,concurrency,active_generations",
                ).onSuccess { quota ->
                    state.historyQuota = quota
                    state.settingsQuota = quota
                    state.historyStatus = "Account status refreshed."
                }.onFailure { err ->
                    state.historyError = state.readableError(err)
                }
            } finally {
                state.historyRefreshing = false
            }
        }
    }

    fun reconcileJob(jobId: JobId) {
        scope.launch {
            state.historyError = null
            runSuspendCatching {
                container.jobOrchestrator.reconcileActiveGenerations(jobId)
            }.onSuccess {
                state.outputReloadTick++
                thumbnails.refreshThumbnailFromOutput(jobId)
                settingsController.refreshCacheBytes()
                state.historyStatus = "Reconciled job ${jobId.value} against account active_generations."
            }.onFailure { err ->
                state.historyError = state.readableError(err)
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
            if (state.activeJobId == jobId) {
                state.activeJobId = null
                state.sourcePreview = null
                state.outputPreview = null
            }
            settingsController.refreshCacheBytes()
            state.historyStatus = "Deleted job ${jobId.value}."
        }
    }
}
