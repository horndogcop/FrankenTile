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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.imaging.BenchmarkSamplePreset
import net.hordeslop.frankentile.core.imaging.DefaultSeamHeatmapRenderer
import net.hordeslop.frankentile.core.model.DryRunEstimate
import net.hordeslop.frankentile.core.model.HordeModelInfo
import net.hordeslop.frankentile.core.model.EditorTabPlacement
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.TileConfig
import net.hordeslop.frankentile.core.model.TileId
import net.hordeslop.frankentile.core.model.TileOverride
import net.hordeslop.frankentile.core.model.TileStatus
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.orchestrator.ActiveJobState
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.core.platform.RawPixelImage
import net.hordeslop.frankentile.core.model.DEFAULT_MODERN_EDITOR_SPLIT_FRACTION
import net.hordeslop.frankentile.core.model.DEFAULT_WIN32_EDITOR_SPLIT_FRACTION
import net.hordeslop.frankentile.core.model.EditorColumnLayout
import net.hordeslop.frankentile.core.model.editorCollapsedToastMessage
import net.hordeslop.frankentile.core.model.resolveEditorTwoColumn
import net.hordeslop.frankentile.ui.design.FtBanner
import net.hordeslop.frankentile.ui.design.FtDraggableColumnSplit
import net.hordeslop.frankentile.ui.design.FtButton
import net.hordeslop.frankentile.ui.design.FtOutlinedButton
import net.hordeslop.frankentile.ui.design.FtProgressBar
import net.hordeslop.frankentile.ui.design.FtSurfaceCard
import net.hordeslop.frankentile.ui.design.FtPropertySheet
import net.hordeslop.frankentile.ui.design.FtTabBar
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.formatFrankenTileError
import net.hordeslop.frankentile.ui.design.rawRgbaToImageBitmap

enum class EditorPreviewLayer(val label: String) {
    SOURCE("Source"),
    OUTPUT("Output"),
    HEATMAP("Seam Heatmap"),
    COMPARE("Compare"),
}

enum class CompareOverlayMode(val label: String) {
    SPLIT_WIPE("Split Wipe"),
    OPACITY("Opacity"),
    HOLD_SOURCE("Hold Source"),
}

enum class EditorSectionTab(val label: String) {
    PREVIEW_AND_TILE("Preview & Tile"),
    UPSCALE_MODE("Upscale Mode"),
    TILING("Tiling & Stitching"),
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
    val editorTabbedLayout: Boolean = false,
    val editorColumnLayout: EditorColumnLayout = EditorColumnLayout.ADAPTIVE,
    val editorSplitFraction: Float? = null,
    val editorTabPlacement: EditorTabPlacement = EditorTabPlacement.TOP,
    val canShareOutput: Boolean = true,
    val canCopyOutput: Boolean = true,
    val canOpenExternal: Boolean = false,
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
    onShareOutput: () -> Unit = {},
    onCopyOutput: () -> Unit = {},
    onOpenInput: () -> Unit = {},
    onOpenOutput: () -> Unit = {},
    onClearPreUpscaleCache: () -> Unit = {},
    onDuplicateJob: () -> Unit = {},
    onRenameJob: (String) -> Unit = {},
    onLoadTileOutput: suspend (blobKey: String) -> RawPixelImage? = { null },
    onUpdateSplitFraction: (Float?) -> Unit = {},
    onCollapseToSingleColumn: (String) -> Unit = {},
    onLoadBenchmarkSample: (BenchmarkSamplePreset) -> Unit = { onLoadSyntheticSample() },
    modifier: Modifier = Modifier,
) {
    var showSamplePicker by remember { mutableStateOf(false) }
    if (showSamplePicker) {
        SamplePickerDialog(
            onSelectSample = onLoadBenchmarkSample,
            onDismiss = { showSamplePicker = false },
        )
    }

    val job = state.activeJob
    if (job == null) {
        EditorEmptyState(
            isBusy = state.isBusy,
            statusMessage = state.statusMessage,
            errorMessage = state.errorMessage,
            onPickImage = onPickImage,
            onLoadSyntheticSample = { showSamplePicker = true },
            modifier = modifier,
        )
        return
    }

    var previewLayer by remember { mutableStateOf(EditorPreviewLayer.SOURCE) }
    var showGrid by remember { mutableStateOf(true) }
    var selectedTileId by remember(job.id) { mutableStateOf(job.plan.tiles.firstOrNull()?.id) }
    var viewportState by remember(job.id) { mutableStateOf(PreviewViewportState()) }
    var compareMode by remember(job.id) { mutableStateOf(CompareOverlayMode.SPLIT_WIPE) }
    var comparePosition by remember(job.id) { mutableStateOf(0.5f) }
    LaunchedEffect(state.outputPreview == null) {
        if (state.outputPreview == null && previewLayer == EditorPreviewLayer.COMPARE) {
            previewLayer = EditorPreviewLayer.SOURCE
        }
    }
    var activeSectionTab by remember(job.id) { mutableStateOf(EditorSectionTab.PREVIEW_AND_TILE) }
    var tileSizeDraft by remember(job.id) { mutableStateOf(job.plan.config.tileSize.toString()) }
    var overlapDraft by remember(job.id) { mutableStateOf(job.plan.config.overlap.toString()) }
    LaunchedEffect(job.id, job.plan.config.tileSize) {
        if (tileSizeDraft.trim().toIntOrNull() != job.plan.config.tileSize) {
            tileSizeDraft = job.plan.config.tileSize.toString()
        }
    }
    LaunchedEffect(job.id, job.plan.config.overlap) {
        if (overlapDraft.trim().toIntOrNull() != job.plan.config.overlap) {
            overlapDraft = job.plan.config.overlap.toString()
        }
    }

    val heatmapRenderer = remember { DefaultSeamHeatmapRenderer() }
    val tileOutputBitmapCache = remember(job.id) { TileOutputBitmapCache(maxEntries = 12) }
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
                viewportState = viewportState,
                onViewportChange = { viewportState = it },
                compareMode = compareMode,
                comparePosition = comparePosition,
                onSelectCompareMode = { compareMode = it },
                onComparePositionChange = { comparePosition = it.coerceIn(0f, 1f) },
                onSelectLayer = { previewLayer = it },
                onToggleGrid = { showGrid = it },
                onSelectTile = { selectedTileId = it },
                onPickImage = onPickImage,
                onLoadSyntheticSample = { showSamplePicker = true },
                onRenameJob = onRenameJob,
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
                    canShareOutput = state.canShareOutput,
                    canCopyOutput = state.canCopyOutput,
                    canOpenExternal = state.canOpenExternal,
                    hasInput = state.sourcePreview != null,
                    onShareOutput = onShareOutput,
                    onCopyOutput = onCopyOutput,
                    onOpenInput = onOpenInput,
                    onOpenOutput = onOpenOutput,
                    onDuplicateJob = onDuplicateJob,
                )
            } else {
                state.statusMessage?.takeIf { it.isNotBlank() }?.let { msg ->
                    FtBanner(message = msg)
                }
            }
        }
    }

    val tileInspectorContent: @Composable () -> Unit = {
        val selectedRect = job.plan.tiles.firstOrNull { it.id == selectedTileId }
        if (selectedRect != null) {
            TileInspectorCard(
                job = job,
                tile = selectedRect,
                tileStatus = effectiveJobState.tileStatuses[selectedRect.id] ?: TileStatus.QUEUED,
                isRunning = effectiveJobState.status == JobStatus.RUNNING,
                sourceImage = state.sourcePreview,
                outputBitmapCache = tileOutputBitmapCache,
                onLoadTileOutput = onLoadTileOutput,
                onTestTile = { override -> onTestTile(selectedRect.id, override) },
                onRetryTile = { override -> onRetryTile(selectedRect.id, override) },
            )
        }
    }

    val modeConfigContent: @Composable () -> Unit = {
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
    }

    val tilingConfigContent: @Composable () -> Unit = {
        TilingConfigCard(
            job = job,
            onUpdateTileConfig = { nextConfig ->
                onUpdateJobConfig(job.mode, nextConfig)
            },
            tileSizeDraft = tileSizeDraft,
            onTileSizeDraftChange = { tileSizeDraft = it },
            overlapDraft = overlapDraft,
            onOverlapDraftChange = { overlapDraft = it },
        )
    }

    val controlsContent: @Composable (Modifier) -> Unit = { panelMod ->
        Column(
            modifier = panelMod,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            tileInspectorContent()
            modeConfigContent()
            tilingConfigContent()
        }
    }

    val subTabBar: @Composable () -> Unit = {
        FtTabBar(
            selectedIndex = activeSectionTab.ordinal,
            tabs = EditorSectionTab.entries.map { it.label },
            onSelectTab = { idx ->
                EditorSectionTab.entries.getOrNull(idx)?.let { activeSectionTab = it }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }

    val skin = LocalFrankenTileSkin.current
    val usePropertySheetTabs = skin.capabilities.prefersPropertySheetSubTabs
    val effectiveTabbed = state.editorTabbedLayout || usePropertySheetTabs

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWideLayout = resolveEditorTwoColumn(state.editorColumnLayout, maxWidth.value)
        val isTabletOrWide = isWideLayout
        val defaultSplit = if (usePropertySheetTabs) {
            DEFAULT_WIN32_EDITOR_SPLIT_FRACTION
        } else {
            DEFAULT_MODERN_EDITOR_SPLIT_FRACTION
        }
        Column(modifier = Modifier.fillMaxSize()) {
            if (!usePropertySheetTabs && effectiveTabbed && state.editorTabPlacement == EditorTabPlacement.TOP) {
                subTabBar()
            }

            if (usePropertySheetTabs && isTabletOrWide) {
                // Classic Win32 Tablet / Desktop: 60/40 workspace split (Preview left | Property Sheet right)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(skin.metrics.screenPadding),
                    verticalArrangement = Arrangement.spacedBy(skin.metrics.sectionGap),
                ) {
                    if (!visibleErrorText.isNullOrBlank()) {
                        FtBanner(message = visibleErrorText, isError = true)
                    }
                    FtDraggableColumnSplit(
                        splitFraction = state.editorSplitFraction,
                        defaultFraction = defaultSplit,
                        onSplitFractionChange = onUpdateSplitFraction,
                        onCollapseToSingleColumn = {
                            onCollapseToSingleColumn(editorCollapsedToastMessage(isWin32 = true))
                        },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        leftContent = { leftMod ->
                            previewContent(leftMod.verticalScroll(rememberScrollState()))
                        },
                        rightContent = { rightMod ->
                            FtPropertySheet(
                                selectedIndex = activeSectionTab.ordinal,
                                tabs = EditorSectionTab.entries.map { it.label },
                                onSelectTab = { idx ->
                                    EditorSectionTab.entries.getOrNull(idx)?.let { activeSectionTab = it }
                                },
                                modifier = rightMod.fillMaxSize(),
                                sheetModifier = Modifier
                                    .padding(skin.metrics.cardPadding)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(skin.metrics.sectionGap),
                            ) {
                                when (activeSectionTab) {
                                    EditorSectionTab.PREVIEW_AND_TILE -> tileInspectorContent()
                                    EditorSectionTab.UPSCALE_MODE -> modeConfigContent()
                                    EditorSectionTab.TILING -> tilingConfigContent()
                                }
                            }
                        },
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(skin.metrics.screenPadding),
                    verticalArrangement = Arrangement.spacedBy(skin.metrics.sectionGap),
                ) {
                    if (!visibleErrorText.isNullOrBlank()) {
                        FtBanner(message = visibleErrorText, isError = true)
                    }
                    if (usePropertySheetTabs) {
                        // Classic Win32 Phone: Preview above, Property Sheet sub-tabs below
                        Column(modifier = Modifier.fillMaxWidth()) {
                            subTabBar()
                        }
                    }

                    if (effectiveTabbed) {
                    when (activeSectionTab) {
                        EditorSectionTab.PREVIEW_AND_TILE -> {
                            if (isWideLayout) {
                                FtDraggableColumnSplit(
                                    splitFraction = state.editorSplitFraction,
                                    defaultFraction = defaultSplit,
                                    onSplitFractionChange = onUpdateSplitFraction,
                                    onCollapseToSingleColumn = {
                                        onCollapseToSingleColumn(editorCollapsedToastMessage(isWin32 = false))
                                    },
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    leftContent = { leftMod ->
                                        previewContent(leftMod.verticalScroll(rememberScrollState()))
                                    },
                                    rightContent = { rightMod ->
                                        Column(
                                            modifier = rightMod.verticalScroll(rememberScrollState()),
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            tileInspectorContent()
                                        }
                                    },
                                )
                            } else {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    previewContent(Modifier.fillMaxWidth())
                                    tileInspectorContent()
                                }
                            }
                        }

                        EditorSectionTab.UPSCALE_MODE -> {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                modeConfigContent()
                            }
                        }

                        EditorSectionTab.TILING -> {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                tilingConfigContent()
                            }
                        }
                    }
                } else if (isWideLayout) {
                    FtDraggableColumnSplit(
                        splitFraction = state.editorSplitFraction,
                        defaultFraction = defaultSplit,
                        onSplitFractionChange = onUpdateSplitFraction,
                        onCollapseToSingleColumn = {
                            onCollapseToSingleColumn(editorCollapsedToastMessage(isWin32 = false))
                        },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        leftContent = { leftMod ->
                            previewContent(leftMod.verticalScroll(rememberScrollState()))
                        },
                        rightContent = { rightMod ->
                            controlsContent(rightMod.verticalScroll(rememberScrollState()))
                        },
                    )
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
                    canShareOutput = state.canShareOutput,
                    canCopyOutput = state.canCopyOutput,
                    canOpenExternal = state.canOpenExternal,
                    hasInput = state.sourcePreview != null,
                    onShareOutput = onShareOutput,
                    onCopyOutput = onCopyOutput,
                    onOpenInput = onOpenInput,
                    onOpenOutput = onOpenOutput,
                    onDuplicateJob = onDuplicateJob,
                )
            }

            if (!usePropertySheetTabs && effectiveTabbed && state.editorTabPlacement == EditorTabPlacement.BOTTOM) {
                subTabBar()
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

        FtSurfaceCard(
            title = "Open an image to start",
            subtitle = "Images stay 100% client-side until you explicitly start an AI Horde upscale.",
        ) {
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
                text = "Load curated local benchmark samples (pixel sprite, line art & micro-text, botanical foliage, portrait alpha cutout, or seam test grid) to evaluate resamplers, Alchemist upscalers, and stitching without an API key.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (isBusy) {
            FtProgressBar(modifier = Modifier.fillMaxWidth())
        }
        if (!statusMessage.isNullOrBlank()) {
            FtBanner(message = statusMessage)
        }
        if (!errorMessage.isNullOrBlank()) {
            FtBanner(message = errorMessage, isError = true)
        }
    }
}
