// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Live single-item status pane values pushed by the active shell so Classic Win32
 * renders 7 discrete fixed-width sunken panes (`Status`, `Job Name`, `Current Size`,
 * `New Size`, `Tile Count`, `User ID`, `Kudos`) without packing unrelated fields together.
 */
@Immutable
data class FrankenTileShellStatus(
    val statusText: String = "Ready",
    val jobNameText: String = "—",
    val currentSizeText: String = "—",
    val newSizeText: String = "—",
    val tileCountText: String = "—",
    val userIdText: String = "Anonymous",
    val kudosText: String = "—",
    val dimensionsText: String = "No image loaded",
)

/** Discrete single-item panes rendered in [ClassicWin32SkinRenderer]'s bottom status bar. */
enum class Win32StatusPane(
    val testTag: String,
    val fixedWidth: Dp,
) {
    STATUS("win32_status_pane_status", 84.dp),
    JOB_NAME("win32_status_pane_job_name", 140.dp),
    CURRENT_SIZE("win32_status_pane_current_size", 96.dp),
    NEW_SIZE("win32_status_pane_new_size", 96.dp),
    TILE_COUNT("win32_status_pane_tile_count", 88.dp),
    USER_ID("win32_status_pane_user_id", 128.dp),
    KUDOS("win32_status_pane_kudos", 92.dp),
}

private val WIN32_STATUS_DROP_ORDER = listOf(
    Win32StatusPane.TILE_COUNT,
    Win32StatusPane.CURRENT_SIZE,
    Win32StatusPane.NEW_SIZE,
    Win32StatusPane.JOB_NAME,
    Win32StatusPane.USER_ID,
    Win32StatusPane.KUDOS,
)

/**
 * Returns the subset of [Win32StatusPane] entries (preserving display order) that fit cleanly
 * inside [availableWidthDp] without wrapping or crushing high-priority panes.
 */
fun resolveVisibleWin32StatusPanes(
    availableWidthDp: Float,
    showResizeGrip: Boolean,
): List<Win32StatusPane> {
    val gapDp = 2f
    val gripDp = if (showResizeGrip) 18f else 0f
    val active = Win32StatusPane.entries.toMutableList()
    fun totalWidth(): Float {
        if (active.isEmpty()) return gripDp
        val panesWidth = active.sumOf { it.fixedWidth.value.toDouble() }.toFloat()
        val gaps = gapDp * active.size
        return panesWidth + gaps + gripDp
    }
    for (candidate in WIN32_STATUS_DROP_ORDER) {
        if (totalWidth() <= availableWidthDp) break
        if (active.size > 1) {
            active.remove(candidate)
        }
    }
    return active
}

val LocalFrankenTileShellStatus = compositionLocalOf { FrankenTileShellStatus() }

/** Tracks active modal dialog count so the main window titlebar turns inactive automatically. */
val LocalWin32ActiveDialogCount = compositionLocalOf<MutableIntState?> { null }

/** Whether the top-level main window currently renders in Active Win32 caption state. */
val LocalWin32MainWindowActive = compositionLocalOf { true }

/** Provides modal-dialog and window-focus tracking for authentic Win32 active/inactive titlebars. */
@Composable
fun ProvideWin32WindowFocusState(content: @Composable () -> Unit) {
    val activeDialogCount = remember { mutableIntStateOf(0) }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val mainWindowActive = windowFocused && activeDialogCount.intValue == 0
    CompositionLocalProvider(
        LocalWin32ActiveDialogCount provides activeDialogCount,
        LocalWin32MainWindowActive provides mainWindowActive,
        content = content,
    )
}

/** Marks a composed scope (such as a modal dialog) as owning focus, dimming the parent titlebar. */
@Composable
fun Win32ModalFocusScope(content: @Composable () -> Unit) {
    val counter = LocalWin32ActiveDialogCount.current
    DisposableEffect(counter) {
        if (counter != null) {
            counter.intValue += 1
        }
        onDispose {
            if (counter != null) {
                counter.intValue = (counter.intValue - 1).coerceAtLeast(0)
            }
        }
    }
    content()
}

/** Classic Win32 2-layer raised bevel (`0.dp` corners, optional default-button outer ring). */
fun Modifier.win32RaisedBevel(
    palette: FrankenTilePalette,
    isDefault: Boolean = false,
): Modifier = drawWithContent {
    drawContent()
    val px = 1.dp.toPx()
    val inset = if (isDefault) px else 0f
    if (isDefault) {
        drawRect(
            color = palette.sunkenDarkShadow,
            topLeft = Offset.Zero,
            size = size,
            style = Stroke(width = px),
        )
    }
    val w = size.width
    val h = size.height
    // Outer top & left: Highlight
    drawLine(palette.raisedHighlight, Offset(inset, inset + px / 2f), Offset(w - inset, inset + px / 2f), px)
    drawLine(palette.raisedHighlight, Offset(inset + px / 2f, inset), Offset(inset + px / 2f, h - inset), px)
    // Inner top & left: Light Face
    drawLine(palette.raisedLight, Offset(inset + px, inset + px * 1.5f), Offset(w - inset - px, inset + px * 1.5f), px)
    drawLine(palette.raisedLight, Offset(inset + px * 1.5f, inset + px), Offset(inset + px * 1.5f, h - inset - px), px)
    // Outer bottom & right: Dark Shadow
    drawLine(palette.sunkenDarkShadow, Offset(inset, h - inset - px / 2f), Offset(w - inset, h - inset - px / 2f), px)
    drawLine(palette.sunkenDarkShadow, Offset(w - inset - px / 2f, inset), Offset(w - inset - px / 2f, h - inset), px)
    // Inner bottom & right: Inner Shadow
    drawLine(palette.sunkenShadow, Offset(inset + px, h - inset - px * 1.5f), Offset(w - inset - px, h - inset - px * 1.5f), px)
    drawLine(palette.sunkenShadow, Offset(w - inset - px * 1.5f, inset + px), Offset(w - inset - px * 1.5f, h - inset - px), px)
}

/**
 * Classic Win32 2-layer raised bevel for Property Sheet bodies directly beneath a `Win32TabBarStrip`.
 * Leaves the top border open across `[activeTabStartPx + 1.dp, activeTabEndPx - 2.dp]` so the active
 * tab merges flush into the sheet face with no double-line highlight seam underneath it.
 * Falls back cleanly to a full raised top bevel when active tab bounds are null or clipped out.
 */
fun Modifier.win32PropertySheetBevel(
    palette: FrankenTilePalette,
    activeTabStartPx: Float? = null,
    activeTabEndPx: Float? = null,
): Modifier = drawWithContent {
    drawContent()
    val px = 1.dp.toPx()
    val w = size.width
    val h = size.height
    val (gapStart, gapEnd) = if (
        activeTabStartPx != null &&
        activeTabEndPx != null &&
        (activeTabEndPx - activeTabStartPx) > px * 4f &&
        activeTabEndPx > 0f &&
        activeTabStartPx < w
    ) {
        (activeTabStartPx + px).coerceIn(0f, w) to (activeTabEndPx - px * 2f).coerceIn(0f, w)
    } else {
        null to null
    }

    if (gapStart != null && gapEnd != null && gapEnd > gapStart) {
        // Left of active tab
        if (gapStart > 0f) {
            drawLine(palette.raisedHighlight, Offset(0f, px / 2f), Offset(gapStart, px / 2f), px)
            if (gapStart > px) {
                drawLine(palette.raisedLight, Offset(px, px * 1.5f), Offset(gapStart, px * 1.5f), px)
            }
        }
        // Right of active tab
        if (gapEnd < w) {
            drawLine(palette.raisedHighlight, Offset(gapEnd, px / 2f), Offset(w - px, px / 2f), px)
            drawLine(palette.raisedLight, Offset(gapEnd, px * 1.5f), Offset(w - px, px * 1.5f), px)
        }
        // Open seam fill ensuring no underlying border bleeds between tab and sheet body
        drawLine(palette.surface, Offset(gapStart, px / 2f), Offset(gapEnd, px / 2f), px)
        drawLine(palette.surface, Offset(gapStart, px * 1.5f), Offset(gapEnd, px * 1.5f), px)
    } else {
        drawLine(palette.raisedHighlight, Offset(0f, px / 2f), Offset(w, px / 2f), px)
        drawLine(palette.raisedLight, Offset(px, px * 1.5f), Offset(w - px, px * 1.5f), px)
    }

    // Left bevel: Highlight outer, Light inner
    drawLine(palette.raisedHighlight, Offset(px / 2f, 0f), Offset(px / 2f, h), px)
    drawLine(palette.raisedLight, Offset(px * 1.5f, px), Offset(px * 1.5f, h - px), px)
    // Bottom & Right bevel: Dark Shadow outer, Inner Shadow inner
    drawLine(palette.sunkenDarkShadow, Offset(0f, h - px / 2f), Offset(w, h - px / 2f), px)
    drawLine(palette.sunkenDarkShadow, Offset(w - px / 2f, 0f), Offset(w - px / 2f, h), px)
    drawLine(palette.sunkenShadow, Offset(px, h - px * 1.5f), Offset(w - px, h - px * 1.5f), px)
    drawLine(palette.sunkenShadow, Offset(w - px * 1.5f, px), Offset(w - px * 1.5f, h - px), px)
}

/** Classic Win32 2-layer sunken bevel for Edit inputs, ComboBoxes, PreviewWell, and ListView panes. */
fun Modifier.win32SunkenBevel(palette: FrankenTilePalette): Modifier = drawWithContent {
    drawContent()
    val px = 1.dp.toPx()
    val w = size.width
    val h = size.height
    // Outer top & left: Inner Shadow
    drawLine(palette.sunkenShadow, Offset(0f, px / 2f), Offset(w, px / 2f), px)
    drawLine(palette.sunkenShadow, Offset(px / 2f, 0f), Offset(px / 2f, h), px)
    // Inner top & left: Dark Shadow
    drawLine(palette.sunkenDarkShadow, Offset(px, px * 1.5f), Offset(w - px, px * 1.5f), px)
    drawLine(palette.sunkenDarkShadow, Offset(px * 1.5f, px), Offset(px * 1.5f, h - px), px)
    // Outer bottom & right: Highlight
    drawLine(palette.raisedHighlight, Offset(0f, h - px / 2f), Offset(w, h - px / 2f), px)
    drawLine(palette.raisedHighlight, Offset(w - px / 2f, 0f), Offset(w - px / 2f, h), px)
    // Inner bottom & right: Light Face
    drawLine(palette.raisedLight, Offset(px, h - px * 1.5f), Offset(w - px, h - px * 1.5f), px)
    drawLine(palette.raisedLight, Offset(w - px * 1.5f, px), Offset(w - px * 1.5f, h - px), px)
}

/** Pressed Win32 command button border (flattened 1dp DarkShadow/Shadow frame). */
fun Modifier.win32PressedBevel(palette: FrankenTilePalette): Modifier = drawWithContent {
    drawContent()
    val px = 1.dp.toPx()
    drawRect(
        color = palette.sunkenDarkShadow,
        topLeft = Offset(px / 2f, px / 2f),
        size = Size((size.width - px).coerceAtLeast(0f), (size.height - px).coerceAtLeast(0f)),
        style = Stroke(width = px),
    )
    if (size.width > px * 3f && size.height > px * 3f) {
        drawRect(
            color = palette.sunkenShadow,
            topLeft = Offset(px * 1.5f, px * 1.5f),
            size = Size((size.width - px * 3f).coerceAtLeast(0f), (size.height - px * 3f).coerceAtLeast(0f)),
            style = Stroke(width = px),
        )
    }
}

/** 1dp thin raised bevel for hovered flat toolbar buttons and scrollbar thumbs. */
fun Modifier.win32ThinRaised(palette: FrankenTilePalette): Modifier = drawWithContent {
    drawContent()
    val px = 1.dp.toPx()
    val w = size.width
    val h = size.height
    drawLine(palette.raisedHighlight, Offset(0f, px / 2f), Offset(w, px / 2f), px)
    drawLine(palette.raisedHighlight, Offset(px / 2f, 0f), Offset(px / 2f, h), px)
    drawLine(palette.sunkenShadow, Offset(0f, h - px / 2f), Offset(w, h - px / 2f), px)
    drawLine(palette.sunkenShadow, Offset(w - px / 2f, 0f), Offset(w - px / 2f, h), px)
}

/** 1dp thin sunken bevel for StatusBar panes, pressed flat toolbar buttons, and inset readouts. */
fun Modifier.win32ThinSunken(palette: FrankenTilePalette): Modifier = drawWithContent {
    drawContent()
    val px = 1.dp.toPx()
    val w = size.width
    val h = size.height
    drawLine(palette.sunkenShadow, Offset(0f, px / 2f), Offset(w, px / 2f), px)
    drawLine(palette.sunkenShadow, Offset(px / 2f, 0f), Offset(px / 2f, h), px)
    drawLine(palette.raisedHighlight, Offset(0f, h - px / 2f), Offset(w, h - px / 2f), px)
    drawLine(palette.raisedHighlight, Offset(w - px / 2f, 0f), Offset(w - px / 2f, h), px)
}

/**
 * Classic Win32 2dp etched groove border for read-only inset containers (statistics panels,
 * info wells, license viewers, and read-only banners), keeping them visually distinct from
 * editable `BasicTextField` inputs that use `windowBackground` + [win32SunkenBevel].
 */
fun Modifier.win32EtchedFrame(palette: FrankenTilePalette): Modifier = drawWithContent {
    drawContent()
    val px = 1.dp.toPx()
    val w = size.width
    val h = size.height
    drawRect(
        color = palette.sunkenShadow,
        topLeft = Offset(px / 2f, px / 2f),
        size = Size((w - px).coerceAtLeast(0f), (h - px).coerceAtLeast(0f)),
        style = Stroke(width = px),
    )
    if (w > px * 3f && h > px * 3f) {
        drawRect(
            color = palette.raisedHighlight,
            topLeft = Offset(px * 1.5f, px * 1.5f),
            size = Size((w - px * 3f).coerceAtLeast(0f), (h - px * 3f).coerceAtLeast(0f)),
            style = Stroke(width = px),
        )
    }
}

/** Semantic Win32 surface role separating editable inputs from read-only inset containers. */
internal enum class Win32InsetSurfaceRole {
    EDITABLE_INPUT,
    INFO_BANNER,
    ERROR_BANNER,
    READ_ONLY_WELL,
}

/** Border treatment associated with a [Win32InsetSurfaceRole]. */
internal enum class Win32InsetBorderKind {
    DEEP_SUNKEN,
    THIN_SUNKEN,
    ETCHED,
    ERROR_ETCHED,
}

@Immutable
internal data class Win32SurfaceStyle(
    val background: Color,
    val borderKind: Win32InsetBorderKind,
)

/**
 * Resolves the background fill and bevel/border treatment for Classic Win32 inset surfaces.
 * Editable inputs retain `windowBackground` with a 2-layer [win32SunkenBevel]; read-only
 * statistics cards, license viewers, and banners use `surface` / `surfaceVariant` with etched
 * or thin recessed borders so users never mistake static readouts for editable text fields.
 */
internal fun resolveWin32SurfaceStyle(
    role: Win32InsetSurfaceRole,
    palette: FrankenTilePalette,
): Win32SurfaceStyle = when (role) {
    Win32InsetSurfaceRole.EDITABLE_INPUT -> Win32SurfaceStyle(
        background = palette.windowBackground,
        borderKind = Win32InsetBorderKind.DEEP_SUNKEN,
    )
    Win32InsetSurfaceRole.INFO_BANNER -> Win32SurfaceStyle(
        background = palette.surfaceVariant,
        borderKind = Win32InsetBorderKind.THIN_SUNKEN,
    )
    Win32InsetSurfaceRole.ERROR_BANNER -> Win32SurfaceStyle(
        background = palette.surface,
        borderKind = Win32InsetBorderKind.ERROR_ETCHED,
    )
    Win32InsetSurfaceRole.READ_ONLY_WELL -> Win32SurfaceStyle(
        background = palette.surfaceVariant,
        borderKind = Win32InsetBorderKind.ETCHED,
    )
}

/** 1dp dotted Win32 keyboard focus rectangle inset inside buttons, tabs, or trackbars. */
fun Modifier.win32FocusRect(
    color: Color,
    inset: Dp = 3.dp,
): Modifier = drawWithContent {
    drawContent()
    val px = 1.dp.toPx()
    val pad = inset.toPx()
    val dash = PathEffect.dashPathEffect(floatArrayOf(px, px * 1.5f), 0f)
    if (size.width > pad * 2f + px && size.height > pad * 2f + px) {
        drawRect(
            color = color,
            topLeft = Offset(pad, pad),
            size = Size(size.width - pad * 2f, size.height - pad * 2f),
            style = Stroke(width = px, pathEffect = dash),
        )
    }
}

/** Classic Win32 alternating 1px checkerboard dithered scrollbar track. */
fun Modifier.win32DitheredTrack(palette: FrankenTilePalette): Modifier = drawBehind {
    drawRect(color = palette.surface)
    val step = 2.dp.toPx().coerceAtLeast(2f)
    val cols = (size.width / step).toInt() + 1
    val rows = (size.height / step).toInt() + 1
    val dotSize = Size(step, step)
    for (r in 0 until rows) {
        val startC = r % 2
        var c = startC
        while (c < cols) {
            drawRect(
                color = palette.raisedHighlight.copy(alpha = 0.7f),
                topLeft = Offset(c * step, r * step),
                size = dotSize,
            )
            c += 2
        }
    }
}

/**
 * Renders text whose layout slot always reserves [reservedWeight] advance width so toggling
 * between Normal and SemiBold/Bold on active, default, or selected controls never resizes
 * Win32 buttons, option rows, tabs, or toolbar items.
 */
@Composable
internal fun Win32StableWeightText(
    text: String,
    style: TextStyle,
    enabled: Boolean,
    enabledColor: Color,
    palette: FrankenTilePalette,
    fontWeight: FontWeight,
    reservedWeight: FontWeight = FontWeight.Bold,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = style.copy(fontWeight = reservedWeight),
            color = Color.Transparent,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics {},
        )
        Win32EmbossedText(
            text = text,
            style = style,
            enabled = enabled,
            enabledColor = enabledColor,
            palette = palette,
            fontWeight = fontWeight,
        )
    }
}

/** Authentic 2-pass Win32 disabled engraved text (`disabledHighlight` offset under `disabledInk`). */
@Composable
fun Win32EmbossedText(
    text: String,
    style: TextStyle,
    enabled: Boolean,
    enabledColor: Color,
    palette: FrankenTilePalette,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    fontWeight: FontWeight? = null,
) {
    if (enabled) {
        Text(
            text = text,
            style = style,
            color = enabledColor,
            maxLines = maxLines,
            overflow = overflow,
            fontWeight = fontWeight,
            modifier = modifier,
        )
    } else {
        Box(modifier = modifier) {
            Text(
                text = text,
                style = style,
                color = palette.disabledHighlight,
                maxLines = maxLines,
                overflow = overflow,
                fontWeight = fontWeight,
                modifier = Modifier.offset(x = 1.dp, y = 1.dp),
            )
            Text(
                text = text,
                style = style,
                color = palette.disabledInk,
                maxLines = maxLines,
                overflow = overflow,
                fontWeight = fontWeight,
            )
        }
    }
}

/** Horizontal etched 2dp groove divider. */
@Composable
fun Win32EtchedHorizontalDivider(
    palette: FrankenTilePalette,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.fillMaxWidth().height(2.dp)) {
        val px = 1.dp.toPx()
        drawLine(palette.sunkenShadow, Offset(0f, px / 2f), Offset(size.width, px / 2f), px)
        drawLine(palette.raisedHighlight, Offset(0f, px * 1.5f), Offset(size.width, px * 1.5f), px)
    }
}

/** Vertical etched 2dp groove separator for classic Win32 toolbars. */
@Composable
fun Win32EtchedVerticalSeparator(
    palette: FrankenTilePalette,
    height: Dp = 20.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.width(2.dp).height(height)) {
        val px = 1.dp.toPx()
        drawLine(palette.sunkenShadow, Offset(px / 2f, 0f), Offset(px / 2f, size.height), px)
        drawLine(palette.raisedHighlight, Offset(px * 1.5f, 0f), Offset(px * 1.5f, size.height), px)
    }
}

/** Classic Win32 horizontal gradient titlebar with app icon and chiseled caption buttons. */
@Composable
fun Win32TitleBar(
    title: String,
    active: Boolean,
    palette: FrankenTilePalette,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    showWindowButtons: Boolean = false,
    onCloseClick: (() -> Unit)? = null,
    height: Dp = 22.dp,
) {
    val startColor = if (active) palette.activeTitleStart else palette.inactiveTitleStart
    val endColor = if (active) palette.activeTitleEnd else palette.inactiveTitleEnd
    val textColor = if (active) palette.activeTitleText else palette.inactiveTitleText

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(Brush.horizontalGradient(listOf(startColor, endColor)))
            .padding(horizontal = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = title,
            style = win32TextStyle(
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Bold,
            ),
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            if (showWindowButtons) {
                Win32CaptionButton(glyph = Win32CaptionGlyph.MINIMIZE, palette = palette, contentDescription = "Minimize", enabled = false, onClick = {})
                Win32CaptionButton(glyph = Win32CaptionGlyph.MAXIMIZE, palette = palette, contentDescription = "Maximize", enabled = false, onClick = {})
            }
            if (onCloseClick != null) {
                Win32CaptionButton(glyph = Win32CaptionGlyph.CLOSE, palette = palette, contentDescription = "Close", enabled = true, onClick = onCloseClick)
            } else if (showWindowButtons) {
                // Visual-only Close caption button on main chrome; functional wiring deferred to #179.
                Win32CaptionButton(glyph = Win32CaptionGlyph.CLOSE, palette = palette, contentDescription = "Close", enabled = false, onClick = {})
            }
        }
    }
}

private enum class Win32CaptionGlyph { MINIMIZE, MAXIMIZE, CLOSE }

@Immutable
internal data class Win32CaptionButtonColors(
    val face: Color,
    val glyph: Color,
    val disabledEtch: Color,
)

/**
 * Resolves high-contrast face/glyph colors for Win32 caption buttons.
 * Light mode preserves the classic silver bevel face (`#C0C0C0`) with dark ink and a crisp
 * white etched disabled shadow. Dark mode uses a raised slate-chrome face (`surfaceVariant`)
 * so both active and disabled glyphs remain legible without clashing against the dark titlebar.
 */
internal fun resolveWin32CaptionButtonColors(
    palette: FrankenTilePalette,
    enabled: Boolean,
): Win32CaptionButtonColors {
    val isDarkChrome = palette.surface.luminance() < 0.5f
    return if (isDarkChrome) {
        Win32CaptionButtonColors(
            face = palette.surfaceVariant,
            glyph = if (enabled) palette.ink else palette.secondaryInk,
            disabledEtch = palette.sunkenDarkShadow,
        )
    } else {
        Win32CaptionButtonColors(
            face = palette.surface,
            glyph = if (enabled) palette.ink else palette.disabledInk,
            disabledEtch = palette.disabledHighlight,
        )
    }
}

private fun DrawScope.drawWin32CaptionGlyph(
    glyph: Win32CaptionGlyph,
    color: Color,
    origin: Offset = Offset.Zero,
) {
    val s = 1.dp.toPx()
    val w = size.width
    val h = size.height
    val ox = origin.x
    val oy = origin.y
    when (glyph) {
        Win32CaptionGlyph.MINIMIZE -> {
            drawRect(color, Offset(ox + 1f, oy + h - s * 2f), Size(w - 2f, s * 1.6f))
        }
        Win32CaptionGlyph.MAXIMIZE -> {
            drawRect(color, Offset(ox, oy), Size(w, s * 2f))
            drawRect(color, Offset(ox, oy), Size(w, h), style = Stroke(width = s))
        }
        Win32CaptionGlyph.CLOSE -> {
            drawLine(color, Offset(ox, oy), Offset(ox + w, oy + h), s * 1.5f)
            drawLine(color, Offset(ox + w, oy), Offset(ox, oy + h), s * 1.5f)
        }
    }
}

@Composable
private fun Win32CaptionButton(
    glyph: Win32CaptionGlyph,
    palette: FrankenTilePalette,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val bevelModifier = if (pressed && enabled) {
        Modifier.win32PressedBevel(palette)
    } else {
        Modifier.win32RaisedBevel(palette)
    }
    val offset = if (pressed && enabled) 1.dp else 0.dp
    val colors = resolveWin32CaptionButtonColors(palette = palette, enabled = enabled)

    Box(
        modifier = Modifier
            .size(width = 16.dp, height = 14.dp)
            .background(colors.face, RoundedCornerShape(0.dp))
            .then(bevelModifier)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                this.contentDescription = contentDescription
                if (!enabled) disabled()
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(8.dp).offset(x = offset, y = offset)) {
            if (!enabled) {
                val etch = 1.dp.toPx()
                drawWin32CaptionGlyph(glyph = glyph, color = colors.disabledEtch, origin = Offset(etch, etch))
            }
            drawWin32CaptionGlyph(glyph = glyph, color = colors.glyph)
        }
    }
}

/** Razor-sharp chiseled directional arrow used by ComboBoxes and classic Win32 scrollbars. */
enum class Win32ArrowDirection { UP, DOWN, LEFT, RIGHT }

@Composable
fun Win32ArrowGlyph(
    direction: Win32ArrowDirection,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            when (direction) {
                Win32ArrowDirection.UP -> {
                    moveTo(w / 2f, h * 0.22f)
                    lineTo(w * 0.85f, h * 0.78f)
                    lineTo(w * 0.15f, h * 0.78f)
                }
                Win32ArrowDirection.DOWN -> {
                    moveTo(w * 0.15f, h * 0.25f)
                    lineTo(w * 0.85f, h * 0.25f)
                    lineTo(w / 2f, h * 0.78f)
                }
                Win32ArrowDirection.LEFT -> {
                    moveTo(w * 0.78f, h * 0.15f)
                    lineTo(w * 0.78f, h * 0.85f)
                    lineTo(w * 0.22f, h / 2f)
                }
                Win32ArrowDirection.RIGHT -> {
                    moveTo(w * 0.22f, h * 0.15f)
                    lineTo(w * 0.78f, h / 2f)
                    lineTo(w * 0.22f, h * 0.85f)
                }
            }
            close()
        }
        drawPath(path = path, color = color)
    }
}

/** Diagonal 3-stripe classic Win32 bottom-right status bar resize grip. */
@Composable
fun Win32ResizeGrip(
    palette: FrankenTilePalette,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(14.dp)) {
        val px = 1.dp.toPx()
        val w = size.width
        val h = size.height
        for (i in 0..2) {
            val dist = (3f + i * 3.5f) * px
            drawLine(palette.sunkenShadow, Offset(w - dist, h), Offset(w, h - dist), px)
            drawLine(palette.raisedHighlight, Offset(w - dist - px, h), Offset(w, h - dist - px), px)
        }
    }
}

/**
 * Classic Win32 horizontal arrow scrollbar with dithered track and draggable raised thumb.
 * [value] is normalized `0f..1f` representing the start offset; [thumbFraction] is `0.08f..1f`.
 */
@Composable
fun Win32ScrollbarHorizontal(
    value: Float,
    thumbFraction: Float,
    onValueChange: (Float) -> Unit,
    onStepBackward: () -> Unit,
    onStepForward: () -> Unit,
    palette: FrankenTilePalette,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val safeThumb = thumbFraction.coerceIn(0.1f, 1f)
    val safeValue = value.coerceIn(0f, 1f)
    Row(
        modifier = modifier.height(16.dp).fillMaxWidth().background(palette.surface),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Win32ScrollArrowButton(
            direction = Win32ArrowDirection.LEFT,
            palette = palette,
            enabled = enabled && safeThumb < 0.999f,
            contentDescription = "Pan left",
            onClick = onStepBackward,
            modifier = Modifier.size(16.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .win32DitheredTrack(palette)
                .pointerInput(enabled, safeThumb) {
                    if (!enabled || safeThumb >= 0.999f) return@pointerInput
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val travel = (size.width * (1f - safeThumb)).coerceAtLeast(1f)
                        onValueChange((safeValue + dragAmount.x / travel).coerceIn(0f, 1f))
                    }
                },
        ) {
            if (safeThumb < 0.999f && enabled) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    val tw = (size.width * safeThumb).coerceAtLeast(14.dp.toPx())
                    val maxX = (size.width - tw).coerceAtLeast(0f)
                    val tx = maxX * safeValue
                    val px = 1.dp.toPx()
                    drawRect(palette.surface, Offset(tx, 0f), Size(tw, size.height))
                    // Raised bevel on thumb
                    drawLine(palette.raisedHighlight, Offset(tx, px / 2f), Offset(tx + tw, px / 2f), px)
                    drawLine(palette.raisedHighlight, Offset(tx + px / 2f, 0f), Offset(tx + px / 2f, size.height), px)
                    drawLine(palette.sunkenDarkShadow, Offset(tx, size.height - px / 2f), Offset(tx + tw, size.height - px / 2f), px)
                    drawLine(palette.sunkenDarkShadow, Offset(tx + tw - px / 2f, 0f), Offset(tx + tw - px / 2f, size.height), px)
                    drawLine(palette.sunkenShadow, Offset(tx + px, size.height - px * 1.5f), Offset(tx + tw - px, size.height - px * 1.5f), px)
                    drawLine(palette.sunkenShadow, Offset(tx + tw - px * 1.5f, px), Offset(tx + tw - px * 1.5f, size.height - px), px)
                }
            }
        }
        Win32ScrollArrowButton(
            direction = Win32ArrowDirection.RIGHT,
            palette = palette,
            enabled = enabled && safeThumb < 0.999f,
            contentDescription = "Pan right",
            onClick = onStepForward,
            modifier = Modifier.size(16.dp),
        )
    }
}

/**
 * Classic Win32 vertical arrow scrollbar with dithered track and draggable raised thumb.
 */
@Composable
fun Win32ScrollbarVertical(
    value: Float,
    thumbFraction: Float,
    onValueChange: (Float) -> Unit,
    onStepBackward: () -> Unit,
    onStepForward: () -> Unit,
    palette: FrankenTilePalette,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val safeThumb = thumbFraction.coerceIn(0.1f, 1f)
    val safeValue = value.coerceIn(0f, 1f)
    androidx.compose.foundation.layout.Column(
        modifier = modifier.width(16.dp).fillMaxHeight().background(palette.surface),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Win32ScrollArrowButton(
            direction = Win32ArrowDirection.UP,
            palette = palette,
            enabled = enabled && safeThumb < 0.999f,
            contentDescription = "Pan up",
            onClick = onStepBackward,
            modifier = Modifier.size(16.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .win32DitheredTrack(palette)
                .pointerInput(enabled, safeThumb) {
                    if (!enabled || safeThumb >= 0.999f) return@pointerInput
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val travel = (size.height * (1f - safeThumb)).coerceAtLeast(1f)
                        onValueChange((safeValue + dragAmount.y / travel).coerceIn(0f, 1f))
                    }
                },
        ) {
            if (safeThumb < 0.999f && enabled) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    val th = (size.height * safeThumb).coerceAtLeast(14.dp.toPx())
                    val maxY = (size.height - th).coerceAtLeast(0f)
                    val ty = maxY * safeValue
                    val px = 1.dp.toPx()
                    drawRect(palette.surface, Offset(0f, ty), Size(size.width, th))
                    drawLine(palette.raisedHighlight, Offset(0f, ty + px / 2f), Offset(size.width, ty + px / 2f), px)
                    drawLine(palette.raisedHighlight, Offset(px / 2f, ty), Offset(px / 2f, ty + th), px)
                    drawLine(palette.sunkenDarkShadow, Offset(0f, ty + th - px / 2f), Offset(size.width, ty + th - px / 2f), px)
                    drawLine(palette.sunkenDarkShadow, Offset(size.width - px / 2f, ty), Offset(size.width - px / 2f, ty + th), px)
                    drawLine(palette.sunkenShadow, Offset(px, ty + th - px * 1.5f), Offset(size.width - px, ty + th - px * 1.5f), px)
                    drawLine(palette.sunkenShadow, Offset(size.width - px * 1.5f, ty + px), Offset(size.width - px * 1.5f, ty + th - px), px)
                }
            }
        }
        Win32ScrollArrowButton(
            direction = Win32ArrowDirection.DOWN,
            palette = palette,
            enabled = enabled && safeThumb < 0.999f,
            contentDescription = "Pan down",
            onClick = onStepForward,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun Win32ScrollArrowButton(
    direction: Win32ArrowDirection,
    palette: FrankenTilePalette,
    enabled: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val bevelMod = if (pressed && enabled) Modifier.win32PressedBevel(palette) else Modifier.win32RaisedBevel(palette)
    val shift = if (pressed && enabled) 1.dp else 0.dp
    Box(
        modifier = modifier
            .background(palette.surface)
            .then(bevelMod)
            .then(
                if (enabled) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Win32ArrowGlyph(
            direction = direction,
            color = if (enabled) palette.ink else palette.disabledInk,
            modifier = Modifier.size(8.dp).offset(x = shift, y = shift),
        )
    }
}

/** Flush Win32 flat toolbar button (`TBSTYLE_FLAT`): raises 1dp on hover, sinks 1dp on press/active. */
@Composable
fun Win32FlatToolbarButton(
    label: String,
    icon: ImageVector?,
    palette: FrankenTilePalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val relief = when {
        !enabled -> Modifier
        pressed || active -> Modifier.win32ThinSunken(palette)
        hovered -> Modifier.win32ThinRaised(palette)
        else -> Modifier
    }
    val shift = if (enabled && (pressed || active)) 1.dp else 0.dp
    Row(
        modifier = modifier
            .height(24.dp)
            .then(relief)
            .background(if (active && !pressed) palette.raisedLight else Color.Transparent)
            .then(
                if (enabled) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) palette.ink else palette.disabledInk,
                modifier = Modifier.size(14.dp).offset(x = shift, y = shift),
            )
        }
        Win32StableWeightText(
            text = label,
            style = win32TextStyle(fontSize = 11.sp, lineHeight = 13.sp),
            enabled = enabled,
            enabledColor = palette.ink,
            palette = palette,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
            reservedWeight = FontWeight.Bold,
            modifier = Modifier.offset(x = shift, y = shift),
        )
    }
}

/**
 * Combo/dropdown list background for [ClassicWin32SkinRenderer.DropdownPopup]. Uses
 * [FrankenTilePalette.windowBackground] (`#FFFFFF` light / `#14171C` dark) rather than menu gray
 * [FrankenTilePalette.surface].
 */
internal fun win32DropdownPopupBackground(palette: FrankenTilePalette): Color = palette.windowBackground
