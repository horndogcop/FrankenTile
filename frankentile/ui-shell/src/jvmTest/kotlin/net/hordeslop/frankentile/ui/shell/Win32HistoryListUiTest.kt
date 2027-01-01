// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.TileConfig
import net.hordeslop.frankentile.core.model.TilePlan
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.feature.history.HistoryScreen
import net.hordeslop.frankentile.feature.history.HistoryUiState
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.win32FrankenTileSkin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class Win32HistoryListUiTest {

    private fun sampleJob(index: Int): JobRecord = JobRecord(
        id = JobId("job-$index"),
        title = "Sample Job $index",
        status = if (index % 2 == 0) JobStatus.COMPLETED else JobStatus.PAUSED,
        mode = UpscaleModeConfig.Alchemist(),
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
        sourceBlobKey = "src-$index",
        createdAtEpochMs = index * 1000L,
        updatedAtEpochMs = index * 1000L,
    )

    @Test
    fun win32HistoryListIsBoundedWeightsRemainingViewportAndScrollsLazily() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        val jobs = (1..12).map(::sampleJob)
        var openedJobId: JobId? = null

        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(640.dp, 480.dp)) {
                    HistoryScreen(
                        state = HistoryUiState(jobs = jobs, showThumbnails = false),
                        onRefreshAccount = {},
                        onOpenJob = { openedJobId = it },
                        onResumeJob = {},
                        onReconcileJob = {},
                        onDeleteJob = {},
                    )
                }
            }
        }

        val listNode = onNodeWithTag("win32_history_list")
        val listBounds = listNode.getBoundsInRoot()
        assertTrue(listBounds.height > 100.dp, "Expected weighted list height > 100.dp, got ${listBounds.height}")
        assertTrue(listBounds.height <= 480.dp, "Expected bounded list height <= 480.dp, got ${listBounds.height}")

        listNode.performScrollToIndex(11)
        onNodeWithText("Sample Job 12").assertIsDisplayed()
        onAllNodesWithText("Open").onLast().performClick()
        assertEquals(JobId("job-12"), openedJobId)
    }

    @Test
    fun win32HistoryEmptyStateRendersCleanlyInDarkPalette() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = true)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(640.dp, 480.dp)) {
                    HistoryScreen(
                        state = HistoryUiState(jobs = emptyList()),
                        onRefreshAccount = {},
                        onOpenJob = {},
                        onResumeJob = {},
                        onReconcileJob = {},
                        onDeleteJob = {},
                    )
                }
            }
        }

        onNodeWithText("No saved jobs yet").assertIsDisplayed()
    }
}
