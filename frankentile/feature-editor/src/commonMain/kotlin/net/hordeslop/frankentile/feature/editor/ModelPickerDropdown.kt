// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.horde.HordeModelCompatibility
import net.hordeslop.frankentile.core.model.HordeModelInfo
import net.hordeslop.frankentile.ui.design.FtDivider
import net.hordeslop.frankentile.ui.design.FtDropdownPopup
import net.hordeslop.frankentile.ui.design.FtDropdownTrigger
import net.hordeslop.frankentile.ui.design.FtLabeledField
import net.hordeslop.frankentile.ui.design.FtOutlinedButton
import net.hordeslop.frankentile.ui.design.FtTextButton
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.withTabularNumerals

private const val INITIAL_DROPDOWN_LIMIT = 60

@Composable
internal fun SearchableI2iModelDropdown(
    selectedModelName: String,
    allModels: List<HordeModelInfo>,
    isLoadingModels: Boolean,
    onSelectModel: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val i2iModels = remember(allModels) {
        HordeModelCompatibility.filterImg2ImgSupported(allModels)
    }
    val excludedCount = (allModels.size - i2iModels.size).coerceAtLeast(0)
    val selectedInfo = remember(i2iModels, selectedModelName) {
        i2iModels.firstOrNull { it.name == selectedModelName }
    }

    var expanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showAllMatches by remember { mutableStateOf(false) }
    var anchorWidthPx by remember { mutableIntStateOf(0) }

    val filteredModels = remember(i2iModels, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            i2iModels
        } else {
            i2iModels.filter { model ->
                model.name.lowercase().contains(q) ||
                    (model.baseline?.lowercase()?.contains(q) == true) ||
                    HordeModelCompatibility.formatBaselineLabel(model.baseline).lowercase().contains(q) ||
                    (model.style?.lowercase()?.contains(q) == true)
            }
        }
    }
    val visibleModels = remember(filteredModels, showAllMatches) {
        if (showAllMatches || filteredModels.size <= INITIAL_DROPDOWN_LIMIT) {
            filteredModels
        } else {
            filteredModels.take(INITIAL_DROPDOWN_LIMIT)
        }
    }

    val density = LocalDensity.current
    val menuWidth = with(density) { anchorWidthPx.toDp().coerceAtLeast(280.dp) }

    val skin = LocalFrankenTileSkin.current
    val headerCaption = when {
        isLoadingModels -> "i2i Model · loading active models…"
        i2iModels.isNotEmpty() -> "i2i Model · ${i2iModels.size} compatible"
        else -> "i2i Model · tap Refresh Models to load"
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = headerCaption,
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
                contentDescription = "Select i2i model, current: $selectedModelName",
                stateDescription = if (expanded) "Expanded" else "Collapsed",
                onClick = {
                    showAllMatches = false
                    expanded = true
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = selectedModelName,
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
                            .testTag("i2i_model_modern_chevron"),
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
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FtLabeledField(
                        label = "Search i2i models",
                        value = searchQuery,
                        onValueChange = {
                            searchQuery = it
                            showAllMatches = false
                        },
                        placeholder = "Name, SDXL, SD 1.5, Flux…",
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    if (searchQuery.isNotEmpty()) {
                        FtTextButton(
                            label = "Clear",
                            onClick = {
                                searchQuery = ""
                                showAllMatches = false
                            },
                        )
                    }
                }

                val countSummary = when {
                    isLoadingModels && i2iModels.isEmpty() -> "Fetching models from AI Horde & models.aihorde.net…"
                    i2iModels.isEmpty() -> "No loaded models yet. Type a model name or refresh."
                    else -> buildString {
                        append("Showing ${filteredModels.size} of ${i2iModels.size} i2i models")
                        if (excludedCount > 0) append(" ($excludedCount non-i2i hidden)")
                    }
                }
                Text(
                    text = countSummary,
                    style = MaterialTheme.typography.labelSmall.withTabularNumerals(),
                    color = skin.palette.secondaryInk,
                )
            }

            FtDivider()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (visibleModels.isEmpty() && searchQuery.isBlank()) {
                    Text(
                        text = if (isLoadingModels) "Loading…" else "No compatible i2i models loaded.",
                        style = MaterialTheme.typography.bodySmall,
                        color = skin.palette.secondaryInk,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    )
                }

                visibleModels.forEach { model ->
                    val isSelected = model.name == selectedModelName
                    val rowBg = if (isSelected) skin.palette.selectionFill else Color.Transparent
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(rowBg)
                            .clickable {
                                onSelectModel(model.name)
                                expanded = false
                                searchQuery = ""
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        val isOffline = model.workerCount == 0
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = model.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = when {
                                    isSelected -> skin.palette.selectionText
                                    isOffline -> skin.palette.disabledInk
                                    else -> skin.palette.ink
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                            )
                            Text(
                                text = if (isOffline) "0w (offline)" else "${model.workerCount}w",
                                style = MaterialTheme.typography.labelSmall.withTabularNumerals(),
                                color = when {
                                    isSelected -> skin.palette.selectionText
                                    isOffline -> skin.palette.disabledInk
                                    else -> skin.palette.secondaryInk
                                },
                            )
                        }
                        val meta = buildList {
                            add(HordeModelCompatibility.formatBaselineLabel(model.baseline))
                            model.nativeResolution?.let { add("${it}px") }
                            if (model.nsfw) add("NSFW")
                            HordeModelCompatibility.formatRequirementsSummary(model.requirements)?.let(::add)
                        }.joinToString(" · ")
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                            color = if (isSelected) skin.palette.selectionText else skin.palette.secondaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (!showAllMatches && filteredModels.size > INITIAL_DROPDOWN_LIMIT) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        FtOutlinedButton(
                            label = "Show all ${filteredModels.size} matches",
                            onClick = { showAllMatches = true },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                val customCandidate = searchQuery.trim()
                if (customCandidate.isNotEmpty() && i2iModels.none { it.name.equals(customCandidate, ignoreCase = true) }) {
                    FtDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectModel(customCandidate)
                                expanded = false
                                searchQuery = ""
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Use custom model \"$customCandidate\"",
                            style = MaterialTheme.typography.bodyMedium,
                            color = skin.palette.accent,
                        )
                    }
                }
            }
        }
        }
        if (selectedInfo != null) {
            val baselineLabel = HordeModelCompatibility.formatBaselineLabel(selectedInfo.baseline)
            val resLabel = selectedInfo.nativeResolution?.let { " · ${it}px" } ?: ""
            val nsfwLabel = if (selectedInfo.nsfw) " · NSFW" else ""
            val workerLabel = if (selectedInfo.workerCount == 0) "0w (offline)" else "${selectedInfo.workerCount}w"
            val reqLabel = HordeModelCompatibility.formatRequirementsSummary(selectedInfo.requirements)
                ?.let { " · $it" }
                ?: ""
            Text(
                text = "$workerLabel · $baselineLabel$resLabel$nsfwLabel$reqLabel",
                style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                color = skin.palette.secondaryInk,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (selectedInfo.workerCount == 0) {
                Text(
                    text = "No active workers online; jobs will wait until a worker supports this model.",
                    style = MaterialTheme.typography.labelSmall,
                    color = skin.palette.secondaryInk,
                )
            }
        }
    }
}
