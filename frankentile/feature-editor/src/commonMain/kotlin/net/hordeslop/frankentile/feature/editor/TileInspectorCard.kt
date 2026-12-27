// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.feature.editor

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.imaging.LocalResampler
import net.hordeslop.frankentile.core.imaging.PreUpscalePipeline
import net.hordeslop.frankentile.core.model.AlchemistUpscaler
import net.hordeslop.frankentile.core.model.LocalResizeFilter
import net.hordeslop.frankentile.core.model.TileId
import net.hordeslop.frankentile.core.model.TileOverride
import net.hordeslop.frankentile.core.model.TileRect
import net.hordeslop.frankentile.core.model.TileStatus
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.runSuspendCatching
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.core.platform.RawPixelImage
import net.hordeslop.frankentile.ui.design.FtBanner
import net.hordeslop.frankentile.ui.design.FtKeyValueRow
import net.hordeslop.frankentile.ui.design.FtLabeledField
import net.hordeslop.frankentile.ui.design.FtOptionRow
import net.hordeslop.frankentile.ui.design.FtOutlinedButton
import net.hordeslop.frankentile.ui.design.FtSectionHeader
import net.hordeslop.frankentile.ui.design.FtSurfaceCard
import net.hordeslop.frankentile.ui.design.rawRgbaToImageBitmap
import kotlin.math.max
import kotlin.math.roundToInt

private const val TILE_PREVIEW_MAX_SIDE = 512

internal enum class TileInspectorPreviewMode(val label: String) {
    SIDE_BY_SIDE("Side by Side"),
    SOURCE("Source Tile"),
    UPSCALED("Upscaled Tile"),
}

internal data class CachedTileBitmap(
    val bitmap: ImageBitmap,
    val width: Int,
    val height: Int,
)

/**
 * Bounded LRU cache of decoded upscaled tile bitmaps keyed by `(tileId, resultBlobKey)`.
 */
internal class TileOutputBitmapCache(private val maxEntries: Int = 12) {
    private val entries = mutableMapOf<String, CachedTileBitmap>()

    fun get(tileId: TileId, blobKey: String): CachedTileBitmap? {
        val key = cacheKey(tileId, blobKey)
        val existing = entries.remove(key) ?: return null
        entries[key] = existing
        return existing
    }

    fun put(tileId: TileId, blobKey: String, value: CachedTileBitmap) {
        val key = cacheKey(tileId, blobKey)
        entries.remove(key)
        entries[key] = value
        while (entries.size > maxEntries) {
            val oldest = entries.entries.firstOrNull()?.key ?: break
            entries.remove(oldest)
        }
    }

    private fun cacheKey(tileId: TileId, blobKey: String): String = "${tileId.value}::$blobKey"
}

internal fun cropTileSourcePreview(
    source: RawPixelImage,
    tile: TileRect,
    maxSide: Int = TILE_PREVIEW_MAX_SIDE,
): RawPixelImage? {
    if (source.width <= 0 || source.height <= 0 || tile.srcWidth <= 0 || tile.srcHeight <= 0) return null
    val requiredBytes = source.width.toLong() * source.height.toLong() * 4L
    if (source.rgba.size.toLong() < requiredBytes) return null
    val safeX = tile.srcX.coerceIn(0, source.width - 1)
    val safeY = tile.srcY.coerceIn(0, source.height - 1)
    val safeW = tile.srcWidth.coerceIn(1, source.width - safeX)
    val safeH = tile.srcHeight.coerceIn(1, source.height - safeY)
    val cropped = PreUpscalePipeline.cropRegion(source, safeX, safeY, safeW, safeH)
    return downscaleTilePreview(cropped, maxSide)
}

internal fun downscaleTilePreview(
    source: RawPixelImage,
    maxSide: Int = TILE_PREVIEW_MAX_SIDE,
): RawPixelImage {
    val longest = max(source.width, source.height)
    if (longest <= maxSide || source.width <= 0 || source.height <= 0) return source
    val factor = maxSide.toDouble() / longest.toDouble()
    val targetW = (source.width * factor).roundToInt().coerceAtLeast(1)
    val targetH = (source.height * factor).roundToInt().coerceAtLeast(1)
    return LocalResampler.resize(source, targetW, targetH, LocalResizeFilter.BILINEAR)
}

@Composable
internal fun TileInspectorCard(
    job: JobRecord,
    tile: TileRect,
    tileStatus: TileStatus,
    isRunning: Boolean,
    sourceImage: RawPixelImage?,
    outputBitmapCache: TileOutputBitmapCache,
    onLoadTileOutput: suspend (blobKey: String) -> RawPixelImage?,
    onTestTile: (TileOverride?) -> Unit,
    onRetryTile: (TileOverride?) -> Unit,
) {
    val checkpoint = job.tiles[tile.id.value]
    val resultBlobKey = checkpoint?.resultBlobKey
    var seedOverride by remember(tile.id, checkpoint?.override?.seed) {
        mutableStateOf(checkpoint?.override?.seed.orEmpty())
    }
    var upscalerOverride by remember(tile.id, checkpoint?.override?.upscaler) {
        mutableStateOf(checkpoint?.override?.upscaler)
    }

    val sourceTileBitmap = remember(sourceImage, tile.id, tile.srcX, tile.srcY, tile.srcWidth, tile.srcHeight) {
        val src = sourceImage ?: return@remember null
        cropTileSourcePreview(src, tile)?.let { rawRgbaToImageBitmap(it.width, it.height, it.rgba) }
    }

    var cachedOutput by remember(tile.id, resultBlobKey) {
        mutableStateOf(resultBlobKey?.let { outputBitmapCache.get(tile.id, it) })
    }
    var isLoadingOutput by remember(tile.id, resultBlobKey) { mutableStateOf(false) }
    var outputLoadError by remember(tile.id, resultBlobKey) { mutableStateOf<String?>(null) }
    var previewMode by remember(tile.id) { mutableStateOf(TileInspectorPreviewMode.SIDE_BY_SIDE) }

    LaunchedEffect(tile.id, resultBlobKey) {
        val blobKey = resultBlobKey ?: run {
            cachedOutput = null
            outputLoadError = null
            isLoadingOutput = false
            return@LaunchedEffect
        }
        val hit = outputBitmapCache.get(tile.id, blobKey)
        if (hit != null) {
            cachedOutput = hit
            outputLoadError = null
            isLoadingOutput = false
            return@LaunchedEffect
        }
        isLoadingOutput = true
        outputLoadError = null
        val result = runSuspendCatching { onLoadTileOutput(blobKey) }
        result.fold(
            onSuccess = { raw ->
                if (raw != null && raw.width > 0 && raw.height > 0) {
                    val preview = downscaleTilePreview(raw, maxSide = TILE_PREVIEW_MAX_SIDE)
                    val entry = CachedTileBitmap(
                        bitmap = rawRgbaToImageBitmap(preview.width, preview.height, preview.rgba),
                        width = raw.width,
                        height = raw.height,
                    )
                    outputBitmapCache.put(tile.id, blobKey, entry)
                    cachedOutput = entry
                } else {
                    cachedOutput = null
                }
            },
            onFailure = { t ->
                cachedOutput = null
                outputLoadError = "Could not load upscaled tile preview: ${t.message ?: "Unknown error"}"
            },
        )
        isLoadingOutput = false
    }

    FtSurfaceCard {
        FtSectionHeader(
            title = "Tile Inspector: ${tile.id.value}",
            subtitle = "Row ${tile.row}, Col ${tile.col} · src (${tile.srcX},${tile.srcY} · ${tile.srcWidth}×${tile.srcHeight}) → out (${tile.targetX},${tile.targetY} · ${tile.targetWidth}×${tile.targetHeight}) · pad L${tile.padLeft}/T${tile.padTop}/R${tile.padRight}/B${tile.padBottom}",
        )

        TilePreviewSection(
            tile = tile,
            sourceBitmap = sourceTileBitmap,
            hasOutputBlob = resultBlobKey != null,
            outputEntry = cachedOutput,
            isLoadingOutput = isLoadingOutput,
            outputLoadError = outputLoadError,
            previewMode = previewMode,
            onSelectPreviewMode = { previewMode = it },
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

@Composable
private fun TilePreviewSection(
    tile: TileRect,
    sourceBitmap: ImageBitmap?,
    hasOutputBlob: Boolean,
    outputEntry: CachedTileBitmap?,
    isLoadingOutput: Boolean,
    outputLoadError: String?,
    previewMode: TileInspectorPreviewMode,
    onSelectPreviewMode: (TileInspectorPreviewMode) -> Unit,
) {
    val hasPadding = tile.padLeft > 0 || tile.padTop > 0 || tile.padRight > 0 || tile.padBottom > 0
    val sourceCaption = buildString {
        append("Source (${tile.srcWidth}×${tile.srcHeight} px)")
        if (hasPadding) {
            append(" · pad L${tile.padLeft}/T${tile.padTop}/R${tile.padRight}/B${tile.padBottom}")
        }
    }
    val outputCaption = if (outputEntry != null) {
        "Upscaled (${outputEntry.width}×${outputEntry.height} px)"
    } else {
        "Upscaled (${tile.targetWidth}×${tile.targetHeight} px)"
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (hasOutputBlob) {
            FtOptionRow(
                label = "Tile Preview",
                options = TileInspectorPreviewMode.entries,
                selected = previewMode,
                optionLabel = { it.label },
                onSelect = onSelectPreviewMode,
            )
        }

        val effectiveMode = if (hasOutputBlob) previewMode else TileInspectorPreviewMode.SOURCE
        when (effectiveMode) {
            TileInspectorPreviewMode.SOURCE -> {
                TilePreviewFrame(
                    bitmap = sourceBitmap,
                    caption = sourceCaption,
                    contentDesc = "Source preview for tile ${tile.id.value}",
                    emptyText = "Source crop unavailable.",
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            TileInspectorPreviewMode.UPSCALED -> {
                TilePreviewFrame(
                    bitmap = outputEntry?.bitmap,
                    caption = outputCaption,
                    contentDesc = "Upscaled output preview for tile ${tile.id.value}",
                    emptyText = if (isLoadingOutput) "Loading upscaled tile…" else "Upscaled tile blob unavailable.",
                    isLoading = isLoadingOutput,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            TileInspectorPreviewMode.SIDE_BY_SIDE -> {
                val sourceFrame: @Composable (Modifier) -> Unit = { frameMod ->
                    TilePreviewFrame(
                        bitmap = sourceBitmap,
                        caption = sourceCaption,
                        contentDesc = "Source preview for tile ${tile.id.value}",
                        emptyText = "Source unavailable.",
                        modifier = frameMod,
                    )
                }
                val outputFrame: @Composable (Modifier) -> Unit = { frameMod ->
                    TilePreviewFrame(
                        bitmap = outputEntry?.bitmap,
                        caption = outputCaption,
                        contentDesc = "Upscaled output preview for tile ${tile.id.value}",
                        emptyText = if (isLoadingOutput) "Loading…" else "Output unavailable.",
                        isLoading = isLoadingOutput,
                        modifier = frameMod,
                    )
                }
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    if (maxWidth >= 300.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            sourceFrame(Modifier.weight(1f))
                            outputFrame(Modifier.weight(1f))
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            sourceFrame(Modifier.fillMaxWidth())
                            outputFrame(Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }

        if (outputLoadError != null) {
            FtBanner(message = outputLoadError, isError = true)
        } else if (!hasOutputBlob && sourceBitmap != null) {
            Text(
                text = "Upscaled tile preview will appear here after this tile completes or after Test Tile.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TilePreviewFrame(
    bitmap: ImageBitmap?,
    caption: String,
    contentDesc: String,
    emptyText: String,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.background)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = contentDesc,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(4.dp),
                )
            } else {
                Text(
                    text = emptyText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(8.dp),
                )
            }
            if (isLoading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                )
            }
        }
        Text(
            text = caption,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

