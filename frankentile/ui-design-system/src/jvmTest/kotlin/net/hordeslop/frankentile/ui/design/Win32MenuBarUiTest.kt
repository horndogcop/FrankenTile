// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import net.hordeslop.frankentile.core.model.NavigationLayoutMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class Win32MenuBarUiTest {

    private fun sampleDestinations(): List<FtNavDestination> = listOf(
        FtNavDestination("EDITOR", "Editor Workspace", DefaultFrankenTileIcons.editor),
        FtNavDestination("HISTORY", "Job History", DefaultFrankenTileIcons.history),
        FtNavDestination("SETTINGS", "Settings", DefaultFrankenTileIcons.settings),
    )

    @Test
    fun win32FileMenuPopupStaysWithinIntrinsicBoundsOnWideWindowAndHasNoNavCheckmarks() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(width = 1000.dp, height = 600.dp)) {
                    Win32MenuBar(
                        destinations = sampleDestinations(),
                        layoutMode = NavigationLayoutMode.ADAPTIVE,
                        skin = skin,
                        onSelectDestinationIndex = {},
                        onSelectLayoutMode = {},
                        onOpenApiKeyDialog = {},
                    )
                }
            }
        }

        onNodeWithText("File").performClick()

        val popupBounds = onNodeWithTag("win32_menu_popup_File").getBoundsInRoot()
        assertTrue(
            popupBounds.width >= 180.dp && popupBounds.width <= 320.dp,
            "Expected File menu popup width in 180..320.dp, got ${popupBounds.width}",
        )
        onNodeWithTag("win32_menu_check_Editor Workspace", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag("win32_menu_check_Job History", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithText("Editor Workspace").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
    }

    @Test
    fun win32ViewMenuShowsRadioForActiveLayoutAndNoCheckmarksOnNavigationItems() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = true)
        var selectedLayout = NavigationLayoutMode.ADAPTIVE
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(width = 1000.dp, height = 600.dp)) {
                    Win32MenuBar(
                        destinations = sampleDestinations(),
                        layoutMode = selectedLayout,
                        skin = skin,
                        onSelectDestinationIndex = {},
                        onSelectLayoutMode = { selectedLayout = it },
                        onOpenApiKeyDialog = {},
                    )
                }
            }
        }

        onNodeWithText("View").performClick()

        val popupBounds = onNodeWithTag("win32_menu_popup_View").getBoundsInRoot()
        assertTrue(
            popupBounds.width >= 180.dp && popupBounds.width <= 320.dp,
            "Expected View menu popup width in 180..320.dp, got ${popupBounds.width}",
        )
        onNodeWithTag("win32_menu_check_Editor Workspace", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag("win32_menu_check_Job History", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag("win32_menu_check_Settings", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag("win32_menu_radio_Layout: Adaptive", useUnmergedTree = true).assertExists()
        onNodeWithText("Layout: Adaptive").assertIsSelected()
        onNodeWithText("Layout: Top Tabs").assertIsNotSelected()

        onNodeWithText("Layout: Top Tabs").performClick()
        assertEquals(NavigationLayoutMode.TOP_TABS, selectedLayout)
    }

    @Test
    fun win32MenuItemRowRendersDistinctActionToggleAndRadioRoles() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Column {
                    Win32MenuItemRow(
                        item = Win32MenuEntry.Item("Run Action", Win32MenuItemRole.Action),
                        reserveIndicatorGutter = true,
                        palette = skin.palette,
                        skin = skin,
                        onTrigger = {},
                    )
                    Win32MenuItemRow(
                        item = Win32MenuEntry.Item("Enabled Toggle", Win32MenuItemRole.Toggle(checked = true)),
                        reserveIndicatorGutter = true,
                        palette = skin.palette,
                        skin = skin,
                        onTrigger = {},
                    )
                    Win32MenuItemRow(
                        item = Win32MenuEntry.Item("Disabled Toggle", Win32MenuItemRole.Toggle(checked = false)),
                        reserveIndicatorGutter = true,
                        palette = skin.palette,
                        skin = skin,
                        onTrigger = {},
                    )
                    Win32MenuItemRow(
                        item = Win32MenuEntry.Item("Selected Radio", Win32MenuItemRole.Radio(selected = true)),
                        reserveIndicatorGutter = true,
                        palette = skin.palette,
                        skin = skin,
                        onTrigger = {},
                    )
                }
            }
        }

        onNodeWithTag("win32_menu_check_Run Action", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag("win32_menu_radio_Run Action", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithText("Enabled Toggle").assertIsOn()
        onNodeWithTag("win32_menu_check_Enabled Toggle", useUnmergedTree = true).assertExists()
        onNodeWithText("Disabled Toggle").assertIsOff()
        onNodeWithTag("win32_menu_check_Disabled Toggle", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithText("Selected Radio").assertIsSelected()
        onNodeWithTag("win32_menu_radio_Selected Radio", useUnmergedTree = true).assertExists()
    }

    @Test
    fun win32HelpMenuAboutOpensAboutCallback() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        var aboutOpened = 0
        var destinationChanged = 0
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(width = 1000.dp, height = 600.dp)) {
                    Win32MenuBar(
                        destinations = sampleDestinations(),
                        layoutMode = NavigationLayoutMode.ADAPTIVE,
                        skin = skin,
                        onSelectDestinationIndex = { destinationChanged += 1 },
                        onSelectLayoutMode = {},
                        onOpenApiKeyDialog = {},
                        onOpenAboutDialog = { aboutOpened += 1 },
                    )
                }
            }
        }

        onNodeWithText("Help").performClick()
        onNodeWithText("About FrankenTile…").performClick()

        assertEquals(1, aboutOpened)
        assertEquals(0, destinationChanged)
    }
}
