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
import net.hordeslop.frankentile.core.imaging.TransparentPixelStripper
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.FrankenTileError
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.PreUpscaleConfig
import net.hordeslop.frankentile.core.model.TileId
import net.hordeslop.frankentile.core.model.TileStatus
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.runSuspendCatching
import net.hordeslop.frankentile.core.persistence.ArtifactCache
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.core.persistence.JobRepository
import net.hordeslop.frankentile.core.persistence.SettingsStore
import net.hordeslop.frankentile.core.persistence.TileCheckpoint
import net.hordeslop.frankentile.core.platform.BackgroundGuard
import net.hordeslop.frankentile.core.platform.ImageCodec
import net.hordeslop.frankentile.core.platform.KeepAwake
import net.hordeslop.frankentile.core.platform.PlatformClock
import net.hordeslop.frankentile.core.platform.RawPixelImage
import kotlin.coroutines.coroutineContext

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
    private val fullSourceAlchemistPixelLimit: Long,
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

        val tilesToRun = currentRecord.plan.tiles.filter { rect ->
            val cp = currentRecord.tiles[rect.id.value]
            val matchesTarget = targetTileIds == null || rect.id in targetTileIds
            matchesTarget && cp != null && cp.status !in DONE_TILE_STATUSES
        }

        val remotePre = (currentRecord.mode as? UpscaleModeConfig.Img2Img)
            ?.preUpscale as? PreUpscaleConfig.RemoteAlchemist
        val useFullSourcePass1 = remotePre != null &&
            DefaultJobOrchestrator.canRunFullSourceAlchemist(preparedSource, fullSourceAlchemistPixelLimit)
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

                if (remotePre != null && useFullSourcePass1) {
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
                            activePhase = JobPhase.PASS_2_UPSCALE
                            onPublish(currentRecord, null, activePhase, pass1CacheHit, pass1Done, pass1Total)
                        }
                    }
                } else if (remotePre != null && tilesToRun.isNotEmpty()) {
                    pass1Total = tilesToRun.size
                    activePhase = JobPhase.PASS_1_PRE_UPSCALE
                    onPublish(currentRecord, null, activePhase, false, 0, pass1Total)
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
                                onPass1TileComplete = { cacheHit ->
                                    recordMutex.withLock {
                                        if (!useFullSourcePass1 && remotePre != null && pass1CompletedTiles.add(rect.id)) {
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
                currentRecord.tiles[rect.id.value]?.status in DONE_TILE_STATUSES
            }
            if (allDone && targetTileIds == null) {
                activePhase = JobPhase.STITCHING
                onPublish(currentRecord, lastError, activePhase, pass1CacheHit, pass1Done, pass1Total)
                currentRecord = stitchingHelper.stitchCompletedJob(jobId, currentRecord, decodedSource)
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

    private suspend fun failJobDecode(record: JobRecord) {
        val failed = record.copy(status = JobStatus.FAILED, updatedAtEpochMs = clock.nowEpochMillis())
        jobRepository.upsert(failed)
        onPublish(failed, FrankenTileError.DecodeFailed, JobPhase.PASS_2_UPSCALE, false, 0, 0)
    }
}
