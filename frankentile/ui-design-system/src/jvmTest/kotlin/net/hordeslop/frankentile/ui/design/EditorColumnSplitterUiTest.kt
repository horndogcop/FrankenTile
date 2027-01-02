// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.editorCollapsedToastMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class EditorColumnSplitterUiTest {

    @Test
    fun draggingMovesDividerLiveShowsCollapseHintPast25PercentAndCollapsesOnRelease() = runComposeUiTest {
        var savedFraction: Float? = null
        var collapseCount = 0
        var toastMessage by mutableStateOf<String?>(null)

        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides modernFrankenTileSkin(isDark = false)) {
                Box(modifier = Modifier.size(width = 800.dp, height = 400.dp)) {
                    FtDraggableColumnSplit(
                        splitFraction = savedFraction,
                        defaultFraction = 0.5f,
                        onSplitFractionChange = { savedFraction = it },
                        onCollapseToSingleColumn = {
                            collapseCount += 1
                            toastMessage = editorCollapsedToastMessage(isWin32 = false)
                        },
                        modifier = Modifier.fillMaxSize(),
                        leftContent = { mod -> Box(mod.fillMaxSize().testTag("left_pane")) },
                        rightContent = { mod -> Box(mod.fillMaxSize().testTag("right_pane")) },
                    )
                    toastMessage?.let { msg ->
                        FtToastOverlay(
                            message = msg,
                            onDismiss = { toastMessage = null },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
        }

        val initialSplitterLeft = onNodeWithTag("editor_column_splitter").getUnclippedBoundsInRoot().left

        // Drag left past 25% without releasing -> divider moves live, hint shows, does NOT collapse yet
        onNodeWithTag("editor_column_splitter").performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(x = -30f, y = 0f)) }
        }
        waitForIdle()
        val draggedSplitterLeft = onNodeWithTag("editor_column_splitter").getUnclippedBoundsInRoot().left
        assertTrue(draggedSplitterLeft < initialSplitterLeft, "Expected divider to move left during drag")
        assertEquals(0, collapseCount, "Collapse must wait until pointer release")
        onNodeWithTag("editor_splitter_collapse_hint").assertIsDisplayed()

        // Release inside collapse zone -> collapses and displays floating toast overlay
        onNodeWithTag("editor_column_splitter").performTouchInput { up() }
        waitForIdle()
        assertEquals(1, collapseCount)
        onNodeWithTag("toast_overlay").assertIsDisplayed()
        onNodeWithText("Dismiss").performClick()
        waitForIdle()
        assertNull(toastMessage)
    }

    @Test
    fun draggingPast25PercentThenBackInsideSafeZoneKeepsTwoColumnMode() = runComposeUiTest {
        var savedFraction: Float? = null
        var collapseCount = 0

        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides modernFrankenTileSkin(isDark = false)) {
                Box(modifier = Modifier.size(width = 800.dp, height = 400.dp)) {
                    FtDraggableColumnSplit(
                        splitFraction = savedFraction,
                        defaultFraction = 0.5f,
                        onSplitFractionChange = { savedFraction = it },
                        onCollapseToSingleColumn = { collapseCount += 1 },
                        modifier = Modifier.fillMaxSize(),
                        leftContent = { mod -> Box(mod.fillMaxSize().testTag("left_pane")) },
                        rightContent = { mod -> Box(mod.fillMaxSize().testTag("right_pane")) },
                    )
                }
            }
        }

        onNodeWithTag("editor_column_splitter").performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(x = -30f, y = 0f)) }
        }
        waitForIdle()
        onNodeWithTag("editor_splitter_collapse_hint").assertIsDisplayed()

        onNodeWithTag("editor_column_splitter").performTouchInput {
            repeat(6) { moveBy(Offset(x = 30f, y = 0f)) }
            up()
        }
        waitForIdle()
        assertEquals(0, collapseCount)
        assertTrue(savedFraction != null && savedFraction!! in 0.25f..0.75f)
    }
}
