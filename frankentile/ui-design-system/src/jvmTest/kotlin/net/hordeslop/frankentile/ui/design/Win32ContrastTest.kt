// SPDX-License-Identifier: Apache-2.0 OR Unlicense
package net.hordeslop.frankentile.ui.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class Win32ContrastTest {

    private fun contrastRatio(foreground: Color, background: Color): Float {
        val la = foreground.luminance()
        val lb = background.luminance()
        return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
    }

    private fun assertAaText(label: String, foreground: Color, background: Color) {
        val ratio = contrastRatio(foreground, background)
        assertTrue(ratio >= 4.5f, "$label contrast $ratio < 4.5:1")
    }

    @Test
    fun win32DarkPaletteDecouplesForegroundAccentFromSelectionFillAndPassesWcagAa() {
        val p = Win32DarkPalette
        assertEquals(Color(0xFF1E40AF), p.selectionFill)
        assertEquals(Color(0xFF1E40AF), p.accentContainer)
        assertTrue(p.accent != p.selectionFill, "Dark foreground accent must be decoupled from selectionFill")

        val surfaces = listOf(
            "surface" to p.surface,
            "surfaceVariant" to p.surfaceVariant,
            "raisedLight" to p.raisedLight,
            "windowBackground" to p.windowBackground,
        )
        for ((name, bg) in surfaces) {
            assertAaText("dark accent on $name", p.accent, bg)
            assertAaText("dark ink on $name", p.ink, bg)
            assertAaText("dark secondaryInk on $name", p.secondaryInk, bg)
            assertAaText("dark inFlight on $name", p.inFlight, bg)
            assertAaText("dark ready on $name", p.ready, bg)
            assertAaText("dark warning on $name", p.warning, bg)
            assertAaText("dark failed on $name", p.failed, bg)
        }

        val scheme = p.toMaterialColorScheme(isDark = true)
        assertAaText("dark onPrimary on primary", scheme.onPrimary, scheme.primary)
        assertAaText("dark onPrimaryContainer on primaryContainer", scheme.onPrimaryContainer, scheme.primaryContainer)
        assertAaText("dark onError on error", scheme.onError, scheme.error)
    }

    @Test
    fun win32LightPaletteInfoWarningErrorReadyAndLinksPassWcagAa() {
        val p = Win32LightPalette
        val surfaces = listOf(
            "surface" to p.surface,
            "surfaceVariant" to p.surfaceVariant,
            "raisedLight" to p.raisedLight,
            "windowBackground" to p.windowBackground,
        )
        for ((name, bg) in surfaces) {
            assertAaText("light accent on $name", p.accent, bg)
            assertAaText("light ink on $name", p.ink, bg)
            assertAaText("light secondaryInk on $name", p.secondaryInk, bg)
            assertAaText("light inFlight on $name", p.inFlight, bg)
            assertAaText("light ready on $name", p.ready, bg)
            assertAaText("light warning on $name", p.warning, bg)
            assertAaText("light failed on $name", p.failed, bg)
        }

        val scheme = p.toMaterialColorScheme(isDark = false)
        assertAaText("light onPrimary on primary", scheme.onPrimary, scheme.primary)
        assertAaText("light onError on error", scheme.onError, scheme.error)
    }
}
