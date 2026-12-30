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
