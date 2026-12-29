// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.imaging

import net.hordeslop.frankentile.core.model.LocalResizeFilter
import net.hordeslop.frankentile.core.platform.RawPixelImage
import net.hordeslop.resamplers.PixelImage
import net.hordeslop.resamplers.ResampleFilter
import net.hordeslop.resamplers.Resamplers

/**
 * Adapter delegating all 12 [LocalResizeFilter] algorithms to the standalone
 * `net.hordeslop.resamplers` Kotlin Multiplatform library.
 */
object LocalResampler {

    /**
     * Resizes [source] to `[targetWidth] x [targetHeight]` using [filter].
     * For fixed-factor pixel-art filters (`EPX`, `HQX`, `XBRZ`), [pixelArtScale] selects
     * the integer expansion factor (clamped to the filter's supported set), and [reconcileFilter]
     * finishes the resize only when the target dimensions differ from the integer-scaled output.
     */
    fun resize(
        source: RawPixelImage,
        targetWidth: Int,
        targetHeight: Int,
        filter: LocalResizeFilter,
        pixelArtScale: Int = 2,
        reconcileFilter: LocalResizeFilter = LocalResizeFilter.BICUBIC_CATMULL_ROM,
    ): RawPixelImage = Resamplers.resize(
        source = source.toPixelImage(),
        targetWidth = targetWidth,
        targetHeight = targetHeight,
        filter = filter.toResampleFilter(),
        pixelArtScale = pixelArtScale,
        reconcileFilter = reconcileFilter.toResampleFilter(),
    ).toRawPixelImage()

    /** Exact integer pixel-art scaling helper exposed for testing and exact-scale pre-upscale paths. */
    fun scaleExactPixelArt(
        source: RawPixelImage,
        filter: LocalResizeFilter,
        scale: Int,
    ): RawPixelImage = Resamplers.scaleExactPixelArt(
        source = source.toPixelImage(),
        filter = filter.toResampleFilter(),
        scale = scale,
    ).toRawPixelImage()
}

private fun RawPixelImage.toPixelImage(): PixelImage =
    PixelImage(width = width, height = height, rgba = rgba, hasAlpha = hasAlpha)

private fun PixelImage.toRawPixelImage(): RawPixelImage =
    RawPixelImage(width = width, height = height, rgba = rgba, hasAlpha = hasAlpha)

private fun LocalResizeFilter.toResampleFilter(): ResampleFilter = when (this) {
    LocalResizeFilter.NEAREST -> ResampleFilter.NEAREST
    LocalResizeFilter.BILINEAR -> ResampleFilter.BILINEAR
    LocalResizeFilter.BICUBIC_CATMULL_ROM -> ResampleFilter.BICUBIC_CATMULL_ROM
    LocalResizeFilter.BICUBIC_MITCHELL_NETRAVALI -> ResampleFilter.BICUBIC_MITCHELL_NETRAVALI
    LocalResizeFilter.LANCZOS2 -> ResampleFilter.LANCZOS2
    LocalResizeFilter.LANCZOS3 -> ResampleFilter.LANCZOS3
    LocalResizeFilter.NOHALO -> ResampleFilter.NOHALO
    LocalResizeFilter.LOHALO -> ResampleFilter.LOHALO
    LocalResizeFilter.EPX -> ResampleFilter.EPX
    LocalResizeFilter.HQX -> ResampleFilter.HQX
    LocalResizeFilter.XBRZ -> ResampleFilter.XBRZ
    LocalResizeFilter.EDGE_DIRECTED_INTERPOLATION -> ResampleFilter.EDGE_DIRECTED_INTERPOLATION
}
