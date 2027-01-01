// SPDX-License-Identifier: Apache-2.0 OR Unlicense
package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.UserQuota
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class Win32ReadOnlySurfaceUiTest {

    private fun contrastRatio(foreground: Color, background: Color): Float {
        val la = foreground.luminance()
        val lb = background.luminance()
        return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
    }

    @Test
    fun readOnlyRolesAreDistinctFromEditableInputsAndPassWcagAa() {
        for ((modeName, palette) in listOf("light" to Win32LightPalette, "dark" to Win32DarkPalette)) {
            val editable = resolveWin32SurfaceStyle(Win32InsetSurfaceRole.EDITABLE_INPUT, palette)
            val infoBanner = resolveWin32SurfaceStyle(Win32InsetSurfaceRole.INFO_BANNER, palette)
            val errorBanner = resolveWin32SurfaceStyle(Win32InsetSurfaceRole.ERROR_BANNER, palette)
            val readOnlyWell = resolveWin32SurfaceStyle(Win32InsetSurfaceRole.READ_ONLY_WELL, palette)

            for ((roleName, style) in listOf(
                "INFO_BANNER" to infoBanner,
                "ERROR_BANNER" to errorBanner,
                "READ_ONLY_WELL" to readOnlyWell,
            )) {
                assertNotEquals(
                    editable.background,
                    style.background,
                    "$modeName $roleName must not reuse editable windowBackground",
                )
                assertNotEquals(
                    editable.borderKind,
                    style.borderKind,
                    "$modeName $roleName must not reuse editable DEEP_SUNKEN border",
                )
                assertTrue(
                    contrastRatio(palette.ink, style.background) >= 4.5f,
                    "$modeName ink on $roleName must clear 4.5:1",
                )
            }

            assertTrue(
                contrastRatio(palette.accent, infoBanner.background) >= 4.5f,
                "$modeName accent on INFO_BANNER must clear 4.5:1",
            )
            assertTrue(
                contrastRatio(palette.failed, errorBanner.background) >= 4.5f,
                "$modeName failed on ERROR_BANNER must clear 4.5:1",
            )
            assertTrue(
                contrastRatio(palette.secondaryInk, readOnlyWell.background) >= 4.5f,
                "$modeName secondaryInk on READ_ONLY_WELL must clear 4.5:1",
            )
        }
    }

    @Test
    fun readOnlyBannersAndQuotaWellComposeAlongsideEditableFieldInWin32() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FtLabeledField(
                        label = "API Key",
                        value = "secret-token",
                        onValueChange = {},
                    )
                    FtBanner(message = "Validated account.")
                    FtBanner(message = "Request failed.", isError = true)
                    FtQuotaSummaryCard(
                        quota = UserQuota(username = "Tester#1", kudos = 42.5, concurrency = 2),
                    )
                }
            }
        }

        onNodeWithText("API Key").assertIsDisplayed()
        onNodeWithText("Validated account.").assertIsDisplayed()
        onNodeWithText("Request failed.").assertIsDisplayed()
        onNodeWithText("Tester#1").assertIsDisplayed()
        onNodeWithText("42.5").assertIsDisplayed()
    }
}
