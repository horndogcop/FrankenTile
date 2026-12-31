// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.orchestrator

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.yield
import net.hordeslop.frankentile.core.horde.HordeClient
import net.hordeslop.frankentile.core.imaging.PreUpscalePreparation
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.FrankenTileError
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.LocalResizeFilter
import net.hordeslop.frankentile.core.model.TileRect
import net.hordeslop.frankentile.core.model.TileStatus
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.toReadableMessage
import net.hordeslop.frankentile.core.persistence.ArtifactCache
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.core.persistence.PreUpscaleCacheEntry
import net.hordeslop.frankentile.core.persistence.TileCheckpoint
import net.hordeslop.frankentile.core.platform.FrankenTileBase64
import net.hordeslop.frankentile.core.platform.ImageCodec
import net.hordeslop.frankentile.core.platform.PlatformClock
import net.hordeslop.frankentile.core.platform.RawPixelImage

internal class TileExecutionRunner(
    private val hordeClient: HordeClient,
    private val artifactCache: ArtifactCache,
    private val imageCodec: ImageCodec,
    private val clock: PlatformClock,
    private val pass1Executor: Pass1PreUpscaleExecutor,
    private val support: OrchestratorSupport,
    private val delayFn: suspend (Long) -> Unit,
    private val isInterrupted: suspend (JobId) -> Boolean,
) {
    suspend fun executeTileWithRetry(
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
        pass2SourceImage: RawPixelImage? = null,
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
                    pass1Executor.prepareTileForUpload(
                        jobId = jobId,
                        recordSnapshot = recordSnapshot,
                        rect = rect,
                        preparedSource = preparedSource,
                        fullSourcePreUpscaled = fullSourcePreUpscaled,
                        apiKey = apiKey,
                        settings = settings,
                        onPass1TileComplete = onPass1TileComplete,
                        onUpdateCacheEntry = onUpdateCacheEntry,
                        pass2SourceImage = pass2SourceImage,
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
                            val err = unwrapHordeError(throwable)
                            if (isRetryableHordeError(err) && cp.attempts < maxAttempts) {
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
                val reconstructed = pass1Executor.reconstructPreUpscalePrep(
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
            val pollResult = support.pollUntilComplete(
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
                    val rawBytes = support.fetchResultBytes(pollResult.imageUrlOrBase64).getOrElse { throwable ->
                        val err = unwrapHordeError(throwable)
                        if (isRetryableHordeError(err) && cp.attempts < maxAttempts) {
                            cp = cp.copy(status = TileStatus.QUEUED, hordeTaskId = null, lastError = err.toReadableMessage())
                            onCheckpoint(cp, err)
                            delayFn(retryDelayMs(err, settings.minPollIntervalMs))
                            continue
                        }
                        cp = cp.copy(status = TileStatus.FAILED, hordeTaskId = null, lastError = err.toReadableMessage())
                        onCheckpoint(cp, err)
                        return err
                    }
                    val finalBytes = pass1Executor.alignReturnedTileBytes(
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
                    val blobKey = DefaultJobOrchestrator.tileResultBlobKey(jobId, rect.id)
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
                    if (isRetryableHordeError(pollResult.error) && cp.attempts < maxAttempts) {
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
}
