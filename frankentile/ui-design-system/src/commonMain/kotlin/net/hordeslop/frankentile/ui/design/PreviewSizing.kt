// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Pure sizing helper computing a responsive preview well max height as a fraction of the
 * active window/viewport height, with safe floor and fallback values for headless previews.
 */
fun resolvePreviewMaxHeightDp(
    viewportHeightDp: Float,
    heightFraction: Float = 0.50f,
    minDp: Float = 220f,
    fallbackMaxDp: Float = 460f,
): Float {
    if (viewportHeightDp <= 0f) return fallbackMaxDp
    return (viewportHeightDp * heightFraction.coerceIn(0.2f, 0.85f)).coerceAtLeast(minDp)
}

/**
 * Computes the responsive maximum height for Editor and Tile Inspector preview wells so they
 * scale to full card width bounded by a percentage of the current viewport height.
 */
@Composable
fun rememberPreviewMaxHeightDp(
    heightFraction: Float = 0.50f,
    minDp: Dp = 220.dp,
    fallbackMaxDp: Dp = 460.dp,
): Dp {
    val containerHeightPx = LocalWindowInfo.current.containerSize.height
    val density = LocalDensity.current
    val viewportHeightDp = if (containerHeightPx > 0) {
        with(density) { containerHeightPx.toDp().value }
    } else {
        0f
    }
    return resolvePreviewMaxHeightDp(
        viewportHeightDp = viewportHeightDp,
        heightFraction = heightFraction,
        minDp = minDp.value,
        fallbackMaxDp = fallbackMaxDp.value,
    ).dp
}
