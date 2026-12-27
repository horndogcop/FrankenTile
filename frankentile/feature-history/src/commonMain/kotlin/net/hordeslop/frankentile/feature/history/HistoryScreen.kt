// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.feature.history

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.TileStatus
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.UserQuota
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.ui.design.FtBanner
import net.hordeslop.frankentile.ui.design.FtButton
import net.hordeslop.frankentile.ui.design.FtConfirmDialog
import net.hordeslop.frankentile.ui.design.FtKeyValueRow
import net.hordeslop.frankentile.ui.design.FtOutlinedButton
import net.hordeslop.frankentile.ui.design.FtQuotaSummaryCard
import net.hordeslop.frankentile.ui.design.FtRenameDialog
import net.hordeslop.frankentile.ui.design.FtSectionHeader
import net.hordeslop.frankentile.ui.design.FtSurfaceCard
import net.hordeslop.frankentile.ui.design.formatScaleFactor

data class HistoryUiState(
    val jobs: List<JobRecord> = emptyList(),
    val activeQuota: UserQuota? = null,
    val isRefreshingAccount: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

@Composable
fun HistoryScreen(
    state: HistoryUiState,
    onRefreshAccount: () -> Unit,
    onOpenJob: (JobId) -> Unit,
    onResumeJob: (JobId) -> Unit,
    onReconcileJob: (JobId) -> Unit,
    onDeleteJob: (JobId) -> Unit,
    onDuplicateJob: (JobId) -> Unit = {},
    onRenameJob: (JobId, String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    var pendingDeleteJob by remember { mutableStateOf<JobRecord?>(null) }
    var pendingRenameJob by remember { mutableStateOf<JobRecord?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Job History & Active Requests",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )

        AccountActiveRequestsCard(
            quota = state.activeQuota,
            isRefreshing = state.isRefreshingAccount,
            onRefresh = onRefreshAccount,
        )

        if (!state.statusMessage.isNullOrBlank()) {
            FtBanner(message = state.statusMessage)
        }
        if (!state.errorMessage.isNullOrBlank()) {
            FtBanner(message = state.errorMessage, isError = true)
        }

        if (state.jobs.isEmpty()) {
            FtSurfaceCard {
                FtSectionHeader(
                    title = "No saved jobs yet",
                    subtitle = "Pick an image or load the synthetic sample in the Editor to create a local job checkpoint.",
                )
            }
        } else {
            state.jobs.forEach { job ->
                HistoryJobCard(
                    job = job,
                    onOpen = { onOpenJob(job.id) },
                    onRename = { pendingRenameJob = job },
                    onDuplicate = { onDuplicateJob(job.id) },
                    onResume = { onResumeJob(job.id) },
                    onReconcile = { onReconcileJob(job.id) },
                    onDelete = { pendingDeleteJob = job },
                )
            }
        }
    }

    pendingRenameJob?.let { target ->
        FtRenameDialog(
            title = "Rename job",
            initialValue = target.title,
            fieldLabel = "Job name",
            helperText = "Original file preserved as '${target.displayOriginalFileName}'.",
            onConfirm = { newTitle ->
                pendingRenameJob = null
                onRenameJob(target.id, newTitle)
            },
            onDismiss = { pendingRenameJob = null },
        )
    }

    pendingDeleteJob?.let { target ->
        FtConfirmDialog(
            title = "Delete saved job?",
            message = "This removes '${target.title}' and its locally cached source image, tiles, and output.",
            confirmLabel = "Delete Job",
            onConfirm = {
                pendingDeleteJob = null
                onDeleteJob(target.id)
            },
            onDismiss = { pendingDeleteJob = null },
        )
    }
}

@Composable
private fun AccountActiveRequestsCard(
    quota: UserQuota?,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
) {
    FtSurfaceCard {
        FtSectionHeader(
            title = "Account Active Requests",
            subtitle = "Queried via find_user (X-Fields: username,kudos,concurrency,active_generations). Directly owned tasks only.",
        )

        if (isRefreshing) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Refreshing AI Horde account quota and active requests" },
            )
        }

        if (quota != null) {
            FtQuotaSummaryCard(quota = quota, includeActiveGenerations = true)
        } else {
            Text(
                text = "Tap Refresh to check your AI Horde kudos, concurrency limit, and active tasks.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FtOutlinedButton(
                label = if (isRefreshing) "Refreshing…" else "Refresh",
                onClick = onRefresh,
                enabled = !isRefreshing,
            )
        }
    }
}

@Composable
private fun HistoryJobCard(
    job: JobRecord,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onResume: () -> Unit,
    onReconcile: () -> Unit,
    onDelete: () -> Unit,
) {
    val completed = job.tiles.values.count {
        it.status == TileStatus.COMPLETED || it.status == TileStatus.BLENDED
    }
    val failed = job.tiles.values.count { it.status == TileStatus.FAILED }
    val pending = job.tiles.values.count { it.status == TileStatus.PENDING }
    val modeLabel = when (val m = job.mode) {
        is UpscaleModeConfig.Alchemist -> "Alchemist · ${m.upscaler.apiName} (${formatScaleFactor(m.scaleFactor)})"
        is UpscaleModeConfig.Img2Img -> "Img2Img · ${m.model} (${formatScaleFactor(m.scaleFactor)})"
    }
    val originalName = job.originalFileName?.takeIf { it.isNotBlank() && it != job.title }

    FtSurfaceCard {
        FtSectionHeader(
            title = job.title,
            subtitle = "$modeLabel · ${job.plan.sourceWidth}×${job.plan.sourceHeight} → ${job.plan.outputWidth}×${job.plan.outputHeight} px",
        )
        if (originalName != null) {
            FtKeyValueRow("Source File", originalName)
        }
        FtKeyValueRow("Status", job.status.name)
        FtKeyValueRow(
            "Tiles",
            "$completed/${job.plan.totalTiles} done" +
                (if (pending > 0) " · $pending pending" else "") +
                (if (failed > 0) " · $failed failed" else ""),
        )
        FtKeyValueRow("Job ID", job.id.value)

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FtButton(label = "Open", onClick = onOpen)
            FtOutlinedButton(label = "Rename", onClick = onRename)
            FtOutlinedButton(label = "Duplicate", onClick = onDuplicate)
            if (job.status == JobStatus.PAUSED || job.status == JobStatus.FAILED || job.status == JobStatus.CANCELLED) {
                FtOutlinedButton(label = "Resume", onClick = onResume)
            }
            if (pending > 0) {
                FtOutlinedButton(label = "Reconcile", onClick = onReconcile)
            }
            FtOutlinedButton(label = "Delete", onClick = onDelete)
        }
    }
}
