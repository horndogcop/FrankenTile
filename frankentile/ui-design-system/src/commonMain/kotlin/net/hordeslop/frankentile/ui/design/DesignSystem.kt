// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.KeyboardType
import net.hordeslop.frankentile.core.model.ConfigFeedbackSeverity
import net.hordeslop.frankentile.core.model.ContrastLevel
import net.hordeslop.frankentile.core.model.DEFAULT_SEED_COLOR_ARGB
import net.hordeslop.frankentile.core.model.EditorTabPlacement
import net.hordeslop.frankentile.core.model.MaterialPaletteVariant
import net.hordeslop.frankentile.core.model.NavigationLayoutMode
import net.hordeslop.frankentile.core.model.ThemeMode
import net.hordeslop.frankentile.core.model.VisualStyle

object FrankenTileColors {
    val DarkCanvas = ModernDarkPalette.windowBackground
    val DarkSurface = ModernDarkPalette.surface
    val DarkHairline = ModernDarkPalette.outline
    val DarkInk = ModernDarkPalette.ink
    val DarkSecondaryInk = ModernDarkPalette.secondaryInk
    val DarkAccent = ModernDarkPalette.accent

    val LightCanvas = ModernLightPalette.windowBackground
    val LightSurface = ModernLightPalette.surface
    val LightHairline = ModernLightPalette.outline
    val LightInk = ModernLightPalette.ink
    val LightSecondaryInk = ModernLightPalette.secondaryInk
    val LightAccent = ModernLightPalette.accent

    val Queued = ModernDarkPalette.queued
    val InFlight = ModernDarkPalette.inFlight
    val Ready = ModernDarkPalette.ready
    val Warning = ModernDarkPalette.warning
    val Failed = ModernDarkPalette.failed
}

@Composable
fun FrankenTileTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    visualStyle: VisualStyle = VisualStyle.MODERN,
    systemDark: Boolean = true,
    materialPaletteVariant: MaterialPaletteVariant = MaterialPaletteVariant.DEFAULT,
    contrastLevel: ContrastLevel = ContrastLevel.DEFAULT,
    seedColorArgb: Long = DEFAULT_SEED_COLOR_ARGB,
    useDynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val dynamicScheme = if (visualStyle == VisualStyle.MODERN && useDynamicColor) {
        rememberPlatformDynamicColorScheme(isDark = useDark)
    } else {
        null
    }
    val baseSkin = remember(visualStyle, useDark, materialPaletteVariant, contrastLevel, seedColorArgb, dynamicScheme) {
        resolveFrankenTileSkin(
            style = visualStyle,
            isDark = useDark,
            materialPaletteVariant = materialPaletteVariant,
            contrastLevel = contrastLevel,
            seedColorArgb = seedColorArgb,
            dynamicColorScheme = dynamicScheme,
        )
    }
    val skin = if (visualStyle == VisualStyle.CLASSIC_WIN32) {
        val win32Font = rememberWin32TahomaFontFamily()
        baseSkin.copy(typography = win32Typography(fontFamily = win32Font))
    } else {
        baseSkin
    }
    CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
        MaterialTheme(
            colorScheme = skin.materialColorScheme ?: skin.palette.toMaterialColorScheme(isDark = useDark),
            typography = skin.typography,
            content = content,
        )
    }
}

@Composable
fun FtButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    LocalFrankenTileSkin.current.renderer.Button(
        label = label,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
    )
}

@Composable
fun FtOutlinedButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    LocalFrankenTileSkin.current.renderer.OutlinedButton(
        label = label,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
    )
}

@Composable
fun FtIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    LocalFrankenTileSkin.current.renderer.IconButton(
        icon = icon,
        contentDescription = contentDescription,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
    )
}

@Composable
fun FtTextButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    LocalFrankenTileSkin.current.renderer.TextButton(
        label = label,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
    )
}

@Composable
fun FtSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    LocalFrankenTileSkin.current.renderer.Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
    )
}

@Composable
fun FtSurfaceCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    LocalFrankenTileSkin.current.renderer.SurfaceContainer(
        modifier = modifier,
        title = title,
        subtitle = subtitle,
        content = content,
    )
}

@Composable
fun FtSectionHeader(
    title: String,
    subtitle: String? = null,
) {
    LocalFrankenTileSkin.current.renderer.SectionHeader(
        title = title,
        subtitle = subtitle,
    )
}

@Composable
fun FtBanner(
    message: String,
    isError: Boolean = false,
    modifier: Modifier = Modifier,
) {
    LocalFrankenTileSkin.current.renderer.Banner(
        message = message,
        isError = isError,
        modifier = modifier,
    )
}

@Composable
fun <T> FtOptionRow(
    label: String,
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    optionEnabled: (T) -> Boolean = { true },
    presentation: OptionPresentation = OptionPresentation.AUTO,
) {
    val skin = LocalFrankenTileSkin.current
    val items = options.map { opt ->
        FtOptionItem(label = optionLabel(opt), enabled = optionEnabled(opt))
    }
    skin.renderer.OptionRow(
        label = label,
        options = items,
        selectedIndex = options.indexOf(selected),
        onSelectIndex = { idx ->
            if (idx in options.indices) onSelect(options[idx])
        },
        minHeightDp = skin.metrics.buttonMinHeight.value.toInt(),
        presentation = presentation,
    )
}

@Composable
fun FtLabeledField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    isPassword: Boolean = false,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = if (isPassword) KeyboardType.Password else KeyboardType.Text,
    isError: Boolean = false,
    supportingText: String? = null,
) {
    LocalFrankenTileSkin.current.renderer.LabeledField(
        label = label,
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        placeholder = placeholder,
        isPassword = isPassword,
        singleLine = singleLine,
        keyboardType = keyboardType,
        isError = isError,
        supportingText = supportingText,
    )
}

/**
 * Skin-aware slider control.
 *
 * When the slider snaps to discrete values, pass either [steps] (number of interior uniform stops
 * between the range endpoints, matching Material 3 `Slider` semantics) or explicit ordered
 * [snapStops] (for integer/custom stop sets whose final interval may differ from the rest, such as
 * tile overlap). Win32 trackbar ticks are derived strictly from valid stop positions so every drawn
 * tick corresponds to a reachable thumb position.
 */
@Composable
fun FtSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    steps: Int = 0,
    snapStops: List<Float> = emptyList(),
    tickValues: List<Float> = emptyList(),
) {
    LocalFrankenTileSkin.current.renderer.Slider(
        value = value,
        onValueChange = onValueChange,
        valueRange = valueRange,
        modifier = modifier,
        enabled = enabled,
        steps = steps,
        snapStops = snapStops,
        tickValues = tickValues,
    )
}

/**
 * Combined slider and numeric text input with optional preset ticks and buttons. See [FtSlider] for
 * [steps], [snapStops], and [tickValues] semantics used to align trackbar ticks and discrete snapping.
 */
@Composable
fun FtSliderNumericField(
    label: String,
    valueText: String,
    onValueTextChange: (String) -> Unit,
    sliderValue: Float,
    sliderRange: ClosedFloatingPointRange<Float>,
    onSliderValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    unitLabel: String = "px",
    feedbackSeverity: ConfigFeedbackSeverity = ConfigFeedbackSeverity.NONE,
    feedbackMessage: String? = null,
    quickPresets: List<Int> = emptyList(),
    selectedPreset: Int? = null,
    onSelectPreset: ((Int) -> Unit)? = null,
    steps: Int = 0,
    snapStops: List<Float> = emptyList(),
    keyboardType: KeyboardType = KeyboardType.Number,
    fieldWidthDp: Int? = null,
    tickValues: List<Float> = emptyList(),
) {
    LocalFrankenTileSkin.current.renderer.SliderNumericField(
        label = label,
        valueText = valueText,
        onValueTextChange = onValueTextChange,
        sliderValue = sliderValue,
        sliderRange = sliderRange,
        onSliderValueChange = onSliderValueChange,
        modifier = modifier,
        unitLabel = unitLabel,
        feedbackSeverity = feedbackSeverity,
        feedbackMessage = feedbackMessage,
        quickPresets = quickPresets,
        selectedPreset = selectedPreset,
        onSelectPreset = onSelectPreset,
        steps = steps,
        snapStops = snapStops,
        keyboardType = keyboardType,
        fieldWidthDp = fieldWidthDp,
        tickValues = tickValues,
    )
}

/**
 * Compact labeled numeric input styled to match [FtSliderNumericField] header placement, vertical
 * alignment, and box dimensions across both Modern and Classic Win32 skins.
 */
@Composable
fun FtCompactNumericField(
    label: String,
    valueText: String,
    onValueTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    unitLabel: String = "",
    feedbackSeverity: ConfigFeedbackSeverity = ConfigFeedbackSeverity.NONE,
    feedbackMessage: String? = null,
    keyboardType: KeyboardType = KeyboardType.Number,
    fieldWidthDp: Int? = null,
) {
    LocalFrankenTileSkin.current.renderer.CompactNumericField(
        label = label,
        valueText = valueText,
        onValueTextChange = onValueTextChange,
        modifier = modifier,
        unitLabel = unitLabel,
        feedbackSeverity = feedbackSeverity,
        feedbackMessage = feedbackMessage,
        keyboardType = keyboardType,
        fieldWidthDp = fieldWidthDp,
    )
}

@Composable
fun FtDropdownTrigger(
    isExpanded: Boolean,
    contentDescription: String,
    stateDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    LocalFrankenTileSkin.current.renderer.DropdownTrigger(
        isExpanded = isExpanded,
        contentDescription = contentDescription,
        stateDescription = stateDescription,
        onClick = onClick,
        modifier = modifier,
        content = content,
    )
}

@Composable
fun FtDropdownPopup(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    LocalFrankenTileSkin.current.renderer.DropdownPopup(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        content = content,
    )
}

@Composable
fun FtDropdownMenuRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    LocalFrankenTileSkin.current.renderer.DropdownMenuRow(
        label = label,
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
    )
}

/**
 * Shared dropdown selector wrapping [FtDropdownTrigger], [FtDropdownPopup], and [FtDropdownMenuRow]
 * with anchor-matched popup width and single trailing chevron in Modern mode (Win32 renders its
 * own sunken/raised combo arrow button).
 */
@Composable
fun <T> FtDropdownSelector(
    label: String,
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    optionEnabled: (T) -> Boolean = { true },
) {
    val skin = LocalFrankenTileSkin.current
    var expanded by remember { mutableStateOf(false) }
    var anchorWidthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val menuWidth = with(density) { anchorWidthPx.toDp().coerceAtLeast(220.dp) }
    val selectedText = optionLabel(selected)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = skin.palette.secondaryInk,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { anchorWidthPx = it.width },
        ) {
            FtDropdownTrigger(
                isExpanded = expanded,
                contentDescription = "$label, current: $selectedText",
                stateDescription = if (expanded) "Expanded" else "Collapsed",
                onClick = { if (enabled) expanded = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = selectedText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (enabled) skin.palette.ink else skin.palette.disabledInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (!skin.capabilities.usesBeveledBorders) {
                    Icon(
                        imageVector = if (expanded) skin.icons.expandLess else skin.icons.expandMore,
                        contentDescription = null,
                        tint = skin.palette.secondaryInk,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            FtDropdownPopup(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.width(menuWidth),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    options.forEach { option ->
                        val itemEnabled = optionEnabled(option)
                        FtDropdownMenuRow(
                            label = optionLabel(option),
                            selected = option == selected,
                            enabled = itemEnabled,
                            onClick = {
                                expanded = false
                                onSelect(option)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FtProgressBar(
    modifier: Modifier = Modifier,
    progress: Float? = null,
) {
    LocalFrankenTileSkin.current.renderer.ProgressBar(
        progress = progress,
        modifier = modifier,
    )
}

@Composable
fun FtTabBar(
    selectedIndex: Int,
    tabs: List<String>,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    LocalFrankenTileSkin.current.renderer.TabBar(
        selectedIndex = selectedIndex,
        tabs = tabs,
        onSelectTab = onSelectTab,
        modifier = modifier,
    )
}

/**
 * Reusable property-sheet container pairing [FtTabBar] with a tabbed content pane.
 * In Classic Win32 mode, delegates to [ClassicWin32SkinRenderer.PropertySheet] so the sheet's
 * top raised bevel opens seamlessly beneath the active tab with zero double-border seam.
 * Set `fillHeight = false` when nesting a property sheet inside a scrollable parent.
 */
@Composable
fun FtPropertySheet(
    selectedIndex: Int,
    tabs: List<String>,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier,
    sheetModifier: Modifier = Modifier,
    fillHeight: Boolean = true,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit,
) {
    val skin = LocalFrankenTileSkin.current
    if (skin.capabilities.usesBeveledBorders) {
        ClassicWin32SkinRenderer.PropertySheet(
            selectedIndex = selectedIndex,
            tabs = tabs,
            onSelectTab = onSelectTab,
            modifier = modifier,
            sheetModifier = sheetModifier,
            fillHeight = fillHeight,
            verticalArrangement = verticalArrangement,
            content = content,
        )
    } else {
        Column(modifier = modifier.fillMaxWidth()) {
            FtTabBar(
                selectedIndex = selectedIndex,
                tabs = tabs,
                onSelectTab = onSelectTab,
                modifier = Modifier.fillMaxWidth(),
            )
            Column(
                modifier = (if (fillHeight) Modifier.weight(1f) else Modifier)
                    .fillMaxWidth()
                    .then(sheetModifier),
                verticalArrangement = verticalArrangement,
                content = content,
            )
        }
    }
}

@Composable
fun FtPreviewWell(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    LocalFrankenTileSkin.current.renderer.PreviewWell(
        modifier = modifier,
        content = content,
    )
}

@Composable
fun FtThumbnailWell(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    LocalFrankenTileSkin.current.renderer.ThumbnailWell(
        modifier = modifier,
        content = content,
    )
}

/**
 * Reusable sunken list-view well for scrollable collections (such as saved job history).
 * In Classic Win32 mode it renders a `windowBackground` pane with a 2-layer sunken bevel and
 * `2.dp` inner inset so flat list rows and dividers never clip the bevel edge.
 */
@Composable
fun FtListViewWell(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val skin = LocalFrankenTileSkin.current
    val frameMod = if (skin.capabilities.usesBeveledBorders) {
        modifier
            .background(skin.palette.windowBackground)
            .win32SunkenBevel(skin.palette)
            .padding(2.dp)
    } else {
        modifier
            .background(skin.palette.windowBackground)
            .border(skin.metrics.borderWidth, skin.palette.outline)
    }
    Box(modifier = frameMod, content = content)
}

/**
 * Read-only inset container for statistics cards (`FtQuotaSummaryCard`), informational panels,
 * and license viewers (`ThirdPartyLicensesDialog`). Distinct from [FtListViewWell] and editable
 * text fields: in Classic Win32 mode it uses `surfaceVariant` with an etched groove frame so
 * non-editable readouts are never confused with active `windowBackground` input fields.
 */
@Composable
fun FtInsetWell(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    LocalFrankenTileSkin.current.renderer.InsetWell(
        modifier = modifier,
        content = content,
    )
}

@Composable
fun FtFooterBar(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    LocalFrankenTileSkin.current.renderer.FooterBar(
        modifier = modifier,
        content = content,
    )
}

@Composable
fun FtDivider(modifier: Modifier = Modifier) {
    LocalFrankenTileSkin.current.renderer.Divider(modifier = modifier)
}

@Composable
fun FtDialogFrame(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    icon: ImageVector? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    LocalFrankenTileSkin.current.renderer.DialogFrame(
        title = title,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        icon = icon,
        content = content,
    )
}

/** Confirmation dialog guarding destructive or interruptive user actions. */
@Composable
fun FtConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = "Keep",
) {
    LocalFrankenTileSkin.current.renderer.ConfirmDialog(
        title = title,
        message = message,
        confirmLabel = confirmLabel,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        dismissLabel = dismissLabel,
    )
}

/** Single-field dialog for renaming items with inline validation and optional helper note. */
@Composable
fun FtRenameDialog(
    title: String,
    initialValue: String,
    fieldLabel: String = "Name",
    helperText: String? = null,
    confirmLabel: String = "Save",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    LocalFrankenTileSkin.current.renderer.RenameDialog(
        title = title,
        initialValue = initialValue,
        fieldLabel = fieldLabel,
        helperText = helperText,
        confirmLabel = confirmLabel,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

@Composable
fun FtNavigationShell(
    destinations: List<FtNavDestination>,
    selectedDestinationIndex: Int,
    layoutMode: NavigationLayoutMode,
    previousNonMenuLayoutMode: NavigationLayoutMode,
    accountBadgeText: String,
    onSelectDestinationIndex: (Int) -> Unit,
    onSelectLayoutMode: (NavigationLayoutMode) -> Unit,
    onOpenApiKeyDialog: () -> Unit,
    onOpenAboutDialog: () -> Unit = {},
    onOpenPreferencesDialog: () -> Unit = {},
    content: @Composable (EditorTabPlacement) -> Unit,
) {
    LocalFrankenTileSkin.current.renderer.NavigationShell(
        destinations = destinations,
        selectedDestinationIndex = selectedDestinationIndex,
        layoutMode = layoutMode,
        previousNonMenuLayoutMode = previousNonMenuLayoutMode,
        accountBadgeText = accountBadgeText,
        onSelectDestinationIndex = onSelectDestinationIndex,
        onSelectLayoutMode = onSelectLayoutMode,
        onOpenApiKeyDialog = onOpenApiKeyDialog,
        onOpenAboutDialog = onOpenAboutDialog,
        onOpenPreferencesDialog = onOpenPreferencesDialog,
        content = content,
    )
}

/** Clears text field focus and hides the software keyboard when tapping outside inputs. */
@Composable
fun Modifier.dismissKeyboardOnTap(): Modifier {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    return this.pointerInput(focusManager, keyboardController) {
        detectTapGestures(onTap = {
            focusManager.clearFocus()
            keyboardController?.hide()
        })
    }
}
