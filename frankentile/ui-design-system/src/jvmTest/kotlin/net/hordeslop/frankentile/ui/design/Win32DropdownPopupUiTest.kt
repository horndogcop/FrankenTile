// SPDX-License-Identifier: Apache-2.0 OR Unlicense
package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

@OptIn(ExperimentalTestApi::class)
class Win32DropdownPopupUiTest {

    @Test
    fun win32DropdownPopupUsesWindowBackgroundInLightAndDarkModes() {
        assertEquals(Win32LightPalette.windowBackground, win32DropdownPopupBackground(Win32LightPalette))
        assertNotEquals(Win32LightPalette.surface, win32DropdownPopupBackground(Win32LightPalette))
        assertEquals(Win32DarkPalette.windowBackground, win32DropdownPopupBackground(Win32DarkPalette))
        assertNotEquals(Win32DarkPalette.surface, win32DropdownPopupBackground(Win32DarkPalette))
    }

    @Test
    fun dropdownSelectorOpensPopupAndUpdatesSelection() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        var selected by mutableStateOf("RealESRGAN_x4plus")

        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.width(360.dp)) {
                    FtDropdownSelector(
                        label = "Alchemist Upscaler",
                        options = listOf("RealESRGAN_x4plus", "NMKD_Siax", "4x_AnimeSharp"),
                        selected = selected,
                        optionLabel = { it },
                        onSelect = { selected = it },
                    )
                }
            }
        }

        val trigger = onNodeWithContentDescription("Alchemist Upscaler, current: RealESRGAN_x4plus")
        trigger.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList))
        trigger.performClick()

        onNodeWithText("NMKD_Siax").assertIsDisplayed().performClick()
        assertEquals("NMKD_Siax", selected)
        onNodeWithContentDescription("Alchemist Upscaler, current: NMKD_Siax").assertIsDisplayed()
    }
}
