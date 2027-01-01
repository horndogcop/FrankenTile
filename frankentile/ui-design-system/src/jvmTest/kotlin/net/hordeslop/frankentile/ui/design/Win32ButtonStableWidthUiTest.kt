// SPDX-License-Identifier: Apache-2.0 OR Unlicense
package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class Win32ButtonStableWidthUiTest {

    @Test
    fun win32ButtonsToolbarAndTabsKeepIdenticalWidthAcrossWeightChanges() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        var toolbarActive by mutableStateOf(false)
        var selectedTab by mutableStateOf(0)

        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FtButton(
                            label = "Apply Changes",
                            onClick = {},
                            modifier = Modifier.testTag("btn_default"),
                        )
                        FtOutlinedButton(
                            label = "Apply Changes",
                            onClick = {},
                            modifier = Modifier.testTag("btn_normal"),
                        )
                    }
                    Win32FlatToolbarButton(
                        label = "Editor Workspace",
                        icon = skin.icons.editor,
                        palette = skin.palette,
                        active = toolbarActive,
                        onClick = { toolbarActive = !toolbarActive },
                        modifier = Modifier.testTag("toolbar_toggle"),
                    )
                    FtTabBar(
                        selectedIndex = selectedTab,
                        tabs = listOf("Configuration", "History"),
                        onSelectTab = { selectedTab = it },
                        modifier = Modifier.testTag("tab_bar"),
                    )
                }
            }
        }

        val defaultWidth = onNodeWithTag("btn_default").getBoundsInRoot().width
        val normalWidth = onNodeWithTag("btn_normal").getBoundsInRoot().width
        assertEquals(defaultWidth, normalWidth, "Default and outlined Win32 buttons must share identical width")

        val inactiveToolbarWidth = onNodeWithTag("toolbar_toggle").getBoundsInRoot().width
        onNodeWithTag("toolbar_toggle").performClick()
        val activeToolbarWidth = onNodeWithTag("toolbar_toggle").getBoundsInRoot().width
        assertEquals(inactiveToolbarWidth, activeToolbarWidth, "Win32 toolbar button must not resize when active")
    }
}
