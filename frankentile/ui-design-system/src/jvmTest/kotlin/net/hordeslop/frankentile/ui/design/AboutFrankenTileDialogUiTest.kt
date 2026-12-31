// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.FrankenTileBuildInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AboutFrankenTileDialogUiTest {

    @Test
    fun aboutDialogDisplaysIconVersionClientAgentRepositoryLinkLicensesAndOkButton() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        val openedUrls = mutableListOf<String>()
        var openDialog by mutableStateOf(true)
        val uriHandler = object : UriHandler {
            override fun openUri(uri: String) {
                openedUrls += uri
            }
        }

        setContent {
            CompositionLocalProvider(
                LocalFrankenTileSkin provides skin,
                LocalUriHandler provides uriHandler,
            ) {
                if (openDialog) {
                    AboutFrankenTileDialog(onDismiss = { openDialog = false })
                }
            }
        }

        val dialogBounds = onNodeWithTag("win32_about_dialog").getBoundsInRoot()
        assertTrue(dialogBounds.width <= 500.dp, "Expected About modal width <= 500.dp, got ${dialogBounds.width}")
        onNodeWithText("About FrankenTile").assertIsDisplayed()
        onNodeWithTag("about_app_icon").assertExists()
        onNodeWithContentDescription("FrankenTile application icon").assertExists()
        onNodeWithText(FrankenTileBuildInfo.APP_VERSION).assertExists()
        onNodeWithText(AppSettings.DEFAULT_CLIENT_AGENT).assertExists()

        onNodeWithContentDescription("Open FrankenTile GitHub repository").performScrollTo().performClick()
        assertEquals(listOf("https://github.com/horndogcop/frankentile"), openedUrls)

        onNodeWithText("Third-Party Licenses…").performScrollTo().performClick()
        onNodeWithText("Third-Party Licenses").assertIsDisplayed()
        onNodeWithText("Close").performClick()

        onNodeWithText("OK").performClick()
        assertFalse(openDialog)
    }

    @Test
    fun aboutDialogShowsInlineBannerWhenBrowserLaunchFails() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = true)
        val failingUriHandler = object : UriHandler {
            override fun openUri(uri: String) {
                error("No desktop browser handler")
            }
        }

        setContent {
            CompositionLocalProvider(
                LocalFrankenTileSkin provides skin,
                LocalUriHandler provides failingUriHandler,
            ) {
                AboutFrankenTileDialog(onDismiss = {})
            }
        }

        onNodeWithContentDescription("Open FrankenTile GitHub repository").performClick()
        onNodeWithText(
            "Could not open browser link; visit https://github.com/horndogcop/frankentile manually.",
        ).assertIsDisplayed()
    }
}
