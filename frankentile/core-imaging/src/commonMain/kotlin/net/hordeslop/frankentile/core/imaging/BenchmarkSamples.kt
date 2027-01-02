// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.imaging

import net.hordeslop.frankentile.core.platform.RawPixelImage
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Curated local benchmark samples generated deterministically at runtime with zero external
 * binary assets and Apache-2.0 / Unlicense license clarity.
 */
enum class BenchmarkSamplePreset(
    val id: String,
    val displayName: String,
    val fileName: String,
    val defaultWidth: Int,
    val defaultHeight: Int,
    val summary: String,
    val recommendedFor: String,
) {
    PIXEL_SPRITE(
        id = "pixel-sprite",
        displayName = "Pixel Art Sprite",
        fileName = "sample-pixel-sprite-128x128.png",
        defaultWidth = 128,
        defaultHeight = 128,
        summary = "Crisp retro RPG shield and gem sprite with hard palette edges and transparent background.",
        recommendedFor = "EPX / HQx / xBRZ vs bilinear blur",
    ),
    LINE_ART_MICRO_TEXT(
        id = "line-art",
        displayName = "Diagonal Lines & Micro-Text",
        fileName = "sample-line-art-640x480.png",
        defaultWidth = 640,
        defaultHeight = 480,
        summary = "High-contrast Siemens star spokes, diagonal sweeps, concentric rings, and crisp pixel glyphs.",
        recommendedFor = "NoHalo / LoHalo / Lanczos / NEDI",
    ),
    BOTANICAL_TEXTURE(
        id = "foliage",
        displayName = "Botanical Foliage & Texture",
        fileName = "sample-botanical-512x512.png",
        defaultWidth = 512,
        defaultHeight = 512,
        summary = "Layered veined leaves, fibrous stem grain, and soft mottled sunlight gradients.",
        recommendedFor = "Remote Alchemist upscalers vs local resamplers",
    ),
    PORTRAIT_ALPHA_CUTOUT(
        id = "portrait-alpha",
        displayName = "Portrait & Alpha Cutout",
        fileName = "sample-portrait-alpha-512x512.png",
        defaultWidth = 512,
        defaultHeight = 512,
        summary = "Stylized shaded portrait silhouette with facial features over a clean alpha cutout.",
        recommendedFor = "GFPGAN / CodeFormers / strip_background",
    ),
    SYNTHETIC_GRID(
        id = "synthetic-grid",
        displayName = "Seam & Alpha Test Grid",
        fileName = "synthetic-sample-640x480.png",
        defaultWidth = 640,
        defaultHeight = 480,
        summary = "Smooth gradients, corner checkerboard, diagonal hairlines, and hidden-RGB alpha ring.",
        recommendedFor = "Tiling, seam heatmaps & stripHiddenRgb",
    ),
}

internal object BenchmarkSampleGenerators {

    fun generatePixelSprite(width: Int, height: Int): RawPixelImage {
        require(width > 0 && height > 0) { "Sample dimensions must be positive" }
        val grid = arrayOf(
            "................",
            ".....KKKKKK.....",
            "...KKSSSSSSKK...",
            "..KSSBBBBBBSSK..",
            "..KSBCCCCBBBSK..",
            ".KSBCWWWWBCBBSK.",
            ".KSBCWKKWBCBBSK.",
            ".KSBGGGGGGCBBSK.",
            ".KSBGYYYYGGBBSK.",
            "..KSBGYYGGBBSK..",
            "..KSBGGGGGBBSK..",
            "...KSBBBBBBSSK..",
            "....KSBBBBSSK...",
            ".....KSSSSKK....",
            "......KKKK......",
            "................",
        )
        val rgba = ByteArray(width * height * 4)
        for (y in 0 until height) {
            val gy = ((y * 16) / height).coerceIn(0, 15)
            val row = grid[gy]
            for (x in 0 until width) {
                val gx = ((x * 16) / width).coerceIn(0, 15)
                val c = row[gx]
                val idx = PixelOps.offset(x, y, width)
                val argb = when (c) {
                    'K' -> intArrayOf(22, 24, 34, 255)
                    'S' -> intArrayOf(188, 198, 214, 255)
                    'B' -> intArrayOf(42, 102, 186, 255)
                    'C' -> intArrayOf(96, 174, 244, 255)
                    'W' -> intArrayOf(245, 250, 255, 255)
                    'G' -> intArrayOf(48, 168, 92, 255)
                    'Y' -> intArrayOf(246, 212, 72, 255)
                    else -> intArrayOf(0, 0, 0, 0)
                }
                rgba[idx] = PixelOps.clampIntToByte(argb[0])
                rgba[idx + 1] = PixelOps.clampIntToByte(argb[1])
                rgba[idx + 2] = PixelOps.clampIntToByte(argb[2])
                rgba[idx + 3] = PixelOps.clampIntToByte(argb[3])
            }
        }
        return RawPixelImage(width = width, height = height, rgba = rgba, hasAlpha = true)
    }

    fun generateLineArtAndMicroText(width: Int, height: Int): RawPixelImage {
        require(width > 0 && height > 0) { "Sample dimensions must be positive" }
        val rgba = ByteArray(width * height * 4)
        val starCx = width * 0.28f
        val starCy = height * 0.42f
        val starR = min(width, height) * 0.30f

        for (y in 0 until height) {
            for (x in 0 until width) {
                val idx = PixelOps.offset(x, y, width)
                var v = 248

                // Siemens star on left side (tests aliasing/ringing)
                val dx = x - starCx
                val dy = y - starCy
                val dist = sqrt(dx * dx + dy * dy)
                if (dist < starR && dist > 2f) {
                    val angle = atan2(dy, dx) + PI
                    val spoke = ((angle / (2.0 * PI)) * 36.0).toInt()
                    if (spoke % 2 == 0) v = 18
                } else if (dist in starR..(starR + 2f)) {
                    v = 18
                }

                // Crisp diagonal line sweeps on right half
                if (x > width / 2 && y < (height * 2) / 3) {
                    val d1 = abs((x - width / 2) - y)
                    val d2 = abs((x - width / 2) - y * 2)
                    val d3 = abs((x - width / 2) * 2 - y)
                    if (d1 % 24 <= 1 || d2 % 32 <= 1 || d3 % 40 <= 1) {
                        v = 18
                    }
                    // Concentric target rings in upper right
                    val rdx = x - width * 0.78f
                    val rdy = y - height * 0.30f
                    val rd = sqrt(rdx * rdx + rdy * rdy)
                    if (rd < min(width, height) * 0.20f && (rd.toInt() % 14) < 2) {
                        v = 24
                    }
                }

                // Bottom high-contrast micro-text / bar chart band
                if (y > (height * 7) / 10) {
                    val barAreaX = x - width / 16
                    val barAreaY = y - (height * 3) / 4
                    if (barAreaX >= 0 && barAreaY >= 0 && barAreaY < 28 && barAreaX < (width * 7) / 8) {
                        val period = when {
                            barAreaX < width / 4 -> 2
                            barAreaX < width / 2 -> 4
                            else -> 6
                        }
                        if ((barAreaX / period) % 2 == 0) v = 16
                    }
                }

                rgba[idx] = PixelOps.clampIntToByte(v)
                rgba[idx + 1] = PixelOps.clampIntToByte(v)
                rgba[idx + 2] = PixelOps.clampIntToByte(v)
                rgba[idx + 3] = 255.toByte()
            }
        }

        // Overlay crisp 5x7 bitmap glyphs ("FRANKENTILE 1:1") in lower-left band
        val textX = max(8, width / 16)
        val textY = max(8, (height * 7) / 10 + 48)
        drawBitmapText(rgba, width, height, textX, textY, "FRANKENTILE 1234", scale = 2, shade = 16)
        drawBitmapText(rgba, width, height, textX, textY + 20, "NEDI LANCZOS NOHALO", scale = 1, shade = 48)

        return RawPixelImage(width = width, height = height, rgba = rgba, hasAlpha = false)
    }

    fun generateBotanicalTexture(width: Int, height: Int): RawPixelImage {
        require(width > 0 && height > 0) { "Sample dimensions must be positive" }
        val rgba = ByteArray(width * height * 4)
        val cx = width * 0.5f
        val cy = height * 0.5f
        val scale = min(width, height).toFloat()

        for (y in 0 until height) {
            val ny = y.toFloat() / max(1, height - 1)
            for (x in 0 until width) {
                val nx = x.toFloat() / max(1, width - 1)
                val idx = PixelOps.offset(x, y, width)

                // Soft sunlit forest backdrop with deterministic value noise
                val n1 = valueNoise(x / 32f, y / 32f, 11)
                val n2 = valueNoise(x / 10f, y / 10f, 37)
                val n3 = valueNoise(x / 4f, y / 4f, 73)
                val fbm = n1 * 0.55f + n2 * 0.30f + n3 * 0.15f

                var r = 24f + fbm * 42f + (1f - ny) * 28f
                var g = 46f + fbm * 68f + (1f - ny) * 38f
                var b = 26f + fbm * 34f + nx * 16f

                // Five overlapping veined leaves radiating around center
                for (leafIdx in 0 until 5) {
                    val angle = -PI / 2.0 + (leafIdx - 2) * 0.58
                    val ca = cos(angle).toFloat()
                    val sa = sin(angle).toFloat()
                    val dx = (x - cx) / scale
                    val dy = (y - (cy + scale * 0.14f)) / scale
                    val u = dx * ca + dy * sa
                    val v = -dx * sa + dy * ca
                    val leafLen = 0.42f
                    val uNorm = u / leafLen
                    if (uNorm in 0f..1f) {
                        val halfWidth = 0.14f * sin(uNorm * PI.toFloat()) * (1f - 0.15f * uNorm)
                        if (abs(v) < halfWidth) {
                            val edgeT = 1f - abs(v) / max(0.001f, halfWidth)
                            val vein = abs(sin((u * 48f - abs(v) * 60f).toDouble())).toFloat()
                            val veinMask = if (vein > 0.94f || abs(v) < 0.004f) 1f else 0f
                            val fine = valueNoise(x / 6f + leafIdx * 9f, y / 6f, 101 + leafIdx)
                            r = 42f + edgeT * 40f + fine * 30f + veinMask * 48f
                            g = 112f + edgeT * 62f + fine * 38f + veinMask * 36f
                            b = 46f + edgeT * 24f + fine * 18f + veinMask * 16f
                        }
                    }
                }

                rgba[idx] = PixelOps.clampIntToByte(r.toInt())
                rgba[idx + 1] = PixelOps.clampIntToByte(g.toInt())
                rgba[idx + 2] = PixelOps.clampIntToByte(b.toInt())
                rgba[idx + 3] = 255.toByte()
            }
        }
        return RawPixelImage(width = width, height = height, rgba = rgba, hasAlpha = false)
    }

    fun generatePortraitAlphaCutout(width: Int, height: Int): RawPixelImage {
        require(width > 0 && height > 0) { "Sample dimensions must be positive" }
        val rgba = ByteArray(width * height * 4)
        val cx = width * 0.5f
        val headCy = height * 0.42f
        val s = min(width, height).toFloat()

        for (y in 0 until height) {
            for (x in 0 until width) {
                val idx = PixelOps.offset(x, y, width)
                val nx = (x - cx) / s
                val ny = (y - headCy) / s

                // Hair silhouette behind head
                val hairD = ellipseDist(nx, ny + 0.02f, 0.22f, 0.27f)
                // Head oval
                val headD = ellipseDist(nx, ny, 0.165f, 0.215f)
                // Neck & shoulders
                val neckHit = abs(nx) < 0.068f && ny in 0.17f..0.32f
                val shoulderD = ellipseDist(nx, ny - 0.50f, 0.34f, 0.27f)

                val inside = headD <= 1f || hairD <= 1f || neckHit || shoulderD <= 1f
                if (!inside) {
                    rgba[idx] = 0
                    rgba[idx + 1] = 0
                    rgba[idx + 2] = 0
                    rgba[idx + 3] = 0
                    continue
                }

                val softEdge = min(
                    min(headD, hairD),
                    if (neckHit) 0.5f else shoulderD,
                )
                val alpha = if (softEdge > 0.96f) {
                    (((1f - softEdge) / 0.04f) * 255f).toInt().coerceIn(0, 255)
                } else {
                    255
                }

                var r = 56f
                var g = 88f
                var b = 132f

                if (shoulderD <= 1f) {
                    val shade = 1f - shoulderD * 0.35f
                    r = 46f * shade + 18f
                    g = 76f * shade + 24f
                    b = 118f * shade + 34f
                }
                if (neckHit) {
                    r = 212f - abs(nx) * 280f
                    g = 166f - abs(nx) * 240f
                    b = 140f - abs(nx) * 200f
                }
                if (hairD <= 1f) {
                    val hairWave = sin(nx * 36f + ny * 12f) * 8f
                    r = 52f + hairWave
                    g = 38f + hairWave * 0.7f
                    b = 32f + hairWave * 0.5f
                }
                if (headD <= 1f) {
                    val light = (1f - (nx * 0.6f + ny * 0.5f + 0.1f)).coerceIn(0.45f, 1.15f)
                    r = (232f * light).coerceIn(0f, 255f)
                    g = (188f * light).coerceIn(0f, 255f)
                    b = (158f * light).coerceIn(0f, 255f)

                    // Subtle rosy cheeks
                    val cheekL = ellipseDist(nx + 0.075f, ny - 0.04f, 0.04f, 0.025f)
                    val cheekR = ellipseDist(nx - 0.075f, ny - 0.04f, 0.04f, 0.025f)
                    val blush = max(0f, 1f - min(cheekL, cheekR)) * 0.25f
                    r = min(255f, r + blush * 45f)
                    g = max(0f, g - blush * 25f)

                    // Eyes & irises
                    for (side in listOf(-1f, 1f)) {
                        val ex = nx - side * 0.062f
                        val ey = ny + 0.022f
                        val eyeD = ellipseDist(ex, ey, 0.028f, 0.015f)
                        if (eyeD <= 1f) {
                            r = 242f; g = 242f; b = 246f
                            val irisD = ellipseDist(ex, ey, 0.012f, 0.012f)
                            if (irisD <= 1f) { r = 46f; g = 92f; b = 128f }
                            val pupilD = ellipseDist(ex, ey, 0.006f, 0.006f)
                            if (pupilD <= 1f) { r = 18f; g = 22f; b = 28f }
                        }
                        // Eyebrows
                        if (abs(ex) < 0.032f && abs(ey + 0.032f - ex * ex * 8f) < 0.006f) {
                            r = 56f; g = 40f; b = 32f
                        }
                    }

                    // Nose bridge highlight & shadow
                    if (abs(nx) < 0.012f && ny in -0.02f..0.065f) {
                        r -= 14f; g -= 16f; b -= 16f
                    }
                    // Mouth arc
                    val mouthCurve = ny - (0.105f - nx * nx * 2.5f)
                    if (abs(nx) < 0.048f && abs(mouthCurve) < 0.009f) {
                        r = 178f; g = 92f; b = 92f
                    }
                }

                rgba[idx] = PixelOps.clampIntToByte(r.toInt())
                rgba[idx + 1] = PixelOps.clampIntToByte(g.toInt())
                rgba[idx + 2] = PixelOps.clampIntToByte(b.toInt())
                rgba[idx + 3] = PixelOps.clampIntToByte(alpha)
            }
        }
        return RawPixelImage(width = width, height = height, rgba = rgba, hasAlpha = true)
    }

    private fun ellipseDist(x: Float, y: Float, rx: Float, ry: Float): Float {
        val nx = x / rx
        val ny = y / ry
        return sqrt(nx * nx + ny * ny)
    }

    private fun valueNoise(x: Float, y: Float, seed: Int): Float {
        val ix = kotlin.math.floor(x).toInt()
        val iy = kotlin.math.floor(y).toInt()
        val fx = x - ix
        val fy = y - iy
        val sx = fx * fx * (3f - 2f * fx)
        val sy = fy * fy * (3f - 2f * fy)
        val n00 = hash2d(ix, iy, seed)
        val n10 = hash2d(ix + 1, iy, seed)
        val n01 = hash2d(ix, iy + 1, seed)
        val n11 = hash2d(ix + 1, iy + 1, seed)
        val top = n00 + (n10 - n00) * sx
        val bot = n01 + (n11 - n01) * sx
        return top + (bot - top) * sy
    }

    private fun hash2d(x: Int, y: Int, seed: Int): Float {
        var h = x * 374761393 + y * 668265263 + seed * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)) and 0xFFFF) / 65535f
    }

    private val BITMAP_FONT_5X5: Map<Char, IntArray> = mapOf(
        'A' to intArrayOf(0b01110, 0b10001, 0b11111, 0b10001, 0b10001),
        'C' to intArrayOf(0b01111, 0b10000, 0b10000, 0b10000, 0b01111),
        'D' to intArrayOf(0b11110, 0b10001, 0b10001, 0b10001, 0b11110),
        'E' to intArrayOf(0b11111, 0b10000, 0b11110, 0b10000, 0b11111),
        'F' to intArrayOf(0b11111, 0b10000, 0b11110, 0b10000, 0b10000),
        'H' to intArrayOf(0b10001, 0b10001, 0b11111, 0b10001, 0b10001),
        'I' to intArrayOf(0b01110, 0b00100, 0b00100, 0b00100, 0b01110),
        'K' to intArrayOf(0b10001, 0b10010, 0b11100, 0b10010, 0b10001),
        'L' to intArrayOf(0b10000, 0b10000, 0b10000, 0b10000, 0b11111),
        'N' to intArrayOf(0b10001, 0b11001, 0b10101, 0b10011, 0b10001),
        'O' to intArrayOf(0b01110, 0b10001, 0b10001, 0b10001, 0b01110),
        'R' to intArrayOf(0b11110, 0b10001, 0b11110, 0b10010, 0b10001),
        'S' to intArrayOf(0b01111, 0b10000, 0b01110, 0b00001, 0b11110),
        'T' to intArrayOf(0b11111, 0b00100, 0b00100, 0b00100, 0b00100),
        'Z' to intArrayOf(0b11111, 0b00010, 0b00100, 0b01000, 0b11111),
        '1' to intArrayOf(0b00100, 0b01100, 0b00100, 0b00100, 0b01110),
        '2' to intArrayOf(0b01110, 0b10001, 0b00110, 0b01000, 0b11111),
        '3' to intArrayOf(0b11110, 0b00001, 0b01110, 0b00001, 0b11110),
        '4' to intArrayOf(0b10010, 0b10010, 0b11111, 0b00010, 0b00010),
        ' ' to intArrayOf(0, 0, 0, 0, 0),
    )

    private fun drawBitmapText(
        rgba: ByteArray,
        imgW: Int,
        imgH: Int,
        startX: Int,
        startY: Int,
        text: String,
        scale: Int,
        shade: Int,
    ) {
        var cursorX = startX
        for (ch in text.uppercase()) {
            val glyph = BITMAP_FONT_5X5[ch] ?: BITMAP_FONT_5X5.getValue(' ')
            for (row in glyph.indices) {
                val bits = glyph[row]
                for (col in 0 until 5) {
                    if ((bits and (1 shl (4 - col))) != 0) {
                        for (sy in 0 until scale) {
                            for (sx in 0 until scale) {
                                val px = cursorX + col * scale + sx
                                val py = startY + row * scale + sy
                                if (px in 0 until imgW && py in 0 until imgH) {
                                    val idx = PixelOps.offset(px, py, imgW)
                                    rgba[idx] = PixelOps.clampIntToByte(shade)
                                    rgba[idx + 1] = PixelOps.clampIntToByte(shade)
                                    rgba[idx + 2] = PixelOps.clampIntToByte(shade)
                                    rgba[idx + 3] = 255.toByte()
                                }
                            }
                        }
                    }
                }
            }
            cursorX += 6 * scale
        }
    }
}
