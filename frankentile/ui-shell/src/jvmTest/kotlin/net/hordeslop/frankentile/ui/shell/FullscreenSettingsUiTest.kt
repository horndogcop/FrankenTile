// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.shell

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.VisualStyle
import net.hordeslop.frankentile.feature.settings.AppearanceAndDefaultsSettingsCard
import net.hordeslop.frankentile.feature.settings.SettingsUiState
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.modernFrankenTileSkin
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class FullscreenSettingsUiTest {

    @Test
    fun fullscreenSwitchIsHiddenWhenPlatformDoesNotSupportFullscreen() = runComposeUiTest {
        val skin = modernFrankenTileSkin(isDark = false)
        val settings = AppSettings(visualStyle = VisualStyle.MODERN)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Column(modifier = Modifier.size(960.dp, 1200.dp).verticalScroll(rememberScrollState())) {
                    AppearanceAndDefaultsSettingsCard(
                        settings = settings,
                        state = SettingsUiState(settings = settings, supportsFullscreen = false),
                        showAppearanceControls = true,
                        onUpdateSettings = {},
                    )
                }
            }
        }
        onNodeWithText("Fullscreen").assertDoesNotExist()
    }

    @Test
    fun fullscreenSwitchAndErrorBannerRenderAndInvokeCallbackWhenSupported() = runComposeUiTest {
        val skin = modernFrankenTileSkin(isDark = false)
        val settings = AppSettings(visualStyle = VisualStyle.MODERN)
        var toggled = false
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Column(modifier = Modifier.size(960.dp, 1200.dp).verticalScroll(rememberScrollState())) {
                    AppearanceAndDefaultsSettingsCard(
                        settings = settings,
                        state = SettingsUiState(
                            settings = settings,
                            supportsFullscreen = true,
                            isFullscreen = false,
                            fullscreenError = "Could not toggle fullscreen: Denied by policy.",
                        ),
                        showAppearanceControls = true,
                        onUpdateSettings = {},
                        onToggleFullscreen = { toggled = true },
                    )
                }
            }
        }
        onNodeWithText("Fullscreen").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(toggled)
        onNodeWithText("Could not toggle fullscreen: Denied by policy.").performScrollTo().assertIsDisplayed()
    }
}
