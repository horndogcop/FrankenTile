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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.NavigationLayoutMode
import net.hordeslop.frankentile.core.model.VisualStyle
import net.hordeslop.frankentile.feature.settings.PreferencesDialog
import net.hordeslop.frankentile.feature.settings.SettingsUiState
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.LocalWin32MenuQuickToggles
import net.hordeslop.frankentile.ui.design.Win32MenuQuickToggles
import net.hordeslop.frankentile.ui.design.win32FrankenTileSkin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class Win32MenuWiringUiTest {

    @Test
    fun editPreferencesMenuAndToolbarOpenDialogAndViewMenuSwitchesToModernStyle() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        var settings by mutableStateOf(AppSettings(visualStyle = VisualStyle.CLASSIC_WIN32))
        var showPrefs by mutableStateOf(false)

        setContent {
            val quickToggles = Win32MenuQuickToggles(
                themeMode = settings.themeMode,
                visualStyle = settings.visualStyle,
                tabbedEditor = settings.editorTabbedLayout,
                onSelectVisualStyle = { style -> settings = settings.copy(visualStyle = style) },
                onToggleTabbedEditor = { enabled -> settings = settings.copy(editorTabbedLayout = enabled) },
                onOpenPreferencesDialog = { showPrefs = true },
            )
            CompositionLocalProvider(
                LocalFrankenTileSkin provides skin,
                LocalWin32MenuQuickToggles provides quickToggles,
            ) {
                Box(modifier = Modifier.size(width = 1024.dp, height = 720.dp)) {
                    FrankenTileNavigationShell(
                        destination = FrankenTileDestination.EDITOR,
                        layoutMode = NavigationLayoutMode.ADAPTIVE,
                        previousNonMenuLayoutMode = NavigationLayoutMode.TOP_TABS,
                        hasStoredApiKey = false,
                        verifiedQuota = null,
                        isVerifyingApiKey = false,
                        onSelectDestination = {},
                        onSelectLayoutMode = {},
                        onOpenApiKeyDialog = {},
                        onOpenPreferencesDialog = { showPrefs = true },
                    ) {
                        Text("Workspace")
                    }
                    if (showPrefs) {
                        PreferencesDialog(
                            state = SettingsUiState(settings = settings),
                            onValidateAndSaveApiKey = {},
                            onSaveApiKey = {},
                            onClearApiKey = {},
                            onSaveBaseUrl = {},
                            onUpdateSettings = { transform -> settings = transform(settings) },
                            onRefreshCacheSize = {},
                            onPurgeUnusedCache = {},
                            onClearAllCache = {},
                            onDismiss = { showPrefs = false },
                        )
                    }
                }
            }
        }

        // Toolbar Prefs button opens PreferencesDialog
        onNodeWithText("Prefs").performClick()
        onNodeWithTag("win32_preferences_dialog").assertIsDisplayed()
        onNodeWithText("OK").performClick()

        // Edit -> Preferences… opens PreferencesDialog
        onNodeWithText("Edit").performClick()
        onNodeWithText("Preferences…").performClick()
        onNodeWithTag("win32_preferences_dialog").assertIsDisplayed()
        onNodeWithText("OK").performClick()

        // View -> Modern Style leaves Win32 mode
        onNodeWithText("View").performClick()
        onNodeWithText("Modern Style").performClick()
        assertEquals(VisualStyle.MODERN, settings.visualStyle)

        // View -> Tabbed Editor toggles setting
        onNodeWithText("View").performClick()
        onNodeWithText("Tabbed Editor").performClick()
        assertTrue(settings.editorTabbedLayout)
    }
}
