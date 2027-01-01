// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class Win32TahomaFontPropagationUiTest {

    @Test
    fun win32TypographyAssignsFontFamilyToEveryMaterialSlot() {
        val sentinel = FontFamily.Serif
        val typo = win32Typography(fontFamily = sentinel)
        val slots = listOf(
            typo.displayLarge,
            typo.displayMedium,
            typo.displaySmall,
            typo.headlineLarge,
            typo.headlineMedium,
            typo.headlineSmall,
            typo.titleLarge,
            typo.titleMedium,
            typo.titleSmall,
            typo.bodyLarge,
            typo.bodyMedium,
            typo.bodySmall,
            typo.labelLarge,
            typo.labelMedium,
            typo.labelSmall,
        )
        assertTrue(slots.all { it.fontFamily == sentinel })
    }

    @Test
    fun win32ControlsAndBasicTextFieldsPropagateSkinFontFamilyWithoutMaterialTheme() = runComposeUiTest {
        val sentinel = FontFamily.Serif
        val skin = win32FrankenTileSkin(isDark = false).copy(
            typography = win32Typography(fontFamily = sentinel),
        )

        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Column {
                    Win32TitleBar(
                        title = "TitleBar Sample",
                        active = true,
                        palette = skin.palette,
                        leadingIcon = null,
                    )
                    FtButton(label = "ActionBtn", onClick = {})
                    FtLabeledField(
                        label = "InputLabel",
                        value = "EditableText",
                        onValueChange = {},
                    )
                    FtSliderNumericField(
                        label = "TileSize",
                        valueText = "512",
                        onValueTextChange = {},
                        sliderValue = 512f,
                        sliderRange = 256f..1024f,
                        onSliderValueChange = {},
                        unitLabel = "px",
                    )
                    FtTabBar(
                        selectedIndex = 0,
                        tabs = listOf("FirstTab", "SecondTab"),
                        onSelectTab = {},
                    )
                }
            }
        }

        fun assertNodeUsesSentinelFont(nodeText: String) {
            val layouts = mutableListOf<TextLayoutResult>()
            val action = onNodeWithText(nodeText)
                .fetchSemanticsNode()
                .config
                .getOrNull(SemanticsActions.GetTextLayoutResult)
            assertTrue(action != null && action.action?.invoke(layouts) == true, "Missing text layout for $nodeText")
            assertEquals(sentinel, layouts.first().layoutInput.style.fontFamily, "Bypassed fontFamily on $nodeText")
        }

        assertNodeUsesSentinelFont("TitleBar Sample")
        assertNodeUsesSentinelFont("ActionBtn")
        assertNodeUsesSentinelFont("InputLabel")
        assertNodeUsesSentinelFont("EditableText")
        assertNodeUsesSentinelFont("FirstTab")
        assertNodeUsesSentinelFont("TileSize")

        val sliderLayouts = mutableListOf<TextLayoutResult>()
        val sliderAction = onNodeWithContentDescription("TileSize manual input")
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsActions.GetTextLayoutResult)
        assertTrue(sliderAction != null && sliderAction.action?.invoke(sliderLayouts) == true)
        assertEquals(sentinel, sliderLayouts.first().layoutInput.style.fontFamily, "Bypassed fontFamily on slider BasicTextField")
    }
}
