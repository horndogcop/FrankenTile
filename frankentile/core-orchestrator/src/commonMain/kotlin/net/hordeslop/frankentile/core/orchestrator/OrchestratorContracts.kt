// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.orchestrator

import kotlinx.coroutines.flow.StateFlow
import net.hordeslop.frankentile.core.model.FrankenTileError
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.RateLimitState
import net.hordeslop.frankentile.core.model.TileConfig
import net.hordeslop.frankentile.core.model.TileId
import net.hordeslop.frankentile.core.model.TileOverride
import net.hordeslop.frankentile.core.model.TileStatus

enum class JobPhase {
    PASS_1_PRE_UPSCALE,
    PASS_2_UPSCALE,
    STITCHING,
}

data class ActiveJobState(
    val jobId: JobId? = null,
    val status: JobStatus = JobStatus.IDLE,
    val totalTiles: Int = 0,
    val completedTiles: Int = 0,
    val failedTiles: Int = 0,
    val tileStatuses: Map<TileId, TileStatus> = emptyMap(),
    val rateLimitState: RateLimitState = RateLimitState(),
    val lastError: FrankenTileError? = null,
    val activePhase: JobPhase = JobPhase.PASS_2_UPSCALE,
    val pass1CacheHit: Boolean = false,
    val pass1CompletedUnits: Int = 0,
    val pass1TotalUnits: Int = 0,
)

/**
 * Bounded job engine contract.
 *
 * - User-configured concurrency & polling caps layer on top of live X-RateLimit-* pacing.
 * - pauseJob() stops dispatching new tiles while keeping in-flight Horde tasks alive.
 * - cancelJob() stops dispatching new tiles AND fires DELETE on active tasks.
 */
interface JobOrchestrator {
    val activeJobState: StateFlow<ActiveJobState>

    suspend fun startJob(jobId: JobId)
    suspend fun pauseJob(jobId: JobId)
    suspend fun resumeJob(jobId: JobId)
    suspend fun cancelJob(jobId: JobId)
    suspend fun testSingleTile(
        jobId: JobId,
        tileId: TileId,
        override: TileOverride? = null,
        clearOverride: Boolean = false,
    )
    suspend fun retryTile(
        jobId: JobId,
        tileId: TileId,
        override: TileOverride? = null,
        clearOverride: Boolean = false,
    )
    suspend fun reStitchOffline(jobId: JobId, updatedConfig: TileConfig)
    suspend fun reconcileActiveGenerations(jobId: JobId)
    /** Clears only the cached Pass-1 pre-upscale entry for [cacheKey] (or the active remote key if null). */
    suspend fun clearPreUpscaleCache(jobId: JobId, cacheKey: String? = null)
}
