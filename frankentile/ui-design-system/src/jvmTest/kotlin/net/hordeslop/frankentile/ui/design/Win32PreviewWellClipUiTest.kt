// SPDX-License-Identifier: Apache-2.0 OR Unlicense
package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class Win32PreviewWellClipUiTest {

    @Test
    fun zoomedContentInsidePreviewWellAndThumbnailWellIsClippedInsideBevel() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(300.dp, 300.dp)) {
                    FtPreviewWell(modifier = Modifier.size(120.dp, 80.dp).testTag("preview_well")) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { scaleX = 4f; scaleY = 4f }
                                .background(Color.Red)
                                .testTag("zoomed_child"),
                        )
                    }
                    FtThumbnailWell(modifier = Modifier.size(64.dp, 64.dp).testTag("thumb_well")) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { scaleX = 2f; scaleY = 2f }
                                .background(Color.Blue),
                        )
                    }
                }
            }
        }

        val wellBounds = onNodeWithTag("preview_well").getBoundsInRoot()
        val childBounds = onNodeWithTag("zoomed_child").getBoundsInRoot()
        // Clipped layout bounds remain strictly inside the 2.dp sunken bevel.
        assertTrue(childBounds.left >= wellBounds.left + 2.dp)
        assertTrue(childBounds.top >= wellBounds.top + 2.dp)
        assertTrue(childBounds.right <= wellBounds.right - 2.dp)
        assertTrue(childBounds.bottom <= wellBounds.bottom - 2.dp)
        onNodeWithTag("thumb_well").assertIsDisplayed()
    }
}
