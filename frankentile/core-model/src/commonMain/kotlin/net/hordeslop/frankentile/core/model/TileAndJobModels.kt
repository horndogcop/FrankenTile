// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.model

import kotlinx.serialization.Serializable

@Serializable
data class TileConfig(
    val tileSize: Int = 512,
    val overlap: Int = 64,
    val scaleFactor: Double = 4.0,
    val edgePaddingMode: EdgePaddingMode = EdgePaddingMode.MIRROR_REFLECT,
    val featherCurve: FeatherCurve = FeatherCurve.COSINE,
    val featherWidthPx: Int = 64,
    val colorMatchMode: ColorMatchMode = ColorMatchMode.LINEAR_GAIN_OFFSET,
    val colorMatchClamp: Float = 0.15f,
    val uploadFormat: UploadFormat = UploadFormat.PNG,
    val uploadQuality: Int = 92,
    val stripTransparentRgb: Boolean = true,
) {
    init {
        require(tileSize >= 64 && tileSize % 64 == 0) { "tileSize must be a positive multiple of 64" }
        require(overlap >= 0 && overlap < tileSize / 2) { "overlap must be in [0, tileSize / 2)" }
        require(scaleFactor.isFinite() && scaleFactor in AppSettings.MIN_SCALE_FACTOR..AppSettings.MAX_SCALE_FACTOR) {
            "scaleFactor must be between ${AppSettings.MIN_SCALE_FACTOR} and ${AppSettings.MAX_SCALE_FACTOR}"
        }
        require(featherWidthPx >= 0) { "featherWidthPx must be non-negative" }
        require(colorMatchClamp in 0f..1f) { "colorMatchClamp must be in 0..1" }
        require(uploadQuality in 1..100) { "uploadQuality must be in 1..100" }
    }

    val stride: Int get() = tileSize - overlap
}

@Serializable
data class TileRect(
    val id: TileId,
    val col: Int,
    val row: Int,
    val srcX: Int,
    val srcY: Int,
    val srcWidth: Int,
    val srcHeight: Int,
    val padLeft: Int,
    val padTop: Int,
    val padRight: Int,
    val padBottom: Int,
    val targetX: Int,
    val targetY: Int,
    val targetWidth: Int,
    val targetHeight: Int,
    val requestWidth: Int = 0,
    val requestHeight: Int = 0,
) {
    val paddedWidth: Int get() = srcWidth + padLeft + padRight
    val paddedHeight: Int get() = srcHeight + padTop + padBottom
    val effectiveRequestWidth: Int get() = if (requestWidth > 0) requestWidth else targetWidth
    val effectiveRequestHeight: Int get() = if (requestHeight > 0) requestHeight else targetHeight
}

@Serializable
data class TilePlan(
    val sourceWidth: Int,
    val sourceHeight: Int,
    val outputWidth: Int,
    val outputHeight: Int,
    val cols: Int,
    val rows: Int,
    val config: TileConfig,
    val tiles: List<TileRect>,
) {
    val totalTiles: Int get() = tiles.size
}

@Serializable
data class TileOverride(
    val seed: String? = null,
    val denoisingStrength: Float? = null,
    val upscaler: AlchemistUpscaler? = null,
)

@Serializable
enum class JobStatus {
    IDLE,
    PLANNING,
    RUNNING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED,
}

@Serializable
enum class TileStatus {
    QUEUED,
    SUBMITTING,
    PENDING,
    DOWNLOADING,
    COMPLETED,
    BLENDED,
    FAILED,
    CANCELLED,
}
