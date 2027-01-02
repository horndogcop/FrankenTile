// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.model

import kotlinx.serialization.Serializable
import kotlin.jvm.JvmInline

@Serializable
@JvmInline
value class JobId(val value: String)

@Serializable
@JvmInline
value class TileId(val value: String)

@Serializable
@JvmInline
value class HordeTaskId(val value: String)

@Serializable
data class ImageMetadata(
    val width: Int,
    val height: Int,
    val hasAlpha: Boolean,
    val sourceFormat: UploadFormat = UploadFormat.PNG,
    val fileName: String? = null,
)

@Serializable
enum class UploadFormat {
    WEBP,
    PNG,
    JPEG,
}

@Serializable
enum class ExportFormat {
    MATCH_SOURCE,
    WEBP,
    PNG,
    JPEG,
}

@Serializable
enum class SaveLocationMode(val displayName: String) {
    DOWNLOADS_SUBDIR("Downloads / FrankenTile"),
    PRIVATE_APP_DATA("Private App Data"),
    SAF_CUSTOM("Custom Folder (SAF)"),
}

@Serializable
enum class EdgePaddingMode {
    MIRROR_REFLECT,
    CLAMP_EDGE,
    ZERO_TRANSPARENT,
}

@Serializable
enum class FeatherCurve {
    COSINE,
    SMOOTHSTEP,
    LINEAR,
}

@Serializable
enum class ColorMatchMode {
    NONE,
    LINEAR_GAIN_OFFSET,
    OVERLAP_MEAN_SHIFT,
}

@Serializable
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

@Serializable
enum class VisualStyle {
    MODERN,
    CLASSIC_WIN32,
}

@Serializable
enum class NavigationLayoutMode {
    ADAPTIVE,
    TOP_TABS,
    BOTTOM_BAR,
    MENU_DRIVEN,
}

/** Controls whether the Editor workspace uses 1 or 2 columns across Modern and Classic Win32. */
@Serializable
enum class EditorColumnLayout {
    ADAPTIVE,
    SINGLE_COLUMN,
    TWO_COLUMNS,
}

const val EDITOR_TWO_COLUMN_BREAKPOINT_DP: Float = 840f
const val DEFAULT_WIN32_EDITOR_SPLIT_FRACTION: Float = 1.3f / 2.3f
const val DEFAULT_MODERN_EDITOR_SPLIT_FRACTION: Float = 1.35f / 2.35f
const val EDITOR_SPLIT_SOFT_LOW: Float = 0.25f
const val EDITOR_SPLIT_SOFT_HIGH: Float = 0.75f
const val EDITOR_SPLIT_MIN_DRAG_FRACTION: Float = 0.05f
const val EDITOR_SPLIT_MAX_DRAG_FRACTION: Float = 0.95f
const val EDITOR_SPLIT_DETENT_OVERSHOOT: Float = 0.08f

/** Unified adaptive two-column resolution shared by Modern and Classic Win32 skins. */
fun resolveEditorTwoColumn(layout: EditorColumnLayout, widthDp: Float): Boolean = when (layout) {
    EditorColumnLayout.ADAPTIVE -> widthDp >= EDITOR_TWO_COLUMN_BREAKPOINT_DP
    EditorColumnLayout.SINGLE_COLUMN -> false
    EditorColumnLayout.TWO_COLUMNS -> true
}

/** Result of advancing the draggable Editor column splitter across the soft edge thresholds. */
sealed interface EditorSplitDragResult {
    data class SplitUpdate(
        val displayFraction: Float,
        val rawFraction: Float,
        val stuckAtEdge: Boolean,
        val inCollapseZone: Boolean = stuckAtEdge,
    ) : EditorSplitDragResult

    data object CollapseToSingleColumn : EditorSplitDragResult
}

/**
 * Advances the Editor column split continuously across the workspace.
 * When dragged past the 25% threshold ([EDITOR_SPLIT_SOFT_LOW] / [EDITOR_SPLIT_SOFT_HIGH]),
 * [EditorSplitDragResult.SplitUpdate.inCollapseZone] is set to true to show collapse feedback,
 * while continuing to move the divider smoothly without blocking. Snapping to
 * [EditorColumnLayout.SINGLE_COLUMN] happens on release via [resolveEditorSplitRelease].
 */
fun stepEditorSplitDrag(currentRaw: Float, deltaFraction: Float): EditorSplitDragResult.SplitUpdate {
    val raw = (currentRaw + deltaFraction).coerceIn(EDITOR_SPLIT_MIN_DRAG_FRACTION, EDITOR_SPLIT_MAX_DRAG_FRACTION)
    val inCollapseZone = raw < EDITOR_SPLIT_SOFT_LOW || raw > EDITOR_SPLIT_SOFT_HIGH
    return EditorSplitDragResult.SplitUpdate(
        displayFraction = raw,
        rawFraction = raw,
        stuckAtEdge = inCollapseZone,
        inCollapseZone = inCollapseZone,
    )
}

/**
 * Resolves the final state of an Editor column split gesture upon release.
 * Snaps to [EditorSplitDragResult.CollapseToSingleColumn] if released in the collapse zone
 * (< 25% or > 75%), or commits the split fraction if released within the safe two-column range.
 */
fun resolveEditorSplitRelease(finalFraction: Float): EditorSplitDragResult =
    if (finalFraction < EDITOR_SPLIT_SOFT_LOW || finalFraction > EDITOR_SPLIT_SOFT_HIGH) {
        EditorSplitDragResult.CollapseToSingleColumn
    } else {
        EditorSplitDragResult.SplitUpdate(
            displayFraction = finalFraction,
            rawFraction = finalFraction,
            stuckAtEdge = false,
            inCollapseZone = false,
        )
    }

fun editorCollapsedToastMessage(isWin32: Boolean): String = if (isWin32) {
    "Switched to single-column layout. Re-enable two-column mode in the View menu."
} else {
    "Switched to single-column layout. Re-enable two-column mode in Settings."
}

enum class EditorTabPlacement {
    TOP,
    BOTTOM,
}

fun resolveEditorTabPlacement(
    layoutMode: NavigationLayoutMode,
    previousNonMenuLayoutMode: NavigationLayoutMode,
    windowWidthDp: Int,
): EditorTabPlacement = when (layoutMode) {
    NavigationLayoutMode.TOP_TABS -> EditorTabPlacement.TOP
    NavigationLayoutMode.BOTTOM_BAR -> EditorTabPlacement.BOTTOM
    NavigationLayoutMode.MENU_DRIVEN -> {
        if (previousNonMenuLayoutMode == NavigationLayoutMode.TOP_TABS) {
            EditorTabPlacement.TOP
        } else {
            EditorTabPlacement.BOTTOM
        }
    }
    NavigationLayoutMode.ADAPTIVE -> {
        if (windowWidthDp < 600) {
            EditorTabPlacement.BOTTOM
        } else {
            EditorTabPlacement.TOP
        }
    }
}

@Serializable
enum class DiagnosticOverlayMode {
    FEATHERED,
    HARD_CUT,
    WEIGHT_HEATMAP,
}

@Serializable
enum class InterrogationState {
    WAITING,
    PROCESSING,
    DONE,
    CANCELLED,
    FAULTED,
    PARTIAL,
}

sealed interface FrankenTileError {
    data class Network(val message: String) : FrankenTileError
    data class BadRequest(
        val message: String,
        val fieldErrors: Map<String, String> = emptyMap(),
    ) : FrankenTileError
    data class RateLimited(val retryAfterMs: Long) : FrankenTileError
    data object InvalidApiKey : FrankenTileError
    data object InsufficientKudos : FrankenTileError
    data class NoActiveWorkers(val model: String) : FrankenTileError
    data class InvalidDimensions(val reason: String) : FrankenTileError
    data class InvalidEndpointUrl(val reason: String) : FrankenTileError
    data class WorkerFaulted(val message: String) : FrankenTileError
    data object TaskExpired : FrankenTileError
    data object DecodeFailed : FrankenTileError
    data object StorageFull : FrankenTileError
    data object CorsOrBlockedHint : FrankenTileError
    data object Cancelled : FrankenTileError
}

fun FrankenTileError.toReadableMessage(): String = when (this) {
    is FrankenTileError.Network -> "Network error: $message"
    is FrankenTileError.BadRequest -> {
        val details = fieldErrors.entries.joinToString("; ") { (field, reason) -> "$field: $reason" }
        if (details.isNotEmpty()) {
            "Bad request: $message ($details)"
        } else {
            "Bad request: $message"
        }
    }
    is FrankenTileError.RateLimited -> "Rate limited. Waiting ${(retryAfterMs + 999L) / 1_000L}s before retrying."
    FrankenTileError.InvalidApiKey -> "Invalid API key. Check Settings or clear the key to use anonymous access."
    FrankenTileError.InsufficientKudos -> "Insufficient kudos for this request."
    is FrankenTileError.NoActiveWorkers -> "No active workers available for model '$model'."
    is FrankenTileError.InvalidDimensions -> "Invalid tile dimensions: $reason"
    is FrankenTileError.InvalidEndpointUrl -> "Invalid endpoint URL: $reason"
    is FrankenTileError.WorkerFaulted -> "Worker faulted: $message"
    FrankenTileError.TaskExpired -> "The AI Horde task expired (20-minute TTL). Retry the tile."
    FrankenTileError.DecodeFailed -> "Could not decode image bytes."
    FrankenTileError.StorageFull -> "Local storage is full. Purge unused cache in Settings."
    FrankenTileError.CorsOrBlockedHint -> "Request blocked or CORS error. Check browser extensions or custom endpoint URL."
    FrankenTileError.Cancelled -> "Job cancelled. Any returned partial results were saved locally."
}
