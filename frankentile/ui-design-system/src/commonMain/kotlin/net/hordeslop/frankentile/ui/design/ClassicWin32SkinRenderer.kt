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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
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
                    style = TextStyle(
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
                style = TextStyle(fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold),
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
        Row(
            modifier = modifier
                .fillMaxWidth()
                .background(if (isError) palette.windowBackground else palette.raisedLight)
                .win32ThinSunken(palette)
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
                .padding(horizontal = 12.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Win32EmbossedText(
                text = label,
                style = TextStyle(fontSize = 11.sp, lineHeight = 14.sp),
                enabled = enabled,
                enabledColor = palette.ink,
                palette = palette,
                fontWeight = if (isDefault) FontWeight.SemiBold else FontWeight.Normal,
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
                .padding(horizontal = 8.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Win32EmbossedText(
                text = label,
                style = TextStyle(fontSize = 11.sp, lineHeight = 14.sp),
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
    ) {
        val skin = LocalFrankenTileSkin.current
        val palette = skin.palette
        val useRadioWells = options.size <= 4 && options.all { it.label.length <= 18 }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = label,
                style = TextStyle(fontSize = 11.sp, lineHeight = 13.sp),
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
                                style = TextStyle(fontSize = 11.sp, lineHeight = 13.sp),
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
                            Win32EmbossedText(
                                text = option.label,
                                style = TextStyle(fontSize = 11.sp, lineHeight = 13.sp),
                                enabled = option.enabled,
                                enabledColor = palette.ink,
                                palette = palette,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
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
                style = TextStyle(fontSize = 11.sp, lineHeight = 13.sp),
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
                            style = TextStyle(fontSize = 11.sp, lineHeight = 14.sp),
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
                            textStyle = TextStyle(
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
                    style = TextStyle(fontSize = 10.sp, lineHeight = 13.sp),
                    color = if (isError) palette.failed else palette.secondaryInk,
                )
            }
        }
    }

    /** Authentic Win32 trackbar: recessed 4dp channel, 4dp tick marks, 11×21dp pentagonal 3D thumb. */
    @Composable
    override fun Slider(
        value: Float,
        onValueChange: (Float) -> Unit,
        valueRange: ClosedFloatingPointRange<Float>,
        modifier: Modifier,
        enabled: Boolean,
    ) {
        val palette = LocalFrankenTileSkin.current.palette
        val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
        val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
        var trackWidthPx by remember { mutableIntStateOf(1) }

        fun setFromFraction(raw: Float) {
            val clamped = raw.coerceIn(0f, 1f)
            onValueChange(valueRange.start + clamped * span)
        }

        Box(
            modifier = modifier
                .height(30.dp)
                .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = value.coerceIn(valueRange.start, valueRange.endInclusive),
                        range = valueRange,
                    )
                    if (enabled) {
                        setProgress { target ->
                            onValueChange(target.coerceIn(valueRange.start, valueRange.endInclusive))
                            true
                        }
                    }
                }
                .then(
                    if (enabled) {
                        Modifier
                            .pointerInput(valueRange) {
                                detectTapGestures { offset ->
                                    val pad = 6.dp.toPx()
                                    val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                                    setFromFraction((offset.x - pad) / usable)
                                }
                            }
                            .pointerInput(valueRange) {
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

                // 4dp vertical tick marks beneath track
                val tickCount = 8
                val tickTop = channelTop + channelH + 5.dp.toPx()
                val tickBottom = tickTop + 4.dp.toPx()
                for (i in 0..tickCount) {
                    val tx = pad + (usableW * i / tickCount.toFloat())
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
    ) {
        val palette = LocalFrankenTileSkin.current.palette
        val isError = feedbackSeverity == ConfigFeedbackSeverity.ERROR
        val isWarning = feedbackSeverity == ConfigFeedbackSeverity.WARNING

        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = TextStyle(fontSize = 11.sp, lineHeight = 13.sp),
                color = palette.ink,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(68.dp)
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
                            textStyle = TextStyle(
                                color = palette.ink,
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                            ).withTabularNumerals(),
                            cursorBrush = SolidColor(palette.ink),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = "$label manual input" },
                        )
                    }
                    Text(
                        text = unitLabel,
                        style = TextStyle(fontSize = 11.sp, lineHeight = 13.sp),
                        color = palette.secondaryInk,
                    )
                }
            }
            if (quickPresets.isNotEmpty() && onSelectPreset != null) {
                OptionRow(
                    label = "$label presets",
                    options = quickPresets.map { FtOptionItem(it.toString()) },
                    selectedIndex = quickPresets.indexOf(selectedPreset),
                    onSelectIndex = { idx -> onSelectPreset(quickPresets[idx]) },
                    minHeightDp = 22,
                )
            }
            if (!feedbackMessage.isNullOrBlank()) {
                val msgColor = when (feedbackSeverity) {
                    ConfigFeedbackSeverity.ERROR -> palette.failed
                    ConfigFeedbackSeverity.WARNING -> palette.warning
                    ConfigFeedbackSeverity.NONE -> palette.secondaryInk
                }
                Text(
                    text = feedbackMessage,
                    style = TextStyle(fontSize = 10.sp, lineHeight = 13.sp),
                    color = msgColor,
                    modifier = if (isError || isWarning) {
                        Modifier.semantics {
                            liveRegion = if (isError) LiveRegionMode.Assertive else LiveRegionMode.Polite
                        }
                    } else {
                        Modifier
                    },
                )
            }
        }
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
                    .background(palette.surface)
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
                style = TextStyle(fontSize = 11.sp, lineHeight = 14.sp),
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
        val palette = LocalFrankenTileSkin.current.palette
        Box(modifier = modifier.fillMaxWidth()) {
            // Top highlight seam line underneath inactive tabs.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.raisedHighlight),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 2.dp),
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
                            .height(if (isSelected) 26.dp else 23.dp)
                            .background(if (isSelected) palette.surface else palette.surfaceVariant)
                            .then(
                                Modifier.drawTabBorder(
                                    palette = palette,
                                    isSelected = isSelected,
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
                        Text(
                            text = label,
                            style = TextStyle(
                                fontSize = 11.sp,
                                lineHeight = 13.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            ),
                            color = palette.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    private fun Modifier.drawTabBorder(
        palette: FrankenTilePalette,
        isSelected: Boolean,
    ): Modifier = this.then(
        androidx.compose.ui.draw.drawWithContent {
            drawContent()
            val px = 1.dp.toPx()
            val w = size.width
            val h = size.height
            // Left & top highlight
            drawLine(palette.raisedHighlight, Offset(px / 2f, px * 2f), Offset(px / 2f, h), px)
            drawLine(palette.raisedHighlight, Offset(px * 2f, px / 2f), Offset(w - px * 2f, px / 2f), px)
            // Right dark shadow + inner shadow
            drawLine(palette.sunkenDarkShadow, Offset(w - px / 2f, px * 2f), Offset(w - px / 2f, h), px)
            drawLine(palette.sunkenShadow, Offset(w - px * 1.5f, px * 2f), Offset(w - px * 1.5f, h), px)
            if (isSelected) {
                // Erase bottom seam so active tab merges flush into the sheet face below
                drawLine(palette.surface, Offset(px, h - px / 2f), Offset(w - px * 2f, h - px / 2f), px)
            }
        },
    )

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
                .padding(2.dp),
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
                .padding(2.dp),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }

    @Composable
    override fun InsetWell(
        modifier: Modifier,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        val palette = LocalFrankenTileSkin.current.palette
        Column(
            modifier = modifier
                .fillMaxWidth()
                .background(palette.windowBackground)
                .win32ThinSunken(palette)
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

    /** Modal Win32 dialog window with gradient caption bar, × button, and raised 2dp frame. */
    @Composable
    override fun DialogFrame(
        title: String?,
        onDismissRequest: () -> Unit,
        modifier: Modifier,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        val skin = LocalFrankenTileSkin.current
        val palette = skin.palette
        Win32ModalFocusScope {
            Dialog(
                onDismissRequest = onDismissRequest,
                properties = DialogProperties(usePlatformDefaultWidth = false),
            ) {
                Column(
                    modifier = modifier
                        .padding(horizontal = 16.dp)
                        .fillMaxWidth()
                        .widthIn(max = 500.dp)
                        .background(palette.surface)
                        .win32RaisedBevel(palette)
                        .padding(3.dp)
                        .dismissKeyboardOnTap(),
                ) {
                    Win32TitleBar(
                        title = title ?: "FrankenTile",
                        active = true,
                        palette = palette,
                        leadingIcon = skin.icons.apiKey,
                        onCloseClick = onDismissRequest,
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        content = content,
                    )
                }
            }
        }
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
        Win32ModalFocusScope {
            Dialog(
                onDismissRequest = onDismiss,
                properties = DialogProperties(usePlatformDefaultWidth = false),
            ) {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 24.dp)
                        .fillMaxWidth()
                        .widthIn(max = 420.dp)
                        .background(palette.surface)
                        .win32RaisedBevel(palette)
                        .padding(3.dp),
                ) {
                    Win32TitleBar(
                        title = title,
                        active = true,
                        palette = palette,
                        leadingIcon = skin.icons.warning,
                        onCloseClick = onDismiss,
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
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
        val palette = skin.palette
        var draft by remember(initialValue) { mutableStateOf(initialValue) }
        val trimmed = draft.trim()
        val isValid = trimmed.isNotEmpty()

        Win32ModalFocusScope {
            Dialog(
                onDismissRequest = onDismiss,
                properties = DialogProperties(usePlatformDefaultWidth = false),
            ) {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 24.dp)
                        .fillMaxWidth()
                        .widthIn(max = 420.dp)
                        .background(palette.surface)
                        .win32RaisedBevel(palette)
                        .padding(3.dp),
                ) {
                    Win32TitleBar(
                        title = title,
                        active = true,
                        palette = palette,
                        leadingIcon = skin.icons.rename,
                        onCloseClick = onDismiss,
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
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
                            style = TextStyle(fontSize = 10.sp, lineHeight = 12.sp).withTabularNumerals(),
                            color = palette.secondaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Win32FlatToolbarButton(
                            label = "Key",
                            icon = skin.icons.apiKey,
                            palette = palette,
                            onClick = onOpenApiKeyDialog,
                        )
                    }
                    Win32EtchedHorizontalDivider(palette)
                } else {
                    // Tablet & Desktop: Classic Menu Bar + Raised Toolbar
                    Win32MenuBar(
                        destinations = destinations,
                        selectedDestinationIndex = selectedDestinationIndex,
                        layoutMode = layoutMode,
                        palette = palette,
                        onSelectDestinationIndex = onSelectDestinationIndex,
                        onSelectLayoutMode = onSelectLayoutMode,
                        onOpenApiKeyDialog = onOpenApiKeyDialog,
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
                    statusText = shellStatus.statusText,
                    dimensionsText = shellStatus.dimensionsText,
                    accountBadgeText = accountBadgeText,
                    palette = palette,
                    showResizeGrip = !isPhone,
                    onClickAccount = onOpenApiKeyDialog,
                )
            }
        }
    }

    @Composable
    private fun Win32MenuBar(
        destinations: List<FtNavDestination>,
        selectedDestinationIndex: Int,
        layoutMode: NavigationLayoutMode,
        palette: FrankenTilePalette,
        onSelectDestinationIndex: (Int) -> Unit,
        onSelectLayoutMode: (NavigationLayoutMode) -> Unit,
        onOpenApiKeyDialog: () -> Unit,
    ) {
        var openMenu by remember { mutableStateOf<String?>(null) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp)
                .background(palette.surface)
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Win32MenuTrigger(
                label = "File",
                expanded = openMenu == "File",
                palette = palette,
                onToggle = { openMenu = if (openMenu == "File") null else "File" },
                onDismiss = { if (openMenu == "File") openMenu = null },
            ) {
                DropdownMenuRow(
                    label = "Editor Workspace",
                    selected = selectedDestinationIndex == 0,
                    onClick = {
                        openMenu = null
                        onSelectDestinationIndex(0)
                    },
                    modifier = Modifier.width(170.dp),
                    enabled = true,
                )
                DropdownMenuRow(
                    label = "Job History",
                    selected = selectedDestinationIndex == 1,
                    onClick = {
                        openMenu = null
                        onSelectDestinationIndex(1)
                    },
                    modifier = Modifier.width(170.dp),
                    enabled = true,
                )
                Divider(Modifier.padding(vertical = 2.dp))
                DropdownMenuRow(
                    label = "AI Horde API Key…",
                    selected = false,
                    onClick = {
                        openMenu = null
                        onOpenApiKeyDialog()
                    },
                    modifier = Modifier.width(170.dp),
                    enabled = true,
                )
            }
            Win32MenuTrigger(
                label = "Edit",
                expanded = openMenu == "Edit",
                palette = palette,
                onToggle = { openMenu = if (openMenu == "Edit") null else "Edit" },
                onDismiss = { if (openMenu == "Edit") openMenu = null },
            ) {
                DropdownMenuRow(
                    label = "Preferences / Settings…",
                    selected = selectedDestinationIndex == 2,
                    onClick = {
                        openMenu = null
                        onSelectDestinationIndex(2)
                    },
                    modifier = Modifier.width(175.dp),
                    enabled = true,
                )
                DropdownMenuRow(
                    label = "Account & API Key…",
                    selected = false,
                    onClick = {
                        openMenu = null
                        onOpenApiKeyDialog()
                    },
                    modifier = Modifier.width(175.dp),
                    enabled = true,
                )
            }
            Win32MenuTrigger(
                label = "View",
                expanded = openMenu == "View",
                palette = palette,
                onToggle = { openMenu = if (openMenu == "View") null else "View" },
                onDismiss = { if (openMenu == "View") openMenu = null },
            ) {
                destinations.forEachIndexed { idx, dest ->
                    DropdownMenuRow(
                        label = dest.label,
                        selected = idx == selectedDestinationIndex,
                        onClick = {
                            openMenu = null
                            onSelectDestinationIndex(idx)
                        },
                        modifier = Modifier.width(175.dp),
                        enabled = true,
                    )
                }
                Divider(Modifier.padding(vertical = 2.dp))
                NavigationLayoutMode.entries.forEach { mode ->
                    DropdownMenuRow(
                        label = "Layout: ${mode.displayLabel()}",
                        selected = layoutMode == mode,
                        onClick = {
                            openMenu = null
                            onSelectLayoutMode(mode)
                        },
                        modifier = Modifier.width(175.dp),
                        enabled = true,
                    )
                }
            }
            Win32MenuTrigger(
                label = "Tile",
                expanded = openMenu == "Tile",
                palette = palette,
                onToggle = { openMenu = if (openMenu == "Tile") null else "Tile" },
                onDismiss = { if (openMenu == "Tile") openMenu = null },
            ) {
                DropdownMenuRow(
                    label = "Open Editor & Tile Inspector",
                    selected = selectedDestinationIndex == 0,
                    onClick = {
                        openMenu = null
                        onSelectDestinationIndex(0)
                    },
                    modifier = Modifier.width(195.dp),
                    enabled = true,
                )
                DropdownMenuRow(
                    label = "Inspect Saved Jobs",
                    selected = selectedDestinationIndex == 1,
                    onClick = {
                        openMenu = null
                        onSelectDestinationIndex(1)
                    },
                    modifier = Modifier.width(195.dp),
                    enabled = true,
                )
            }
            Win32MenuTrigger(
                label = "Help",
                expanded = openMenu == "Help",
                palette = palette,
                onToggle = { openMenu = if (openMenu == "Help") null else "Help" },
                onDismiss = { if (openMenu == "Help") openMenu = null },
            ) {
                DropdownMenuRow(
                    label = "About FrankenTile…",
                    selected = false,
                    onClick = {
                        openMenu = null
                        onSelectDestinationIndex(2)
                    },
                    modifier = Modifier.width(175.dp),
                    enabled = true,
                )
            }
        }
    }

    @Composable
    private fun Win32MenuTrigger(
        label: String,
        expanded: Boolean,
        palette: FrankenTilePalette,
        onToggle: () -> Unit,
        onDismiss: () -> Unit,
        menuContent: @Composable ColumnScope.() -> Unit,
    ) {
        val interactionSource = remember { MutableInteractionSource() }
        val hovered by interactionSource.collectIsHoveredAsState()
        Box {
            Text(
                text = label,
                style = TextStyle(fontSize = 11.sp, lineHeight = 14.sp),
                color = if (expanded) palette.selectionText else palette.ink,
                modifier = Modifier
                    .background(if (expanded) palette.selectionFill else Color.Transparent)
                    .then(if (!expanded && hovered) Modifier.win32ThinRaised(palette) else Modifier)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onToggle,
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
            if (expanded) {
                Popup(
                    alignment = Alignment.TopStart,
                    offset = IntOffset(0, 20),
                    onDismissRequest = onDismiss,
                    properties = PopupProperties(focusable = true),
                ) {
                    Column(
                        modifier = Modifier
                            .background(palette.surface)
                            .win32RaisedBevel(palette)
                            .padding(2.dp),
                        content = menuContent,
                    )
                }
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
                label = if (isDesktop) accountBadgeText else "Key",
                icon = skin.icons.apiKey,
                palette = palette,
                onClick = onOpenApiKeyDialog,
            )
        }
    }

    @Composable
    private fun Win32StatusBar(
        statusText: String,
        dimensionsText: String,
        accountBadgeText: String,
        palette: FrankenTilePalette,
        showResizeGrip: Boolean,
        onClickAccount: () -> Unit,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp)
                .background(palette.surface)
                .padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1.1f)
                    .fillMaxHeight()
                    .win32ThinSunken(palette)
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = statusText,
                    style = TextStyle(fontSize = 10.sp, lineHeight = 12.sp).withTabularNumerals(),
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .weight(1.2f)
                    .fillMaxHeight()
                    .win32ThinSunken(palette)
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = dimensionsText,
                    style = TextStyle(fontSize = 10.sp, lineHeight = 12.sp).withTabularNumerals(),
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .win32ThinSunken(palette)
                    .clickable(onClick = onClickAccount)
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = accountBadgeText,
                    style = TextStyle(fontSize = 10.sp, lineHeight = 12.sp).withTabularNumerals(),
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showResizeGrip) {
                Win32ResizeGrip(palette = palette)
            }
        }
    }
}
