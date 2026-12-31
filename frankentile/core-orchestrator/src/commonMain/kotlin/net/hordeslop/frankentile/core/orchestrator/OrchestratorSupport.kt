// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.orchestrator

import kotlinx.coroutines.CancellationException
import net.hordeslop.frankentile.core.horde.HordeCallException
import net.hordeslop.frankentile.core.horde.HordeClient
import net.hordeslop.frankentile.core.horde.InterrogationResult
import net.hordeslop.frankentile.core.imaging.PreUpscalePreparation
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.FrankenTileError
import net.hordeslop.frankentile.core.model.HordeTaskId
import net.hordeslop.frankentile.core.model.InterrogationState
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.LocalResizeFilter
import net.hordeslop.frankentile.core.model.TileOverride
import net.hordeslop.frankentile.core.model.TileStatus
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.core.platform.FrankenTileBase64
import net.hordeslop.frankentile.core.platform.RawPixelImage
import kotlin.math.max
import kotlin.math.min

internal const val CANCEL_JOIN_TIMEOUT_MS = 5_000L
internal const val MIN_CONSECUTIVE_POLL_ERRORS = 3
internal const val FULL_SOURCE_CACHE_SCOPE = "full"
internal const val PASS2_MERGED_CACHE_SCOPE = "pass2_merged"

internal val DONE_TILE_STATUSES = setOf(TileStatus.COMPLETED, TileStatus.BLENDED)
internal val ACTIVE_REMOTE_TILE_STATUSES = setOf(TileStatus.PENDING, TileStatus.DOWNLOADING)

internal sealed interface PollOutcome {
    data class Success(val imageUrlOrBase64: String, val workerName: String?) : PollOutcome
    data class Failure(val error: FrankenTileError) : PollOutcome
    data object Interrupted : PollOutcome
}

internal sealed interface Pass1Outcome {
    data class Success(val image: RawPixelImage, val cacheHit: Boolean) : Pass1Outcome
    data class Failure(val error: FrankenTileError) : Pass1Outcome
    data object Interrupted : Pass1Outcome
}

internal sealed interface UploadSpecOutcome {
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

internal class OrchestratorSupport(
    private val hordeClient: HordeClient,
    private val delayFn: suspend (Long) -> Unit,
    private val isInterrupted: suspend (JobId) -> Boolean,
) {
    suspend fun pollAlchemistInterrogation(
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

    suspend fun pollUntilComplete(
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
                val err = unwrapHordeError(throwable)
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

    suspend fun fetchResultBytes(urlOrBase64: String): Result<ByteArray> {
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
}

internal fun extractAlchemistImage(
    result: InterrogationResult,
    preferredKey: String?,
): String? =
    (preferredKey?.let { result.resultImageUrlsOrBase64[it] })
        ?: result.resultImageUrlsOrBase64.values.firstOrNull()

internal fun extractAlchemistImage(
    result: InterrogationResult,
    mode: UpscaleModeConfig.Alchemist,
    override: TileOverride?,
): String? = extractAlchemistImage(result, (override?.upscaler ?: mode.upscaler).apiName)

internal fun isRetryableHordeError(error: FrankenTileError): Boolean = when (error) {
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

internal fun isTransientPollError(error: FrankenTileError): Boolean = when (error) {
    is FrankenTileError.Network,
    is FrankenTileError.RateLimited,
    -> true
    else -> false
}

internal fun retryDelayMs(error: FrankenTileError, fallbackMs: Long): Long = when (error) {
    is FrankenTileError.RateLimited -> max(error.retryAfterMs.coerceAtLeast(0L), fallbackMs)
    else -> fallbackMs
}

internal fun unwrapHordeError(throwable: Throwable): FrankenTileError =
    (throwable as? HordeCallException)?.error
        ?: FrankenTileError.Network(throwable.message ?: "Unexpected error")
