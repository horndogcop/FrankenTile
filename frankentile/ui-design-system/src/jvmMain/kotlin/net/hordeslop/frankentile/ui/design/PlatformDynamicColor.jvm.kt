// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable

actual fun platformSupportsDynamicColor(): Boolean = false

@Composable
actual fun rememberPlatformDynamicColorScheme(isDark: Boolean): ColorScheme? = null
