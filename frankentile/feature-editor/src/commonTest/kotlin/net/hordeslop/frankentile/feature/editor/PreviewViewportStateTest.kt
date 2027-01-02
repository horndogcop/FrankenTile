// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.feature.editor

import kotlin.test.Test
import kotlin.test.assertEquals

class PreviewViewportStateTest {

    @Test
    fun effectiveZoomReflectsNativeSizeBeforeStretchToFit() {
        val fitState = PreviewViewportState(scale = 1f)

        // 2048px image fitted into a 512px preview well -> 25% of native size
        assertEquals(0.25f, fitState.effectiveScale(contentWidth = 512, nativeWidth = 2048), 0.0001f)
        assertEquals("25%", fitState.effectivePercentLabel(contentWidth = 512, nativeWidth = 2048))

        // Widening the preview column to 1024px doubles effective zoom to 50%
        assertEquals(0.50f, fitState.effectiveScale(contentWidth = 1024, nativeWidth = 2048), 0.0001f)
        assertEquals("50%", fitState.effectivePercentLabel(contentWidth = 1024, nativeWidth = 2048))

        // Zooming 2x inside a 512px well displaying a 512px native image -> 200%
        val zoomed = PreviewViewportState(scale = 2f)
        assertEquals("200%", zoomed.effectivePercentLabel(contentWidth = 512, nativeWidth = 512))

        // Small 256px image stretched to fit a 512px well -> 200%
        assertEquals("200%", fitState.effectivePercentLabel(contentWidth = 512, nativeWidth = 256))

        // Before layout measurement (contentWidth = 0), fall back to relative viewport scale
        assertEquals("200%", zoomed.effectivePercentLabel(contentWidth = 0, nativeWidth = 2048))
    }
}
