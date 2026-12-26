// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.imaging

import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.EdgePaddingMode
import net.hordeslop.frankentile.core.model.LocalResizeFilter
import net.hordeslop.frankentile.core.model.PreUpscaleConfig
import net.hordeslop.frankentile.core.model.ScaleMismatchStrategy
import net.hordeslop.frankentile.core.model.TileId
import net.hordeslop.frankentile.core.model.TileRect
import net.hordeslop.frankentile.core.model.UnsharpMaskConfig
import net.hordeslop.frankentile.core.platform.RawPixelImage
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Describes how a pre-upscaled tile was prepared for AI Horde `i2i` upload, including
 * any edge padding added to hit a multiple of 64 without unnecessary resampling.
 */
data class PreUpscalePreparation(
    val uploadTile: RawPixelImage,
    val contentWidth: Int,
    val contentHeight: Int,
    val requestWidth: Int,
    val requestHeight: Int,
    val padLeft: Int = 0,
    val padTop: Int = 0,
    val padRight: Int = 0,
    val padBottom: Int = 0,
    val usedStrategy: ScaleMismatchStrategy? = null,
) {
    val hasPadding: Boolean
        get() = padLeft > 0 || padTop > 0 || padRight > 0 || padBottom > 0
}

/**
 * Pure-Kotlin helper shared between `core-imaging`, `core-orchestrator`, and tests to:
 * - edge-pad exact-scale pre-upscaled tiles to ×64 with **zero resampling**,
 * - reconcile fixed-scale mismatches across all 3 [ScaleMismatchStrategy] modes,
 * - crop padding back off and finalize tile dimensions cleanly before stitching.
 */
object PreUpscalePipeline {
    private const val MULTIPLE_OF_64 = 64
    private val edgePadder = DefaultEdgePadder()

    /** Returns true when a fixed-scale pre-upscaler's native dimensions differ from the i2i target. */
    fun hasScaleMismatch(preUpscaledWidth: Int, preUpscaledHeight: Int, targetWidth: Int, targetHeight: Int): Boolean =
        preUpscaledWidth != targetWidth || preUpscaledHeight != targetHeight

    /** Returns true when [preUpscale] has a fixed native scale that differs from [targetScaleFactor]. */
    fun hasScaleMismatch(preUpscale: PreUpscaleConfig, targetScaleFactor: Double): Boolean = when (preUpscale) {
        PreUpscaleConfig.None -> false
        is PreUpscaleConfig.Local -> {
            if (preUpscale.filter.supportedFactors.isEmpty()) {
                false
            } else {
                val chosenFactor = effectivePixelArtFactor(preUpscale.filter, preUpscale.pixelArtScale)
                abs(chosenFactor.toDouble() - targetScaleFactor) > 1e-4
            }
        }
        is PreUpscaleConfig.RemoteAlchemist -> abs(preUpscale.upscaler.scaleFactor.toDouble() - targetScaleFactor) > 1e-4
    }

    /** Clamps [requested] pixel-art factor to the filter's supported integer factors. */
    fun effectivePixelArtFactor(filter: LocalResizeFilter, requested: Int): Int {
        val supported = filter.supportedFactors
        if (supported.isEmpty()) return requested
        return requested.coerceIn(supported.first(), supported.last())
    }

    /**
     * Prepares a pre-upscaled tile for Pass-2 `i2i` submission.
     * - When dimensions match `[targetWidth] x [targetHeight]`, performs **zero resampling**:
     *   applies optional Unsharp Mask and edge-pads to the next multiple of 64.
     * - When dimensions differ, applies [strategy] (`RESIZE_BEFORE_I2I`, `I2I_AT_NATIVE_THEN_RESIZE`,
     *   or `SERVER_LATENT_RESIZE`).
     */
    fun prepareForI2i(
        preUpscaledTile: RawPixelImage,
        targetWidth: Int,
        targetHeight: Int,
        edgePaddingMode: EdgePaddingMode,
        strategy: ScaleMismatchStrategy,
        reconcileFilter: LocalResizeFilter,
        unsharpMask: UnsharpMaskConfig = UnsharpMaskConfig(),
    ): PreUpscalePreparation {
        require(targetWidth > 0 && targetHeight > 0) {
            "Target dimensions must be positive, got ${targetWidth}x$targetHeight"
        }

        val mismatch = hasScaleMismatch(preUpscaledTile.width, preUpscaledTile.height, targetWidth, targetHeight)
        if (!mismatch) {
            val sharpened = UnsharpMask.apply(preUpscaledTile, unsharpMask)
            return padTo64(
                content = sharpened,
                requestWidth = PixelOps.ceilToMultiple(sharpened.width, MULTIPLE_OF_64).coerceAtLeast(MULTIPLE_OF_64),
                requestHeight = PixelOps.ceilToMultiple(sharpened.height, MULTIPLE_OF_64).coerceAtLeast(MULTIPLE_OF_64),
                edgePaddingMode = edgePaddingMode,
                usedStrategy = null,
            )
        }

        return when (strategy) {
            ScaleMismatchStrategy.RESIZE_BEFORE_I2I -> {
                val safeFilter = nonFixedFilter(reconcileFilter)
                val resized = LocalResampler.resize(preUpscaledTile, targetWidth, targetHeight, safeFilter)
                val sharpened = UnsharpMask.apply(resized, unsharpMask)
                val reqW = PixelOps.ceilToMultiple(sharpened.width, MULTIPLE_OF_64).coerceAtLeast(MULTIPLE_OF_64)
                val reqH = PixelOps.ceilToMultiple(sharpened.height, MULTIPLE_OF_64).coerceAtLeast(MULTIPLE_OF_64)
                validateUploadBounds(reqW, reqH)
                padTo64(
                    content = sharpened,
                    requestWidth = reqW,
                    requestHeight = reqH,
                    edgePaddingMode = edgePaddingMode,
                    usedStrategy = ScaleMismatchStrategy.RESIZE_BEFORE_I2I,
                )
            }

            ScaleMismatchStrategy.I2I_AT_NATIVE_THEN_RESIZE -> {
                val paddedW = PixelOps.ceilToMultiple(preUpscaledTile.width, MULTIPLE_OF_64).coerceAtLeast(MULTIPLE_OF_64)
                val paddedH = PixelOps.ceilToMultiple(preUpscaledTile.height, MULTIPLE_OF_64).coerceAtLeast(MULTIPLE_OF_64)
                validateUploadBounds(paddedW, paddedH)
                val sharpened = UnsharpMask.apply(preUpscaledTile, unsharpMask)
                padTo64(
                    content = sharpened,
                    requestWidth = paddedW,
                    requestHeight = paddedH,
                    edgePaddingMode = edgePaddingMode,
                    usedStrategy = ScaleMismatchStrategy.I2I_AT_NATIVE_THEN_RESIZE,
                )
            }

            ScaleMismatchStrategy.SERVER_LATENT_RESIZE -> {
                val paddedW = PixelOps.ceilToMultiple(preUpscaledTile.width, MULTIPLE_OF_64).coerceAtLeast(MULTIPLE_OF_64)
                val paddedH = PixelOps.ceilToMultiple(preUpscaledTile.height, MULTIPLE_OF_64).coerceAtLeast(MULTIPLE_OF_64)
                validateUploadBounds(paddedW, paddedH)
                val reqW = PixelOps.ceilToMultiple(targetWidth, MULTIPLE_OF_64)
                    .coerceIn(MULTIPLE_OF_64, AppSettings.MAX_I2I_OUTPUT_DIMENSION)
                val reqH = PixelOps.ceilToMultiple(targetHeight, MULTIPLE_OF_64)
                    .coerceIn(MULTIPLE_OF_64, AppSettings.MAX_I2I_OUTPUT_DIMENSION)
                val sharpened = UnsharpMask.apply(preUpscaledTile, unsharpMask)
                padTo64(
                    content = sharpened,
                    requestWidth = reqW,
                    requestHeight = reqH,
                    edgePaddingMode = edgePaddingMode,
                    usedStrategy = ScaleMismatchStrategy.SERVER_LATENT_RESIZE,
                )
            }
        }
    }

    /**
     * Crops padding back off a returned Pass-2 `i2i` tile and reconciles to exact
     * `[targetWidth] x [targetHeight]` using [reconcileFilter] only when needed.
     */
    fun cropAndReconcileReturnedTile(
        raw: RawPixelImage,
        prep: PreUpscalePreparation,
        targetWidth: Int,
        targetHeight: Int,
        reconcileFilter: LocalResizeFilter,
    ): RawPixelImage {
        val paddedUploadW = prep.uploadTile.width
        val paddedUploadH = prep.uploadTile.height
        val cropped = if (prep.hasPadding && raw.width > 0 && raw.height > 0 && paddedUploadW > 0 && paddedUploadH > 0) {
            val ratioX = raw.width.toDouble() / paddedUploadW.toDouble()
            val ratioY = raw.height.toDouble() / paddedUploadH.toDouble()
            val rawContentW = (prep.contentWidth * ratioX).roundToInt().coerceIn(1, raw.width)
            val rawContentH = (prep.contentHeight * ratioY).roundToInt().coerceIn(1, raw.height)
            val cropX = (prep.padLeft * ratioX).roundToInt().coerceIn(0, (raw.width - rawContentW).coerceAtLeast(0))
            val cropY = (prep.padTop * ratioY).roundToInt().coerceIn(0, (raw.height - rawContentH).coerceAtLeast(0))
            cropRegion(raw, cropX, cropY, rawContentW, rawContentH)
        } else {
            raw
        }

        if (cropped.width == targetWidth && cropped.height == targetHeight) {
            return cropped
        }
        return LocalResampler.resize(cropped, targetWidth, targetHeight, nonFixedFilter(reconcileFilter))
    }

    /** Extracts a rectangular RGBA region of size `[width] x [height]` starting at `([x], [y])`. */
    fun cropRegion(source: RawPixelImage, x: Int, y: Int, width: Int, height: Int): RawPixelImage {
        require(width > 0 && height > 0 && source.width > 0 && source.height > 0) {
            "Crop source (${source.width}x${source.height}) and region (${width}x${height}) must be positive."
        }
        val out = ByteArray(width * height * 4)
        val clampedX = x.coerceIn(0, source.width - 1)
        val copyBytes = min(width, source.width - clampedX) * 4
        for (row in 0 until height) {
            val srcY = (y + row).coerceIn(0, source.height - 1)
            val srcOffset = PixelOps.offset(clampedX, srcY, source.width)
            val dstOffset = row * width * 4
            if (copyBytes > 0) {
                source.rgba.copyInto(out, dstOffset, srcOffset, srcOffset + copyBytes)
            }
        }
        return RawPixelImage(width = width, height = height, rgba = out, hasAlpha = source.hasAlpha)
    }

    private fun padTo64(
        content: RawPixelImage,
        requestWidth: Int,
        requestHeight: Int,
        edgePaddingMode: EdgePaddingMode,
        usedStrategy: ScaleMismatchStrategy?,
    ): PreUpscalePreparation {
        val paddedW = PixelOps.ceilToMultiple(content.width, MULTIPLE_OF_64).coerceAtLeast(MULTIPLE_OF_64)
        val paddedH = PixelOps.ceilToMultiple(content.height, MULTIPLE_OF_64).coerceAtLeast(MULTIPLE_OF_64)
        val padRight = (paddedW - content.width).coerceAtLeast(0)
        val padBottom = (paddedH - content.height).coerceAtLeast(0)
        val uploadTile = if (padRight == 0 && padBottom == 0) {
            content
        } else {
            val padRect = TileRect(
                id = TileId("preupscale"),
                col = 0,
                row = 0,
                srcX = 0,
                srcY = 0,
                srcWidth = content.width,
                srcHeight = content.height,
                padLeft = 0,
                padTop = 0,
                padRight = padRight,
                padBottom = padBottom,
                targetX = 0,
                targetY = 0,
                targetWidth = content.width,
                targetHeight = content.height,
                requestWidth = requestWidth,
                requestHeight = requestHeight,
            )
            edgePadder.extractAndPad(content, padRect, edgePaddingMode)
        }
        return PreUpscalePreparation(
            uploadTile = uploadTile,
            contentWidth = content.width,
            contentHeight = content.height,
            requestWidth = requestWidth,
            requestHeight = requestHeight,
            padLeft = 0,
            padTop = 0,
            padRight = padRight,
            padBottom = padBottom,
            usedStrategy = usedStrategy,
        )
    }

    private fun validateUploadBounds(paddedWidth: Int, paddedHeight: Int) {
        require(paddedWidth <= AppSettings.MAX_I2I_INPUT_DIMENSION && paddedHeight <= AppSettings.MAX_I2I_INPUT_DIMENSION) {
            "Padded pre-upscaled tile (${paddedWidth}x$paddedHeight) exceeds AI Horde i2i input limit (${AppSettings.MAX_I2I_INPUT_DIMENSION} px). Choose RESIZE_BEFORE_I2I or reduce tile size."
        }
    }

    private fun nonFixedFilter(filter: LocalResizeFilter): LocalResizeFilter =
        if (filter.supportedFactors.isNotEmpty()) LocalResizeFilter.BICUBIC_CATMULL_ROM else filter
}
