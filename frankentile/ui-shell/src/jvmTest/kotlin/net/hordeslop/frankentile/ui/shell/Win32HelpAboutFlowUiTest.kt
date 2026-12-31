// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.FrankenTileBuildInfo
import net.hordeslop.frankentile.core.model.NavigationLayoutMode
import net.hordeslop.frankentile.core.model.VisualStyle
import net.hordeslop.frankentile.feature.settings.SettingsScreen
import net.hordeslop.frankentile.feature.settings.SettingsUiState
import net.hordeslop.frankentile.ui.design.AboutFrankenTileDialog
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.modernFrankenTileSkin
import net.hordeslop.frankentile.ui.design.win32FrankenTileSkin
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class Win32HelpAboutFlowUiTest {

    @Test
    fun win32HelpMenuOpensAboutModalWithoutLeavingActiveDestination() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        var currentDestination by mutableStateOf(FrankenTileDestination.EDITOR)

        setContent {
            var showAbout by remember { mutableStateOf(false) }
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(width = 1024.dp, height = 720.dp)) {
                    FrankenTileNavigationShell(
                        destination = currentDestination,
                        layoutMode = NavigationLayoutMode.ADAPTIVE,
                        previousNonMenuLayoutMode = NavigationLayoutMode.TOP_TABS,
                        hasStoredApiKey = false,
                        verifiedQuota = null,
                        isVerifyingApiKey = false,
                        onSelectDestination = { currentDestination = it },
                        onSelectLayoutMode = {},
                        onOpenApiKeyDialog = {},
                        onOpenAboutDialog = { showAbout = true },
                    ) {
                        Text("Workspace: ${currentDestination.name}")
                    }
                    if (showAbout) {
                        AboutFrankenTileDialog(onDismiss = { showAbout = false })
                    }
                }
            }
        }

        onNodeWithText("Help").performClick()
        onNodeWithText("About FrankenTile…").performClick()

        onNodeWithText("About FrankenTile").assertIsDisplayed()
        onNodeWithText(FrankenTileBuildInfo.APP_VERSION).assertExists()
        onNodeWithText(AppSettings.DEFAULT_CLIENT_AGENT).assertExists()
        assertEquals(FrankenTileDestination.EDITOR, currentDestination)

        onNodeWithText("OK").performClick()
        onNodeWithText("Workspace: EDITOR").assertIsDisplayed()
    }

    @Test
    fun win32SettingsPropertySheetUsesDedicatedApiKeyTab() = runComposeUiTest {
        val win32Skin = win32FrankenTileSkin(isDark = false)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides win32Skin) {
                SettingsScreen(
                    state = SettingsUiState(
                        settings = AppSettings(visualStyle = VisualStyle.CLASSIC_WIN32),
                    ),
                    onValidateAndSaveApiKey = {},
                    onSaveApiKey = {},
                    onClearApiKey = {},
                    onSaveBaseUrl = {},
                    onUpdateSettings = {},
                    onRefreshCacheSize = {},
                    onPurgeUnusedCache = {},
                    onClearAllCache = {},
                )
            }
        }

        onNodeWithText("API Key").performScrollTo().performClick()
        onNodeWithText("AI Horde API Key").assertIsDisplayed()
    }

    @Test
    fun modernSettingsScreenRetainsAboutSectionWithVersionAndLicenses() = runComposeUiTest {
        val modernSkin = modernFrankenTileSkin(isDark = true)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides modernSkin) {
                SettingsScreen(
                    state = SettingsUiState(
                        settings = AppSettings(visualStyle = VisualStyle.MODERN),
                    ),
                    onValidateAndSaveApiKey = {},
                    onSaveApiKey = {},
                    onClearApiKey = {},
                    onSaveBaseUrl = {},
                    onUpdateSettings = {},
                    onRefreshCacheSize = {},
                    onPurgeUnusedCache = {},
                    onClearAllCache = {},
                )
            }
        }

        onNodeWithText("About FrankenTile").performScrollTo().assertIsDisplayed()
        onNodeWithText(FrankenTileBuildInfo.APP_VERSION).performScrollTo().assertIsDisplayed()
        onNodeWithText("Third-Party Licenses…").performScrollTo().performClick()
        onNodeWithText("Third-Party Licenses").assertIsDisplayed()
    }
}
