// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EditorColumnLayoutTest {

    @Test
    fun adaptiveBreakpointUses840DpAndOverridesAreHonored() {
        assertFalse(resolveEditorTwoColumn(EditorColumnLayout.ADAPTIVE, 599f))
        assertFalse(resolveEditorTwoColumn(EditorColumnLayout.ADAPTIVE, 720f))
        assertFalse(resolveEditorTwoColumn(EditorColumnLayout.ADAPTIVE, 839.9f))
        assertTrue(resolveEditorTwoColumn(EditorColumnLayout.ADAPTIVE, 840f))
        assertTrue(resolveEditorTwoColumn(EditorColumnLayout.ADAPTIVE, 1280f))

        assertFalse(resolveEditorTwoColumn(EditorColumnLayout.SINGLE_COLUMN, 1280f))
        assertTrue(resolveEditorTwoColumn(EditorColumnLayout.TWO_COLUMNS, 400f))
    }

    @Test
    fun softThresholdAllowsContinuousDragPast25PercentAndCollapsesOnRelease() {
        val mid = stepEditorSplitDrag(0.5f, 0.1f)
        assertEquals(0.6f, mid.displayFraction, 0.0001f)
        assertFalse(mid.inCollapseZone)
        assertFalse(mid.stuckAtEdge)
        val updateMid = assertIs<EditorSplitDragResult.SplitUpdate>(resolveEditorSplitRelease(mid.displayFraction))
        assertEquals(0.6f, updateMid.displayFraction, 0.0001f)

        // Dragging past 0.25 moves smoothly but flags collapse zone
        val pastLeft = stepEditorSplitDrag(0.30f, -0.10f)
        assertEquals(0.20f, pastLeft.displayFraction, 0.0001f)
        assertTrue(pastLeft.inCollapseZone)
        assertTrue(pastLeft.stuckAtEdge)
        assertIs<EditorSplitDragResult.CollapseToSingleColumn>(resolveEditorSplitRelease(pastLeft.displayFraction))

        // Dragging back inside 25%..75% clears collapse zone and preserves two-column mode
        val backToSafe = stepEditorSplitDrag(pastLeft.displayFraction, 0.15f)
        assertEquals(0.35f, backToSafe.displayFraction, 0.0001f)
        assertFalse(backToSafe.inCollapseZone)
        assertIs<EditorSplitDragResult.SplitUpdate>(resolveEditorSplitRelease(backToSafe.displayFraction))

        // Dragging past 0.75 moves smoothly and collapses on release
        val pastRight = stepEditorSplitDrag(0.70f, 0.10f)
        assertEquals(0.80f, pastRight.displayFraction, 0.0001f)
        assertTrue(pastRight.inCollapseZone)
        assertIs<EditorSplitDragResult.CollapseToSingleColumn>(resolveEditorSplitRelease(pastRight.displayFraction))

        // Extreme overshoot clamps visually inside 0.05..0.95 while staying in collapse zone
        val clampedLow = stepEditorSplitDrag(0.10f, -0.50f)
        assertEquals(EDITOR_SPLIT_MIN_DRAG_FRACTION, clampedLow.displayFraction, 0.0001f)
        assertTrue(clampedLow.inCollapseZone)
        val clampedHigh = stepEditorSplitDrag(0.90f, 0.50f)
        assertEquals(EDITOR_SPLIT_MAX_DRAG_FRACTION, clampedHigh.displayFraction, 0.0001f)
        assertTrue(clampedHigh.inCollapseZone)
    }

    @Test
    fun settingsPersistEditorColumnLayoutAndSplitFractionAndReset() {
        val json = Json { ignoreUnknownKeys = true }
        val saved = AppSettings(
            editorColumnLayout = EditorColumnLayout.TWO_COLUMNS,
            editorSplitFraction = 0.72f,
        )
        val roundTripped = json.decodeFromString<AppSettings>(json.encodeToString(saved))
        assertEquals(EditorColumnLayout.TWO_COLUMNS, roundTripped.editorColumnLayout)
        assertEquals(0.72f, roundTripped.editorSplitFraction)

        val reset = roundTripped.copy(editorSplitFraction = null)
        assertNull(reset.editorSplitFraction)
    }

    @Test
    fun collapseToastPointsToCorrectSurfacePerSkin() {
        assertTrue(editorCollapsedToastMessage(isWin32 = true).contains("View menu"))
        assertTrue(editorCollapsedToastMessage(isWin32 = false).contains("Settings"))
    }
}
