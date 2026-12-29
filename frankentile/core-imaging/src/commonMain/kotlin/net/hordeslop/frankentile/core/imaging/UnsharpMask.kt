// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.imaging

import net.hordeslop.frankentile.core.model.UnsharpMaskConfig
import net.hordeslop.frankentile.core.platform.RawPixelImage
import net.hordeslop.resamplers.PixelImage
import net.hordeslop.resamplers.UnsharpMask as LibraryUnsharpMask
import net.hordeslop.resamplers.UnsharpMaskConfig as LibraryUnsharpMaskConfig

/**
 * Adapter delegating separable Gaussian Unsharp Mask sharpening to `net.hordeslop.resamplers`.
 */
object UnsharpMask {
    fun apply(source: RawPixelImage, config: UnsharpMaskConfig): RawPixelImage =
        LibraryUnsharpMask.apply(
            source = PixelImage(
                width = source.width,
                height = source.height,
                rgba = source.rgba,
                hasAlpha = source.hasAlpha,
            ),
            config = LibraryUnsharpMaskConfig(
                enabled = config.enabled,
                amount = config.amount,
                radiusPx = config.radiusPx,
                threshold = config.threshold,
                luminanceOnly = config.luminanceOnly,
            ),
        ).let { out ->
            RawPixelImage(
                width = out.width,
                height = out.height,
                rgba = out.rgba,
                hasAlpha = out.hasAlpha,
            )
        }
}
