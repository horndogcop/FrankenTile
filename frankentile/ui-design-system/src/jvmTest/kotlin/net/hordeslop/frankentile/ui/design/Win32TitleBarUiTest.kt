// SPDX-License-Identifier: Apache-2.0 OR Unlicense
package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.NavigationLayoutMode
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class Win32TitleBarUiTest {

    private fun contrastRatio(foreground: Color, background: Color): Float {
        val la = foreground.luminance()
        val lb = background.luminance()
        return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
    }

    @Test
    fun darkModeTitleBarGradientAndCaptionButtonsMaintainHighContrast() {
        val startContrast = contrastRatio(Win32DarkPalette.activeTitleText, Win32DarkPalette.activeTitleStart)
        val endContrast = contrastRatio(Win32DarkPalette.activeTitleText, Win32DarkPalette.activeTitleEnd)
        assertTrue(startContrast >= 7.0f, "Expected strong white contrast on dark activeTitleStart, got $startContrast")
        assertTrue(endContrast >= 7.0f, "Expected strong white contrast on dark activeTitleEnd, got $endContrast")
        // Verify dark gradient moved off the clashing royal blue (#1E40AF) selection fill.
        assertTrue(Win32DarkPalette.activeTitleEnd != Win32DarkPalette.selectionFill)

        val lightEnabled = resolveWin32CaptionButtonColors(Win32LightPalette, enabled = true)
        assertEquals(Win32LightPalette.surface, lightEnabled.face)
        assertTrue(contrastRatio(lightEnabled.glyph, lightEnabled.face) >= 7.0f)

        val darkEnabled = resolveWin32CaptionButtonColors(Win32DarkPalette, enabled = true)
        val darkDisabled = resolveWin32CaptionButtonColors(Win32DarkPalette, enabled = false)
        assertTrue(contrastRatio(darkEnabled.glyph, darkEnabled.face) >= 7.0f)
        assertTrue(contrastRatio(darkDisabled.glyph, darkDisabled.face) >= 4.5f)
    }

    @Test
    fun mainShellTitleBarRendersMinimizeMaximizeAndVisualOnlyCloseInOrder() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = true)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(1024.dp, 640.dp)) {
                    FtNavigationShell(
                        destinations = listOf(FtNavDestination("EDITOR", "Editor", skin.icons.editor)),
                        selectedDestinationIndex = 0,
                        layoutMode = NavigationLayoutMode.ADAPTIVE,
                        previousNonMenuLayoutMode = NavigationLayoutMode.TOP_TABS,
                        accountBadgeText = "Tester",
                        onSelectDestinationIndex = {},
                        onSelectLayoutMode = {},
                        onOpenApiKeyDialog = {},
                    ) {
                        Text("Content")
                    }
                }
            }
        }

        val minimize = onNodeWithContentDescription("Minimize")
        val maximize = onNodeWithContentDescription("Maximize")
        val close = onNodeWithContentDescription("Close")

        minimize.assertIsDisplayed().assertIsNotEnabled()
        maximize.assertIsDisplayed().assertIsNotEnabled()
        close.assertIsDisplayed().assertIsNotEnabled()

        val minBounds = minimize.getUnclippedBoundsInRoot()
        val maxBounds = maximize.getUnclippedBoundsInRoot()
        val closeBounds = close.getUnclippedBoundsInRoot()
        assertTrue(minBounds.left < maxBounds.left, "Expected Minimize left of Maximize")
        assertTrue(maxBounds.left < closeBounds.left, "Expected Maximize left of Close")
    }

    @Test
    fun dialogTitleBarCloseButtonRemainsEnabledAndInvokesCallback() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        var dismissed = false
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Win32TitleBar(
                    title = "Dialog",
                    active = true,
                    palette = skin.palette,
                    onCloseClick = { dismissed = true },
                )
            }
        }

        onNodeWithContentDescription("Minimize").assertDoesNotExist()
        onNodeWithContentDescription("Maximize").assertDoesNotExist()
        onNodeWithContentDescription("Close")
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        assertTrue(dismissed)
    }
}
