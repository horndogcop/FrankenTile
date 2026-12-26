// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.imaging

import net.hordeslop.frankentile.core.model.LocalResizeFilter
import net.hordeslop.frankentile.core.platform.RawPixelImage
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin `commonMain` implementation of all 12 [LocalResizeFilter] algorithms.
 * All filtering runs in premultiplied linear RGB to prevent dark edge halos around
 * semi-transparent pixels and guarantee identical results across Android, iOS, Desktop, and Wasm.
 */
object LocalResampler {
    private const val ROBIDOUX_B = 0.37821575509399867 // 12 / (19 + 9 * sqrt(2))
    private const val ROBIDOUX_C = 0.31089212245300067 // 113 / (58 + 216 * sqrt(2))
    private const val MITCHELL_B = 1.0 / 3.0
    private const val MITCHELL_C = 1.0 / 3.0
    private const val ALPHA_EPSILON = 1e-6f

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

    // -------------------------------------------------------------------------
    // Premultiplied linear RGBA buffer
    // -------------------------------------------------------------------------

    private class PremulBuffer(
        val width: Int,
        val height: Int,
        val r: FloatArray,
        val g: FloatArray,
        val b: FloatArray,
        val a: FloatArray,
    ) {
        fun toRawPixelImage(hasAlpha: Boolean): RawPixelImage {
            val out = ByteArray(width * height * 4)
            for (i in 0 until width * height) {
                val alpha = a[i].coerceIn(0f, 1f)
                val o = i * 4
                if (alpha <= ALPHA_EPSILON) {
                    continue
                }
                out[o] = PixelOps.linearToSrgb((r[i] / alpha).coerceIn(0f, 1f))
                out[o + 1] = PixelOps.linearToSrgb((g[i] / alpha).coerceIn(0f, 1f))
                out[o + 2] = PixelOps.linearToSrgb((b[i] / alpha).coerceIn(0f, 1f))
                out[o + 3] = PixelOps.clampByte(alpha)
            }
            return RawPixelImage(width = width, height = height, rgba = out, hasAlpha = hasAlpha)
        }

        companion object {
            fun from(image: RawPixelImage): PremulBuffer {
                val count = image.width * image.height
                val r = FloatArray(count)
                val g = FloatArray(count)
                val b = FloatArray(count)
                val a = FloatArray(count)
                for (i in 0 until count) {
                    val o = i * 4
                    val alpha = PixelOps.byteToInt(image.rgba[o + 3]) / 255f
                    a[i] = alpha
                    if (alpha > 0f) {
                        r[i] = PixelOps.srgbToLinear(image.rgba[o]) * alpha
                        g[i] = PixelOps.srgbToLinear(image.rgba[o + 1]) * alpha
                        b[i] = PixelOps.srgbToLinear(image.rgba[o + 2]) * alpha
                    }
                }
                return PremulBuffer(image.width, image.height, r, g, b, a)
            }
        }
    }

    // -------------------------------------------------------------------------
    // Kernel primitives
    // -------------------------------------------------------------------------

    private fun bilinearWeight(x: Double): Double {
        val ax = abs(x)
        return if (ax < 1.0) 1.0 - ax else 0.0
    }

    private fun keysCubic(x: Double, b: Double, c: Double): Double {
        val ax = abs(x)
        return when {
            ax < 1.0 -> (
                (12.0 - 9.0 * b - 6.0 * c) * ax * ax * ax +
                    (-18.0 + 12.0 * b + 6.0 * c) * ax * ax +
                    (6.0 - 2.0 * b)
                ) / 6.0
            ax < 2.0 -> (
                (-b - 6.0 * c) * ax * ax * ax +
                    (6.0 * b + 30.0 * c) * ax * ax +
                    (-12.0 * b - 48.0 * c) * ax +
                    (8.0 * b + 24.0 * c)
                ) / 6.0
            else -> 0.0
        }
    }

    private fun sinc(x: Double): Double {
        if (abs(x) < 1e-8) return 1.0
        val px = PI * x
        return sin(px) / px
    }

    private fun lanczos(x: Double, a: Double): Double {
        val ax = abs(x)
        return if (ax >= a) 0.0 else sinc(ax) * sinc(ax / a)
    }

    // -------------------------------------------------------------------------
    // Nearest & Separable Resamplers
    // -------------------------------------------------------------------------

    private fun resizeNearest(source: RawPixelImage, targetWidth: Int, targetHeight: Int): RawPixelImage {
        val out = ByteArray(targetWidth * targetHeight * 4)
        val scaleX = source.width.toDouble() / targetWidth.toDouble()
        val scaleY = source.height.toDouble() / targetHeight.toDouble()
        for (y in 0 until targetHeight) {
            val sy = floor((y + 0.5) * scaleY).toInt().coerceIn(0, source.height - 1)
            for (x in 0 until targetWidth) {
                val sx = floor((x + 0.5) * scaleX).toInt().coerceIn(0, source.width - 1)
                val si = PixelOps.offset(sx, sy, source.width)
                val di = PixelOps.offset(x, y, targetWidth)
                out[di] = source.rgba[si]
                out[di + 1] = source.rgba[si + 1]
                out[di + 2] = source.rgba[si + 2]
                out[di + 3] = source.rgba[si + 3]
            }
        }
        return RawPixelImage(targetWidth, targetHeight, out, source.hasAlpha)
    }

    private data class TapWeights(
        val indices: IntArray,
        val weights: FloatArray,
    )

    private fun buildAxisTaps(
        srcSize: Int,
        dstSize: Int,
        radius: Double,
        kernel: (Double) -> Double,
    ): Array<TapWeights> {
        val scale = srcSize.toDouble() / dstSize.toDouble()
        val filterScale = max(1.0, scale)
        val support = radius * filterScale

        return Array(dstSize) { dst ->
            val center = (dst + 0.5) * scale - 0.5
            val start = floor(center - support).toInt()
            val end = ceil(center + support).toInt()
            val count = end - start + 1
            val indices = IntArray(count)
            val rawWeights = DoubleArray(count)
            var sum = 0.0
            for (k in 0 until count) {
                val srcIdx = start + k
                indices[k] = srcIdx.coerceIn(0, srcSize - 1)
                val w = kernel((srcIdx - center) / filterScale)
                rawWeights[k] = w
                sum += w
            }
            val weights = FloatArray(count)
            val invSum = if (abs(sum) > 1e-12) 1.0 / sum else 0.0
            for (k in 0 until count) {
                weights[k] = if (invSum == 0.0) (if (k == count / 2) 1f else 0f) else (rawWeights[k] * invSum).toFloat()
            }
            TapWeights(indices, weights)
        }
    }

    private fun resizeSeparable(
        source: RawPixelImage,
        targetWidth: Int,
        targetHeight: Int,
        radius: Double,
        kernel: (Double) -> Double,
    ): RawPixelImage {
        val buf = PremulBuffer.from(source)
        val resampled = resampleSeparable(buf, targetWidth, targetHeight, radius, kernel)
        return resampled.toRawPixelImage(source.hasAlpha)
    }

    private fun resampleSeparable(
        src: PremulBuffer,
        targetWidth: Int,
        targetHeight: Int,
        radius: Double,
        kernel: (Double) -> Double,
    ): PremulBuffer {
        val xTaps = buildAxisTaps(src.width, targetWidth, radius, kernel)
        val yTaps = buildAxisTaps(src.height, targetHeight, radius, kernel)

        // Pass 1: horizontal
        val tmpCount = targetWidth * src.height
        val tr = FloatArray(tmpCount)
        val tg = FloatArray(tmpCount)
        val tb = FloatArray(tmpCount)
        val ta = FloatArray(tmpCount)

        for (y in 0 until src.height) {
            val rowOff = y * src.width
            val dstRowOff = y * targetWidth
            for (x in 0 until targetWidth) {
                val tap = xTaps[x]
                var sr = 0f
                var sg = 0f
                var sb = 0f
                var sa = 0f
                for (k in tap.indices.indices) {
                    val idx = rowOff + tap.indices[k]
                    val w = tap.weights[k]
                    sr += src.r[idx] * w
                    sg += src.g[idx] * w
                    sb += src.b[idx] * w
                    sa += src.a[idx] * w
                }
                val di = dstRowOff + x
                tr[di] = sr
                tg[di] = sg
                tb[di] = sb
                ta[di] = sa
            }
        }

        // Pass 2: vertical
        val outCount = targetWidth * targetHeight
        val or = FloatArray(outCount)
        val og = FloatArray(outCount)
        val ob = FloatArray(outCount)
        val oa = FloatArray(outCount)

        for (y in 0 until targetHeight) {
            val tap = yTaps[y]
            val dstRowOff = y * targetWidth
            for (x in 0 until targetWidth) {
                var sr = 0f
                var sg = 0f
                var sb = 0f
                var sa = 0f
                for (k in tap.indices.indices) {
                    val idx = tap.indices[k] * targetWidth + x
                    val w = tap.weights[k]
                    sr += tr[idx] * w
                    sg += tg[idx] * w
                    sb += tb[idx] * w
                    sa += ta[idx] * w
                }
                val di = dstRowOff + x
                or[di] = sr
                og[di] = sg
                ob[di] = sb
                oa[di] = sa
            }
        }

        return PremulBuffer(targetWidth, targetHeight, or, og, ob, oa)
    }

    // -------------------------------------------------------------------------
    // NoHalo (Robidoux cubic + local 2x2 bounding-box anti-ringing clamp)
    // -------------------------------------------------------------------------

    private fun resizeNoHalo(source: RawPixelImage, targetWidth: Int, targetHeight: Int): RawPixelImage {
        val src = PremulBuffer.from(source)
        val dst = resampleSeparable(src, targetWidth, targetHeight, 2.0) { x ->
            keysCubic(x, ROBIDOUX_B, ROBIDOUX_C)
        }
        val scaleX = src.width.toDouble() / targetWidth.toDouble()
        val scaleY = src.height.toDouble() / targetHeight.toDouble()

        // Clamp each interpolated sample to the local 2x2 bilinear neighborhood extrema (LBB principle)
        // to eliminate step-edge overshoot and ringing while retaining Robidoux sharpness.
        for (y in 0 until targetHeight) {
            val sy = ((y + 0.5) * scaleY - 0.5).coerceIn(0.0, (src.height - 1).toDouble())
            val y0 = floor(sy).toInt()
            val y1 = min(y0 + 1, src.height - 1)
            for (x in 0 until targetWidth) {
                val sx = ((x + 0.5) * scaleX - 0.5).coerceIn(0.0, (src.width - 1).toDouble())
                val x0 = floor(sx).toInt()
                val x1 = min(x0 + 1, src.width - 1)

                val i00 = y0 * src.width + x0
                val i10 = y0 * src.width + x1
                val i01 = y1 * src.width + x0
                val i11 = y1 * src.width + x1

                val minR = min(min(src.r[i00], src.r[i10]), min(src.r[i01], src.r[i11]))
                val maxR = max(max(src.r[i00], src.r[i10]), max(src.r[i01], src.r[i11]))
                val minG = min(min(src.g[i00], src.g[i10]), min(src.g[i01], src.g[i11]))
                val maxG = max(max(src.g[i00], src.g[i10]), max(src.g[i01], src.g[i11]))
                val minB = min(min(src.b[i00], src.b[i10]), min(src.b[i01], src.b[i11]))
                val maxB = max(max(src.b[i00], src.b[i10]), max(src.b[i01], src.b[i11]))
                val minA = min(min(src.a[i00], src.a[i10]), min(src.a[i01], src.a[i11]))
                val maxA = max(max(src.a[i00], src.a[i10]), max(src.a[i01], src.a[i11]))

                val di = y * targetWidth + x
                dst.r[di] = dst.r[di].coerceIn(minR, maxR)
                dst.g[di] = dst.g[di].coerceIn(minG, maxG)
                dst.b[di] = dst.b[di].coerceIn(minB, maxB)
                dst.a[di] = dst.a[di].coerceIn(minA, maxA)
            }
        }
        return dst.toRawPixelImage(source.hasAlpha)
    }

    // -------------------------------------------------------------------------
    // LoHalo (Non-separable 2D EWA Robidoux radial filter)
    // -------------------------------------------------------------------------

    private fun resizeLoHaloEwa(source: RawPixelImage, targetWidth: Int, targetHeight: Int): RawPixelImage {
        val src = PremulBuffer.from(source)
        val count = targetWidth * targetHeight
        val or = FloatArray(count)
        val og = FloatArray(count)
        val ob = FloatArray(count)
        val oa = FloatArray(count)

        val scaleX = src.width.toDouble() / targetWidth.toDouble()
        val scaleY = src.height.toDouble() / targetHeight.toDouble()
        val fx = max(1.0, scaleX)
        val fy = max(1.0, scaleY)
        val supportX = 2.0 * fx
        val supportY = 2.0 * fy

        for (y in 0 until targetHeight) {
            val cy = (y + 0.5) * scaleY - 0.5
            val yStart = floor(cy - supportY).toInt()
            val yEnd = ceil(cy + supportY).toInt()

            for (x in 0 until targetWidth) {
                val cx = (x + 0.5) * scaleX - 0.5
                val xStart = floor(cx - supportX).toInt()
                val xEnd = ceil(cx + supportX).toInt()

                var sr = 0.0
                var sg = 0.0
                var sb = 0.0
                var sa = 0.0
                var wSum = 0.0

                for (sy in yStart..yEnd) {
                    val csy = sy.coerceIn(0, src.height - 1)
                    val dy = (sy - cy) / fy
                    val dy2 = dy * dy
                    val rowOff = csy * src.width
                    for (sx in xStart..xEnd) {
                        val dx = (sx - cx) / fx
                        val r2 = dx * dx + dy2
                        if (r2 >= 4.0) continue
                        val w = keysCubic(sqrt(r2), ROBIDOUX_B, ROBIDOUX_C)
                        if (w == 0.0) continue
                        val idx = rowOff + sx.coerceIn(0, src.width - 1)
                        sr += src.r[idx] * w
                        sg += src.g[idx] * w
                        sb += src.b[idx] * w
                        sa += src.a[idx] * w
                        wSum += w
                    }
                }

                val di = y * targetWidth + x
                if (abs(wSum) > 1e-12) {
                    val inv = 1.0 / wSum
                    or[di] = (sr * inv).toFloat()
                    og[di] = (sg * inv).toFloat()
                    ob[di] = (sb * inv).toFloat()
                    oa[di] = (sa * inv).toFloat()
                }
            }
        }

        return PremulBuffer(targetWidth, targetHeight, or, og, ob, oa).toRawPixelImage(source.hasAlpha)
    }

    // -------------------------------------------------------------------------
    // Pixel-art scalers (EPX 2x, HQx 2x/3x/4x, xBRZ 2x-6x)
    // -------------------------------------------------------------------------

    private fun resizePixelArt(
        source: RawPixelImage,
        targetWidth: Int,
        targetHeight: Int,
        reconcileFilter: LocalResizeFilter,
        exactScaler: (RawPixelImage) -> RawPixelImage,
    ): RawPixelImage {
        val scaled = exactScaler(source)
        if (scaled.width == targetWidth && scaled.height == targetHeight) {
            return scaled
        }
        val safeReconcile = if (reconcileFilter.supportedFactors.isNotEmpty()) {
            LocalResizeFilter.BICUBIC_CATMULL_ROM
        } else {
            reconcileFilter
        }
        return resize(scaled, targetWidth, targetHeight, safeReconcile)
    }

    private fun readArgb(img: RawPixelImage, x: Int, y: Int): Int {
        val cx = x.coerceIn(0, img.width - 1)
        val cy = y.coerceIn(0, img.height - 1)
        val o = PixelOps.offset(cx, cy, img.width)
        val r = PixelOps.byteToInt(img.rgba[o])
        val g = PixelOps.byteToInt(img.rgba[o + 1])
        val b = PixelOps.byteToInt(img.rgba[o + 2])
        val a = PixelOps.byteToInt(img.rgba[o + 3])
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun writeArgb(out: ByteArray, width: Int, x: Int, y: Int, argb: Int) {
        val o = PixelOps.offset(x, y, width)
        out[o] = ((argb ushr 16) and 0xFF).toByte()
        out[o + 1] = ((argb ushr 8) and 0xFF).toByte()
        out[o + 2] = (argb and 0xFF).toByte()
        out[o + 3] = ((argb ushr 24) and 0xFF).toByte()
    }

    private fun blendArgb(c1: Int, c2: Int, w1: Int, w2: Int): Int {
        val total = w1 + w2
        val a1 = (c1 ushr 24) and 0xFF
        val a2 = (c2 ushr 24) and 0xFF
        val aOut = (a1 * w1 + a2 * w2 + total / 2) / total
        if (aOut == 0) return 0
        val denom = a1 * w1 + a2 * w2
        val r1 = (c1 ushr 16) and 0xFF
        val g1 = (c1 ushr 8) and 0xFF
        val b1 = c1 and 0xFF
        val r2 = (c2 ushr 16) and 0xFF
        val g2 = (c2 ushr 8) and 0xFF
        val b2 = c2 and 0xFF
        val r = if (denom > 0) (r1 * a1 * w1 + r2 * a2 * w2 + denom / 2) / denom else 0
        val g = if (denom > 0) (g1 * a1 * w1 + g2 * a2 * w2 + denom / 2) / denom else 0
        val b = if (denom > 0) (b1 * a1 * w1 + b2 * a2 * w2 + denom / 2) / denom else 0
        return (aOut.coerceIn(0, 255) shl 24) or
            (r.coerceIn(0, 255) shl 16) or
            (g.coerceIn(0, 255) shl 8) or
            b.coerceIn(0, 255)
    }

    /** Exact EPX / Scale2x pixel-art 2x expansion. */
    private fun scaleEpx2x(source: RawPixelImage): RawPixelImage {
        val outW = source.width * 2
        val outH = source.height * 2
        val out = ByteArray(outW * outH * 4)

        for (y in 0 until source.height) {
            for (x in 0 until source.width) {
                val p = readArgb(source, x, y)
                val b = readArgb(source, x, y - 1)
                val d = readArgb(source, x - 1, y)
                val f = readArgb(source, x + 1, y)
                val h = readArgb(source, x, y + 1)

                val e0: Int
                val e1: Int
                val e2: Int
                val e3: Int
                if (b != h && d != f) {
                    e0 = if (d == b) d else p
                    e1 = if (b == f) f else p
                    e2 = if (d == h) d else p
                    e3 = if (h == f) f else p
                } else {
                    e0 = p
                    e1 = p
                    e2 = p
                    e3 = p
                }

                val ox = x * 2
                val oy = y * 2
                writeArgb(out, outW, ox, oy, e0)
                writeArgb(out, outW, ox + 1, oy, e1)
                writeArgb(out, outW, ox, oy + 1, e2)
                writeArgb(out, outW, ox + 1, oy + 1, e3)
            }
        }
        return RawPixelImage(outW, outH, out, source.hasAlpha)
    }

    private fun yuvDifferent(c1: Int, c2: Int): Boolean {
        if (c1 == c2) return false
        val a1 = (c1 ushr 24) and 0xFF
        val a2 = (c2 ushr 24) and 0xFF
        if (abs(a1 - a2) > 48) return true
        val dr = ((c1 ushr 16) and 0xFF) - ((c2 ushr 16) and 0xFF)
        val dg = ((c1 ushr 8) and 0xFF) - ((c2 ushr 8) and 0xFF)
        val db = (c1 and 0xFF) - (c2 and 0xFF)
        val dy = abs(0.299 * dr + 0.587 * dg + 0.114 * db)
        val du = abs(-0.169 * dr - 0.331 * dg + 0.500 * db)
        val dv = abs(0.500 * dr - 0.419 * dg - 0.081 * db)
        return dy > 48.0 || du > 7.0 || dv > 6.0
    }

    /**
     * HQx (2x / 3x / 4x) YUV-threshold edge-aware pixel-art scaler.
     * Uses the 8-neighbor YUV similarity bitmask to bevel diagonal corners while keeping
     * flat pixel-art regions sharp and unblended.
     */
    private fun scaleHqx(source: RawPixelImage, factor: Int): RawPixelImage {
        val outW = source.width * factor
        val outH = source.height * factor
        val out = ByteArray(outW * outH * 4)

        for (y in 0 until source.height) {
            for (x in 0 until source.width) {
                val c = readArgb(source, x, y)
                val nw = readArgb(source, x - 1, y - 1)
                val n = readArgb(source, x, y - 1)
                val ne = readArgb(source, x + 1, y - 1)
                val w = readArgb(source, x - 1, y)
                val e = readArgb(source, x + 1, y)
                val sw = readArgb(source, x - 1, y + 1)
                val s = readArgb(source, x, y + 1)
                val se = readArgb(source, x + 1, y + 1)

                val eqNW = !yuvDifferent(c, nw)
                val eqN = !yuvDifferent(c, n)
                val eqNE = !yuvDifferent(c, ne)
                val eqW = !yuvDifferent(c, w)
                val eqE = !yuvDifferent(c, e)
                val eqSW = !yuvDifferent(c, sw)
                val eqS = !yuvDifferent(c, s)
                val eqSE = !yuvDifferent(c, se)

                // Classic HQx corner blend weights per quadrant
                val nwBlend = when {
                    !yuvDifferent(n, w) && !eqN && !eqW -> blendArgb(n, w, 1, 1)
                    eqN && eqW && !eqNW -> blendArgb(c, nw, 3, 1)
                    !yuvDifferent(n, w) && (eqNE || eqSW) -> blendArgb(c, n, 1, 3)
                    else -> c
                }
                val neBlend = when {
                    !yuvDifferent(n, e) && !eqN && !eqE -> blendArgb(n, e, 1, 1)
                    eqN && eqE && !eqNE -> blendArgb(c, ne, 3, 1)
                    !yuvDifferent(n, e) && (eqNW || eqSE) -> blendArgb(c, n, 1, 3)
                    else -> c
                }
                val swBlend = when {
                    !yuvDifferent(s, w) && !eqS && !eqW -> blendArgb(s, w, 1, 1)
                    eqS && eqW && !eqSW -> blendArgb(c, sw, 3, 1)
                    !yuvDifferent(s, w) && (eqNW || eqSE) -> blendArgb(c, s, 1, 3)
                    else -> c
                }
                val seBlend = when {
                    !yuvDifferent(s, e) && !eqS && !eqE -> blendArgb(s, e, 1, 1)
                    eqS && eqE && !eqSE -> blendArgb(c, se, 3, 1)
                    !yuvDifferent(s, e) && (eqNE || eqSW) -> blendArgb(c, s, 1, 3)
                    else -> c
                }

                val ox = x * factor
                val oy = y * factor
                for (dy in 0 until factor) {
                    val vMid = dy * 2 == factor - 1
                    val top = dy * 2 < factor - 1
                    for (dx in 0 until factor) {
                        val hMid = dx * 2 == factor - 1
                        val left = dx * 2 < factor - 1
                        val px = when {
                            factor == 2 -> when {
                                top && left -> nwBlend
                                top && !left -> neBlend
                                !top && left -> swBlend
                                else -> seBlend
                            }
                            vMid && hMid -> c
                            top && left -> if (dx == 0 && dy == 0) nwBlend else blendArgb(c, nwBlend, 1, 1)
                            top && !hMid && !left -> if (dx == factor - 1 && dy == 0) neBlend else blendArgb(c, neBlend, 1, 1)
                            !vMid && !top && left -> if (dx == 0 && dy == factor - 1) swBlend else blendArgb(c, swBlend, 1, 1)
                            !vMid && !top && !hMid && !left -> if (dx == factor - 1 && dy == factor - 1) seBlend else blendArgb(c, seBlend, 1, 1)
                            else -> c
                        }
                        writeArgb(out, outW, ox + dx, oy + dy, px)
                    }
                }
            }
        }
        return RawPixelImage(outW, outH, out, source.hasAlpha)
    }

    private fun ycbcrDist(c1: Int, c2: Int): Double {
        if (c1 == c2) return 0.0
        val a1 = (c1 ushr 24) and 0xFF
        val a2 = (c2 ushr 24) and 0xFF
        val da = abs(a1 - a2).toDouble()
        val dr = (((c1 ushr 16) and 0xFF) - ((c2 ushr 16) and 0xFF)).toDouble()
        val dg = (((c1 ushr 8) and 0xFF) - ((c2 ushr 8) and 0xFF)).toDouble()
        val db = ((c1 and 0xFF) - (c2 and 0xFF)).toDouble()
        val y = 0.2627 * dr + 0.6780 * dg + 0.0593 * db
        val cb = (db - y) / 1.8814
        val cr = (dr - y) / 1.4746
        return sqrt(y * y + cb * cb + cr * cr) + da * 0.5
    }

    private fun colorEqXbrz(c1: Int, c2: Int): Boolean = ycbcrDist(c1, c2) < 30.0

    /**
     * xBRZ (2x–6x) edge-directed pixel-art scaler with weighted YCbCr corner voting
     * and steep/shallow slope beveling across each `factor x factor` output block.
     */
    private fun scaleXbrz(source: RawPixelImage, factor: Int): RawPixelImage {
        val outW = source.width * factor
        val outH = source.height * factor
        val out = ByteArray(outW * outH * 4)

        val domThreshold = 3.6
        val steepThreshold = 2.2

        for (y in 0 until source.height) {
            for (x in 0 until source.width) {
                val e = readArgb(source, x, y)
                // 3x3 + outer stencil for 4-corner voting
                val b = readArgb(source, x, y - 1)
                val d = readArgb(source, x - 1, y)
                val f = readArgb(source, x + 1, y)
                val h = readArgb(source, x, y + 1)
                val a = readArgb(source, x - 1, y - 1)
                val c = readArgb(source, x + 1, y - 1)
                val g = readArgb(source, x - 1, y + 1)
                val i = readArgb(source, x + 1, y + 1)

                val ox = x * factor
                val oy = y * factor
                // Start with flat source color block.
                for (dy in 0 until factor) {
                    for (dx in 0 until factor) {
                        writeArgb(out, outW, ox + dx, oy + dy, e)
                    }
                }

                // Helper to apply xBRZ corner bevel on rotated local quadrant.
                fun applyCorner(
                    nTop: Int,
                    nSide: Int,
                    nDiag: Int,
                    nOppDiag: Int,
                    nOppTop: Int,
                    nOppSide: Int,
                    flipX: Boolean,
                    flipY: Boolean,
                ) {
                    if (nTop == e || nSide == e) return
                    val jg = ycbcrDist(nDiag, nOppTop) + ycbcrDist(nDiag, nOppSide) +
                        ycbcrDist(nOppDiag, nTop) + ycbcrDist(nOppDiag, nSide) +
                        4.0 * ycbcrDist(e, nTop)
                    val fk = ycbcrDist(nTop, nSide) + ycbcrDist(nTop, nDiag) +
                        ycbcrDist(nSide, nDiag) + 4.0 * ycbcrDist(nTop, nSide)
                    if (jg >= fk) return

                    val doLine = !colorEqXbrz(nTop, nSide) && ycbcrDist(e, nTop) > 0.0 && ycbcrDist(e, nSide) > 0.0
                    val blendColor = if (ycbcrDist(e, nTop) <= ycbcrDist(e, nSide)) nTop else nSide
                    val fg = ycbcrDist(nSide, nDiag)
                    val dg = ycbcrDist(nTop, nDiag)
                    val isDominant = jg * domThreshold < fk

                    val useSteep = fg * steepThreshold <= dg && !colorEqXbrz(nTop, nOppDiag)
                    val useShallow = dg * steepThreshold <= fg && !colorEqXbrz(nSide, nOppDiag)

                    val threshold = if (isDominant) factor * 0.65 else factor * 0.45
                    for (dy in 0 until factor) {
                        for (dx in 0 until factor) {
                            val dist = when {
                                useSteep && !useShallow -> dx * 2.0 + dy * 1.0
                                useShallow && !useSteep -> dx * 1.0 + dy * 2.0
                                else -> (dx + dy).toDouble()
                            }
                            val edgeDelta = threshold - dist
                            if (edgeDelta > -0.5) {
                                val alphaW = when {
                                    edgeDelta >= 0.5 -> 255
                                    !doLine && isDominant -> 255
                                    else -> ((edgeDelta + 0.5) * 255.0).toInt().coerceIn(0, 255)
                                }
                                val px = if (alphaW >= 255) blendColor else blendArgb(e, blendColor, 255 - alphaW, alphaW)
                                val tx = if (flipX) factor - 1 - dx else dx
                                val ty = if (flipY) factor - 1 - dy else dy
                                writeArgb(out, outW, ox + tx, oy + ty, px)
                            }
                        }
                    }
                }

                // Bottom-right, bottom-left, top-right, top-left corners
                applyCorner(f, h, i, a, d, b, flipX = true, flipY = true)
                applyCorner(h, d, g, c, b, f, flipX = false, flipY = true)
                applyCorner(b, f, c, g, h, d, flipX = true, flipY = false)
                applyCorner(d, b, a, i, f, h, flipX = false, flipY = false)
            }
        }
        return RawPixelImage(outW, outH, out, source.hasAlpha)
    }

    // -------------------------------------------------------------------------
    // Edge-Directed Interpolation (NEDI)
    // -------------------------------------------------------------------------

    private fun lumaAt(buf: PremulBuffer, x: Int, y: Int): Float {
        val cx = x.coerceIn(0, buf.width - 1)
        val cy = y.coerceIn(0, buf.height - 1)
        val i = cy * buf.width + cx
        return 0.2126f * buf.r[i] + 0.7152f * buf.g[i] + 0.0722f * buf.b[i]
    }

    /**
     * New Edge-Directed Interpolation (NEDI) operating in premultiplied linear RGB.
     * Estimates local edge orientation from a 4-direction gradient tensor and blends
     * bicubic Catmull-Rom with directional tangent interpolation where edges are anisotropic.
     */
    private fun resizeNedi(source: RawPixelImage, targetWidth: Int, targetHeight: Int): RawPixelImage {
        val src = PremulBuffer.from(source)
        // Base smooth reference from Catmull-Rom (also handles downscaling and flat regions gracefully).
        val base = resampleSeparable(src, targetWidth, targetHeight, 2.0) { x ->
            keysCubic(x, 0.0, 0.5)
        }
        if (targetWidth <= source.width && targetHeight <= source.height) {
            return base.toRawPixelImage(source.hasAlpha)
        }

        val scaleX = src.width.toDouble() / targetWidth.toDouble()
        val scaleY = src.height.toDouble() / targetHeight.toDouble()
        val eps = 1e-4f

        for (y in 0 until targetHeight) {
            val sy = ((y + 0.5) * scaleY - 0.5).coerceIn(0.0, (src.height - 1).toDouble())
            val y0 = floor(sy).toInt()
            val y1 = min(y0 + 1, src.height - 1)
            val fy = (sy - y0).toFloat()

            for (x in 0 until targetWidth) {
                val sx = ((x + 0.5) * scaleX - 0.5).coerceIn(0.0, (src.width - 1).toDouble())
                val x0 = floor(sx).toInt()
                val x1 = min(x0 + 1, src.width - 1)
                val fx = (sx - x0).toFloat()

                // Local directional energy along H, V, diag-main (\), diag-anti (/)
                val l00 = lumaAt(src, x0, y0)
                val l10 = lumaAt(src, x1, y0)
                val l01 = lumaAt(src, x0, y1)
                val l11 = lumaAt(src, x1, y1)

                val dDiagMain = abs(l00 - l11)
                val dDiagAnti = abs(l10 - l01)
                val dHoriz = abs(l00 - l10) + abs(l01 - l11)
                val dVert = abs(l00 - l01) + abs(l10 - l11)

                val maxContrast = max(max(dDiagMain, dDiagAnti), max(dHoriz, dVert) * 0.5f)
                if (maxContrast < 0.02f) continue // Flat region: keep base Catmull-Rom

                // Inverse-variance covariance weights for the two diagonals
                val wMain = 1f / (dDiagMain * dDiagMain + eps)
                val wAnti = 1f / (dDiagAnti * dDiagAnti + eps)
                val wH = 1f / ((dHoriz * 0.5f) * (dHoriz * 0.5f) + eps)
                val wV = 1f / ((dVert * 0.5f) * (dVert * 0.5f) + eps)

                val i00 = y0 * src.width + x0
                val i10 = y0 * src.width + x1
                val i01 = y1 * src.width + x0
                val i11 = y1 * src.width + x1

                // Directional edge-aligned estimate
                val tMain = ((1f - fx) + (1f - fy)) * 0.5f
                val tAnti = (fx + (1f - fy)) * 0.5f

                val totalW = wMain + wAnti + wH + wV
                val nediMix = ((maxContrast - 0.02f) / 0.12f).coerceIn(0f, 0.7f)

                fun blendChannel(ch: FloatArray): Float {
                    val vMain = ch[i00] * tMain + ch[i11] * (1f - tMain)
                    val vAnti = ch[i10] * tAnti + ch[i01] * (1f - tAnti)
                    val vH = (ch[i00] * (1f - fx) + ch[i10] * fx) * (1f - fy) +
                        (ch[i01] * (1f - fx) + ch[i11] * fx) * fy
                    val vV = (ch[i00] * (1f - fy) + ch[i01] * fy) * (1f - fx) +
                        (ch[i10] * (1f - fy) + ch[i11] * fy) * fx
                    return (vMain * wMain + vAnti * wAnti + vH * wH + vV * wV) / totalW
                }

                val di = y * targetWidth + x
                base.r[di] = base.r[di] * (1f - nediMix) + blendChannel(src.r) * nediMix
                base.g[di] = base.g[di] * (1f - nediMix) + blendChannel(src.g) * nediMix
                base.b[di] = base.b[di] * (1f - nediMix) + blendChannel(src.b) * nediMix
                base.a[di] = base.a[di] * (1f - nediMix) + blendChannel(src.a) * nediMix
            }
        }

        return base.toRawPixelImage(source.hasAlpha)
    }
}
