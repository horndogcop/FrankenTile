// SPDX-License-Identifier: Apache-2.0 OR Unlicense
package net.hordeslop.frankentile.ui.design

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PreviewSizingTest {

    @Test
    fun responsivePreviewMaxHeightScalesByViewportPercentageWithSafeFloorAndFallback() {
        assertEquals(460f, resolvePreviewMaxHeightDp(viewportHeightDp = 0f, heightFraction = 0.50f))
        assertEquals(220f, resolvePreviewMaxHeightDp(viewportHeightDp = 320f, heightFraction = 0.50f, minDp = 220f))
        assertEquals(450f, resolvePreviewMaxHeightDp(viewportHeightDp = 900f, heightFraction = 0.50f, minDp = 220f))
        val editorCap = resolvePreviewMaxHeightDp(viewportHeightDp = 1080f, heightFraction = 0.50f, minDp = 220f)
        val tileCap = resolvePreviewMaxHeightDp(viewportHeightDp = 1080f, heightFraction = 0.55f, minDp = 240f)
        assertTrue(tileCap >= editorCap, "Tile Inspector preview cap ($tileCap) should be >= Editor cap ($editorCap)")
    }
}
