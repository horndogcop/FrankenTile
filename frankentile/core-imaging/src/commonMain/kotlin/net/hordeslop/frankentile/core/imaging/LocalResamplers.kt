// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.imaging

import net.hordeslop.frankentile.core.model.LocalResizeFilter
import net.hordeslop.frankentile.core.platform.RawPixelImage

/**
 * Pure-Kotlin `commonMain` implementation of all 12 [LocalResizeFilter] algorithms.
 * All filtering runs in premultiplied linear RGB to prevent dark edge halos around
 * semi-transparent pixels and guarantee identical results across Android, iOS, Desktop, and Wasm.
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
    ): RawPixelImage {
        require(targetWidth > 0 && targetHeight > 0) {
            "Target dimensions must be positive, got ${targetWidth}x$targetHeight"
        }
        if (source.width == targetWidth && source.height == targetHeight) {
            return source.copy(rgba = source.rgba.copyOf())
        }

        return when (filter) {
            LocalResizeFilter.NEAREST -> resizeNearest(source, targetWidth, targetHeight)
            LocalResizeFilter.BILINEAR -> resizeSeparable(source, targetWidth, targetHeight, 1.0, ::bilinearWeight)
            LocalResizeFilter.BICUBIC_CATMULL_ROM -> resizeSeparable(source, targetWidth, targetHeight, 2.0) { x ->
                keysCubic(x, 0.0, 0.5)
            }
            LocalResizeFilter.BICUBIC_MITCHELL_NETRAVALI -> resizeSeparable(source, targetWidth, targetHeight, 2.0) { x ->
                keysCubic(x, MITCHELL_B, MITCHELL_C)
            }
            LocalResizeFilter.LANCZOS2 -> resizeSeparable(source, targetWidth, targetHeight, 2.0) { x ->
                lanczos(x, 2.0)
            }
            LocalResizeFilter.LANCZOS3 -> resizeSeparable(source, targetWidth, targetHeight, 3.0) { x ->
                lanczos(x, 3.0)
            }
            LocalResizeFilter.NOHALO -> resizeNoHalo(source, targetWidth, targetHeight)
            LocalResizeFilter.LOHALO -> resizeLoHaloEwa(source, targetWidth, targetHeight)
            LocalResizeFilter.EPX -> resizePixelArt(source, targetWidth, targetHeight, reconcileFilter, ::scaleEpx2x)
            LocalResizeFilter.HQX -> {
                val factor = pixelArtScale.coerceIn(2, 4)
                resizePixelArt(source, targetWidth, targetHeight, reconcileFilter) { img ->
                    scaleHqx(img, factor)
                }
            }
            LocalResizeFilter.XBRZ -> {
                val factor = pixelArtScale.coerceIn(2, 6)
                resizePixelArt(source, targetWidth, targetHeight, reconcileFilter) { img ->
                    scaleXbrz(img, factor)
                }
            }
            LocalResizeFilter.EDGE_DIRECTED_INTERPOLATION -> resizeNedi(source, targetWidth, targetHeight)
        }
    }

    /** Exact integer pixel-art scaling helper exposed for testing and exact-scale pre-upscale paths. */
    fun scaleExactPixelArt(
        source: RawPixelImage,
        filter: LocalResizeFilter,
        scale: Int,
    ): RawPixelImage = when (filter) {
        LocalResizeFilter.EPX -> scaleEpx2x(source)
        LocalResizeFilter.HQX -> scaleHqx(source, scale.coerceIn(2, 4))
        LocalResizeFilter.XBRZ -> scaleXbrz(source, scale.coerceIn(2, 6))
        LocalResizeFilter.NEAREST -> resizeNearest(source, source.width * scale.coerceAtLeast(1), source.height * scale.coerceAtLeast(1))
        else -> resize(source, source.width * scale.coerceAtLeast(1), source.height * scale.coerceAtLeast(1), filter)
    }
}
