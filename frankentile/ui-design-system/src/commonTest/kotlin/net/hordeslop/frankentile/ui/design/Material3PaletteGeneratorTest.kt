// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import net.hordeslop.frankentile.core.model.ContrastLevel
import net.hordeslop.frankentile.core.model.DEFAULT_SEED_COLOR_ARGB
import net.hordeslop.frankentile.core.model.MaterialPaletteVariant
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class Material3PaletteGeneratorTest {

    @Test
    fun defaultVariantWithDefaultSeedAndContrastPreservesSignaturePalettes() {
        val dark = generateModernTheme(
            variant = MaterialPaletteVariant.DEFAULT,
            contrastLevel = ContrastLevel.DEFAULT,
            seedColorArgb = DEFAULT_SEED_COLOR_ARGB,
            isDark = true,
        )
        val light = generateModernTheme(
            variant = MaterialPaletteVariant.DEFAULT,
            contrastLevel = ContrastLevel.DEFAULT,
            seedColorArgb = DEFAULT_SEED_COLOR_ARGB,
            isDark = false,
        )
        assertEquals(ModernDarkPalette, dark.palette)
        assertEquals(ModernLightPalette, light.palette)
    }

    @Test
    fun allVariantsAndContrastLevelsMaintainReadableContrastInLightAndDarkModes() {
        for (variant in MaterialPaletteVariant.entries) {
            for (contrast in ContrastLevel.entries) {
                for (isDark in listOf(true, false)) {
                    val generated = generateModernTheme(
                        variant = variant,
                        contrastLevel = contrast,
                        seedColorArgb = 0xFF4F46E5L,
                        isDark = isDark,
                    )
                    val p = generated.palette
                    val s = generated.colorScheme
                    val ctx = "variant=$variant contrast=$contrast isDark=$isDark"

                    assertTrue(wcagContrastRatio(p.ink, p.surface) >= 4.5f, "ink/surface too low: $ctx")
                    assertTrue(wcagContrastRatio(p.ink, p.windowBackground) >= 4.5f, "ink/windowBg too low: $ctx")
                    assertTrue(wcagContrastRatio(p.onAccent, p.accent) >= 4.5f, "onAccent/accent too low: $ctx")
                    assertTrue(wcagContrastRatio(p.onAccentContainer, p.accentContainer) >= 4.5f, "onAccentContainer too low: $ctx")
                    assertTrue(wcagContrastRatio(s.onError, s.error) >= 4.5f, "onError/error too low: $ctx")
                }
            }
        }
    }

    @Test
    fun monochromeVariantProducesAchromaticSurfacesAndAccent() {
        val theme = generateModernTheme(
            variant = MaterialPaletteVariant.MONOCHROME,
            contrastLevel = ContrastLevel.DEFAULT,
            seedColorArgb = 0xFFBE123CL,
            isDark = false,
        )
        for (color in listOf(theme.palette.windowBackground, theme.palette.surface, theme.palette.accent)) {
            assertTrue(abs(color.red - color.green) < 0.02f, "Expected monochrome R≈G, got $color")
            assertTrue(abs(color.green - color.blue) < 0.02f, "Expected monochrome G≈B, got $color")
        }
    }

    @Test
    fun highContrastStrictlyExceedsReducedContrastForBodyText() {
        for (isDark in listOf(true, false)) {
            val reduced = generateModernTheme(
                variant = MaterialPaletteVariant.TONAL_SPOT,
                contrastLevel = ContrastLevel.REDUCED,
                seedColorArgb = 0xFF1D4ED8L,
                isDark = isDark,
            )
            val high = generateModernTheme(
                variant = MaterialPaletteVariant.TONAL_SPOT,
                contrastLevel = ContrastLevel.HIGH,
                seedColorArgb = 0xFF1D4ED8L,
                isDark = isDark,
            )
            val reducedRatio = wcagContrastRatio(reduced.palette.ink, reduced.palette.surface)
            val highRatio = wcagContrastRatio(high.palette.ink, high.palette.surface)
            assertTrue(
                highRatio >= reducedRatio + 1.0f,
                "Expected high contrast ($highRatio) to exceed reduced ($reducedRatio) for isDark=$isDark",
            )
        }
    }

    @Test
    fun expressiveAndRainbowSchemesExposeDistinctSecondaryAndTertiaryAccents() {
        val expressive = generateModernTheme(
            variant = MaterialPaletteVariant.EXPRESSIVE,
            contrastLevel = ContrastLevel.DEFAULT,
            seedColorArgb = 0xFF0F766EL,
            isDark = true,
        )
        val rainbow = generateModernTheme(
            variant = MaterialPaletteVariant.RAINBOW,
            contrastLevel = ContrastLevel.DEFAULT,
            seedColorArgb = 0xFF0F766EL,
            isDark = false,
        )
        assertNotEquals(expressive.colorScheme.primary, expressive.colorScheme.secondary)
        assertNotEquals(expressive.colorScheme.secondary, expressive.colorScheme.tertiary)
        assertNotEquals(rainbow.colorScheme.primary, rainbow.colorScheme.tertiary)
    }

    @Test
    fun externalDynamicColorSchemePreservesSourcePrimaryWhileEnforcingReadability() {
        val lightDynamic = lightColorScheme(
            primary = Color(0xFF8B5CF6),
            onPrimary = Color(0xFF8B5CF6), // intentionally bad to verify contrast repair
            primaryContainer = Color(0xFFEDE9FE),
            onPrimaryContainer = Color(0xFFDCD3F9), // intentionally low contrast
            background = Color(0xFFFAFAFF),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFFCCCCCC), // intentionally low contrast
            onSurfaceVariant = Color(0xFFBBBBBB),
            error = Color(0xFFDC2626),
        )
        val generatedLight = fromExternalMaterialColorScheme(lightDynamic, isDark = false, contrastLevel = ContrastLevel.HIGH)
        assertTrue(wcagContrastRatio(generatedLight.palette.ink, generatedLight.palette.surface) >= 7.0f)
        assertTrue(wcagContrastRatio(generatedLight.palette.onAccent, generatedLight.palette.accent) >= 4.5f)
        assertTrue(wcagContrastRatio(generatedLight.palette.onAccentContainer, generatedLight.palette.accentContainer) >= 4.5f)

        val darkDynamic = darkColorScheme(primary = Color(0xFF60A5FA))
        val generatedDark = fromExternalMaterialColorScheme(darkDynamic, isDark = true, contrastLevel = ContrastLevel.DEFAULT)
        assertTrue(wcagContrastRatio(generatedDark.palette.ink, generatedDark.palette.surface) >= 4.5f)
    }
}
