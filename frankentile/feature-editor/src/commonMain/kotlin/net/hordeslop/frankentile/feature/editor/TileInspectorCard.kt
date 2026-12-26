// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.feature.editor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.AlchemistUpscaler
import net.hordeslop.frankentile.core.model.TileOverride
import net.hordeslop.frankentile.core.model.TileRect
import net.hordeslop.frankentile.core.model.TileStatus
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.ui.design.FtBanner
import net.hordeslop.frankentile.ui.design.FtKeyValueRow
import net.hordeslop.frankentile.ui.design.FtLabeledField
import net.hordeslop.frankentile.ui.design.FtOptionRow
import net.hordeslop.frankentile.ui.design.FtOutlinedButton
import net.hordeslop.frankentile.ui.design.FtSectionHeader
import net.hordeslop.frankentile.ui.design.FtSurfaceCard

@Composable
internal fun TileInspectorCard(
    job: JobRecord,
    tile: TileRect,
    tileStatus: TileStatus,
    isRunning: Boolean,
    onTestTile: (TileOverride?) -> Unit,
    onRetryTile: (TileOverride?) -> Unit,
) {
    val checkpoint = job.tiles[tile.id.value]
    var seedOverride by remember(tile.id, checkpoint?.override?.seed) {
        mutableStateOf(checkpoint?.override?.seed.orEmpty())
    }
    var upscalerOverride by remember(tile.id, checkpoint?.override?.upscaler) {
        mutableStateOf(checkpoint?.override?.upscaler)
    }

    FtSurfaceCard {
        FtSectionHeader(
            title = "Tile Inspector: ${tile.id.value}",
            subtitle = "Row ${tile.row}, Col ${tile.col} · src (${tile.srcX},${tile.srcY} · ${tile.srcWidth}×${tile.srcHeight}) → out (${tile.targetX},${tile.targetY} · ${tile.targetWidth}×${tile.targetHeight}) · pad L${tile.padLeft}/T${tile.padTop}/R${tile.padRight}/B${tile.padBottom}",
        )
        FtKeyValueRow("Status", tileStatus.name)
        FtKeyValueRow("Attempts", (checkpoint?.attempts ?: 0).toString())
        checkpoint?.workerName?.let { FtKeyValueRow("Worker", it) }
        checkpoint?.latencyMs?.let { FtKeyValueRow("Latency", "${it} ms") }
        checkpoint?.hordeTaskId?.let { FtKeyValueRow("Task ID", it.value) }
        checkpoint?.lastError?.let { FtBanner(message = it, isError = true) }

        if (job.mode is UpscaleModeConfig.Img2Img) {
            FtLabeledField(
                label = "Seed override (optional)",
                value = seedOverride,
                onValueChange = { seedOverride = it },
                placeholder = "Inherit shared/random seed",
            )
        } else {
            val currentMode = job.mode as UpscaleModeConfig.Alchemist
            FtOptionRow(
                label = "Upscaler override",
                options = listOf<AlchemistUpscaler?>(null) + AlchemistUpscaler.entries,
                selected = upscalerOverride,
                optionLabel = { it?.apiName ?: "Default (${currentMode.upscaler.apiName})" },
                onSelect = { upscalerOverride = it },
            )
        }

        val override = TileOverride(
            seed = seedOverride.trim().ifEmpty { null },
            upscaler = upscalerOverride,
        ).takeIf { it.seed != null || it.upscaler != null }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FtOutlinedButton(
                label = "Test Tile",
                onClick = { onTestTile(override) },
                enabled = !isRunning,
            )
            FtOutlinedButton(
                label = "Retry Tile",
                onClick = { onRetryTile(override) },
                enabled = !isRunning,
            )
        }
    }
}
