// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.model

import kotlinx.serialization.Serializable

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
    val tileCount: Int = 1,
    val resplitApplied: Boolean = false,
    val workerMaxDimension: Int? = null,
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
    val visualStyle: VisualStyle = VisualStyle.MODERN,
    val materialPaletteVariant: MaterialPaletteVariant = MaterialPaletteVariant.DEFAULT,
    val contrastLevel: ContrastLevel = ContrastLevel.DEFAULT,
    val seedColorArgb: Long = DEFAULT_SEED_COLOR_ARGB,
    val useDynamicColor: Boolean = false,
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
    val editorColumnLayout: EditorColumnLayout = EditorColumnLayout.ADAPTIVE,
    val editorSplitFraction: Float? = null,
    val previousNonMenuLayoutMode: NavigationLayoutMode = NavigationLayoutMode.BOTTOM_BAR,
    val showHistoryThumbnails: Boolean = true,
    val saveLocationMode: SaveLocationMode = SaveLocationMode.DOWNLOADS_SUBDIR,
    val customSaveUri: String? = null,
    val createNoMediaFile: Boolean = false,
    val iosSaveToPhotos: Boolean = false,
) {
    init {
        require(maxConcurrentTiles in MIN_CONCURRENT_TILES..MAX_CONCURRENT_TILES) {
            "maxConcurrentTiles must be in $MIN_CONCURRENT_TILES..$MAX_CONCURRENT_TILES"
        }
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
        const val MIN_CONCURRENT_TILES = 1
        const val DEFAULT_CONCURRENT_TILES = 2
        const val MAX_CONCURRENT_TILES_SLIDER = 20
        const val MAX_CONCURRENT_TILES = 30
    }
}
