// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.feature.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.TileId
import net.hordeslop.frankentile.core.model.TilePlan
import net.hordeslop.frankentile.core.model.TileStatus
import net.hordeslop.frankentile.core.orchestrator.ActiveJobState
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.ui.design.FrankenTilePalette
import net.hordeslop.frankentile.ui.design.FtIconButton
import net.hordeslop.frankentile.ui.design.FtOptionRow
import net.hordeslop.frankentile.ui.design.FtOutlinedButton
import net.hordeslop.frankentile.ui.design.FtPreviewWell
import net.hordeslop.frankentile.ui.design.FtRenameDialog
import net.hordeslop.frankentile.ui.design.FtSlider
import net.hordeslop.frankentile.ui.design.FtSurfaceCard
import net.hordeslop.frankentile.ui.design.FtSwitchRow
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.rememberPreviewMaxHeightDp
import net.hordeslop.frankentile.ui.design.Win32ScrollbarHorizontal
import net.hordeslop.frankentile.ui.design.Win32ScrollbarVertical
import net.hordeslop.frankentile.ui.design.withTabularNumerals
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
internal fun EditorPreviewCard(
    job: JobRecord,
    activeState: ActiveJobState,
    sourceBitmap: ImageBitmap?,
    outputBitmap: ImageBitmap?,
    heatmapBitmap: ImageBitmap?,
    previewLayer: EditorPreviewLayer,
    showGrid: Boolean,
    selectedTileId: TileId?,
    viewportState: PreviewViewportState,
    onViewportChange: (PreviewViewportState) -> Unit,
    compareMode: CompareOverlayMode,
    comparePosition: Float,
    onSelectCompareMode: (CompareOverlayMode) -> Unit,
    onComparePositionChange: (Float) -> Unit,
    onSelectLayer: (EditorPreviewLayer) -> Unit,
    onToggleGrid: (Boolean) -> Unit,
    onSelectTile: (TileId) -> Unit,
    onPickImage: () -> Unit,
    onLoadSyntheticSample: () -> Unit,
    onRenameJob: (String) -> Unit = {},
) {
    var contentSize by remember { mutableStateOf(IntSize.Zero) }
    var outerSize by remember { mutableStateOf(IntSize.Zero) }
    val latestViewport by rememberUpdatedState(viewportState)
    val latestContentSize by rememberUpdatedState(contentSize)
    val latestOuterSize by rememberUpdatedState(outerSize)
    val latestOnViewportChange by rememberUpdatedState(onViewportChange)
    var isHoldingSource by remember(job.id, previewLayer, compareMode) { mutableStateOf(false) }
    var showRenameDialog by remember(job.id) { mutableStateOf(false) }
    val originalName = job.originalFileName?.takeIf { it.isNotBlank() && it != job.title }

    val skin = LocalFrankenTileSkin.current
    FtSurfaceCard {
        val headerText: @Composable (Modifier) -> Unit = { textMod ->
            Column(modifier = textMod, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = job.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = skin.palette.ink,
                )
                if (originalName != null) {
                    Text(
                        text = "Source: $originalName",
                        style = MaterialTheme.typography.bodySmall,
                        color = skin.palette.secondaryInk,
                    )
                }
                Text(
                    text = "${job.plan.sourceWidth}×${job.plan.sourceHeight} → ${job.plan.outputWidth}×${job.plan.outputHeight} px · ${job.plan.totalTiles} tile(s)",
                    style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                    color = skin.palette.secondaryInk,
                )
            }
        }
        val headerActions: @Composable () -> Unit = {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FtOutlinedButton(label = "Rename", onClick = { showRenameDialog = true })
                FtOutlinedButton(label = "Pick", onClick = onPickImage)
                FtOutlinedButton(label = "Sample", onClick = onLoadSyntheticSample)
            }
        }
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            if (maxWidth >= 420.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    headerText(Modifier.weight(1f).padding(end = 8.dp))
                    headerActions()
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    headerText(Modifier.fillMaxWidth())
                    headerActions()
                }
            }
        }

        val layerOptions = remember(outputBitmap != null) {
            if (outputBitmap != null) {
                EditorPreviewLayer.entries
            } else {
                EditorPreviewLayer.entries.filter { it != EditorPreviewLayer.COMPARE }
            }
        }
        FtOptionRow(
            label = "Preview Layer",
            options = layerOptions,
            selected = previewLayer,
            optionLabel = { it.label },
            onSelect = onSelectLayer,
        )

        val aspect = (job.plan.sourceWidth.toFloat() / job.plan.sourceHeight.coerceAtLeast(1).toFloat())
            .coerceIn(0.45f, 2.4f)
        val isCompareReady = previewLayer == EditorPreviewLayer.COMPARE && sourceBitmap != null && outputBitmap != null
        val bitmapToShow = when (previewLayer) {
            EditorPreviewLayer.SOURCE -> sourceBitmap
            EditorPreviewLayer.OUTPUT -> outputBitmap
            EditorPreviewLayer.HEATMAP -> heatmapBitmap
            EditorPreviewLayer.COMPARE -> if (isCompareReady) outputBitmap else null
        }

        val isOutput = previewLayer == EditorPreviewLayer.OUTPUT || previewLayer == EditorPreviewLayer.COMPARE
        val nativeWidth = (if (isOutput) job.plan.outputWidth else job.plan.sourceWidth)
            .takeIf { it > 0 }
            ?: (bitmapToShow?.width ?: 0)
        val effectiveZoomLabel = viewportState.effectivePercentLabel(contentSize.width, nativeWidth)

        val previewMaxHeight = rememberPreviewMaxHeightDp(heightFraction = 0.50f, minDp = 220.dp)
        val previewWellBlock: @Composable (Modifier) -> Unit = { wellMod ->
            FtPreviewWell(
                modifier = wellMod
                    .fillMaxWidth()
                    .heightIn(min = 200.dp, max = previewMaxHeight)
                    .onSizeChanged { outerSize = it }
                    .semantics {
                        contentDescription = "Tile preview canvas showing ${previewLayer.label}"
                        stateDescription = "Zoom $effectiveZoomLabel"
                    }
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val size = latestContentSize
                        if (size.width <= 0 || size.height <= 0) return@detectTransformGestures
                        val current = latestViewport
                        if (zoom != 1f || current.isZoomed) {
                            val oSize = latestOuterSize
                            val mappedCentroid = if (oSize.width > 0 && oSize.height > 0) {
                                Offset(
                                    x = centroid.x - (oSize.width - size.width) / 2f,
                                    y = centroid.y - (oSize.height - size.height) / 2f,
                                )
                            } else {
                                centroid
                            }
                            val next = current
                                .zoomBy(factor = zoom, viewportSize = size, centroid = mappedCentroid)
                                .panBy(pan = pan, viewportSize = size)
                            latestOnViewportChange(next)
                        }
                    }
                }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Scroll) {
                                val change = event.changes.firstOrNull() ?: continue
                                val deltaY = change.scrollDelta.y
                                if (deltaY == 0f) continue
                                val size = latestContentSize
                                val oSize = latestOuterSize
                                val mappedPos = if (oSize.width > 0 && oSize.height > 0) {
                                    Offset(
                                        x = change.position.x - (oSize.width - size.width) / 2f,
                                        y = change.position.y - (oSize.height - size.height) / 2f,
                                    )
                                } else {
                                    change.position
                                }
                                val factor = if (deltaY < 0f) 1.2f else 1f / 1.2f
                                val next = latestViewport.zoomBy(
                                    factor = factor,
                                    viewportSize = size,
                                    centroid = mappedPos,
                                )
                                if (next != latestViewport) {
                                    latestOnViewportChange(next)
                                    change.consume()
                                }
                            }
                        }
                    }
                },
        ) {
            if (bitmapToShow != null) {
                Box(
                    modifier = Modifier
                        .aspectRatio(aspect, matchHeightConstraintsFirst = false)
                        .onSizeChanged { measured ->
                            contentSize = measured
                            val clamped = latestViewport.clamped(measured)
                            if (clamped != latestViewport) {
                                latestOnViewportChange(clamped)
                            }
                        }
                        .graphicsLayer {
                            scaleX = viewportState.scale
                            scaleY = viewportState.scale
                            translationX = viewportState.offsetX
                            translationY = viewportState.offsetY
                            transformOrigin = TransformOrigin.Center
                        }
                        .pointerInput(job.plan, isOutput, previewLayer, compareMode) {
                            detectTapGestures(
                                onPress = {
                                    if (previewLayer == EditorPreviewLayer.COMPARE && compareMode == CompareOverlayMode.HOLD_SOURCE) {
                                        isHoldingSource = true
                                        try {
                                            tryAwaitRelease()
                                        } finally {
                                            isHoldingSource = false
                                        }
                                    }
                                },
                                onDoubleTap = { tapOffset ->
                                    val cSize = latestContentSize
                                    val cur = latestViewport
                                    val screenTap = Offset(
                                        x = (tapOffset.x - cSize.width / 2f) * cur.scale + cur.offsetX + cSize.width / 2f,
                                        y = (tapOffset.y - cSize.height / 2f) * cur.scale + cur.offsetY + cSize.height / 2f,
                                    )
                                    latestOnViewportChange(cur.toggleDoubleTap(cSize, screenTap))
                                },
                                onTap = { tapOffset ->
                                    val refW = (if (isOutput) job.plan.outputWidth else job.plan.sourceWidth).coerceAtLeast(1).toFloat()
                                    val refH = (if (isOutput) job.plan.outputHeight else job.plan.sourceHeight).coerceAtLeast(1).toFloat()
                                    val px = (tapOffset.x / size.width.coerceAtLeast(1).toFloat()) * refW
                                    val py = (tapOffset.y / size.height.coerceAtLeast(1).toFloat()) * refH
                                    val hit = job.plan.tiles.firstOrNull { rect ->
                                        val x0 = (if (isOutput) rect.targetX else rect.srcX).toFloat()
                                        val y0 = (if (isOutput) rect.targetY else rect.srcY).toFloat()
                                        val w = (if (isOutput) rect.targetWidth else rect.srcWidth).toFloat()
                                        val h = (if (isOutput) rect.targetHeight else rect.srcHeight).toFloat()
                                        px >= x0 && px <= x0 + w && py >= y0 && py <= y0 + h
                                    }
                                    if (hit != null) onSelectTile(hit.id)
                                },
                            )
                        },
                ) {
                    if (isCompareReady && sourceBitmap != null && outputBitmap != null) {
                        val safePos = comparePosition.coerceIn(0f, 1f)
                        val invScale = 1f / viewportState.scale.coerceAtLeast(1f)
                        Image(
                            bitmap = sourceBitmap,
                            contentDescription = "Source comparison base",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize(),
                        )
                        when (compareMode) {
                            CompareOverlayMode.SPLIT_WIPE -> {
                                Image(
                                    bitmap = outputBitmap,
                                    contentDescription = "Upscaled output split overlay",
                                    contentScale = ContentScale.FillBounds,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .drawWithContent {
                                            clipRect(left = size.width * safePos) {
                                                this@drawWithContent.drawContent()
                                            }
                                            drawLine(
                                                color = Color.Black.copy(alpha = 0.5f),
                                                start = Offset(size.width * safePos, 0f),
                                                end = Offset(size.width * safePos, size.height),
                                                strokeWidth = 4.5f * invScale,
                                            )
                                            drawLine(
                                                color = Color.White,
                                                start = Offset(size.width * safePos, 0f),
                                                end = Offset(size.width * safePos, size.height),
                                                strokeWidth = 2f * invScale,
                                            )
                                        },
                                )
                            }
                            CompareOverlayMode.OPACITY -> {
                                Image(
                                    bitmap = outputBitmap,
                                    contentDescription = "Upscaled output opacity overlay",
                                    contentScale = ContentScale.FillBounds,
                                    alpha = safePos,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            CompareOverlayMode.HOLD_SOURCE -> {
                                if (!isHoldingSource) {
                                    Image(
                                        bitmap = outputBitmap,
                                        contentDescription = "Upscaled output (hold for source)",
                                        contentScale = ContentScale.FillBounds,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    } else {
                        Image(
                            bitmap = bitmapToShow,
                            contentDescription = previewLayer.label,
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (showGrid) {
                        val accentColor = skin.palette.accent
                        val invScale = 1f / viewportState.scale.coerceAtLeast(1f)
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val refW = (if (isOutput) job.plan.outputWidth else job.plan.sourceWidth).coerceAtLeast(1).toFloat()
                            val refH = (if (isOutput) job.plan.outputHeight else job.plan.sourceHeight).coerceAtLeast(1).toFloat()
                            val sx = size.width / refW
                            val sy = size.height / refH
                            for (rect in job.plan.tiles) {
                                val st = activeState.tileStatuses[rect.id] ?: TileStatus.QUEUED
                                val isSelected = rect.id == selectedTileId
                                val color = if (isSelected) accentColor else tileStatusColor(st, skin.palette)
                                val x = (if (isOutput) rect.targetX else rect.srcX).toFloat() * sx
                                val y = (if (isOutput) rect.targetY else rect.srcY).toFloat() * sy
                                val w = (if (isOutput) rect.targetWidth else rect.srcWidth).toFloat() * sx
                                val h = (if (isOutput) rect.targetHeight else rect.srcHeight).toFloat() * sy
                                drawRect(
                                    color = color,
                                    topLeft = Offset(x, y),
                                    size = Size(w, h),
                                    style = Stroke(width = (if (isSelected) 3.5f else 1.75f) * invScale),
                                )
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = when (previewLayer) {
                        EditorPreviewLayer.OUTPUT -> "No stitched output yet. Complete tiles and run Re-Stitch Offline."
                        EditorPreviewLayer.COMPARE -> "Both source and stitched output are required to compare."
                        else -> "Preview image unavailable."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = skin.palette.secondaryInk,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        }
        if (skin.capabilities.usesBeveledBorders) {
            val density = androidx.compose.ui.platform.LocalDensity.current.density.coerceAtLeast(1f)
            val thumbFrac = (1f / viewportState.scale.coerceAtLeast(1f)).coerceIn(0.1f, 1f)
            val maxOffX = ((viewportState.scale - 1f) * contentSize.width.toFloat()) / 2f
            val maxOffY = ((viewportState.scale - 1f) * contentSize.height.toFloat()) / 2f
            val scrollX = if (maxOffX > 0.5f) ((maxOffX - viewportState.offsetX) / (2f * maxOffX)).coerceIn(0f, 1f) else 0f
            val scrollY = if (maxOffY > 0.5f) ((maxOffY - viewportState.offsetY) / (2f * maxOffY)).coerceIn(0f, 1f) else 0f
            val panStepX = (contentSize.width * 0.25f).coerceAtLeast(24f)
            val panStepY = (contentSize.height * 0.25f).coerceAtLeast(24f)
            val hasScroll = bitmapToShow != null && viewportState.scale > MIN_PREVIEW_ZOOM + 0.001f

            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    previewWellBlock(Modifier.weight(1f))
                    Win32ScrollbarVertical(
                        value = scrollY,
                        thumbFraction = thumbFrac,
                        onValueChange = { next ->
                            val targetY = maxOffY - next * 2f * maxOffY
                            onViewportChange(viewportState.copy(offsetY = targetY).clamped(contentSize))
                        },
                        onStepBackward = {
                            onViewportChange(viewportState.panBy(Offset(0f, panStepY), contentSize))
                        },
                        onStepForward = {
                            onViewportChange(viewportState.panBy(Offset(0f, -panStepY), contentSize))
                        },
                        palette = skin.palette,
                        enabled = hasScroll,
                        modifier = Modifier.height((outerSize.height / density).dp.coerceIn(200.dp, 460.dp)),
                    )
                }
                Row(modifier = Modifier.fillMaxWidth()) {
                    Win32ScrollbarHorizontal(
                        value = scrollX,
                        thumbFraction = thumbFrac,
                        onValueChange = { next ->
                            val targetX = maxOffX - next * 2f * maxOffX
                            onViewportChange(viewportState.copy(offsetX = targetX).clamped(contentSize))
                        },
                        onStepBackward = {
                            onViewportChange(viewportState.panBy(Offset(panStepX, 0f), contentSize))
                        },
                        onStepForward = {
                            onViewportChange(viewportState.panBy(Offset(-panStepX, 0f), contentSize))
                        },
                        palette = skin.palette,
                        enabled = hasScroll,
                        modifier = Modifier.weight(1f),
                    )
                    Box(modifier = Modifier.size(16.dp).background(skin.palette.surface))
                }
            }
        } else {
            previewWellBlock(Modifier.fillMaxWidth())
        }

        val icons = skin.icons
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FtIconButton(
                icon = icons.remove,
                contentDescription = "Zoom out",
                onClick = { onViewportChange(viewportState.zoomBy(1f / PREVIEW_ZOOM_STEP, contentSize)) },
                enabled = bitmapToShow != null && viewportState.scale > MIN_PREVIEW_ZOOM + 0.001f,
            )
            Text(
                text = effectiveZoomLabel,
                style = MaterialTheme.typography.labelLarge.withTabularNumerals(),
                color = skin.palette.ink,
                modifier = Modifier.semantics {
                    contentDescription = "Preview zoom level $effectiveZoomLabel"
                },
            )
            FtIconButton(
                icon = icons.add,
                contentDescription = "Zoom in",
                onClick = { onViewportChange(viewportState.zoomBy(PREVIEW_ZOOM_STEP, contentSize)) },
                enabled = bitmapToShow != null && viewportState.scale < MAX_PREVIEW_ZOOM - 0.001f,
            )
            FtOutlinedButton(
                label = "Reset",
                onClick = { onViewportChange(viewportState.reset()) },
                enabled = viewportState.isZoomed,
            )
        }

        if (isCompareReady) {
            FtOptionRow(
                label = "Compare Mode",
                options = CompareOverlayMode.entries,
                selected = compareMode,
                optionLabel = { it.label },
                onSelect = onSelectCompareMode,
            )
            when (compareMode) {
                CompareOverlayMode.SPLIT_WIPE -> {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Split Wipe: ${(comparePosition * 100f).roundToInt()}% (Left = Source · Right = Output)",
                            style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                            color = skin.palette.secondaryInk,
                        )
                        FtSlider(
                            value = comparePosition.coerceIn(0f, 1f),
                            onValueChange = onComparePositionChange,
                            valueRange = 0f..1f,
                            steps = 0,
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics {
                                    contentDescription = "Split wipe comparison position"
                                    stateDescription = "${(comparePosition * 100f).roundToInt()} percent"
                                },
                        )
                    }
                }
                CompareOverlayMode.OPACITY -> {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Output Opacity: ${(comparePosition * 100f).roundToInt()}% (0% Source · 100% Output)",
                            style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                            color = skin.palette.secondaryInk,
                        )
                        FtSlider(
                            value = comparePosition.coerceIn(0f, 1f),
                            onValueChange = onComparePositionChange,
                            valueRange = 0f..1f,
                            steps = 0,
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics {
                                    contentDescription = "Output overlay opacity"
                                    stateDescription = "${(comparePosition * 100f).roundToInt()} percent"
                                },
                        )
                    }
                }
                CompareOverlayMode.HOLD_SOURCE -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (isHoldingSource) "Showing: Source" else "Showing: Output (press & hold viewport to peek Source)",
                            style = MaterialTheme.typography.bodySmall,
                            color = skin.palette.secondaryInk,
                            modifier = Modifier.weight(1f),
                        )
                        FtOutlinedButton(
                            label = if (isHoldingSource) "Show Output" else "Show Source",
                            onClick = { isHoldingSource = !isHoldingSource },
                        )
                    }
                }
            }
        }

        if (previewLayer == EditorPreviewLayer.HEATMAP) {
            Text(
                text = "Heatmap legend: green = 1 tile · amber = 2-tile seam · red = 3+/4-tile corner overlap.",
                style = MaterialTheme.typography.bodySmall,
                color = skin.palette.secondaryInk,
            )
        }

        FtSwitchRow(
            label = "Show Tile Grid Overlay",
            description = "Colors borders by status: slate queued, blue active, green ready, red failed.",
            checked = showGrid,
            onCheckedChange = onToggleGrid,
        )

        if (job.plan.tiles.isNotEmpty()) {
            FtOptionRow(
                label = "Select Tile",
                options = job.plan.tiles,
                selected = job.plan.tiles.firstOrNull { it.id == selectedTileId } ?: job.plan.tiles.first(),
                optionLabel = { tile ->
                    val st = activeState.tileStatuses[tile.id] ?: TileStatus.QUEUED
                    "${tile.id.value} (${st.name.lowercase()})"
                },
                onSelect = { onSelectTile(it.id) },
            )
        }
    }

    if (showRenameDialog) {
        FtRenameDialog(
            title = "Rename job",
            initialValue = job.title,
            fieldLabel = "Job name",
            helperText = "Original file preserved as '${job.displayOriginalFileName}'.",
            onConfirm = { newTitle ->
                showRenameDialog = false
                onRenameJob(newTitle)
            },
            onDismiss = { showRenameDialog = false },
        )
    }
}

internal fun downscalePlanForPreview(plan: TilePlan, maxSide: Int): TilePlan {
    val longest = max(plan.outputWidth, plan.outputHeight)
    if (longest <= maxSide) return plan
    val factor = maxSide.toDouble() / longest.toDouble()
    val outW = (plan.outputWidth * factor).roundToInt().coerceAtLeast(1)
    val outH = (plan.outputHeight * factor).roundToInt().coerceAtLeast(1)
    val sx = outW.toDouble() / plan.sourceWidth.coerceAtLeast(1).toDouble()
    val sy = outH.toDouble() / plan.sourceHeight.coerceAtLeast(1).toDouble()
    val scaledTiles = plan.tiles.map { rect ->
        val x0 = (rect.srcX * sx).toInt().coerceIn(0, outW - 1)
        val y0 = (rect.srcY * sy).toInt().coerceIn(0, outH - 1)
        val x1 = ((rect.srcX + rect.srcWidth) * sx).roundToInt().coerceIn(x0 + 1, outW)
        val y1 = ((rect.srcY + rect.srcHeight) * sy).roundToInt().coerceIn(y0 + 1, outH)
        rect.copy(
            targetX = x0,
            targetY = y0,
            targetWidth = x1 - x0,
            targetHeight = y1 - y0,
        )
    }
    return plan.copy(
        outputWidth = outW,
        outputHeight = outH,
        tiles = scaledTiles,
    )
}

internal fun tileStatusColor(status: TileStatus, palette: FrankenTilePalette): Color = when (status) {
    TileStatus.QUEUED -> palette.queued
    TileStatus.SUBMITTING, TileStatus.PENDING, TileStatus.DOWNLOADING -> palette.inFlight
    TileStatus.COMPLETED, TileStatus.BLENDED -> palette.ready
    TileStatus.FAILED -> palette.failed
    TileStatus.CANCELLED -> palette.warning
}
