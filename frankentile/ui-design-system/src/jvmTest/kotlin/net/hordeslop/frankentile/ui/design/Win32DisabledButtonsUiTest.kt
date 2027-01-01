// SPDX-License-Identifier: Apache-2.0 OR Unlicense
package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class Win32DisabledButtonsUiTest {

    @Test
    fun disabledWin32ButtonsExposeDisabledSemanticsAndIgnoreClicks() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        var clicks = 0

        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Column {
                    FtButton(label = "Primary Disabled", onClick = { clicks++ }, enabled = false)
                    FtOutlinedButton(label = "Outlined Disabled", onClick = { clicks++ }, enabled = false)
                    FtTextButton(label = "Text Disabled", onClick = { clicks++ }, enabled = false)
                    FtIconButton(
                        icon = skin.icons.refresh,
                        contentDescription = "Refresh Disabled",
                        onClick = { clicks++ },
                        enabled = false,
                    )
                }
            }
        }

        onNodeWithText("Primary Disabled").assertIsNotEnabled().performClick()
        onNodeWithText("Outlined Disabled").assertIsNotEnabled().performClick()
        onNodeWithText("Text Disabled").assertIsNotEnabled().performClick()
        onNodeWithContentDescription("Refresh Disabled").assertIsNotEnabled().performClick()
        assertEquals(0, clicks)
    }
}
