// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.orchestrator

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import net.hordeslop.frankentile.core.horde.HordeCallException
import net.hordeslop.frankentile.core.horde.HordeClient
import net.hordeslop.frankentile.core.horde.InterrogationResult
import net.hordeslop.frankentile.core.imaging.DefaultEdgePadder
import net.hordeslop.frankentile.core.imaging.DefaultStreamingStitcher
import net.hordeslop.frankentile.core.imaging.DefaultTilePlanner
import net.hordeslop.frankentile.core.imaging.DefaultTransparentPixelStripper
import net.hordeslop.frankentile.core.imaging.EdgePadder
import net.hordeslop.frankentile.core.imaging.LocalResampler
import net.hordeslop.frankentile.core.imaging.PreUpscalePipeline
import net.hordeslop.frankentile.core.imaging.PreUpscalePreparation
import net.hordeslop.frankentile.core.imaging.StreamingStitcher
import net.hordeslop.frankentile.core.imaging.TilePlanner
import net.hordeslop.frankentile.core.imaging.TransparentPixelStripper
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.FrankenTileError
import net.hordeslop.frankentile.core.model.HordeTaskId
import net.hordeslop.frankentile.core.model.InterrogationState
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.LocalResizeFilter
import net.hordeslop.frankentile.core.model.PreUpscaleConfig
import net.hordeslop.frankentile.core.model.ScaleMismatchStrategy
import net.hordeslop.frankentile.core.model.TileConfig
import net.hordeslop.frankentile.core.model.TileId
import net.hordeslop.frankentile.core.model.TileOverride
import net.hordeslop.frankentile.core.model.TileRect
import net.hordeslop.frankentile.core.model.TileStatus
import net.hordeslop.frankentile.core.model.UploadFormat
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.preUpscaleCacheKey
import net.hordeslop.frankentile.core.model.toReadableMessage
import net.hordeslop.frankentile.core.persistence.ArtifactCache
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.core.persistence.JobRepository
import net.hordeslop.frankentile.core.persistence.PreUpscaleCacheEntry
import net.hordeslop.frankentile.core.persistence.SettingsStore
import net.hordeslop.frankentile.core.persistence.TileCheckpoint
import net.hordeslop.frankentile.core.platform.BackgroundGuard
import net.hordeslop.frankentile.core.platform.FrankenTileBase64
import net.hordeslop.frankentile.core.platform.ImageCodec
import net.hordeslop.frankentile.core.platform.KeepAwake
import net.hordeslop.frankentile.core.platform.PlatformClock
import net.hordeslop.frankentile.core.platform.RawPixelImage
import net.hordeslop.frankentile.core.platform.SecureKeyStore
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Bounded, checkpoint-persisting [JobOrchestrator] driving AI Horde v2 Alchemist and img2img
 * tile workflows with distinct Pause (keeps Horde tasks alive) and Cancel (sends DELETE and
 * preserves partial results) controls.
 */
class DefaultJobOrchestrator(
    private val hordeClient: HordeClient,
    private val jobRepository: JobRepository,
    private val settingsStore: SettingsStore,
    private val artifactCache: ArtifactCache,
    private val secureKeyStore: SecureKeyStore,
    private val imageCodec: ImageCodec,
    private val backgroundGuard: BackgroundGuard,
    private val keepAwake: KeepAwake,
    private val clock: PlatformClock,
    private val edgePadder: EdgePadder = DefaultEdgePadder(),
    private val transparentStripper: TransparentPixelStripper = DefaultTransparentPixelStripper(),
    private val stitcher: StreamingStitcher = DefaultStreamingStitcher(),
    private val tilePlanner: TilePlanner = DefaultTilePlanner(),
    private val delayFn: suspend (Long) -> Unit = { delay(it) },
    private val parentScope: CoroutineScope? = null,
    private val fullSourceAlchemistPixelLimit: Long = AppSettings.MAX_ALCHEMIST_PIXELS.toLong(),
) : JobOrchestrator {

    private val _activeJobState = MutableStateFlow(ActiveJobState())
    override val activeJobState: StateFlow<ActiveJobState> = _activeJobState.asStateFlow()

    private val stateMutex = Mutex()
    private val pausedJobIds = mutableSetOf<JobId>()
    private val cancelledJobIds = mutableSetOf<JobId>()
    private val activeRunJobs = mutableMapOf<JobId, Job>()

    override suspend fun startJob(jobId: JobId) {
        runTiles(jobId = jobId, targetTileIds = null)
    }

    override suspend fun resumeJob(jobId: JobId) {
        stateMutex.withLock {
            pausedJobIds.remove(jobId)
            cancelledJobIds.remove(jobId)
        }
        runTiles(jobId = jobId, targetTileIds = null)
    }

    override suspend fun pauseJob(jobId: JobId) {
        stateMutex.withLock {
            pausedJobIds.add(jobId)
        }
        stopActiveRun(jobId)
        val record = jobRepository.getById(jobId) ?: return
        val updated = record.copy(status = JobStatus.PAUSED, updatedAtEpochMs = clock.nowEpochMillis())
        jobRepository.upsert(updated)
        publishState(updated, lastError = null)
        backgroundGuard.endActiveJob()
        keepAwake.setEnabled(false)
    }

    override suspend fun cancelJob(jobId: JobId) {
        stateMutex.withLock {
            cancelledJobIds.add(jobId)
            pausedJobIds.remove(jobId)
        }
        stopActiveRun(jobId)
        val record = jobRepository.getById(jobId) ?: return
        val updatedTiles = LinkedHashMap(record.tiles)

        for (tile in record.plan.tiles) {
            val cp = updatedTiles[tile.id.value] ?: continue
            val taskId = cp.hordeTaskId
            if (taskId != null && cp.status in ACTIVE_REMOTE_STATUSES) {
                try {
                    when (val mode = record.mode) {
                        is UpscaleModeConfig.Alchemist -> {
                            val partial = hordeClient.cancelInterrogation(taskId).getOrNull()
                            val partialRef = partial?.let { extractAlchemistImage(it, mode, cp.override) }
                            if (partialRef != null) {
                                val bytes = fetchResultBytes(partialRef).getOrNull()
                                if (bytes != null) {
                                    val blobKey = tileResultBlobKey(jobId, tile.id)
                                    artifactCache.putBlob(blobKey, bytes)
                                    updatedTiles[tile.id.value] = cp.copy(
                                        status = TileStatus.COMPLETED,
                                        resultBlobKey = blobKey,
                                        lastError = null,
                                    )
                                    continue
                                }
                            }
                        }
                        is UpscaleModeConfig.Img2Img -> {
                            val partials = hordeClient.cancelGeneration(taskId).getOrNull().orEmpty()
                            val first = partials.firstOrNull()
                            if (first != null) {
                                val bytes = fetchResultBytes(first.imageUrlOrBase64).getOrNull()
                                if (bytes != null) {
                                    val blobKey = tileResultBlobKey(jobId, tile.id)
                                    artifactCache.putBlob(blobKey, bytes)
                                    updatedTiles[tile.id.value] = cp.copy(
                                        status = TileStatus.COMPLETED,
                                        resultBlobKey = blobKey,
                                        workerName = first.workerName,
                                        lastError = null,
                                    )
                                    continue
                                }
                            }
                        }
                    }
                    updatedTiles[tile.id.value] = cp.copy(status = TileStatus.CANCELLED)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    val err = (e as? HordeCallException)?.error?.toReadableMessage() ?: e.message
                    updatedTiles[tile.id.value] = cp.copy(
                        status = TileStatus.CANCELLED,
                        lastError = err ?: "Failed to save partial result during cancellation.",
                    )
                }
            } else if (cp.status == TileStatus.QUEUED || cp.status == TileStatus.SUBMITTING) {
                updatedTiles[tile.id.value] = cp.copy(status = TileStatus.CANCELLED)
            }
        }

        val updatedCacheEntries = LinkedHashMap(record.preUpscaleCacheEntries)
        val preferredPreKey = (record.mode as? UpscaleModeConfig.Img2Img)
            ?.let { (it.preUpscale as? PreUpscaleConfig.RemoteAlchemist)?.upscaler?.apiName }
        for ((cacheKey, entry) in updatedCacheEntries) {
            val taskId = entry.hordeTaskId ?: continue
            var updatedEntry = entry.copy(hordeTaskId = null)
            try {
                val partial = hordeClient.cancelInterrogation(taskId).getOrNull()
                val partialRef = partial?.let { extractAlchemistImage(it, preferredPreKey) }
                if (partialRef != null) {
                    val bytes = fetchResultBytes(partialRef).getOrNull()
                    val decoded = bytes?.let { runCatching { imageCodec.decodeRgba(it) }.getOrNull() }
                    if (bytes != null && decoded != null) {
                        artifactCache.putBlob(entry.blobKey, bytes)
                        updatedEntry = updatedEntry.copy(
                            width = decoded.width,
                            height = decoded.height,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Best-effort cancellation for Pass-1 Alchemist tasks.
            }
            updatedCacheEntries[cacheKey] = updatedEntry
        }

        val updated = record.copy(
            status = JobStatus.CANCELLED,
            updatedAtEpochMs = clock.nowEpochMillis(),
            tiles = updatedTiles,
            preUpscaleCacheEntries = updatedCacheEntries,
        )
        jobRepository.upsert(updated)
        publishState(updated, lastError = FrankenTileError.Cancelled)
        backgroundGuard.endActiveJob()
        keepAwake.setEnabled(false)
    }

    override suspend fun clearPreUpscaleCache(jobId: JobId, cacheKey: String?) {
        val isRunning = stateMutex.withLock { activeRunJobs[jobId]?.isActive == true }
        if (isRunning) return

        val record = jobRepository.getById(jobId) ?: return
        val keysToClear = if (cacheKey != null) {
            listOf(cacheKey)
        } else {
            activePass1CacheKeys(record)
        }
        if (keysToClear.isEmpty()) return

        val nextEntries = LinkedHashMap(record.preUpscaleCacheEntries)
        var changed = false
        for (key in keysToClear) {
            val removed = nextEntries.remove(key) ?: continue
            artifactCache.deleteBlob(removed.blobKey)
            changed = true
        }
        if (changed) {
            val updated = record.copy(
                preUpscaleCacheEntries = nextEntries,
                updatedAtEpochMs = clock.nowEpochMillis(),
            )
            jobRepository.upsert(updated)
            publishState(updated, lastError = null)
        }
    }

    override suspend fun testSingleTile(
        jobId: JobId,
        tileId: TileId,
        override: TileOverride?,
        clearOverride: Boolean,
    ) {
        applyTileReset(jobId, tileId, override, clearOverride)
        runTiles(jobId = jobId, targetTileIds = setOf(tileId))
    }

    override suspend fun retryTile(
        jobId: JobId,
        tileId: TileId,
        override: TileOverride?,
        clearOverride: Boolean,
    ) {
        applyTileReset(jobId, tileId, override, clearOverride)
        runTiles(jobId = jobId, targetTileIds = setOf(tileId))
    }

    override suspend fun reStitchOffline(jobId: JobId, updatedConfig: TileConfig) {
        val record = jobRepository.getById(jobId) ?: return
        val newPlan = tilePlanner.plan(
            sourceWidth = record.plan.sourceWidth,
            sourceHeight = record.plan.sourceHeight,
            config = updatedConfig,
            mode = record.mode,
        )

        val missingTiles = newPlan.tiles.filter { rect ->
            val blobKey = record.tiles[rect.id.value]?.resultBlobKey
            blobKey == null
        }
        if (missingTiles.isNotEmpty()) {
            publishState(
                record,
                lastError = FrankenTileError.BadRequest(
                    "Cannot re-stitch offline: ${missingTiles.size} tile(s) have no cached output yet. Run or resume the job first.",
                ),
            )
            return
        }

        val cachedBlobs = LinkedHashMap<String, ByteArray>(newPlan.tiles.size)
        for (tile in newPlan.tiles) {
            val blobKey = record.tiles[tile.id.value]?.resultBlobKey ?: continue
            val bytes = artifactCache.getBlob(blobKey)
            if (bytes == null) {
                publishState(
                    record,
                    lastError = FrankenTileError.BadRequest(
                        "Cannot re-stitch offline: cached blob missing for tile ${tile.id.value}. Retry that tile first.",
                    ),
                )
                return
            }
            cachedBlobs[tile.id.value] = bytes
        }

        val updated = record.copy(plan = newPlan, updatedAtEpochMs = clock.nowEpochMillis())
        jobRepository.upsert(updated)

        val sourceBytes = artifactCache.getBlob(record.sourceBlobKey)
        val sourceImage = sourceBytes?.let { imageCodec.decodeRgba(it) }

        val stitched = stitcher.stitch(
            plan = newPlan,
            tileProvider = { tile ->
                val bytes = cachedBlobs[tile.id.value]
                    ?: error("Cached blob missing for ${tile.id.value}")
                imageCodec.decodeRgba(bytes)
            },
            sourceReference = sourceImage,
        )
        val outputBytes = imageCodec.encode(stitched, updatedConfig.uploadFormat, updatedConfig.uploadQuality)
        artifactCache.putBlob(jobOutputBlobKey(jobId), outputBytes)

        val newTiles = LinkedHashMap(updated.tiles)
        for ((k, cp) in newTiles) {
            if (cp.resultBlobKey != null && (cp.status == TileStatus.COMPLETED || cp.status == TileStatus.BLENDED)) {
                newTiles[k] = cp.copy(status = TileStatus.BLENDED)
            }
        }
        val finalRecord = updated.copy(tiles = newTiles, updatedAtEpochMs = clock.nowEpochMillis())
        jobRepository.upsert(finalRecord)
        publishState(finalRecord, lastError = null)
    }

    override suspend fun reconcileActiveGenerations(jobId: JobId) {
        val record = jobRepository.getById(jobId) ?: return
        val apiKey = effectiveApiKey()
        val quota = hordeClient.findUser(apiKey, fieldsOnly = "kudos,concurrency,active_generations")
            .getOrElse { err ->
                publishState(record, lastError = unwrapError(err))
                return
            }

        val liveIds = (quota.activeGenerations.image + quota.activeGenerations.alchemy).toSet()
        val updatedTiles = LinkedHashMap(record.tiles)
        var changed = false
        for ((key, cp) in updatedTiles) {
            val taskId = cp.hordeTaskId
            if (taskId != null && cp.status == TileStatus.PENDING && taskId.value !in liveIds) {
                try {
                    val reconciled = reconcileMissingTask(jobId, record, cp, taskId)
                    if (reconciled != cp) {
                        updatedTiles[key] = reconciled
                        changed = true
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    // Preserve PENDING if probing/saving hit an unexpected local error.
                    updatedTiles[key] = cp.copy(lastError = e.message)
                    changed = true
                }
            }
        }
        val updated = if (changed) {
            record.copy(tiles = updatedTiles, updatedAtEpochMs = clock.nowEpochMillis()).also {
                jobRepository.upsert(it)
            }
        } else {
            record
        }
        publishState(updated, lastError = null)
    }

    private suspend fun reconcileMissingTask(
        jobId: JobId,
        record: JobRecord,
        cp: TileCheckpoint,
        taskId: HordeTaskId,
    ): TileCheckpoint = when (val mode = record.mode) {
        is UpscaleModeConfig.Alchemist -> {
            val status = hordeClient.getInterrogationStatus(taskId).getOrElse { throwable ->
                val err = unwrapError(throwable)
                return if (isTransientPollError(err)) {
                    cp
                } else {
                    cp.copy(status = TileStatus.FAILED, lastError = err.toReadableMessage())
                }
            }
            when (status.state) {
                InterrogationState.DONE, InterrogationState.PARTIAL -> {
                    val ref = extractAlchemistImage(status, mode, cp.override)
                        ?: return cp.copy(
                            status = TileStatus.FAILED,
                            lastError = "Alchemist task finished without returning an image.",
                        )
                    val bytes = fetchResultBytes(ref).getOrElse { throwable ->
                        val err = unwrapError(throwable)
                        return if (isTransientPollError(err)) cp else cp.copy(
                            status = TileStatus.FAILED,
                            lastError = err.toReadableMessage(),
                        )
                    }
                    val blobKey = tileResultBlobKey(jobId, cp.tileId)
                    artifactCache.putBlob(blobKey, bytes)
                    cp.copy(status = TileStatus.COMPLETED, resultBlobKey = blobKey, lastError = null)
                }
                InterrogationState.WAITING, InterrogationState.PROCESSING -> cp
                InterrogationState.FAULTED ->
                    cp.copy(status = TileStatus.FAILED, lastError = "Alchemist task faulted.")
                InterrogationState.CANCELLED ->
                    cp.copy(status = TileStatus.FAILED, lastError = "Alchemist task was cancelled.")
            }
        }
        is UpscaleModeConfig.Img2Img -> {
            val check = hordeClient.checkGeneration(taskId).getOrElse { throwable ->
                val err = unwrapError(throwable)
                return if (isTransientPollError(err)) {
                    cp
                } else {
                    cp.copy(status = TileStatus.FAILED, lastError = err.toReadableMessage())
                }
            }
            when {
                check.faulted ->
                    cp.copy(status = TileStatus.FAILED, lastError = "img2img task faulted.")
                !check.done -> cp
                else -> {
                    val images = hordeClient.getGenerationStatus(taskId).getOrElse { throwable ->
                        val err = unwrapError(throwable)
                        return if (isTransientPollError(err)) {
                            cp
                        } else {
                            cp.copy(status = TileStatus.FAILED, lastError = err.toReadableMessage())
                        }
                    }
                    val first = images.firstOrNull()
                        ?: return cp.copy(
                            status = TileStatus.FAILED,
                            lastError = "img2img task finished without returning an image.",
                        )
                    val bytes = fetchResultBytes(first.imageUrlOrBase64).getOrElse { throwable ->
                        val err = unwrapError(throwable)
                        return if (isTransientPollError(err)) cp else cp.copy(
                            status = TileStatus.FAILED,
                            lastError = err.toReadableMessage(),
                        )
                    }
                    val rect = record.plan.tiles.firstOrNull { it.id == cp.tileId }
                    val reconstructed = rect?.let {
                        reconstructPreUpscalePrep(
                            record = record,
                            rect = it,
                            sourceWidth = record.plan.sourceWidth,
                            sourceHeight = record.plan.sourceHeight,
                        )
                    }
                    val finalBytes = if (rect != null && reconstructed != null) {
                        alignReturnedTileBytes(
                            rawBytes = bytes,
                            record = record,
                            rect = rect,
                            prep = reconstructed.first,
                            reconcileFilter = reconstructed.second,
                        ).getOrElse {
                            return cp.copy(
                                status = TileStatus.FAILED,
                                hordeTaskId = null,
                                lastError = FrankenTileError.DecodeFailed.toReadableMessage(),
                            )
                        }
                    } else {
                        bytes
                    }
                    val blobKey = tileResultBlobKey(jobId, cp.tileId)
                    artifactCache.putBlob(blobKey, finalBytes)
                    cp.copy(
                        status = TileStatus.COMPLETED,
                        resultBlobKey = blobKey,
                        workerName = first.workerName,
                        lastError = null,
                    )
                }
            }
        }
    }

    private suspend fun applyTileReset(
        jobId: JobId,
        tileId: TileId,
        override: TileOverride?,
        clearOverride: Boolean,
    ) {
        val record = jobRepository.getById(jobId) ?: return
        val updatedTiles = LinkedHashMap(record.tiles)
        val existing = updatedTiles[tileId.value] ?: TileCheckpoint(tileId = tileId)
        val nextOverride = when {
            override != null -> override
            clearOverride -> null
            else -> existing.override
        }
        updatedTiles[tileId.value] = existing.copy(
            status = TileStatus.QUEUED,
            attempts = 0,
            hordeTaskId = null,
            lastError = null,
            override = nextOverride,
        )
        jobRepository.upsert(
            record.copy(
                tiles = updatedTiles,
                updatedAtEpochMs = clock.nowEpochMillis(),
            ),
        )
    }

    private suspend fun stopActiveRun(jobId: JobId) {
        val jobToAwait = stateMutex.withLock {
            activeRunJobs.remove(jobId)
        }
        if (jobToAwait != null && jobToAwait !== coroutineContext[Job]) {
            jobToAwait.cancel()
            withTimeoutOrNull(CANCEL_JOIN_TIMEOUT_MS) {
                jobToAwait.join()
            }
        }
    }

    private suspend fun runTiles(jobId: JobId, targetTileIds: Set<TileId>?) {
        val initial = jobRepository.getById(jobId) ?: return
        val settings = settingsStore.get()
        val apiKey = effectiveApiKey()

        stateMutex.withLock {
            pausedJobIds.remove(jobId)
            cancelledJobIds.remove(jobId)
        }

        val sourceBytes = artifactCache.getBlob(initial.sourceBlobKey)
        if (sourceBytes == null) {
            val failed = initial.copy(status = JobStatus.FAILED, updatedAtEpochMs = clock.nowEpochMillis())
            jobRepository.upsert(failed)
            publishState(failed, lastError = FrankenTileError.DecodeFailed)
            return
        }
        val decodedSource = try {
            imageCodec.decodeRgba(sourceBytes)
        } catch (_: Throwable) {
            val failed = initial.copy(status = JobStatus.FAILED, updatedAtEpochMs = clock.nowEpochMillis())
            jobRepository.upsert(failed)
            publishState(failed, lastError = FrankenTileError.DecodeFailed)
            return
        }

        val preparedSource = if (initial.plan.config.stripTransparentRgb) {
            yield()
            transparentStripper.stripHiddenRgb(decodedSource)
        } else {
            decodedSource
        }

        val tileMap = LinkedHashMap(initial.tiles)
        for (rect in initial.plan.tiles) {
            val existing = tileMap[rect.id.value]
            if (existing == null) {
                tileMap[rect.id.value] = TileCheckpoint(tileId = rect.id)
            } else if ((targetTileIds == null || rect.id in targetTileIds) &&
                (existing.status == TileStatus.FAILED || existing.status == TileStatus.CANCELLED)
            ) {
                tileMap[rect.id.value] = existing.copy(
                    status = TileStatus.QUEUED,
                    attempts = 0,
                    hordeTaskId = null,
                    lastError = null,
                )
            }
        }
        var currentRecord = initial.copy(
            status = JobStatus.RUNNING,
            updatedAtEpochMs = clock.nowEpochMillis(),
            tiles = tileMap,
        )
        jobRepository.upsert(currentRecord)
        publishState(currentRecord, lastError = null)

        backgroundGuard.beginActiveJob(currentRecord.title, 0f)
        if (settings.keepScreenAwake) keepAwake.setEnabled(true)

        val recordMutex = Mutex()
        val semaphore = Semaphore(settings.maxConcurrentTiles.coerceAtLeast(1))
        var lastError: FrankenTileError? = null
        var activePhase = JobPhase.PASS_2_UPSCALE
        var pass1CacheHit = false
        var pass1Done = 0
        var pass1Total = 0

        val tilesToRun = currentRecord.plan.tiles.filter { rect ->
            val cp = currentRecord.tiles[rect.id.value]
            val matchesTarget = targetTileIds == null || rect.id in targetTileIds
            matchesTarget && cp != null && cp.status !in DONE_STATUSES
        }

        val remotePre = (currentRecord.mode as? UpscaleModeConfig.Img2Img)
            ?.preUpscale as? PreUpscaleConfig.RemoteAlchemist
        val useFullSourcePass1 = remotePre != null && canRunFullSourceAlchemist(preparedSource, fullSourceAlchemistPixelLimit)
        var fullSourcePreUpscaled: RawPixelImage? = null
        val pass1CompletedTiles = mutableSetOf<TileId>()
        var pass1PerTileHits = 0

        var registeredJob: Job? = null
        try {
            coroutineScope {
                val scopeJob = coroutineContext[Job]
                val alreadyInterrupted = stateMutex.withLock {
                    if (jobId in pausedJobIds || jobId in cancelledJobIds) {
                        true
                    } else {
                        registeredJob = scopeJob
                        if (scopeJob != null) activeRunJobs[jobId] = scopeJob
                        false
                    }
                }
                if (alreadyInterrupted) return@coroutineScope

                if (remotePre != null && useFullSourcePass1) {
                    activePhase = JobPhase.PASS_1_PRE_UPSCALE
                    pass1Total = 1
                    publishState(
                        currentRecord,
                        lastError = null,
                        activePhase = activePhase,
                        pass1CacheHit = false,
                        pass1CompletedUnits = 0,
                        pass1TotalUnits = 1,
                    )
                    val pass1Outcome = resolvePass1Alchemist(
                        jobId = jobId,
                        scope = FULL_SOURCE_CACHE_SCOPE,
                        imageToUpscale = preparedSource,
                        preConfig = remotePre,
                        recordSnapshot = { recordMutex.withLock { currentRecord } },
                        uploadFormat = currentRecord.plan.config.uploadFormat,
                        uploadQuality = currentRecord.plan.config.uploadQuality,
                        apiKey = apiKey,
                        settings = settings,
                        onUpdateCacheEntry = { key, entry ->
                            recordMutex.withLock {
                                val nextEntries = LinkedHashMap(currentRecord.preUpscaleCacheEntries)
                                nextEntries[key] = entry
                                currentRecord = currentRecord.copy(
                                    preUpscaleCacheEntries = nextEntries,
                                    updatedAtEpochMs = clock.nowEpochMillis(),
                                )
                                jobRepository.upsert(currentRecord)
                            }
                        },
                    )
                    when (pass1Outcome) {
                        is Pass1Outcome.Interrupted -> return@coroutineScope
                        is Pass1Outcome.Failure -> {
                            currentRecord = currentRecord.copy(
                                status = JobStatus.FAILED,
                                updatedAtEpochMs = clock.nowEpochMillis(),
                            )
                            jobRepository.upsert(currentRecord)
                            publishState(
                                currentRecord,
                                lastError = pass1Outcome.error,
                                activePhase = JobPhase.PASS_1_PRE_UPSCALE,
                                pass1CacheHit = false,
                                pass1CompletedUnits = 0,
                                pass1TotalUnits = 1,
                            )
                            return@coroutineScope
                        }
                        is Pass1Outcome.Success -> {
                            fullSourcePreUpscaled = pass1Outcome.image
                            pass1CacheHit = pass1Outcome.cacheHit
                            pass1Done = 1
                            activePhase = JobPhase.PASS_2_UPSCALE
                            publishState(
                                currentRecord,
                                lastError = null,
                                activePhase = activePhase,
                                pass1CacheHit = pass1CacheHit,
                                pass1CompletedUnits = pass1Done,
                                pass1TotalUnits = pass1Total,
                            )
                        }
                    }
                } else if (remotePre != null && tilesToRun.isNotEmpty()) {
                    pass1Total = tilesToRun.size
                    activePhase = JobPhase.PASS_1_PRE_UPSCALE
                    publishState(
                        currentRecord,
                        lastError = null,
                        activePhase = activePhase,
                        pass1CacheHit = false,
                        pass1CompletedUnits = 0,
                        pass1TotalUnits = pass1Total,
                    )
                }

                tilesToRun.map { rect ->
                    async {
                        semaphore.withPermit {
                            if (isInterrupted(jobId)) return@withPermit
                            val outcome = executeTileWithRetry(
                                jobId = jobId,
                                recordSnapshot = { recordMutex.withLock { currentRecord } },
                                rect = rect,
                                preparedSource = preparedSource,
                                fullSourcePreUpscaled = fullSourcePreUpscaled,
                                apiKey = apiKey,
                                settings = settings,
                                onPass1TileComplete = { cacheHit ->
                                    recordMutex.withLock {
                                        if (!useFullSourcePass1 && remotePre != null && pass1CompletedTiles.add(rect.id)) {
                                            pass1Done = pass1CompletedTiles.size
                                            if (cacheHit) pass1PerTileHits++
                                            if (pass1Done >= pass1Total) {
                                                activePhase = JobPhase.PASS_2_UPSCALE
                                                pass1CacheHit = pass1Total > 0 && pass1PerTileHits == pass1Total
                                            }
                                            publishState(
                                                currentRecord,
                                                lastError = lastError,
                                                activePhase = activePhase,
                                                pass1CacheHit = pass1CacheHit,
                                                pass1CompletedUnits = pass1Done,
                                                pass1TotalUnits = pass1Total,
                                            )
                                        }
                                    }
                                },
                                onUpdateCacheEntry = { key, entry ->
                                    recordMutex.withLock {
                                        val nextEntries = LinkedHashMap(currentRecord.preUpscaleCacheEntries)
                                        nextEntries[key] = entry
                                        currentRecord = currentRecord.copy(
                                            preUpscaleCacheEntries = nextEntries,
                                            updatedAtEpochMs = clock.nowEpochMillis(),
                                        )
                                        jobRepository.upsert(currentRecord)
                                    }
                                },
                                onCheckpoint = { updatedCp, error ->
                                    recordMutex.withLock {
                                        val nextTiles = LinkedHashMap(currentRecord.tiles)
                                        nextTiles[rect.id.value] = updatedCp
                                        currentRecord = currentRecord.copy(
                                            tiles = nextTiles,
                                            updatedAtEpochMs = clock.nowEpochMillis(),
                                        )
                                        if (error != null) lastError = error
                                        jobRepository.upsert(currentRecord)
                                        publishState(
                                            currentRecord,
                                            lastError = lastError,
                                            activePhase = activePhase,
                                            pass1CacheHit = pass1CacheHit,
                                            pass1CompletedUnits = pass1Done,
                                            pass1TotalUnits = pass1Total,
                                        )
                                        val done = currentRecord.tiles.values.count { it.status in DONE_STATUSES }
                                        val total = currentRecord.plan.totalTiles.coerceAtLeast(1)
                                        backgroundGuard.updateProgress(
                                            done.toFloat() / total.toFloat(),
                                            "$done / $total tiles",
                                        )
                                    }
                                },
                            )
                            if (outcome != null) {
                                recordMutex.withLock { lastError = outcome }
                            }
                        }
                    }
                }.awaitAll()
            }

            if (isInterrupted(jobId)) return

            val allDone = currentRecord.plan.tiles.all { rect ->
                currentRecord.tiles[rect.id.value]?.status in DONE_STATUSES
            }
            if (allDone && targetTileIds == null) {
                activePhase = JobPhase.STITCHING
                publishState(
                    currentRecord,
                    lastError = lastError,
                    activePhase = activePhase,
                    pass1CacheHit = pass1CacheHit,
                    pass1CompletedUnits = pass1Done,
                    pass1TotalUnits = pass1Total,
                )
                val stitched = stitcher.stitch(
                    plan = currentRecord.plan,
                    tileProvider = { tile ->
                        val blobKey = currentRecord.tiles[tile.id.value]?.resultBlobKey
                            ?: error("Missing tile blob for ${tile.id.value}")
                        val bytes = artifactCache.getBlob(blobKey)
                            ?: error("Blob missing for ${tile.id.value}")
                        imageCodec.decodeRgba(bytes)
                    },
                    sourceReference = decodedSource,
                )
                val outBytes = imageCodec.encode(
                    stitched,
                    currentRecord.plan.config.uploadFormat,
                    currentRecord.plan.config.uploadQuality,
                )
                artifactCache.putBlob(jobOutputBlobKey(jobId), outBytes)

                val blendedTiles = LinkedHashMap(currentRecord.tiles)
                for ((k, cp) in blendedTiles) {
                    if (cp.status == TileStatus.COMPLETED) {
                        blendedTiles[k] = cp.copy(status = TileStatus.BLENDED)
                    }
                }
                currentRecord = currentRecord.copy(
                    status = JobStatus.COMPLETED,
                    tiles = blendedTiles,
                    updatedAtEpochMs = clock.nowEpochMillis(),
                )
            } else {
                val anyFailed = currentRecord.tiles.values.any { it.status == TileStatus.FAILED }
                currentRecord = currentRecord.copy(
                    status = when {
                        anyFailed -> JobStatus.FAILED
                        targetTileIds != null -> JobStatus.IDLE
                        else -> JobStatus.PAUSED
                    },
                    updatedAtEpochMs = clock.nowEpochMillis(),
                )
            }
            jobRepository.upsert(currentRecord)
            publishState(
                currentRecord,
                lastError = lastError,
                activePhase = activePhase,
                pass1CacheHit = pass1CacheHit,
                pass1CompletedUnits = pass1Done,
                pass1TotalUnits = pass1Total,
            )
        } catch (e: CancellationException) {
            if (!isInterrupted(jobId)) throw e
        } finally {
            stateMutex.withLock {
                if (registeredJob != null && activeRunJobs[jobId] === registeredJob) {
                    activeRunJobs.remove(jobId)
                }
            }
            backgroundGuard.endActiveJob()
            keepAwake.setEnabled(false)
        }
    }

    private suspend fun resolvePass1Alchemist(
        jobId: JobId,
        scope: String,
        imageToUpscale: RawPixelImage,
        preConfig: PreUpscaleConfig.RemoteAlchemist,
        recordSnapshot: suspend () -> JobRecord,
        uploadFormat: UploadFormat,
        uploadQuality: Int,
        apiKey: String,
        settings: AppSettings,
        onUpdateCacheEntry: suspend (String, PreUpscaleCacheEntry) -> Unit,
    ): Pass1Outcome {
        val cacheKey = preUpscaleCacheKey(jobId, scope, preConfig.upscaler, preConfig.extraForms)
        val blobKey = "$cacheKey.bin"
        val existingEntry = recordSnapshot().preUpscaleCacheEntries[cacheKey]

        if (existingEntry != null) {
            val cachedBytes = artifactCache.getBlob(existingEntry.blobKey)
            if (cachedBytes != null) {
                val decoded = runCatching { imageCodec.decodeRgba(cachedBytes) }.getOrNull()
                if (decoded != null) {
                    return Pass1Outcome.Success(image = decoded, cacheHit = true)
                }
            }
        }

        val maxAttempts = settings.autoRetryCount + 1
        var attempts = 0
        var taskId = existingEntry?.hordeTaskId

        while (true) {
            if (isInterrupted(jobId)) return Pass1Outcome.Interrupted

            if (taskId == null) {
                if (attempts >= maxAttempts) {
                    return Pass1Outcome.Failure(FrankenTileError.WorkerFaulted("Max retries reached during Pass 1."))
                }
                attempts++
                val encoded = imageCodec.encode(imageToUpscale, uploadFormat, uploadQuality)
                val rawBase64 = FrankenTileBase64.encode(encoded)
                val submitted = hordeClient.submitAlchemist(
                    apiKey = apiKey,
                    rawBase64Image = rawBase64,
                    upscaler = preConfig.upscaler,
                    extraForms = preConfig.extraForms,
                    trustedWorkers = settings.trustedWorkers,
                    slowWorkers = settings.slowWorkers,
                ).getOrElse { throwable ->
                    val err = unwrapError(throwable)
                    if (isRetryable(err) && attempts < maxAttempts) {
                        delayFn(retryDelayMs(err, settings.minPollIntervalMs))
                        continue
                    }
                    return Pass1Outcome.Failure(err)
                }
                taskId = submitted
                onUpdateCacheEntry(cacheKey, PreUpscaleCacheEntry(blobKey = blobKey, hordeTaskId = taskId))
            }

            val pollResult = pollAlchemistInterrogation(
                jobId = jobId,
                taskId = taskId,
                preferredKey = preConfig.upscaler.apiName,
                settings = settings,
            )
            when (pollResult) {
                is PollOutcome.Interrupted -> return Pass1Outcome.Interrupted
                is PollOutcome.Failure -> {
                    onUpdateCacheEntry(cacheKey, PreUpscaleCacheEntry(blobKey = blobKey, hordeTaskId = null))
                    if (isRetryable(pollResult.error) && attempts < maxAttempts) {
                        taskId = null
                        delayFn(retryDelayMs(pollResult.error, settings.minPollIntervalMs))
                        continue
                    }
                    return Pass1Outcome.Failure(pollResult.error)
                }
                is PollOutcome.Success -> {
                    val bytes = fetchResultBytes(pollResult.imageUrlOrBase64).getOrElse { throwable ->
                        val err = unwrapError(throwable)
                        onUpdateCacheEntry(cacheKey, PreUpscaleCacheEntry(blobKey = blobKey, hordeTaskId = null))
                        if (isRetryable(err) && attempts < maxAttempts) {
                            taskId = null
                            delayFn(retryDelayMs(err, settings.minPollIntervalMs))
                            continue
                        }
                        return Pass1Outcome.Failure(err)
                    }
                    val decoded = runCatching { imageCodec.decodeRgba(bytes) }.getOrElse {
                        return Pass1Outcome.Failure(FrankenTileError.DecodeFailed)
                    }
                    artifactCache.putBlob(blobKey, bytes)
                    onUpdateCacheEntry(
                        cacheKey,
                        PreUpscaleCacheEntry(
                            blobKey = blobKey,
                            hordeTaskId = null,
                            width = decoded.width,
                            height = decoded.height,
                        ),
                    )
                    return Pass1Outcome.Success(image = decoded, cacheHit = false)
                }
            }
        }
    }

    private suspend fun executeTileWithRetry(
        jobId: JobId,
        recordSnapshot: suspend () -> JobRecord,
        rect: TileRect,
        preparedSource: RawPixelImage,
        fullSourcePreUpscaled: RawPixelImage?,
        apiKey: String,
        settings: AppSettings,
        onPass1TileComplete: suspend (cacheHit: Boolean) -> Unit,
        onUpdateCacheEntry: suspend (String, PreUpscaleCacheEntry) -> Unit,
        onCheckpoint: suspend (TileCheckpoint, FrankenTileError?) -> Unit,
    ): FrankenTileError? {
        val initialRecord = recordSnapshot()
        var cp = initialRecord.tiles[rect.id.value] ?: TileCheckpoint(tileId = rect.id)
        val maxAttempts = settings.autoRetryCount + 1
        var lastPrep: PreUpscalePreparation? = null
        var lastReconcileFilter: LocalResizeFilter = LocalResizeFilter.BICUBIC_CATMULL_ROM

        while (true) {
            if (isInterrupted(jobId)) return null
            val record = recordSnapshot()

            // Reuse existing Horde task ID on resume without resubmitting.
            var taskId = cp.hordeTaskId
            val startedAtMs = clock.nowEpochMillis()
            if (taskId == null) {
                if (cp.attempts >= maxAttempts) {
                    val failed = cp.copy(status = TileStatus.FAILED)
                    onCheckpoint(failed, FrankenTileError.WorkerFaulted(cp.lastError ?: "Max retries reached."))
                    return FrankenTileError.WorkerFaulted(cp.lastError ?: "Max retries reached.")
                }

                cp = cp.copy(status = TileStatus.SUBMITTING, attempts = cp.attempts + 1, lastError = null)
                onCheckpoint(cp, null)

                yield()
                val uploadSpec = try {
                    prepareTileForUpload(
                        jobId = jobId,
                        recordSnapshot = recordSnapshot,
                        rect = rect,
                        preparedSource = preparedSource,
                        fullSourcePreUpscaled = fullSourcePreUpscaled,
                        apiKey = apiKey,
                        settings = settings,
                        onPass1TileComplete = onPass1TileComplete,
                        onUpdateCacheEntry = onUpdateCacheEntry,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    val err = FrankenTileError.InvalidDimensions(e.message ?: "Pre-upscale failed.")
                    cp = cp.copy(status = TileStatus.FAILED, hordeTaskId = null, lastError = err.toReadableMessage())
                    onCheckpoint(cp, err)
                    return err
                }
                when (uploadSpec) {
                    is UploadSpecOutcome.Interrupted -> return null
                    is UploadSpecOutcome.Failure -> {
                        cp = cp.copy(status = TileStatus.FAILED, hordeTaskId = null, lastError = uploadSpec.error.toReadableMessage())
                        onCheckpoint(cp, uploadSpec.error)
                        return uploadSpec.error
                    }
                    is UploadSpecOutcome.Ready -> {
                        lastPrep = uploadSpec.prep
                        lastReconcileFilter = uploadSpec.reconcileFilter
                        yield()
                        val encodedTile = imageCodec.encode(
                            uploadSpec.uploadImage,
                            record.plan.config.uploadFormat,
                            record.plan.config.uploadQuality,
                        )
                        yield()
                        val rawBase64 = FrankenTileBase64.encode(encodedTile)

                        val submitResult = when (val mode = record.mode) {
                            is UpscaleModeConfig.Alchemist -> hordeClient.submitAlchemist(
                                apiKey = apiKey,
                                rawBase64Image = rawBase64,
                                upscaler = cp.override?.upscaler ?: mode.upscaler,
                                extraForms = mode.extraForms,
                                trustedWorkers = settings.trustedWorkers,
                                slowWorkers = settings.slowWorkers,
                            )
                            is UpscaleModeConfig.Img2Img -> {
                                val effectiveMode = cp.override?.denoisingStrength?.let {
                                    mode.copy(denoisingStrength = it)
                                } ?: mode
                                val seed = cp.override?.seed ?: if (mode.useSharedSeed) mode.sharedSeed else ""
                                hordeClient.submitImg2Img(
                                    apiKey = apiKey,
                                    rawBase64Image = rawBase64,
                                    width = uploadSpec.requestWidth,
                                    height = uploadSpec.requestHeight,
                                    mode = effectiveMode,
                                    seed = seed,
                                    trustedWorkers = settings.trustedWorkers,
                                    slowWorkers = settings.slowWorkers,
                                )
                            }
                        }

                        val submitted = submitResult.getOrElse { throwable ->
                            val err = unwrapError(throwable)
                            if (isRetryable(err) && cp.attempts < maxAttempts) {
                                cp = cp.copy(status = TileStatus.QUEUED, hordeTaskId = null, lastError = err.toReadableMessage())
                                onCheckpoint(cp, err)
                                delayFn(retryDelayMs(err, settings.minPollIntervalMs))
                                continue
                            } else {
                                cp = cp.copy(status = TileStatus.FAILED, hordeTaskId = null, lastError = err.toReadableMessage())
                                onCheckpoint(cp, err)
                                return err
                            }
                        }
                        taskId = submitted
                        cp = cp.copy(status = TileStatus.PENDING, hordeTaskId = taskId, lastError = null)
                        onCheckpoint(cp, null)
                    }
                }
            } else {
                // Reconstruct expected prep geometry on resume (when Pass-2 taskId already existed).
                val reconstructed = reconstructPreUpscalePrep(
                    record = record,
                    rect = rect,
                    sourceWidth = preparedSource.width,
                    sourceHeight = preparedSource.height,
                )
                if (reconstructed != null) {
                    lastPrep = reconstructed.first
                    lastReconcileFilter = reconstructed.second
                }
                onPass1TileComplete(true)
            }

            // Poll existing task ID until done/faulted/cancelled or interrupted.
            val pollResult = pollUntilComplete(
                jobId = jobId,
                taskId = taskId,
                record = record,
                override = cp.override,
                settings = settings,
            )

            when (pollResult) {
                is PollOutcome.Interrupted -> return null
                is PollOutcome.Success -> {
                    cp = cp.copy(status = TileStatus.DOWNLOADING)
                    onCheckpoint(cp, null)
                    val rawBytes = fetchResultBytes(pollResult.imageUrlOrBase64).getOrElse { throwable ->
                        val err = unwrapError(throwable)
                        if (isRetryable(err) && cp.attempts < maxAttempts) {
                            cp = cp.copy(status = TileStatus.QUEUED, hordeTaskId = null, lastError = err.toReadableMessage())
                            onCheckpoint(cp, err)
                            delayFn(retryDelayMs(err, settings.minPollIntervalMs))
                            continue
                        }
                        cp = cp.copy(status = TileStatus.FAILED, hordeTaskId = null, lastError = err.toReadableMessage())
                        onCheckpoint(cp, err)
                        return err
                    }
                    val finalBytes = alignReturnedTileBytes(
                        rawBytes = rawBytes,
                        record = record,
                        rect = rect,
                        prep = lastPrep,
                        reconcileFilter = lastReconcileFilter,
                    ).getOrElse {
                        val err = FrankenTileError.DecodeFailed
                        cp = cp.copy(status = TileStatus.FAILED, hordeTaskId = null, lastError = err.toReadableMessage())
                        onCheckpoint(cp, err)
                        return err
                    }
                    val blobKey = tileResultBlobKey(jobId, rect.id)
                    artifactCache.putBlob(blobKey, finalBytes)
                    cp = cp.copy(
                        status = TileStatus.COMPLETED,
                        resultBlobKey = blobKey,
                        workerName = pollResult.workerName,
                        latencyMs = (clock.nowEpochMillis() - startedAtMs).coerceAtLeast(0L),
                        lastError = null,
                    )
                    onCheckpoint(cp, null)
                    return null
                }
                is PollOutcome.Failure -> {
                    if (isRetryable(pollResult.error) && cp.attempts < maxAttempts) {
                        cp = cp.copy(status = TileStatus.QUEUED, hordeTaskId = null, lastError = pollResult.error.toReadableMessage())
                        onCheckpoint(cp, pollResult.error)
                        delayFn(retryDelayMs(pollResult.error, settings.minPollIntervalMs))
                        continue
                    }
                    cp = cp.copy(status = TileStatus.FAILED, hordeTaskId = null, lastError = pollResult.error.toReadableMessage())
                    onCheckpoint(cp, pollResult.error)
                    return pollResult.error
                }
            }
        }
    }

    private suspend fun prepareTileForUpload(
        jobId: JobId,
        recordSnapshot: suspend () -> JobRecord,
        rect: TileRect,
        preparedSource: RawPixelImage,
        fullSourcePreUpscaled: RawPixelImage?,
        apiKey: String,
        settings: AppSettings,
        onPass1TileComplete: suspend (cacheHit: Boolean) -> Unit,
        onUpdateCacheEntry: suspend (String, PreUpscaleCacheEntry) -> Unit,
    ): UploadSpecOutcome {
        val record = recordSnapshot()
        val mode = record.mode
        val edgePaddingMode = record.plan.config.edgePaddingMode

        if (mode !is UpscaleModeConfig.Img2Img || mode.preUpscale is PreUpscaleConfig.None) {
            val tileImage = edgePadder.extractAndPad(preparedSource, rect, edgePaddingMode)
            return UploadSpecOutcome.Ready(
                uploadImage = tileImage,
                requestWidth = rect.effectiveRequestWidth,
                requestHeight = rect.effectiveRequestHeight,
                prep = null,
                reconcileFilter = LocalResizeFilter.BICUBIC_CATMULL_ROM,
            )
        }

        return when (val pre = mode.preUpscale) {
            PreUpscaleConfig.None -> error("Unreachable")
            is PreUpscaleConfig.Local -> {
                val tileCrop = PreUpscalePipeline.cropRegion(
                    preparedSource,
                    rect.srcX,
                    rect.srcY,
                    rect.srcWidth,
                    rect.srcHeight,
                )
                val upscaled = if (pre.filter.supportedFactors.isNotEmpty()) {
                    val factor = PreUpscalePipeline.effectivePixelArtFactor(pre.filter, pre.pixelArtScale)
                    LocalResampler.scaleExactPixelArt(tileCrop, pre.filter, factor)
                } else {
                    LocalResampler.resize(
                        source = tileCrop,
                        targetWidth = rect.targetWidth,
                        targetHeight = rect.targetHeight,
                        filter = pre.filter,
                        pixelArtScale = pre.pixelArtScale,
                        reconcileFilter = pre.reconcileFilter,
                    )
                }
                val prep = PreUpscalePipeline.prepareForI2i(
                    preUpscaledTile = upscaled,
                    targetWidth = rect.targetWidth,
                    targetHeight = rect.targetHeight,
                    edgePaddingMode = edgePaddingMode,
                    strategy = pre.mismatchStrategy,
                    reconcileFilter = pre.reconcileFilter,
                    unsharpMask = mode.unsharpMask,
                )
                UploadSpecOutcome.Ready(
                    uploadImage = prep.uploadTile,
                    requestWidth = prep.requestWidth,
                    requestHeight = prep.requestHeight,
                    prep = prep,
                    reconcileFilter = pre.reconcileFilter,
                )
            }
            is PreUpscaleConfig.RemoteAlchemist -> {
                val tilePre = if (fullSourcePreUpscaled != null) {
                    val bounds = fullSourceTileBounds(
                        fullWidth = fullSourcePreUpscaled.width,
                        fullHeight = fullSourcePreUpscaled.height,
                        sourceWidth = preparedSource.width,
                        sourceHeight = preparedSource.height,
                        rect = rect,
                    )
                    PreUpscalePipeline.cropRegion(fullSourcePreUpscaled, bounds[0], bounds[1], bounds[2], bounds[3])
                } else {
                    val tileCrop = PreUpscalePipeline.cropRegion(
                        preparedSource,
                        rect.srcX,
                        rect.srcY,
                        rect.srcWidth,
                        rect.srcHeight,
                    )
                    when (val outcome = resolvePass1Alchemist(
                        jobId = jobId,
                        scope = rect.id.value,
                        imageToUpscale = tileCrop,
                        preConfig = pre,
                        recordSnapshot = recordSnapshot,
                        uploadFormat = record.plan.config.uploadFormat,
                        uploadQuality = record.plan.config.uploadQuality,
                        apiKey = apiKey,
                        settings = settings,
                        onUpdateCacheEntry = onUpdateCacheEntry,
                    )) {
                        is Pass1Outcome.Interrupted -> return UploadSpecOutcome.Interrupted
                        is Pass1Outcome.Failure -> return UploadSpecOutcome.Failure(outcome.error)
                        is Pass1Outcome.Success -> {
                            onPass1TileComplete(outcome.cacheHit)
                            outcome.image
                        }
                    }
                }
                val prep = PreUpscalePipeline.prepareForI2i(
                    preUpscaledTile = tilePre,
                    targetWidth = rect.targetWidth,
                    targetHeight = rect.targetHeight,
                    edgePaddingMode = edgePaddingMode,
                    strategy = pre.mismatchStrategy,
                    reconcileFilter = pre.reconcileFilter,
                    unsharpMask = mode.unsharpMask,
                )
                UploadSpecOutcome.Ready(
                    uploadImage = prep.uploadTile,
                    requestWidth = prep.requestWidth,
                    requestHeight = prep.requestHeight,
                    prep = prep,
                    reconcileFilter = pre.reconcileFilter,
                )
            }
        }
    }

    private suspend fun alignReturnedTileBytes(
        rawBytes: ByteArray,
        record: JobRecord,
        rect: TileRect,
        prep: PreUpscalePreparation?,
        reconcileFilter: LocalResizeFilter,
    ): Result<ByteArray> {
        if (prep == null || (!prep.hasPadding && prep.usedStrategy == null)) {
            return Result.success(rawBytes)
        }
        return try {
            val decoded = imageCodec.decodeRgba(rawBytes)
            val cropped = PreUpscalePipeline.cropAndReconcileReturnedTile(
                raw = decoded,
                prep = prep,
                targetWidth = rect.targetWidth,
                targetHeight = rect.targetHeight,
                reconcileFilter = reconcileFilter,
            )
            Result.success(
                imageCodec.encode(
                    cropped,
                    record.plan.config.uploadFormat,
                    record.plan.config.uploadQuality,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun reconstructPreUpscalePrep(
        record: JobRecord,
        rect: TileRect,
        sourceWidth: Int,
        sourceHeight: Int,
    ): Pair<PreUpscalePreparation, LocalResizeFilter>? {
        val mode = record.mode as? UpscaleModeConfig.Img2Img ?: return null
        val pre = mode.preUpscale
        val preW: Int
        val preH: Int
        val strategy: ScaleMismatchStrategy
        val reconcileFilter: LocalResizeFilter
        when (pre) {
            PreUpscaleConfig.None -> return null
            is PreUpscaleConfig.Local -> {
                if (pre.filter.supportedFactors.isNotEmpty()) {
                    val factor = PreUpscalePipeline.effectivePixelArtFactor(pre.filter, pre.pixelArtScale)
                    preW = rect.srcWidth * factor
                    preH = rect.srcHeight * factor
                } else {
                    preW = rect.targetWidth
                    preH = rect.targetHeight
                }
                strategy = pre.mismatchStrategy
                reconcileFilter = pre.reconcileFilter
            }
            is PreUpscaleConfig.RemoteAlchemist -> {
                val fullKey = preUpscaleCacheKey(record.id, FULL_SOURCE_CACHE_SCOPE, pre.upscaler, pre.extraForms)
                val fullEntry = record.preUpscaleCacheEntries[fullKey]?.takeIf { it.width > 0 && it.height > 0 }
                if (fullEntry != null && sourceWidth > 0 && sourceHeight > 0) {
                    val bounds = fullSourceTileBounds(
                        fullWidth = fullEntry.width,
                        fullHeight = fullEntry.height,
                        sourceWidth = sourceWidth,
                        sourceHeight = sourceHeight,
                        rect = rect,
                    )
                    preW = bounds[2]
                    preH = bounds[3]
                } else {
                    val tileKey = preUpscaleCacheKey(record.id, rect.id.value, pre.upscaler, pre.extraForms)
                    val tileEntry = record.preUpscaleCacheEntries[tileKey]?.takeIf { it.width > 0 && it.height > 0 }
                    if (tileEntry != null) {
                        preW = tileEntry.width
                        preH = tileEntry.height
                    } else {
                        preW = rect.srcWidth * pre.upscaler.scaleFactor
                        preH = rect.srcHeight * pre.upscaler.scaleFactor
                    }
                }
                strategy = pre.mismatchStrategy
                reconcileFilter = pre.reconcileFilter
            }
        }

        val mismatch = PreUpscalePipeline.hasScaleMismatch(preW, preH, rect.targetWidth, rect.targetHeight)
        val contentW: Int
        val contentH: Int
        val usedStrategy: ScaleMismatchStrategy?
        val requestW: Int
        val requestH: Int
        if (!mismatch) {
            contentW = preW
            contentH = preH
            usedStrategy = null
            requestW = ceilTo64(contentW)
            requestH = ceilTo64(contentH)
        } else {
            when (strategy) {
                ScaleMismatchStrategy.RESIZE_BEFORE_I2I -> {
                    contentW = rect.targetWidth
                    contentH = rect.targetHeight
                    usedStrategy = ScaleMismatchStrategy.RESIZE_BEFORE_I2I
                    requestW = ceilTo64(contentW)
                    requestH = ceilTo64(contentH)
                }
                ScaleMismatchStrategy.I2I_AT_NATIVE_THEN_RESIZE -> {
                    contentW = preW
                    contentH = preH
                    usedStrategy = ScaleMismatchStrategy.I2I_AT_NATIVE_THEN_RESIZE
                    requestW = ceilTo64(preW)
                    requestH = ceilTo64(preH)
                }
                ScaleMismatchStrategy.SERVER_LATENT_RESIZE -> {
                    contentW = preW
                    contentH = preH
                    usedStrategy = ScaleMismatchStrategy.SERVER_LATENT_RESIZE
                    requestW = ceilTo64(rect.targetWidth)
                        .coerceIn(MULTIPLE_OF_64, AppSettings.MAX_I2I_OUTPUT_DIMENSION)
                    requestH = ceilTo64(rect.targetHeight)
                        .coerceIn(MULTIPLE_OF_64, AppSettings.MAX_I2I_OUTPUT_DIMENSION)
                }
            }
        }
        val paddedW = ceilTo64(contentW)
        val paddedH = ceilTo64(contentH)
        val prep = PreUpscalePreparation(
            uploadTile = RawPixelImage(width = paddedW, height = paddedH, rgba = ByteArray(0), hasAlpha = false),
            contentWidth = contentW,
            contentHeight = contentH,
            requestWidth = requestW,
            requestHeight = requestH,
            padLeft = 0,
            padTop = 0,
            padRight = (paddedW - contentW).coerceAtLeast(0),
            padBottom = (paddedH - contentH).coerceAtLeast(0),
            usedStrategy = usedStrategy,
        )
        return prep to reconcileFilter
    }

    private fun ceilTo64(value: Int): Int =
        ((value.coerceAtLeast(1) + MULTIPLE_OF_64 - 1) / MULTIPLE_OF_64) * MULTIPLE_OF_64

    private fun fullSourceTileBounds(
        fullWidth: Int,
        fullHeight: Int,
        sourceWidth: Int,
        sourceHeight: Int,
        rect: TileRect,
    ): IntArray {
        val sx = fullWidth.toDouble() / sourceWidth.coerceAtLeast(1).toDouble()
        val sy = fullHeight.toDouble() / sourceHeight.coerceAtLeast(1).toDouble()
        val cx = (rect.srcX * sx).roundToInt().coerceIn(0, (fullWidth - 1).coerceAtLeast(0))
        val cy = (rect.srcY * sy).roundToInt().coerceIn(0, (fullHeight - 1).coerceAtLeast(0))
        val endX = ((rect.srcX + rect.srcWidth) * sx).roundToInt().coerceIn(cx + 1, fullWidth)
        val endY = ((rect.srcY + rect.srcHeight) * sy).roundToInt().coerceIn(cy + 1, fullHeight)
        return intArrayOf(cx, cy, (endX - cx).coerceAtLeast(1), (endY - cy).coerceAtLeast(1))
    }

    private suspend fun pollAlchemistInterrogation(
        jobId: JobId,
        taskId: HordeTaskId,
        preferredKey: String,
        settings: AppSettings,
    ): PollOutcome = pollWithRetry(jobId, settings) {
        val result = hordeClient.getInterrogationStatus(taskId).getOrElse { throw it }
        when (result.state) {
            InterrogationState.DONE, InterrogationState.PARTIAL -> {
                val ref = extractAlchemistImage(result, preferredKey)
                    ?: return@pollWithRetry PollOutcome.Failure(
                        FrankenTileError.WorkerFaulted("Alchemist returned no image."),
                    )
                PollOutcome.Success(imageUrlOrBase64 = ref, workerName = null)
            }
            InterrogationState.FAULTED ->
                PollOutcome.Failure(FrankenTileError.WorkerFaulted("Alchemist task faulted."))
            InterrogationState.CANCELLED ->
                PollOutcome.Failure(FrankenTileError.Cancelled)
            InterrogationState.WAITING, InterrogationState.PROCESSING -> null
        }
    }

    private suspend fun pollUntilComplete(
        jobId: JobId,
        taskId: HordeTaskId,
        record: JobRecord,
        override: TileOverride?,
        settings: AppSettings,
    ): PollOutcome {
        val mode = record.mode
        if (mode is UpscaleModeConfig.Alchemist) {
            return pollAlchemistInterrogation(
                jobId = jobId,
                taskId = taskId,
                preferredKey = (override?.upscaler ?: mode.upscaler).apiName,
                settings = settings,
            )
        }

        return pollWithRetry(jobId, settings) {
            val check = hordeClient.checkGeneration(taskId).getOrElse { throw it }
            when {
                check.faulted -> PollOutcome.Failure(FrankenTileError.WorkerFaulted("img2img task faulted."))
                !check.done -> null
                else -> {
                    val images = hordeClient.getGenerationStatus(taskId).getOrElse { throw it }
                    val first = images.firstOrNull()
                        ?: return@pollWithRetry PollOutcome.Failure(
                            FrankenTileError.WorkerFaulted("img2img returned no image."),
                        )
                    PollOutcome.Success(
                        imageUrlOrBase64 = first.imageUrlOrBase64,
                        workerName = first.workerName,
                    )
                }
            }
        }
    }

    private suspend fun pollWithRetry(
        jobId: JobId,
        settings: AppSettings,
        step: suspend () -> PollOutcome?,
    ): PollOutcome {
        var waitMs = settings.minPollIntervalMs.coerceAtLeast(100L)
        val maxWaitMs = settings.maxPollIntervalMs.coerceAtLeast(waitMs)
        val maxConsecutivePollErrors = max(MIN_CONSECUTIVE_POLL_ERRORS, settings.autoRetryCount + 1)
        var consecutivePollErrors = 0

        while (true) {
            if (isInterrupted(jobId)) return PollOutcome.Interrupted
            val outcome = try {
                step()
            } catch (e: CancellationException) {
                throw e
            } catch (throwable: Throwable) {
                val err = unwrapError(throwable)
                if (isTransientPollError(err) && consecutivePollErrors < maxConsecutivePollErrors) {
                    consecutivePollErrors++
                    delayFn(retryDelayMs(err, waitMs))
                    waitMs = min(maxWaitMs, (waitMs * 3L) / 2L)
                    continue
                }
                return PollOutcome.Failure(err)
            }
            consecutivePollErrors = 0
            if (outcome != null) return outcome
            delayFn(waitMs)
            waitMs = min(maxWaitMs, (waitMs * 3L) / 2L)
        }
    }

    private fun extractAlchemistImage(
        result: InterrogationResult,
        preferredKey: String?,
    ): String? =
        (preferredKey?.let { result.resultImageUrlsOrBase64[it] })
            ?: result.resultImageUrlsOrBase64.values.firstOrNull()

    private fun extractAlchemistImage(
        result: InterrogationResult,
        mode: UpscaleModeConfig.Alchemist,
        override: TileOverride?,
    ): String? = extractAlchemistImage(result, (override?.upscaler ?: mode.upscaler).apiName)

    private suspend fun fetchResultBytes(urlOrBase64: String): Result<ByteArray> {
        val trimmed = urlOrBase64.trim()
        return if (trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)
        ) {
            hordeClient.downloadBytes(trimmed)
        } else {
            val cleaned = FrankenTileBase64.stripDataUrlPrefix(trimmed)
            runCatching { FrankenTileBase64.decode(cleaned) }
        }
    }

    private suspend fun effectiveApiKey(): String =
        secureKeyStore.readApiKey()?.trim()?.takeIf { it.isNotEmpty() } ?: AppSettings.ANONYMOUS_API_KEY

    private suspend fun isInterrupted(jobId: JobId): Boolean =
        stateMutex.withLock { jobId in pausedJobIds || jobId in cancelledJobIds }

    private fun isRetryable(error: FrankenTileError): Boolean = when (error) {
        is FrankenTileError.Network,
        is FrankenTileError.RateLimited,
        is FrankenTileError.WorkerFaulted,
        -> true
        is FrankenTileError.BadRequest,
        FrankenTileError.InvalidApiKey,
        FrankenTileError.InsufficientKudos,
        is FrankenTileError.NoActiveWorkers,
        is FrankenTileError.InvalidDimensions,
        is FrankenTileError.InvalidEndpointUrl,
        FrankenTileError.TaskExpired,
        FrankenTileError.DecodeFailed,
        FrankenTileError.StorageFull,
        FrankenTileError.CorsOrBlockedHint,
        FrankenTileError.Cancelled,
        -> false
    }

    private fun isTransientPollError(error: FrankenTileError): Boolean = when (error) {
        is FrankenTileError.Network,
        is FrankenTileError.RateLimited,
        -> true
        else -> false
    }

    private fun retryDelayMs(error: FrankenTileError, fallbackMs: Long): Long = when (error) {
        is FrankenTileError.RateLimited -> max(error.retryAfterMs.coerceAtLeast(0L), fallbackMs)
        else -> fallbackMs
    }

    private fun unwrapError(throwable: Throwable): FrankenTileError =
        (throwable as? HordeCallException)?.error
            ?: FrankenTileError.Network(throwable.message ?: "Unexpected error")

    private fun publishState(
        record: JobRecord,
        lastError: FrankenTileError?,
        activePhase: JobPhase = JobPhase.PASS_2_UPSCALE,
        pass1CacheHit: Boolean = false,
        pass1CompletedUnits: Int = 0,
        pass1TotalUnits: Int = 0,
    ) {
        val statuses = record.tiles.values.associate { it.tileId to it.status }
        val completed = statuses.values.count { it in DONE_STATUSES }
        val failed = statuses.values.count { it == TileStatus.FAILED }
        _activeJobState.value = ActiveJobState(
            jobId = record.id,
            status = record.status,
            totalTiles = record.plan.totalTiles,
            completedTiles = completed,
            failedTiles = failed,
            tileStatuses = statuses,
            rateLimitState = hordeClient.rateLimitState.value,
            lastError = lastError,
            activePhase = activePhase,
            pass1CacheHit = pass1CacheHit,
            pass1CompletedUnits = pass1CompletedUnits,
            pass1TotalUnits = pass1TotalUnits,
        )
    }

    private sealed interface PollOutcome {
        data class Success(val imageUrlOrBase64: String, val workerName: String?) : PollOutcome
        data class Failure(val error: FrankenTileError) : PollOutcome
        data object Interrupted : PollOutcome
    }

    private sealed interface Pass1Outcome {
        data class Success(val image: RawPixelImage, val cacheHit: Boolean) : Pass1Outcome
        data class Failure(val error: FrankenTileError) : Pass1Outcome
        data object Interrupted : Pass1Outcome
    }

    private sealed interface UploadSpecOutcome {
        data class Ready(
            val uploadImage: RawPixelImage,
            val requestWidth: Int,
            val requestHeight: Int,
            val prep: PreUpscalePreparation?,
            val reconcileFilter: LocalResizeFilter,
        ) : UploadSpecOutcome
        data class Failure(val error: FrankenTileError) : UploadSpecOutcome
        data object Interrupted : UploadSpecOutcome
    }

    companion object {
        private const val CANCEL_JOIN_TIMEOUT_MS = 5_000L
        private const val MIN_CONSECUTIVE_POLL_ERRORS = 3
        private const val MULTIPLE_OF_64 = 64
        private const val FULL_SOURCE_CACHE_SCOPE = "full"
        private val DONE_STATUSES = setOf(TileStatus.COMPLETED, TileStatus.BLENDED)
        private val ACTIVE_REMOTE_STATUSES = setOf(TileStatus.PENDING, TileStatus.DOWNLOADING)

        fun tileResultBlobKey(jobId: JobId, tileId: TileId): String =
            "job/${jobId.value}/tile/${tileId.value}.bin"

        fun jobOutputBlobKey(jobId: JobId): String =
            "job/${jobId.value}/output.bin"

        fun canRunFullSourceAlchemist(
            source: RawPixelImage,
            pixelLimit: Long = AppSettings.MAX_ALCHEMIST_PIXELS.toLong(),
        ): Boolean {
            val pixels = source.width.toLong() * source.height.toLong()
            if (pixels > pixelLimit) return false
            val cols = (source.width + 511) / 512
            val rows = (source.height + 511) / 512
            return cols * rows <= AppSettings.MAX_ALCHEMIST_SERVER_TILES
        }

        fun activePass1CacheKey(record: JobRecord): String? {
            val mode = record.mode as? UpscaleModeConfig.Img2Img ?: return null
            val pre = mode.preUpscale as? PreUpscaleConfig.RemoteAlchemist ?: return null
            return preUpscaleCacheKey(record.id, FULL_SOURCE_CACHE_SCOPE, pre.upscaler, pre.extraForms)
        }

        fun activePass1CacheKeys(record: JobRecord): List<String> {
            val mode = record.mode as? UpscaleModeConfig.Img2Img ?: return emptyList()
            val pre = mode.preUpscale as? PreUpscaleConfig.RemoteAlchemist ?: return emptyList()
            val sentinel = "__SCOPE_SENTINEL__"
            val template = preUpscaleCacheKey(record.id, sentinel, pre.upscaler, pre.extraForms)
            val prefix = template.substringBefore(sentinel)
            val suffix = template.substringAfter(sentinel)
            return buildSet {
                add(preUpscaleCacheKey(record.id, FULL_SOURCE_CACHE_SCOPE, pre.upscaler, pre.extraForms))
                record.plan.tiles.forEach { tile ->
                    add(preUpscaleCacheKey(record.id, tile.id.value, pre.upscaler, pre.extraForms))
                }
                record.preUpscaleCacheEntries.keys.forEach { existingKey ->
                    if (existingKey.startsWith(prefix) && existingKey.endsWith(suffix)) {
                        add(existingKey)
                    }
                }
            }.toList()
        }
    }
}
