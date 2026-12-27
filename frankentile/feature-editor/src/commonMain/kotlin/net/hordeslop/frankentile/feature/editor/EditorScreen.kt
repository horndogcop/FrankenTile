// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.feature.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.imaging.DefaultSeamHeatmapRenderer
import net.hordeslop.frankentile.core.model.DryRunEstimate
import net.hordeslop.frankentile.core.model.HordeModelInfo
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.TileConfig
import net.hordeslop.frankentile.core.model.TileId
import net.hordeslop.frankentile.core.model.TileOverride
import net.hordeslop.frankentile.core.model.TileStatus
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.orchestrator.ActiveJobState
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.core.platform.RawPixelImage
import net.hordeslop.frankentile.ui.design.FtBanner
import net.hordeslop.frankentile.ui.design.FtButton
import net.hordeslop.frankentile.ui.design.FtOutlinedButton
import net.hordeslop.frankentile.ui.design.FtSectionHeader
import net.hordeslop.frankentile.ui.design.FtSurfaceCard
import net.hordeslop.frankentile.ui.design.formatFrankenTileError

enum class EditorPreviewLayer(val label: String) {
    SOURCE("Source"),
    OUTPUT("Output"),
    HEATMAP("Seam Heatmap"),
}

data class EditorUiState(
    val activeJob: JobRecord? = null,
    val sourcePreview: RawPixelImage? = null,
    val outputPreview: RawPixelImage? = null,
    val activeJobState: ActiveJobState = ActiveJobState(),
    val availableModels: List<HordeModelInfo> = emptyList(),
    val isLoadingModels: Boolean = false,
    val dryRunEstimate: DryRunEstimate? = null,
    val pinJobControlsToBottom: Boolean = false,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

@Composable
fun EditorScreen(
    state: EditorUiState,
    onPickImage: () -> Unit,
    onLoadSyntheticSample: () -> Unit,
    onUpdateJobConfig: (UpscaleModeConfig, TileConfig) -> Unit,
    onStartUpscale: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onReStitchOffline: () -> Unit,
    onTestTile: (TileId, TileOverride?) -> Unit,
    onRetryTile: (TileId, TileOverride?) -> Unit,
    onEstimateCost: (UpscaleModeConfig.Img2Img, TileConfig) -> Unit,
    onFetchModels: () -> Unit,
    onExportOutput: () -> Unit,
    onClearPreUpscaleCache: () -> Unit = {},
    onDuplicateJob: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val job = state.activeJob
    if (job == null) {
        EditorEmptyState(
            isBusy = state.isBusy,
            statusMessage = state.statusMessage,
            errorMessage = state.errorMessage,
            onPickImage = onPickImage,
            onLoadSyntheticSample = onLoadSyntheticSample,
            modifier = modifier,
        )
        return
    }

    var previewLayer by remember { mutableStateOf(EditorPreviewLayer.SOURCE) }
    var showGrid by remember { mutableStateOf(true) }
    var selectedTileId by remember(job.id) { mutableStateOf(job.plan.tiles.firstOrNull()?.id) }

    val heatmapRenderer = remember { DefaultSeamHeatmapRenderer() }
    val sourceBitmap = remember(state.sourcePreview) {
        state.sourcePreview?.let { rawRgbaToImageBitmap(it.width, it.height, it.rgba) }
    }
    val outputBitmap = remember(state.outputPreview) {
        state.outputPreview?.let { rawRgbaToImageBitmap(it.width, it.height, it.rgba) }
    }
    val heatmapBitmap = remember(job.plan) {
        val previewPlan = downscalePlanForPreview(job.plan, maxSide = 640)
        val raw = heatmapRenderer.render(previewPlan)
        rawRgbaToImageBitmap(raw.width, raw.height, raw.rgba)
    }

    val effectiveJobState = if (state.activeJobState.jobId == job.id) {
        state.activeJobState
    } else {
        ActiveJobState(
            jobId = job.id,
            status = job.status,
            totalTiles = job.plan.totalTiles,
            completedTiles = job.tiles.values.count {
                it.status == TileStatus.COMPLETED || it.status == TileStatus.BLENDED
            },
            failedTiles = job.tiles.values.count { it.status == TileStatus.FAILED },
            tileStatuses = job.tiles.values.associate { it.tileId to it.status },
        )
    }

    val failedTileError = remember(job.tiles) {
        job.tiles.values
            .firstOrNull { it.status == TileStatus.FAILED && !it.lastError.isNullOrBlank() }
            ?.let { "${it.tileId.value}: ${it.lastError}" }
    }
    val visibleErrorText = state.errorMessage
        ?: effectiveJobState.lastError?.let(::formatFrankenTileError)
        ?: failedTileError

    val previewContent: @Composable (Modifier) -> Unit = { panelMod ->
        Column(
            modifier = panelMod,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            EditorPreviewCard(
                job = job,
                activeState = effectiveJobState,
                sourceBitmap = sourceBitmap,
                outputBitmap = outputBitmap,
                heatmapBitmap = heatmapBitmap,
                previewLayer = previewLayer,
                showGrid = showGrid,
                selectedTileId = selectedTileId,
                onSelectLayer = { previewLayer = it },
                onToggleGrid = { showGrid = it },
                onSelectTile = { selectedTileId = it },
                onPickImage = onPickImage,
                onLoadSyntheticSample = onLoadSyntheticSample,
            )

            if (!state.pinJobControlsToBottom) {
                EditorActionBar(
                    job = job,
                    activeState = effectiveJobState,
                    hasOutput = state.outputPreview != null,
                    isBusy = state.isBusy,
                    statusMessage = state.statusMessage,
                    onStartUpscale = onStartUpscale,
                    onPause = onPause,
                    onResume = onResume,
                    onCancel = onCancel,
                    onReStitchOffline = onReStitchOffline,
                    onExportOutput = onExportOutput,
                    onDuplicateJob = onDuplicateJob,
                )
            } else {
                state.statusMessage?.takeIf { it.isNotBlank() }?.let { msg ->
                    FtBanner(message = msg)
                }
            }
        }
    }

    val controlsContent: @Composable (Modifier) -> Unit = { panelMod ->
        Column(
            modifier = panelMod,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val selectedRect = job.plan.tiles.firstOrNull { it.id == selectedTileId }
            if (selectedRect != null) {
                TileInspectorCard(
                    job = job,
                    tile = selectedRect,
                    tileStatus = effectiveJobState.tileStatuses[selectedRect.id] ?: TileStatus.QUEUED,
                    isRunning = effectiveJobState.status == JobStatus.RUNNING,
                    onTestTile = { override -> onTestTile(selectedRect.id, override) },
                    onRetryTile = { override -> onRetryTile(selectedRect.id, override) },
                )
            }

            ModeConfigCard(
                job = job,
                availableModels = state.availableModels,
                isLoadingModels = state.isLoadingModels,
                dryRunEstimate = state.dryRunEstimate,
                onUpdateMode = { updatedMode ->
                    val nextConfig = job.plan.config.copy(scaleFactor = updatedMode.scaleFactor)
                    onUpdateJobConfig(updatedMode, nextConfig)
                },
                onEstimateCost = { i2i -> onEstimateCost(i2i, job.plan.config) },
                onFetchModels = onFetchModels,
                onClearPreUpscaleCache = onClearPreUpscaleCache,
            )

            TilingConfigCard(
                job = job,
                onUpdateTileConfig = { nextConfig ->
                    onUpdateJobConfig(job.mode, nextConfig)
                },
            )
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWideLayout = maxWidth >= 840.dp
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!visibleErrorText.isNullOrBlank()) {
                    FtBanner(message = visibleErrorText, isError = true)
                }

                if (isWideLayout) {
                    Row(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        previewContent(
                            Modifier
                                .weight(1.35f)
                                .verticalScroll(rememberScrollState()),
                        )
                        controlsContent(
                            Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        previewContent(Modifier.fillMaxWidth())
                        controlsContent(Modifier.fillMaxWidth())
                    }
                }
            }

            if (state.pinJobControlsToBottom) {
                PinnedJobControlsFooter(
                    job = job,
                    activeState = effectiveJobState,
                    hasOutput = state.outputPreview != null,
                    isBusy = state.isBusy,
                    isWideLayout = isWideLayout,
                    onStartUpscale = onStartUpscale,
                    onPause = onPause,
                    onResume = onResume,
                    onCancel = onCancel,
                    onReStitchOffline = onReStitchOffline,
                    onExportOutput = onExportOutput,
                    onDuplicateJob = onDuplicateJob,
                )
            }
        }
    }
}

@Composable
private fun EditorEmptyState(
    isBusy: Boolean,
    statusMessage: String?,
    errorMessage: String?,
    onPickImage: () -> Unit,
    onLoadSyntheticSample: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "FrankenTile Editor",
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = "Split large images into overlapping tiles, upscale them on AI Horde (Alchemist or img2img), and stitch them locally with linear-RGB color matching and feathered seams.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        FtSurfaceCard {
            FtSectionHeader(
                title = "Open an image to start",
                subtitle = "Images stay 100% client-side until you explicitly start an AI Horde upscale.",
            )
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth < 420.dp) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FtButton(
                            label = "Pick Image",
                            onClick = onPickImage,
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        FtOutlinedButton(
                            label = "Load Synthetic Sample",
                            onClick = onLoadSyntheticSample,
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FtButton(
                            label = "Pick Image",
                            onClick = onPickImage,
                            enabled = !isBusy,
                        )
                        FtOutlinedButton(
                            label = "Load Synthetic Sample",
                            onClick = onLoadSyntheticSample,
                            enabled = !isBusy,
                        )
                    }
                }
            }
            Text(
                text = "The synthetic sample generates a 640×480 test grid with gradients, diagonal hairlines, and an alpha cutout ring so you can inspect tiling, seam heatmaps, and offline re-stitching without an API key.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (isBusy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        if (!statusMessage.isNullOrBlank()) {
            FtBanner(message = statusMessage)
        }
        if (!errorMessage.isNullOrBlank()) {
            FtBanner(message = errorMessage, isError = true)
        }
    }
}
