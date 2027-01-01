// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.HordeModelInfo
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
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class I2iModelDropdownTriggerUiTest {

    private fun sampleJob(modelName: String): JobRecord = JobRecord(
        id = JobId("i2i-model-trigger-job"),
        title = "i2i Trigger Job",
        status = JobStatus.IDLE,
        mode = UpscaleModeConfig.Img2Img(model = modelName),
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

    private fun sampleModels(): List<HordeModelInfo> = listOf(
        HordeModelInfo(
            name = "AlbedoBase XL",
            workerCount = 0,
            baseline = "stable_diffusion_xl",
            nativeResolution = 1024,
        ),
        HordeModelInfo(
            name = "Deliberate",
            workerCount = 4,
            baseline = "stable_diffusion_1",
            nativeResolution = 512,
        ),
    )

    @Test
    fun win32ClosedTriggerContainsOnlySelectedModelAndRelocatesMetadata() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        var pickedModel: String? = null
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(960.dp, 960.dp)) {
                    EditorScreen(
                        state = EditorUiState(
                            activeJob = sampleJob("AlbedoBase XL"),
                            availableModels = sampleModels(),
                        ),
                        onPickImage = {},
                        onLoadSyntheticSample = {},
                        onUpdateJobConfig = { mode, _ ->
                            pickedModel = (mode as? UpscaleModeConfig.Img2Img)?.model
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
        val trigger = onNodeWithContentDescription("Select i2i model, current: AlbedoBase XL")
        trigger.performScrollTo()
        trigger.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList))
        trigger.assertTextEquals("AlbedoBase XL")
        onNodeWithTag("i2i_model_modern_chevron", useUnmergedTree = true).assertDoesNotExist()

        onNodeWithText("i2i Model · 2 compatible").performScrollTo().assertIsDisplayed()
        onNodeWithText("0w (offline) · SDXL · 1024px").performScrollTo().assertIsDisplayed()
        onNodeWithText("No active workers online; jobs will wait until a worker supports this model.")
            .performScrollTo()
            .assertIsDisplayed()

        trigger.performScrollTo().performClick()
        onNodeWithText("Deliberate").performClick()
        assertEquals("Deliberate", pickedModel)
    }

    @Test
    fun modernClosedTriggerKeepsSingleChevronAndCleanText() = runComposeUiTest {
        val skin = modernFrankenTileSkin(isDark = false)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(960.dp, 960.dp)) {
                    EditorScreen(
                        state = EditorUiState(
                            activeJob = sampleJob("Deliberate"),
                            availableModels = sampleModels(),
                        ),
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

        val trigger = onNodeWithContentDescription("Select i2i model, current: Deliberate")
        trigger.performScrollTo()
        trigger.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList))
        trigger.assertTextEquals("Deliberate")
        onNodeWithTag("i2i_model_modern_chevron", useUnmergedTree = true).assertExists()
        onNodeWithText("4w · SD 1.5 · 512px").performScrollTo().assertIsDisplayed()
    }
}
