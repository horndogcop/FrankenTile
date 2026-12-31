// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.imaging

import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.EdgePaddingMode
import net.hordeslop.frankentile.core.model.LocalResizeFilter
import net.hordeslop.frankentile.core.model.PreUpscaleConfig
import net.hordeslop.frankentile.core.model.ScaleMismatchStrategy
import net.hordeslop.frankentile.core.model.TileId
import net.hordeslop.frankentile.core.model.TilePlan
import net.hordeslop.frankentile.core.model.TileRect
import net.hordeslop.frankentile.core.model.UnsharpMaskConfig
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.ceilToMultiple
import net.hordeslop.frankentile.core.platform.RawPixelImage
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Planned dimensions and edge-padding layout for submitting a pre-upscaled tile to AI Horde `i2i`.
 */
data class PreparedTileGeometry(
    val contentWidth: Int,
    val contentHeight: Int,
    val paddedWidth: Int,
    val paddedHeight: Int,
    val requestWidth: Int,
    val requestHeight: Int,
    val usedStrategy: ScaleMismatchStrategy?,
) {
    val padRight: Int get() = (paddedWidth - contentWidth).coerceAtLeast(0)
    val padBottom: Int get() = (paddedHeight - contentHeight).coerceAtLeast(0)
}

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
 * Shared target canvas geometry and scale factor for a re-split Pass-2 `i2i` plan.
 */
data class Pass2CanvasSpec(
    val canvasWidth: Int,
    val canvasHeight: Int,
    val needsPreResize: Boolean,
    val pass2TileSize: Int,
    val pass2Overlap: Int,
    val pass2ScaleFactor: Double,
)

/**
 * Expected Pass-2 request geometry and tile count used by pre-flight `dry_run` estimation.
 */
data class Pass2DryRunPreview(
    val requestWidth: Int,
    val requestHeight: Int,
    val tileCount: Int,
    val resplitApplied: Boolean,
    val workerMaxDimension: Int? = null,
)

/**
 * Pure-Kotlin helper shared between `core-imaging`, `core-orchestrator`, and tests to:
 * - edge-pad exact-scale pre-upscaled tiles to ×64 with **zero resampling**,
 * - reconcile fixed-scale mismatches across all 3 [ScaleMismatchStrategy] modes,
 * - crop padding back off and finalize tile dimensions cleanly before stitching.
 */
object PreUpscalePipeline {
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
     * Computes the largest safe Pass-2 `i2i` tile size (multiple of 64) respecting the
     * configured max tile size, optional worker dimension cap, and AI Horde's 2048 px ceiling.
     */
    fun computePass2MaxTileSize(
        configuredMaxTileSize: Int,
        workerMaxDimension: Int? = null,
    ): Int {
        val multiple = AppSettings.I2I_DIMENSION_MULTIPLE
        val capped = listOfNotNull(
            configuredMaxTileSize.coerceAtLeast(multiple),
            workerMaxDimension?.takeIf { it > 0 },
            AppSettings.MAX_I2I_INPUT_DIMENSION,
        ).min()
        return ((capped / multiple) * multiple).coerceAtLeast(multiple)
    }

    /** Returns true when a Pass-1 tile's prepared Pass-2 geometry exceeds input or output caps. */
    fun exceedsPass2Limits(
        geometry: PreparedTileGeometry,
        maxInputDimension: Int,
    ): Boolean =
        geometry.paddedWidth > maxInputDimension ||
            geometry.paddedHeight > maxInputDimension ||
            geometry.requestWidth > AppSettings.MAX_I2I_OUTPUT_DIMENSION ||
            geometry.requestHeight > AppSettings.MAX_I2I_OUTPUT_DIMENSION

    /**
     * Resolves Pass-2 canvas dimensions, tile size, overlap, and scale factor from a merged
     * Pass-1 canvas and target [plan], shared by orchestrator execution and dry-run previewing.
     */
    fun planPass2CanvasSpec(
        plan: TilePlan,
        pass1Width: Int,
        pass1Height: Int,
        strategy: ScaleMismatchStrategy,
        workerMaxDimension: Int? = null,
    ): Pass2CanvasSpec {
        val targetOutputW = plan.outputWidth
        val targetOutputH = plan.outputHeight
        val dimsMatch = pass1Width == targetOutputW && pass1Height == targetOutputH
        val pass2HardLimit = computePass2MaxTileSize(
            configuredMaxTileSize = AppSettings.MAX_I2I_INPUT_DIMENSION,
            workerMaxDimension = workerMaxDimension,
        )
        val pass2TileSize = computePass2MaxTileSize(
            configuredMaxTileSize = plan.config.tileSize,
            workerMaxDimension = workerMaxDimension,
        )
        val pass2Overlap = plan.config.overlap.coerceIn(0, (pass2TileSize / 2 - 1).coerceAtLeast(0))

        return when {
            dimsMatch -> Pass2CanvasSpec(
                canvasWidth = pass1Width,
                canvasHeight = pass1Height,
                needsPreResize = false,
                pass2TileSize = pass2TileSize,
                pass2Overlap = pass2Overlap,
                pass2ScaleFactor = 1.0,
            )
            strategy == ScaleMismatchStrategy.RESIZE_BEFORE_I2I -> Pass2CanvasSpec(
                canvasWidth = targetOutputW,
                canvasHeight = targetOutputH,
                needsPreResize = true,
                pass2TileSize = pass2TileSize,
                pass2Overlap = pass2Overlap,
                pass2ScaleFactor = 1.0,
            )
            strategy == ScaleMismatchStrategy.SERVER_LATENT_RESIZE -> {
                val candidateScale = targetOutputW.toDouble() / pass1Width.coerceAtLeast(1).toDouble()
                val ratioY = targetOutputH.toDouble() / pass1Height.coerceAtLeast(1).toDouble()
                val uniformScale = abs(candidateScale - ratioY) < 0.01
                val inScaleRange = candidateScale.isFinite() &&
                    candidateScale in AppSettings.MIN_SCALE_FACTOR..AppSettings.MAX_SCALE_FACTOR
                val multiple = AppSettings.I2I_DIMENSION_MULTIPLE
                val outTileDim = if (inScaleRange) {
                    ceilToMultiple((pass2TileSize * candidateScale).roundToInt().coerceAtLeast(1), multiple)
                } else {
                    Int.MAX_VALUE
                }
                val paddedInputDim = if (inScaleRange && candidateScale > 0.0) {
                    max(pass2TileSize, (outTileDim / candidateScale).roundToInt())
                } else {
                    Int.MAX_VALUE
                }
                val canLatent = uniformScale &&
                    inScaleRange &&
                    outTileDim <= AppSettings.MAX_I2I_OUTPUT_DIMENSION &&
                    paddedInputDim <= pass2HardLimit
                Pass2CanvasSpec(
                    canvasWidth = pass1Width,
                    canvasHeight = pass1Height,
                    needsPreResize = false,
                    pass2TileSize = pass2TileSize,
                    pass2Overlap = pass2Overlap,
                    pass2ScaleFactor = if (canLatent) candidateScale else 1.0,
                )
            }
            else -> Pass2CanvasSpec(
                canvasWidth = pass1Width,
                canvasHeight = pass1Height,
                needsPreResize = false,
                pass2TileSize = pass2TileSize,
                pass2Overlap = pass2Overlap,
                pass2ScaleFactor = 1.0,
            )
        }
    }

    /** Builds a [TilePlan] for a re-split Pass-2 canvas described by [spec]. */
    fun buildPass2Plan(
        plan: TilePlan,
        mode: UpscaleModeConfig.Img2Img,
        spec: Pass2CanvasSpec,
        tilePlanner: TilePlanner,
    ): TilePlan {
        val pass2Config = plan.config.copy(
            tileSize = spec.pass2TileSize,
            overlap = spec.pass2Overlap,
            scaleFactor = spec.pass2ScaleFactor,
        )
        val pass2Mode = mode.copy(
            inlineUpscaleFactor = spec.pass2ScaleFactor,
            preUpscale = PreUpscaleConfig.None,
        )
        return tilePlanner.plan(
            sourceWidth = spec.canvasWidth,
            sourceHeight = spec.canvasHeight,
            config = pass2Config,
            mode = pass2Mode,
        )
    }

    /**
     * Computes the expected Pass-2 sample request dimensions and tile count for pre-flight
     * `dry_run` estimation, accounting for persisted or projected dual-pass re-splitting.
     */
    fun planPass2DryRunPreview(
        plan: TilePlan,
        mode: UpscaleModeConfig.Img2Img,
        tilePlanner: TilePlanner,
        workerMaxDimension: Int? = null,
        existingPass2Plan: TilePlan? = null,
        cachedFullPass1Width: Int? = null,
        cachedFullPass1Height: Int? = null,
    ): Pass2DryRunPreview {
        if (existingPass2Plan != null) {
            val sample = existingPass2Plan.tiles.firstOrNull()
            return Pass2DryRunPreview(
                requestWidth = sample?.effectiveRequestWidth ?: existingPass2Plan.config.tileSize,
                requestHeight = sample?.effectiveRequestHeight ?: existingPass2Plan.config.tileSize,
                tileCount = existingPass2Plan.totalTiles.coerceAtLeast(1),
                resplitApplied = true,
                workerMaxDimension = workerMaxDimension,
            )
        }

        val remotePre = mode.preUpscale as? PreUpscaleConfig.RemoteAlchemist
        if (remotePre == null || plan.tiles.isEmpty()) {
            val sample = plan.tiles.firstOrNull()
            return Pass2DryRunPreview(
                requestWidth = sample?.effectiveRequestWidth ?: plan.config.tileSize,
                requestHeight = sample?.effectiveRequestHeight ?: plan.config.tileSize,
                tileCount = plan.totalTiles.coerceAtLeast(1),
                resplitApplied = false,
                workerMaxDimension = workerMaxDimension,
            )
        }

        val pass2HardLimit = computePass2MaxTileSize(
            configuredMaxTileSize = AppSettings.MAX_I2I_INPUT_DIMENSION,
            workerMaxDimension = workerMaxDimension,
        )
        val hasCachedFull = (cachedFullPass1Width ?: 0) > 0 && (cachedFullPass1Height ?: 0) > 0
        val mergedW = if (hasCachedFull) {
            cachedFullPass1Width!!
        } else {
            (plan.sourceWidth * remotePre.upscaler.scaleFactor).coerceAtLeast(1)
        }
        val mergedH = if (hasCachedFull) {
            cachedFullPass1Height!!
        } else {
            (plan.sourceHeight * remotePre.upscaler.scaleFactor).coerceAtLeast(1)
        }

        val sampleGeometries = plan.tiles.map { rect ->
            val preW: Int
            val preH: Int
            if (hasCachedFull && plan.sourceWidth > 0 && plan.sourceHeight > 0) {
                val sx = mergedW.toDouble() / plan.sourceWidth.toDouble()
                val sy = mergedH.toDouble() / plan.sourceHeight.toDouble()
                val cx = (rect.srcX * sx).roundToInt().coerceIn(0, (mergedW - 1).coerceAtLeast(0))
                val cy = (rect.srcY * sy).roundToInt().coerceIn(0, (mergedH - 1).coerceAtLeast(0))
                val endX = ((rect.srcX + rect.srcWidth) * sx).roundToInt().coerceIn(cx + 1, mergedW)
                val endY = ((rect.srcY + rect.srcHeight) * sy).roundToInt().coerceIn(cy + 1, mergedH)
                preW = (endX - cx).coerceAtLeast(1)
                preH = (endY - cy).coerceAtLeast(1)
            } else {
                preW = (rect.srcWidth * remotePre.upscaler.scaleFactor).coerceAtLeast(1)
                preH = (rect.srcHeight * remotePre.upscaler.scaleFactor).coerceAtLeast(1)
            }
            planPreparedGeometry(
                preUpscaledWidth = preW,
                preUpscaledHeight = preH,
                targetWidth = rect.targetWidth,
                targetHeight = rect.targetHeight,
                strategy = remotePre.mismatchStrategy,
                validateBounds = false,
            )
        }

        if (sampleGeometries.any { exceedsPass2Limits(it, pass2HardLimit) }) {
            val spec = planPass2CanvasSpec(
                plan = plan,
                pass1Width = mergedW,
                pass1Height = mergedH,
                strategy = remotePre.mismatchStrategy,
                workerMaxDimension = workerMaxDimension,
            )
            val pass2Plan = buildPass2Plan(
                plan = plan,
                mode = mode,
                spec = spec,
                tilePlanner = tilePlanner,
            )
            val sample = pass2Plan.tiles.firstOrNull()
            return Pass2DryRunPreview(
                requestWidth = sample?.effectiveRequestWidth ?: pass2Plan.config.tileSize,
                requestHeight = sample?.effectiveRequestHeight ?: pass2Plan.config.tileSize,
                tileCount = pass2Plan.totalTiles.coerceAtLeast(1),
                resplitApplied = true,
                workerMaxDimension = workerMaxDimension,
            )
        }

        val firstGeom = sampleGeometries.first()
        return Pass2DryRunPreview(
            requestWidth = firstGeom.requestWidth,
            requestHeight = firstGeom.requestHeight,
            tileCount = plan.totalTiles.coerceAtLeast(1),
            resplitApplied = false,
            workerMaxDimension = workerMaxDimension,
        )
    }

    /**
     * Plans the upload padding and AI Horde request geometry for a pre-upscaled tile without
     * mutating pixel buffers, shared between live submission and resume recovery.
     */
    fun planPreparedGeometry(
        preUpscaledWidth: Int,
        preUpscaledHeight: Int,
        targetWidth: Int,
        targetHeight: Int,
        strategy: ScaleMismatchStrategy,
        validateBounds: Boolean = true,
    ): PreparedTileGeometry {
        require(preUpscaledWidth > 0 && preUpscaledHeight > 0) {
            "Pre-upscaled dimensions must be positive, got ${preUpscaledWidth}x$preUpscaledHeight"
        }
        require(targetWidth > 0 && targetHeight > 0) {
            "Target dimensions must be positive, got ${targetWidth}x$targetHeight"
        }

        val multiple = AppSettings.I2I_DIMENSION_MULTIPLE
        val mismatch = hasScaleMismatch(preUpscaledWidth, preUpscaledHeight, targetWidth, targetHeight)
        val contentWidth: Int
        val contentHeight: Int
        val requestWidth: Int
        val requestHeight: Int
        val usedStrategy: ScaleMismatchStrategy?

        if (!mismatch) {
            contentWidth = preUpscaledWidth
            contentHeight = preUpscaledHeight
            requestWidth = ceilToMultiple(contentWidth, multiple).coerceAtLeast(multiple)
            requestHeight = ceilToMultiple(contentHeight, multiple).coerceAtLeast(multiple)
            usedStrategy = null
        } else {
            when (strategy) {
                ScaleMismatchStrategy.RESIZE_BEFORE_I2I -> {
                    contentWidth = targetWidth
                    contentHeight = targetHeight
                    requestWidth = ceilToMultiple(contentWidth, multiple).coerceAtLeast(multiple)
                    requestHeight = ceilToMultiple(contentHeight, multiple).coerceAtLeast(multiple)
                    usedStrategy = ScaleMismatchStrategy.RESIZE_BEFORE_I2I
                }

                ScaleMismatchStrategy.I2I_AT_NATIVE_THEN_RESIZE -> {
                    contentWidth = preUpscaledWidth
                    contentHeight = preUpscaledHeight
                    requestWidth = ceilToMultiple(contentWidth, multiple).coerceAtLeast(multiple)
                    requestHeight = ceilToMultiple(contentHeight, multiple).coerceAtLeast(multiple)
                    usedStrategy = ScaleMismatchStrategy.I2I_AT_NATIVE_THEN_RESIZE
                }

                ScaleMismatchStrategy.SERVER_LATENT_RESIZE -> {
                    contentWidth = preUpscaledWidth
                    contentHeight = preUpscaledHeight
                    requestWidth = ceilToMultiple(targetWidth, multiple)
                        .coerceIn(multiple, AppSettings.MAX_I2I_OUTPUT_DIMENSION)
                    requestHeight = ceilToMultiple(targetHeight, multiple)
                        .coerceIn(multiple, AppSettings.MAX_I2I_OUTPUT_DIMENSION)
                    usedStrategy = ScaleMismatchStrategy.SERVER_LATENT_RESIZE
                }
            }
        }

        val paddedWidth = ceilToMultiple(contentWidth, multiple).coerceAtLeast(multiple)
        val paddedHeight = ceilToMultiple(contentHeight, multiple).coerceAtLeast(multiple)
        if (validateBounds && mismatch) {
            validateUploadBounds(paddedWidth, paddedHeight)
        }
        return PreparedTileGeometry(
            contentWidth = contentWidth,
            contentHeight = contentHeight,
            paddedWidth = paddedWidth,
            paddedHeight = paddedHeight,
            requestWidth = requestWidth,
            requestHeight = requestHeight,
            usedStrategy = usedStrategy,
        )
    }

    /** Reconstructs [PreUpscalePreparation] metadata (without pixel data) for offline resume recovery. */
    fun reconstructPreparation(
        preUpscaledWidth: Int,
        preUpscaledHeight: Int,
        targetWidth: Int,
        targetHeight: Int,
        strategy: ScaleMismatchStrategy,
    ): PreUpscalePreparation {
        val geometry = planPreparedGeometry(
            preUpscaledWidth = preUpscaledWidth,
            preUpscaledHeight = preUpscaledHeight,
            targetWidth = targetWidth,
            targetHeight = targetHeight,
            strategy = strategy,
            validateBounds = false,
        )
        return PreUpscalePreparation(
            uploadTile = RawPixelImage(
                width = geometry.paddedWidth,
                height = geometry.paddedHeight,
                rgba = ByteArray(0),
                hasAlpha = false,
            ),
            contentWidth = geometry.contentWidth,
            contentHeight = geometry.contentHeight,
            requestWidth = geometry.requestWidth,
            requestHeight = geometry.requestHeight,
            padLeft = 0,
            padTop = 0,
            padRight = geometry.padRight,
            padBottom = geometry.padBottom,
            usedStrategy = geometry.usedStrategy,
        )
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
        val geometry = planPreparedGeometry(
            preUpscaledWidth = preUpscaledTile.width,
            preUpscaledHeight = preUpscaledTile.height,
            targetWidth = targetWidth,
            targetHeight = targetHeight,
            strategy = strategy,
            validateBounds = true,
        )
        val contentImage = if (geometry.usedStrategy == ScaleMismatchStrategy.RESIZE_BEFORE_I2I) {
            val safeFilter = reconcileFilterFor(reconcileFilter)
            LocalResampler.resize(preUpscaledTile, targetWidth, targetHeight, safeFilter)
        } else {
            preUpscaledTile
        }
        val sharpened = UnsharpMask.apply(contentImage, unsharpMask)
        return padToMultiple(
            content = sharpened,
            geometry = geometry,
            edgePaddingMode = edgePaddingMode,
        )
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
        return LocalResampler.resize(cropped, targetWidth, targetHeight, reconcileFilterFor(reconcileFilter))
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

    private fun padToMultiple(
        content: RawPixelImage,
        geometry: PreparedTileGeometry,
        edgePaddingMode: EdgePaddingMode,
    ): PreUpscalePreparation {
        val padRight = geometry.padRight
        val padBottom = geometry.padBottom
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
                requestWidth = geometry.requestWidth,
                requestHeight = geometry.requestHeight,
            )
            edgePadder.extractAndPad(content, padRect, edgePaddingMode)
        }
        return PreUpscalePreparation(
            uploadTile = uploadTile,
            contentWidth = content.width,
            contentHeight = content.height,
            requestWidth = geometry.requestWidth,
            requestHeight = geometry.requestHeight,
            padLeft = 0,
            padTop = 0,
            padRight = padRight,
            padBottom = padBottom,
            usedStrategy = geometry.usedStrategy,
        )
    }

    private fun validateUploadBounds(paddedWidth: Int, paddedHeight: Int) {
        require(paddedWidth <= AppSettings.MAX_I2I_INPUT_DIMENSION && paddedHeight <= AppSettings.MAX_I2I_INPUT_DIMENSION) {
            "Padded pre-upscaled tile (${paddedWidth}x$paddedHeight) exceeds AI Horde i2i input limit (${AppSettings.MAX_I2I_INPUT_DIMENSION} px). Choose RESIZE_BEFORE_I2I or reduce tile size."
        }
    }

    /** Returns a continuous filter suitable for arbitrary reconciliation resizes. */
    fun reconcileFilterFor(filter: LocalResizeFilter): LocalResizeFilter =
        if (filter.supportedFactors.isNotEmpty()) LocalResizeFilter.BICUBIC_CATMULL_ROM else filter
}
