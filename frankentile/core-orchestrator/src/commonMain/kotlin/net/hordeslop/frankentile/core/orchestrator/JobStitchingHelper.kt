// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.orchestrator

import net.hordeslop.frankentile.core.imaging.StreamingStitcher
import net.hordeslop.frankentile.core.imaging.TilePlanner
import net.hordeslop.frankentile.core.model.FrankenTileError
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.TileConfig
import net.hordeslop.frankentile.core.model.TileStatus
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
    ): JobRecord {
        val stitched = stitcher.stitch(
            plan = record.plan,
            tileProvider = { tile ->
                val blobKey = record.tiles[tile.id.value]?.resultBlobKey
                    ?: error("Missing tile blob for ${tile.id.value}")
                val bytes = artifactCache.getBlob(blobKey)
                    ?: error("Blob missing for ${tile.id.value}")
                imageCodec.decodeRgba(bytes)
            },
            sourceReference = decodedSource,
        )
        val outBytes = imageCodec.encode(
            stitched,
            record.plan.config.uploadFormat,
            record.plan.config.uploadQuality,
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
        val newPlan = tilePlanner.plan(
            sourceWidth = record.plan.sourceWidth,
            sourceHeight = record.plan.sourceHeight,
            config = updatedConfig,
            mode = record.mode,
        )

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
}
