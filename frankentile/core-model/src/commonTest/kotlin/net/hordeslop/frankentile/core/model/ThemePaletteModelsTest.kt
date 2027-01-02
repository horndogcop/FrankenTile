// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ThemePaletteModelsTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parseAndFormatHexSeedColorHandlesValidAndInvalidInputs() {
        assertEquals(0xFF0F766EL, parseHexSeedColor("#0f766e"))
        assertEquals(0xFF0F766EL, parseHexSeedColor(" 0F766E "))
        assertEquals(0xFF4F46E5L, parseHexSeedColor("#804F46E5"))
        assertEquals("#0F766E", formatHexSeedColor(0xFF0F766EL))
        assertEquals("#4F46E5", formatHexSeedColor(0x004F46E5L))

        assertNull(parseHexSeedColor(""))
        assertNull(parseHexSeedColor("#123"))
        assertNull(parseHexSeedColor("#GGGGGG"))
        assertNull(parseHexSeedColor("#1234567"))
    }

    @Test
    fun appSettingsDeserializesLegacyJsonWithDefaultMaterialThemeFields() {
        val legacyJson = """{"hordeBaseUrl":"https://aihorde.net/api/v2","visualStyle":"MODERN","themeMode":"DARK"}"""
        val decoded = json.decodeFromString<AppSettings>(legacyJson)
        assertEquals(MaterialPaletteVariant.DEFAULT, decoded.materialPaletteVariant)
        assertEquals(ContrastLevel.DEFAULT, decoded.contrastLevel)
        assertEquals(DEFAULT_SEED_COLOR_ARGB, decoded.seedColorArgb)
        assertEquals(false, decoded.useDynamicColor)
    }

    @Test
    fun appSettingsRoundTripsMaterialThemeCustomization() {
        val custom = AppSettings(
            themeMode = ThemeMode.LIGHT,
            visualStyle = VisualStyle.MODERN,
            materialPaletteVariant = MaterialPaletteVariant.EXPRESSIVE,
            contrastLevel = ContrastLevel.HIGH,
            seedColorArgb = 0xFF7C3AEDL,
            useDynamicColor = true,
        )
        val encoded = json.encodeToString(custom)
        val decoded = json.decodeFromString<AppSettings>(encoded)
        assertEquals(MaterialPaletteVariant.EXPRESSIVE, decoded.materialPaletteVariant)
        assertEquals(ContrastLevel.HIGH, decoded.contrastLevel)
        assertEquals(0xFF7C3AEDL, decoded.seedColorArgb)
        assertEquals(true, decoded.useDynamicColor)
    }
}
