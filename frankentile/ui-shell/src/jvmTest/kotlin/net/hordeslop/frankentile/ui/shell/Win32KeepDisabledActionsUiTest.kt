// SPDX-License-Identifier: Apache-2.0 OR Unlicense
package net.hordeslop.frankentile.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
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
import net.hordeslop.frankentile.feature.history.HistoryScreen
import net.hordeslop.frankentile.feature.history.HistoryUiState
import net.hordeslop.frankentile.feature.settings.SettingsScreen
import net.hordeslop.frankentile.feature.settings.SettingsUiState
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.modernFrankenTileSkin
import net.hordeslop.frankentile.ui.design.win32FrankenTileSkin
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class Win32KeepDisabledActionsUiTest {

    private fun sampleIdleJob(): JobRecord = JobRecord(
        id = JobId("idle-job"),
        title = "Idle Job",
        status = JobStatus.IDLE,
        mode = UpscaleModeConfig.Img2Img(),
        plan = TilePlan(
            sourceWidth = 512,
            sourceHeight = 512,
            outputWidth = 512,
            outputHeight = 512,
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
    fun win32EditorKeepsStateDependentActionsVisibleAndDisabledWhileModernHidesThem() = runComposeUiTest {
        val win32Skin = win32FrankenTileSkin(isDark = false)
        val job = sampleIdleJob()
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides win32Skin) {
                Box(modifier = Modifier.size(960.dp, 720.dp)) {
                    EditorScreen(
                        state = EditorUiState(
                            activeJob = job,
                            canShareOutput = true,
                            canCopyOutput = true,
                            canOpenExternal = true,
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

        onNodeWithText("Pause").performScrollTo().assertIsNotEnabled()
        onNodeWithText("Cancel").performScrollTo().assertIsNotEnabled()
        onNodeWithText("Share Output").performScrollTo().assertIsNotEnabled()
        onNodeWithText("Copy Output").performScrollTo().assertIsNotEnabled()
        onNodeWithText("Open Input").performScrollTo().assertIsNotEnabled()
        onNodeWithText("Open Output").performScrollTo().assertIsNotEnabled()
        onNodeWithText("Upscale Mode").performClick()
        onNodeWithText("Apply Model Limits").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun modernEditorHidesUnavailableStateDependentActions() = runComposeUiTest {
        val modernSkin = modernFrankenTileSkin(isDark = false)
        val job = sampleIdleJob()
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides modernSkin) {
                Box(modifier = Modifier.size(960.dp, 720.dp)) {
                    EditorScreen(
                        state = EditorUiState(
                            activeJob = job,
                            canShareOutput = true,
                            canCopyOutput = true,
                            canOpenExternal = true,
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

        onNodeWithText("Pause").assertDoesNotExist()
        onNodeWithText("Cancel").assertDoesNotExist()
        onNodeWithText("Share Output").assertDoesNotExist()
        onNodeWithText("Copy Output").assertDoesNotExist()
        onNodeWithText("Open Input").assertDoesNotExist()
        onNodeWithText("Open Output").assertDoesNotExist()
        onNodeWithText("Apply Model Limits").assertDoesNotExist()
    }

    @Test
    fun win32HistoryKeepsUnavailableResumeAndReconcileDisabled() = runComposeUiTest {
        val win32Skin = win32FrankenTileSkin(isDark = false)
        val completedJob = sampleIdleJob().copy(id = JobId("done-job"), status = JobStatus.COMPLETED)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides win32Skin) {
                Box(modifier = Modifier.size(960.dp, 720.dp)) {
                    HistoryScreen(
                        state = HistoryUiState(jobs = listOf(completedJob), showThumbnails = false),
                        onRefreshAccount = {},
                        onOpenJob = {},
                        onResumeJob = {},
                        onReconcileJob = {},
                        onDeleteJob = {},
                    )
                }
            }
        }

        onNodeWithText("Resume").assertIsDisplayed().assertIsNotEnabled()
        onNodeWithText("Reconcile").assertIsDisplayed().assertIsNotEnabled()
    }

    @Test
    fun win32SettingsKeepsClearDefaultsDisabledAndOmitsAboutSection() = runComposeUiTest {
        val win32Skin = win32FrankenTileSkin(isDark = false)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides win32Skin) {
                Box(modifier = Modifier.size(800.dp, 640.dp)) {
                    SettingsScreen(
                        state = SettingsUiState(),
                        onValidateAndSaveApiKey = {},
                        onSaveApiKey = {},
                        onClearApiKey = {},
                        onSaveBaseUrl = {},
                        onUpdateSettings = {},
                        onRefreshCacheSize = {},
                        onPurgeUnusedCache = {},
                        onClearAllCache = {},
                    )
                }
            }
        }

        onNodeWithText("Clear Remembered Editor Defaults").performScrollTo().assertIsNotEnabled()
        onNodeWithText("About FrankenTile").assertDoesNotExist()
    }
}
