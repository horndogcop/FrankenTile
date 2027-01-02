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
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.AlchemistUpscaler
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.PreUpscaleConfig
import net.hordeslop.frankentile.core.model.TileConfig
import net.hordeslop.frankentile.core.model.TilePlan
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.feature.editor.EditorScreen
import net.hordeslop.frankentile.feature.editor.EditorUiState
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.win32FrankenTileSkin
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class UpscalerDropdownMigrationUiTest {

    private fun jobWithMode(mode: UpscaleModeConfig): JobRecord = JobRecord(
        id = JobId("upscaler-dd-job"),
        title = "Dropdown Job",
        status = JobStatus.IDLE,
        mode = mode,
        plan = TilePlan(
            sourceWidth = 512,
            sourceHeight = 512,
            outputWidth = 2048,
            outputHeight = 2048,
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
    fun alchemistUpscalerRendersAsDropdownAndUpdatesSelectedUpscaler() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        var updatedMode: UpscaleModeConfig? = null
        val mode = UpscaleModeConfig.Alchemist(upscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS)

        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(960.dp, 720.dp)) {
                    EditorScreen(
                        state = EditorUiState(activeJob = jobWithMode(mode)),
                        onPickImage = {},
                        onLoadSyntheticSample = {},
                        onUpdateJobConfig = { nextMode, _ -> updatedMode = nextMode },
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
        val trigger = onNodeWithContentDescription(
            "Alchemist Upscaler, current: ${AlchemistUpscaler.REAL_ESRGAN_X4_PLUS.apiName} (${AlchemistUpscaler.REAL_ESRGAN_X4_PLUS.scaleFactor}×)",
        )
        trigger.performScrollTo()
        trigger.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList))
        trigger.performClick()

        val target = AlchemistUpscaler.NMKD_SIAX
        onNodeWithText("${target.apiName} (${target.scaleFactor}×)").performClick()
        assertEquals(target, (updatedMode as? UpscaleModeConfig.Alchemist)?.upscaler)
    }

    @Test
    fun img2ImgPass1AndInlineUpscalersRenderAsDropdowns() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        val mode = UpscaleModeConfig.Img2Img(
            preUpscale = PreUpscaleConfig.RemoteAlchemist(upscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS),
            inlineUpscaler = null,
        )

        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(960.dp, 960.dp)) {
                    EditorScreen(
                        state = EditorUiState(activeJob = jobWithMode(mode)),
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

        onNodeWithText("Upscale Mode").performClick()
        onNodeWithText("Pre-Upscale & USM").performScrollTo().performClick()
        onNodeWithContentDescription(
            "Pass-1 Alchemist Upscaler, current: ${AlchemistUpscaler.REAL_ESRGAN_X4_PLUS.apiName} (${AlchemistUpscaler.REAL_ESRGAN_X4_PLUS.scaleFactor}×)",
        ).performScrollTo().assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList))

        onNodeWithText("Hires & Flags").performScrollTo().performClick()
        onNodeWithContentDescription("Inline Upscaler (post_processing), current: None")
            .performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList))
    }
}
