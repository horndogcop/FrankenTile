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

/**
 * Active AI Horde Alchemist upscalers synced with `Haidra-Org/AI-Horde/horde/consts.py`.
 * `4x_NMKD_Superscale_SP` appears in `esrgan.json` with `"available": false` and is
 * intentionally excluded until active server support returns.
 */
@Serializable
enum class AlchemistUpscaler(
    val apiName: String,
    val scaleFactor: Int,
) {
    REAL_ESRGAN_X4_PLUS("RealESRGAN_x4plus", 4),
    REAL_ESRGAN_X2_PLUS("RealESRGAN_x2plus", 2),
    REAL_ESRGAN_X4_ANIME_6B("RealESRGAN_x4plus_anime_6B", 4),
    NMKD_SIAX("NMKD_Siax", 4),
    ANIME_SHARP_4X("4x_AnimeSharp", 4),
    NOMOS_8K_SC_4X("4xNomos8kSC", 4),
    LSDIR_PLUS_4X("4xLSDIRplus", 4),
    NOMOS_WEB_PHOTO_REAL_PLKSR_4X("4xNomosWebPhoto_RealPLKSR", 4),
    NOMOS2_REAL_PLKSR_DYSAMPLE_4X("4xNomos2_realplksr_dysample", 4),
    NOMOS2_HQ_DAT2_4X("4xNomos2_hq_dat2", 4),
    MODERN_SPANIMATION_V1_2X("2xModernSpanimationV1", 2),
}

@Serializable
enum class AlchemistExtraForm(val apiName: String) {
    GFPGAN("GFPGAN"),
    GFPGAN_V1_3("GFPGANv1.3"),
    CODE_FORMERS("CodeFormers"),
    RESTORE_FORMER("RestoreFormer"),
    STRIP_BACKGROUND("strip_background"),
}

@Serializable
enum class ScaleMismatchStrategy {
    /** Resize the pre-upscaled image to the i2i target dimensions before Pass 2. */
    RESIZE_BEFORE_I2I,
    /** Run img2img at native pre-upscaled dimensions (when within 2048px) and resize afterward. */
    I2I_AT_NATIVE_THEN_RESIZE,
    /** Send the pre-upscaled tile directly and let the server resize in latent space. */
    SERVER_LATENT_RESIZE,
}

@Serializable
enum class LocalResizeFilter(
    val displayName: String,
    val isPixelArt: Boolean = false,
    val supportedFactors: List<Int> = emptyList(),
) {
    NEAREST("Nearest Neighbor", isPixelArt = true),
    BILINEAR("Bilinear"),
    BICUBIC_CATMULL_ROM("Bicubic (Catmull-Rom)"),
    BICUBIC_MITCHELL_NETRAVALI("Bicubic (Mitchell-Netravali)"),
    LANCZOS2("Lanczos-2"),
    LANCZOS3("Lanczos-3"),
    NOHALO("NoHalo (Robidoux)"),
    LOHALO("LoHalo (Robidoux EWA)"),
    EPX("EPX (Scale2x)", isPixelArt = true, supportedFactors = listOf(2)),
    HQX("HQx", isPixelArt = true, supportedFactors = listOf(2, 3, 4)),
    XBRZ("xBRZ", isPixelArt = true, supportedFactors = listOf(2, 3, 4, 5, 6)),
    EDGE_DIRECTED_INTERPOLATION("Edge-Directed Interpolation (NEDI)"),
}

@Serializable
data class UnsharpMaskConfig(
    val enabled: Boolean = false,
    val amount: Float = 0.5f,
    val radiusPx: Float = 1.0f,
    val threshold: Int = 4,
    val luminanceOnly: Boolean = true,
) {
    init {
        require(amount.isFinite() && amount in MIN_AMOUNT..MAX_AMOUNT) {
            "amount must be in $MIN_AMOUNT..$MAX_AMOUNT"
        }
        require(radiusPx.isFinite() && radiusPx in MIN_RADIUS_PX..MAX_RADIUS_PX) {
            "radiusPx must be in $MIN_RADIUS_PX..$MAX_RADIUS_PX"
        }
        require(threshold in MIN_THRESHOLD..MAX_THRESHOLD) {
            "threshold must be in $MIN_THRESHOLD..$MAX_THRESHOLD"
        }
    }

    companion object {
        const val MIN_AMOUNT = 0.0f
        const val MAX_AMOUNT = 2.0f
        const val MIN_RADIUS_PX = 0.5f
        const val MAX_RADIUS_PX = 5.0f
        const val MIN_THRESHOLD = 0
        const val MAX_THRESHOLD = 32
    }
}

@Serializable
sealed interface PreUpscaleConfig {
    /** Skip local/remote pre-upscaling and rely on server latent resizing. */
    @Serializable
    data object None : PreUpscaleConfig

    @Serializable
    data class Local(
        val filter: LocalResizeFilter = LocalResizeFilter.BICUBIC_CATMULL_ROM,
        val pixelArtScale: Int = 2,
        val mismatchStrategy: ScaleMismatchStrategy = ScaleMismatchStrategy.RESIZE_BEFORE_I2I,
        val reconcileFilter: LocalResizeFilter = LocalResizeFilter.BICUBIC_CATMULL_ROM,
    ) : PreUpscaleConfig {
        init {
            require(pixelArtScale in 2..6) { "pixelArtScale must be in 2..6" }
        }
    }

    @Serializable
    data class RemoteAlchemist(
        val upscaler: AlchemistUpscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS,
        val extraForms: List<AlchemistExtraForm> = emptyList(),
        val mismatchStrategy: ScaleMismatchStrategy = ScaleMismatchStrategy.RESIZE_BEFORE_I2I,
        val reconcileFilter: LocalResizeFilter = LocalResizeFilter.BICUBIC_CATMULL_ROM,
    ) : PreUpscaleConfig
}

/**
 * Builds a deterministic, order-independent cache key for a remote Alchemist Pass-1 artifact.
 * Duplicate or reordered [extraForms] collapse to the same key.
 */
fun preUpscaleCacheKey(
    jobId: JobId,
    scope: String,
    upscaler: AlchemistUpscaler,
    extraForms: List<AlchemistExtraForm>,
): String {
    val normalizedForms = extraForms
        .map { it.apiName }
        .distinct()
        .sorted()
        .joinToString(",")
        .ifEmpty { "none" }
    return "job/${jobId.value}/preupscale/$scope/${upscaler.apiName}/$normalizedForms"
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

@Serializable
sealed interface UpscaleModeConfig {
    val scaleFactor: Double

    @Serializable
    data class Alchemist(
        val upscaler: AlchemistUpscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS,
        val extraForms: List<AlchemistExtraForm> = emptyList(),
        val finalResizeWidth: Int? = null,
        val finalResizeHeight: Int? = null,
        val targetScaleFactor: Double? = null,
    ) : UpscaleModeConfig {
        init {
            require(finalResizeWidth == null || finalResizeWidth > 0) { "finalResizeWidth must be positive" }
            require(finalResizeHeight == null || finalResizeHeight > 0) { "finalResizeHeight must be positive" }
            require(
                targetScaleFactor == null ||
                    (targetScaleFactor.isFinite() && targetScaleFactor in AppSettings.MIN_SCALE_FACTOR..AppSettings.MAX_SCALE_FACTOR),
            ) {
                "targetScaleFactor must be between ${AppSettings.MIN_SCALE_FACTOR} and ${AppSettings.MAX_SCALE_FACTOR}"
            }
        }

        override val scaleFactor: Double get() = targetScaleFactor ?: upscaler.scaleFactor.toDouble()
    }

    @Serializable
    data class Img2Img(
        val model: String = "stable_diffusion",
        val prompt: String = "",
        val negativePrompt: String = "",
        val denoisingStrength: Float = 0.35f,
        val steps: Int = 20,
        val cfgScale: Float = 7.0f,
        val sharedSeed: String = "",
        val useSharedSeed: Boolean = true,
        val inlinePostProcessing: List<String> = emptyList(),
        val inlineUpscaleFactor: Double = 1.0,
        val inlineUpscaler: AlchemistUpscaler? = null,
        val hiresFix: Boolean = false,
        val hiresFixDenoisingStrength: Float? = null,
        val nsfw: Boolean = false,
        val censorNsfw: Boolean = true,
        val preUpscale: PreUpscaleConfig = PreUpscaleConfig.Local(),
        val unsharpMask: UnsharpMaskConfig = UnsharpMaskConfig(),
    ) : UpscaleModeConfig {
        init {
            require(denoisingStrength in 0f..1f) { "denoisingStrength must be in 0..1" }
            require(steps > 0) { "steps must be positive" }
            require(cfgScale > 0f) { "cfgScale must be positive" }
            require(
                hiresFixDenoisingStrength == null ||
                    (hiresFixDenoisingStrength.isFinite() &&
                        hiresFixDenoisingStrength in MIN_HIRES_FIX_DENOISING_STRENGTH..MAX_HIRES_FIX_DENOISING_STRENGTH),
            ) {
                "hiresFixDenoisingStrength must be in $MIN_HIRES_FIX_DENOISING_STRENGTH..$MAX_HIRES_FIX_DENOISING_STRENGTH"
            }
            require(!(nsfw && censorNsfw)) { "nsfw and censorNsfw are mutually exclusive and cannot both be true" }
            require(
                inlineUpscaleFactor.isFinite() &&
                    inlineUpscaleFactor in AppSettings.MIN_SCALE_FACTOR..AppSettings.MAX_SCALE_FACTOR,
            ) {
                "inlineUpscaleFactor must be between ${AppSettings.MIN_SCALE_FACTOR} and ${AppSettings.MAX_SCALE_FACTOR}"
            }
        }

        override val scaleFactor: Double get() = inlineUpscaleFactor

        fun effectivePostProcessing(): List<String> = buildList {
            inlineUpscaler?.apiName?.let(::add)
            for (entry in inlinePostProcessing) {
                val clean = entry.trim()
                if (clean.isNotEmpty() && clean !in this) {
                    add(clean)
                }
            }
        }

        fun withNsfw(enabled: Boolean): Img2Img = if (enabled) {
            copy(nsfw = true, censorNsfw = false)
        } else {
            copy(nsfw = false)
        }

        fun withCensorNsfw(enabled: Boolean): Img2Img = if (enabled) {
            copy(nsfw = false, censorNsfw = true)
        } else {
            copy(censorNsfw = false)
        }

        companion object {
            const val MIN_HIRES_FIX_DENOISING_STRENGTH = 0.01f
            const val MAX_HIRES_FIX_DENOISING_STRENGTH = 1.0f
        }
    }
}

@Serializable
data class TileConfig(
    val tileSize: Int = 512,
    val overlap: Int = 64,
    val scaleFactor: Double = 4.0,
    val edgePaddingMode: EdgePaddingMode = EdgePaddingMode.MIRROR_REFLECT,
    val featherCurve: FeatherCurve = FeatherCurve.COSINE,
    val featherWidthPx: Int = 64,
    val colorMatchMode: ColorMatchMode = ColorMatchMode.LINEAR_GAIN_OFFSET,
    val colorMatchClamp: Float = 0.15f,
    val uploadFormat: UploadFormat = UploadFormat.PNG,
    val uploadQuality: Int = 92,
    val stripTransparentRgb: Boolean = true,
) {
    init {
        require(tileSize >= 64 && tileSize % 64 == 0) { "tileSize must be a positive multiple of 64" }
        require(overlap >= 0 && overlap < tileSize / 2) { "overlap must be in [0, tileSize / 2)" }
        require(scaleFactor.isFinite() && scaleFactor in AppSettings.MIN_SCALE_FACTOR..AppSettings.MAX_SCALE_FACTOR) {
            "scaleFactor must be between ${AppSettings.MIN_SCALE_FACTOR} and ${AppSettings.MAX_SCALE_FACTOR}"
        }
        require(featherWidthPx >= 0) { "featherWidthPx must be non-negative" }
        require(colorMatchClamp in 0f..1f) { "colorMatchClamp must be in 0..1" }
        require(uploadQuality in 1..100) { "uploadQuality must be in 1..100" }
    }

    val stride: Int get() = tileSize - overlap
}

@Serializable
data class TileRect(
    val id: TileId,
    val col: Int,
    val row: Int,
    val srcX: Int,
    val srcY: Int,
    val srcWidth: Int,
    val srcHeight: Int,
    val padLeft: Int,
    val padTop: Int,
    val padRight: Int,
    val padBottom: Int,
    val targetX: Int,
    val targetY: Int,
    val targetWidth: Int,
    val targetHeight: Int,
    val requestWidth: Int = 0,
    val requestHeight: Int = 0,
) {
    val paddedWidth: Int get() = srcWidth + padLeft + padRight
    val paddedHeight: Int get() = srcHeight + padTop + padBottom
    val effectiveRequestWidth: Int get() = if (requestWidth > 0) requestWidth else targetWidth
    val effectiveRequestHeight: Int get() = if (requestHeight > 0) requestHeight else targetHeight
}

@Serializable
data class TilePlan(
    val sourceWidth: Int,
    val sourceHeight: Int,
    val outputWidth: Int,
    val outputHeight: Int,
    val cols: Int,
    val rows: Int,
    val config: TileConfig,
    val tiles: List<TileRect>,
) {
    val totalTiles: Int get() = tiles.size
}

@Serializable
data class TileOverride(
    val seed: String? = null,
    val denoisingStrength: Float? = null,
    val upscaler: AlchemistUpscaler? = null,
)

@Serializable
enum class JobStatus {
    IDLE,
    PLANNING,
    RUNNING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED,
}

@Serializable
enum class TileStatus {
    QUEUED,
    SUBMITTING,
    PENDING,
    DOWNLOADING,
    COMPLETED,
    BLENDED,
    FAILED,
    CANCELLED,
}

@Serializable
data class ExportConfig(
    val format: ExportFormat = ExportFormat.PNG,
    val quality: Int = 92,
    val stripMetadata: Boolean = true,
) {
    init {
        require(quality in 1..100) { "quality must be in 1..100" }
    }
}

/**
 * Provenance metadata embedded into exported images in the background.
 * Contains only allow-listed app, filename, and pipeline parameters (never API keys or secrets).
 */
@Serializable
data class ExportMetadata(
    val software: String = DEFAULT_SOFTWARE,
    val originalFileName: String? = null,
    val jobTitle: String? = null,
    val settingsJson: String? = null,
) {
    val description: String
        get() = buildString {
            append(software)
            val src = originalFileName?.takeIf { it.isNotBlank() }
            if (src != null) {
                append(" - Source: ")
                append(src)
            }
        }

    companion object {
        const val DEFAULT_SOFTWARE = "FrankenTile ${FrankenTileBuildInfo.APP_VERSION}"
    }
}

/**
 * Escapes a string as a JSON literal body while encoding non-ASCII code units as `\uXXXX`
 * so the result is valid JSON and strictly ASCII-safe for EXIF UserComment fields.
 */
fun escapeJsonAscii(value: String): String = buildString(value.length + 8) {
    for (ch in value) {
        when (ch) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> {
                val code = ch.code
                if (code < 0x20 || code > 0x7E) {
                    append("\\u")
                    append(code.toString(16).padStart(4, '0'))
                } else {
                    append(ch)
                }
            }
        }
    }
}

/** Builds a compact ASCII-safe JSON summary of pipeline and tiling settings without secrets. */
fun buildExportSettingsJson(
    mode: UpscaleModeConfig,
    tileConfig: TileConfig,
    originalFileName: String? = null,
    jobTitle: String? = null,
    software: String = ExportMetadata.DEFAULT_SOFTWARE,
): String {
    val fields = mutableListOf<Pair<String, String>>()
    fun putStr(key: String, value: String?) {
        if (value != null) fields.add(key to "\"${escapeJsonAscii(value)}\"")
    }
    fun putRaw(key: String, value: String) {
        fields.add(key to value)
    }

    putStr("software", software)
    putStr("originalFileName", originalFileName?.takeIf { it.isNotBlank() })
    putStr("jobTitle", jobTitle?.takeIf { it.isNotBlank() })

    when (mode) {
        is UpscaleModeConfig.Alchemist -> {
            putStr("mode", "alchemist")
            putStr("upscaler", mode.upscaler.apiName)
            if (mode.extraForms.isNotEmpty()) {
                val forms = mode.extraForms.joinToString(",") { "\"${escapeJsonAscii(it.apiName)}\"" }
                putRaw("extraForms", "[$forms]")
            }
            mode.finalResizeWidth?.let { putRaw("finalResizeWidth", it.toString()) }
            mode.finalResizeHeight?.let { putRaw("finalResizeHeight", it.toString()) }
            mode.targetScaleFactor?.let { putRaw("targetScaleFactor", it.toString()) }
        }
        is UpscaleModeConfig.Img2Img -> {
            putStr("mode", "img2img")
            putStr("model", mode.model)
            if (mode.prompt.isNotBlank()) putStr("prompt", mode.prompt)
            if (mode.negativePrompt.isNotBlank()) putStr("negativePrompt", mode.negativePrompt)
            putRaw("denoisingStrength", mode.denoisingStrength.toString())
            putRaw("steps", mode.steps.toString())
            putRaw("cfgScale", mode.cfgScale.toString())
            if (mode.sharedSeed.isNotBlank()) putStr("sharedSeed", mode.sharedSeed)
            putRaw("useSharedSeed", mode.useSharedSeed.toString())
            mode.inlineUpscaler?.let { putStr("inlineUpscaler", it.apiName) }
            putRaw("inlineUpscaleFactor", mode.inlineUpscaleFactor.toString())
            putRaw("hiresFix", mode.hiresFix.toString())
            when (val pre = mode.preUpscale) {
                PreUpscaleConfig.None -> putStr("preUpscale", "none")
                is PreUpscaleConfig.Local -> putStr("preUpscale", "local:${pre.filter.name}")
                is PreUpscaleConfig.RemoteAlchemist -> putStr("preUpscale", "alchemist:${pre.upscaler.apiName}")
            }
        }
    }

    putRaw("tileSize", tileConfig.tileSize.toString())
    putRaw("overlap", tileConfig.overlap.toString())
    putRaw("scaleFactor", tileConfig.scaleFactor.toString())
    putStr("edgePaddingMode", tileConfig.edgePaddingMode.name)
    putStr("featherCurve", tileConfig.featherCurve.name)
    putRaw("featherWidthPx", tileConfig.featherWidthPx.toString())
    putStr("colorMatchMode", tileConfig.colorMatchMode.name)
    putRaw("colorMatchClamp", tileConfig.colorMatchClamp.toString())

    return fields.joinToString(prefix = "{", postfix = "}", separator = ",") { (k, v) -> "\"$k\":$v" }
}

@Serializable
data class RateLimitState(
    val limit: Int? = null,
    val remaining: Int? = null,
    val resetEpochSeconds: Long? = null,
    val retryAfterSeconds: Long? = null,
)

@Serializable
data class HordeModelRequirements(
    val minSteps: Int? = null,
    val maxSteps: Int? = null,
    val cfgScale: Float? = null,
    val minCfgScale: Float? = null,
    val maxCfgScale: Float? = null,
    val clipSkip: Int? = null,
    val samplers: List<String> = emptyList(),
    val schedulers: List<String> = emptyList(),
)

@Serializable
data class HordeModelInfo(
    val name: String,
    val workerCount: Int,
    val queued: Float = 0f,
    val etaSeconds: Int = 0,
    val baseline: String? = null,
    val style: String? = null,
    val nsfw: Boolean = false,
    val inpaintingOnly: Boolean = false,
    val supportsImg2Img: Boolean = true,
    val nativeResolution: Int? = null,
    val requirements: HordeModelRequirements? = null,
)

@Serializable
data class ActiveGenerations(
    val text: List<String> = emptyList(),
    val image: List<String> = emptyList(),
    val alchemy: List<String> = emptyList(),
)

@Serializable
data class UserQuota(
    val username: String? = null,
    val kudos: Double = 0.0,
    val evaluatingKudos: Double = 0.0,
    val concurrency: Int = 1,
    val sharedKeyIds: List<String> = emptyList(),
    val activeGenerations: ActiveGenerations = ActiveGenerations(),
)

@Serializable
data class DryRunEstimate(
    val kudos: Double,
    val resolvedModel: String?,
    val resolvedWidth: Int?,
    val resolvedHeight: Int?,
)

@Serializable
data class AppSettings(
    val hordeBaseUrl: String = DEFAULT_HORDE_BASE_URL,
    val trustedWorkers: Boolean = false,
    val slowWorkers: Boolean = true,
    val maxConcurrentTiles: Int = 2,
    val minPollIntervalMs: Long = 2_000L,
    val maxPollIntervalMs: Long = 15_000L,
    val autoRetryCount: Int = 2,
    val keepScreenAwake: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val navigationLayoutMode: NavigationLayoutMode = NavigationLayoutMode.ADAPTIVE,
    val defaultTileConfig: TileConfig = TileConfig(),
    val defaultExportConfig: ExportConfig = ExportConfig(),
    val hasInteractedWithApiKey: Boolean = false,
    val rememberLastSettings: Boolean = true,
    val lastTileConfig: TileConfig? = null,
    val lastModeConfig: UpscaleModeConfig? = null,
    val lastPrompt: String = "",
    val lastNegativePrompt: String = "",
    val pinJobControlsToBottom: Boolean = false,
    val editorTabbedLayout: Boolean = false,
    val previousNonMenuLayoutMode: NavigationLayoutMode = NavigationLayoutMode.BOTTOM_BAR,
    val showHistoryThumbnails: Boolean = true,
    val saveLocationMode: SaveLocationMode = SaveLocationMode.DOWNLOADS_SUBDIR,
    val customSaveUri: String? = null,
    val createNoMediaFile: Boolean = false,
    val iosSaveToPhotos: Boolean = false,
) {
    init {
        require(maxConcurrentTiles >= 1) { "maxConcurrentTiles must be at least 1" }
        require(minPollIntervalMs >= 100L) { "minPollIntervalMs must be at least 100ms" }
        require(maxPollIntervalMs >= minPollIntervalMs) { "maxPollIntervalMs must be >= minPollIntervalMs" }
        require(autoRetryCount in 0..5) { "autoRetryCount must be in 0..5" }
    }

    fun resolveInitialMode(): UpscaleModeConfig = if (rememberLastSettings) {
        when (val saved = lastModeConfig) {
            null -> UpscaleModeConfig.Alchemist()
            is UpscaleModeConfig.Alchemist -> saved
            is UpscaleModeConfig.Img2Img -> saved.copy(
                prompt = saved.prompt.ifEmpty { lastPrompt },
                negativePrompt = saved.negativePrompt.ifEmpty { lastNegativePrompt },
            )
        }
    } else {
        UpscaleModeConfig.Alchemist()
    }

    fun resolveInitialTileConfig(mode: UpscaleModeConfig = resolveInitialMode()): TileConfig {
        val base = if (rememberLastSettings) (lastTileConfig ?: defaultTileConfig) else defaultTileConfig
        return base.copy(scaleFactor = mode.scaleFactor)
    }

    fun rememberingEditorConfig(mode: UpscaleModeConfig, tileConfig: TileConfig): AppSettings {
        if (!rememberLastSettings) return this
        val safeTile = tileConfig.copy(scaleFactor = mode.scaleFactor)
        return when (mode) {
            is UpscaleModeConfig.Alchemist -> copy(
                lastModeConfig = mode,
                lastTileConfig = safeTile,
            )
            is UpscaleModeConfig.Img2Img -> copy(
                lastModeConfig = mode,
                lastTileConfig = safeTile,
                lastPrompt = mode.prompt,
                lastNegativePrompt = mode.negativePrompt,
            )
        }
    }

    fun withNavigationLayoutMode(mode: NavigationLayoutMode): AppSettings {
        val nextPrevious = if (mode == NavigationLayoutMode.TOP_TABS || mode == NavigationLayoutMode.BOTTOM_BAR) {
            mode
        } else {
            previousNonMenuLayoutMode
        }
        return copy(
            navigationLayoutMode = mode,
            previousNonMenuLayoutMode = nextPrevious,
        )
    }

    fun clearingRememberedEditorConfig(): AppSettings = copy(
        lastTileConfig = null,
        lastModeConfig = null,
        lastPrompt = "",
        lastNegativePrompt = "",
    )

    companion object {
        const val DEFAULT_HORDE_BASE_URL = "https://aihorde.net/api/v2"
        const val DEFAULT_MODEL_REFERENCE_URL = "https://models.aihorde.net"
        const val DEFAULT_CLIENT_AGENT = "FrankenTile:${FrankenTileBuildInfo.APP_VERSION}:https://github.com/horndogcop/frankentile"
        const val ANONYMOUS_API_KEY = "0000000000"
        const val I2I_DIMENSION_MULTIPLE = 64
        const val ALCHEMIST_SERVER_TILE_SIZE = 512
        const val MAX_I2I_INPUT_DIMENSION = 2048
        const val MAX_I2I_OUTPUT_DIMENSION = 4096
        const val MIN_SCALE_FACTOR = 0.25
        const val MAX_SCALE_FACTOR = 4.0
        const val MAX_ALCHEMIST_PIXELS = 3072 * 3072
        const val MAX_ALCHEMIST_SERVER_TILES = 255
    }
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
