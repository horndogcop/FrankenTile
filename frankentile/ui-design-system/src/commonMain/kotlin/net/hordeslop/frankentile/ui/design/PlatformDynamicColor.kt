// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable

/** Returns true when the current platform exposes OS-derived Material You dynamic colors (Android 12+). */
expect fun platformSupportsDynamicColor(): Boolean

/** Returns the active platform dynamic [ColorScheme] for [isDark], or `null` when unavailable. */
@Composable
expect fun rememberPlatformDynamicColorScheme(isDark: Boolean): ColorScheme?
