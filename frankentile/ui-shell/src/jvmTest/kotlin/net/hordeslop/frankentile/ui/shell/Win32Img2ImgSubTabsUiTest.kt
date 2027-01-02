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
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class Win32Img2ImgSubTabsUiTest {

    private fun sampleJob(mode: UpscaleModeConfig): JobRecord = JobRecord(
        id = JobId("win32-i2i-subtabs-job"),
        title = "Win32 Subtabs Job",
        status = JobStatus.IDLE,
        mode = mode,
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

    @Test
    fun win32ShowsNestedImg2ImgSubTabsAndHidesThemForAlchemist() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        setContent {
            var job by remember { mutableStateOf(sampleJob(UpscaleModeConfig.Img2Img())) }
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(960.dp, 960.dp)) {
                    EditorScreen(
                        state = EditorUiState(activeJob = job),
                        onPickImage = {},
                        onLoadSyntheticSample = {},
                        onUpdateJobConfig = { mode, cfg ->
                            job = job.copy(mode = mode, plan = job.plan.copy(config = cfg))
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
        onNodeWithText("Prompt & Model").assertIsDisplayed()
        onNodeWithText("Pre-Upscale & USM").assertIsDisplayed()
        onNodeWithText("Hires & Flags").assertIsDisplayed()

        onNodeWithText("Pre-Upscale & USM").performClick()
        onNodeWithText("Pre-Upscale Method").performScrollTo().assertIsDisplayed()

        onNodeWithText("Hires & Flags").performClick()
        onNodeWithText("Enable hires_fix").performScrollTo().assertIsDisplayed()

        // Switching back to Alchemist removes the nested Img2Img subtabs immediately.
        onNodeWithText("Alchemist").performScrollTo().performClick()
        onNodeWithText("Prompt & Model").assertDoesNotExist()
        onNodeWithText("Pre-Upscale & USM").assertDoesNotExist()
        onNodeWithText("Hires & Flags").assertDoesNotExist()
    }

    @Test
    fun modernSkinKeepsAllImg2ImgSectionsInlineWithoutSubTabs() = runComposeUiTest {
        val skin = modernFrankenTileSkin(isDark = false)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(960.dp, 960.dp)) {
                    EditorScreen(
                        state = EditorUiState(activeJob = sampleJob(UpscaleModeConfig.Img2Img())),
                        onPickImage = {},
                        onLoadSyntheticSample = {},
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

        onNodeWithText("Pre-Upscale & USM").assertDoesNotExist()
        onNodeWithText("Hires & Flags").assertDoesNotExist()
        onNodeWithText("Enable hires_fix").performScrollTo().assertIsDisplayed()
    }
}
