// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.shell

import net.hordeslop.frankentile.core.imaging.LocalResampler
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.LocalResizeFilter
import net.hordeslop.frankentile.core.model.UploadFormat
import net.hordeslop.frankentile.core.model.runSuspendCatching
import net.hordeslop.frankentile.core.orchestrator.DefaultJobOrchestrator
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.core.platform.RawPixelImage
import kotlin.math.max
import kotlin.math.roundToInt

private const val HISTORY_THUMB_MAX_SIDE = 192

internal class PreviewThumbnailCoordinator(
    private val container: AppContainer,
) {
    fun downscaleForThumbnail(image: RawPixelImage): RawPixelImage {
        if (image.width <= 0 || image.height <= 0) return image
        val longest = max(image.width, image.height)
        if (longest <= HISTORY_THUMB_MAX_SIDE) return image
        val factor = HISTORY_THUMB_MAX_SIDE.toDouble() / longest.toDouble()
        val w = (image.width * factor).roundToInt().coerceAtLeast(1)
        val h = (image.height * factor).roundToInt().coerceAtLeast(1)
        return LocalResampler.resize(image, w, h, LocalResizeFilter.BILINEAR)
    }

    suspend fun generateAndStoreThumbnail(
        jobId: JobId,
        image: RawPixelImage,
        suffix: String = "src",
    ): String? = runSuspendCatching {
        if (image.width <= 0 || image.height <= 0) return@runSuspendCatching null
        val thumb = downscaleForThumbnail(image)
        val bytes = container.imageCodec.encode(thumb, UploadFormat.PNG, quality = 90)
        val key = "job/${jobId.value}/thumb-$suffix.bin"
        container.artifactCache.putBlob(key, bytes)
        key
    }.getOrNull()

    suspend fun loadHistoryThumbnail(job: JobRecord): RawPixelImage? {
        val thumbKey = job.thumbnailBlobKey
        if (thumbKey != null) {
            val cached = runSuspendCatching {
                container.artifactCache.getBlob(thumbKey)?.let { container.imageCodec.decodeRgba(it) }
            }.getOrNull()
            if (cached != null) return cached
        }
        val fallbackBytes = runSuspendCatching {
            container.artifactCache.getBlob(DefaultJobOrchestrator.jobOutputBlobKey(job.id))
                ?: container.artifactCache.getBlob(job.sourceBlobKey)
        }.getOrNull() ?: return null
        return runSuspendCatching {
            val decoded = container.imageCodec.decodeRgba(fallbackBytes)
            downscaleForThumbnail(decoded)
        }.getOrNull()
    }

    suspend fun refreshThumbnailFromOutput(jobId: JobId) {
        runSuspendCatching {
            val outKey = DefaultJobOrchestrator.jobOutputBlobKey(jobId)
            val outBytes = container.artifactCache.getBlob(outKey) ?: return@runSuspendCatching
            val decoded = container.imageCodec.decodeRgba(outBytes)
            val newKey = generateAndStoreThumbnail(
                jobId = jobId,
                image = decoded,
                suffix = "out-${container.clock.nowEpochMillis()}",
            ) ?: return@runSuspendCatching
            val latest = container.jobRepository.getById(jobId) ?: return@runSuspendCatching
            val previousKey = latest.thumbnailBlobKey
            container.jobRepository.upsert(
                latest.copy(
                    thumbnailBlobKey = newKey,
                    updatedAtEpochMs = container.clock.nowEpochMillis(),
                ),
            )
            if (previousKey != null && previousKey != newKey) {
                container.artifactCache.deleteBlob(previousKey)
            }
        }
    }
}
