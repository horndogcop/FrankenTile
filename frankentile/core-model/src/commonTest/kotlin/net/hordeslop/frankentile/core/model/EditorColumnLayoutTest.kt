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
    fun softThresholdSticksNearEdgesAndCollapsesWhenOvershot() {
        val mid = assertIs<EditorSplitDragResult.SplitUpdate>(stepEditorSplitDrag(0.5f, 0.1f))
        assertEquals(0.6f, mid.displayFraction, 0.0001f)
        assertFalse(mid.stuckAtEdge)

        val stickLeft = assertIs<EditorSplitDragResult.SplitUpdate>(stepEditorSplitDrag(0.20f, -0.10f))
        assertEquals(EDITOR_SPLIT_SOFT_LOW, stickLeft.displayFraction, 0.0001f)
        assertTrue(stickLeft.stuckAtEdge)

        val collapseLeft = stepEditorSplitDrag(stickLeft.rawFraction, -0.06f)
        assertIs<EditorSplitDragResult.CollapseToSingleColumn>(collapseLeft)

        val stickRight = assertIs<EditorSplitDragResult.SplitUpdate>(stepEditorSplitDrag(0.80f, 0.10f))
        assertEquals(EDITOR_SPLIT_SOFT_HIGH, stickRight.displayFraction, 0.0001f)
        assertTrue(stickRight.stuckAtEdge)

        val collapseRight = stepEditorSplitDrag(stickRight.rawFraction, 0.06f)
        assertIs<EditorSplitDragResult.CollapseToSingleColumn>(collapseRight)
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
