// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import net.hordeslop.frankentile.core.model.ContrastLevel
import net.hordeslop.frankentile.core.model.DEFAULT_SEED_COLOR_ARGB
import net.hordeslop.frankentile.core.model.MaterialPaletteVariant
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Generated Modern Material 3 scheme pairing a full [ColorScheme] with semantic [FrankenTilePalette] tokens. */
data class GeneratedModernTheme(
    val palette: FrankenTilePalette,
    val colorScheme: ColorScheme,
)

/**
 * Pure-KMP Material 3 palette generator using perceptual OKLCH tonal derivation and WCAG 2.1
 * contrast guarantees. Produces consistent palettes across Android, iOS, Desktop, and Wasm
 * without external color-utility dependencies.
 */
fun generateModernTheme(
    variant: MaterialPaletteVariant = MaterialPaletteVariant.DEFAULT,
    contrastLevel: ContrastLevel = ContrastLevel.DEFAULT,
    seedColorArgb: Long = DEFAULT_SEED_COLOR_ARGB,
    isDark: Boolean,
    dynamicColorScheme: ColorScheme? = null,
): GeneratedModernTheme {
    if (dynamicColorScheme != null) {
        return fromExternalMaterialColorScheme(
            scheme = dynamicColorScheme,
            isDark = isDark,
            contrastLevel = contrastLevel,
        )
    }

    val normalizedSeed = seedColorArgb or 0xFF000000L
    if (variant == MaterialPaletteVariant.DEFAULT &&
        normalizedSeed == DEFAULT_SEED_COLOR_ARGB &&
        contrastLevel == ContrastLevel.DEFAULT
    ) {
        val palette = if (isDark) ModernDarkPalette else ModernLightPalette
        return GeneratedModernTheme(
            palette = palette,
            colorScheme = palette.toMaterialColorScheme(isDark = isDark),
        )
    }

    val effectiveVariant = if (variant == MaterialPaletteVariant.DEFAULT) {
        MaterialPaletteVariant.TONAL_SPOT
    } else {
        variant
    }

    val seedOklch = argbToOklch(normalizedSeed)
    val spec = variantSpecFor(effectiveVariant, seedOklch)
    val contrastDelta = contrastLevel.level

    val targetPrimaryRatio = when (contrastLevel) {
        ContrastLevel.REDUCED -> 4.6f
        ContrastLevel.DEFAULT -> 7.0f
        ContrastLevel.MEDIUM -> 9.0f
        ContrastLevel.HIGH -> 12.5f
    }
    val targetSecondaryRatio = when (contrastLevel) {
        ContrastLevel.REDUCED -> 3.8f
        ContrastLevel.DEFAULT -> 4.6f
        ContrastLevel.MEDIUM -> 6.0f
        ContrastLevel.HIGH -> 7.5f
    }
    val targetOnAccentRatio = when (contrastLevel) {
        ContrastLevel.REDUCED -> 4.6f
        ContrastLevel.DEFAULT -> 4.6f
        ContrastLevel.MEDIUM -> 6.0f
        ContrastLevel.HIGH -> 7.5f
    }
    val targetContainerTextRatio = when (contrastLevel) {
        ContrastLevel.REDUCED -> 4.6f
        ContrastLevel.DEFAULT -> 5.0f
        ContrastLevel.MEDIUM -> 6.5f
        ContrastLevel.HIGH -> 8.0f
    }

    val c = contrastDelta.toDouble()
    val windowBg: Color
    val surface: Color
    val surfaceVariant: Color
    val surfaceSunken: Color
    val outlineRaw: Color
    val outlineVariantRaw: Color
    val accentRaw: Color
    val accentContainerRaw: Color
    val secondaryRaw: Color
    val secondaryContainerRaw: Color
    val tertiaryRaw: Color
    val tertiaryContainerRaw: Color

    if (isDark) {
        val bgL = (0.17 - c * 0.05).coerceIn(0.06, 0.24)
        val surfL = (0.21 - c * 0.04).coerceIn(0.10, 0.28)
        val surfVarL = (0.27 - c * 0.02).coerceIn(0.16, 0.34)
        windowBg = oklchToColor(bgL, spec.neutralChroma, spec.neutralHue)
        surface = oklchToColor(surfL, spec.neutralChroma, spec.neutralHue)
        surfaceVariant = oklchToColor(surfVarL, spec.neutralVariantChroma, spec.neutralVariantHue)
        surfaceSunken = oklchToColor((bgL - 0.03).coerceAtLeast(0.04), spec.neutralChroma, spec.neutralHue)
        outlineRaw = oklchToColor((0.40 + c * 0.16).coerceIn(0.28, 0.68), spec.neutralVariantChroma, spec.neutralVariantHue)
        outlineVariantRaw = oklchToColor((0.30 + c * 0.10).coerceIn(0.20, 0.52), spec.neutralVariantChroma, spec.neutralVariantHue)

        val accentL = (0.76 + c * 0.08).coerceIn(0.66, 0.88)
        val containerL = (0.31 - c * 0.04).coerceIn(0.18, 0.38)
        accentRaw = oklchToColor(accentL, spec.primaryChroma, spec.primaryHue)
        accentContainerRaw = oklchToColor(containerL, (spec.primaryChroma * 0.65).coerceAtLeast(0.0), spec.primaryHue)
        secondaryRaw = oklchToColor(accentL - 0.03, spec.secondaryChroma, spec.secondaryHue)
        secondaryContainerRaw = oklchToColor(containerL + 0.02, (spec.secondaryChroma * 0.65).coerceAtLeast(0.0), spec.secondaryHue)
        tertiaryRaw = oklchToColor(accentL - 0.01, spec.tertiaryChroma, spec.tertiaryHue)
        tertiaryContainerRaw = oklchToColor(containerL + 0.02, (spec.tertiaryChroma * 0.65).coerceAtLeast(0.0), spec.tertiaryHue)
    } else {
        val bgL = (0.955 + c * 0.025).coerceIn(0.91, 0.995)
        val surfL = (0.985 + c * 0.01).coerceIn(0.95, 1.0)
        val surfVarL = (0.91 - c * 0.03).coerceIn(0.84, 0.95)
        windowBg = oklchToColor(bgL, spec.neutralChroma * 0.7, spec.neutralHue)
        surface = oklchToColor(surfL, spec.neutralChroma * 0.5, spec.neutralHue)
        surfaceVariant = oklchToColor(surfVarL, spec.neutralVariantChroma, spec.neutralVariantHue)
        surfaceSunken = oklchToColor((bgL - 0.02).coerceIn(0.88, 0.98), spec.neutralChroma * 0.7, spec.neutralHue)
        outlineRaw = oklchToColor((0.72 - c * 0.22).coerceIn(0.32, 0.82), spec.neutralVariantChroma, spec.neutralVariantHue)
        outlineVariantRaw = oklchToColor((0.83 - c * 0.16).coerceIn(0.50, 0.90), spec.neutralVariantChroma, spec.neutralVariantHue)

        val accentL = (0.50 - c * 0.10).coerceIn(0.28, 0.62)
        val containerL = (0.90 + c * 0.02).coerceIn(0.84, 0.95)
        accentRaw = oklchToColor(accentL, spec.primaryChroma, spec.primaryHue)
        accentContainerRaw = oklchToColor(containerL, (spec.primaryChroma * 0.45).coerceAtLeast(0.0), spec.primaryHue)
        secondaryRaw = oklchToColor((accentL + 0.03).coerceIn(0.28, 0.65), spec.secondaryChroma, spec.secondaryHue)
        secondaryContainerRaw = oklchToColor((containerL - 0.01).coerceIn(0.82, 0.95), (spec.secondaryChroma * 0.45).coerceAtLeast(0.0), spec.secondaryHue)
        tertiaryRaw = oklchToColor((accentL + 0.01).coerceIn(0.28, 0.65), spec.tertiaryChroma, spec.tertiaryHue)
        tertiaryContainerRaw = oklchToColor((containerL - 0.01).coerceIn(0.82, 0.95), (spec.tertiaryChroma * 0.45).coerceAtLeast(0.0), spec.tertiaryHue)
    }

    val rawInkL = when (contrastLevel) {
        ContrastLevel.REDUCED -> if (isDark) 0.78 else 0.40
        ContrastLevel.DEFAULT -> if (isDark) 0.91 else 0.22
        ContrastLevel.MEDIUM -> if (isDark) 0.95 else 0.14
        ContrastLevel.HIGH -> if (isDark) 0.99 else 0.04
    }
    val rawSecondaryInkL = when (contrastLevel) {
        ContrastLevel.REDUCED -> if (isDark) 0.64 else 0.50
        ContrastLevel.DEFAULT -> if (isDark) 0.74 else 0.42
        ContrastLevel.MEDIUM -> if (isDark) 0.80 else 0.34
        ContrastLevel.HIGH -> if (isDark) 0.88 else 0.24
    }
    val rawInk = oklchToColor(
        rawInkL,
        spec.neutralChroma * if (isDark) 0.4 else 0.5,
        spec.neutralHue,
    )
    val rawSecondaryInk = oklchToColor(
        rawSecondaryInkL,
        spec.neutralChroma * 0.6,
        spec.neutralHue,
    )

    val ink = ensureContrast(
        fg = ensureContrast(rawInk, windowBg, targetPrimaryRatio, preferLighter = isDark),
        bg = surface,
        minRatio = targetPrimaryRatio,
        preferLighter = isDark,
    )
    val secondaryInk = ensureContrast(
        fg = ensureContrast(rawSecondaryInk, surfaceVariant, targetSecondaryRatio, preferLighter = isDark),
        bg = surface,
        minRatio = targetSecondaryRatio,
        preferLighter = isDark,
    )
    val accent = ensureContrast(accentRaw, surface, if (contrastLevel == ContrastLevel.HIGH) 5.5f else 3.2f, preferLighter = isDark)
    val onAccent = pickReadableOnColor(accent, targetOnAccentRatio)
    val onAccentContainer = pickReadableOnColor(accentContainerRaw, targetContainerTextRatio)
    val onSecondary = pickReadableOnColor(secondaryRaw, targetOnAccentRatio)
    val onSecondaryContainer = pickReadableOnColor(secondaryContainerRaw, targetContainerTextRatio)
    val onTertiary = pickReadableOnColor(tertiaryRaw, targetOnAccentRatio)
    val onTertiaryContainer = pickReadableOnColor(tertiaryContainerRaw, targetContainerTextRatio)
    val selectionText = ensureContrast(accent, accentContainerRaw, targetOnAccentRatio, preferLighter = isDark)

    val outline = if (contrastLevel == ContrastLevel.HIGH) {
        ensureContrast(outlineRaw, surface, 3.0f, preferLighter = isDark)
    } else {
        outlineRaw
    }

    val statusQueued = if (isDark) {
        adjustStatusContrast(Color(0xFF94A3B8), surface, contrastLevel, isDark)
    } else {
        adjustStatusContrast(Color(0xFF475569), surface, contrastLevel, isDark)
    }
    val statusInFlight = if (isDark) {
        adjustStatusContrast(Color(0xFF38BDF8), surface, contrastLevel, isDark)
    } else {
        adjustStatusContrast(Color(0xFF0284C7), surface, contrastLevel, isDark)
    }
    val statusReady = if (isDark) {
        adjustStatusContrast(Color(0xFF4ADE80), surface, contrastLevel, isDark)
    } else {
        adjustStatusContrast(Color(0xFF15803D), surface, contrastLevel, isDark)
    }
    val statusWarning = if (isDark) {
        adjustStatusContrast(Color(0xFFFBBF24), surface, contrastLevel, isDark)
    } else {
        adjustStatusContrast(Color(0xFFB45309), surface, contrastLevel, isDark)
    }
    val statusFailed = if (isDark) {
        adjustStatusContrast(Color(0xFFF87171), surface, contrastLevel, isDark)
    } else {
        adjustStatusContrast(Color(0xFFB91C1C), surface, contrastLevel, isDark)
    }
    val onError = pickReadableOnColor(statusFailed, targetOnAccentRatio)

    val disabledInk = if (isDark) {
        oklchToColor(0.54, spec.neutralChroma * 0.4, spec.neutralHue)
    } else {
        oklchToColor(0.62, spec.neutralChroma * 0.4, spec.neutralHue)
    }

    val palette = FrankenTilePalette(
        windowBackground = windowBg,
        surface = surface,
        surfaceVariant = surfaceVariant,
        surfaceSunken = surfaceSunken,
        workspaceWell = surfaceSunken,
        outline = outline,
        outlineVariant = outlineVariantRaw,
        ink = ink,
        secondaryInk = secondaryInk,
        accent = accent,
        onAccent = onAccent,
        accentContainer = accentContainerRaw,
        onAccentContainer = onAccentContainer,
        raisedHighlight = if (isDark) outline else surface,
        raisedLight = if (isDark) surfaceVariant else windowBg,
        sunkenShadow = if (isDark) Color(0xFF090B0E) else outline,
        sunkenDarkShadow = if (isDark) Color(0xFF040507) else secondaryInk,
        activeTitleStart = surface,
        activeTitleEnd = surfaceVariant,
        activeTitleText = ink,
        inactiveTitleStart = windowBg,
        inactiveTitleEnd = surface,
        inactiveTitleText = secondaryInk,
        selectionFill = accentContainerRaw,
        selectionText = selectionText,
        disabledInk = disabledInk,
        disabledHighlight = outlineVariantRaw,
        focusRect = accent,
        queued = statusQueued,
        inFlight = statusInFlight,
        ready = statusReady,
        warning = statusWarning,
        failed = statusFailed,
    )

    val scheme = if (isDark) {
        darkColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = accentContainerRaw,
            onPrimaryContainer = onAccentContainer,
            secondary = secondaryRaw,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainerRaw,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiaryRaw,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainerRaw,
            onTertiaryContainer = onTertiaryContainer,
            background = windowBg,
            onBackground = ink,
            surface = surface,
            onSurface = ink,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = secondaryInk,
            surfaceContainerLowest = surfaceSunken,
            surfaceContainerLow = windowBg,
            surfaceContainer = surface,
            surfaceContainerHigh = surfaceVariant,
            surfaceContainerHighest = surfaceVariant,
            outline = outline,
            outlineVariant = outlineVariantRaw,
            error = statusFailed,
            onError = onError,
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = accentContainerRaw,
            onPrimaryContainer = onAccentContainer,
            secondary = secondaryRaw,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainerRaw,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiaryRaw,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainerRaw,
            onTertiaryContainer = onTertiaryContainer,
            background = windowBg,
            onBackground = ink,
            surface = surface,
            onSurface = ink,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = secondaryInk,
            surfaceContainerLowest = surface,
            surfaceContainerLow = surface,
            surfaceContainer = windowBg,
            surfaceContainerHigh = surfaceVariant,
            surfaceContainerHighest = surfaceVariant,
            outline = outline,
            outlineVariant = outlineVariantRaw,
            error = statusFailed,
            onError = onError,
        )
    }

    return GeneratedModernTheme(palette = palette, colorScheme = scheme)
}

/**
 * Derives a contrast-safe [FrankenTilePalette] from an OS-provided Material You [ColorScheme]
 * (Android 12+), preserving wallpaper-derived primary, secondary, tertiary, and surface roles.
 */
internal fun fromExternalMaterialColorScheme(
    scheme: ColorScheme,
    isDark: Boolean,
    contrastLevel: ContrastLevel,
): GeneratedModernTheme {
    val targetPrimaryRatio = when (contrastLevel) {
        ContrastLevel.REDUCED -> 4.5f
        ContrastLevel.DEFAULT -> 7.0f
        ContrastLevel.MEDIUM -> 9.0f
        ContrastLevel.HIGH -> 12.0f
    }
    val targetSecondaryRatio = when (contrastLevel) {
        ContrastLevel.REDUCED -> 3.8f
        ContrastLevel.DEFAULT -> 4.5f
        ContrastLevel.MEDIUM -> 6.0f
        ContrastLevel.HIGH -> 7.5f
    }
    val windowBg = scheme.background
    val surface = scheme.surfaceContainerLow
    val surfaceVariant = scheme.surfaceContainerHigh
    val surfaceSunken = scheme.surfaceContainerLowest
    val ink = ensureContrast(
        fg = ensureContrast(scheme.onSurface, windowBg, targetPrimaryRatio, preferLighter = isDark),
        bg = surface,
        minRatio = targetPrimaryRatio,
        preferLighter = isDark,
    )
    val secondaryInk = ensureContrast(
        fg = ensureContrast(scheme.onSurfaceVariant, surfaceVariant, targetSecondaryRatio, preferLighter = isDark),
        bg = surface,
        minRatio = targetSecondaryRatio,
        preferLighter = isDark,
    )
    val accent = ensureContrast(scheme.primary, surface, if (contrastLevel == ContrastLevel.HIGH) 5.5f else 3.0f, preferLighter = isDark)
    val onAccent = pickReadableOnColor(accent, if (contrastLevel == ContrastLevel.HIGH) 7.0f else 4.5f)
    val onAccentContainer = pickReadableOnColor(scheme.primaryContainer, if (contrastLevel == ContrastLevel.HIGH) 7.5f else 4.5f)
    val selectionText = ensureContrast(accent, scheme.primaryContainer, 4.5f, preferLighter = isDark)
    val outline = if (contrastLevel == ContrastLevel.HIGH) {
        ensureContrast(scheme.outline, surface, 3.0f, preferLighter = isDark)
    } else {
        scheme.outline
    }
    val statusFailed = adjustStatusContrast(scheme.error, surface, contrastLevel, isDark)
    val statusQueued = adjustStatusContrast(if (isDark) Color(0xFF94A3B8) else Color(0xFF475569), surface, contrastLevel, isDark)
    val statusInFlight = adjustStatusContrast(if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7), surface, contrastLevel, isDark)
    val statusReady = adjustStatusContrast(if (isDark) Color(0xFF4ADE80) else Color(0xFF15803D), surface, contrastLevel, isDark)
    val statusWarning = adjustStatusContrast(if (isDark) Color(0xFFFBBF24) else Color(0xFFB45309), surface, contrastLevel, isDark)

    val palette = FrankenTilePalette(
        windowBackground = windowBg,
        surface = surface,
        surfaceVariant = surfaceVariant,
        surfaceSunken = surfaceSunken,
        workspaceWell = surfaceSunken,
        outline = outline,
        outlineVariant = scheme.outlineVariant,
        ink = ink,
        secondaryInk = secondaryInk,
        accent = accent,
        onAccent = onAccent,
        accentContainer = scheme.primaryContainer,
        onAccentContainer = onAccentContainer,
        raisedHighlight = if (isDark) outline else surface,
        raisedLight = if (isDark) surfaceVariant else windowBg,
        sunkenShadow = if (isDark) Color(0xFF090B0E) else outline,
        sunkenDarkShadow = if (isDark) Color(0xFF040507) else secondaryInk,
        activeTitleStart = surface,
        activeTitleEnd = surfaceVariant,
        activeTitleText = ink,
        inactiveTitleStart = windowBg,
        inactiveTitleEnd = surface,
        inactiveTitleText = secondaryInk,
        selectionFill = scheme.primaryContainer,
        selectionText = selectionText,
        disabledInk = secondaryInk.copy(alpha = 0.6f),
        disabledHighlight = scheme.outlineVariant,
        focusRect = accent,
        queued = statusQueued,
        inFlight = statusInFlight,
        ready = statusReady,
        warning = statusWarning,
        failed = statusFailed,
    )
    val adjustedScheme = scheme.copy(
        primary = accent,
        onPrimary = onAccent,
        onPrimaryContainer = onAccentContainer,
        onBackground = ink,
        onSurface = ink,
        onSurfaceVariant = secondaryInk,
        outline = outline,
        error = statusFailed,
        onError = pickReadableOnColor(statusFailed, 4.5f),
    )
    return GeneratedModernTheme(palette = palette, colorScheme = adjustedScheme)
}

/** Computes WCAG 2.1 contrast ratio (`1.0..21.0`) between two opaque sRGB colors. */
fun wcagContrastRatio(foreground: Color, background: Color): Float {
    val l1 = foreground.luminance()
    val l2 = background.luminance()
    val lighter = max(l1, l2)
    val darker = min(l1, l2)
    return (lighter + 0.05f) / (darker + 0.05f)
}

private data class VariantSpec(
    val primaryHue: Double,
    val primaryChroma: Double,
    val secondaryHue: Double,
    val secondaryChroma: Double,
    val tertiaryHue: Double,
    val tertiaryChroma: Double,
    val neutralHue: Double,
    val neutralChroma: Double,
    val neutralVariantHue: Double,
    val neutralVariantChroma: Double,
)

private fun variantSpecFor(variant: MaterialPaletteVariant, seed: Oklch): VariantSpec {
    val h = seed.h
    val c = seed.c.coerceIn(0.0, 0.22)
    return when (variant) {
        MaterialPaletteVariant.MONOCHROME -> VariantSpec(
            primaryHue = h, primaryChroma = 0.0,
            secondaryHue = h, secondaryChroma = 0.0,
            tertiaryHue = h, tertiaryChroma = 0.0,
            neutralHue = h, neutralChroma = 0.0,
            neutralVariantHue = h, neutralVariantChroma = 0.0,
        )
        MaterialPaletteVariant.NEUTRAL -> VariantSpec(
            primaryHue = h, primaryChroma = 0.04,
            secondaryHue = h, secondaryChroma = 0.025,
            tertiaryHue = wrapHue(h + 20.0), tertiaryChroma = 0.035,
            neutralHue = h, neutralChroma = 0.01,
            neutralVariantHue = h, neutralVariantChroma = 0.015,
        )
        MaterialPaletteVariant.DEFAULT,
        MaterialPaletteVariant.TONAL_SPOT,
        -> VariantSpec(
            primaryHue = h, primaryChroma = c.coerceIn(0.09, 0.14),
            secondaryHue = h, secondaryChroma = 0.05,
            tertiaryHue = wrapHue(h + 60.0), tertiaryChroma = 0.08,
            neutralHue = h, neutralChroma = 0.014,
            neutralVariantHue = h, neutralVariantChroma = 0.024,
        )
        MaterialPaletteVariant.VIBRANT -> VariantSpec(
            primaryHue = h, primaryChroma = max(c, 0.18).coerceAtMost(0.24),
            secondaryHue = wrapHue(h + 18.0), secondaryChroma = 0.10,
            tertiaryHue = wrapHue(h + 36.0), tertiaryChroma = 0.13,
            neutralHue = h, neutralChroma = 0.026,
            neutralVariantHue = h, neutralVariantChroma = 0.038,
        )
        MaterialPaletteVariant.EXPRESSIVE -> VariantSpec(
            primaryHue = wrapHue(h + 240.0), primaryChroma = max(c, 0.13).coerceAtMost(0.18),
            secondaryHue = wrapHue(h + 120.0), secondaryChroma = 0.09,
            tertiaryHue = wrapHue(h + 180.0), tertiaryChroma = 0.14,
            neutralHue = wrapHue(h + 15.0), neutralChroma = 0.022,
            neutralVariantHue = wrapHue(h + 15.0), neutralVariantChroma = 0.034,
        )
        MaterialPaletteVariant.FIDELITY -> VariantSpec(
            primaryHue = h, primaryChroma = max(c, 0.06),
            secondaryHue = h, secondaryChroma = (c * 0.55).coerceAtLeast(0.03),
            tertiaryHue = wrapHue(h + 45.0), tertiaryChroma = max(c * 0.85, 0.06),
            neutralHue = h, neutralChroma = (c * 0.12).coerceAtMost(0.025),
            neutralVariantHue = h, neutralVariantChroma = (c * 0.22).coerceAtMost(0.038),
        )
        MaterialPaletteVariant.CONTENT -> VariantSpec(
            primaryHue = h, primaryChroma = c.coerceIn(0.06, 0.15),
            secondaryHue = h, secondaryChroma = (c * 0.38).coerceAtLeast(0.025),
            tertiaryHue = wrapHue(h + 55.0), tertiaryChroma = (c * 0.55).coerceAtLeast(0.04),
            neutralHue = h, neutralChroma = (c * 0.09).coerceAtMost(0.018),
            neutralVariantHue = h, neutralVariantChroma = (c * 0.16).coerceAtMost(0.028),
        )
        MaterialPaletteVariant.RAINBOW -> VariantSpec(
            primaryHue = h, primaryChroma = max(c, 0.16).coerceAtMost(0.22),
            secondaryHue = wrapHue(h + 60.0), secondaryChroma = 0.11,
            tertiaryHue = wrapHue(h + 150.0), tertiaryChroma = 0.15,
            neutralHue = h, neutralChroma = 0.004,
            neutralVariantHue = h, neutralVariantChroma = 0.008,
        )
        MaterialPaletteVariant.FRUIT_SALAD -> VariantSpec(
            primaryHue = wrapHue(h - 50.0), primaryChroma = max(c, 0.15).coerceAtMost(0.21),
            secondaryHue = wrapHue(h - 50.0), secondaryChroma = 0.10,
            tertiaryHue = h, tertiaryChroma = max(c, 0.14).coerceAtMost(0.20),
            neutralHue = h, neutralChroma = 0.024,
            neutralVariantHue = h, neutralVariantChroma = 0.038,
        )
    }
}

private fun adjustStatusContrast(base: Color, surface: Color, contrastLevel: ContrastLevel, isDark: Boolean): Color {
    val target = when (contrastLevel) {
        ContrastLevel.REDUCED -> 3.5f
        ContrastLevel.DEFAULT -> 4.2f
        ContrastLevel.MEDIUM -> 5.2f
        ContrastLevel.HIGH -> 6.8f
    }
    return ensureContrast(base, surface, target, preferLighter = isDark)
}

private fun pickReadableOnColor(background: Color, minRatio: Float): Color {
    val darkText = Color(0xFF0B0E12)
    val lightText = Color(0xFFFFFFFF)
    val darkRatio = wcagContrastRatio(darkText, background)
    val lightRatio = wcagContrastRatio(lightText, background)
    return if (darkRatio >= lightRatio && darkRatio >= minRatio) {
        darkText
    } else if (lightRatio >= darkRatio) {
        lightText
    } else {
        darkText
    }
}

private fun ensureContrast(
    fg: Color,
    bg: Color,
    minRatio: Float,
    preferLighter: Boolean,
): Color {
    if (wcagContrastRatio(fg, bg) >= minRatio) return fg
    val base = colorToOklch(fg)
    val targetEndL = if (preferLighter) 1.0 else 0.0
    var lo = if (preferLighter) base.l else 0.0
    var hi = if (preferLighter) 1.0 else base.l
    var best = oklchToColor(targetEndL, base.c * 0.3, base.h)
    if (wcagContrastRatio(best, bg) < minRatio) {
        // Fallback to opposite extreme if preferred direction cannot reach minRatio.
        val fallback = if (preferLighter) Color(0xFF050608) else Color(0xFFFFFFFF)
        return if (wcagContrastRatio(fallback, bg) > wcagContrastRatio(best, bg)) fallback else best
    }
    repeat(14) {
        val mid = (lo + hi) * 0.5
        val candidate = oklchToColor(mid, base.c, base.h)
        if (wcagContrastRatio(candidate, bg) >= minRatio) {
            best = candidate
            if (preferLighter) hi = mid else lo = mid
        } else {
            if (preferLighter) lo = mid else hi = mid
        }
    }
    return best
}

private data class Oklch(val l: Double, val c: Double, val h: Double)

private fun wrapHue(deg: Double): Double {
    val m = deg % 360.0
    return if (m < 0.0) m + 360.0 else m
}

private fun cubeRoot(x: Double): Double = if (x >= 0.0) x.pow(1.0 / 3.0) else -(-x).pow(1.0 / 3.0)

private fun srgbToLinear(c: Double): Double =
    if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

private fun linearToSrgb(c: Double): Double =
    if (c <= 0.0031308) 12.92 * c else 1.055 * c.coerceAtLeast(0.0).pow(1.0 / 2.4) - 0.055

private fun argbToOklch(argb: Long): Oklch {
    val r = srgbToLinear(((argb shr 16) and 0xFFL).toDouble() / 255.0)
    val g = srgbToLinear(((argb shr 8) and 0xFFL).toDouble() / 255.0)
    val b = srgbToLinear((argb and 0xFFL).toDouble() / 255.0)
    return linearRgbToOklch(r, g, b)
}

private fun colorToOklch(color: Color): Oklch = linearRgbToOklch(
    srgbToLinear(color.red.toDouble()),
    srgbToLinear(color.green.toDouble()),
    srgbToLinear(color.blue.toDouble()),
)

private fun linearRgbToOklch(r: Double, g: Double, b: Double): Oklch {
    val l = 0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b
    val m = 0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b
    val s = 0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b
    val lRoot = cubeRoot(l)
    val mRoot = cubeRoot(m)
    val sRoot = cubeRoot(s)
    val okL = 0.2104542553 * lRoot + 0.7936177850 * mRoot - 0.0040720468 * sRoot
    val okA = 1.9779984951 * lRoot - 2.4285922050 * mRoot + 0.4505937099 * sRoot
    val okB = 0.0259040371 * lRoot + 0.7827717662 * mRoot - 0.8086757660 * sRoot
    val chroma = sqrt(okA * okA + okB * okB)
    val hue = if (chroma < 1e-5) 0.0 else wrapHue(atan2(okB, okA) * (180.0 / PI))
    return Oklch(okL.coerceIn(0.0, 1.0), chroma, hue)
}

private fun oklchToColor(l: Double, chroma: Double, hueDeg: Double): Color {
    val safeL = l.coerceIn(0.0, 1.0)
    if (safeL <= 0.0005) return Color.Black
    if (safeL >= 0.9995) return Color.White
    val rad = hueDeg * (PI / 180.0)
    val cosH = cos(rad)
    val sinH = sin(rad)
    var safeC = chroma.coerceAtLeast(0.0)
    if (!inLinearSrgbGamut(safeL, safeC * cosH, safeC * sinH)) {
        var lo = 0.0
        var hi = safeC
        repeat(12) {
            val mid = (lo + hi) * 0.5
            if (inLinearSrgbGamut(safeL, mid * cosH, mid * sinH)) {
                lo = mid
            } else {
                hi = mid
            }
        }
        safeC = lo
    }
    val (r, g, b) = oklchToLinearRgb(safeL, safeC * cosH, safeC * sinH)
    val ri = (linearToSrgb(r).coerceIn(0.0, 1.0) * 255.0).roundToInt().coerceIn(0, 255)
    val gi = (linearToSrgb(g).coerceIn(0.0, 1.0) * 255.0).roundToInt().coerceIn(0, 255)
    val bi = (linearToSrgb(b).coerceIn(0.0, 1.0) * 255.0).roundToInt().coerceIn(0, 255)
    return Color(red = ri, green = gi, blue = bi)
}

private fun oklchToLinearRgb(okL: Double, okA: Double, okB: Double): Triple<Double, Double, Double> {
    val lRoot = okL + 0.3963377774 * okA + 0.2158037573 * okB
    val mRoot = okL - 0.1055613458 * okA - 0.0638541728 * okB
    val sRoot = okL - 0.0894841775 * okA - 1.2914855480 * okB
    val l = lRoot * lRoot * lRoot
    val m = mRoot * mRoot * mRoot
    val s = sRoot * sRoot * sRoot
    return Triple(
        +4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
        -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
        -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s,
    )
}

private fun inLinearSrgbGamut(okL: Double, okA: Double, okB: Double): Boolean {
    val (r, g, b) = oklchToLinearRgb(okL, okA, okB)
    return r >= -1e-4 && r <= 1.0001 && g >= -1e-4 && g <= 1.0001 && b >= -1e-4 && b <= 1.0001
}
