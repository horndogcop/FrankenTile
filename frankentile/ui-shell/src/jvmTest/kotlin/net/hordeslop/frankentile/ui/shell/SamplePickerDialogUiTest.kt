// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.imaging.BenchmarkSamplePreset
import net.hordeslop.frankentile.feature.editor.EditorScreen
import net.hordeslop.frankentile.feature.editor.EditorUiState
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.modernFrankenTileSkin
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SamplePickerDialogUiTest {

    @Test
    fun emptyStateSampleButtonOpensPickerAndDispatchesSelectedPreset() = runComposeUiTest {
        val skin = modernFrankenTileSkin(isDark = false)
        var picked: BenchmarkSamplePreset? = null
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(960.dp, 960.dp)) {
                    EditorScreen(
                        state = EditorUiState(activeJob = null),
                        onPickImage = {},
                        onLoadSyntheticSample = {},
                        onLoadBenchmarkSample = { picked = it },
                        onUpdateJobConfig = { _, _ -> },
                        onStartUpscale = {},
                        onPause = {},
                        onResume = {},
                        onCancel = {},
                        onReStitchOffline = {},
                        onTestTile = { _, _ -> },
                        onRetryTile = { _, _ -> },
                        onEstimateCost = { _, _ -> },
                        onFetchModels = {},
                        onExportOutput = {},
                    )
                }
            }
        }

        onNodeWithText("Load Synthetic Sample").performClick()
        onNodeWithText("Load Local Benchmark Sample").assertIsDisplayed()
        onNodeWithText("Pixel Art Sprite (128×128)").assertIsDisplayed()
        onNodeWithText("Diagonal Lines & Micro-Text (640×480)").assertIsDisplayed()
        onAllNodesWithText("Load")[0].performClick()
        assertEquals(BenchmarkSamplePreset.PIXEL_SPRITE, picked)
    }
}
