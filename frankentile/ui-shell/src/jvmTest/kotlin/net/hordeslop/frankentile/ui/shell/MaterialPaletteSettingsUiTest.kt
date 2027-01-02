// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.shell

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.ContrastLevel
import net.hordeslop.frankentile.core.model.MaterialPaletteVariant
import net.hordeslop.frankentile.core.model.VisualStyle
import net.hordeslop.frankentile.feature.settings.AppearanceAndDefaultsSettingsCard
import net.hordeslop.frankentile.feature.settings.SettingsUiState
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.modernFrankenTileSkin
import net.hordeslop.frankentile.ui.design.win32FrankenTileSkin
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class MaterialPaletteSettingsUiTest {

    @Test
    fun modernSkinShowsPaletteVariantContrastAndSeedControlsAndUpdatesSettings() = runComposeUiTest {
        val skin = modernFrankenTileSkin(isDark = false)
        var latestSettings = AppSettings(visualStyle = VisualStyle.MODERN)
        setContent {
            var current by remember { mutableStateOf(latestSettings) }
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Column(modifier = Modifier.size(960.dp, 1200.dp).verticalScroll(rememberScrollState())) {
                    AppearanceAndDefaultsSettingsCard(
                        settings = current,
                        state = SettingsUiState(settings = current),
                        showAppearanceControls = true,
                        onUpdateSettings = { transform ->
                            current = transform(current)
                            latestSettings = current
                        },
                    )
                }
            }
        }

        onNodeWithText("Palette Variant").assertIsDisplayed()
        onNodeWithText("Contrast Level").assertIsDisplayed()
        onNodeWithText("Default (Teal)").performClick()
        onNodeWithText("Expressive").performClick()
        assertEquals(MaterialPaletteVariant.EXPRESSIVE, latestSettings.materialPaletteVariant)

        onNodeWithText("High").performScrollTo().performClick()
        assertEquals(ContrastLevel.HIGH, latestSettings.contrastLevel)

        onNodeWithContentDescription("Seed color Indigo").performScrollTo().performClick()
        assertEquals(0xFF4F46E5L, latestSettings.seedColorArgb)
    }

    @Test
    fun classicWin32HidesModernMaterialPaletteControls() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        val settings = AppSettings(visualStyle = VisualStyle.CLASSIC_WIN32)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Column(modifier = Modifier.size(960.dp, 1200.dp)) {
                    AppearanceAndDefaultsSettingsCard(
                        settings = settings,
                        state = SettingsUiState(settings = settings),
                        showAppearanceControls = true,
                        onUpdateSettings = {},
                    )
                }
            }
        }

        onNodeWithText("Palette Variant").assertDoesNotExist()
        onNodeWithText("Contrast Level").assertDoesNotExist()
        onNodeWithText("Seed Color").assertDoesNotExist()
    }
}
