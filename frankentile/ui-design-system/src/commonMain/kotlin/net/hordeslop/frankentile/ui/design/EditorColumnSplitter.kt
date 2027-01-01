// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.EDITOR_SPLIT_SOFT_HIGH
import net.hordeslop.frankentile.core.model.EDITOR_SPLIT_SOFT_LOW
import net.hordeslop.frankentile.core.model.EditorSplitDragResult
import net.hordeslop.frankentile.core.model.stepEditorSplitDrag

/**
 * Two-column workspace container with a draggable vertical divider supporting a soft edge
 * detent ([EDITOR_SPLIT_SOFT_LOW] / [EDITOR_SPLIT_SOFT_HIGH]). Dragging past the detent
 * invokes [onCollapseToSingleColumn] rather than blocking movement; double-tap resets to
 * [defaultFraction].
 */
@Composable
fun FtDraggableColumnSplit(
    splitFraction: Float?,
    defaultFraction: Float,
    onSplitFractionChange: (Float?) -> Unit,
    onCollapseToSingleColumn: () -> Unit,
    modifier: Modifier = Modifier,
    leftContent: @Composable (Modifier) -> Unit,
    rightContent: @Composable (Modifier) -> Unit,
) {
    val skin = LocalFrankenTileSkin.current
    val density = LocalDensity.current
    val effectiveSaved = (splitFraction ?: defaultFraction).coerceIn(EDITOR_SPLIT_SOFT_LOW, EDITOR_SPLIT_SOFT_HIGH)
    var displayFraction by remember(effectiveSaved) { mutableFloatStateOf(effectiveSaved) }
    var rawFraction by remember(effectiveSaved) { mutableFloatStateOf(effectiveSaved) }
    var stuckAtEdge by remember { mutableStateOf(false) }

    val latestOnChange by rememberUpdatedState(onSplitFractionChange)
    val latestOnCollapse by rememberUpdatedState(onCollapseToSingleColumn)

    val handleWidthDp = if (skin.capabilities.usesBeveledBorders) 8.dp else 12.dp

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val totalWidthPx = with(density) { (maxWidth - handleWidthDp).coerceAtLeast(1.dp).toPx() }
        Row(modifier = Modifier.fillMaxWidth()) {
            leftContent(Modifier.weight(displayFraction.coerceIn(0.05f, 0.95f)))

            val barColor = when {
                stuckAtEdge -> skin.palette.warning
                skin.capabilities.usesBeveledBorders -> skin.palette.surface
                else -> skin.palette.outlineVariant
            }
            Box(
                modifier = Modifier
                    .width(handleWidthDp)
                    .fillMaxHeight()
                    .testTag("editor_column_splitter")
                    .semantics { contentDescription = "Resize editor columns; double-tap to reset" }
                    .pointerHoverIcon(PointerIcon.Hand)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                displayFraction = defaultFraction
                                rawFraction = defaultFraction
                                stuckAtEdge = false
                                latestOnChange(null)
                            },
                        )
                    }
                    .pointerInput(totalWidthPx) {
                        var collapsedInGesture = false
                        detectHorizontalDragGestures(
                            onDragStart = {
                                collapsedInGesture = false
                                rawFraction = displayFraction
                            },
                            onDragEnd = {
                                stuckAtEdge = false
                                if (!collapsedInGesture) {
                                    latestOnChange(displayFraction)
                                }
                            },
                            onDragCancel = {
                                stuckAtEdge = false
                                rawFraction = displayFraction
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                if (collapsedInGesture) return@detectHorizontalDragGestures
                                change.consume()
                                val deltaFraction = dragAmount / totalWidthPx
                                when (val next = stepEditorSplitDrag(rawFraction, deltaFraction)) {
                                    is EditorSplitDragResult.SplitUpdate -> {
                                        displayFraction = next.displayFraction
                                        rawFraction = next.rawFraction
                                        stuckAtEdge = next.stuckAtEdge
                                    }
                                    EditorSplitDragResult.CollapseToSingleColumn -> {
                                        collapsedInGesture = true
                                        stuckAtEdge = false
                                        latestOnCollapse()
                                    }
                                }
                            },
                        )
                    }
                    .then(
                        if (skin.capabilities.usesBeveledBorders) {
                            Modifier.background(barColor).win32ThinRaised(skin.palette)
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (!skin.capabilities.usesBeveledBorders) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(36.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (stuckAtEdge) skin.palette.warning else skin.palette.outline),
                    )
                } else {
                    Win32EtchedVerticalSeparator(palette = skin.palette, height = 28.dp)
                }
            }

            rightContent(Modifier.weight((1f - displayFraction).coerceIn(0.05f, 0.95f)))
        }
    }
}
