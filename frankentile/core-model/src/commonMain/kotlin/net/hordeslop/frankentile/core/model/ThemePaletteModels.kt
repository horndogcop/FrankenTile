// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.model

import kotlinx.serialization.Serializable

/** Default FrankenTile teal seed color (`#0F766E`). */
const val DEFAULT_SEED_COLOR_ARGB: Long = 0xFF0F766EL

/** Material 3 palette style variants available when [VisualStyle.MODERN] is active. */
@Serializable
enum class MaterialPaletteVariant {
    DEFAULT,
    MONOCHROME,
    NEUTRAL,
    TONAL_SPOT,
    VIBRANT,
    EXPRESSIVE,
    FIDELITY,
    CONTENT,
    RAINBOW,
    FRUIT_SALAD,
}

/** Perceptual contrast levels matching Material 3 contrast stepping. */
@Serializable
enum class ContrastLevel(val level: Float) {
    REDUCED(-0.5f),
    DEFAULT(0.0f),
    MEDIUM(0.5f),
    HIGH(1.0f),
}

/** Curated seed color swatch shown in Settings when customizing Modern Material 3 palettes. */
data class SeedColorPreset(
    val name: String,
    val argb: Long,
)

val CURATED_SEED_COLORS: List<SeedColorPreset> = listOf(
    SeedColorPreset("Teal", DEFAULT_SEED_COLOR_ARGB),
    SeedColorPreset("Blue", 0xFF1D4ED8L),
    SeedColorPreset("Indigo", 0xFF4F46E5L),
    SeedColorPreset("Purple", 0xFF7C3AEDL),
    SeedColorPreset("Rose", 0xFFBE123CL),
    SeedColorPreset("Amber", 0xFFD97706L),
    SeedColorPreset("Emerald", 0xFF059669L),
    SeedColorPreset("Slate", 0xFF475569L),
)

/**
 * Parses a user-entered hex seed color (`#RRGGBB`, `RRGGBB`, `#AARRGGBB`, or `AARRGGBB`)
 * into an opaque ARGB [Long] (`0xFFRRGGBBL`), or returns `null` when invalid.
 */
fun parseHexSeedColor(input: String): Long? {
    val cleaned = input.trim().removePrefix("#")
    val rgbHex = when (cleaned.length) {
        6 -> cleaned
        8 -> cleaned.substring(2)
        else -> return null
    }
    if (!rgbHex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
    val rgb = rgbHex.toLongOrNull(16) ?: return null
    return 0xFF000000L or (rgb and 0x00FFFFFFL)
}

/** Formats an ARGB [Long] as an uppercase `#RRGGBB` string (pure KMP, no JVM `String.format`). */
fun formatHexSeedColor(argb: Long): String {
    val digits = "0123456789ABCDEF"
    val rgb = argb and 0x00FFFFFFL
    return buildString(7) {
        append('#')
        for (shift in 20 downTo 0 step 4) {
            append(digits[((rgb shr shift) and 0xFL).toInt()])
        }
    }
}
