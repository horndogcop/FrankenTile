// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.ColorMatchMode
import net.hordeslop.frankentile.core.model.ContrastLevel
import net.hordeslop.frankentile.core.model.EdgePaddingMode
import net.hordeslop.frankentile.core.model.ExportFormat
import net.hordeslop.frankentile.core.model.FeatherCurve
import net.hordeslop.frankentile.core.model.FrankenTileError
import net.hordeslop.frankentile.core.model.EditorColumnLayout
import net.hordeslop.frankentile.core.model.MaterialPaletteVariant
import net.hordeslop.frankentile.core.model.NavigationLayoutMode
import net.hordeslop.frankentile.core.model.ScaleMismatchStrategy
import net.hordeslop.frankentile.core.model.ThemeMode
import net.hordeslop.frankentile.core.model.UserQuota
import net.hordeslop.frankentile.core.model.VisualStyle
import net.hordeslop.frankentile.core.model.toReadableMessage
import net.hordeslop.frankentile.core.model.formatDecimal as coreFormatDecimal

@Composable
fun FtSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: Boolean = true,
) {
    val skin = LocalFrankenTileSkin.current
    val primaryColor = if (enabled) skin.palette.ink else skin.palette.disabledInk
    val secondaryColor = if (enabled) skin.palette.secondaryInk else skin.palette.disabledInk
    if (skin.capabilities.usesCheckboxForSwitch) {
        val hasDesc = !description.isNullOrBlank()
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = skin.metrics.checkboxRowMinHeight)
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Checkbox,
                    onValueChange = onCheckedChange,
                )
                .padding(vertical = 2.dp),
            verticalAlignment = if (hasDesc) Alignment.Top else Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = if (hasDesc) Modifier.padding(top = 1.dp) else Modifier,
            ) {
                FtSwitch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    enabled = enabled,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = primaryColor,
                )
                if (hasDesc) {
                    Text(
                        text = description!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryColor,
                    )
                }
            }
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = skin.metrics.touchMinHitTarget)
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = onCheckedChange,
                )
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(skin.metrics.controlGap),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = primaryColor,
                )
                if (!description.isNullOrBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryColor,
                    )
                }
            }
            FtSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
}

@Composable
fun FtKeyValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val skin = LocalFrankenTileSkin.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = skin.palette.secondaryInk,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
            color = skin.palette.ink,
        )
    }
}

@Composable
fun FtLinkRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "$label: $value",
) {
    val skin = LocalFrankenTileSkin.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = skin.metrics.touchMinHitTarget)
            .clickable(
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) {
                this.contentDescription = contentDescription
            },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = skin.palette.secondaryInk,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = skin.palette.accent,
            textDecoration = TextDecoration.Underline,
        )
    }
}

/** Shared summary block displaying validated AI Horde username, kudos balance, and concurrency. */
@Composable
fun FtQuotaSummaryCard(
    quota: UserQuota,
    modifier: Modifier = Modifier,
    includeActiveGenerations: Boolean = false,
) {
    val skin = LocalFrankenTileSkin.current
    FtInsetWell(modifier = modifier) {
        FtKeyValueRow("User Name", quota.username?.takeIf { it.isNotBlank() } ?: "Anonymous#0")
        FtKeyValueRow("Kudos Balance", formatDecimal(quota.kudos, 1))
        FtKeyValueRow("Concurrency", quota.concurrency.toString())
        if (includeActiveGenerations) {
            FtKeyValueRow("Active Image Tasks", quota.activeGenerations.image.size.toString())
            FtKeyValueRow("Active Alchemy Tasks", quota.activeGenerations.alchemy.size.toString())
            val allIds = quota.activeGenerations.image + quota.activeGenerations.alchemy
            if (allIds.isNotEmpty()) {
                Text(
                    text = "IDs: ${allIds.joinToString(", ")}",
                    style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                    color = skin.palette.secondaryInk,
                )
            }
        }
    }
}

fun formatBytes(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe < 1_024L -> "$safe B"
        safe < 1_024L * 1_024L -> "${formatDecimal(safe / 1_024.0, 1)} KB"
        safe < 1_024L * 1_024L * 1_024L -> "${formatDecimal(safe / (1_024.0 * 1_024.0), 2)} MB"
        else -> "${formatDecimal(safe / (1_024.0 * 1_024.0 * 1_024.0), 2)} GB"
    }
}

fun formatDecimal(value: Double, decimals: Int = 2): String = coreFormatDecimal(value, decimals)

fun formatFrankenTileError(error: FrankenTileError): String = error.toReadableMessage()

fun formatScaleFactor(scale: Double): String {
    val trimmed = formatDecimal(scale, 3).trimEnd('0').trimEnd('.')
    return "${trimmed}×"
}

fun EditorColumnLayout.displayLabel(): String = when (this) {
    EditorColumnLayout.ADAPTIVE -> "Adaptive"
    EditorColumnLayout.SINGLE_COLUMN -> "Single"
    EditorColumnLayout.TWO_COLUMNS -> "Two"
}

fun NavigationLayoutMode.displayLabel(): String = when (this) {
    NavigationLayoutMode.ADAPTIVE -> "Adaptive"
    NavigationLayoutMode.TOP_TABS -> "Top Tabs"
    NavigationLayoutMode.BOTTOM_BAR -> "Bottom Bar"
    NavigationLayoutMode.MENU_DRIVEN -> "Menu-Driven"
}

fun ThemeMode.displayLabel(): String = when (this) {
    ThemeMode.SYSTEM -> "System"
    ThemeMode.DARK -> "Dark"
    ThemeMode.LIGHT -> "Light"
}

fun VisualStyle.displayLabel(): String = when (this) {
    VisualStyle.MODERN -> "Modern"
    VisualStyle.CLASSIC_WIN32 -> "Classic Win32"
}

fun MaterialPaletteVariant.displayLabel(): String = when (this) {
    MaterialPaletteVariant.DEFAULT -> "Default (Teal)"
    MaterialPaletteVariant.MONOCHROME -> "Monochrome"
    MaterialPaletteVariant.NEUTRAL -> "Neutral"
    MaterialPaletteVariant.TONAL_SPOT -> "Tonal Spot"
    MaterialPaletteVariant.VIBRANT -> "Vibrant"
    MaterialPaletteVariant.EXPRESSIVE -> "Expressive"
    MaterialPaletteVariant.FIDELITY -> "Fidelity"
    MaterialPaletteVariant.CONTENT -> "Content"
    MaterialPaletteVariant.RAINBOW -> "Rainbow"
    MaterialPaletteVariant.FRUIT_SALAD -> "Fruit Salad"
}

fun ContrastLevel.displayLabel(): String = when (this) {
    ContrastLevel.REDUCED -> "Reduced"
    ContrastLevel.DEFAULT -> "Default"
    ContrastLevel.MEDIUM -> "Medium"
    ContrastLevel.HIGH -> "High"
}

fun ExportFormat.displayLabel(): String = when (this) {
    ExportFormat.MATCH_SOURCE -> "Match Source"
    ExportFormat.WEBP -> "WebP"
    ExportFormat.PNG -> "PNG"
    ExportFormat.JPEG -> "JPEG"
}

fun EdgePaddingMode.displayLabel(): String = when (this) {
    EdgePaddingMode.MIRROR_REFLECT -> "Mirror Reflect"
    EdgePaddingMode.CLAMP_EDGE -> "Clamp Edge"
    EdgePaddingMode.ZERO_TRANSPARENT -> "Zero Transparent"
}

fun FeatherCurve.displayLabel(): String = when (this) {
    FeatherCurve.COSINE -> "Cosine"
    FeatherCurve.SMOOTHSTEP -> "Smoothstep"
    FeatherCurve.LINEAR -> "Linear"
}

fun ColorMatchMode.displayLabel(): String = when (this) {
    ColorMatchMode.NONE -> "None"
    ColorMatchMode.LINEAR_GAIN_OFFSET -> "Linear Gain/Offset"
    ColorMatchMode.OVERLAP_MEAN_SHIFT -> "Overlap Mean Shift"
}

fun ScaleMismatchStrategy.displayLabel(): String = when (this) {
    ScaleMismatchStrategy.RESIZE_BEFORE_I2I -> "Local Resize Before i2i"
    ScaleMismatchStrategy.I2I_AT_NATIVE_THEN_RESIZE -> "Full-Native i2i -> Downscale After"
    ScaleMismatchStrategy.SERVER_LATENT_RESIZE -> "Server Latent Downscale (Horde)"
}

fun ScaleMismatchStrategy.descriptionText(): String = when (this) {
    ScaleMismatchStrategy.RESIZE_BEFORE_I2I ->
        "Resizes pre-upscaled tiles locally to the i2i target, edge-pads to a multiple of 64, and uploads 1:1."
    ScaleMismatchStrategy.I2I_AT_NATIVE_THEN_RESIZE ->
        "Runs i2i at full native pre-upscaled resolution (when <= 2048 px per tile), then resizes locally after stitching."
    ScaleMismatchStrategy.SERVER_LATENT_RESIZE ->
        "Uploads native tiles and requests smaller multiple-of-64 dimensions so AI Horde workers downscale in latent space."
}
