// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class Win32PropertySheetUiTest {

    @Test
    fun lightPaletteActiveTabIsTwoDpTallerAndMeetsSheetFlush() = runComposeUiTest {
        var selected by mutableIntStateOf(0)
        val skin = win32FrankenTileSkin(isDark = false)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(600.dp, 400.dp)) {
                    FtPropertySheet(
                        selectedIndex = selected,
                        tabs = listOf("General", "Network", "Cache"),
                        onSelectTab = { selected = it },
                        sheetModifier = Modifier.padding(8.dp),
                    ) {
                        Text("Body-$selected")
                    }
                }
            }
        }

        val generalBounds = onNodeWithText("General").getBoundsInRoot()
        val networkBounds = onNodeWithText("Network").getBoundsInRoot()
        val tabBarBounds = onNodeWithTag("win32_property_sheet_tab_bar").getBoundsInRoot()
        val sheetBounds = onNodeWithTag("win32_property_sheet_body").getBoundsInRoot()

        assertTrue(
            abs((generalBounds.height - 24.dp).value) <= 0.5f,
            "Active tab should be 24.dp, got ${generalBounds.height}",
        )
        assertTrue(
            abs((networkBounds.height - 22.dp).value) <= 0.5f,
            "Inactive tab should be 22.dp, got ${networkBounds.height}",
        )
        assertTrue(
            abs((tabBarBounds.bottom - sheetBounds.top).value) <= 0.5f,
            "Tab bar and sheet body must sit flush with zero seam gap (bottom=${tabBarBounds.bottom}, top=${sheetBounds.top})",
        )
        assertTrue(
            abs((tabBarBounds.bottom - generalBounds.bottom).value) <= 0.5f,
            "Active tab must extend flush to sheet top edge (tabBottom=${generalBounds.bottom}, barBottom=${tabBarBounds.bottom})",
        )
        onNodeWithText("General").assertIsSelected()
        onNodeWithText("Body-0").assertIsDisplayed()

        onNodeWithText("Network").performClick()
        onNodeWithText("Network").assertIsSelected()
        onNodeWithText("Body-1").assertIsDisplayed()

        val activeNetwork = onNodeWithText("Network").getBoundsInRoot()
        val inactiveGeneral = onNodeWithText("General").getBoundsInRoot()
        assertTrue(activeNetwork.height > inactiveGeneral.height)
    }

    @Test
    fun darkPaletteActiveTabJoinsSheetFlushAndSwitchesContent() = runComposeUiTest {
        var selected by mutableIntStateOf(1)
        val skin = win32FrankenTileSkin(isDark = true)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(600.dp, 400.dp)) {
                    FtPropertySheet(
                        selectedIndex = selected,
                        tabs = listOf("General", "Network", "Cache"),
                        onSelectTab = { selected = it },
                        sheetModifier = Modifier.padding(8.dp),
                    ) {
                        Text("DarkBody-$selected")
                    }
                }
            }
        }

        val activeBounds = onNodeWithText("Network").getBoundsInRoot()
        val tabBarBounds = onNodeWithTag("win32_property_sheet_tab_bar").getBoundsInRoot()
        val sheetBounds = onNodeWithTag("win32_property_sheet_body").getBoundsInRoot()
        assertTrue(abs((tabBarBounds.bottom - sheetBounds.top).value) <= 0.5f)
        assertTrue(abs((tabBarBounds.bottom - activeBounds.bottom).value) <= 0.5f)
        onNodeWithText("DarkBody-1").assertIsDisplayed()

        onNodeWithText("Cache").performClick()
        onNodeWithText("Cache").assertIsSelected()
        onNodeWithText("DarkBody-2").assertIsDisplayed()
    }

    @Test
    fun nestedPropertySheetsSwitchIndependentlyWithoutUnboundedHeightCrash() = runComposeUiTest {
        var outerTab by mutableIntStateOf(0)
        var innerTab by mutableIntStateOf(0)
        val skin = win32FrankenTileSkin(isDark = false)

        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(640.dp, 480.dp)) {
                    FtPropertySheet(
                        selectedIndex = outerTab,
                        tabs = listOf("Mode", "Tiling"),
                        onSelectTab = { outerTab = it },
                        sheetModifier = Modifier.padding(8.dp),
                    ) {
                        if (outerTab == 0) {
                            FtPropertySheet(
                                selectedIndex = innerTab,
                                tabs = listOf("Basic", "Advanced"),
                                onSelectTab = { innerTab = it },
                                fillHeight = false,
                                sheetModifier = Modifier.padding(8.dp),
                            ) {
                                Text("Inner-$innerTab")
                            }
                        } else {
                            Text("Outer-Tiling")
                        }
                    }
                }
            }
        }

        onNodeWithText("Inner-0").assertIsDisplayed()
        onNodeWithText("Advanced").performClick()
        onNodeWithText("Inner-1").assertIsDisplayed()
        onNodeWithText("Tiling").performClick()
        onNodeWithText("Outer-Tiling").assertIsDisplayed()
    }
}
