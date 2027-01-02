// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MaxConcurrentTilesValidationTest {

    @Test
    fun defaultIsTwoAndBoundsEnforceOneToThirty() {
        assertEquals(2, AppSettings().maxConcurrentTiles)
        assertEquals(1, AppSettings(maxConcurrentTiles = 1).maxConcurrentTiles)
        assertEquals(30, AppSettings(maxConcurrentTiles = 30).maxConcurrentTiles)
        assertFailsWith<IllegalArgumentException> { AppSettings(maxConcurrentTiles = 0) }
        assertFailsWith<IllegalArgumentException> { AppSettings(maxConcurrentTiles = 31) }
    }

    @Test
    fun validatorAllowsOneToThirtyAndWarnsAboveTwenty() {
        val ok = validateMaxConcurrentTilesInput("20")
        assertTrue(ok.isApplicable)
        assertEquals(ConfigFeedbackSeverity.NONE, ok.severity)

        val high = validateMaxConcurrentTilesInput("25")
        assertTrue(high.isApplicable)
        assertEquals(ConfigFeedbackSeverity.WARNING, high.severity)

        val max = validateMaxConcurrentTilesInput("30")
        assertTrue(max.isApplicable)
        assertEquals(ConfigFeedbackSeverity.WARNING, max.severity)

        assertFalse(validateMaxConcurrentTilesInput("0").isApplicable)
        assertFalse(validateMaxConcurrentTilesInput("31").isApplicable)
        assertFalse(validateMaxConcurrentTilesInput("foo").isApplicable)
    }
}
