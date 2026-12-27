// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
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
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.calf.ui.toggle.AdaptiveSwitch
import net.hordeslop.frankentile.core.model.ConfigFeedbackSeverity
import net.hordeslop.frankentile.core.model.ThemeMode

object FrankenTileColors {
    val DarkCanvas = Color(0xFF111316)
    val DarkSurface = Color(0xFF181B20)
    val DarkHairline = Color(0xFF2A2F38)
    val DarkInk = Color(0xFFECEFF4)
    val DarkSecondaryInk = Color(0xFF9BA3B2)
    val DarkAccent = Color(0xFF2DD4BF)

    val LightCanvas = Color(0xFFF3F4F6)
    val LightSurface = Color(0xFFFFFFFF)
    val LightHairline = Color(0xFFE0E4EA)
    val LightInk = Color(0xFF14171C)
    val LightSecondaryInk = Color(0xFF5A6373)
    val LightAccent = Color(0xFF0F766E)

    val Queued = Color(0xFF64748B)
    val InFlight = Color(0xFF38BDF8)
    val Ready = Color(0xFF22C55E)
    val Warning = Color(0xFFF59E0B)
    val Failed = Color(0xFFEF4444)
}

private val DarkPalette = darkColorScheme(
    primary = FrankenTileColors.DarkAccent,
    onPrimary = Color(0xFF08201D),
    background = FrankenTileColors.DarkCanvas,
    surface = FrankenTileColors.DarkSurface,
    surfaceVariant = Color(0xFF1F242C),
    outline = FrankenTileColors.DarkHairline,
    onBackground = FrankenTileColors.DarkInk,
    onSurface = FrankenTileColors.DarkInk,
    onSurfaceVariant = FrankenTileColors.DarkSecondaryInk,
    error = FrankenTileColors.Failed,
)

private val LightPalette = lightColorScheme(
    primary = FrankenTileColors.LightAccent,
    onPrimary = Color(0xFFFFFFFF),
    background = FrankenTileColors.LightCanvas,
    surface = FrankenTileColors.LightSurface,
    surfaceVariant = Color(0xFFE8ECF1),
    outline = FrankenTileColors.LightHairline,
    onBackground = FrankenTileColors.LightInk,
    onSurface = FrankenTileColors.LightInk,
    onSurfaceVariant = FrankenTileColors.LightSecondaryInk,
    error = Color(0xFFDC2626),
)

@Composable
fun FrankenTileTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    systemDark: Boolean = true,
    content: @Composable () -> Unit,
) {
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    MaterialTheme(
        colorScheme = if (useDark) DarkPalette else LightPalette,
        content = content,
    )
}

@Composable
fun FtButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        Text(text = label)
    }
}

@Composable
fun FtOutlinedButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        Text(text = label)
    }
}

@Composable
fun FtSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    AdaptiveSwitch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
    )
}

@Composable
fun FtSurfaceCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

@Composable
fun FtSectionHeader(
    title: String,
    subtitle: String? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun FtBanner(
    message: String,
    isError: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val border = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                liveRegion = if (isError) LiveRegionMode.Assertive else LiveRegionMode.Polite
            },
        color = border.copy(alpha = 0.12f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, border.copy(alpha = 0.55f)),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

@Composable
fun <T> FtOptionRow(
    label: String,
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { option ->
                val isSelected = option == selected
                OutlinedButton(
                    onClick = { onSelect(option) },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics {
                            this.selected = isSelected
                            role = Role.RadioButton
                        },
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (isSelected) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        } else {
                            Color.Transparent
                        },
                        contentColor = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    ),
                ) {
                    Text(text = optionLabel(option), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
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
                TextButton(
                    onClick = { passwordVisible = !passwordVisible },
                    modifier = Modifier.semantics { contentDescription = toggleDescription },
                ) {
                    Text(if (passwordVisible) "Hide" else "Show")
                }
            }
        } else {
            null
        },
        modifier = modifier.fillMaxWidth(),
    )
}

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
) {
    val isError = feedbackSeverity == ConfigFeedbackSeverity.ERROR
    val isWarning = feedbackSeverity == ConfigFeedbackSeverity.WARNING
    val fieldColors = when (feedbackSeverity) {
        ConfigFeedbackSeverity.WARNING -> OutlinedTextFieldDefaults.colors(
            focusedBorderColor = FrankenTileColors.Warning,
            unfocusedBorderColor = FrankenTileColors.Warning,
            focusedLabelColor = FrankenTileColors.Warning,
            unfocusedLabelColor = FrankenTileColors.Warning,
            cursorColor = FrankenTileColors.Warning,
        )
        else -> OutlinedTextFieldDefaults.colors()
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                modifier = Modifier
                    .weight(1f)
                    .semantics {
                        contentDescription = label
                        stateDescription = "${valueText.ifBlank { "0" }} $unitLabel"
                    },
            )
            OutlinedTextField(
                value = valueText,
                onValueChange = onValueTextChange,
                singleLine = true,
                isError = isError,
                colors = fieldColors,
                suffix = { Text(unitLabel, style = MaterialTheme.typography.labelMedium) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .width(120.dp)
                    .semantics { contentDescription = "$label manual input" },
            )
        }
        if (quickPresets.isNotEmpty() && onSelectPreset != null) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                quickPresets.forEach { preset ->
                    val isSelected = selectedPreset == preset
                    OutlinedButton(
                        onClick = { onSelectPreset(preset) },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .semantics {
                                this.selected = isSelected
                                role = Role.RadioButton
                            },
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (isSelected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            } else {
                                Color.Transparent
                            },
                            contentColor = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        ),
                    ) {
                        Text(text = "$preset", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        if (!feedbackMessage.isNullOrBlank()) {
            val messageColor = when (feedbackSeverity) {
                ConfigFeedbackSeverity.ERROR -> MaterialTheme.colorScheme.error
                ConfigFeedbackSeverity.WARNING -> FrankenTileColors.Warning
                ConfigFeedbackSeverity.NONE -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Text(
                text = feedbackMessage,
                style = MaterialTheme.typography.bodySmall,
                color = messageColor,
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = { Text(text = message) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(dismissLabel)
            }
        },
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
    var draft by remember(initialValue) { mutableStateOf(initialValue) }
    val trimmed = draft.trim()
    val isValid = trimmed.isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text(fieldLabel) },
                    singleLine = true,
                    isError = !isValid,
                    supportingText = if (!isValid) {
                        { Text("Name cannot be blank.") }
                    } else null,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!helperText.isNullOrBlank()) {
                    Text(
                        text = helperText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(trimmed) },
                enabled = isValid,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Cancel")
            }
        },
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
