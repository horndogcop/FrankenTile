// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpscaleForegroundStateTest {
    @Test
    fun tracksActiveJobLifecycleAndBumpsGenerationOnStartAndEnd() {
        val store = UpscaleForegroundStateStore()
        assertFalse(store.snapshot().isActive)

        val started = store.begin("Upscaling castle.png", 0f)
        assertTrue(started.isActive)
        assertEquals("Upscaling castle.png", started.title)
        assertEquals(0, started.progressPercent)
        assertTrue(started.isIndeterminate)
        assertEquals("Preparing tiles…", started.contentText)

        val updated = store.update(0.426f, "3 / 7 tiles")
        assertEquals(43, updated?.progressPercent)
        assertEquals("3 / 7 tiles", updated?.contentText)
        assertFalse(updated?.isIndeterminate == true)
        assertEquals(started.generation, updated?.generation)

        val ended = store.end()
        assertFalse(ended.isActive)
        assertNotEquals(started.generation, ended.generation)
        assertNull(store.update(0.9f, "stale update"))
    }

    @Test
    fun clampsOutOfRangeAndNanProgressAndHandlesBlankTitle() {
        val store = UpscaleForegroundStateStore()
        val started = store.begin("   ", Float.NaN)
        assertEquals(UpscaleForegroundSnapshot.DEFAULT_TITLE, started.title)
        assertEquals(0, started.progressPercent)

        val over = store.update(1.75f, "")
        assertEquals(100, over?.progressPercent)
        assertEquals("100% complete", over?.contentText)

        val under = store.update(-0.5f, "  ")
        assertEquals(0, under?.progressPercent)
        assertTrue(under?.isIndeterminate == true)
    }
}
