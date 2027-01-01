// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.NavigationLayoutMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class Win32StatusBarUiTest {

    @Test
    fun resolveVisiblePanesShowsAllSevenOnWideAndDropsLowestPriorityGracefully() {
        val wide = resolveVisibleWin32StatusPanes(availableWidthDp = 1000f, showResizeGrip = true)
        assertEquals(Win32StatusPane.entries, wide)

        val medium = resolveVisibleWin32StatusPanes(availableWidthDp = 620f, showResizeGrip = true)
        assertTrue(Win32StatusPane.STATUS in medium)
        assertTrue(Win32StatusPane.KUDOS in medium)
        assertFalse(Win32StatusPane.TILE_COUNT in medium)

        val tiny = resolveVisibleWin32StatusPanes(availableWidthDp = 120f, showResizeGrip = false)
        assertEquals(listOf(Win32StatusPane.STATUS), tiny)
    }

    @Test
    fun wideViewportRendersSevenDiscreteSunkenPanesAndAccountPanesOpenApiKeyDialog() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        val status = FrankenTileShellStatus(
            statusText = "Running",
            jobNameText = "sunset.png",
            currentSizeText = "512×512",
            newSizeText = "2048×2048",
            tileCountText = "2/4 tiles",
            userIdText = "Tester#1",
            kudosText = "1234.5 kudos",
        )
        var accountClicks = 0

        setContent {
            CompositionLocalProvider(
                LocalFrankenTileSkin provides skin,
                LocalFrankenTileShellStatus provides status,
            ) {
                Box(modifier = Modifier.size(1024.dp, 640.dp)) {
                    FtNavigationShell(
                        destinations = listOf(FtNavDestination("EDITOR", "Editor", skin.icons.editor)),
                        selectedDestinationIndex = 0,
                        layoutMode = NavigationLayoutMode.ADAPTIVE,
                        previousNonMenuLayoutMode = NavigationLayoutMode.TOP_TABS,
                        accountBadgeText = "Account Badge",
                        onSelectDestinationIndex = {},
                        onSelectLayoutMode = {},
                        onOpenApiKeyDialog = { accountClicks += 1 },
                    ) {
                        Text("Content")
                    }
                }
            }
        }

        Win32StatusPane.entries.forEach { pane ->
            onNodeWithTag(pane.testTag).assertIsDisplayed()
        }
        onNodeWithText("Running").assertIsDisplayed()
        onNodeWithText("sunset.png").assertIsDisplayed()
        onNodeWithText("512×512").assertIsDisplayed()
        onNodeWithText("2048×2048").assertIsDisplayed()
        onNodeWithText("2/4 tiles").assertIsDisplayed()
        onNodeWithText("Tester#1").assertIsDisplayed()
        onNodeWithText("1234.5 kudos").assertIsDisplayed()

        onNodeWithTag(Win32StatusPane.USER_ID.testTag).performClick()
        onNodeWithTag(Win32StatusPane.KUDOS.testTag).performClick()
        assertEquals(2, accountClicks)
    }
}
