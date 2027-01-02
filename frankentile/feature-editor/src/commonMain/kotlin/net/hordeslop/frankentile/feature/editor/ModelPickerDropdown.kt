// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.feature.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.horde.HordeModelCompatibility
import net.hordeslop.frankentile.core.model.HordeModelInfo
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.ui.design.FtDivider
import net.hordeslop.frankentile.ui.design.FtMultiSelectComboBox
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.withTabularNumerals

@Composable
internal fun SearchableI2iModelDropdown(
    selectedModels: List<String>,
    allModels: List<HordeModelInfo>,
    isLoadingModels: Boolean,
    onUpdateModels: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val i2iModels = remember(allModels) {
        HordeModelCompatibility.filterImg2ImgSupported(allModels)
    }
    val excludedCount = (allModels.size - i2iModels.size).coerceAtLeast(0)
    val activeSelection = remember(selectedModels) {
        UpscaleModeConfig.Img2Img.normalizeModelList(selectedModels)
    }
    val selectedSet = remember(activeSelection) { activeSelection.toSet() }
    val selectedInfos = remember(i2iModels, activeSelection) {
        val byName = i2iModels.associateBy { it.name }
        activeSelection.mapNotNull { byName[it] }
    }

    var searchQuery by remember { mutableStateOf("") }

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

    val skin = LocalFrankenTileSkin.current
    val headerCaption = when {
        isLoadingModels -> "i2i Models · loading active models…"
        i2iModels.isNotEmpty() -> "i2i Models · ${i2iModels.size} compatible"
        else -> "i2i Models · tap Refresh Models to load"
    }
    val closedLabel = when (activeSelection.size) {
        0 -> "Auto (any i2i model)"
        1 -> activeSelection.first()
        else -> "${activeSelection.size} selected · ${activeSelection.first()}…"
    }
    val countSummary = when {
        isLoadingModels && i2iModels.isEmpty() -> "Fetching models from AI Horde & models.aihorde.net…"
        i2iModels.isEmpty() -> "No loaded models yet. Type a model name or refresh."
        else -> buildString {
            append("${filteredModels.size}/${i2iModels.size} i2i")
            if (excludedCount > 0) append(" ($excludedCount non-i2i hidden)")
        }
    }

    FtMultiSelectComboBox(
        label = headerCaption,
        closedLabel = closedLabel,
        contentDescription = "Select i2i models, current: $closedLabel",
        items = filteredModels,
        selectedKeys = selectedSet,
        itemKey = { it.name },
        itemLabel = { it.name },
        itemTrailingLabel = { model -> if (model.workerCount == 0) "0w (offline)" else "${model.workerCount}w" },
        itemSupportingText = { model ->
            buildList {
                add(HordeModelCompatibility.formatBaselineLabel(model.baseline))
                model.nativeResolution?.let { add("${it}px") }
                if (model.nsfw) add("NSFW")
                HordeModelCompatibility.formatRequirementsSummary(model.requirements)?.let(::add)
            }.joinToString(" · ")
        },
        itemMuted = { it.workerCount == 0 },
        onToggleKey = { toggledName ->
            val next = if (toggledName in selectedSet) {
                activeSelection.filterNot { it == toggledName }
            } else {
                activeSelection + toggledName
            }
            onUpdateModels(next)
        },
        onSelectAllVisible = { visibleNames ->
            onUpdateModels(activeSelection + visibleNames)
        },
        onClearAll = { onUpdateModels(emptyList()) },
        searchQuery = searchQuery,
        onSearchQueryChange = { searchQuery = it },
        searchLabel = "Search i2i models",
        searchPlaceholder = "Name, SDXL, SD 1.5, Flux…",
        summaryCaption = countSummary,
        emptyMessage = if (isLoadingModels) "Loading…" else "No compatible i2i models loaded.",
        triggerChevronTestTag = "i2i_model_modern_chevron",
        modifier = modifier,
        footerContent = { dismiss ->
            val customCandidate = searchQuery.trim()
            if (customCandidate.isNotEmpty() && i2iModels.none { it.name.equals(customCandidate, ignoreCase = true) }) {
                FtDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (customCandidate !in selectedSet) {
                                onUpdateModels(activeSelection + customCandidate)
                            }
                            searchQuery = ""
                            dismiss()
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Add custom model \"$customCandidate\"",
                        style = MaterialTheme.typography.bodyMedium,
                        color = skin.palette.accent,
                    )
                }
            }
        },
        supportingContentBelow = {
            if (activeSelection.isEmpty()) {
                Text(
                    text = "No model pinned; AI Horde will route tiles to any eligible i2i worker.",
                    style = MaterialTheme.typography.bodySmall,
                    color = skin.palette.secondaryInk,
                )
            } else if (selectedInfos.size == 1 && activeSelection.size == 1) {
                val selectedInfo = selectedInfos.first()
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
            } else if (selectedInfos.isNotEmpty()) {
                val totalWorkers = HordeModelCompatibility.aggregateWorkerCount(selectedInfos)
                val baselines = selectedInfos
                    .map { HordeModelCompatibility.formatBaselineLabel(it.baseline) }
                    .distinct()
                    .joinToString(", ")
                val workerSummary = if (totalWorkers == 0) "0w (offline)" else "${totalWorkers}w total"
                val commonReq = HordeModelCompatibility.lowestCommonRequirements(selectedInfos)
                    ?.let { HordeModelCompatibility.formatRequirementsSummary(it) }
                    ?.let { " · $it" }
                    ?: ""
                Text(
                    text = "$workerSummary across ${activeSelection.size} models · $baselines$commonReq",
                    style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                    color = skin.palette.secondaryInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = activeSelection.joinToString(", "),
                    style = MaterialTheme.typography.labelSmall,
                    color = skin.palette.secondaryInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (totalWorkers == 0) {
                    Text(
                        text = "No active workers online for the selected models; jobs will wait until one comes online.",
                        style = MaterialTheme.typography.labelSmall,
                        color = skin.palette.secondaryInk,
                    )
                }
            } else if (activeSelection.size > 1) {
                Text(
                    text = activeSelection.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = skin.palette.secondaryInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    )
}
