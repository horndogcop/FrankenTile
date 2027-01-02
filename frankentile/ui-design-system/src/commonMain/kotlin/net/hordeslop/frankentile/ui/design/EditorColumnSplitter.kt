// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.hoverable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.EDITOR_SPLIT_MAX_DRAG_FRACTION
import net.hordeslop.frankentile.core.model.EDITOR_SPLIT_MIN_DRAG_FRACTION
import net.hordeslop.frankentile.core.model.EDITOR_SPLIT_SOFT_HIGH
import net.hordeslop.frankentile.core.model.EDITOR_SPLIT_SOFT_LOW
import net.hordeslop.frankentile.core.model.EditorSplitDragResult
import net.hordeslop.frankentile.core.model.resolveEditorSplitRelease
import net.hordeslop.frankentile.core.model.stepEditorSplitDrag

/**
 * Two-column workspace container with a draggable vertical divider supporting live resizing
 * and a 25% collapse threshold ([EDITOR_SPLIT_SOFT_LOW] / [EDITOR_SPLIT_SOFT_HIGH]).
 *
 * Drag deltas are computed in root coordinates so moving the divider inside the [Row] never
 * oscillates against the handle's own local coordinate origin. Users can drag visually past
 * 25% with warning feedback; releasing past 25% invokes [onCollapseToSingleColumn], while
 * dragging back inside 25%–75% before release cancels collapse. Double-tap resets to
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
    var inCollapseZone by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var handleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val hoverSource = remember { MutableInteractionSource() }
    val isHovered by hoverSource.collectIsHoveredAsState()

    val latestOnChange by rememberUpdatedState(onSplitFractionChange)
    val latestOnCollapse by rememberUpdatedState(onCollapseToSingleColumn)

    val isBeveled = skin.capabilities.usesBeveledBorders
    val handleWidthDp = if (isBeveled) 10.dp else 14.dp

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val totalWidthPx = with(density) { (maxWidth - handleWidthDp).coerceAtLeast(1.dp).toPx() }
        Row(modifier = Modifier.fillMaxSize()) {
            leftContent(Modifier.weight(displayFraction.coerceIn(EDITOR_SPLIT_MIN_DRAG_FRACTION, EDITOR_SPLIT_MAX_DRAG_FRACTION)))

            val activeHighlight = isDragging || isHovered
            val barColor = when {
                inCollapseZone -> skin.palette.warning
                isDragging -> skin.palette.accent
                isBeveled -> skin.palette.surface
                isHovered -> skin.palette.accent.copy(alpha = 0.14f)
                else -> skin.palette.outlineVariant.copy(alpha = 0f)
            }
            Box(
                modifier = Modifier
                    .width(handleWidthDp)
                    .fillMaxHeight()
                    .testTag("editor_column_splitter")
                    .hoverable(hoverSource)
                    .onGloballyPositioned { handleCoords = it }
                    .semantics {
                        contentDescription = "Resize editor columns; double-tap to reset"
                        stateDescription = when {
                            inCollapseZone -> "Collapse zone: release to switch to single column"
                            isDragging -> "Resizing columns"
                            else -> "Two-column split"
                        }
                    }
                    .pointerHoverIcon(PointerIcon.Hand)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                displayFraction = defaultFraction
                                inCollapseZone = false
                                isDragging = false
                                latestOnChange(null)
                            },
                        )
                    }
                    .pointerInput(totalWidthPx) {
                        var dragStartFraction = displayFraction
                        var dragStartRootX = Float.NaN
                        detectHorizontalDragGestures(
                            onDragStart = { startOffset ->
                                isDragging = true
                                dragStartFraction = displayFraction
                                dragStartRootX = handleCoords?.takeIf { it.isAttached }?.localToRoot(startOffset)?.x ?: Float.NaN
                                inCollapseZone = displayFraction < EDITOR_SPLIT_SOFT_LOW || displayFraction > EDITOR_SPLIT_SOFT_HIGH
                            },
                            onDragEnd = {
                                isDragging = false
                                dragStartRootX = Float.NaN
                                when (resolveEditorSplitRelease(displayFraction)) {
                                    EditorSplitDragResult.CollapseToSingleColumn -> {
                                        inCollapseZone = false
                                        latestOnCollapse()
                                    }
                                    is EditorSplitDragResult.SplitUpdate -> {
                                        inCollapseZone = false
                                        latestOnChange(displayFraction)
                                    }
                                }
                            },
                            onDragCancel = {
                                isDragging = false
                                dragStartRootX = Float.NaN
                                inCollapseZone = false
                                displayFraction = effectiveSaved
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                val coords = handleCoords
                                val deltaFraction = if (coords != null && coords.isAttached) {
                                    val currentRootX = coords.localToRoot(change.position).x
                                    if (!dragStartRootX.isNaN() && currentRootX != dragStartRootX) {
                                        (currentRootX - dragStartRootX) / totalWidthPx
                                    } else {
                                        dragStartRootX = currentRootX - dragAmount
                                        dragAmount / totalWidthPx
                                    }
                                } else {
                                    (displayFraction - dragStartFraction) + (dragAmount / totalWidthPx)
                                }
                                val next = stepEditorSplitDrag(dragStartFraction, deltaFraction)
                                displayFraction = next.displayFraction
                                inCollapseZone = next.inCollapseZone
                            },
                        )
                    }
                    .then(
                        if (isBeveled) {
                            Modifier.background(
                                when {
                                    inCollapseZone -> skin.palette.warning
                                    isDragging -> skin.palette.accent.copy(alpha = 0.25f)
                                    else -> skin.palette.surface
                                },
                            ).then(
                                when {
                                    inCollapseZone -> Modifier.win32ThinSunken(skin.palette)
                                    isDragging -> Modifier.win32RaisedBevel(skin.palette)
                                    else -> Modifier.win32ThinRaised(skin.palette)
                                },
                            )
                        } else {
                            Modifier.background(
                                barColor.copy(
                                    alpha = when {
                                        inCollapseZone -> 0.24f
                                        isDragging -> 0.20f
                                        isHovered -> 0.14f
                                        else -> 0f
                                    },
                                ),
                            )
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (!isBeveled) {
                    Box(
                        modifier = Modifier
                            .width(if (activeHighlight) 6.dp else 4.dp)
                            .height(if (isDragging) 48.dp else 36.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(
                                when {
                                    inCollapseZone -> skin.palette.warning
                                    isDragging -> skin.palette.accent
                                    isHovered -> skin.palette.ink.copy(alpha = 0.7f)
                                    else -> skin.palette.outline
                                },
                            ),
                    )
                } else {
                    Win32EtchedVerticalSeparator(
                        palette = skin.palette,
                        height = if (isDragging) 36.dp else 28.dp,
                    )
                }
            }

            rightContent(Modifier.weight((1f - displayFraction).coerceIn(EDITOR_SPLIT_MIN_DRAG_FRACTION, EDITOR_SPLIT_MAX_DRAG_FRACTION)))
        }

        if (inCollapseZone && isDragging) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
                    .testTag("editor_splitter_collapse_hint")
                    .then(
                        if (isBeveled) {
                            Modifier
                                .background(skin.palette.warning)
                                .win32ThinRaised(skin.palette)
                        } else {
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(skin.palette.warning)
                        },
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "Release to switch to single column",
                    style = MaterialTheme.typography.labelSmall,
                    color = skin.palette.ink,
                )
            }
        }
    }
}
