// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.feature.editor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.orchestrator.ActiveJobState
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.ui.design.FtBanner
import net.hordeslop.frankentile.ui.design.FtButton
import net.hordeslop.frankentile.ui.design.FtOutlinedButton
import net.hordeslop.frankentile.ui.design.FtSectionHeader
import net.hordeslop.frankentile.ui.design.FtSurfaceCard
import net.hordeslop.frankentile.ui.design.formatFrankenTileError

@Composable
internal fun EditorActionBar(
    job: JobRecord,
    activeState: ActiveJobState,
    hasOutput: Boolean,
    isBusy: Boolean,
    statusMessage: String?,
    errorMessage: String?,
    onStartUpscale: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onReStitchOffline: () -> Unit,
    onExportOutput: () -> Unit,
) {
    FtSurfaceCard {
        val total = activeState.totalTiles.coerceAtLeast(1)
        val fraction = activeState.completedTiles.toFloat() / total.toFloat()
        val isRunning = activeState.status == JobStatus.RUNNING
        val isPaused = activeState.status == JobStatus.PAUSED
        val hasFailed = activeState.failedTiles > 0
        val canResume = isPaused || (activeState.completedTiles in 1 until activeState.totalTiles)
        val primaryLabel = when {
            hasFailed -> "Retry Failed"
            canResume -> "Resume"
            else -> "Start Upscale"
        }
        val primaryAction = if (canResume || hasFailed) onResume else onStartUpscale

        FtSectionHeader(
            title = "Job Controls",
            subtitle = "Status: ${activeState.status} · ${activeState.completedTiles}/${activeState.totalTiles} done" +
                if (activeState.failedTiles > 0) " · ${activeState.failedTiles} failed" else "",
        )

        LinearProgressIndicator(
            progress = { fraction.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!isRunning) {
                FtButton(
                    label = primaryLabel,
                    onClick = primaryAction,
                    enabled = !isBusy,
                )
            } else {
                FtButton(
                    label = "Pause",
                    onClick = onPause,
                )
            }
            if (isRunning || isPaused) {
                FtOutlinedButton(
                    label = "Cancel",
                    onClick = onCancel,
                )
            }
            FtOutlinedButton(
                label = "Re-Stitch Offline",
                onClick = onReStitchOffline,
                enabled = !isBusy && !isRunning,
            )
            FtOutlinedButton(
                label = "Export Output",
                onClick = onExportOutput,
                enabled = hasOutput && !isBusy,
            )
        }

        val rl = activeState.rateLimitState
        if (rl.limit != null || rl.remaining != null || rl.retryAfterSeconds != null) {
            val parts = buildList {
                if (rl.remaining != null && rl.limit != null) add("Rate limit ${rl.remaining}/${rl.limit}")
                if (rl.retryAfterSeconds != null) add("Retry-After ${rl.retryAfterSeconds}s")
            }
            if (parts.isNotEmpty()) {
                Text(
                    text = parts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Text(
            text = "Pause keeps in-flight AI Horde tasks alive for later resumption. Cancel sends DELETE and saves any partial results.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (!statusMessage.isNullOrBlank()) {
            FtBanner(message = statusMessage)
        }
        val errText = errorMessage ?: activeState.lastError?.let(::formatFrankenTileError)
        if (!errText.isNullOrBlank()) {
            FtBanner(message = errText, isError = true)
        }
        if (job.status == JobStatus.COMPLETED && !hasOutput) {
            FtBanner(message = "All tiles finished. Run Re-Stitch Offline if output preview needs regeneration.")
        }
    }
}
