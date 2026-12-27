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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.orchestrator.ActiveJobState
import net.hordeslop.frankentile.core.orchestrator.JobPhase
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.ui.design.FtBanner
import net.hordeslop.frankentile.ui.design.FtButton
import net.hordeslop.frankentile.ui.design.FtConfirmDialog
import net.hordeslop.frankentile.ui.design.FtOutlinedButton
import net.hordeslop.frankentile.ui.design.FtSectionHeader
import net.hordeslop.frankentile.ui.design.FtSurfaceCard

@Composable
internal fun EditorActionBar(
    job: JobRecord,
    activeState: ActiveJobState,
    hasOutput: Boolean,
    isBusy: Boolean,
    statusMessage: String?,
    onStartUpscale: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onReStitchOffline: () -> Unit,
    onExportOutput: () -> Unit,
    onDuplicateJob: () -> Unit = {},
) {
    var confirmCancel by remember(job.id) { mutableStateOf(false) }

    FtSurfaceCard {
        val total = activeState.totalTiles.coerceAtLeast(1)
        val fraction = if (activeState.activePhase == JobPhase.PASS_1_PRE_UPSCALE && activeState.pass1TotalUnits > 0) {
            activeState.pass1CompletedUnits.toFloat() / activeState.pass1TotalUnits.toFloat()
        } else {
            activeState.completedTiles.toFloat() / total.toFloat()
        }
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

        val phaseSummary = when (activeState.activePhase) {
            JobPhase.PASS_1_PRE_UPSCALE -> {
                val p1Total = activeState.pass1TotalUnits.coerceAtLeast(1)
                "Pass 1 (Remote Alchemist ${activeState.pass1CompletedUnits}/$p1Total)"
            }
            JobPhase.PASS_2_UPSCALE -> buildString {
                if (activeState.pass1CacheHit) {
                    append("Pass 1 cached (0 kudos) · ")
                } else if (activeState.pass1TotalUnits > 0) {
                    append("Pass 2 (img2img) · ")
                }
                append("${activeState.completedTiles}/${activeState.totalTiles} done")
            }
            JobPhase.STITCHING -> "Stitching ${activeState.completedTiles}/${activeState.totalTiles} tiles…"
        }

        FtSectionHeader(
            title = "Job Controls",
            subtitle = "Status: ${activeState.status} · $phaseSummary" +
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
                    onClick = { confirmCancel = true },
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
            FtOutlinedButton(
                label = "Duplicate",
                onClick = onDuplicateJob,
                enabled = !isBusy,
            )
        }

        if (!hasOutput) {
            Text(
                text = "Export Output enables once a stitched output image is available.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        if (job.status == JobStatus.COMPLETED && !hasOutput) {
            FtBanner(message = "All tiles finished. Run Re-Stitch Offline if output preview needs regeneration.")
        }
    }

    if (confirmCancel) {
        FtConfirmDialog(
            title = "Cancel active job?",
            message = "This will cancel pending AI Horde tasks for '${job.title}'. Any completed tiles already downloaded will remain saved locally.",
            confirmLabel = "Cancel Job",
            onConfirm = {
                confirmCancel = false
                onCancel()
            },
            onDismiss = { confirmCancel = false },
        )
    }
}
