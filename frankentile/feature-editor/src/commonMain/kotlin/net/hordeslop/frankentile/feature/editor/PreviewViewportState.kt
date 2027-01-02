// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.feature.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

internal const val MIN_PREVIEW_ZOOM = 1f
internal const val MAX_PREVIEW_ZOOM = 8f
internal const val PREVIEW_ZOOM_STEP = 1.5f

internal data class PreviewViewportState(
    val scale: Float = MIN_PREVIEW_ZOOM,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
) {
    val isZoomed: Boolean
        get() = scale > MIN_PREVIEW_ZOOM + 0.001f || offsetX != 0f || offsetY != 0f

    val percentLabel: String
        get() = "${(scale * 100f).roundToInt()}%"

    /**
     * Calculates the effective zoom scale relative to the image's native pixel resolution
     * before stretch-to-fit sizing inside the preview well.
     */
    fun effectiveScale(contentWidth: Int, nativeWidth: Int): Float {
        if (contentWidth <= 0 || nativeWidth <= 0) return scale
        return (contentWidth.toFloat() * scale) / nativeWidth.toFloat()
    }

    /**
     * Formatted percentage readout representing physical zoom relative to the image's
     * native pixel dimensions (100% = 1:1 native pixels).
     */
    fun effectivePercentLabel(contentWidth: Int, nativeWidth: Int): String =
        "${(effectiveScale(contentWidth, nativeWidth) * 100f).roundToInt()}%"

    fun clamped(viewportSize: IntSize): PreviewViewportState {
        val safeScale = scale.coerceIn(MIN_PREVIEW_ZOOM, MAX_PREVIEW_ZOOM)
        if (safeScale <= MIN_PREVIEW_ZOOM + 0.001f || viewportSize.width <= 0 || viewportSize.height <= 0) {
            return PreviewViewportState(scale = MIN_PREVIEW_ZOOM, offsetX = 0f, offsetY = 0f)
        }
        val maxX = ((safeScale - 1f) * viewportSize.width.toFloat()) / 2f
        val maxY = ((safeScale - 1f) * viewportSize.height.toFloat()) / 2f
        return PreviewViewportState(
            scale = safeScale,
            offsetX = offsetX.coerceIn(-maxX, maxX),
            offsetY = offsetY.coerceIn(-maxY, maxY),
        )
    }

    fun panBy(pan: Offset, viewportSize: IntSize): PreviewViewportState =
        copy(offsetX = offsetX + pan.x, offsetY = offsetY + pan.y).clamped(viewportSize)

    fun zoomBy(factor: Float, viewportSize: IntSize, centroid: Offset? = null): PreviewViewportState {
        if (!factor.isFinite() || factor <= 0f) return this
        val nextScale = (scale * factor).coerceIn(MIN_PREVIEW_ZOOM, MAX_PREVIEW_ZOOM)
        val actualFactor = if (scale > 0f) nextScale / scale else 1f
        val nextOffsetX: Float
        val nextOffsetY: Float
        if (centroid != null && viewportSize.width > 0 && viewportSize.height > 0) {
            val cx = viewportSize.width / 2f
            val cy = viewportSize.height / 2f
            val relX = centroid.x - cx
            val relY = centroid.y - cy
            nextOffsetX = (offsetX - relX) * actualFactor + relX
            nextOffsetY = (offsetY - relY) * actualFactor + relY
        } else {
            nextOffsetX = offsetX * actualFactor
            nextOffsetY = offsetY * actualFactor
        }
        return PreviewViewportState(
            scale = nextScale,
            offsetX = nextOffsetX,
            offsetY = nextOffsetY,
        ).clamped(viewportSize)
    }

    fun toggleDoubleTap(viewportSize: IntSize, tapPoint: Offset): PreviewViewportState =
        if (scale > 1.5f) {
            PreviewViewportState()
        } else {
            zoomBy(factor = 2.5f / scale.coerceAtLeast(1f), viewportSize = viewportSize, centroid = tapPoint)
        }

    fun reset(): PreviewViewportState = PreviewViewportState()
}
