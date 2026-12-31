// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.orchestrator

import kotlinx.coroutines.CancellationException
import net.hordeslop.frankentile.core.horde.HordeCallException
import net.hordeslop.frankentile.core.horde.HordeClient
import net.hordeslop.frankentile.core.model.FrankenTileError
import net.hordeslop.frankentile.core.model.HordeTaskId
import net.hordeslop.frankentile.core.model.InterrogationState
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.PreUpscaleConfig
import net.hordeslop.frankentile.core.model.TileStatus
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.runSuspendCatching
import net.hordeslop.frankentile.core.model.toReadableMessage
import net.hordeslop.frankentile.core.persistence.ArtifactCache
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.core.persistence.JobRepository
import net.hordeslop.frankentile.core.persistence.TileCheckpoint
import net.hordeslop.frankentile.core.platform.ImageCodec
import net.hordeslop.frankentile.core.platform.PlatformClock

internal class JobCancellationAndRecoveryHelper(
    private val hordeClient: HordeClient,
    private val jobRepository: JobRepository,
    private val artifactCache: ArtifactCache,
    private val imageCodec: ImageCodec,
    private val clock: PlatformClock,
    private val pass1Executor: Pass1PreUpscaleExecutor,
    private val support: OrchestratorSupport,
) {
    suspend fun cancelActiveJobTasks(jobId: JobId, record: JobRecord): JobRecord {
        val updatedTiles = LinkedHashMap(record.tiles)

        for (tile in record.effectivePlan.tiles) {
            val cp = updatedTiles[tile.id.value] ?: continue
            val taskId = cp.hordeTaskId
            if (taskId != null && cp.status in ACTIVE_REMOTE_TILE_STATUSES) {
                try {
                    when (val mode = record.mode) {
                        is UpscaleModeConfig.Alchemist -> {
                            val partial = hordeClient.cancelInterrogation(taskId).getOrNull()
                            val partialRef = partial?.let { extractAlchemistImage(it, mode, cp.override) }
                            if (partialRef != null) {
                                val bytes = support.fetchResultBytes(partialRef).getOrNull()
                                if (bytes != null) {
                                    val blobKey = DefaultJobOrchestrator.tileResultBlobKey(jobId, tile.id)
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
                                val bytes = support.fetchResultBytes(first.imageUrlOrBase64).getOrNull()
                                if (bytes != null) {
                                    val blobKey = DefaultJobOrchestrator.tileResultBlobKey(jobId, tile.id)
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
                    val bytes = support.fetchResultBytes(partialRef).getOrNull()
                    val decoded = bytes?.let { runSuspendCatching { imageCodec.decodeRgba(it) }.getOrNull() }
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

        return record.copy(
            status = JobStatus.CANCELLED,
            updatedAtEpochMs = clock.nowEpochMillis(),
            tiles = updatedTiles,
            preUpscaleCacheEntries = updatedCacheEntries,
        )
    }

    suspend fun reconcileActiveGenerations(
        jobId: JobId,
        apiKey: String,
        onPublish: (JobRecord, FrankenTileError?) -> Unit,
    ) {
        val record = jobRepository.getById(jobId) ?: return
        val quota = hordeClient.findUser(apiKey, fieldsOnly = "kudos,concurrency,active_generations")
            .getOrElse { err ->
                onPublish(record, unwrapHordeError(err))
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
        onPublish(updated, null)
    }

    private suspend fun reconcileMissingTask(
        jobId: JobId,
        record: JobRecord,
        cp: TileCheckpoint,
        taskId: HordeTaskId,
    ): TileCheckpoint = when (val mode = record.mode) {
        is UpscaleModeConfig.Alchemist -> {
            val status = hordeClient.getInterrogationStatus(taskId).getOrElse { throwable ->
                val err = unwrapHordeError(throwable)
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
                    val bytes = support.fetchResultBytes(ref).getOrElse { throwable ->
                        val err = unwrapHordeError(throwable)
                        return if (isTransientPollError(err)) cp else cp.copy(
                            status = TileStatus.FAILED,
                            lastError = err.toReadableMessage(),
                        )
                    }
                    val blobKey = DefaultJobOrchestrator.tileResultBlobKey(jobId, cp.tileId)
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
                val err = unwrapHordeError(throwable)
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
                        val err = unwrapHordeError(throwable)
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
                    val bytes = support.fetchResultBytes(first.imageUrlOrBase64).getOrElse { throwable ->
                        val err = unwrapHordeError(throwable)
                        return if (isTransientPollError(err)) cp else cp.copy(
                            status = TileStatus.FAILED,
                            lastError = err.toReadableMessage(),
                        )
                    }
                    val rect = record.effectivePlan.tiles.firstOrNull { it.id == cp.tileId }
                    val reconstructed = rect?.let {
                        pass1Executor.reconstructPreUpscalePrep(
                            record = record,
                            rect = it,
                            sourceWidth = record.plan.sourceWidth,
                            sourceHeight = record.plan.sourceHeight,
                        )
                    }
                    val finalBytes = if (rect != null && reconstructed != null) {
                        pass1Executor.alignReturnedTileBytes(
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
                    val blobKey = DefaultJobOrchestrator.tileResultBlobKey(jobId, cp.tileId)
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
}
