// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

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

    @Serializable(with = Img2ImgSerializer::class)
    data class Img2Img(
        val models: List<String> = listOf(DEFAULT_MODEL),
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
            require(cfgScale.isFinite() && cfgScale >= 0f) { "cfgScale must be non-negative" }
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

        /** Primary selected model name, or empty string when using Horde auto selection. */
        val model: String get() = effectiveModels().firstOrNull().orEmpty()

        /** Normalized, trimmed, deduplicated list of selected model names. Empty means Horde auto fallback. */
        fun effectiveModels(): List<String> = normalizeModelList(models)

        fun withModels(selected: List<String>): Img2Img = copy(models = normalizeModelList(selected))

        fun formatModelsSummary(): String {
            val active = effectiveModels()
            return when (active.size) {
                0 -> "Auto (any i2i model)"
                1 -> active.first()
                else -> "${active.size} selected · ${active.first()}…"
            }
        }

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
            const val DEFAULT_MODEL = "stable_diffusion"
            const val MIN_HIRES_FIX_DENOISING_STRENGTH = 0.01f
            const val MAX_HIRES_FIX_DENOISING_STRENGTH = 1.0f

            fun normalizeModelList(raw: List<String>): List<String> =
                raw.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        }
    }
}

@Serializable
@SerialName("net.hordeslop.frankentile.core.model.UpscaleModeConfig.Img2Img")
private data class Img2ImgSurrogate(
    val models: List<String>? = null,
    val model: String? = null,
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
)

internal object Img2ImgSerializer : KSerializer<UpscaleModeConfig.Img2Img> {
    override val descriptor: SerialDescriptor = Img2ImgSurrogate.serializer().descriptor

    override fun serialize(encoder: Encoder, value: UpscaleModeConfig.Img2Img) {
        encoder.encodeSerializableValue(
            Img2ImgSurrogate.serializer(),
            Img2ImgSurrogate(
                models = value.effectiveModels(),
                model = null,
                prompt = value.prompt,
                negativePrompt = value.negativePrompt,
                denoisingStrength = value.denoisingStrength,
                steps = value.steps,
                cfgScale = value.cfgScale,
                sharedSeed = value.sharedSeed,
                useSharedSeed = value.useSharedSeed,
                inlinePostProcessing = value.inlinePostProcessing,
                inlineUpscaleFactor = value.inlineUpscaleFactor,
                inlineUpscaler = value.inlineUpscaler,
                hiresFix = value.hiresFix,
                hiresFixDenoisingStrength = value.hiresFixDenoisingStrength,
                nsfw = value.nsfw,
                censorNsfw = value.censorNsfw,
                preUpscale = value.preUpscale,
                unsharpMask = value.unsharpMask,
            ),
        )
    }

    override fun deserialize(decoder: Decoder): UpscaleModeConfig.Img2Img {
        val raw = decoder.decodeSerializableValue(Img2ImgSurrogate.serializer())
        val resolvedModels = when {
            raw.models != null -> UpscaleModeConfig.Img2Img.normalizeModelList(raw.models)
            !raw.model.isNullOrBlank() -> listOf(raw.model.trim())
            else -> listOf(UpscaleModeConfig.Img2Img.DEFAULT_MODEL)
        }
        return UpscaleModeConfig.Img2Img(
            models = resolvedModels,
            prompt = raw.prompt,
            negativePrompt = raw.negativePrompt,
            denoisingStrength = raw.denoisingStrength,
            steps = raw.steps,
            cfgScale = raw.cfgScale,
            sharedSeed = raw.sharedSeed,
            useSharedSeed = raw.useSharedSeed,
            inlinePostProcessing = raw.inlinePostProcessing,
            inlineUpscaleFactor = raw.inlineUpscaleFactor,
            inlineUpscaler = raw.inlineUpscaler,
            hiresFix = raw.hiresFix,
            hiresFixDenoisingStrength = raw.hiresFixDenoisingStrength,
            nsfw = raw.nsfw,
            censorNsfw = raw.censorNsfw,
            preUpscale = raw.preUpscale,
            unsharpMask = raw.unsharpMask,
        )
    }
}
