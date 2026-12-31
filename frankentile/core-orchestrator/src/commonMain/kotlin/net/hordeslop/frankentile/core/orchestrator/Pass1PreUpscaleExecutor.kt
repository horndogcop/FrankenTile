// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.orchestrator

import kotlinx.coroutines.CancellationException
import net.hordeslop.frankentile.core.horde.HordeClient
import net.hordeslop.frankentile.core.imaging.EdgePadder
import net.hordeslop.frankentile.core.imaging.LocalResampler
import net.hordeslop.frankentile.core.imaging.PreUpscalePipeline
import net.hordeslop.frankentile.core.imaging.PreUpscalePreparation
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.FrankenTileError
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.LocalResizeFilter
import net.hordeslop.frankentile.core.model.PreUpscaleConfig
import net.hordeslop.frankentile.core.model.ScaleMismatchStrategy
import net.hordeslop.frankentile.core.model.TileRect
import net.hordeslop.frankentile.core.model.UploadFormat
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.preUpscaleCacheKey
import net.hordeslop.frankentile.core.model.runSuspendCatching
import net.hordeslop.frankentile.core.persistence.ArtifactCache
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.core.persistence.PreUpscaleCacheEntry
import net.hordeslop.frankentile.core.platform.FrankenTileBase64
import net.hordeslop.frankentile.core.platform.ImageCodec
import net.hordeslop.frankentile.core.platform.RawPixelImage
import kotlin.math.roundToInt

internal class Pass1PreUpscaleExecutor(
    private val hordeClient: HordeClient,
    private val artifactCache: ArtifactCache,
    private val imageCodec: ImageCodec,
    private val edgePadder: EdgePadder,
    private val support: OrchestratorSupport,
    private val delayFn: suspend (Long) -> Unit,
    private val isInterrupted: suspend (JobId) -> Boolean,
) {
    suspend fun resolvePass1Alchemist(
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
                val decoded = runSuspendCatching { imageCodec.decodeRgba(cachedBytes) }.getOrNull()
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
                    val err = unwrapHordeError(throwable)
                    if (isRetryableHordeError(err) && attempts < maxAttempts) {
                        delayFn(retryDelayMs(err, settings.minPollIntervalMs))
                        continue
                    }
                    return Pass1Outcome.Failure(err)
                }
                taskId = submitted
                onUpdateCacheEntry(cacheKey, PreUpscaleCacheEntry(blobKey = blobKey, hordeTaskId = taskId))
            }

            val pollResult = support.pollAlchemistInterrogation(
                jobId = jobId,
                taskId = taskId,
                preferredKey = preConfig.upscaler.apiName,
                settings = settings,
            )
            when (pollResult) {
                is PollOutcome.Interrupted -> return Pass1Outcome.Interrupted
                is PollOutcome.Failure -> {
                    onUpdateCacheEntry(cacheKey, PreUpscaleCacheEntry(blobKey = blobKey, hordeTaskId = null))
                    if (isRetryableHordeError(pollResult.error) && attempts < maxAttempts) {
                        taskId = null
                        delayFn(retryDelayMs(pollResult.error, settings.minPollIntervalMs))
                        continue
                    }
                    return Pass1Outcome.Failure(pollResult.error)
                }
                is PollOutcome.Success -> {
                    val bytes = support.fetchResultBytes(pollResult.imageUrlOrBase64).getOrElse { throwable ->
                        val err = unwrapHordeError(throwable)
                        onUpdateCacheEntry(cacheKey, PreUpscaleCacheEntry(blobKey = blobKey, hordeTaskId = null))
                        if (isRetryableHordeError(err) && attempts < maxAttempts) {
                            taskId = null
                            delayFn(retryDelayMs(err, settings.minPollIntervalMs))
                            continue
                        }
                        return Pass1Outcome.Failure(err)
                    }
                    val decoded = runSuspendCatching { imageCodec.decodeRgba(bytes) }.getOrElse {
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

    suspend fun prepareTileForUpload(
        jobId: JobId,
        recordSnapshot: suspend () -> JobRecord,
        rect: TileRect,
        preparedSource: RawPixelImage,
        fullSourcePreUpscaled: RawPixelImage?,
        apiKey: String,
        settings: AppSettings,
        onPass1TileComplete: suspend (cacheHit: Boolean) -> Unit,
        onUpdateCacheEntry: suspend (String, PreUpscaleCacheEntry) -> Unit,
        pass2SourceImage: RawPixelImage? = null,
    ): UploadSpecOutcome {
        val record = recordSnapshot()
        val mode = record.mode
        val edgePaddingMode = record.effectivePlan.config.edgePaddingMode

        if (pass2SourceImage != null) {
            val tileImage = edgePadder.extractAndPad(pass2SourceImage, rect, edgePaddingMode)
            return UploadSpecOutcome.Ready(
                uploadImage = tileImage,
                requestWidth = rect.effectiveRequestWidth,
                requestHeight = rect.effectiveRequestHeight,
                prep = null,
                reconcileFilter = LocalResizeFilter.BICUBIC_CATMULL_ROM,
            )
        }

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

    suspend fun alignReturnedTileBytes(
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

    fun reconstructPreUpscalePrep(
        record: JobRecord,
        rect: TileRect,
        sourceWidth: Int,
        sourceHeight: Int,
    ): Pair<PreUpscalePreparation, LocalResizeFilter>? {
        if (record.pass2Plan != null) return null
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

        val prep = PreUpscalePipeline.reconstructPreparation(
            preUpscaledWidth = preW,
            preUpscaledHeight = preH,
            targetWidth = rect.targetWidth,
            targetHeight = rect.targetHeight,
            strategy = strategy,
        )
        return prep to reconcileFilter
    }

    internal fun fullSourceTileBounds(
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
}
