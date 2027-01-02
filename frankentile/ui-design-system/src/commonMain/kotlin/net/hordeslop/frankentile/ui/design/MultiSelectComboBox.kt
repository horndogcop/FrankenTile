// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Reusable skin-aware multi-select combobox pairing a clean single-line [FtDropdownTrigger]
 * with a searchable [FtDropdownPopup] containing `windowBackground` per-row checkboxes and
 * quick Select / Clear actions. Metadata stays outside the closed trigger.
 */
@Composable
fun <T> FtMultiSelectComboBox(
    label: String,
    closedLabel: String,
    contentDescription: String,
    items: List<T>,
    selectedKeys: Set<String>,
    itemKey: (T) -> String,
    itemLabel: (T) -> String,
    onToggleKey: (String) -> Unit,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    itemTrailingLabel: (T) -> String? = { null },
    itemSupportingText: (T) -> String? = { null },
    itemMuted: (T) -> Boolean = { false },
    itemEnabled: (T) -> Boolean = { true },
    onSelectAllVisible: ((List<String>) -> Unit)? = null,
    onClearAll: (() -> Unit)? = null,
    searchLabel: String = "Search",
    searchPlaceholder: String = "Filter options…",
    summaryCaption: String? = null,
    emptyMessage: String = "No options available.",
    initialVisibleLimit: Int = 60,
    minPopupWidthDp: Int = 280,
    triggerChevronTestTag: String? = null,
    footerContent: (@Composable ColumnScope.(dismiss: () -> Unit) -> Unit)? = null,
    supportingContentBelow: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val skin = LocalFrankenTileSkin.current
    var expanded by remember { mutableStateOf(false) }
    var showAllMatches by remember { mutableStateOf(false) }
    var anchorWidthPx by remember { mutableIntStateOf(0) }

    val visibleItems = remember(items, showAllMatches, initialVisibleLimit) {
        if (showAllMatches || items.size <= initialVisibleLimit) {
            items
        } else {
            items.take(initialVisibleLimit)
        }
    }

    val density = LocalDensity.current
    val menuWidth = with(density) { anchorWidthPx.toDp().coerceAtLeast(minPopupWidthDp.dp) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.withTabularNumerals(),
            color = skin.palette.secondaryInk,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { anchorWidthPx = it.width },
        ) {
            FtDropdownTrigger(
                isExpanded = expanded,
                contentDescription = contentDescription,
                stateDescription = if (expanded) "Expanded" else "Collapsed",
                onClick = {
                    showAllMatches = false
                    expanded = !expanded
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = closedLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = skin.palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (!skin.capabilities.usesBeveledBorders) {
                    Icon(
                        imageVector = if (expanded) skin.icons.expandLess else skin.icons.expandMore,
                        contentDescription = null,
                        tint = skin.palette.secondaryInk,
                        modifier = Modifier
                            .size(18.dp)
                            .then(
                                if (triggerChevronTestTag != null) {
                                    Modifier.testTag(triggerChevronTestTag)
                                } else {
                                    Modifier
                                },
                            ),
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
                        .background(skin.palette.windowBackground)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FtLabeledField(
                            label = searchLabel,
                            value = searchQuery,
                            onValueChange = {
                                onSearchQueryChange(it)
                                showAllMatches = false
                            },
                            placeholder = searchPlaceholder,
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        if (searchQuery.isNotEmpty()) {
                            FtTextButton(
                                label = "Clear search",
                                onClick = {
                                    onSearchQueryChange("")
                                    showAllMatches = false
                                },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        if (summaryCaption != null) {
                            Text(
                                text = summaryCaption,
                                style = MaterialTheme.typography.labelSmall.withTabularNumerals(),
                                color = skin.palette.secondaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                            )
                        } else {
                            Box(modifier = Modifier.weight(1f))
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (onSelectAllVisible != null && items.isNotEmpty()) {
                                FtTextButton(
                                    label = "Select all",
                                    onClick = { onSelectAllVisible(items.map(itemKey)) },
                                )
                            }
                            if (onClearAll != null && selectedKeys.isNotEmpty()) {
                                FtTextButton(
                                    label = "Clear",
                                    onClick = onClearAll,
                                )
                            }
                        }
                    }
                }

                FtDivider()

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .background(skin.palette.windowBackground)
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (visibleItems.isEmpty() && searchQuery.isBlank()) {
                        Text(
                            text = emptyMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = skin.palette.secondaryInk,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }

                    visibleItems.forEach { item ->
                        val key = itemKey(item)
                        val checked = key in selectedKeys
                        val enabled = itemEnabled(item)
                        val muted = itemMuted(item)
                        val rowBg = if (checked) skin.palette.selectionFill else skin.palette.windowBackground
                        val primaryColor = when {
                            checked -> skin.palette.selectionText
                            !enabled || muted -> skin.palette.disabledInk
                            else -> skin.palette.ink
                        }
                        val secondaryColor = when {
                            checked -> skin.palette.selectionText
                            !enabled || muted -> skin.palette.disabledInk
                            else -> skin.palette.secondaryInk
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(rowBg)
                                .toggleable(
                                    value = checked,
                                    enabled = enabled,
                                    role = Role.Checkbox,
                                    onValueChange = { onToggleKey(key) },
                                )
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FtMultiSelectCheckBoxMark(
                                checked = checked,
                                enabled = enabled,
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = itemLabel(item),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                                        color = primaryColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                                    )
                                    val trailing = itemTrailingLabel(item)
                                    if (!trailing.isNullOrBlank()) {
                                        Text(
                                            text = trailing,
                                            style = MaterialTheme.typography.labelSmall.withTabularNumerals(),
                                            color = secondaryColor,
                                        )
                                    }
                                }
                                val supporting = itemSupportingText(item)
                                if (!supporting.isNullOrBlank()) {
                                    Text(
                                        text = supporting,
                                        style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                                        color = secondaryColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    if (!showAllMatches && items.size > initialVisibleLimit) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            FtOutlinedButton(
                                label = "Show all ${items.size} matches",
                                onClick = { showAllMatches = true },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    footerContent?.invoke(this) { expanded = false }
                }

                FtDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(skin.palette.surface)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    FtOutlinedButton(
                        label = "Done",
                        onClick = { expanded = false },
                    )
                }
            }
        }
        supportingContentBelow?.invoke(this)
    }
}

@Composable
private fun FtMultiSelectCheckBoxMark(
    checked: Boolean,
    enabled: Boolean,
) {
    val skin = LocalFrankenTileSkin.current
    val palette = skin.palette
    val useWin32 = skin.capabilities.usesBeveledBorders

    if (useWin32) {
        val fill = if (enabled) palette.windowBackground else palette.surface
        val checkColor = if (enabled) palette.ink else palette.disabledInk
        Box(
            modifier = Modifier
                .size(14.dp)
                .background(fill)
                .win32SunkenBevel(palette),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Canvas(modifier = Modifier.size(9.dp)) {
                    val px = 1.6.dp.toPx()
                    val path = Path().apply {
                        moveTo(size.width * 0.1f, size.height * 0.52f)
                        lineTo(size.width * 0.4f, size.height * 0.85f)
                        lineTo(size.width * 0.92f, size.height * 0.15f)
                    }
                    drawPath(path, color = checkColor, style = Stroke(width = px))
                }
            }
        }
    } else {
        val borderColor = when {
            !enabled -> palette.disabledInk
            checked -> palette.accent
            else -> palette.outline
        }
        val fillColor = when {
            !enabled -> Color.Transparent
            checked -> palette.accent
            else -> palette.windowBackground
        }
        Box(
            modifier = Modifier
                .size(18.dp)
                .background(fillColor, RoundedCornerShape(4.dp))
                .border(1.5.dp, borderColor, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Canvas(modifier = Modifier.size(11.dp)) {
                    val px = 1.8.dp.toPx()
                    val path = Path().apply {
                        moveTo(size.width * 0.12f, size.height * 0.52f)
                        lineTo(size.width * 0.4f, size.height * 0.82f)
                        lineTo(size.width * 0.9f, size.height * 0.18f)
                    }
                    drawPath(path, color = Color.White, style = Stroke(width = px))
                }
            }
        }
    }
}
