// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import net.hordeslop.frankentile.core.model.EditorColumnLayout
import net.hordeslop.frankentile.core.model.NavigationLayoutMode
import net.hordeslop.frankentile.core.model.ThemeMode
import net.hordeslop.frankentile.core.model.VisualStyle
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
        val pureActionItems = menus.flatMap { menu ->
            menu.entries
                .filterIsInstance<Win32MenuEntry.Item>()
                .filter { item ->
                    !item.label.startsWith("Layout: ") &&
                    !item.label.startsWith("Columns: ") &&
                    !item.label.endsWith(" Theme") &&
                    !item.label.endsWith(" Style") &&
                    item.label != "Tabbed Editor" &&
                    item.label != "Pin Job Controls" &&
                    item.label != "History Thumbnails" &&
                    item.label != "Keep Screen Awake"
                }
        }
        assertTrue(pureActionItems.isNotEmpty())
        pureActionItems.forEach { item ->
            assertIs<Win32MenuItemRole.Action>(
                value = item.role,
                message = "Menu item '${item.label}' should be Win32MenuItemRole.Action, got ${item.role}",
            )
        }
    }

    @Test
    fun viewMenuQuickTogglesExposeToggleAndRadioRoles() {
        val menus = buildWin32MenuSpecs(
            destinations = sampleDestinations(),
            layoutMode = NavigationLayoutMode.BOTTOM_BAR,
            quickToggles = Win32MenuQuickToggles(
                themeMode = ThemeMode.DARK,
                visualStyle = VisualStyle.CLASSIC_WIN32,
                tabbedEditor = true,
            ),
            onSelectDestinationIndex = {},
            onSelectLayoutMode = {},
            onOpenApiKeyDialog = {},
        )
        val viewMenu = menus.first { model -> model.label == "View" }
        val tabbedItem = viewMenu.entries.filterIsInstance<Win32MenuEntry.Item>().single { it.label == "Tabbed Editor" }
        val darkItem = viewMenu.entries.filterIsInstance<Win32MenuEntry.Item>().single { it.label == "Dark Theme" }

        val toggle = assertIs<Win32MenuItemRole.Toggle>(tabbedItem.role)
        assertTrue(toggle.checked)

        val radio = assertIs<Win32MenuItemRole.Radio>(darkItem.role)
        assertTrue(radio.selected)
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

    @Test
    fun everyMenuItemAppearsInAtMostOneMenuAndPreferencesFiresOnce() {
        var prefsOpens = 0
        val menus = buildWin32MenuSpecs(
            destinations = sampleDestinations(),
            layoutMode = NavigationLayoutMode.ADAPTIVE,
            onSelectDestinationIndex = {},
            onSelectLayoutMode = {},
            onOpenApiKeyDialog = {},
            onOpenPreferencesDialog = { prefsOpens += 1 },
            quickToggles = Win32MenuQuickToggles(onOpenPreferencesDialog = { prefsOpens += 100 }),
        )
        val labels = menus.flatMap { menu ->
            menu.entries.filterIsInstance<Win32MenuEntry.Item>().map { it.label }
        }
        val duplicates = labels.groupingBy { it }.eachCount().filterValues { it > 1 }
        assertTrue(duplicates.isEmpty(), "Expected unique menu items, found duplicates: $duplicates")

        val editMenu = menus.first { it.label == "Edit" }
        val prefsItem = editMenu.entries.filterIsInstance<Win32MenuEntry.Item>().single { it.label == "Preferences…" }
        prefsItem.onClick()
        assertEquals(1, prefsOpens, "Preferences menu item should fire primary callback exactly once")
    }

    @Test
    fun viewMenuColumnEntriesExposeExclusiveRadioSelectionMatchingCurrentLayout() {
        val menus = buildWin32MenuSpecs(
            destinations = sampleDestinations(),
            layoutMode = NavigationLayoutMode.ADAPTIVE,
            quickToggles = Win32MenuQuickToggles(editorColumnLayout = EditorColumnLayout.SINGLE_COLUMN),
            onSelectDestinationIndex = {},
            onSelectLayoutMode = {},
            onOpenApiKeyDialog = {},
        )
        val viewMenu = menus.first { it.label == "View" }
        val columnItems = viewMenu.entries
            .filterIsInstance<Win32MenuEntry.Item>()
            .filter { it.label.startsWith("Columns: ") }
        assertEquals(EditorColumnLayout.entries.size, columnItems.size)
        val selectedLabels = columnItems.mapNotNull { item ->
            val radio = assertIs<Win32MenuItemRole.Radio>(item.role)
            item.label.takeIf { radio.selected }
        }
        assertEquals(listOf("Columns: ${EditorColumnLayout.SINGLE_COLUMN.displayLabel()}"), selectedLabels)
    }

    @Test
    fun viewMenuFullscreenToggleAppearsOnlyWhenSupported() {
        val unsupported = buildWin32MenuSpecs(
            destinations = sampleDestinations(),
            layoutMode = NavigationLayoutMode.ADAPTIVE,
            quickToggles = Win32MenuQuickToggles(fullscreenSupported = false),
            onSelectDestinationIndex = {},
            onSelectLayoutMode = {},
            onOpenApiKeyDialog = {},
        )
        val unsupportedView = unsupported.first { it.label == "View" }
        assertTrue(unsupportedView.entries.filterIsInstance<Win32MenuEntry.Item>().none { it.label == "Fullscreen" })

        var toggled = false
        val supported = buildWin32MenuSpecs(
            destinations = sampleDestinations(),
            layoutMode = NavigationLayoutMode.ADAPTIVE,
            quickToggles = Win32MenuQuickToggles(
                fullscreenSupported = true,
                isFullscreen = true,
                onToggleFullscreen = { toggled = true },
            ),
            onSelectDestinationIndex = {},
            onSelectLayoutMode = {},
            onOpenApiKeyDialog = {},
        )
        val supportedView = supported.first { it.label == "View" }
        val fsItem = supportedView.entries.filterIsInstance<Win32MenuEntry.Item>().single { it.label == "Fullscreen" }
        val role = assertIs<Win32MenuItemRole.Toggle>(fsItem.role)
        assertTrue(role.checked)
        fsItem.onClick()
        assertTrue(toggled)
    }
}
