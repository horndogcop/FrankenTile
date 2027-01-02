// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.feature.history

import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.TileStatus
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.UserQuota
import net.hordeslop.frankentile.core.model.runSuspendCatching
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.core.platform.RawPixelImage
import net.hordeslop.frankentile.ui.design.FtBanner
import net.hordeslop.frankentile.ui.design.FtButton
import net.hordeslop.frankentile.ui.design.FtConfirmDialog
import net.hordeslop.frankentile.ui.design.FtDivider
import net.hordeslop.frankentile.ui.design.FtKeyValueRow
import net.hordeslop.frankentile.ui.design.FtListViewWell
import net.hordeslop.frankentile.ui.design.FtOutlinedButton
import net.hordeslop.frankentile.ui.design.FtProgressBar
import net.hordeslop.frankentile.ui.design.FtQuotaSummaryCard
import net.hordeslop.frankentile.ui.design.FtRenameDialog
import net.hordeslop.frankentile.ui.design.FtSectionHeader
import net.hordeslop.frankentile.ui.design.FtSurfaceCard
import net.hordeslop.frankentile.ui.design.FtSwitchRow
import net.hordeslop.frankentile.ui.design.FtThumbnailWell
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.formatScaleFactor
import net.hordeslop.frankentile.ui.design.rawRgbaToImageBitmap

/** Bounded LRU cache of decoded history job thumbnails keyed by `thumbnailBlobKey`. */
private class HistoryThumbnailCache(private val maxEntries: Int = 32) {
    private val entries = mutableMapOf<String, ImageBitmap>()

    fun get(blobKey: String): ImageBitmap? {
        val existing = entries.remove(blobKey) ?: return null
        entries[blobKey] = existing
        return existing
    }

    fun put(blobKey: String, bitmap: ImageBitmap) {
        entries.remove(blobKey)
        entries[blobKey] = bitmap
        while (entries.size > maxEntries) {
            val oldest = entries.entries.firstOrNull()?.key ?: break
            entries.remove(oldest)
        }
    }
}

data class HistoryUiState(
    val jobs: List<JobRecord> = emptyList(),
    val activeQuota: UserQuota? = null,
    val isRefreshingAccount: Boolean = false,
    val showThumbnails: Boolean = true,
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
    onToggleShowThumbnails: (Boolean) -> Unit = {},
    onLoadThumbnail: suspend (job: JobRecord) -> RawPixelImage? = { null },
    modifier: Modifier = Modifier,
) {
    var pendingDeleteJob by remember { mutableStateOf<JobRecord?>(null) }
    var pendingRenameJob by remember { mutableStateOf<JobRecord?>(null) }
    val thumbnailCache = remember { HistoryThumbnailCache(maxEntries = 32) }

    val skin = LocalFrankenTileSkin.current
    if (skin.capabilities.usesBeveledBorders) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(skin.metrics.screenPadding),
            verticalArrangement = Arrangement.spacedBy(skin.metrics.sectionGap),
        ) {
            AccountActiveRequestsCard(
                quota = state.activeQuota,
                isRefreshing = state.isRefreshingAccount,
                onRefresh = onRefreshAccount,
            )
            if (!state.statusMessage.isNullOrBlank()) FtBanner(message = state.statusMessage)
            if (!state.errorMessage.isNullOrBlank()) FtBanner(message = state.errorMessage, isError = true)

            if (state.jobs.isEmpty()) {
                FtSurfaceCard(
                    title = "No saved jobs yet",
                    subtitle = "Pick an image or load the synthetic sample in the Editor to create a local job checkpoint.",
                ) {}
            } else {
                FtSurfaceCard(
                    title = "Saved Jobs (${state.jobs.size})",
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    FtSwitchRow(
                        label = "Show Preview Thumbnails",
                        description = "Disable for compact text-only job rows.",
                        checked = state.showThumbnails,
                        onCheckedChange = onToggleShowThumbnails,
                    )
                    FtListViewWell(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("win32_history_list"),
                            contentPadding = PaddingValues(vertical = 2.dp),
                        ) {
                            itemsIndexed(state.jobs, key = { _, it -> it.id.value }) { index, job ->
                                HistoryJobCard(
                                    job = job,
                                    showThumbnail = state.showThumbnails,
                                    thumbnailCache = thumbnailCache,
                                    onLoadThumbnail = onLoadThumbnail,
                                    onOpen = { onOpenJob(job.id) },
                                    onRename = { pendingRenameJob = job },
                                    onDuplicate = { onDuplicateJob(job.id) },
                                    onResume = { onResumeJob(job.id) },
                                    onReconcile = { onReconcileJob(job.id) },
                                    onDelete = { pendingDeleteJob = job },
                                    flatListRow = true,
                                )
                                if (index < state.jobs.lastIndex) {
                                    FtDivider(modifier = Modifier.padding(horizontal = 10.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(skin.metrics.screenPadding),
            verticalArrangement = Arrangement.spacedBy(skin.metrics.sectionGap),
        ) {
            item(key = "header") {
                Text(
                    text = "Job History & Active Requests",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() },
                )
            }

            item(key = "account") {
                AccountActiveRequestsCard(
                    quota = state.activeQuota,
                    isRefreshing = state.isRefreshingAccount,
                    onRefresh = onRefreshAccount,
                )
            }

            if (!state.statusMessage.isNullOrBlank()) {
                item(key = "status") {
                    FtBanner(message = state.statusMessage)
                }
            }
            if (!state.errorMessage.isNullOrBlank()) {
                item(key = "error") {
                    FtBanner(message = state.errorMessage, isError = true)
                }
            }

            if (state.jobs.isEmpty()) {
                item(key = "empty") {
                    FtSurfaceCard(
                        title = "No saved jobs yet",
                        subtitle = "Pick an image or load the synthetic sample in the Editor to create a local job checkpoint.",
                    ) {}
                }
            } else {
                item(key = "thumb-toggle") {
                    FtSurfaceCard {
                        FtSwitchRow(
                            label = "Show Preview Thumbnails",
                            description = "Disable for compact text-only job cards.",
                            checked = state.showThumbnails,
                            onCheckedChange = onToggleShowThumbnails,
                        )
                    }
                }
                items(state.jobs, key = { it.id.value }) { job ->
                    HistoryJobCard(
                        job = job,
                        showThumbnail = state.showThumbnails,
                        thumbnailCache = thumbnailCache,
                        onLoadThumbnail = onLoadThumbnail,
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
    FtSurfaceCard(
        title = "Account Active Requests",
        subtitle = "Queried via find_user (X-Fields: username,kudos,concurrency,active_generations). Directly owned tasks only.",
    ) {

        if (isRefreshing) {
            FtProgressBar(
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
    showThumbnail: Boolean,
    thumbnailCache: HistoryThumbnailCache,
    onLoadThumbnail: suspend (job: JobRecord) -> RawPixelImage?,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onResume: () -> Unit,
    onReconcile: () -> Unit,
    onDelete: () -> Unit,
    flatListRow: Boolean = false,
) {
    val completed = job.tiles.values.count {
        it.status == TileStatus.COMPLETED || it.status == TileStatus.BLENDED
    }
    val failed = job.tiles.values.count { it.status == TileStatus.FAILED }
    val pending = job.tiles.values.count { it.status == TileStatus.PENDING }
    val modeLabel = when (val m = job.mode) {
        is UpscaleModeConfig.Alchemist -> "Alchemist · ${m.upscaler.apiName} (${formatScaleFactor(m.scaleFactor)})"
        is UpscaleModeConfig.Img2Img -> "Img2Img · ${m.formatModelsSummary()} (${formatScaleFactor(m.scaleFactor)})"
    }
    val originalName = job.originalFileName?.takeIf { it.isNotBlank() && it != job.title }
    val cacheKey = job.thumbnailBlobKey ?: job.sourceBlobKey
    var thumbBitmap by remember(cacheKey, showThumbnail) {
        mutableStateOf(if (showThumbnail) thumbnailCache.get(cacheKey) else null)
    }
    var loadCompleted by remember(cacheKey, showThumbnail) {
        mutableStateOf(showThumbnail && thumbnailCache.get(cacheKey) != null)
    }
    LaunchedEffect(cacheKey, showThumbnail) {
        if (!showThumbnail) {
            thumbBitmap = null
            loadCompleted = false
            return@LaunchedEffect
        }
        val hit = thumbnailCache.get(cacheKey)
        if (hit != null) {
            thumbBitmap = hit
            loadCompleted = true
            return@LaunchedEffect
        }
        loadCompleted = false
        val loaded = runSuspendCatching { onLoadThumbnail(job) }.getOrNull()
        if (loaded != null && loaded.width > 0 && loaded.height > 0) {
            val bitmap = rawRgbaToImageBitmap(loaded.width, loaded.height, loaded.rgba)
            thumbnailCache.put(cacheKey, bitmap)
            thumbBitmap = bitmap
        } else {
            thumbBitmap = null
        }
        loadCompleted = true
    }

    val skin = LocalFrankenTileSkin.current
    val body: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (showThumbnail) {
                FtThumbnailWell(modifier = Modifier.size(72.dp)) {
                    val bmp = thumbBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = "Preview thumbnail for ${job.title}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(
                            text = if (loadCompleted) "—" else "…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                FtSectionHeader(
                    title = job.title,
                    subtitle = "$modeLabel · ${job.plan.sourceWidth}×${job.plan.sourceHeight} → ${job.plan.outputWidth}×${job.plan.outputHeight} px",
                )
            }
        }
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
            val keepDisabled = skin.capabilities.keepDisabledActionsVisible
            val canResume = job.status == JobStatus.PAUSED || job.status == JobStatus.FAILED || job.status == JobStatus.CANCELLED
            val canReconcile = pending > 0
            FtButton(label = "Open", onClick = onOpen)
            FtOutlinedButton(label = "Rename", onClick = onRename)
            FtOutlinedButton(label = "Duplicate", onClick = onDuplicate)
            if (canResume || keepDisabled) {
                FtOutlinedButton(label = "Resume", onClick = onResume, enabled = canResume)
            }
            if (canReconcile || keepDisabled) {
                FtOutlinedButton(label = "Reconcile", onClick = onReconcile, enabled = canReconcile)
            }
            FtOutlinedButton(label = "Delete", onClick = onDelete)
        }
    }
    if (flatListRow) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(skin.metrics.controlGap),
        ) {
            body()
        }
    } else {
        FtSurfaceCard {
            body()
        }
    }
}
