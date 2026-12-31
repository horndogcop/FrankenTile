// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.orchestrator

import net.hordeslop.frankentile.core.imaging.LocalResampler
import net.hordeslop.frankentile.core.imaging.PreUpscalePipeline
import net.hordeslop.frankentile.core.imaging.StreamingStitcher
import net.hordeslop.frankentile.core.imaging.TilePlanner
import net.hordeslop.frankentile.core.model.FrankenTileError
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.LocalResizeFilter
import net.hordeslop.frankentile.core.model.PreUpscaleConfig
import net.hordeslop.frankentile.core.model.TileConfig
import net.hordeslop.frankentile.core.model.TileStatus
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.persistence.ArtifactCache
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.core.persistence.JobRepository
import net.hordeslop.frankentile.core.platform.ImageCodec
import net.hordeslop.frankentile.core.platform.PlatformClock
import net.hordeslop.frankentile.core.platform.RawPixelImage

internal class JobStitchingHelper(
    private val jobRepository: JobRepository,
    private val artifactCache: ArtifactCache,
    private val imageCodec: ImageCodec,
    private val stitcher: StreamingStitcher,
    private val tilePlanner: TilePlanner,
    private val clock: PlatformClock,
) {
    suspend fun stitchCompletedJob(
        jobId: JobId,
        record: JobRecord,
        decodedSource: RawPixelImage,
        pass2SourceImage: RawPixelImage? = null,
    ): JobRecord {
        val activePlan = record.effectivePlan
        val stitchedRaw = stitcher.stitch(
            plan = activePlan,
            tileProvider = { tile ->
                val blobKey = record.tiles[tile.id.value]?.resultBlobKey
                    ?: error("Missing tile blob for ${tile.id.value}")
                val bytes = artifactCache.getBlob(blobKey)
                    ?: error("Blob missing for ${tile.id.value}")
                imageCodec.decodeRgba(bytes)
            },
            sourceReference = if (record.pass2Plan != null) pass2SourceImage else decodedSource,
        )
        val stitched = resizeToTargetOutputIfNeeded(stitchedRaw, record)
        val outBytes = imageCodec.encode(
            stitched,
            activePlan.config.uploadFormat,
            activePlan.config.uploadQuality,
        )
        artifactCache.putBlob(DefaultJobOrchestrator.jobOutputBlobKey(jobId), outBytes)

        val blendedTiles = LinkedHashMap(record.tiles)
        for ((k, cp) in blendedTiles) {
            if (cp.status == TileStatus.COMPLETED) {
                blendedTiles[k] = cp.copy(status = TileStatus.BLENDED)
            }
        }
        return record.copy(
            status = JobStatus.COMPLETED,
            tiles = blendedTiles,
            updatedAtEpochMs = clock.nowEpochMillis(),
        )
    }

    suspend fun reStitchOffline(
        jobId: JobId,
        updatedConfig: TileConfig,
        onPublish: (JobRecord, FrankenTileError?) -> Unit,
    ) {
        val record = jobRepository.getById(jobId) ?: return
        val existingPass2 = record.pass2Plan
        val newPlan = if (existingPass2 != null) {
            val preservedConfig = updatedConfig.copy(
                tileSize = existingPass2.config.tileSize,
                overlap = existingPass2.config.overlap,
                scaleFactor = existingPass2.config.scaleFactor,
            )
            val pass2Mode = (record.mode as? UpscaleModeConfig.Img2Img)?.copy(
                inlineUpscaleFactor = existingPass2.config.scaleFactor,
                preUpscale = PreUpscaleConfig.None,
            ) ?: record.mode
            tilePlanner.plan(
                sourceWidth = existingPass2.sourceWidth,
                sourceHeight = existingPass2.sourceHeight,
                config = preservedConfig,
                mode = pass2Mode,
            )
        } else {
            tilePlanner.plan(
                sourceWidth = record.plan.sourceWidth,
                sourceHeight = record.plan.sourceHeight,
                config = updatedConfig,
                mode = record.mode,
            )
        }

        val missingTiles = newPlan.tiles.filter { rect ->
            record.tiles[rect.id.value]?.resultBlobKey == null
        }
        if (missingTiles.isNotEmpty()) {
            onPublish(
                record,
                FrankenTileError.BadRequest(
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
                onPublish(
                    record,
                    FrankenTileError.BadRequest(
                        "Cannot re-stitch offline: cached blob missing for tile ${tile.id.value}. Retry that tile first.",
                    ),
                )
                return
            }
            cachedBlobs[tile.id.value] = bytes
        }

        val updated = if (existingPass2 != null) {
            record.copy(pass2Plan = newPlan, updatedAtEpochMs = clock.nowEpochMillis())
        } else {
            record.copy(plan = newPlan, updatedAtEpochMs = clock.nowEpochMillis())
        }
        jobRepository.upsert(updated)

        val sourceKey = if (existingPass2 != null) record.pass2SourceBlobKey else record.sourceBlobKey
        val sourceBytes = sourceKey?.let { artifactCache.getBlob(it) }
        val sourceImage = sourceBytes?.let { imageCodec.decodeRgba(it) }

        val stitchedRaw = stitcher.stitch(
            plan = newPlan,
            tileProvider = { tile ->
                val bytes = cachedBlobs[tile.id.value]
                    ?: error("Cached blob missing for ${tile.id.value}")
                imageCodec.decodeRgba(bytes)
            },
            sourceReference = sourceImage,
        )
        val stitched = resizeToTargetOutputIfNeeded(stitchedRaw, updated)
        val outputBytes = imageCodec.encode(stitched, updatedConfig.uploadFormat, updatedConfig.uploadQuality)
        artifactCache.putBlob(DefaultJobOrchestrator.jobOutputBlobKey(jobId), outputBytes)

        val newTiles = LinkedHashMap(updated.tiles)
        for ((k, cp) in newTiles) {
            if (cp.resultBlobKey != null && (cp.status == TileStatus.COMPLETED || cp.status == TileStatus.BLENDED)) {
                newTiles[k] = cp.copy(status = TileStatus.BLENDED)
            }
        }
        val finalRecord = updated.copy(tiles = newTiles, updatedAtEpochMs = clock.nowEpochMillis())
        jobRepository.upsert(finalRecord)
        onPublish(finalRecord, null)
    }

    private fun resizeToTargetOutputIfNeeded(
        image: RawPixelImage,
        record: JobRecord,
    ): RawPixelImage {
        val targetW = record.plan.outputWidth
        val targetH = record.plan.outputHeight
        if (image.width == targetW && image.height == targetH) return image
        val pre = (record.mode as? UpscaleModeConfig.Img2Img)?.preUpscale
        val configured = when (pre) {
            is PreUpscaleConfig.RemoteAlchemist -> pre.reconcileFilter
            is PreUpscaleConfig.Local -> pre.reconcileFilter
            else -> LocalResizeFilter.BICUBIC_CATMULL_ROM
        }
        return LocalResampler.resize(
            image,
            targetW,
            targetH,
            PreUpscalePipeline.reconcileFilterFor(configured),
        )
    }
}
