// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class Win32DialogWidthUiTest {

    @Test
    fun dialogFrameCapsWidthAt500DpAndCentersOnWideViewport() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(1200.dp, 800.dp)) {
                    FtDialogFrame(
                        title = "Test Dialog",
                        onDismissRequest = {},
                    ) {
                        Text("Modal body")
                    }
                }
            }
        }

        val bounds = onNodeWithTag("win32_dialog_frame").getBoundsInRoot()
        assertTrue(
            bounds.width <= 500.dp && bounds.width >= 480.dp,
            "Expected Win32 DialogFrame width near 500.dp on wide viewport, got ${bounds.width}",
        )
        assertTrue(
            bounds.left >= 200.dp,
            "Expected Win32 DialogFrame to be centered horizontally, got left=${bounds.left}",
        )
    }

    @Test
    fun confirmAndRenameDialogsCapWidthAt420DpOnWideViewport() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = true)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                FtConfirmDialog(
                    title = "Confirm",
                    message = "Proceed?",
                    confirmLabel = "OK",
                    onConfirm = {},
                    onDismiss = {},
                )
            }
        }

        val confirmBounds = onNodeWithTag("win32_confirm_dialog").getBoundsInRoot()
        assertTrue(
            confirmBounds.width <= 420.dp && confirmBounds.width >= 400.dp,
            "Expected Win32 ConfirmDialog width near 420.dp on wide viewport, got ${confirmBounds.width}",
        )
    }

    @Test
    fun renameDialogCapsWidthAt420DpOnWideViewport() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                FtRenameDialog(
                    title = "Rename Job",
                    initialValue = "Job 1",
                    onConfirm = {},
                    onDismiss = {},
                )
            }
        }

        val renameBounds = onNodeWithTag("win32_rename_dialog").getBoundsInRoot()
        assertTrue(
            renameBounds.width <= 420.dp && renameBounds.width >= 400.dp,
            "Expected Win32 RenameDialog width near 420.dp on wide viewport, got ${renameBounds.width}",
        )
    }

    @Test
    fun dialogWidthChainRespectsMaxOnWideViewportAndShrinksOnPhoneViewport() = runComposeUiTest {
        setContent {
            Column {
                Box(modifier = Modifier.size(width = 1200.dp, height = 100.dp)) {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .widthIn(max = 500.dp)
                            .fillMaxWidth()
                            .testTag("wide_modal_box"),
                    ) { Text("Wide") }
                }
                Box(modifier = Modifier.size(width = 320.dp, height = 100.dp)) {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .widthIn(max = 500.dp)
                            .fillMaxWidth()
                            .testTag("narrow_modal_box"),
                    ) { Text("Narrow") }
                }
            }
        }

        assertEquals(500.dp, onNodeWithTag("wide_modal_box").getBoundsInRoot().width)
        assertEquals(288.dp, onNodeWithTag("narrow_modal_box").getBoundsInRoot().width)
    }

    @Test
    fun dialogFrameDismissesViaEscapeAndTitleBarCloseButton() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        var dismissCount = 0
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                FtDialogFrame(
                    title = "Dismissible",
                    onDismissRequest = { dismissCount += 1 },
                ) {
                    Text("Body")
                }
            }
        }

        onNodeWithContentDescription("Close").performClick()
        assertEquals(1, dismissCount)

        onNode(isDialog()).performKeyInput { pressKey(Key.Escape) }
        assertEquals(2, dismissCount)
    }
}
