// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OutputScaleInputValidationTest {

    @Test
    fun sliderSnapsAcrossAll15QuarterStops() {
        val stops = (0..14).map { 0.5 + it * 0.25 }
        assertEquals(15, stops.size)
        assertEquals(OUTPUT_SCALE_SLIDER_STEPS + 2, stops.size)

        stops.forEach { stop ->
            assertEquals(stop, snapOutputScaleSlider(stop.toFloat()), 1e-6)
        }
        assertEquals(0.5, snapOutputScaleSlider(0.1f), 1e-6)
        assertEquals(1.25, snapOutputScaleSlider(1.18f), 1e-6)
        assertEquals(4.0, snapOutputScaleSlider(9.0f), 1e-6)
    }

    @Test
    fun validationHandlesBlankCustomFractionsAndBounds() {
        val alchBlank = validateOutputScaleInput("", allowBlank = true, blankDescription = "Native")
        assertTrue(alchBlank.isApplicable)
        assertTrue(alchBlank.isBlank)
        assertNull(alchBlank.parsedValue)
        assertEquals(ConfigFeedbackSeverity.NONE, alchBlank.severity)

        val i2iBlank = validateOutputScaleInput("", allowBlank = false)
        assertFalse(i2iBlank.isApplicable)
        assertEquals(ConfigFeedbackSeverity.ERROR, i2iBlank.severity)

        val customFraction = validateOutputScaleInput("1.35", allowBlank = false)
        assertTrue(customFraction.isApplicable)
        assertEquals(1.35, customFraction.parsedValue)

        val tooLow = validateOutputScaleInput("0.1", allowBlank = false)
        assertFalse(tooLow.isApplicable)
        assertEquals(ConfigFeedbackSeverity.ERROR, tooLow.severity)

        val tooHigh = validateOutputScaleInput("5.0", allowBlank = true)
        assertFalse(tooHigh.isApplicable)
        assertEquals(ConfigFeedbackSeverity.ERROR, tooHigh.severity)
    }
}
