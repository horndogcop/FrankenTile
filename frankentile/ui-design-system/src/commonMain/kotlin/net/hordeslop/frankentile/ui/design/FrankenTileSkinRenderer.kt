// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import net.hordeslop.frankentile.core.model.ConfigFeedbackSeverity
import net.hordeslop.frankentile.core.model.EditorTabPlacement
import net.hordeslop.frankentile.core.model.NavigationLayoutMode

/** Skin-agnostic option item used by [FrankenTileSkinRenderer.OptionRow]. */
@Immutable
data class FtOptionItem(
    val label: String,
    val enabled: Boolean = true,
)

/** Controls how [FrankenTileSkinRenderer.OptionRow] renders options in Win32 mode. */
enum class OptionPresentation {
    /** Automatically uses Win32 radio circles for <= 4 short options, toggle pushbuttons otherwise. */
    AUTO,
    /** Always renders options as mutually-exclusive Win32 radio buttons. */
    RADIO,
    /** Always renders options as Win32 toggle pushbuttons regardless of option count. */
    TOGGLE_BUTTONS,
}

/** Skin-agnostic top-level navigation destination passed to [FrankenTileSkinRenderer.NavigationShell]. */
@Immutable
data class FtNavDestination(
    val id: String,
    val label: String,
    val icon: ImageVector,
)

/**
 * Abstract renderer contract separating UI semantics from visual toolkit drawing.
 * Feature modules call `Ft*` wrappers that delegate to the active skin renderer.
 */
interface FrankenTileSkinRenderer {
    @Composable
    fun SurfaceContainer(
        modifier: Modifier,
        title: String?,
        subtitle: String?,
        content: @Composable ColumnScope.() -> Unit,
    )

    @Composable
    fun SectionHeader(
        title: String,
        subtitle: String?,
    )

    @Composable
    fun Banner(
        message: String,
        isError: Boolean,
        modifier: Modifier,
    )

    @Composable
    fun Button(
        label: String,
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
    )

    @Composable
    fun OutlinedButton(
        label: String,
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
    )

    @Composable
    fun IconButton(
        icon: ImageVector,
        contentDescription: String,
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
    )

    @Composable
    fun TextButton(
        label: String,
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
    )

    @Composable
    fun Switch(
        checked: Boolean,
        onCheckedChange: (Boolean) -> Unit,
        modifier: Modifier,
        enabled: Boolean,
    )

    @Composable
    fun OptionRow(
        label: String,
        options: List<FtOptionItem>,
        selectedIndex: Int,
        onSelectIndex: (Int) -> Unit,
        minHeightDp: Int,
        presentation: OptionPresentation = OptionPresentation.AUTO,
    )

    @Composable
    fun LabeledField(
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
    )

    @Composable
    fun Slider(
        value: Float,
        onValueChange: (Float) -> Unit,
        valueRange: ClosedFloatingPointRange<Float>,
        modifier: Modifier,
        enabled: Boolean,
        steps: Int = 0,
        snapStops: List<Float> = emptyList(),
        tickValues: List<Float> = emptyList(),
    )

    @Composable
    fun SliderNumericField(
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
        steps: Int = 0,
        snapStops: List<Float> = emptyList(),
        keyboardType: KeyboardType = KeyboardType.Number,
        fieldWidthDp: Int? = null,
        tickValues: List<Float> = emptyList(),
    )

    @Composable
    fun CompactNumericField(
        label: String,
        valueText: String,
        onValueTextChange: (String) -> Unit,
        modifier: Modifier = Modifier,
        unitLabel: String = "",
        feedbackSeverity: ConfigFeedbackSeverity = ConfigFeedbackSeverity.NONE,
        feedbackMessage: String? = null,
        keyboardType: KeyboardType = KeyboardType.Number,
        fieldWidthDp: Int? = null,
    )

    @Composable
    fun DropdownTrigger(
        isExpanded: Boolean,
        contentDescription: String,
        stateDescription: String,
        onClick: () -> Unit,
        modifier: Modifier,
        content: @Composable RowScope.() -> Unit,
    )

    @Composable
    fun DropdownPopup(
        expanded: Boolean,
        onDismissRequest: () -> Unit,
        modifier: Modifier,
        content: @Composable ColumnScope.() -> Unit,
    )

    @Composable
    fun DropdownMenuRow(
        label: String,
        selected: Boolean,
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
    )

    @Composable
    fun ProgressBar(
        progress: Float?,
        modifier: Modifier,
    )

    @Composable
    fun TabBar(
        selectedIndex: Int,
        tabs: List<String>,
        onSelectTab: (Int) -> Unit,
        modifier: Modifier,
    )

    @Composable
    fun PreviewWell(
        modifier: Modifier,
        content: @Composable BoxScope.() -> Unit,
    )

    @Composable
    fun ThumbnailWell(
        modifier: Modifier,
        content: @Composable BoxScope.() -> Unit,
    )

    /**
     * Read-only container for non-editable summary stats, info boxes, and copyable document
     * text (such as account quota cards and third-party license viewers).
     *
     * Skins must visually distinguish this container from editable text inputs (for example,
     * Classic Win32 uses `surfaceVariant` with an etched frame instead of `windowBackground`
     * with a 2-layer sunken bevel).
     */
    @Composable
    fun InsetWell(
        modifier: Modifier,
        content: @Composable ColumnScope.() -> Unit,
    )

    @Composable
    fun FooterBar(
        modifier: Modifier,
        content: @Composable ColumnScope.() -> Unit,
    )

    @Composable
    fun Divider(
        modifier: Modifier,
    )

    @Composable
    fun DialogFrame(
        title: String?,
        onDismissRequest: () -> Unit,
        modifier: Modifier,
        icon: ImageVector?,
        content: @Composable ColumnScope.() -> Unit,
    )

    @Composable
    fun ConfirmDialog(
        title: String,
        message: String,
        confirmLabel: String,
        onConfirm: () -> Unit,
        onDismiss: () -> Unit,
        dismissLabel: String,
    )

    @Composable
    fun RenameDialog(
        title: String,
        initialValue: String,
        fieldLabel: String,
        helperText: String?,
        confirmLabel: String,
        onConfirm: (String) -> Unit,
        onDismiss: () -> Unit,
    )

    @Composable
    fun NavigationShell(
        destinations: List<FtNavDestination>,
        selectedDestinationIndex: Int,
        layoutMode: NavigationLayoutMode,
        previousNonMenuLayoutMode: NavigationLayoutMode,
        accountBadgeText: String,
        onSelectDestinationIndex: (Int) -> Unit,
        onSelectLayoutMode: (NavigationLayoutMode) -> Unit,
        onOpenApiKeyDialog: () -> Unit,
        onOpenAboutDialog: () -> Unit,
        onOpenPreferencesDialog: () -> Unit = {},
        content: @Composable (EditorTabPlacement) -> Unit,
    )
}
