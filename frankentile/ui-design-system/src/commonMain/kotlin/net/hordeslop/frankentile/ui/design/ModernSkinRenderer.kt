// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider as Material3Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.mohamedrejeb.calf.ui.toggle.AdaptiveSwitch
import kotlinx.coroutines.launch
import net.hordeslop.frankentile.core.model.ConfigFeedbackSeverity
import net.hordeslop.frankentile.core.model.EditorTabPlacement
import net.hordeslop.frankentile.core.model.NavigationLayoutMode
import net.hordeslop.frankentile.core.model.resolveEditorTabPlacement

private enum class ModernChromeMode {
    BOTTOM_BAR,
    TOP_TABS,
    NAV_RAIL,
    MENU_DRIVEN,
}

/** Default Material 3 renderer preserving FrankenTile's existing modern appearance with vector icons. */
object ModernSkinRenderer : FrankenTileSkinRenderer {

    @Composable
    override fun SurfaceContainer(
        modifier: Modifier,
        title: String?,
        subtitle: String?,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        val skin = LocalFrankenTileSkin.current
        Surface(
            modifier = modifier.fillMaxWidth(),
            color = skin.palette.surface,
            shape = RoundedCornerShape(skin.metrics.cardCornerRadius),
            border = BorderStroke(skin.metrics.borderWidth, skin.palette.outline),
        ) {
            Column(
                modifier = Modifier.padding(skin.metrics.cardPadding),
                verticalArrangement = Arrangement.spacedBy(skin.metrics.controlGap),
            ) {
                if (!title.isNullOrBlank()) {
                    SectionHeader(title = title, subtitle = subtitle)
                }
                content()
            }
        }
    }

    @Composable
    override fun SectionHeader(
        title: String,
        subtitle: String?,
    ) {
        val skin = LocalFrankenTileSkin.current
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = skin.palette.ink,
                modifier = Modifier.semantics { heading() },
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                    color = skin.palette.secondaryInk,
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
        val border = if (isError) skin.palette.failed else skin.palette.accent
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .semantics {
                    liveRegion = if (isError) LiveRegionMode.Assertive else LiveRegionMode.Polite
                },
            color = border.copy(alpha = 0.12f),
            shape = RoundedCornerShape(skin.metrics.buttonCornerRadius),
            border = BorderStroke(skin.metrics.borderWidth, border.copy(alpha = 0.55f)),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = skin.palette.ink,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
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
        val skin = LocalFrankenTileSkin.current
        Button(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(skin.metrics.buttonCornerRadius),
            modifier = modifier.heightIn(min = skin.metrics.buttonMinHeight),
        ) {
            Text(text = label)
        }
    }

    @Composable
    override fun OutlinedButton(
        label: String,
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
    ) {
        val skin = LocalFrankenTileSkin.current
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(skin.metrics.buttonCornerRadius),
            border = BorderStroke(skin.metrics.borderWidth, skin.palette.outline),
            modifier = modifier.heightIn(min = skin.metrics.buttonMinHeight),
        ) {
            Text(text = label)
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
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(skin.metrics.buttonCornerRadius),
            border = BorderStroke(skin.metrics.borderWidth, skin.palette.outline),
            contentPadding = PaddingValues(0.dp),
            modifier = modifier
                .size(skin.metrics.buttonMinHeight)
                .semantics { this.contentDescription = contentDescription },
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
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
        TextButton(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier,
        ) {
            Text(text = label)
        }
    }

    @Composable
    override fun Switch(
        checked: Boolean,
        onCheckedChange: (Boolean) -> Unit,
        modifier: Modifier,
        enabled: Boolean,
    ) {
        AdaptiveSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
        )
    }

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
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = skin.palette.secondaryInk,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(skin.metrics.buttonGap),
                verticalArrangement = Arrangement.spacedBy(skin.metrics.buttonGap),
            ) {
                options.forEachIndexed { index, option ->
                    val isSelected = index == selectedIndex
                    OutlinedButton(
                        onClick = { onSelectIndex(index) },
                        enabled = option.enabled,
                        shape = RoundedCornerShape(skin.metrics.buttonCornerRadius),
                        modifier = Modifier
                            .heightIn(min = minHeightDp.dp)
                            .semantics {
                                this.selected = isSelected
                                role = Role.RadioButton
                            },
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else skin.metrics.borderWidth,
                            color = if (isSelected) skin.palette.accent else skin.palette.outline,
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (isSelected) {
                                skin.palette.accent.copy(alpha = 0.14f)
                            } else {
                                Color.Transparent
                            },
                            contentColor = if (isSelected) {
                                skin.palette.accent
                            } else {
                                skin.palette.ink
                            },
                        ),
                    ) {
                        Text(text = option.label, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }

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
        var passwordVisible by remember(isPassword) { mutableStateOf(false) }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            placeholder = placeholder?.let { p -> { Text(p) } },
            singleLine = singleLine,
            isError = isError,
            supportingText = supportingText?.let { msg -> { Text(msg) } },
            visualTransformation = if (isPassword && !passwordVisible) {
                PasswordVisualTransformation()
            } else {
                VisualTransformation.None
            },
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            trailingIcon = if (isPassword) {
                {
                    val toggleDescription = if (passwordVisible) "Hide $label" else "Show $label"
                    IconButton(
                        onClick = { passwordVisible = !passwordVisible },
                        modifier = Modifier.semantics { contentDescription = toggleDescription },
                    ) {
                        Icon(
                            imageVector = if (passwordVisible) skin.icons.visibilityOff else skin.icons.visibility,
                            contentDescription = null,
                        )
                    }
                }
            } else {
                null
            },
            shape = RoundedCornerShape(skin.metrics.fieldCornerRadius),
            modifier = modifier.fillMaxWidth(),
        )
    }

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
        val skin = LocalFrankenTileSkin.current
        val effectiveSteps = when {
            tickValues.isNotEmpty() -> 0
            steps > 0 -> steps
            snapStops.size >= 2 && areSliderStopsUniform(valueRange, snapStops) -> snapStops.size - 2
            else -> 0
        }
        if (tickValues.isEmpty()) {
            Material3Slider(
                value = value.coerceIn(valueRange.start, valueRange.endInclusive),
                onValueChange = { raw ->
                    val target = if (snapStops.isNotEmpty() || steps > 0) {
                        snapSliderValue(raw, valueRange, steps, snapStops)
                    } else {
                        raw
                    }
                    onValueChange(target)
                },
                valueRange = valueRange,
                steps = effectiveSteps,
                enabled = enabled,
                modifier = modifier,
            )
        } else {
            val tickFractions = remember(valueRange, tickValues) {
                resolvePresetTickFractions(valueRange, tickValues)
            }
            Column(modifier = modifier) {
                Material3Slider(
                    value = value.coerceIn(valueRange.start, valueRange.endInclusive),
                    onValueChange = { raw ->
                        val target = if (snapStops.isNotEmpty() || steps > 0) {
                            snapSliderValue(raw, valueRange, steps, snapStops)
                        } else {
                            raw
                        }
                        onValueChange(target)
                    },
                    valueRange = valueRange,
                    steps = 0,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp),
                ) {
                    val thumbInset = 10.dp.toPx()
                    val usable = (size.width - thumbInset * 2f).coerceAtLeast(1f)
                    val color = if (enabled) skin.palette.secondaryInk else skin.palette.disabledInk
                    val stroke = 1.5.dp.toPx()
                    for (frac in tickFractions) {
                        val x = thumbInset + usable * frac
                        drawLine(
                            color = color,
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = stroke,
                        )
                    }
                }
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
        val skin = LocalFrankenTileSkin.current
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = skin.palette.secondaryInk,
                maxLines = 1,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Slider(
                    value = sliderValue.coerceIn(sliderRange.start, sliderRange.endInclusive),
                    onValueChange = onSliderValueChange,
                    valueRange = sliderRange,
                    enabled = true,
                    steps = steps,
                    snapStops = snapStops,
                    tickValues = tickValues,
                    modifier = Modifier
                        .weight(1f)
                        .semantics {
                            contentDescription = label
                            stateDescription = "${valueText.ifBlank { "0" }} $unitLabel"
                        },
                )
                ModernNumericInputBox(
                    valueText = valueText,
                    onValueTextChange = onValueTextChange,
                    unitLabel = unitLabel,
                    feedbackSeverity = feedbackSeverity,
                    keyboardType = keyboardType,
                    widthDp = fieldWidthDp ?: 120,
                    contentDesc = "$label manual input",
                )
            }
            if (quickPresets.isNotEmpty() && onSelectPreset != null) {
                OptionRow(
                    label = "$label presets",
                    options = quickPresets.map { FtOptionItem(it.toString()) },
                    selectedIndex = quickPresets.indexOf(selectedPreset),
                    onSelectIndex = { idx -> onSelectPreset(quickPresets[idx]) },
                    minHeightDp = skin.metrics.chipMinHeight.value.toInt(),
                    presentation = OptionPresentation.TOGGLE_BUTTONS,
                )
            }
            ModernNumericFeedbackText(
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
        val skin = LocalFrankenTileSkin.current
        val boxWidthDp = fieldWidthDp ?: 80
        Column(
            modifier = modifier.widthIn(min = boxWidthDp.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = skin.palette.secondaryInk,
                maxLines = 1,
                softWrap = false,
            )
            ModernNumericInputBox(
                valueText = valueText,
                onValueTextChange = onValueTextChange,
                unitLabel = unitLabel,
                feedbackSeverity = feedbackSeverity,
                keyboardType = keyboardType,
                widthDp = boxWidthDp,
                contentDesc = label,
            )
            ModernNumericFeedbackText(
                feedbackSeverity = feedbackSeverity,
                feedbackMessage = feedbackMessage,
                modifier = Modifier.widthIn(max = boxWidthDp.dp),
            )
        }
    }

    @Composable
    private fun ModernNumericInputBox(
        valueText: String,
        onValueTextChange: (String) -> Unit,
        unitLabel: String,
        feedbackSeverity: ConfigFeedbackSeverity,
        keyboardType: KeyboardType,
        widthDp: Int,
        contentDesc: String,
    ) {
        val skin = LocalFrankenTileSkin.current
        val isError = feedbackSeverity == ConfigFeedbackSeverity.ERROR
        val fieldColors = when (feedbackSeverity) {
            ConfigFeedbackSeverity.WARNING -> OutlinedTextFieldDefaults.colors(
                focusedBorderColor = skin.palette.warning,
                unfocusedBorderColor = skin.palette.warning,
                focusedLabelColor = skin.palette.warning,
                unfocusedLabelColor = skin.palette.warning,
                cursorColor = skin.palette.warning,
            )
            else -> OutlinedTextFieldDefaults.colors()
        }
        OutlinedTextField(
            value = valueText,
            onValueChange = onValueTextChange,
            singleLine = true,
            isError = isError,
            colors = fieldColors,
            textStyle = MaterialTheme.typography.bodyMedium.withTabularNumerals(),
            suffix = if (unitLabel.isNotBlank()) {
                { Text(unitLabel, style = MaterialTheme.typography.labelMedium) }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            shape = RoundedCornerShape(skin.metrics.fieldCornerRadius),
            modifier = Modifier
                .width(widthDp.dp)
                .semantics { contentDescription = contentDesc },
        )
    }

    @Composable
    private fun ModernNumericFeedbackText(
        feedbackSeverity: ConfigFeedbackSeverity,
        feedbackMessage: String?,
        modifier: Modifier = Modifier,
    ) {
        if (feedbackMessage.isNullOrBlank()) return
        val skin = LocalFrankenTileSkin.current
        val isError = feedbackSeverity == ConfigFeedbackSeverity.ERROR
        val isWarning = feedbackSeverity == ConfigFeedbackSeverity.WARNING
        val messageColor = when (feedbackSeverity) {
            ConfigFeedbackSeverity.ERROR -> skin.palette.failed
            ConfigFeedbackSeverity.WARNING -> skin.palette.warning
            ConfigFeedbackSeverity.NONE -> skin.palette.secondaryInk
        }
        Text(
            text = feedbackMessage,
            style = MaterialTheme.typography.bodySmall,
            color = messageColor,
            modifier = if (isError || isWarning) {
                modifier.semantics {
                    liveRegion = if (isError) LiveRegionMode.Assertive else LiveRegionMode.Polite
                }
            } else {
                modifier
            },
        )
    }

    @Composable
    override fun DropdownTrigger(
        isExpanded: Boolean,
        contentDescription: String,
        stateDescription: String,
        onClick: () -> Unit,
        modifier: Modifier,
        content: @Composable RowScope.() -> Unit,
    ) {
        val skin = LocalFrankenTileSkin.current
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(skin.metrics.fieldCornerRadius))
                .clickable(onClick = onClick)
                .semantics {
                    role = Role.DropdownList
                    this.contentDescription = contentDescription
                    this.stateDescription = stateDescription
                },
            color = skin.palette.surface,
            shape = RoundedCornerShape(skin.metrics.fieldCornerRadius),
            border = BorderStroke(
                width = if (isExpanded) 1.5.dp else skin.metrics.borderWidth,
                color = if (isExpanded) skin.palette.accent else skin.palette.outline,
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                content = content,
            )
        }
    }

    @Composable
    override fun DropdownPopup(
        expanded: Boolean,
        onDismissRequest: () -> Unit,
        modifier: Modifier,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            content = content,
        )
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
        DropdownMenuItem(
            enabled = enabled,
            text = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (selected) {
                        Icon(
                            imageVector = skin.icons.check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp).clearAndSetSemantics {},
                        )
                    }
                    Text(label)
                }
            },
            modifier = modifier.semantics { this.selected = selected },
            onClick = onClick,
        )
    }

    @Composable
    override fun ProgressBar(
        progress: Float?,
        modifier: Modifier,
    ) {
        if (progress != null) {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = modifier,
            )
        } else {
            LinearProgressIndicator(modifier = modifier)
        }
    }

    @Composable
    override fun TabBar(
        selectedIndex: Int,
        tabs: List<String>,
        onSelectTab: (Int) -> Unit,
        modifier: Modifier,
    ) {
        TabRow(
            selectedTabIndex = selectedIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0)),
            modifier = modifier,
        ) {
            tabs.forEachIndexed { index, label ->
                Tab(
                    selected = index == selectedIndex,
                    onClick = { onSelectTab(index) },
                    text = {
                        Text(
                            text = label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
    }

    @Composable
    override fun PreviewWell(
        modifier: Modifier,
        content: @Composable BoxScope.() -> Unit,
    ) {
        val skin = LocalFrankenTileSkin.current
        val shape = RoundedCornerShape(skin.metrics.mediaCornerRadius)
        Box(
            modifier = modifier
                .clip(shape)
                .background(skin.palette.workspaceWell)
                .border(skin.metrics.borderWidth, skin.palette.outline, shape),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }

    @Composable
    override fun ThumbnailWell(
        modifier: Modifier,
        content: @Composable BoxScope.() -> Unit,
    ) {
        val skin = LocalFrankenTileSkin.current
        val shape = RoundedCornerShape(skin.metrics.mediaCornerRadius)
        Box(
            modifier = modifier
                .clip(shape)
                .background(skin.palette.workspaceWell)
                .border(skin.metrics.borderWidth, skin.palette.outline, shape),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }

    @Composable
    override fun InsetWell(
        modifier: Modifier,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        val skin = LocalFrankenTileSkin.current
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(skin.metrics.fieldCornerRadius),
            color = skin.palette.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(skin.metrics.borderWidth, skin.palette.outline),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                content = content,
            )
        }
    }

    @Composable
    override fun FooterBar(
        modifier: Modifier,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        val skin = LocalFrankenTileSkin.current
        Surface(
            modifier = modifier.fillMaxWidth(),
            color = skin.palette.surface,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Divider(Modifier)
                content()
            }
        }
    }

    @Composable
    override fun Divider(modifier: Modifier) {
        HorizontalDivider(
            modifier = modifier,
            color = LocalFrankenTileSkin.current.palette.outline,
        )
    }

    @Composable
    override fun DialogFrame(
        title: String?,
        onDismissRequest: () -> Unit,
        modifier: Modifier,
        icon: ImageVector?,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        val skin = LocalFrankenTileSkin.current
        Dialog(onDismissRequest = onDismissRequest) {
            Surface(
                modifier = modifier.widthIn(max = 520.dp).fillMaxWidth(),
                shape = RoundedCornerShape(skin.metrics.dialogCornerRadius),
                color = skin.palette.surface,
                border = BorderStroke(skin.metrics.borderWidth, skin.palette.outline),
            ) {
                Column(
                    modifier = Modifier
                        .padding(18.dp)
                        .onPreviewKeyEvent { event ->
                            if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                                onDismissRequest()
                                true
                            } else {
                                false
                            }
                        }
                        .dismissKeyboardOnTap(),
                    verticalArrangement = Arrangement.spacedBy(skin.metrics.sectionGap),
                ) {
                    if (!title.isNullOrBlank()) {
                        SectionHeader(title = title, subtitle = null)
                    }
                    content()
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
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(text = title) },
            text = { Text(text = message) },
            confirmButton = {
                Button(
                    label = confirmLabel,
                    onClick = onConfirm,
                    modifier = Modifier.heightIn(min = skin.metrics.buttonMinHeight),
                    enabled = true,
                )
            },
            dismissButton = {
                OutlinedButton(
                    label = dismissLabel,
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = skin.metrics.buttonMinHeight),
                    enabled = true,
                )
            },
        )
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

        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(text = title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        supportingText = if (!isValid) "Name cannot be blank." else null,
                    )
                    if (!helperText.isNullOrBlank()) {
                        Text(
                            text = helperText,
                            style = MaterialTheme.typography.bodySmall,
                            color = skin.palette.secondaryInk,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    label = confirmLabel,
                    onClick = { onConfirm(trimmed) },
                    enabled = isValid,
                    modifier = Modifier.heightIn(min = skin.metrics.buttonMinHeight),
                )
            },
            dismissButton = {
                OutlinedButton(
                    label = "Cancel",
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = skin.metrics.buttonMinHeight),
                    enabled = true,
                )
            },
        )
    }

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
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val showLayoutSwitcherInHeader = maxWidth >= 520.dp
            val editorTabPlacement = resolveEditorTabPlacement(
                layoutMode = layoutMode,
                previousNonMenuLayoutMode = previousNonMenuLayoutMode,
                windowWidthDp = maxWidth.value.toInt(),
            )
            val effectiveMode = when (layoutMode) {
                NavigationLayoutMode.ADAPTIVE -> when {
                    maxWidth < 600.dp -> ModernChromeMode.BOTTOM_BAR
                    maxWidth < 840.dp -> ModernChromeMode.TOP_TABS
                    else -> ModernChromeMode.NAV_RAIL
                }
                NavigationLayoutMode.TOP_TABS -> ModernChromeMode.TOP_TABS
                NavigationLayoutMode.BOTTOM_BAR -> ModernChromeMode.BOTTOM_BAR
                NavigationLayoutMode.MENU_DRIVEN -> ModernChromeMode.MENU_DRIVEN
            }

            when (effectiveMode) {
                ModernChromeMode.BOTTOM_BAR -> {
                    Scaffold(
                        topBar = {
                            ModernHeaderBar(
                                layoutMode = layoutMode,
                                showMenuButton = false,
                                showLayoutSwitcher = showLayoutSwitcherInHeader,
                                accountBadgeText = accountBadgeText,
                                onOpenMenu = {},
                                onSelectLayoutMode = onSelectLayoutMode,
                                onOpenApiKeyDialog = onOpenApiKeyDialog,
                            )
                        },
                        bottomBar = {
                            NavigationBar(
                                containerColor = skin.palette.surface,
                                contentColor = skin.palette.ink,
                            ) {
                                destinations.forEachIndexed { index, target ->
                                    NavigationBarItem(
                                        selected = index == selectedDestinationIndex,
                                        onClick = { onSelectDestinationIndex(index) },
                                        icon = {
                                            Icon(
                                                imageVector = target.icon,
                                                contentDescription = null,
                                            )
                                        },
                                        label = { Text(target.label) },
                                    )
                                }
                            }
                        },
                    ) { innerPadding ->
                        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                            content(editorTabPlacement)
                        }
                    }
                }

                ModernChromeMode.TOP_TABS -> {
                    Scaffold(
                        topBar = {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                ModernHeaderBar(
                                    layoutMode = layoutMode,
                                    showMenuButton = false,
                                    showLayoutSwitcher = showLayoutSwitcherInHeader,
                                    accountBadgeText = accountBadgeText,
                                    onOpenMenu = {},
                                    onSelectLayoutMode = onSelectLayoutMode,
                                    onOpenApiKeyDialog = onOpenApiKeyDialog,
                                )
                                TabBar(
                                    selectedIndex = selectedDestinationIndex,
                                    tabs = destinations.map { it.label },
                                    onSelectTab = onSelectDestinationIndex,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        },
                    ) { innerPadding ->
                        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                            content(editorTabPlacement)
                        }
                    }
                }

                ModernChromeMode.NAV_RAIL -> {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = skin.palette.windowBackground,
                    ) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            NavigationRail(
                                containerColor = skin.palette.surface,
                                contentColor = skin.palette.ink,
                                modifier = Modifier.fillMaxHeight(),
                            ) {
                                destinations.forEachIndexed { index, target ->
                                    NavigationRailItem(
                                        selected = index == selectedDestinationIndex,
                                        onClick = { onSelectDestinationIndex(index) },
                                        icon = {
                                            Icon(
                                                imageVector = target.icon,
                                                contentDescription = null,
                                            )
                                        },
                                        label = { Text(target.label) },
                                    )
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                NavigationRailItem(
                                    selected = false,
                                    onClick = onOpenApiKeyDialog,
                                    icon = {
                                        Icon(
                                            imageVector = skin.icons.apiKey,
                                            contentDescription = null,
                                        )
                                    },
                                    label = { Text("Key") },
                                )
                            }
                            Surface(
                                color = skin.palette.outline,
                                modifier = Modifier.fillMaxHeight().widthIn(min = 1.dp, max = 1.dp),
                            ) {}
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .navigationBarsPadding(),
                            ) {
                                ModernHeaderBar(
                                    layoutMode = layoutMode,
                                    showMenuButton = false,
                                    showLayoutSwitcher = showLayoutSwitcherInHeader,
                                    accountBadgeText = accountBadgeText,
                                    onOpenMenu = {},
                                    onSelectLayoutMode = onSelectLayoutMode,
                                    onOpenApiKeyDialog = onOpenApiKeyDialog,
                                )
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    content(editorTabPlacement)
                                }
                            }
                        }
                    }
                }

                ModernChromeMode.MENU_DRIVEN -> {
                    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
                    val drawerScope = rememberCoroutineScope()

                    ModalNavigationDrawer(
                        drawerState = drawerState,
                        gesturesEnabled = drawerState.isOpen,
                        drawerContent = {
                            ModalDrawerSheet(modifier = Modifier.widthIn(max = 300.dp)) {
                                Column(
                                    modifier = Modifier
                                        .statusBarsPadding()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "FrankenTile",
                                        style = MaterialTheme.typography.titleLarge,
                                    )
                                    Text(
                                        text = accountBadgeText,
                                        style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                                        color = skin.palette.secondaryInk,
                                    )
                                }
                                Divider(Modifier)
                                Spacer(modifier = Modifier.padding(top = 4.dp))
                                destinations.forEachIndexed { index, target ->
                                    NavigationDrawerItem(
                                        icon = {
                                            Icon(
                                                imageVector = target.icon,
                                                contentDescription = null,
                                            )
                                        },
                                        label = { Text(target.label) },
                                        selected = index == selectedDestinationIndex,
                                        onClick = {
                                            onSelectDestinationIndex(index)
                                            drawerScope.launch { drawerState.close() }
                                        },
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                                    )
                                }
                                NavigationDrawerItem(
                                    icon = {
                                        Icon(
                                            imageVector = skin.icons.apiKey,
                                            contentDescription = null,
                                        )
                                    },
                                    label = { Text("API Key & Account") },
                                    selected = false,
                                    onClick = {
                                        drawerScope.launch { drawerState.close() }
                                        onOpenApiKeyDialog()
                                    },
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                                )
                                Divider(Modifier.padding(vertical = 8.dp))
                                Text(
                                    text = "Interface Layout",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = skin.palette.secondaryInk,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                )
                                NavigationLayoutMode.entries.forEach { mode ->
                                    NavigationDrawerItem(
                                        label = { Text(mode.displayLabel()) },
                                        selected = layoutMode == mode,
                                        onClick = {
                                            onSelectLayoutMode(mode)
                                            drawerScope.launch { drawerState.close() }
                                        },
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.navigationBarsPadding().padding(bottom = 8.dp))
                            }
                        },
                    ) {
                        Scaffold(
                            topBar = {
                                ModernHeaderBar(
                                    layoutMode = layoutMode,
                                    showMenuButton = true,
                                    showLayoutSwitcher = showLayoutSwitcherInHeader,
                                    accountBadgeText = accountBadgeText,
                                    onOpenMenu = { drawerScope.launch { drawerState.open() } },
                                    onSelectLayoutMode = onSelectLayoutMode,
                                    onOpenApiKeyDialog = onOpenApiKeyDialog,
                                )
                            },
                        ) { innerPadding ->
                            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                                content(editorTabPlacement)
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ModernHeaderBar(
        layoutMode: NavigationLayoutMode,
        showMenuButton: Boolean,
        showLayoutSwitcher: Boolean,
        accountBadgeText: String,
        onOpenMenu: () -> Unit,
        onSelectLayoutMode: (NavigationLayoutMode) -> Unit,
        onOpenApiKeyDialog: () -> Unit,
    ) {
        val skin = LocalFrankenTileSkin.current
        var layoutMenuExpanded by remember { mutableStateOf(false) }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = skin.palette.surface,
            border = BorderStroke(skin.metrics.borderWidth, skin.palette.outline),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showMenuButton) {
                    OutlinedButton(
                        onClick = onOpenMenu,
                        modifier = Modifier.heightIn(min = skin.metrics.buttonMinHeight),
                        shape = RoundedCornerShape(skin.metrics.buttonCornerRadius),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = skin.icons.menu,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Menu", style = MaterialTheme.typography.labelLarge)
                    }
                }

                Text(
                    text = "FrankenTile",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(modifier = Modifier.weight(1f))

                if (showLayoutSwitcher) {
                    Box {
                        OutlinedButton(
                            onClick = { layoutMenuExpanded = true },
                            modifier = Modifier.heightIn(min = skin.metrics.buttonMinHeight),
                            shape = RoundedCornerShape(skin.metrics.buttonCornerRadius),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = skin.icons.layout,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Layout: ${layoutMode.displayLabel()}",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        DropdownPopup(
                            expanded = layoutMenuExpanded,
                            onDismissRequest = { layoutMenuExpanded = false },
                            modifier = Modifier,
                        ) {
                            NavigationLayoutMode.entries.forEach { mode ->
                                DropdownMenuRow(
                                    label = mode.displayLabel(),
                                    selected = layoutMode == mode,
                                    onClick = {
                                        layoutMenuExpanded = false
                                        onSelectLayoutMode(mode)
                                    },
                                    modifier = Modifier,
                                    enabled = true,
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = onOpenApiKeyDialog,
                    modifier = Modifier.heightIn(min = skin.metrics.buttonMinHeight),
                    shape = RoundedCornerShape(skin.metrics.buttonCornerRadius),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = skin.icons.apiKey,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = accountBadgeText,
                        style = MaterialTheme.typography.labelMedium.withTabularNumerals(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
