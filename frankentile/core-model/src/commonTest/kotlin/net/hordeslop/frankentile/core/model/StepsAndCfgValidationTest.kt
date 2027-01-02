// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StepsAndCfgValidationTest {

    @Test
    fun stepsAccepts1To100AndWarnsAboveSliderCap50() {
        val min = validateStepsInput("1")
        assertTrue(min.isApplicable)
        assertEquals(ConfigFeedbackSeverity.NONE, min.severity)

        val cap = validateStepsInput("50")
        assertTrue(cap.isApplicable)
        assertEquals(ConfigFeedbackSeverity.NONE, cap.severity)

        val aboveSlider = validateStepsInput("75")
        assertTrue(aboveSlider.isApplicable)
        assertEquals(ConfigFeedbackSeverity.WARNING, aboveSlider.severity)

        val max = validateStepsInput("100")
        assertTrue(max.isApplicable)
        assertEquals(ConfigFeedbackSeverity.WARNING, max.severity)

        assertFalse(validateStepsInput("0").isApplicable)
        assertFalse(validateStepsInput("101").isApplicable)
        assertFalse(validateStepsInput("abc").isApplicable)
    }

    @Test
    fun cfgScaleAcceptsZeroTo30InHalfStepIncrements() {
        val zero = validateCfgScaleInput("0")
        assertTrue(zero.isApplicable)
        assertEquals(0.0, zero.parsedValue)

        val half = validateCfgScaleInput("7.5")
        assertTrue(half.isApplicable)
        assertEquals(7.5, half.parsedValue)

        val max = validateCfgScaleInput("30.0")
        assertTrue(max.isApplicable)
        assertEquals(30.0, max.parsedValue)

        assertFalse(validateCfgScaleInput("7.25").isApplicable)
        assertFalse(validateCfgScaleInput("-0.5").isApplicable)
        assertFalse(validateCfgScaleInput("30.5").isApplicable)

        // Img2Img model allows cfgScale = 0.0f
        val mode = UpscaleModeConfig.Img2Img(cfgScale = 0.0f)
        assertEquals(0.0f, mode.cfgScale)
    }
}
