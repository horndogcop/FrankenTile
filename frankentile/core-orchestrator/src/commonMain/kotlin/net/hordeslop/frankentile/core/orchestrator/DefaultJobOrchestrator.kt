// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.orchestrator

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import net.hordeslop.frankentile.core.horde.HordeClient
import net.hordeslop.frankentile.core.imaging.DefaultEdgePadder
import net.hordeslop.frankentile.core.imaging.DefaultStreamingStitcher
import net.hordeslop.frankentile.core.imaging.DefaultTilePlanner
import net.hordeslop.frankentile.core.imaging.DefaultTransparentPixelStripper
import net.hordeslop.frankentile.core.imaging.EdgePadder
import net.hordeslop.frankentile.core.imaging.StreamingStitcher
import net.hordeslop.frankentile.core.imaging.TilePlanner
import net.hordeslop.frankentile.core.imaging.TransparentPixelStripper
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.FrankenTileError
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.PreUpscaleConfig
import net.hordeslop.frankentile.core.model.TileConfig
import net.hordeslop.frankentile.core.model.TileId
import net.hordeslop.frankentile.core.model.TileOverride
import net.hordeslop.frankentile.core.model.TileStatus
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.ceilDiv
import net.hordeslop.frankentile.core.model.preUpscaleCacheKey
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
import net.hordeslop.frankentile.core.platform.SecureKeyStore
import kotlin.coroutines.coroutineContext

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
    private val maxWorkerI2iDimension: Int? = null,
) : JobOrchestrator {

    private val _activeJobState = MutableStateFlow(ActiveJobState())
    override val activeJobState: StateFlow<ActiveJobState> = _activeJobState.asStateFlow()

    private val stateMutex = Mutex()
    private val pausedJobIds = mutableSetOf<JobId>()
    private val cancelledJobIds = mutableSetOf<JobId>()
    private val activeRunJobs = mutableMapOf<JobId, Job>()

    private val support = OrchestratorSupport(
        hordeClient = hordeClient,
        delayFn = delayFn,
        isInterrupted = ::isInterrupted,
    )
    private val pass1Executor = Pass1PreUpscaleExecutor(
        hordeClient = hordeClient,
        artifactCache = artifactCache,
        imageCodec = imageCodec,
        edgePadder = edgePadder,
        support = support,
        delayFn = delayFn,
        isInterrupted = ::isInterrupted,
    )
    private val tileRunner = TileExecutionRunner(
        hordeClient = hordeClient,
        artifactCache = artifactCache,
        imageCodec = imageCodec,
        clock = clock,
        pass1Executor = pass1Executor,
        support = support,
        delayFn = delayFn,
        isInterrupted = ::isInterrupted,
    )
    private val cancellationHelper = JobCancellationAndRecoveryHelper(
        hordeClient = hordeClient,
        jobRepository = jobRepository,
        artifactCache = artifactCache,
        imageCodec = imageCodec,
        clock = clock,
        pass1Executor = pass1Executor,
        support = support,
    )
    private val stitchingHelper = JobStitchingHelper(
        jobRepository = jobRepository,
        artifactCache = artifactCache,
        imageCodec = imageCodec,
        stitcher = stitcher,
        tilePlanner = tilePlanner,
        clock = clock,
    )
    private val executionCoordinator = JobExecutionCoordinator(
        hordeClient = hordeClient,
        jobRepository = jobRepository,
        settingsStore = settingsStore,
        artifactCache = artifactCache,
        imageCodec = imageCodec,
        backgroundGuard = backgroundGuard,
        keepAwake = keepAwake,
        clock = clock,
        transparentStripper = transparentStripper,
        pass1Executor = pass1Executor,
        tileRunner = tileRunner,
        stitchingHelper = stitchingHelper,
        tilePlanner = tilePlanner,
        stitcher = stitcher,
        fullSourceAlchemistPixelLimit = fullSourceAlchemistPixelLimit,
        maxWorkerI2iDimension = maxWorkerI2iDimension,
        clearInterruptFlags = { id ->
            stateMutex.withLock {
                pausedJobIds.remove(id)
                cancelledJobIds.remove(id)
            }
        },
        registerRunJob = { id, scopeJob ->
            stateMutex.withLock {
                if (id in pausedJobIds || id in cancelledJobIds) {
                    true
                } else {
                    if (scopeJob != null) activeRunJobs[id] = scopeJob
                    false
                }
            }
        },
        unregisterRunJob = { id, registeredJob ->
            stateMutex.withLock {
                if (registeredJob != null && activeRunJobs[id] === registeredJob) {
                    activeRunJobs.remove(id)
                }
            }
        },
        isInterrupted = ::isInterrupted,
        effectiveApiKey = ::effectiveApiKey,
        onPublish = ::publishState,
    )

    override suspend fun startJob(jobId: JobId) {
        executionCoordinator.runTiles(jobId = jobId, targetTileIds = null)
    }

    override suspend fun resumeJob(jobId: JobId) {
        stateMutex.withLock {
            pausedJobIds.remove(jobId)
            cancelledJobIds.remove(jobId)
        }
        executionCoordinator.runTiles(jobId = jobId, targetTileIds = null)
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
        val updated = cancellationHelper.cancelActiveJobTasks(jobId, record)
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
        val removedPass2Source = cacheKey == null && record.pass2SourceBlobKey != null
        if (keysToClear.isEmpty() && !removedPass2Source) return

        val nextEntries = LinkedHashMap(record.preUpscaleCacheEntries)
        var changed = false
        var clearedPass2 = false
        for (key in keysToClear) {
            val removed = nextEntries.remove(key) ?: continue
            artifactCache.deleteBlob(removed.blobKey)
            if (removed.blobKey == record.pass2SourceBlobKey) clearedPass2 = true
            changed = true
        }
        if (removedPass2Source) {
            record.pass2SourceBlobKey?.let { artifactCache.deleteBlob(it) }
            clearedPass2 = true
            changed = true
        }
        if (changed) {
            val updated = record.copy(
                preUpscaleCacheEntries = nextEntries,
                pass2Plan = if (clearedPass2) null else record.pass2Plan,
                pass2SourceBlobKey = if (clearedPass2) null else record.pass2SourceBlobKey,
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
        executionCoordinator.runTiles(jobId = jobId, targetTileIds = setOf(tileId))
    }

    override suspend fun retryTile(
        jobId: JobId,
        tileId: TileId,
        override: TileOverride?,
        clearOverride: Boolean,
    ) {
        applyTileReset(jobId, tileId, override, clearOverride)
        executionCoordinator.runTiles(jobId = jobId, targetTileIds = setOf(tileId))
    }

    override suspend fun reStitchOffline(jobId: JobId, updatedConfig: TileConfig) {
        stitchingHelper.reStitchOffline(jobId, updatedConfig) { record, err ->
            publishState(record, lastError = err)
        }
    }

    override suspend fun reconcileActiveGenerations(jobId: JobId) {
        cancellationHelper.reconcileActiveGenerations(jobId, effectiveApiKey()) { record, err ->
            publishState(record, lastError = err)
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

    private suspend fun effectiveApiKey(): String =
        secureKeyStore.readApiKey()?.trim()?.takeIf { it.isNotEmpty() } ?: AppSettings.ANONYMOUS_API_KEY

    private suspend fun isInterrupted(jobId: JobId): Boolean =
        stateMutex.withLock { jobId in pausedJobIds || jobId in cancelledJobIds }

    private fun publishState(
        record: JobRecord,
        lastError: FrankenTileError?,
        activePhase: JobPhase = JobPhase.PASS_2_UPSCALE,
        pass1CacheHit: Boolean = false,
        pass1CompletedUnits: Int = 0,
        pass1TotalUnits: Int = 0,
    ) {
        val statuses = record.tiles.values.associate { it.tileId to it.status }
        val completed = statuses.values.count { it in DONE_TILE_STATUSES }
        val failed = statuses.values.count { it == TileStatus.FAILED }
        _activeJobState.value = ActiveJobState(
            jobId = record.id,
            status = record.status,
            totalTiles = record.effectivePlan.totalTiles,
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

    companion object {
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
            val cols = ceilDiv(source.width, AppSettings.ALCHEMIST_SERVER_TILE_SIZE)
            val rows = ceilDiv(source.height, AppSettings.ALCHEMIST_SERVER_TILE_SIZE)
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
