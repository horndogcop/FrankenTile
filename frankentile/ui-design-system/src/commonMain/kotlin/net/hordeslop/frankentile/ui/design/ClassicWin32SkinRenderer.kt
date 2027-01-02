// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import net.hordeslop.frankentile.core.model.ConfigFeedbackSeverity
import net.hordeslop.frankentile.core.model.EditorTabPlacement
import net.hordeslop.frankentile.core.model.NavigationLayoutMode
import kotlin.math.roundToInt

/**
 * Authentic Windows 95 / 98 / 2000 (Classic Win32) visual skin renderer.
 * Zero rounded corners, zero soft shadows, zero ripples: crisp procedural bevels,
 * etched GroupBoxes, overlapping Property Sheet tabs, pentagonal trackbars,
 * segmented progress bars, square checkboxes, and desktop window chrome.
 */
object ClassicWin32SkinRenderer : FrankenTileSkinRenderer {

    /** Classic Win32 static etched GroupBox with top-left cutout caption breaking the groove. */
    @Composable
    override fun SurfaceContainer(
        modifier: Modifier,
        title: String?,
        subtitle: String?,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        val skin = LocalFrankenTileSkin.current
        val palette = skin.palette
        val topInset = if (!title.isNullOrBlank()) 7.dp else 0.dp

        Box(modifier = modifier.fillMaxWidth()) {
            // Etched groove frame starting beneath the label baseline when titled.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = topInset)
                    .background(palette.surface)
                    .border(1.dp, palette.sunkenShadow)
                    .padding(1.dp)
                    .border(1.dp, palette.raisedHighlight),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 8.dp,
                            end = 8.dp,
                            top = if (!title.isNullOrBlank()) 12.dp else 8.dp,
                            bottom = 6.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(skin.metrics.controlGap),
                ) {
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                            color = palette.secondaryInk,
                        )
                    }
                    content()
                }
            }

            if (!title.isNullOrBlank()) {
                Text(
                    text = title,
                    style = win32TextStyle(
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .background(palette.surface)
                        .padding(horizontal = 4.dp)
                        .semantics { heading() },
                )
            }
        }
    }

    @Composable
    override fun SectionHeader(
        title: String,
        subtitle: String?,
    ) {
        val palette = LocalFrankenTileSkin.current.palette
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = win32TextStyle(fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold),
                color = palette.ink,
                modifier = Modifier.semantics { heading() },
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                    color = palette.secondaryInk,
                )
            }
        }
    }

    @Composable
    override fun Banner(
        message: String,
        isError: Boolean,
        modifier: Modifier,
    ) {
        val skin = LocalFrankenTileSkin.current
        val palette = skin.palette
        val icon = if (isError) skin.icons.error else skin.icons.info
        val accent = if (isError) palette.failed else palette.accent
        val surfaceStyle = resolveWin32SurfaceStyle(
            role = if (isError) Win32InsetSurfaceRole.ERROR_BANNER else Win32InsetSurfaceRole.INFO_BANNER,
            palette = palette,
        )
        val borderMod = if (surfaceStyle.borderKind == Win32InsetBorderKind.ERROR_ETCHED) {
            Modifier.border(1.dp, palette.failed).padding(1.dp).border(1.dp, palette.raisedHighlight)
        } else {
            Modifier.win32ThinSunken(palette)
        }
        Row(
            modifier = modifier
                .fillMaxWidth()
                .background(surfaceStyle.background)
                .then(borderMod)
                .padding(horizontal = 8.dp, vertical = 5.dp)
                .semantics {
                    liveRegion = if (isError) LiveRegionMode.Assertive else LiveRegionMode.Polite
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) palette.failed else palette.ink,
                modifier = Modifier.weight(1f),
            )
        }
    }

    @Composable
    override fun Button(
        label: String,
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
    ) {
        Win32CommandButton(
            label = label,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            isDefault = true,
        )
    }

    @Composable
    override fun OutlinedButton(
        label: String,
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
    ) {
        Win32CommandButton(
            label = label,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            isDefault = false,
        )
    }

    @Composable
    private fun Win32CommandButton(
        label: String,
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
        isDefault: Boolean,
    ) {
        val skin = LocalFrankenTileSkin.current
        val palette = skin.palette
        val interactionSource = remember { MutableInteractionSource() }
        val pressed by interactionSource.collectIsPressedAsState()
        val focused by interactionSource.collectIsFocusedAsState()
        val showPressed = enabled && pressed
        val shift = if (showPressed) 1.dp else 0.dp
        val bevelMod = if (showPressed) {
            Modifier.win32PressedBevel(palette)
        } else {
            Modifier.win32RaisedBevel(palette, isDefault = isDefault && enabled)
        }

        Box(
            modifier = modifier
                .heightIn(min = skin.metrics.buttonMinHeight)
                .background(palette.surface)
                .then(bevelMod)
                .then(if (focused && enabled) Modifier.win32FocusRect(palette.focusRect, inset = 4.dp) else Modifier)
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                )
                .padding(horizontal = 12.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Win32StableWeightText(
                text = label,
                style = win32TextStyle(fontSize = 11.sp, lineHeight = 14.sp),
                enabled = enabled,
                enabledColor = palette.ink,
                palette = palette,
                fontWeight = if (isDefault) FontWeight.SemiBold else FontWeight.Normal,
                reservedWeight = FontWeight.SemiBold,
                modifier = Modifier.offset(x = shift, y = shift),
            )
        }
    }

    @Composable
    override fun IconButton(
        icon: ImageVector,
        contentDescription: String,
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
    ) {
        val skin = LocalFrankenTileSkin.current
        val palette = skin.palette
        val interactionSource = remember { MutableInteractionSource() }
        val pressed by interactionSource.collectIsPressedAsState()
        val focused by interactionSource.collectIsFocusedAsState()
        val showPressed = enabled && pressed
        val shift = if (showPressed) 1.dp else 0.dp
        val bevelMod = if (showPressed) Modifier.win32PressedBevel(palette) else Modifier.win32RaisedBevel(palette)

        Box(
            modifier = modifier
                .size(skin.metrics.buttonMinHeight)
                .background(palette.surface)
                .then(bevelMod)
                .then(if (focused && enabled) Modifier.win32FocusRect(palette.focusRect, inset = 3.dp) else Modifier)
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics { this.contentDescription = contentDescription },
            contentAlignment = Alignment.Center,
        ) {
            if (!enabled) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = palette.disabledHighlight,
                    modifier = Modifier.size(15.dp).offset(x = 1.dp, y = 1.dp),
                )
            }
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) palette.ink else palette.disabledInk,
                modifier = Modifier.size(15.dp).offset(x = shift, y = shift),
            )
        }
    }

    @Composable
    override fun TextButton(
        label: String,
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
    ) {
        val palette = LocalFrankenTileSkin.current.palette
        val interactionSource = remember { MutableInteractionSource() }
        val hovered by interactionSource.collectIsHoveredAsState()
        val pressed by interactionSource.collectIsPressedAsState()
        val relief = when {
            !enabled -> Modifier
            pressed -> Modifier.win32ThinSunken(palette)
            hovered -> Modifier.win32ThinRaised(palette)
            else -> Modifier
        }
        val shift = if (enabled && pressed) 1.dp else 0.dp
        Box(
            modifier = modifier
                .heightIn(min = 24.dp)
                .then(relief)
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                )
                .padding(horizontal = 8.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Win32EmbossedText(
                text = label,
                style = win32TextStyle(fontSize = 11.sp, lineHeight = 14.sp),
                enabled = enabled,
                enabledColor = palette.accent,
                palette = palette,
                modifier = Modifier.offset(x = shift, y = shift),
            )
        }
    }

    /** Square 14dp sunken Win32 checkbox with crisp Canvas checkmark. */
    @Composable
    override fun Switch(
        checked: Boolean,
        onCheckedChange: (Boolean) -> Unit,
        modifier: Modifier,
        enabled: Boolean,
    ) {
        val palette = LocalFrankenTileSkin.current.palette
        val fill = if (enabled) palette.windowBackground else palette.surface
        val checkColor = if (enabled) palette.ink else palette.disabledInk
        Box(
            modifier = modifier
                .size(14.dp)
                .background(fill)
                .win32SunkenBevel(palette)
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Checkbox,
                    onValueChange = onCheckedChange,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Canvas(modifier = Modifier.size(9.dp)) {
                    val px = 1.6.dp.toPx()
                    val w = size.width
                    val h = size.height
                    val path = Path().apply {
                        moveTo(w * 0.1f, h * 0.52f)
                        lineTo(w * 0.4f, h * 0.85f)
                        lineTo(w * 0.92f, h * 0.15f)
                    }
                    drawPath(path, color = checkColor, style = Stroke(width = px))
                }
            }
        }
    }

    /** Circular Win32 sunken radio wells for concise choices, beveled toggle buttons for larger sets. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    override fun OptionRow(
        label: String,
        options: List<FtOptionItem>,
        selectedIndex: Int,
        onSelectIndex: (Int) -> Unit,
        minHeightDp: Int,
        presentation: OptionPresentation,
    ) {
        val skin = LocalFrankenTileSkin.current
        val palette = skin.palette
        val useRadioWells = when (presentation) {
            OptionPresentation.RADIO -> true
            OptionPresentation.TOGGLE_BUTTONS -> false
            OptionPresentation.AUTO -> options.size <= 4 && options.all { it.label.length <= 18 }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = label,
                style = win32TextStyle(fontSize = 11.sp, lineHeight = 13.sp),
                color = palette.secondaryInk,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(if (useRadioWells) 10.dp else 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                options.forEachIndexed { index, option ->
                    val isSelected = index == selectedIndex
                    val interactionSource = remember { MutableInteractionSource() }
                    val focused by interactionSource.collectIsFocusedAsState()

                    if (useRadioWells) {
                        Row(
                            modifier = Modifier
                                .heightIn(min = minHeightDp.dp.coerceAtLeast(24.dp))
                                .then(if (focused && option.enabled) Modifier.win32FocusRect(palette.focusRect, inset = 1.dp) else Modifier)
                                .then(
                                    if (option.enabled) {
                                        Modifier.clickable(
                                            interactionSource = interactionSource,
                                            indication = null,
                                            role = Role.RadioButton,
                                            onClick = { onSelectIndex(index) },
                                        )
                                    } else {
                                        Modifier
                                    },
                                )
                                .padding(horizontal = 2.dp, vertical = 2.dp)
                                .semantics {
                                    this.selected = isSelected
                                    role = Role.RadioButton
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Canvas(modifier = Modifier.size(13.dp)) {
                                val r = size.minDimension / 2f
                                val c = Offset(size.width / 2f, size.height / 2f)
                                drawCircle(
                                    color = if (option.enabled) palette.windowBackground else palette.surface,
                                    radius = r - 1.dp.toPx(),
                                    center = c,
                                )
                                val stroke = 1.dp.toPx()
                                drawArc(palette.sunkenShadow, 135f, 180f, false, style = Stroke(stroke))
                                drawArc(palette.raisedHighlight, 315f, 180f, false, style = Stroke(stroke))
                                if (isSelected) {
                                    drawCircle(
                                        color = if (option.enabled) palette.ink else palette.disabledInk,
                                        radius = 2.4.dp.toPx(),
                                        center = c,
                                    )
                                }
                            }
                            Win32EmbossedText(
                                text = option.label,
                                style = win32TextStyle(fontSize = 11.sp, lineHeight = 13.sp),
                                enabled = option.enabled,
                                enabledColor = palette.ink,
                                palette = palette,
                            )
                        }
                    } else {
                        val pressed by interactionSource.collectIsPressedAsState()
                        val sunken = isSelected || pressed
                        val shift = if (sunken && option.enabled) 1.dp else 0.dp
                        Box(
                            modifier = Modifier
                                .heightIn(min = minHeightDp.dp.coerceAtLeast(24.dp))
                                .background(if (isSelected) palette.raisedLight else palette.surface)
                                .then(if (sunken) Modifier.win32PressedBevel(palette) else Modifier.win32RaisedBevel(palette))
                                .then(if (focused && option.enabled) Modifier.win32FocusRect(palette.focusRect, inset = 3.dp) else Modifier)
                                .then(
                                    if (option.enabled) {
                                        Modifier.clickable(
                                            interactionSource = interactionSource,
                                            indication = null,
                                            role = Role.RadioButton,
                                            onClick = { onSelectIndex(index) },
                                        )
                                    } else {
                                        Modifier
                                    },
                                )
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                .semantics {
                                    this.selected = isSelected
                                    role = Role.RadioButton
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Win32StableWeightText(
                                text = option.label,
                                style = win32TextStyle(fontSize = 11.sp, lineHeight = 13.sp),
                                enabled = option.enabled,
                                enabledColor = palette.ink,
                                palette = palette,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                reservedWeight = FontWeight.Bold,
                                modifier = Modifier.offset(x = shift, y = shift),
                            )
                        }
                    }
                }
            }
        }
    }

    /** Sunken 2-layer Win32 Edit control over windowBackground with rectangular selection colors. */
    @Composable
    override fun LabeledField(
        label: String,
        value: String,
        onValueChange: (String) -> Unit,
        modifier: Modifier,
        placeholder: String?,
        isPassword: Boolean,
        singleLine: Boolean,
        keyboardType: KeyboardType,
        isError: Boolean,
        supportingText: String?,
    ) {
        val skin = LocalFrankenTileSkin.current
        val palette = skin.palette
        var passwordVisible by remember(isPassword) { mutableStateOf(false) }
        val selectionColors = remember(palette.selectionFill) {
            TextSelectionColors(
                handleColor = palette.selectionFill,
                backgroundColor = palette.selectionFill.copy(alpha = 0.35f),
            )
        }

        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = label,
                style = win32TextStyle(fontSize = 11.sp, lineHeight = 13.sp),
                color = if (isError) palette.failed else palette.ink,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 24.dp)
                        .background(palette.windowBackground)
                        .then(
                            if (isError) {
                                Modifier.border(1.dp, palette.failed).padding(1.dp)
                            } else {
                                Modifier.win32SunkenBevel(palette)
                            },
                        )
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty() && !placeholder.isNullOrBlank()) {
                        Text(
                            text = placeholder,
                            style = win32TextStyle(fontSize = 11.sp, lineHeight = 14.sp),
                            color = palette.disabledInk,
                            maxLines = if (singleLine) 1 else Int.MAX_VALUE,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
                        BasicTextField(
                            value = value,
                            onValueChange = onValueChange,
                            singleLine = singleLine,
                            textStyle = win32TextStyle(
                                color = palette.ink,
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                            ),
                            cursorBrush = SolidColor(palette.ink),
                            visualTransformation = if (isPassword && !passwordVisible) {
                                PasswordVisualTransformation()
                            } else {
                                VisualTransformation.None
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = label },
                        )
                    }
                }

                if (isPassword) {
                    val toggleDescription = if (passwordVisible) "Hide $label" else "Show $label"
                    IconButton(
                        icon = if (passwordVisible) skin.icons.visibilityOff else skin.icons.visibility,
                        contentDescription = toggleDescription,
                        onClick = { passwordVisible = !passwordVisible },
                        modifier = Modifier.size(24.dp),
                        enabled = true,
                    )
                }
            }

            if (!supportingText.isNullOrBlank()) {
                Text(
                    text = supportingText,
                    style = win32TextStyle(fontSize = 10.sp, lineHeight = 13.sp),
                    color = if (isError) palette.failed else palette.secondaryInk,
                )
            }
        }
    }

    /** Authentic Win32 trackbar: recessed 4dp channel, stop-aligned 4dp tick marks, 11×21dp pentagonal 3D thumb. */
    @Composable
    override fun Slider(
        value: Float,
        onValueChange: (Float) -> Unit,
        valueRange: ClosedFloatingPointRange<Float>,
        modifier: Modifier,
        enabled: Boolean,
        steps: Int,
        snapStops: List<Float>,
        tickValues: List<Float>,
    ) {
        val palette = LocalFrankenTileSkin.current.palette
        val rawSpan = valueRange.endInclusive - valueRange.start
        val span = rawSpan.coerceAtLeast(0.0001f)
        val fraction = if (rawSpan <= 0f) 0f else ((value - valueRange.start) / span).coerceIn(0f, 1f)
        val tickFractions = remember(valueRange, steps, snapStops, tickValues) {
            resolveWin32SliderTickFractions(
                valueRange = valueRange,
                steps = steps,
                snapStops = snapStops,
                tickValues = tickValues,
            )
        }
        var trackWidthPx by remember { mutableIntStateOf(1) }

        fun setFromFraction(raw: Float) {
            val rawTarget = if (rawSpan <= 0f) valueRange.start else valueRange.start + raw.coerceIn(0f, 1f) * span
            onValueChange(snapSliderValue(rawTarget, valueRange, steps, snapStops))
        }

        Box(
            modifier = modifier
                .height(30.dp)
                .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = value.coerceIn(valueRange.start, valueRange.endInclusive),
                        range = valueRange,
                        steps = steps.coerceAtLeast(0),
                    )
                    if (enabled) {
                        setProgress { target ->
                            onValueChange(snapSliderValue(target, valueRange, steps, snapStops))
                            true
                        }
                    }
                }
                .then(
                    if (enabled) {
                        Modifier
                            .pointerInput(valueRange, steps, snapStops) {
                                detectTapGestures { offset ->
                                    val pad = 6.dp.toPx()
                                    val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                                    setFromFraction((offset.x - pad) / usable)
                                }
                            }
                            .pointerInput(valueRange, steps, snapStops) {
                                detectHorizontalDragGestures { change, _ ->
                                    change.consume()
                                    val pad = 6.dp.toPx()
                                    val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                                    setFromFraction((change.position.x - pad) / usable)
                                }
                            }
                    } else {
                        Modifier
                    },
                ),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val px = 1.dp.toPx()
                val pad = 6.dp.toPx()
                val usableW = (size.width - pad * 2f).coerceAtLeast(1f)
                val channelTop = 8.dp.toPx()
                val channelH = 4.dp.toPx()

                // Recessed 4dp channel
                drawRect(palette.windowBackground, Offset(pad, channelTop), Size(usableW, channelH))
                drawLine(palette.sunkenShadow, Offset(pad, channelTop), Offset(pad + usableW, channelTop), px)
                drawLine(palette.sunkenShadow, Offset(pad, channelTop), Offset(pad, channelTop + channelH), px)
                drawLine(palette.sunkenDarkShadow, Offset(pad + px, channelTop + px), Offset(pad + usableW - px, channelTop + px), px)
                drawLine(palette.raisedHighlight, Offset(pad, channelTop + channelH), Offset(pad + usableW, channelTop + channelH), px)
                drawLine(palette.raisedHighlight, Offset(pad + usableW, channelTop), Offset(pad + usableW, channelTop + channelH), px)

                // 4dp vertical tick marks placed strictly on reachable stop coordinates
                val tickTop = channelTop + channelH + 5.dp.toPx()
                val tickBottom = tickTop + 4.dp.toPx()
                for (tickFraction in tickFractions) {
                    val tx = pad + usableW * tickFraction
                    drawLine(
                        color = if (enabled) palette.ink else palette.disabledInk,
                        start = Offset(tx, tickTop),
                        end = Offset(tx, tickBottom),
                        strokeWidth = px,
                    )
                }

                // 11dp × 21dp downward-pointed pentagonal 3D thumb
                val thumbW = 11.dp.toPx()
                val thumbH = 21.dp.toPx()
                val halfW = thumbW / 2f
                val cx = pad + usableW * fraction
                val topY = 0f
                val shoulderY = thumbH - 6.dp.toPx()
                val tipY = thumbH

                val thumbPath = Path().apply {
                    moveTo(cx - halfW, topY)
                    lineTo(cx + halfW, topY)
                    lineTo(cx + halfW, shoulderY)
                    lineTo(cx, tipY)
                    lineTo(cx - halfW, shoulderY)
                    close()
                }
                drawPath(thumbPath, color = palette.surface)
                // Raised highlight left & top
                drawLine(palette.raisedHighlight, Offset(cx - halfW, topY), Offset(cx + halfW, topY), px)
                drawLine(palette.raisedHighlight, Offset(cx - halfW, topY), Offset(cx - halfW, shoulderY), px)
                drawLine(palette.raisedHighlight, Offset(cx - halfW, shoulderY), Offset(cx, tipY), px)
                // Dark shadow right & bottom-right bevel
                drawLine(palette.sunkenDarkShadow, Offset(cx + halfW, topY), Offset(cx + halfW, shoulderY), px)
                drawLine(palette.sunkenDarkShadow, Offset(cx + halfW, shoulderY), Offset(cx, tipY), px)
                drawLine(palette.sunkenShadow, Offset(cx + halfW - px, topY + px), Offset(cx + halfW - px, shoulderY), px)
                drawLine(palette.sunkenShadow, Offset(cx + halfW - px, shoulderY), Offset(cx, tipY - px), px)
            }
        }
    }

    @Composable
    override fun SliderNumericField(
        label: String,
        valueText: String,
        onValueTextChange: (String) -> Unit,
        sliderValue: Float,
        sliderRange: ClosedFloatingPointRange<Float>,
        onSliderValueChange: (Float) -> Unit,
        modifier: Modifier,
        unitLabel: String,
        feedbackSeverity: ConfigFeedbackSeverity,
        feedbackMessage: String?,
        quickPresets: List<Int>,
        selectedPreset: Int?,
        onSelectPreset: ((Int) -> Unit)?,
        steps: Int,
        snapStops: List<Float>,
        keyboardType: KeyboardType,
        fieldWidthDp: Int?,
        tickValues: List<Float>,
    ) {
        val palette = LocalFrankenTileSkin.current.palette

        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = win32TextStyle(fontSize = 11.sp, lineHeight = 13.sp),
                color = palette.ink,
                maxLines = 1,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 30.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Slider(
                    value = sliderValue,
                    onValueChange = onSliderValueChange,
                    valueRange = sliderRange,
                    modifier = Modifier
                        .weight(1f)
                        .semantics {
                            contentDescription = label
                            stateDescription = "${valueText.ifBlank { "0" }} $unitLabel"
                        },
                    enabled = true,
                    steps = steps,
                    snapStops = snapStops,
                    tickValues = tickValues,
                )
                Win32NumericInputBox(
                    valueText = valueText,
                    onValueTextChange = onValueTextChange,
                    unitLabel = unitLabel,
                    isError = feedbackSeverity == ConfigFeedbackSeverity.ERROR,
                    keyboardType = keyboardType,
                    widthDp = fieldWidthDp ?: 68,
                    contentDesc = "$label manual input",
                )
            }
            if (quickPresets.isNotEmpty() && onSelectPreset != null) {
                OptionRow(
                    label = "$label presets",
                    options = quickPresets.map { FtOptionItem(it.toString()) },
                    selectedIndex = quickPresets.indexOf(selectedPreset),
                    onSelectIndex = { idx -> onSelectPreset(quickPresets[idx]) },
                    minHeightDp = 22,
                    presentation = OptionPresentation.TOGGLE_BUTTONS,
                )
            }
            Win32NumericFeedbackText(
                feedbackSeverity = feedbackSeverity,
                feedbackMessage = feedbackMessage,
            )
        }
    }

    @Composable
    override fun CompactNumericField(
        label: String,
        valueText: String,
        onValueTextChange: (String) -> Unit,
        modifier: Modifier,
        unitLabel: String,
        feedbackSeverity: ConfigFeedbackSeverity,
        feedbackMessage: String?,
        keyboardType: KeyboardType,
        fieldWidthDp: Int?,
    ) {
        val palette = LocalFrankenTileSkin.current.palette
        val boxWidthDp = fieldWidthDp ?: 68

        Column(
            modifier = modifier.widthIn(min = boxWidthDp.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = win32TextStyle(fontSize = 11.sp, lineHeight = 13.sp),
                color = palette.ink,
                maxLines = 1,
                softWrap = false,
            )
            // Keep the 30dp minimum row height matching Slider so adjacent numeric boxes align horizontally.
            Row(
                modifier = Modifier.heightIn(min = 30.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Win32NumericInputBox(
                    valueText = valueText,
                    onValueTextChange = onValueTextChange,
                    unitLabel = unitLabel,
                    isError = feedbackSeverity == ConfigFeedbackSeverity.ERROR,
                    keyboardType = keyboardType,
                    widthDp = boxWidthDp,
                    contentDesc = label,
                )
            }
            Win32NumericFeedbackText(
                feedbackSeverity = feedbackSeverity,
                feedbackMessage = feedbackMessage,
                modifier = Modifier.widthIn(max = boxWidthDp.dp),
            )
        }
    }

    @Composable
    private fun Win32NumericInputBox(
        valueText: String,
        onValueTextChange: (String) -> Unit,
        unitLabel: String,
        isError: Boolean,
        keyboardType: KeyboardType,
        widthDp: Int,
        contentDesc: String,
    ) {
        val palette = LocalFrankenTileSkin.current.palette
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(widthDp.dp)
                    .heightIn(min = 24.dp)
                    .background(palette.windowBackground)
                    .then(
                        if (isError) {
                            Modifier.border(1.dp, palette.failed).padding(1.dp)
                        } else {
                            Modifier.win32SunkenBevel(palette)
                        },
                    )
                    .padding(horizontal = 5.dp, vertical = 3.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicTextField(
                    value = valueText,
                    onValueChange = onValueTextChange,
                    singleLine = true,
                    textStyle = win32TextStyle(
                        color = palette.ink,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        tabularNumerals = true,
                    ),
                    cursorBrush = SolidColor(palette.ink),
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = contentDesc },
                )
            }
            if (unitLabel.isNotBlank()) {
                Text(
                    text = unitLabel,
                    style = win32TextStyle(fontSize = 11.sp, lineHeight = 13.sp),
                    color = palette.secondaryInk,
                )
            }
        }
    }

    @Composable
    private fun Win32NumericFeedbackText(
        feedbackSeverity: ConfigFeedbackSeverity,
        feedbackMessage: String?,
        modifier: Modifier = Modifier,
    ) {
        if (feedbackMessage.isNullOrBlank()) return
        val palette = LocalFrankenTileSkin.current.palette
        val isError = feedbackSeverity == ConfigFeedbackSeverity.ERROR
        val isWarning = feedbackSeverity == ConfigFeedbackSeverity.WARNING
        val msgColor = when (feedbackSeverity) {
            ConfigFeedbackSeverity.ERROR -> palette.failed
            ConfigFeedbackSeverity.WARNING -> palette.warning
            ConfigFeedbackSeverity.NONE -> palette.secondaryInk
        }
        Text(
            text = feedbackMessage,
            style = win32TextStyle(fontSize = 10.sp, lineHeight = 13.sp),
            color = msgColor,
            modifier = if (isError || isWarning) {
                modifier.semantics {
                    liveRegion = if (isError) LiveRegionMode.Assertive else LiveRegionMode.Polite
                }
            } else {
                modifier
            },
        )
    }

    /** Classic Win32 ComboBox: sunken display well + docked raised 18dp square ▼ button. */
    @Composable
    override fun DropdownTrigger(
        isExpanded: Boolean,
        contentDescription: String,
        stateDescription: String,
        onClick: () -> Unit,
        modifier: Modifier,
        content: @Composable RowScope.() -> Unit,
    ) {
        val palette = LocalFrankenTileSkin.current.palette
        val interactionSource = remember { MutableInteractionSource() }
        val pressed by interactionSource.collectIsPressedAsState()
        val shift = if (pressed || isExpanded) 1.dp else 0.dp

        Row(
            modifier = modifier
                .fillMaxWidth()
                .background(palette.windowBackground)
                .win32SunkenBevel(palette)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.DropdownList,
                    onClick = onClick,
                )
                .semantics {
                    role = Role.DropdownList
                    this.contentDescription = contentDescription
                    this.stateDescription = stateDescription
                }
                .padding(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
            Box(
                modifier = Modifier
                    .size(width = 18.dp, height = 22.dp)
                    .background(palette.surface)
                    .then(
                        if (pressed || isExpanded) {
                            Modifier.win32PressedBevel(palette)
                        } else {
                            Modifier.win32RaisedBevel(palette)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Win32ArrowGlyph(
                    direction = Win32ArrowDirection.DOWN,
                    color = palette.ink,
                    modifier = Modifier.size(8.dp).offset(x = shift, y = shift),
                )
            }
        }
    }

    /** Razor-sharp 0dp raised Win32 popup window with zero Material shadow or rounding. */
    @Composable
    override fun DropdownPopup(
        expanded: Boolean,
        onDismissRequest: () -> Unit,
        modifier: Modifier,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        if (!expanded) return
        val palette = LocalFrankenTileSkin.current.palette
        Popup(
            alignment = Alignment.TopStart,
            offset = IntOffset(0, 0),
            onDismissRequest = onDismissRequest,
            properties = PopupProperties(focusable = true),
        ) {
            Column(
                modifier = modifier
                    .background(win32DropdownPopupBackground(palette))
                    .win32RaisedBevel(palette)
                    .padding(2.dp),
                content = content,
            )
        }
    }

    @Composable
    override fun DropdownMenuRow(
        label: String,
        selected: Boolean,
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
    ) {
        val skin = LocalFrankenTileSkin.current
        val palette = skin.palette
        val interactionSource = remember { MutableInteractionSource() }
        val hovered by interactionSource.collectIsHoveredAsState()
        val highlighted = enabled && (hovered || selected)

        Row(
            modifier = modifier
                .fillMaxWidth()
                .background(if (highlighted) palette.selectionFill else Color.Transparent)
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                )
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .semantics { this.selected = selected },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected) {
                Icon(
                    imageVector = skin.icons.check,
                    contentDescription = null,
                    tint = if (highlighted) palette.selectionText else palette.ink,
                    modifier = Modifier.size(12.dp).clearAndSetSemantics {},
                )
            } else {
                Spacer(modifier = Modifier.width(12.dp))
            }
            Win32EmbossedText(
                text = label,
                style = win32TextStyle(fontSize = 11.sp, lineHeight = 14.sp),
                enabled = enabled,
                enabledColor = if (highlighted) palette.selectionText else palette.ink,
                palette = palette,
            )
        }
    }

    /** Segmented Win32 progress bar: discrete 8dp highlight blocks with 2dp gaps, or sliding marquee. */
    @Composable
    override fun ProgressBar(
        progress: Float?,
        modifier: Modifier,
    ) {
        val palette = LocalFrankenTileSkin.current.palette
        val marqueePhase = if (progress == null) {
            val transition = rememberInfiniteTransition()
            val phase by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1500, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            )
            phase
        } else {
            0f
        }

        Canvas(
            modifier = modifier
                .fillMaxWidth()
                .height(16.dp)
                .background(palette.surface)
                .win32ThinSunken(palette)
                .padding(2.dp)
                .semantics {
                    if (progress != null) {
                        progressBarRangeInfo = ProgressBarRangeInfo(progress.coerceIn(0f, 1f), 0f..1f)
                    } else {
                        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                    }
                },
        ) {
            val blockW = 8.dp.toPx()
            val gap = 2.dp.toPx()
            val step = blockW + gap
            val totalBlocks = ((size.width + gap) / step).toInt().coerceAtLeast(1)

            if (progress != null) {
                val filled = (totalBlocks * progress.coerceIn(0f, 1f)).roundToInt()
                for (i in 0 until filled) {
                    val x = i * step
                    drawRect(
                        color = palette.selectionFill,
                        topLeft = Offset(x, 0f),
                        size = Size(blockW.coerceAtMost(size.width - x), size.height),
                    )
                }
            } else {
                val marqueeLen = 4
                val startIdx = (marqueePhase * (totalBlocks + marqueeLen)).toInt() - marqueeLen
                for (i in startIdx until (startIdx + marqueeLen)) {
                    if (i in 0 until totalBlocks) {
                        val x = i * step
                        drawRect(
                            color = palette.selectionFill,
                            topLeft = Offset(x, 0f),
                            size = Size(blockW.coerceAtMost(size.width - x), size.height),
                        )
                    }
                }
            }
        }
    }

    /** Authentic overlapping Win32 Property Sheet Tabs (active tab 2dp taller, merging flush into pane). */
    @Composable
    override fun TabBar(
        selectedIndex: Int,
        tabs: List<String>,
        onSelectTab: (Int) -> Unit,
        modifier: Modifier,
    ) {
        Win32TabBarStrip(
            selectedIndex = selectedIndex,
            tabs = tabs,
            onSelectTab = onSelectTab,
            modifier = modifier,
            drawBaseRail = true,
            onActiveTabBoundsChanged = null,
        )
    }

    /**
     * Unified Win32 Property Sheet combining a seam-free [Win32TabBarStrip] with a raised bevel body
     * whose top border opens directly beneath the active tab. Use `fillHeight = false` for nested
     * property sheets placed inside a scrollable parent container.
     */
    @Composable
    internal fun PropertySheet(
        selectedIndex: Int,
        tabs: List<String>,
        onSelectTab: (Int) -> Unit,
        modifier: Modifier = Modifier,
        sheetModifier: Modifier = Modifier,
        fillHeight: Boolean = true,
        verticalArrangement: Arrangement.Vertical = Arrangement.Top,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        val palette = LocalFrankenTileSkin.current.palette
        var activeTabSpan by remember { mutableStateOf<Pair<Float, Float>?>(null) }
        Column(modifier = modifier.fillMaxWidth()) {
            Win32TabBarStrip(
                selectedIndex = selectedIndex,
                tabs = tabs,
                onSelectTab = onSelectTab,
                modifier = Modifier.fillMaxWidth().testTag("win32_property_sheet_tab_bar"),
                drawBaseRail = false,
                onActiveTabBoundsChanged = { activeTabSpan = it },
            )
            val bodyBase = Modifier
                .then(if (fillHeight) Modifier.weight(1f) else Modifier)
                .fillMaxWidth()
                .testTag("win32_property_sheet_body")
                .background(palette.surface)
                .win32PropertySheetBevel(
                    palette = palette,
                    activeTabStartPx = activeTabSpan?.first,
                    activeTabEndPx = activeTabSpan?.second,
                )
            Column(
                modifier = bodyBase.then(sheetModifier),
                verticalArrangement = verticalArrangement,
                content = content,
            )
        }
    }

    @Composable
    private fun Win32TabBarStrip(
        selectedIndex: Int,
        tabs: List<String>,
        onSelectTab: (Int) -> Unit,
        modifier: Modifier,
        drawBaseRail: Boolean,
        onActiveTabBoundsChanged: ((Pair<Float, Float>?) -> Unit)?,
    ) {
        val palette = LocalFrankenTileSkin.current.palette
        val scrollState = rememberScrollState()
        var containerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
        var activeTabCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

        LaunchedEffect(scrollState.value, selectedIndex, containerCoords, activeTabCoords, tabs) {
            if (onActiveTabBoundsChanged == null) return@LaunchedEffect
            val parent = containerCoords
            val child = activeTabCoords
            if (parent != null && child != null && parent.isAttached && child.isAttached) {
                val rect = parent.localBoundingBoxOf(child, clipBounds = true)
                if (rect.width > 0f) {
                    onActiveTabBoundsChanged(rect.left to rect.right)
                } else {
                    onActiveTabBoundsChanged(null)
                }
            } else {
                onActiveTabBoundsChanged(null)
            }
        }

        Box(
            modifier = modifier
                .fillMaxWidth()
                .onGloballyPositioned { containerCoords = it },
        ) {
            if (drawBaseRail) {
                // Standalone tab rail highlight line underneath inactive tabs.
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.raisedHighlight),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(scrollState)
                    .padding(end = 2.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                tabs.forEachIndexed { index, label ->
                    val isSelected = index == selectedIndex
                    val interactionSource = remember { MutableInteractionSource() }
                    val focused by interactionSource.collectIsFocusedAsState()
                    Box(
                        modifier = Modifier
                            .zIndex(if (isSelected) 2f else 1f)
                            .height(if (isSelected) 24.dp else 22.dp)
                            .onGloballyPositioned { coords ->
                                if (isSelected) {
                                    activeTabCoords = coords
                                    val parent = containerCoords
                                    if (onActiveTabBoundsChanged != null && parent != null && parent.isAttached && coords.isAttached) {
                                        val rect = parent.localBoundingBoxOf(coords, clipBounds = true)
                                        onActiveTabBoundsChanged(if (rect.width > 0f) rect.left to rect.right else null)
                                    }
                                }
                            }
                            .background(if (isSelected) palette.surface else palette.surfaceVariant)
                            .then(
                                Modifier.drawTabBorder(
                                    palette = palette,
                                    isSelected = isSelected,
                                    eraseBottomSeam = drawBaseRail,
                                ),
                            )
                            .then(if (focused) Modifier.win32FocusRect(palette.focusRect, inset = 3.dp) else Modifier)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                role = Role.Tab,
                                onClick = { onSelectTab(index) },
                            )
                            .padding(horizontal = 10.dp)
                            .semantics {
                                this.selected = isSelected
                                role = Role.Tab
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Win32StableWeightText(
                            text = label,
                            style = win32TextStyle(fontSize = 11.sp, lineHeight = 13.sp),
                            enabled = true,
                            enabledColor = palette.ink,
                            palette = palette,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            reservedWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }

    private fun Modifier.drawTabBorder(
        palette: FrankenTilePalette,
        isSelected: Boolean,
        eraseBottomSeam: Boolean,
    ): Modifier = this.drawWithContent {
        drawContent()
        val px = 1.dp.toPx()
        val w = size.width
        val h = size.height
        // Left vertical highlight & 1dp chamfered top-left corner pixel
        drawLine(palette.raisedHighlight, Offset(px / 2f, px * 1.5f), Offset(px / 2f, h), px)
        drawLine(palette.raisedHighlight, Offset(px, px * 1.5f), Offset(px * 2f, px * 1.5f), px)
        // Top horizontal highlight
        drawLine(palette.raisedHighlight, Offset(px * 1.5f, px / 2f), Offset(w - px * 2f, px / 2f), px)
        // Top-right 1dp chamfered corner shadow + right outer/inner shadows
        drawLine(palette.sunkenDarkShadow, Offset(w - px * 2f, px * 1.5f), Offset(w - px, px * 1.5f), px)
        drawLine(palette.sunkenDarkShadow, Offset(w - px / 2f, px * 1.5f), Offset(w - px / 2f, h), px)
        drawLine(palette.sunkenShadow, Offset(w - px * 1.5f, px * 2f), Offset(w - px * 1.5f, h), px)
        if (isSelected && eraseBottomSeam) {
            // Erase standalone rail seam so active tab merges cleanly downward
            drawLine(palette.surface, Offset(px, h - px / 2f), Offset(w - px * 2f, h - px / 2f), px)
        }
    }

    @Composable
    override fun PreviewWell(
        modifier: Modifier,
        content: @Composable BoxScope.() -> Unit,
    ) {
        val palette = LocalFrankenTileSkin.current.palette
        Box(
            modifier = modifier
                .background(palette.workspaceWell)
                .win32SunkenBevel(palette)
                .padding(2.dp)
                .clipToBounds(),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }

    @Composable
    override fun ThumbnailWell(
        modifier: Modifier,
        content: @Composable BoxScope.() -> Unit,
    ) {
        val palette = LocalFrankenTileSkin.current.palette
        Box(
            modifier = modifier
                .background(palette.workspaceWell)
                .win32SunkenBevel(palette)
                .padding(2.dp)
                .clipToBounds(),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }

    /**
     * Read-only inset container for statistics cards, license viewers, and informational details.
     * Deliberately uses `surfaceVariant` + [win32EtchedFrame] rather than `windowBackground` +
     * [win32SunkenBevel] so read-only content never masquerades as an editable Win32 Edit box.
     */
    @Composable
    override fun InsetWell(
        modifier: Modifier,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        val palette = LocalFrankenTileSkin.current.palette
        val surfaceStyle = resolveWin32SurfaceStyle(
            role = Win32InsetSurfaceRole.READ_ONLY_WELL,
            palette = palette,
        )
        Column(
            modifier = modifier
                .fillMaxWidth()
                .background(surfaceStyle.background)
                .win32EtchedFrame(palette)
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            content = content,
        )
    }

    @Composable
    override fun FooterBar(
        modifier: Modifier,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        val palette = LocalFrankenTileSkin.current.palette
        Column(
            modifier = modifier
                .fillMaxWidth()
                .background(palette.surface),
        ) {
            Win32EtchedHorizontalDivider(palette)
            content()
        }
    }

    @Composable
    override fun Divider(modifier: Modifier) {
        Win32EtchedHorizontalDivider(
            palette = LocalFrankenTileSkin.current.palette,
            modifier = modifier,
        )
    }

    @Composable
    private fun Win32DialogWindow(
        title: String,
        leadingIcon: ImageVector?,
        onDismissRequest: () -> Unit,
        maxWidth: Dp,
        horizontalMargin: Dp,
        bodyPadding: Dp,
        bodySpacing: Dp,
        dialogTag: String,
        modifier: Modifier = Modifier,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        val palette = LocalFrankenTileSkin.current.palette
        val dialogFocusRequester = remember { FocusRequester() }
        Win32ModalFocusScope {
            Dialog(
                onDismissRequest = onDismissRequest,
                properties = DialogProperties(
                    dismissOnBackPress = true,
                    dismissOnClickOutside = true,
                    usePlatformDefaultWidth = false,
                ),
            ) {
                LaunchedEffect(dialogFocusRequester) {
                    dialogFocusRequester.requestFocus()
                }
                // Constrain widthIn(max = ...) before fillMaxWidth() so wide viewports cap
                // modal width while narrow phones shrink cleanly within horizontalMargin.
                // Place caller modifier on an outer Box so its testTag is never shadowed by dialogTag.
                Box(
                    modifier = Modifier
                        .padding(horizontal = horizontalMargin)
                        .widthIn(max = maxWidth)
                        .then(modifier)
                        .fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .testTag(dialogTag)
                            .fillMaxWidth()
                            .background(palette.surface)
                            .win32RaisedBevel(palette)
                            .padding(3.dp)
                            .focusRequester(dialogFocusRequester)
                            .focusable()
                            .onPreviewKeyEvent { event ->
                                if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                                    onDismissRequest()
                                    true
                                } else {
                                    false
                                }
                            }
                            .dismissKeyboardOnTap(),
                    ) {
                        Win32TitleBar(
                            title = title,
                            active = true,
                            palette = palette,
                            leadingIcon = leadingIcon,
                            onCloseClick = onDismissRequest,
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(bodyPadding),
                            verticalArrangement = Arrangement.spacedBy(bodySpacing),
                            content = content,
                        )
                    }
                }
            }
        }
    }

    /** Modal Win32 dialog window with gradient caption bar, × button, and raised 2dp frame. */
    @Composable
    override fun DialogFrame(
        title: String?,
        onDismissRequest: () -> Unit,
        modifier: Modifier,
        icon: ImageVector?,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        val skin = LocalFrankenTileSkin.current
        Win32DialogWindow(
            title = title ?: "FrankenTile",
            leadingIcon = icon ?: skin.icons.info,
            onDismissRequest = onDismissRequest,
            maxWidth = 500.dp,
            horizontalMargin = 16.dp,
            bodyPadding = 10.dp,
            bodySpacing = 8.dp,
            dialogTag = "win32_dialog_frame",
            modifier = modifier,
            content = content,
        )
    }

    @Composable
    override fun ConfirmDialog(
        title: String,
        message: String,
        confirmLabel: String,
        onConfirm: () -> Unit,
        onDismiss: () -> Unit,
        dismissLabel: String,
    ) {
        val skin = LocalFrankenTileSkin.current
        val palette = skin.palette
        Win32DialogWindow(
            title = title,
            leadingIcon = skin.icons.warning,
            onDismissRequest = onDismiss,
            maxWidth = 420.dp,
            horizontalMargin = 24.dp,
            bodyPadding = 12.dp,
            bodySpacing = 12.dp,
            dialogTag = "win32_confirm_dialog",
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = skin.icons.warning,
                    contentDescription = null,
                    tint = palette.warning,
                    modifier = Modifier.size(28.dp),
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.ink,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                Button(
                    label = confirmLabel,
                    onClick = onConfirm,
                    modifier = Modifier.widthIn(min = 88.dp),
                    enabled = true,
                )
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    label = dismissLabel,
                    onClick = onDismiss,
                    modifier = Modifier.widthIn(min = 88.dp),
                    enabled = true,
                )
            }
        }
    }

    @Composable
    override fun RenameDialog(
        title: String,
        initialValue: String,
        fieldLabel: String,
        helperText: String?,
        confirmLabel: String,
        onConfirm: (String) -> Unit,
        onDismiss: () -> Unit,
    ) {
        val skin = LocalFrankenTileSkin.current
        var draft by remember(initialValue) { mutableStateOf(initialValue) }
        val trimmed = draft.trim()
        val isValid = trimmed.isNotEmpty()

        Win32DialogWindow(
            title = title,
            leadingIcon = skin.icons.rename,
            onDismissRequest = onDismiss,
            maxWidth = 420.dp,
            horizontalMargin = 24.dp,
            bodyPadding = 12.dp,
            bodySpacing = 10.dp,
            dialogTag = "win32_rename_dialog",
        ) {
            LabeledField(
                label = fieldLabel,
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = null,
                isPassword = false,
                singleLine = true,
                keyboardType = KeyboardType.Text,
                isError = !isValid,
                supportingText = if (!isValid) "Name cannot be blank." else helperText,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                Button(
                    label = confirmLabel,
                    onClick = { onConfirm(trimmed) },
                    enabled = isValid,
                    modifier = Modifier.widthIn(min = 88.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    label = "Cancel",
                    onClick = onDismiss,
                    modifier = Modifier.widthIn(min = 88.dp),
                    enabled = true,
                )
            }
        }
    }

    /**
     * Full Classic Win32 multi-form-factor application window frame:
     * - Desktop/Wasm (>=840dp): Titlebar -> Menu Bar -> Raised Toolbar -> Workspace -> Status Bar + Resize Grip.
     * - Tablet (600–839dp): Compact Titlebar -> Menu Strip -> Toolbar -> Workspace -> Status Bar.
     * - Phone (<600dp): Slim Titlebar -> Overlapping Property Sheet Tabs -> Compact Actions -> Workspace -> Status Bar.
     */
    @Composable
    override fun NavigationShell(
        destinations: List<FtNavDestination>,
        selectedDestinationIndex: Int,
        layoutMode: NavigationLayoutMode,
        previousNonMenuLayoutMode: NavigationLayoutMode,
        accountBadgeText: String,
        onSelectDestinationIndex: (Int) -> Unit,
        onSelectLayoutMode: (NavigationLayoutMode) -> Unit,
        onOpenApiKeyDialog: () -> Unit,
        onOpenAboutDialog: () -> Unit,
        onOpenPreferencesDialog: () -> Unit,
        content: @Composable (EditorTabPlacement) -> Unit,
    ) {
        val skin = LocalFrankenTileSkin.current
        val palette = skin.palette
        val mainWindowActive = LocalWin32MainWindowActive.current
        val shellStatus = LocalFrankenTileShellStatus.current
        val activeTitle = destinations.getOrNull(selectedDestinationIndex)?.label?.let { "FrankenTile - $it" }
            ?: "FrankenTile"

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.surface)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            val isPhone = maxWidth < 600.dp
            val isDesktop = maxWidth >= 840.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.surface)
                    .win32RaisedBevel(palette)
                    .padding(if (isPhone) 2.dp else 3.dp),
            ) {
                Win32TitleBar(
                    title = activeTitle,
                    active = mainWindowActive,
                    palette = palette,
                    leadingIcon = skin.icons.editor,
                    showWindowButtons = !isPhone,
                    height = if (isPhone) 20.dp else 22.dp,
                )

                if (isPhone) {
                    // Phone: Overlapping top Property Sheet Tabs + compact key/layout strip
                    Spacer(modifier = Modifier.height(3.dp))
                    TabBar(
                        selectedIndex = selectedDestinationIndex,
                        tabs = destinations.map { it.label },
                        onSelectTab = onSelectDestinationIndex,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.surface)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = shellStatus.dimensionsText,
                            style = win32TextStyle(fontSize = 10.sp, lineHeight = 12.sp, tabularNumerals = true),
                            color = palette.secondaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            Win32FlatToolbarButton(
                                label = "Prefs",
                                icon = skin.icons.settings,
                                palette = palette,
                                onClick = onOpenPreferencesDialog,
                            )
                            Win32FlatToolbarButton(
                                label = "Key",
                                icon = skin.icons.apiKey,
                                palette = palette,
                                onClick = onOpenApiKeyDialog,
                            )
                        }
                    }
                    Win32EtchedHorizontalDivider(palette)
                } else {
                    // Tablet & Desktop: Classic Menu Bar + Raised Toolbar
                    Win32MenuBar(
                        destinations = destinations,
                        layoutMode = layoutMode,
                        skin = skin,
                        onSelectDestinationIndex = onSelectDestinationIndex,
                        onSelectLayoutMode = onSelectLayoutMode,
                        onOpenApiKeyDialog = onOpenApiKeyDialog,
                        onOpenAboutDialog = onOpenAboutDialog,
                        onOpenPreferencesDialog = onOpenPreferencesDialog,
                    )
                    Win32EtchedHorizontalDivider(palette)
                    Win32ToolbarRow(
                        destinations = destinations,
                        selectedDestinationIndex = selectedDestinationIndex,
                        accountBadgeText = accountBadgeText,
                        isDesktop = isDesktop,
                        skin = skin,
                        onSelectDestinationIndex = onSelectDestinationIndex,
                        onOpenApiKeyDialog = onOpenApiKeyDialog,
                        onOpenPreferencesDialog = onOpenPreferencesDialog,
                    )
                    Win32EtchedHorizontalDivider(palette)
                }

                // Main client workspace inset
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(if (isPhone) 2.dp else 4.dp),
                ) {
                    content(EditorTabPlacement.TOP)
                }

                // Multi-pane classic bottom Status Bar
                Win32StatusBar(
                    shellStatus = shellStatus,
                    palette = palette,
                    showResizeGrip = !isPhone,
                    onClickAccount = onOpenApiKeyDialog,
                )
            }
        }
    }

    @Composable
    private fun Win32ToolbarRow(
        destinations: List<FtNavDestination>,
        selectedDestinationIndex: Int,
        accountBadgeText: String,
        isDesktop: Boolean,
        skin: FrankenTileSkin,
        onSelectDestinationIndex: (Int) -> Unit,
        onOpenApiKeyDialog: () -> Unit,
        onOpenPreferencesDialog: () -> Unit,
    ) {
        val palette = skin.palette
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .background(palette.surface)
                .padding(horizontal = 4.dp, vertical = 2.dp)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            destinations.forEachIndexed { idx, dest ->
                Win32FlatToolbarButton(
                    label = dest.label,
                    icon = dest.icon,
                    palette = palette,
                    active = idx == selectedDestinationIndex,
                    onClick = { onSelectDestinationIndex(idx) },
                )
            }
            Spacer(modifier = Modifier.width(2.dp))
            Win32EtchedVerticalSeparator(palette = palette)
            Spacer(modifier = Modifier.width(2.dp))
            Win32FlatToolbarButton(
                label = "Prefs",
                icon = skin.icons.settings,
                palette = palette,
                onClick = onOpenPreferencesDialog,
            )
            Win32FlatToolbarButton(
                label = if (isDesktop) accountBadgeText else "Key",
                icon = skin.icons.apiKey,
                palette = palette,
                onClick = onOpenApiKeyDialog,
            )
        }
    }

    @Composable
    private fun Win32StatusBar(
        shellStatus: FrankenTileShellStatus,
        palette: FrankenTilePalette,
        showResizeGrip: Boolean,
        onClickAccount: () -> Unit,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp)
                .background(palette.surface)
                .padding(top = 2.dp),
        ) {
            val visiblePanes = resolveVisibleWin32StatusPanes(
                availableWidthDp = maxWidth.value,
                showResizeGrip = showResizeGrip,
            )
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                visiblePanes.forEach { pane ->
                    val text = when (pane) {
                        Win32StatusPane.STATUS -> shellStatus.statusText
                        Win32StatusPane.JOB_NAME -> shellStatus.jobNameText
                        Win32StatusPane.CURRENT_SIZE -> shellStatus.currentSizeText
                        Win32StatusPane.NEW_SIZE -> shellStatus.newSizeText
                        Win32StatusPane.TILE_COUNT -> shellStatus.tileCountText
                        Win32StatusPane.USER_ID -> shellStatus.userIdText
                        Win32StatusPane.KUDOS -> shellStatus.kudosText
                    }
                    val isAccountPane = pane == Win32StatusPane.USER_ID || pane == Win32StatusPane.KUDOS
                    val widthMod = if (visiblePanes.size == 1) {
                        Modifier.weight(1f)
                    } else {
                        Modifier.width(pane.fixedWidth)
                    }
                    Box(
                        modifier = widthMod
                            .fillMaxHeight()
                            .testTag(pane.testTag)
                            .win32ThinSunken(palette)
                            .then(if (isAccountPane) Modifier.clickable(onClick = onClickAccount) else Modifier)
                            .padding(horizontal = 5.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = text,
                            style = win32TextStyle(fontSize = 10.sp, lineHeight = 12.sp, tabularNumerals = true),
                            color = palette.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (visiblePanes.size > 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
                if (showResizeGrip) {
                    Win32ResizeGrip(palette = palette)
                }
            }
        }
    }
}
