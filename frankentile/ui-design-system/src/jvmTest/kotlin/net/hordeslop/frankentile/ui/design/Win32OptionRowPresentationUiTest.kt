// SPDX-License-Identifier: Apache-2.0 OR Unlicense
package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class Win32OptionRowPresentationUiTest {

    @Test
    fun shrinkingPresetOptionCountKeepsTogglePushbuttonPresentationInsteadOfFlippingToRadio() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        var presets by mutableStateOf(listOf(256, 512, 768, 1024, 1280, 1536))
        var selected by mutableStateOf(512)

        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Column {
                    FtSliderNumericField(
                        label = "Max Tile Size (px)",
                        valueText = "480",
                        onValueTextChange = {},
                        sliderValue = selected.toFloat(),
                        sliderRange = 256f..1536f,
                        onSliderValueChange = {},
                        quickPresets = presets,
                        selectedPreset = selected,
                        onSelectPreset = { selected = it },
                    )
                    FtOptionRow(
                        label = "Pipeline",
                        options = listOf("Alchemist", "Img2Img"),
                        selected = "Alchemist",
                        optionLabel = { it },
                        onSelect = {},
                        presentation = OptionPresentation.RADIO,
                    )
                }
            }
        }

        val initialGap = onNodeWithText("512").getBoundsInRoot().left - onNodeWithText("256").getBoundsInRoot().right
        assertTrue(abs(initialGap.value - 4f) <= 1.5f, "Expected 4dp pushbutton gap with 6 presets, got $initialGap")

        runOnUiThread {
            presets = listOf(256, 512, 768)
        }
        waitForIdle()

        val shrunkGap = onNodeWithText("512").getBoundsInRoot().left - onNodeWithText("256").getBoundsInRoot().right
        assertTrue(abs(shrunkGap.value - 4f) <= 1.5f, "Expected 4dp pushbutton gap after shrinking to 3 presets, got $shrunkGap")

        val radioGap = onNodeWithText("Img2Img").getBoundsInRoot().left - onNodeWithText("Alchemist").getBoundsInRoot().right
        assertTrue(abs(radioGap.value - 10f) <= 1.5f, "Expected 10dp radio well gap for RADIO presentation, got $radioGap")
    }
}
