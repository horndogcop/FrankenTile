// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.TileConfig
import net.hordeslop.frankentile.core.model.TilePlan
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.feature.editor.EditorScreen
import net.hordeslop.frankentile.feature.editor.EditorUiState
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.modernFrankenTileSkin
import net.hordeslop.frankentile.ui.design.win32FrankenTileSkin
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class StepsCfgAlignmentUiTest {

    private fun sampleImg2ImgJob(): JobRecord = JobRecord(
        id = JobId("steps-cfg-align-job"),
        title = "Steps Cfg Align Job",
        status = JobStatus.IDLE,
        mode = UpscaleModeConfig.Img2Img(steps = 25, cfgScale = 7.5f),
        plan = TilePlan(
            sourceWidth = 512,
            sourceHeight = 512,
            outputWidth = 1024,
            outputHeight = 1024,
            cols = 1,
            rows = 1,
            config = TileConfig(),
            tiles = emptyList(),
        ),
        sourceBlobKey = "",
        createdAtEpochMs = 1L,
        updatedAtEpochMs = 1L,
    )

    private fun assertAlignedSameSize(
        skinName: String,
        stepsLabelBounds: Rect,
        cfgLabelBounds: Rect,
        stepsInputBounds: Rect,
        cfgInputBounds: Rect,
    ) {
        assertTrue(
            abs(stepsLabelBounds.top - cfgLabelBounds.top) <= 1.5f,
            "$skinName: expected Steps label top (${stepsLabelBounds.top}) to match CFG Scale label top (${cfgLabelBounds.top})",
        )
        assertTrue(
            abs(stepsLabelBounds.height - cfgLabelBounds.height) <= 1.5f,
            "$skinName: expected Steps label height (${stepsLabelBounds.height}) to match CFG Scale label height (${cfgLabelBounds.height})",
        )
        assertTrue(
            abs(stepsInputBounds.top - cfgInputBounds.top) <= 1.5f,
            "$skinName: expected Steps input top (${stepsInputBounds.top}) to match CFG Scale input top (${cfgInputBounds.top})",
        )
        assertTrue(
            abs(stepsInputBounds.bottom - cfgInputBounds.bottom) <= 1.5f,
            "$skinName: expected Steps input bottom (${stepsInputBounds.bottom}) to match CFG Scale input bottom (${cfgInputBounds.bottom})",
        )
        assertTrue(
            abs(stepsInputBounds.height - cfgInputBounds.height) <= 1.5f,
            "$skinName: expected Steps input height (${stepsInputBounds.height}) to match CFG Scale input height (${cfgInputBounds.height})",
        )
        assertTrue(
            abs(stepsInputBounds.width - cfgInputBounds.width) <= 1.5f,
            "$skinName: expected Steps input width (${stepsInputBounds.width}) to match CFG Scale input width (${cfgInputBounds.width})",
        )
    }

    @Test
    fun modernStepsAndCfgScaleFieldsAlignAndMatchSizeAndUpdateValue() = runComposeUiTest {
        val skin = modernFrankenTileSkin(isDark = false)
        var latestCfg = 7.5f
        setContent {
            var job by remember { mutableStateOf(sampleImg2ImgJob()) }
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(960.dp, 960.dp)) {
                    EditorScreen(
                        state = EditorUiState(activeJob = job),
                        onPickImage = {},
                        onLoadSyntheticSample = {},
                        onUpdateJobConfig = { mode, cfg ->
                            job = job.copy(mode = mode, plan = job.plan.copy(config = cfg))
                            (mode as? UpscaleModeConfig.Img2Img)?.let { latestCfg = it.cfgScale }
                        },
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

        val stepsLabel = onNodeWithText("Steps").performScrollTo().assertIsDisplayed()
        val cfgLabel = onNodeWithText("CFG Scale").performScrollTo().assertIsDisplayed()
        val stepsInput = onNodeWithContentDescription("Steps manual input").performScrollTo().assertIsDisplayed()
        val cfgInput = onNodeWithContentDescription("CFG Scale").performScrollTo().assertIsDisplayed()

        assertAlignedSameSize(
            skinName = "Modern",
            stepsLabelBounds = stepsLabel.fetchSemanticsNode().boundsInRoot,
            cfgLabelBounds = cfgLabel.fetchSemanticsNode().boundsInRoot,
            stepsInputBounds = stepsInput.fetchSemanticsNode().boundsInRoot,
            cfgInputBounds = cfgInput.fetchSemanticsNode().boundsInRoot,
        )

        cfgInput.performTextReplacement("9.5")
        waitForIdle()
        assertEquals(9.5f, latestCfg)
    }

    @Test
    fun classicWin32StepsAndCfgScaleFieldsAlignAndMatchSizeAndUpdateValue() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        var latestCfg = 7.5f
        setContent {
            var job by remember { mutableStateOf(sampleImg2ImgJob()) }
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(960.dp, 960.dp)) {
                    EditorScreen(
                        state = EditorUiState(activeJob = job),
                        onPickImage = {},
                        onLoadSyntheticSample = {},
                        onUpdateJobConfig = { mode, cfg ->
                            job = job.copy(mode = mode, plan = job.plan.copy(config = cfg))
                            (mode as? UpscaleModeConfig.Img2Img)?.let { latestCfg = it.cfgScale }
                        },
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

        onNodeWithText("Upscale Mode").performClick()
        val stepsLabel = onNodeWithText("Steps").performScrollTo().assertIsDisplayed()
        val cfgLabel = onNodeWithText("CFG Scale").performScrollTo().assertIsDisplayed()
        val stepsInput = onNodeWithContentDescription("Steps manual input").performScrollTo().assertIsDisplayed()
        val cfgInput = onNodeWithContentDescription("CFG Scale").performScrollTo().assertIsDisplayed()

        assertAlignedSameSize(
            skinName = "ClassicWin32",
            stepsLabelBounds = stepsLabel.fetchSemanticsNode().boundsInRoot,
            cfgLabelBounds = cfgLabel.fetchSemanticsNode().boundsInRoot,
            stepsInputBounds = stepsInput.fetchSemanticsNode().boundsInRoot,
            cfgInputBounds = cfgInput.fetchSemanticsNode().boundsInRoot,
        )

        cfgInput.performTextReplacement("11.0")
        waitForIdle()
        assertEquals(11.0f, latestCfg)
    }
}
