// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.feature.editor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.orchestrator.ActiveJobState
import net.hordeslop.frankentile.core.orchestrator.JobPhase
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.ui.design.FtBanner
import net.hordeslop.frankentile.ui.design.FtButton
import net.hordeslop.frankentile.ui.design.FtConfirmDialog
import net.hordeslop.frankentile.ui.design.FtFooterBar
import net.hordeslop.frankentile.ui.design.FtOutlinedButton
import net.hordeslop.frankentile.ui.design.FtProgressBar
import net.hordeslop.frankentile.ui.design.FtSurfaceCard
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.withTabularNumerals

private data class JobControlSummary(
    val fraction: Float,
    val isRunning: Boolean,
    val isPaused: Boolean,
    val primaryLabel: String,
    val useResumeAction: Boolean,
    val phaseSummary: String,
)

private fun summarizeJobControls(activeState: ActiveJobState): JobControlSummary {
    val total = activeState.totalTiles.coerceAtLeast(1)
    val fraction = if (activeState.activePhase == JobPhase.PASS_1_PRE_UPSCALE && activeState.pass1TotalUnits > 0) {
        activeState.pass1CompletedUnits.toFloat() / activeState.pass1TotalUnits.toFloat()
    } else {
        activeState.completedTiles.toFloat() / total.toFloat()
    }.coerceIn(0f, 1f)
    val isRunning = activeState.status == JobStatus.RUNNING
    val isPaused = activeState.status == JobStatus.PAUSED
    val hasFailed = activeState.failedTiles > 0
    val canResume = isPaused || (activeState.completedTiles in 1 until activeState.totalTiles)
    val primaryLabel = when {
        hasFailed -> "Retry Failed"
        canResume -> "Resume"
        else -> "Start Upscale"
    }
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
    return JobControlSummary(
        fraction = fraction,
        isRunning = isRunning,
        isPaused = isPaused,
        primaryLabel = primaryLabel,
        useResumeAction = canResume || hasFailed,
        phaseSummary = phaseSummary,
    )
}

@Composable
private fun JobActionButtonsRow(
    summary: JobControlSummary,
    hasOutput: Boolean,
    isBusy: Boolean,
    canShareOutput: Boolean,
    canCopyOutput: Boolean,
    canOpenExternal: Boolean,
    hasInput: Boolean,
    onStartUpscale: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRequestCancel: () -> Unit,
    onReStitchOffline: () -> Unit,
    onExportOutput: () -> Unit,
    onShareOutput: () -> Unit,
    onCopyOutput: () -> Unit,
    onOpenInput: () -> Unit,
    onOpenOutput: () -> Unit,
    onDuplicateJob: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val keepDisabled = LocalFrankenTileSkin.current.capabilities.keepDisabledActionsVisible
    val primaryAction = if (summary.useResumeAction) onResume else onStartUpscale
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (keepDisabled) {
            FtButton(
                label = summary.primaryLabel,
                onClick = primaryAction,
                enabled = !isBusy && !summary.isRunning,
            )
            FtOutlinedButton(
                label = "Pause",
                onClick = onPause,
                enabled = summary.isRunning,
            )
            FtOutlinedButton(
                label = "Cancel",
                onClick = onRequestCancel,
                enabled = summary.isRunning || summary.isPaused,
            )
        } else {
            if (!summary.isRunning) {
                FtButton(
                    label = summary.primaryLabel,
                    onClick = primaryAction,
                    enabled = !isBusy,
                )
            } else {
                FtButton(
                    label = "Pause",
                    onClick = onPause,
                )
            }
            if (summary.isRunning || summary.isPaused) {
                FtOutlinedButton(
                    label = "Cancel",
                    onClick = onRequestCancel,
                )
            }
        }
        FtOutlinedButton(
            label = "Re-Stitch Offline",
            onClick = onReStitchOffline,
            enabled = !isBusy && !summary.isRunning,
        )
        FtOutlinedButton(
            label = "Export Output",
            onClick = onExportOutput,
            enabled = hasOutput && !isBusy,
        )
        if (canShareOutput && (hasOutput || keepDisabled)) {
            FtOutlinedButton(
                label = "Share Output",
                onClick = onShareOutput,
                enabled = hasOutput && !isBusy,
            )
        }
        if (canCopyOutput && (hasOutput || keepDisabled)) {
            FtOutlinedButton(
                label = "Copy Output",
                onClick = onCopyOutput,
                enabled = hasOutput && !isBusy,
            )
        }
        if (canOpenExternal && (hasInput || keepDisabled)) {
            FtOutlinedButton(
                label = "Open Input",
                onClick = onOpenInput,
                enabled = hasInput && !isBusy,
            )
        }
        if (canOpenExternal && (hasOutput || keepDisabled)) {
            FtOutlinedButton(
                label = "Open Output",
                onClick = onOpenOutput,
                enabled = hasOutput && !isBusy,
            )
        }
        FtOutlinedButton(
            label = "Duplicate",
            onClick = onDuplicateJob,
            enabled = !isBusy,
        )
    }
}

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
    canShareOutput: Boolean = true,
    canCopyOutput: Boolean = true,
    canOpenExternal: Boolean = false,
    hasInput: Boolean = false,
    onShareOutput: () -> Unit = {},
    onCopyOutput: () -> Unit = {},
    onOpenInput: () -> Unit = {},
    onOpenOutput: () -> Unit = {},
    onDuplicateJob: () -> Unit = {},
) {
    var confirmCancel by remember(job.id) { mutableStateOf(false) }
    val summary = summarizeJobControls(activeState)

    FtSurfaceCard(
        title = "Job Controls",
        subtitle = "Status: ${activeState.status} · ${summary.phaseSummary}" +
            if (activeState.failedTiles > 0) " · ${activeState.failedTiles} failed" else "",
    ) {

        FtProgressBar(
            progress = summary.fraction,
            modifier = Modifier.fillMaxWidth(),
        )

        JobActionButtonsRow(
            summary = summary,
            hasOutput = hasOutput,
            isBusy = isBusy,
            canShareOutput = canShareOutput,
            canCopyOutput = canCopyOutput,
            canOpenExternal = canOpenExternal,
            hasInput = hasInput,
            onStartUpscale = onStartUpscale,
            onPause = onPause,
            onResume = onResume,
            onRequestCancel = { confirmCancel = true },
            onReStitchOffline = onReStitchOffline,
            onExportOutput = onExportOutput,
            onShareOutput = onShareOutput,
            onCopyOutput = onCopyOutput,
            onOpenInput = onOpenInput,
            onOpenOutput = onOpenOutput,
            onDuplicateJob = onDuplicateJob,
            modifier = Modifier.fillMaxWidth(),
        )

        if (!hasOutput) {
            Text(
                text = "Export, Share, and Copy enable once a stitched output image is available.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (!canCopyOutput) {
            Text(
                text = "Direct image clipboard copy is unavailable on this platform; use Export Output instead.",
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
                    style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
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
        CancelJobConfirmDialog(
            jobTitle = job.title,
            onConfirm = {
                confirmCancel = false
                onCancel()
            },
            onDismiss = { confirmCancel = false },
        )
    }
}

@Composable
internal fun PinnedJobControlsFooter(
    job: JobRecord,
    activeState: ActiveJobState,
    hasOutput: Boolean,
    isBusy: Boolean,
    isWideLayout: Boolean,
    onStartUpscale: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onReStitchOffline: () -> Unit,
    onExportOutput: () -> Unit,
    canShareOutput: Boolean = true,
    canCopyOutput: Boolean = true,
    canOpenExternal: Boolean = false,
    hasInput: Boolean = false,
    onShareOutput: () -> Unit = {},
    onCopyOutput: () -> Unit = {},
    onOpenInput: () -> Unit = {},
    onOpenOutput: () -> Unit = {},
    onDuplicateJob: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmCancel by remember(job.id) { mutableStateOf(false) }
    val summary = summarizeJobControls(activeState)
    val progressDesc = "${activeState.completedTiles} of ${activeState.totalTiles} tiles complete"

    FtFooterBar(modifier = modifier) {
        if (isWideLayout) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                FtProgressBar(
                    progress = summary.fraction,
                    modifier = Modifier
                        .weight(1f)
                        .semantics {
                            contentDescription = "Upscale job progress"
                            stateDescription = progressDesc
                        },
                )
                JobActionButtonsRow(
                    summary = summary,
                    hasOutput = hasOutput,
                    isBusy = isBusy,
                    canShareOutput = canShareOutput,
                    canCopyOutput = canCopyOutput,
                    canOpenExternal = canOpenExternal,
                    hasInput = hasInput,
                    onStartUpscale = onStartUpscale,
                    onPause = onPause,
                    onResume = onResume,
                    onRequestCancel = { confirmCancel = true },
                    onReStitchOffline = onReStitchOffline,
                    onExportOutput = onExportOutput,
                    onShareOutput = onShareOutput,
                    onCopyOutput = onCopyOutput,
                    onOpenInput = onOpenInput,
                    onOpenOutput = onOpenOutput,
                    onDuplicateJob = onDuplicateJob,
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FtProgressBar(
                    progress = summary.fraction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = "Upscale job progress"
                            stateDescription = progressDesc
                        },
                )
                JobActionButtonsRow(
                    summary = summary,
                    hasOutput = hasOutput,
                    isBusy = isBusy,
                    canShareOutput = canShareOutput,
                    canCopyOutput = canCopyOutput,
                    canOpenExternal = canOpenExternal,
                    hasInput = hasInput,
                    onStartUpscale = onStartUpscale,
                    onPause = onPause,
                    onResume = onResume,
                    onRequestCancel = { confirmCancel = true },
                    onReStitchOffline = onReStitchOffline,
                    onExportOutput = onExportOutput,
                    onShareOutput = onShareOutput,
                    onCopyOutput = onCopyOutput,
                    onOpenInput = onOpenInput,
                    onOpenOutput = onOpenOutput,
                    onDuplicateJob = onDuplicateJob,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (confirmCancel) {
        CancelJobConfirmDialog(
            jobTitle = job.title,
            onConfirm = {
                confirmCancel = false
                onCancel()
            },
            onDismiss = { confirmCancel = false },
        )
    }
}

@Composable
private fun CancelJobConfirmDialog(
    jobTitle: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    FtConfirmDialog(
        title = "Cancel active job?",
        message = "This will cancel pending AI Horde tasks for '$jobTitle'. Any completed tiles already downloaded will remain saved locally.",
        confirmLabel = "Cancel Job",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}
