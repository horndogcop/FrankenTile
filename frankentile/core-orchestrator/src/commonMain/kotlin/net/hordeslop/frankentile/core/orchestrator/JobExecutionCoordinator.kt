// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.orchestrator

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.yield
import net.hordeslop.frankentile.core.imaging.LocalResampler
import net.hordeslop.frankentile.core.imaging.PreUpscalePipeline
import net.hordeslop.frankentile.core.imaging.StreamingStitcher
import net.hordeslop.frankentile.core.imaging.TilePlanner
import net.hordeslop.frankentile.core.imaging.TransparentPixelStripper
import net.hordeslop.frankentile.core.imaging.UnsharpMask
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.FrankenTileError
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.PreUpscaleConfig
import net.hordeslop.frankentile.core.model.ScaleMismatchStrategy
import net.hordeslop.frankentile.core.model.TileId
import net.hordeslop.frankentile.core.model.TilePlan
import net.hordeslop.frankentile.core.model.TileRect
import net.hordeslop.frankentile.core.model.TileStatus
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.ceilToMultiple
import net.hordeslop.frankentile.core.model.preUpscaleCacheKey
import net.hordeslop.frankentile.core.model.runSuspendCatching
import net.hordeslop.frankentile.core.persistence.ArtifactCache
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.core.persistence.JobRepository
import net.hordeslop.frankentile.core.persistence.PreUpscaleCacheEntry
import net.hordeslop.frankentile.core.persistence.SettingsStore
import net.hordeslop.frankentile.core.persistence.TileCheckpoint
import net.hordeslop.frankentile.core.platform.BackgroundGuard
import net.hordeslop.frankentile.core.platform.ImageCodec
import net.hordeslop.frankentile.core.platform.KeepAwake
import net.hordeslop.frankentile.core.platform.PlatformClock
import net.hordeslop.frankentile.core.platform.RawPixelImage
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

internal class JobExecutionCoordinator(
    private val jobRepository: JobRepository,
    private val settingsStore: SettingsStore,
    private val artifactCache: ArtifactCache,
    private val imageCodec: ImageCodec,
    private val backgroundGuard: BackgroundGuard,
    private val keepAwake: KeepAwake,
    private val clock: PlatformClock,
    private val transparentStripper: TransparentPixelStripper,
    private val pass1Executor: Pass1PreUpscaleExecutor,
    private val tileRunner: TileExecutionRunner,
    private val stitchingHelper: JobStitchingHelper,
    private val tilePlanner: TilePlanner,
    private val stitcher: StreamingStitcher,
    private val fullSourceAlchemistPixelLimit: Long,
    private val maxWorkerI2iDimension: Int? = null,
    private val clearInterruptFlags: suspend (JobId) -> Unit,
    private val registerRunJob: suspend (JobId, Job?) -> Boolean,
    private val unregisterRunJob: suspend (JobId, Job?) -> Unit,
    private val isInterrupted: suspend (JobId) -> Boolean,
    private val effectiveApiKey: suspend () -> String,
    private val onPublish: (
        record: JobRecord,
        lastError: FrankenTileError?,
        activePhase: JobPhase,
        pass1CacheHit: Boolean,
        pass1CompletedUnits: Int,
        pass1TotalUnits: Int,
    ) -> Unit,
) {
    private data class ResplitResult(
        val record: JobRecord,
        val image: RawPixelImage,
    )

    suspend fun runTiles(jobId: JobId, targetTileIds: Set<TileId>?) {
        val initial = jobRepository.getById(jobId) ?: return
        val settings = settingsStore.get()
        val apiKey = effectiveApiKey()

        clearInterruptFlags(jobId)

        val sourceBytes = artifactCache.getBlob(initial.sourceBlobKey)
        if (sourceBytes == null) {
            failJobDecode(initial)
            return
        }
        val decodedSource = runSuspendCatching { imageCodec.decodeRgba(sourceBytes) }.getOrElse {
            failJobDecode(initial)
            return
        }

        val preparedSource = if (initial.plan.config.stripTransparentRgb) {
            yield()
            transparentStripper.stripHiddenRgb(decodedSource)
        } else {
            decodedSource
        }

        var pass2SourceImage: RawPixelImage? = null
        val existingPass2Plan = initial.pass2Plan
        val existingPass2BlobKey = initial.pass2SourceBlobKey
        if (existingPass2Plan != null && existingPass2BlobKey != null) {
            val cachedBytes = artifactCache.getBlob(existingPass2BlobKey)
            if (cachedBytes != null) {
                pass2SourceImage = runSuspendCatching { imageCodec.decodeRgba(cachedBytes) }.getOrNull()
            }
        }

        val baseRecord = if (existingPass2Plan != null && pass2SourceImage == null) {
            val resetTiles = initial.plan.tiles.associate { rect ->
                rect.id.value to TileCheckpoint(tileId = rect.id)
            }
            initial.copy(
                pass2Plan = null,
                pass2SourceBlobKey = null,
                tiles = resetTiles,
            )
        } else {
            initial
        }

        val tileMap = LinkedHashMap(baseRecord.tiles)
        for (rect in baseRecord.effectivePlan.tiles) {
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
        var currentRecord = baseRecord.copy(
            status = JobStatus.RUNNING,
            updatedAtEpochMs = clock.nowEpochMillis(),
            tiles = tileMap,
        )
        jobRepository.upsert(currentRecord)
        onPublish(currentRecord, null, JobPhase.PASS_2_UPSCALE, false, 0, 0)

        backgroundGuard.beginActiveJob(currentRecord.title, 0f)
        if (settings.keepScreenAwake) keepAwake.setEnabled(true)

        val recordMutex = Mutex()
        val semaphore = Semaphore(settings.maxConcurrentTiles.coerceAtLeast(1))
        var lastError: FrankenTileError? = null
        var activePhase = JobPhase.PASS_2_UPSCALE
        var pass1CacheHit = false
        var pass1Done = 0
        var pass1Total = 0

        var tilesToRun = currentRecord.effectivePlan.tiles.filter { rect ->
            val cp = currentRecord.tiles[rect.id.value]
            val matchesTarget = targetTileIds == null || rect.id in targetTileIds
            matchesTarget && cp != null && cp.status !in DONE_TILE_STATUSES
        }

        val img2ImgMode = currentRecord.mode as? UpscaleModeConfig.Img2Img
        val remotePre = img2ImgMode?.preUpscale as? PreUpscaleConfig.RemoteAlchemist
        val useFullSourcePass1 = remotePre != null &&
            img2ImgMode != null &&
            DefaultJobOrchestrator.canRunFullSourceAlchemist(preparedSource, fullSourceAlchemistPixelLimit)
        val pass2HardLimit = PreUpscalePipeline.computePass2MaxTileSize(
            configuredMaxTileSize = AppSettings.MAX_I2I_INPUT_DIMENSION,
            workerMaxDimension = maxWorkerI2iDimension,
        )
        var fullSourcePreUpscaled: RawPixelImage? = null
        val pass1CompletedTiles = mutableSetOf<TileId>()
        var pass1PerTileHits = 0

        var registeredJob: Job? = null
        try {
            coroutineScope {
                val scopeJob = coroutineContext[Job]
                val alreadyInterrupted = registerRunJob(jobId, scopeJob)
                if (alreadyInterrupted) return@coroutineScope
                registeredJob = scopeJob

                if (pass2SourceImage != null) {
                    pass1CacheHit = true
                    pass1Done = 1
                    pass1Total = 1
                    activePhase = JobPhase.PASS_2_UPSCALE
                    onPublish(currentRecord, null, activePhase, true, 1, 1)
                } else if (remotePre != null && img2ImgMode != null && useFullSourcePass1) {
                    activePhase = JobPhase.PASS_1_PRE_UPSCALE
                    pass1Total = 1
                    onPublish(currentRecord, null, activePhase, false, 0, 1)
                    val pass1Outcome = pass1Executor.resolvePass1Alchemist(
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
                            onPublish(currentRecord, pass1Outcome.error, JobPhase.PASS_1_PRE_UPSCALE, false, 0, 1)
                            return@coroutineScope
                        }
                        is Pass1Outcome.Success -> {
                            fullSourcePreUpscaled = pass1Outcome.image
                            pass1CacheHit = pass1Outcome.cacheHit
                            pass1Done = 1
                            if (fullSourceExceedsPass2Limits(
                                    record = currentRecord,
                                    preparedSource = preparedSource,
                                    fullSourcePreUpscaled = pass1Outcome.image,
                                    remotePre = remotePre,
                                    pass2HardLimit = pass2HardLimit,
                                )
                            ) {
                                val resplit = prepareAndPersistPass2Resplit(
                                    record = recordMutex.withLock { currentRecord },
                                    mode = img2ImgMode,
                                    remotePre = remotePre,
                                    pass1Merged = pass1Outcome.image,
                                    pass2HardLimit = pass2HardLimit,
                                )
                                recordMutex.withLock { currentRecord = resplit.record }
                                pass2SourceImage = resplit.image
                                tilesToRun = currentRecord.effectivePlan.tiles.filter { rect ->
                                    val cp = currentRecord.tiles[rect.id.value]
                                    val matchesTarget = targetTileIds == null || rect.id in targetTileIds
                                    matchesTarget && cp != null && cp.status !in DONE_TILE_STATUSES
                                }
                            }
                            activePhase = JobPhase.PASS_2_UPSCALE
                            onPublish(currentRecord, null, activePhase, pass1CacheHit, pass1Done, pass1Total)
                        }
                    }
                } else if (remotePre != null && img2ImgMode != null && tilesToRun.isNotEmpty()) {
                    val expectPerTileResplit = currentRecord.plan.tiles.any { rect ->
                        val geom = PreUpscalePipeline.planPreparedGeometry(
                            preUpscaledWidth = (rect.srcWidth * remotePre.upscaler.scaleFactor).coerceAtLeast(1),
                            preUpscaledHeight = (rect.srcHeight * remotePre.upscaler.scaleFactor).coerceAtLeast(1),
                            targetWidth = rect.targetWidth,
                            targetHeight = rect.targetHeight,
                            strategy = remotePre.mismatchStrategy,
                            validateBounds = false,
                        )
                        PreUpscalePipeline.exceedsPass2Limits(geom, pass2HardLimit)
                    }
                    if (expectPerTileResplit) {
                        val planTiles = currentRecord.plan.tiles
                        pass1Total = planTiles.size
                        activePhase = JobPhase.PASS_1_PRE_UPSCALE
                        onPublish(currentRecord, null, activePhase, false, 0, pass1Total)

                        val pass1ImagesByTileId = LinkedHashMap<String, RawPixelImage>(planTiles.size)
                        val pass1ImagesMutex = Mutex()
                        var pass1Failure: FrankenTileError? = null
                        var pass1Interrupted = false

                        planTiles.map { rect ->
                            async {
                                semaphore.withPermit {
                                    if (isInterrupted(jobId)) {
                                        pass1ImagesMutex.withLock { pass1Interrupted = true }
                                        return@withPermit
                                    }
                                    val tileCrop = PreUpscalePipeline.cropRegion(
                                        preparedSource,
                                        rect.srcX,
                                        rect.srcY,
                                        rect.srcWidth,
                                        rect.srcHeight,
                                    )
                                    val outcome = pass1Executor.resolvePass1Alchemist(
                                        jobId = jobId,
                                        scope = rect.id.value,
                                        imageToUpscale = tileCrop,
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
                                    when (outcome) {
                                        is Pass1Outcome.Interrupted -> {
                                            pass1ImagesMutex.withLock { pass1Interrupted = true }
                                        }
                                        is Pass1Outcome.Failure -> {
                                            pass1ImagesMutex.withLock {
                                                if (pass1Failure == null) pass1Failure = outcome.error
                                            }
                                        }
                                        is Pass1Outcome.Success -> {
                                            pass1ImagesMutex.withLock {
                                                pass1ImagesByTileId[rect.id.value] = outcome.image
                                            }
                                            recordMutex.withLock {
                                                if (pass1CompletedTiles.add(rect.id)) {
                                                    pass1Done = pass1CompletedTiles.size
                                                    if (outcome.cacheHit) pass1PerTileHits++
                                                    onPublish(
                                                        currentRecord,
                                                        lastError,
                                                        activePhase,
                                                        pass1CacheHit,
                                                        pass1Done,
                                                        pass1Total,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }.awaitAll()

                        if (pass1Interrupted || isInterrupted(jobId)) return@coroutineScope
                        val failure = pass1Failure
                        if (failure != null) {
                            currentRecord = currentRecord.copy(
                                status = JobStatus.FAILED,
                                updatedAtEpochMs = clock.nowEpochMillis(),
                            )
                            jobRepository.upsert(currentRecord)
                            onPublish(currentRecord, failure, JobPhase.PASS_1_PRE_UPSCALE, false, pass1Done, pass1Total)
                            return@coroutineScope
                        }

                        val actualNeedsResplit = planTiles.any { rect ->
                            val img = pass1ImagesByTileId[rect.id.value] ?: return@any false
                            val geom = PreUpscalePipeline.planPreparedGeometry(
                                preUpscaledWidth = img.width,
                                preUpscaledHeight = img.height,
                                targetWidth = rect.targetWidth,
                                targetHeight = rect.targetHeight,
                                strategy = remotePre.mismatchStrategy,
                                validateBounds = false,
                            )
                            PreUpscalePipeline.exceedsPass2Limits(geom, pass2HardLimit)
                        }
                        pass1CacheHit = pass1Total > 0 && pass1PerTileHits == pass1Total
                        if (actualNeedsResplit) {
                            val pass1Merged = stitchPass1Tiles(
                                plan = currentRecord.plan,
                                sourceWidth = preparedSource.width,
                                sourceHeight = preparedSource.height,
                                pass1ImagesByTileId = pass1ImagesByTileId,
                            )
                            val resplit = prepareAndPersistPass2Resplit(
                                record = recordMutex.withLock { currentRecord },
                                mode = img2ImgMode,
                                remotePre = remotePre,
                                pass1Merged = pass1Merged,
                                pass2HardLimit = pass2HardLimit,
                            )
                            recordMutex.withLock { currentRecord = resplit.record }
                            pass2SourceImage = resplit.image
                            tilesToRun = currentRecord.effectivePlan.tiles.filter { rect ->
                                val cp = currentRecord.tiles[rect.id.value]
                                val matchesTarget = targetTileIds == null || rect.id in targetTileIds
                                matchesTarget && cp != null && cp.status !in DONE_TILE_STATUSES
                            }
                        }
                        activePhase = JobPhase.PASS_2_UPSCALE
                        onPublish(currentRecord, null, activePhase, pass1CacheHit, pass1Done, pass1Total)
                    } else {
                        pass1Total = tilesToRun.size
                        activePhase = JobPhase.PASS_1_PRE_UPSCALE
                        onPublish(currentRecord, null, activePhase, false, 0, pass1Total)
                    }
                }

                tilesToRun.map { rect ->
                    async {
                        semaphore.withPermit {
                            if (isInterrupted(jobId)) return@withPermit
                            val outcome = tileRunner.executeTileWithRetry(
                                jobId = jobId,
                                recordSnapshot = { recordMutex.withLock { currentRecord } },
                                rect = rect,
                                preparedSource = preparedSource,
                                fullSourcePreUpscaled = fullSourcePreUpscaled,
                                apiKey = apiKey,
                                settings = settings,
                                pass2SourceImage = pass2SourceImage,
                                onPass1TileComplete = { cacheHit ->
                                    recordMutex.withLock {
                                        if (!useFullSourcePass1 &&
                                            pass2SourceImage == null &&
                                            remotePre != null &&
                                            pass1CompletedTiles.add(rect.id)
                                        ) {
                                            pass1Done = pass1CompletedTiles.size
                                            if (cacheHit) pass1PerTileHits++
                                            if (pass1Done >= pass1Total) {
                                                activePhase = JobPhase.PASS_2_UPSCALE
                                                pass1CacheHit = pass1Total > 0 && pass1PerTileHits == pass1Total
                                            }
                                            onPublish(
                                                currentRecord,
                                                lastError,
                                                activePhase,
                                                pass1CacheHit,
                                                pass1Done,
                                                pass1Total,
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
                                        onPublish(
                                            currentRecord,
                                            lastError,
                                            activePhase,
                                            pass1CacheHit,
                                            pass1Done,
                                            pass1Total,
                                        )
                                        val done = currentRecord.tiles.values.count { it.status in DONE_TILE_STATUSES }
                                        val total = currentRecord.effectivePlan.totalTiles.coerceAtLeast(1)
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

            val allDone = currentRecord.effectivePlan.tiles.all { rect ->
                currentRecord.tiles[rect.id.value]?.status in DONE_TILE_STATUSES
            }
            if (allDone && targetTileIds == null) {
                activePhase = JobPhase.STITCHING
                onPublish(currentRecord, lastError, activePhase, pass1CacheHit, pass1Done, pass1Total)
                currentRecord = stitchingHelper.stitchCompletedJob(
                    jobId = jobId,
                    record = currentRecord,
                    decodedSource = decodedSource,
                    pass2SourceImage = pass2SourceImage,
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
            onPublish(currentRecord, lastError, activePhase, pass1CacheHit, pass1Done, pass1Total)
        } catch (e: CancellationException) {
            if (!isInterrupted(jobId)) throw e
        } finally {
            unregisterRunJob(jobId, registeredJob)
            backgroundGuard.endActiveJob()
            keepAwake.setEnabled(false)
        }
    }

    private fun fullSourceExceedsPass2Limits(
        record: JobRecord,
        preparedSource: RawPixelImage,
        fullSourcePreUpscaled: RawPixelImage,
        remotePre: PreUpscaleConfig.RemoteAlchemist,
        pass2HardLimit: Int,
    ): Boolean = record.plan.tiles.any { rect ->
        val bounds = pass1Executor.fullSourceTileBounds(
            fullWidth = fullSourcePreUpscaled.width,
            fullHeight = fullSourcePreUpscaled.height,
            sourceWidth = preparedSource.width,
            sourceHeight = preparedSource.height,
            rect = rect,
        )
        val geom = PreUpscalePipeline.planPreparedGeometry(
            preUpscaledWidth = bounds[2],
            preUpscaledHeight = bounds[3],
            targetWidth = rect.targetWidth,
            targetHeight = rect.targetHeight,
            strategy = remotePre.mismatchStrategy,
            validateBounds = false,
        )
        PreUpscalePipeline.exceedsPass2Limits(geom, pass2HardLimit)
    }

    private suspend fun stitchPass1Tiles(
        plan: TilePlan,
        sourceWidth: Int,
        sourceHeight: Int,
        pass1ImagesByTileId: Map<String, RawPixelImage>,
    ): RawPixelImage {
        val firstTile = plan.tiles.first()
        val firstImg = pass1ImagesByTileId[firstTile.id.value]
            ?: error("Missing Pass-1 tile ${firstTile.id.value}")
        val sx = firstImg.width.toDouble() / firstTile.srcWidth.coerceAtLeast(1).toDouble()
        val sy = firstImg.height.toDouble() / firstTile.srcHeight.coerceAtLeast(1).toDouble()
        val mergedW = (sourceWidth * sx).roundToInt().coerceAtLeast(1)
        val mergedH = (sourceHeight * sy).roundToInt().coerceAtLeast(1)

        val stitchTiles = plan.tiles.map { rect ->
            val tStartX = (rect.srcX * sx).roundToInt().coerceIn(0, (mergedW - 1).coerceAtLeast(0))
            val tStartY = (rect.srcY * sy).roundToInt().coerceIn(0, (mergedH - 1).coerceAtLeast(0))
            val tEndX = if (rect.col == plan.cols - 1) {
                mergedW
            } else {
                ((rect.srcX + rect.srcWidth) * sx).roundToInt().coerceIn(tStartX + 1, mergedW)
            }
            val tEndY = if (rect.row == plan.rows - 1) {
                mergedH
            } else {
                ((rect.srcY + rect.srcHeight) * sy).roundToInt().coerceIn(tStartY + 1, mergedH)
            }
            val w = (tEndX - tStartX).coerceAtLeast(1)
            val h = (tEndY - tStartY).coerceAtLeast(1)
            TileRect(
                id = rect.id,
                col = rect.col,
                row = rect.row,
                srcX = tStartX,
                srcY = tStartY,
                srcWidth = w,
                srcHeight = h,
                padLeft = 0,
                padTop = 0,
                padRight = 0,
                padBottom = 0,
                targetX = tStartX,
                targetY = tStartY,
                targetWidth = w,
                targetHeight = h,
                requestWidth = w,
                requestHeight = h,
            )
        }
        val pass1Scale = (mergedW.toDouble() / sourceWidth.coerceAtLeast(1).toDouble())
            .coerceIn(AppSettings.MIN_SCALE_FACTOR, AppSettings.MAX_SCALE_FACTOR)
        val pass1StitchPlan = TilePlan(
            sourceWidth = mergedW,
            sourceHeight = mergedH,
            outputWidth = mergedW,
            outputHeight = mergedH,
            cols = plan.cols,
            rows = plan.rows,
            config = plan.config.copy(scaleFactor = pass1Scale),
            tiles = stitchTiles,
        )
        return stitcher.stitch(
            plan = pass1StitchPlan,
            tileProvider = { tile ->
                pass1ImagesByTileId[tile.id.value]
                    ?: error("Missing Pass-1 tile ${tile.id.value}")
            },
            sourceReference = null,
        )
    }

    private suspend fun prepareAndPersistPass2Resplit(
        record: JobRecord,
        mode: UpscaleModeConfig.Img2Img,
        remotePre: PreUpscaleConfig.RemoteAlchemist,
        pass1Merged: RawPixelImage,
        pass2HardLimit: Int,
    ): ResplitResult {
        val targetOutputW = record.plan.outputWidth
        val targetOutputH = record.plan.outputHeight
        val dimsMatch = pass1Merged.width == targetOutputW && pass1Merged.height == targetOutputH
        val safeFilter = PreUpscalePipeline.reconcileFilterFor(remotePre.reconcileFilter)
        val pass2TileSize = PreUpscalePipeline.computePass2MaxTileSize(
            configuredMaxTileSize = record.plan.config.tileSize,
            workerMaxDimension = maxWorkerI2iDimension,
        )

        val (canvasBeforeSharpen, pass2Scale) = when {
            dimsMatch -> pass1Merged to 1.0
            remotePre.mismatchStrategy == ScaleMismatchStrategy.RESIZE_BEFORE_I2I -> {
                LocalResampler.resize(pass1Merged, targetOutputW, targetOutputH, safeFilter) to 1.0
            }
            remotePre.mismatchStrategy == ScaleMismatchStrategy.SERVER_LATENT_RESIZE -> {
                val candidateScale = targetOutputW.toDouble() / pass1Merged.width.coerceAtLeast(1).toDouble()
                val ratioY = targetOutputH.toDouble() / pass1Merged.height.coerceAtLeast(1).toDouble()
                val uniformScale = abs(candidateScale - ratioY) < 0.01
                val inScaleRange = candidateScale.isFinite() &&
                    candidateScale in AppSettings.MIN_SCALE_FACTOR..AppSettings.MAX_SCALE_FACTOR
                val multiple = AppSettings.I2I_DIMENSION_MULTIPLE
                val outTileDim = if (inScaleRange) {
                    ceilToMultiple((pass2TileSize * candidateScale).roundToInt().coerceAtLeast(1), multiple)
                } else {
                    Int.MAX_VALUE
                }
                val paddedInputDim = if (inScaleRange && candidateScale > 0.0) {
                    max(pass2TileSize, (outTileDim / candidateScale).roundToInt())
                } else {
                    Int.MAX_VALUE
                }
                if (uniformScale &&
                    inScaleRange &&
                    outTileDim <= AppSettings.MAX_I2I_OUTPUT_DIMENSION &&
                    paddedInputDim <= pass2HardLimit
                ) {
                    pass1Merged to candidateScale
                } else {
                    pass1Merged to 1.0
                }
            }
            else -> pass1Merged to 1.0
        }

        val pass2Canvas = UnsharpMask.apply(canvasBeforeSharpen, mode.unsharpMask)
        val pass2Overlap = record.plan.config.overlap.coerceIn(0, (pass2TileSize / 2 - 1).coerceAtLeast(0))
        val pass2Config = record.plan.config.copy(
            tileSize = pass2TileSize,
            overlap = pass2Overlap,
            scaleFactor = pass2Scale,
        )
        val pass2Mode = mode.copy(
            inlineUpscaleFactor = pass2Scale,
            preUpscale = PreUpscaleConfig.None,
        )
        val pass2Plan = tilePlanner.plan(
            sourceWidth = pass2Canvas.width,
            sourceHeight = pass2Canvas.height,
            config = pass2Config,
            mode = pass2Mode,
        )

        val cacheKey = preUpscaleCacheKey(
            record.id,
            PASS2_MERGED_CACHE_SCOPE,
            remotePre.upscaler,
            remotePre.extraForms,
        )
        val blobKey = "$cacheKey.bin"
        val encoded = imageCodec.encode(pass2Canvas, pass2Config.uploadFormat, pass2Config.uploadQuality)
        artifactCache.putBlob(blobKey, encoded)

        val nextEntries = LinkedHashMap(record.preUpscaleCacheEntries)
        nextEntries[cacheKey] = PreUpscaleCacheEntry(
            blobKey = blobKey,
            hordeTaskId = null,
            width = pass2Canvas.width,
            height = pass2Canvas.height,
        )
        val freshTiles = pass2Plan.tiles.associate { rect ->
            rect.id.value to TileCheckpoint(tileId = rect.id)
        }
        val updatedRecord = record.copy(
            pass2Plan = pass2Plan,
            pass2SourceBlobKey = blobKey,
            preUpscaleCacheEntries = nextEntries,
            tiles = freshTiles,
            updatedAtEpochMs = clock.nowEpochMillis(),
        )
        jobRepository.upsert(updatedRecord)
        return ResplitResult(record = updatedRecord, image = pass2Canvas)
    }

    private suspend fun failJobDecode(record: JobRecord) {
        val failed = record.copy(status = JobStatus.FAILED, updatedAtEpochMs = clock.nowEpochMillis())
        jobRepository.upsert(failed)
        onPublish(failed, FrankenTileError.DecodeFailed, JobPhase.PASS_2_UPSCALE, false, 0, 0)
    }
}
