// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import net.hordeslop.frankentile.core.model.NavigationLayoutMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class Win32MenuModelTest {

    private fun sampleDestinations(): List<FtNavDestination> = listOf(
        FtNavDestination("EDITOR", "Editor Workspace", DefaultFrankenTileIcons.editor),
        FtNavDestination("HISTORY", "Job History", DefaultFrankenTileIcons.history),
        FtNavDestination("SETTINGS", "Settings", DefaultFrankenTileIcons.settings),
    )

    @Test
    fun navigationAndActionEntriesNeverCarryCheckableOrRadioRoles() {
        val menus = buildWin32MenuSpecs(
            destinations = sampleDestinations(),
            layoutMode = NavigationLayoutMode.TOP_TABS,
            onSelectDestinationIndex = {},
            onSelectLayoutMode = {},
            onOpenApiKeyDialog = {},
        )
        val nonLayoutItems = menus.flatMap { menu ->
            menu.entries
                .filterIsInstance<Win32MenuEntry.Item>()
                .filterNot { it.label.startsWith("Layout: ") }
        }
        assertTrue(nonLayoutItems.isNotEmpty())
        nonLayoutItems.forEach { item ->
            assertIs<Win32MenuItemRole.Action>(
                value = item.role,
                message = "Menu item '${item.label}' should be Win32MenuItemRole.Action, got ${item.role}",
            )
        }
    }

    @Test
    fun viewMenuLayoutEntriesExposeExclusiveRadioSelectionMatchingCurrentMode() {
        val menus = buildWin32MenuSpecs(
            destinations = sampleDestinations(),
            layoutMode = NavigationLayoutMode.BOTTOM_BAR,
            onSelectDestinationIndex = {},
            onSelectLayoutMode = {},
            onOpenApiKeyDialog = {},
        )
        val viewMenu = menus.first { it.label == "View" }
        val layoutItems = viewMenu.entries
            .filterIsInstance<Win32MenuEntry.Item>()
            .filter { it.label.startsWith("Layout: ") }

        assertEquals(NavigationLayoutMode.entries.size, layoutItems.size)
        val selectedLabels = layoutItems.mapNotNull { item ->
            val radio = assertIs<Win32MenuItemRole.Radio>(item.role)
            item.label.takeIf { radio.selected }
        }
        assertEquals(listOf("Layout: ${NavigationLayoutMode.BOTTOM_BAR.displayLabel()}"), selectedLabels)
    }

    @Test
    fun helpMenuAboutInvokesDedicatedAboutCallbackWithoutChangingDestination() {
        var selectedDestination: Int? = null
        var aboutOpened = false
        val menus = buildWin32MenuSpecs(
            destinations = sampleDestinations(),
            layoutMode = NavigationLayoutMode.ADAPTIVE,
            onSelectDestinationIndex = { selectedDestination = it },
            onSelectLayoutMode = {},
            onOpenApiKeyDialog = {},
            onOpenAboutDialog = { aboutOpened = true },
        )
        val helpMenu = menus.first { it.label == "Help" }
        val aboutItem = helpMenu.entries
            .filterIsInstance<Win32MenuEntry.Item>()
            .single { it.label == "About FrankenTile…" }

        aboutItem.onClick()

        assertTrue(aboutOpened)
        assertEquals(null, selectedDestination)
    }
}
