// SPDX-License-Identifier: Apache-2.0 OR Unlicense
package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class Win32CheckboxLayoutUiTest {

    @Test
    fun win32SwitchRowIsCompactAndFullRowToggleableWithCheckboxRole() = runComposeUiTest {
        val win32Skin = win32FrankenTileSkin(isDark = false)
        var checked by mutableStateOf(false)

        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides win32Skin) {
                Box(modifier = Modifier.width(420.dp)) {
                    Column {
                        FtSwitchRow(
                            label = "GFPGAN",
                            checked = checked,
                            onCheckedChange = { checked = it },
                            modifier = Modifier.testTag("win32_checkbox_row"),
                        )
                    }
                }
            }
        }

        val rowNode = onNodeWithTag("win32_checkbox_row")
        rowNode
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
            .assertIsOff()
        val bounds = rowNode.getBoundsInRoot()
        assertTrue(bounds.height < 30.dp, "Expected compact Win32 checkbox row height < 30dp, got ${bounds.height}")

        rowNode.performClick()
        rowNode.assertIsOn()
        assertTrue(checked)
    }

    @Test
    fun modernSwitchRowPreservesTouchHitTargetHeight() = runComposeUiTest {
        val modernSkin = modernFrankenTileSkin(isDark = false)

        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides modernSkin) {
                Box(modifier = Modifier.width(420.dp)) {
                    FtSwitchRow(
                        label = "GFPGAN",
                        checked = true,
                        onCheckedChange = {},
                        modifier = Modifier.testTag("modern_switch_row"),
                    )
                }
            }
        }

        val bounds = onNodeWithTag("modern_switch_row").getBoundsInRoot()
        assertTrue(bounds.height >= 48.dp, "Expected Modern touchMinHitTarget >= 48dp, got ${bounds.height}")
    }
}
