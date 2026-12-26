// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.imaging

import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.EdgePaddingMode
import net.hordeslop.frankentile.core.model.LocalResizeFilter
import net.hordeslop.frankentile.core.model.PreUpscaleConfig
import net.hordeslop.frankentile.core.model.ScaleMismatchStrategy
import net.hordeslop.frankentile.core.model.TileConfig
import net.hordeslop.frankentile.core.model.TileId
import net.hordeslop.frankentile.core.model.TilePlan
import net.hordeslop.frankentile.core.model.TileRect
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.ceilDiv
import net.hordeslop.frankentile.core.model.ceilToMultiple
import net.hordeslop.frankentile.core.platform.RawPixelImage
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Computes non-empty overlapping tiles covering the full source image while enforcing
 * mode-specific AI Horde v2 input/output ceilings (verified against Haidra-Org/ai-horde).
 */
class DefaultTilePlanner : TilePlanner {
    override fun plan(
        sourceWidth: Int,
        sourceHeight: Int,
        config: TileConfig,
        mode: UpscaleModeConfig,
    ): TilePlan {
        require(sourceWidth > 0 && sourceHeight > 0) {
            "Source dimensions must be positive, got ${sourceWidth}x$sourceHeight"
        }

        val scale = mode.scaleFactor
        validateModeLimits(config.tileSize, scale, mode)

        val xSpans = partitionAxis(sourceWidth, config.tileSize, config.overlap)
        val ySpans = partitionAxis(sourceHeight, config.tileSize, config.overlap)
        val cols = xSpans.size
        val rows = ySpans.size

        val outputWidth = (sourceWidth * scale).roundToInt().coerceAtLeast(1)
        val outputHeight = (sourceHeight * scale).roundToInt().coerceAtLeast(1)

        val tiles = ArrayList<TileRect>(cols * rows)
        for (row in 0 until rows) {
            val ySpan = ySpans[row]
            val yAxis = planAxisTile(
                axisLabel = "height",
                span = ySpan,
                isLast = row == rows - 1,
                outputDim = outputHeight,
                scale = scale,
                mode = mode,
            )

            for (col in 0 until cols) {
                val xSpan = xSpans[col]
                val xAxis = planAxisTile(
                    axisLabel = "width",
                    span = xSpan,
                    isLast = col == cols - 1,
                    outputDim = outputWidth,
                    scale = scale,
                    mode = mode,
                )

                tiles.add(
                    TileRect(
                        id = TileId("r${row}_c$col"),
                        col = col,
                        row = row,
                        srcX = xSpan.start,
                        srcY = ySpan.start,
                        srcWidth = xSpan.size,
                        srcHeight = ySpan.size,
                        padLeft = 0,
                        padTop = 0,
                        padRight = xAxis.padEnd,
                        padBottom = yAxis.padEnd,
                        targetX = xAxis.targetStart,
                        targetY = yAxis.targetStart,
                        targetWidth = xAxis.targetSize,
                        targetHeight = yAxis.targetSize,
                        requestWidth = xAxis.requestSize,
                        requestHeight = yAxis.requestSize,
                    ),
                )
            }
        }

        return TilePlan(
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
            outputWidth = outputWidth,
            outputHeight = outputHeight,
            cols = cols,
            rows = rows,
            config = config.copy(scaleFactor = scale),
            tiles = tiles,
        )
    }

    private data class AxisTileLayout(
        val targetStart: Int,
        val targetSize: Int,
        val requestSize: Int,
        val padEnd: Int,
    )

    private fun planAxisTile(
        axisLabel: String,
        span: AxisSpan,
        isLast: Boolean,
        outputDim: Int,
        scale: Double,
        mode: UpscaleModeConfig,
    ): AxisTileLayout {
        val targetStart = (span.start * scale).roundToInt().coerceIn(0, (outputDim - 1).coerceAtLeast(0))
        val targetEnd = if (isLast) {
            outputDim
        } else {
            ((span.start + span.size) * scale).roundToInt().coerceIn(targetStart + 1, outputDim)
        }
        val targetSize = (targetEnd - targetStart).coerceAtLeast(1)

        val requestSize: Int
        val paddedSize: Int
        when (mode) {
            is UpscaleModeConfig.Img2Img -> {
                val multiple = AppSettings.I2I_DIMENSION_MULTIPLE
                requestSize = ceilToMultiple(targetSize, multiple).coerceAtLeast(multiple)
                paddedSize = max(span.size, (requestSize / scale).roundToInt())
                require(paddedSize <= AppSettings.MAX_I2I_INPUT_DIMENSION) {
                    "Padded i2i tile input $axisLabel ($paddedSize) exceeds AI Horde limit (${AppSettings.MAX_I2I_INPUT_DIMENSION}). Reduce tile size slightly."
                }
                require(requestSize <= AppSettings.MAX_I2I_OUTPUT_DIMENSION) {
                    "Requested i2i output $axisLabel ($requestSize) exceeds AI Horde limit (${AppSettings.MAX_I2I_OUTPUT_DIMENSION})."
                }
            }

            is UpscaleModeConfig.Alchemist -> {
                paddedSize = span.size
                requestSize = paddedSize * mode.upscaler.scaleFactor
            }
        }
        return AxisTileLayout(
            targetStart = targetStart,
            targetSize = targetSize,
            requestSize = requestSize,
            padEnd = (paddedSize - span.size).coerceAtLeast(0),
        )
    }

    private fun validateModeLimits(tileSize: Int, scale: Double, mode: UpscaleModeConfig) {
        when (mode) {
            is UpscaleModeConfig.Img2Img -> {
                require(tileSize <= AppSettings.MAX_I2I_INPUT_DIMENSION) {
                    "i2i tile input size ($tileSize) exceeds AI Horde limit (${AppSettings.MAX_I2I_INPUT_DIMENSION})."
                }
                val multiple = AppSettings.I2I_DIMENSION_MULTIPLE
                val outDim = ceilToMultiple((tileSize * scale).roundToInt().coerceAtLeast(1), multiple)
                require(outDim <= AppSettings.MAX_I2I_OUTPUT_DIMENSION) {
                    "i2i output tile size ($outDim) exceeds AI Horde limit (${AppSettings.MAX_I2I_OUTPUT_DIMENSION})."
                }
                val effectiveInputDim = max(tileSize, (outDim / scale).roundToInt())
                require(effectiveInputDim <= AppSettings.MAX_I2I_INPUT_DIMENSION) {
                    "Padded i2i tile input size ($effectiveInputDim) exceeds AI Horde limit (${AppSettings.MAX_I2I_INPUT_DIMENSION}). Reduce tile size slightly."
                }
                val pre = mode.preUpscale
                if (pre is PreUpscaleConfig.RemoteAlchemist &&
                    pre.mismatchStrategy != ScaleMismatchStrategy.RESIZE_BEFORE_I2I &&
                    PreUpscalePipeline.hasScaleMismatch(pre, scale)
                ) {
                    val nativePadded = ceilToMultiple(tileSize * pre.upscaler.scaleFactor, multiple)
                    require(nativePadded <= AppSettings.MAX_I2I_INPUT_DIMENSION) {
                        "Native pre-upscaled tile ($nativePadded px) exceeds AI Horde i2i input limit (${AppSettings.MAX_I2I_INPUT_DIMENSION} px) for ${pre.mismatchStrategy}. Use RESIZE_BEFORE_I2I or reduce tile size."
                    }
                }
            }

            is UpscaleModeConfig.Alchemist -> {
                val tilePixels = tileSize.toLong() * tileSize.toLong()
                require(tilePixels <= AppSettings.MAX_ALCHEMIST_PIXELS) {
                    "Alchemist tile pixel count ($tilePixels) exceeds limit (${AppSettings.MAX_ALCHEMIST_PIXELS})."
                }
                val serverTilesPerSide = ceilDiv(tileSize, AppSettings.ALCHEMIST_SERVER_TILE_SIZE)
                val serverTiles = serverTilesPerSide * serverTilesPerSide
                require(serverTiles <= AppSettings.MAX_ALCHEMIST_SERVER_TILES) {
                    "Alchemist tile requires $serverTiles server tiles (max ${AppSettings.MAX_ALCHEMIST_SERVER_TILES})."
                }
            }
        }
    }

    private data class AxisSpan(val start: Int, val size: Int)

    /**
     * Distributes [dimension] across the minimum number of tiles (<= [maxTileSize]) so all
     * tiles are evenly sized (max 1 px difference) and every adjacent pair shares the exact
     * configured [overlap].
     */
    private fun partitionAxis(dimension: Int, maxTileSize: Int, overlap: Int): List<AxisSpan> {
        if (dimension <= maxTileSize) return listOf(AxisSpan(start = 0, size = dimension))
        val stride = maxTileSize - overlap
        val count = ceilDiv(dimension - maxTileSize, stride) + 1
        val totalSpan = dimension + (count - 1) * overlap
        val baseSize = totalSpan / count
        val remainder = totalSpan % count

        val spans = ArrayList<AxisSpan>(count)
        var start = 0
        for (i in 0 until count) {
            val size = baseSize + if (i < remainder) 1 else 0
            spans.add(AxisSpan(start = start, size = size))
            start += size - overlap
        }
        return spans
    }
}

/**
 * Zeroes RGB channels wherever alpha == 0 to avoid hidden color bleed when AI Horde
 * re-encodes uploaded source images to lossy WebP (quality=50) in R2.
 */
class DefaultTransparentPixelStripper : TransparentPixelStripper {
    override fun stripHiddenRgb(image: RawPixelImage): RawPixelImage {
        if (!image.hasAlpha) return image
        val out = image.rgba.copyOf()
        var i = 0
        while (i < out.size) {
            if (PixelOps.byteToInt(out[i + 3]) == 0) {
                out[i] = 0
                out[i + 1] = 0
                out[i + 2] = 0
            }
            i += 4
        }
        return image.copy(rgba = out)
    }
}

/**
 * Extracts a tile rectangle from the source image and fills padding margins according
 * to the selected [EdgePaddingMode].
 */
class DefaultEdgePadder : EdgePadder {
    override fun extractAndPad(
        source: RawPixelImage,
        tile: TileRect,
        mode: EdgePaddingMode,
    ): RawPixelImage {
        val outW = tile.paddedWidth
        val outH = tile.paddedHeight
        val out = ByteArray(outW * outH * 4)

        for (y in 0 until outH) {
            val rawSrcY = tile.srcY + y - tile.padTop
            for (x in 0 until outW) {
                val rawSrcX = tile.srcX + x - tile.padLeft
                val dstIdx = PixelOps.offset(x, y, outW)

                val inBounds = rawSrcX in 0 until source.width && rawSrcY in 0 until source.height
                if (!inBounds && mode == EdgePaddingMode.ZERO_TRANSPARENT) {
                    // ByteArray is zero-initialized (transparent black).
                    continue
                }

                val sx = when (mode) {
                    EdgePaddingMode.MIRROR_REFLECT -> PixelOps.mirrorIndex(rawSrcX, source.width)
                    EdgePaddingMode.CLAMP_EDGE,
                    EdgePaddingMode.ZERO_TRANSPARENT,
                    -> rawSrcX.coerceIn(0, source.width - 1)
                }
                val sy = when (mode) {
                    EdgePaddingMode.MIRROR_REFLECT -> PixelOps.mirrorIndex(rawSrcY, source.height)
                    EdgePaddingMode.CLAMP_EDGE,
                    EdgePaddingMode.ZERO_TRANSPARENT,
                    -> rawSrcY.coerceIn(0, source.height - 1)
                }

                val srcIdx = PixelOps.offset(sx, sy, source.width)
                out[dstIdx] = source.rgba[srcIdx]
                out[dstIdx + 1] = source.rgba[srcIdx + 1]
                out[dstIdx + 2] = source.rgba[srcIdx + 2]
                out[dstIdx + 3] = source.rgba[srcIdx + 3]
            }
        }

        val hasAlpha = source.hasAlpha || (
            mode == EdgePaddingMode.ZERO_TRANSPARENT &&
                (tile.padLeft > 0 || tile.padTop > 0 || tile.padRight > 0 || tile.padBottom > 0)
            )
        return RawPixelImage(width = outW, height = outH, rgba = out, hasAlpha = hasAlpha)
    }
}

/**
 * Bilinear resizer operating in premultiplied linear RGB to avoid dark edge halos
 * around semi-transparent pixels and preserve tonal accuracy across scales.
 */
class DefaultImageResizer(
    private val defaultFilter: LocalResizeFilter = LocalResizeFilter.BILINEAR,
) : ImageResizer {
    override fun resize(source: RawPixelImage, targetWidth: Int, targetHeight: Int): RawPixelImage =
        LocalResampler.resize(source, targetWidth, targetHeight, defaultFilter)
}
