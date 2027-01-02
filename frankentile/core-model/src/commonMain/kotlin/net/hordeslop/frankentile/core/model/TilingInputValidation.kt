// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.model

enum class ConfigFeedbackSeverity {
    NONE,
    WARNING,
    ERROR,
}

data class TilingInputFeedback(
    val parsedValue: Int?,
    val isApplicable: Boolean,
    val severity: ConfigFeedbackSeverity,
    val message: String? = null,
)

const val OUTPUT_SCALE_SLIDER_MIN: Float = 0.5f
const val OUTPUT_SCALE_SLIDER_MAX: Float = 4.0f
const val OUTPUT_SCALE_SLIDER_STEP: Float = 0.25f
/** Interior stop count between 0.5x and 4.0x in 0.25x increments (14 intervals = 15 stops). */
const val OUTPUT_SCALE_SLIDER_STEPS: Int = 13

data class OutputScaleInputFeedback(
    val parsedValue: Double?,
    val isBlank: Boolean,
    val isApplicable: Boolean,
    val severity: ConfigFeedbackSeverity,
    val message: String? = null,
)

/** Snaps a slider float value to the nearest 0.25x stop in [0.5, 4.0]. */
fun snapOutputScaleSlider(raw: Float): Double {
    val clamped = raw.coerceIn(OUTPUT_SCALE_SLIDER_MIN, OUTPUT_SCALE_SLIDER_MAX)
    val index = kotlin.math.round((clamped - OUTPUT_SCALE_SLIDER_MIN) / OUTPUT_SCALE_SLIDER_STEP).toInt()
    val snapped = OUTPUT_SCALE_SLIDER_MIN + (index * OUTPUT_SCALE_SLIDER_STEP)
    return snapped.toDouble().coerceIn(OUTPUT_SCALE_SLIDER_MIN.toDouble(), OUTPUT_SCALE_SLIDER_MAX.toDouble())
}

/** Validates custom output scale input for both Alchemist (optional blank) and Img2Img modes. */
fun validateOutputScaleInput(
    rawText: String,
    allowBlank: Boolean = false,
    blankDescription: String? = null,
): OutputScaleInputFeedback {
    val trimmed = rawText.trim()
    if (trimmed.isEmpty()) {
        return if (allowBlank) {
            OutputScaleInputFeedback(
                parsedValue = null,
                isBlank = true,
                isApplicable = true,
                severity = ConfigFeedbackSeverity.NONE,
                message = blankDescription,
            )
        } else {
            OutputScaleInputFeedback(
                parsedValue = null,
                isBlank = true,
                isApplicable = false,
                severity = ConfigFeedbackSeverity.ERROR,
                message = "Enter a number between ${AppSettings.MIN_SCALE_FACTOR} and ${AppSettings.MAX_SCALE_FACTOR}.",
            )
        }
    }
    val parsed = trimmed.toDoubleOrNull()
    if (parsed == null || !parsed.isFinite() || parsed !in AppSettings.MIN_SCALE_FACTOR..AppSettings.MAX_SCALE_FACTOR) {
        return OutputScaleInputFeedback(
            parsedValue = parsed,
            isBlank = false,
            isApplicable = false,
            severity = ConfigFeedbackSeverity.ERROR,
            message = if (allowBlank) {
                "Enter a number between ${AppSettings.MIN_SCALE_FACTOR} and ${AppSettings.MAX_SCALE_FACTOR}, or leave blank for native scale."
            } else {
                "Enter a number between ${AppSettings.MIN_SCALE_FACTOR} and ${AppSettings.MAX_SCALE_FACTOR}."
            },
        )
    }
    return OutputScaleInputFeedback(
        parsedValue = parsed,
        isBlank = false,
        isApplicable = true,
        severity = ConfigFeedbackSeverity.NONE,
        message = null,
    )
}

const val IMG2IMG_STEPS_SLIDER_MIN: Int = 1
const val IMG2IMG_STEPS_SLIDER_MAX: Int = 50
const val IMG2IMG_STEPS_MAX_INPUT: Int = 100
/** Interior stops for integers 1..50 (49 intervals = 48 interior steps). */
const val IMG2IMG_STEPS_SLIDER_STEPS: Int = 48

const val IMG2IMG_CFG_MIN: Float = 0.0f
const val IMG2IMG_CFG_MAX: Float = 30.0f
const val IMG2IMG_CFG_STEP: Float = 0.5f

fun validateStepsInput(rawText: String): TilingInputFeedback {
    val trimmed = rawText.trim()
    val parsed = trimmed.toIntOrNull()
        ?: return TilingInputFeedback(
            parsedValue = null,
            isApplicable = false,
            severity = ConfigFeedbackSeverity.ERROR,
            message = "Enter a whole number ($IMG2IMG_STEPS_SLIDER_MIN–$IMG2IMG_STEPS_MAX_INPUT).",
        )
    if (parsed !in IMG2IMG_STEPS_SLIDER_MIN..IMG2IMG_STEPS_MAX_INPUT) {
        return TilingInputFeedback(
            parsedValue = parsed,
            isApplicable = false,
            severity = ConfigFeedbackSeverity.ERROR,
            message = "Steps must be between $IMG2IMG_STEPS_SLIDER_MIN and $IMG2IMG_STEPS_MAX_INPUT.",
        )
    }
    return if (parsed > IMG2IMG_STEPS_SLIDER_MAX) {
        TilingInputFeedback(
            parsedValue = parsed,
            isApplicable = true,
            severity = ConfigFeedbackSeverity.WARNING,
            message = "Above $IMG2IMG_STEPS_SLIDER_MAX steps increases kudos cost and queue time.",
        )
    } else {
        TilingInputFeedback(
            parsedValue = parsed,
            isApplicable = true,
            severity = ConfigFeedbackSeverity.NONE,
            message = null,
        )
    }
}

fun validateCfgScaleInput(rawText: String): OutputScaleInputFeedback {
    val trimmed = rawText.trim()
    val parsed = trimmed.toDoubleOrNull()
    if (parsed == null || !parsed.isFinite() || parsed < IMG2IMG_CFG_MIN.toDouble() || parsed > IMG2IMG_CFG_MAX.toDouble()) {
        return OutputScaleInputFeedback(
            parsedValue = parsed,
            isBlank = trimmed.isEmpty(),
            isApplicable = false,
            severity = ConfigFeedbackSeverity.ERROR,
            message = "0.0–30.0",
        )
    }
    val stepRemainder = kotlin.math.abs((parsed / IMG2IMG_CFG_STEP.toDouble()) - kotlin.math.round(parsed / IMG2IMG_CFG_STEP.toDouble()))
    if (stepRemainder > 1e-4) {
        return OutputScaleInputFeedback(
            parsedValue = parsed,
            isBlank = false,
            isApplicable = false,
            severity = ConfigFeedbackSeverity.ERROR,
            message = "Use 0.5 steps",
        )
    }
    return OutputScaleInputFeedback(
        parsedValue = parsed,
        isBlank = false,
        isApplicable = true,
        severity = ConfigFeedbackSeverity.NONE,
        message = null,
    )
}

/** Interior stop count for integer concurrent tile slider 1..20 (19 intervals = 18 interior steps). */
const val CONCURRENT_TILES_SLIDER_STEPS: Int = 18

fun validateMaxConcurrentTilesInput(rawText: String): TilingInputFeedback {
    val trimmed = rawText.trim()
    val parsed = trimmed.toIntOrNull()
        ?: return TilingInputFeedback(
            parsedValue = null,
            isApplicable = false,
            severity = ConfigFeedbackSeverity.ERROR,
            message = "Enter a whole number (${AppSettings.MIN_CONCURRENT_TILES}–${AppSettings.MAX_CONCURRENT_TILES}).",
        )
    if (parsed !in AppSettings.MIN_CONCURRENT_TILES..AppSettings.MAX_CONCURRENT_TILES) {
        return TilingInputFeedback(
            parsedValue = parsed,
            isApplicable = false,
            severity = ConfigFeedbackSeverity.ERROR,
            message = "Must be between ${AppSettings.MIN_CONCURRENT_TILES} and ${AppSettings.MAX_CONCURRENT_TILES}.",
        )
    }
    return if (parsed > AppSettings.MAX_CONCURRENT_TILES_SLIDER) {
        TilingInputFeedback(
            parsedValue = parsed,
            isApplicable = true,
            severity = ConfigFeedbackSeverity.WARNING,
            message = "Above ${AppSettings.MAX_CONCURRENT_TILES_SLIDER} concurrent tiles may hit AI Horde rate limits faster.",
        )
    } else {
        TilingInputFeedback(
            parsedValue = parsed,
            isApplicable = true,
            severity = ConfigFeedbackSeverity.NONE,
            message = null,
        )
    }
}

fun validateOverlapInput(rawText: String, tileSize: Int): TilingInputFeedback {
    val maxAllowed = ((tileSize / 2) - 1).coerceAtLeast(0)
    val trimmed = rawText.trim()
    val parsed = trimmed.toIntOrNull()
        ?: return TilingInputFeedback(
            parsedValue = null,
            isApplicable = false,
            severity = ConfigFeedbackSeverity.ERROR,
            message = "Enter a whole number in pixels (0–$maxAllowed px for ${tileSize}px tiles).",
        )
    if (parsed < 0) {
        return TilingInputFeedback(
            parsedValue = parsed,
            isApplicable = false,
            severity = ConfigFeedbackSeverity.ERROR,
            message = "Overlap cannot be negative.",
        )
    }
    if (parsed >= tileSize) {
        return TilingInputFeedback(
            parsedValue = parsed,
            isApplicable = false,
            severity = ConfigFeedbackSeverity.ERROR,
            message = "Overlap ($parsed px) must be smaller than tile size ($tileSize px) so tiling can advance.",
        )
    }
    if (parsed >= tileSize / 2) {
        return TilingInputFeedback(
            parsedValue = parsed,
            isApplicable = false,
            severity = ConfigFeedbackSeverity.ERROR,
            message = "Overlap ($parsed px) ≥ half tile size (${tileSize / 2} px) creates excessive overlap and cannot be planned.",
        )
    }
    if (parsed > tileSize / 3) {
        return TilingInputFeedback(
            parsedValue = parsed,
            isApplicable = true,
            severity = ConfigFeedbackSeverity.WARNING,
            message = "High overlap ($parsed px) increases tile count and kudos cost.",
        )
    }
    return TilingInputFeedback(
        parsedValue = parsed,
        isApplicable = true,
        severity = ConfigFeedbackSeverity.NONE,
        message = null,
    )
}

fun maxPlannableTileSize(mode: UpscaleModeConfig): Int = when (mode) {
    is UpscaleModeConfig.Alchemist -> 2048
    is UpscaleModeConfig.Img2Img -> {
        var best = AppSettings.I2I_DIMENSION_MULTIPLE
        var candidate = AppSettings.I2I_DIMENSION_MULTIPLE
        while (candidate <= AppSettings.MAX_I2I_INPUT_DIMENSION) {
            if (img2ImgLimitError(candidate, mode) == null) {
                best = candidate
            }
            candidate += AppSettings.I2I_DIMENSION_MULTIPLE
        }
        best
    }
}

fun validateTileSizeInput(rawText: String, mode: UpscaleModeConfig): TilingInputFeedback {
    val trimmed = rawText.trim()
    val parsed = trimmed.toIntOrNull()
        ?: return TilingInputFeedback(
            parsedValue = null,
            isApplicable = false,
            severity = ConfigFeedbackSeverity.ERROR,
            message = "Enter a whole pixel count (multiple of 64, e.g. 512, 1024, 1280, 1536).",
        )
    if (parsed < 64) {
        return TilingInputFeedback(
            parsedValue = parsed,
            isApplicable = false,
            severity = ConfigFeedbackSeverity.ERROR,
            message = "Tile size ($parsed px) must be at least 64 px.",
        )
    }
    if (parsed % 64 != 0) {
        return TilingInputFeedback(
            parsedValue = parsed,
            isApplicable = false,
            severity = ConfigFeedbackSeverity.ERROR,
            message = "Tile size ($parsed px) must be a multiple of 64 px (e.g. ${(parsed / 64) * 64} or ${((parsed / 64) + 1) * 64}).",
        )
    }
    when (mode) {
        is UpscaleModeConfig.Alchemist -> {
            if (parsed.toLong() * parsed.toLong() > AppSettings.MAX_ALCHEMIST_PIXELS) {
                return TilingInputFeedback(
                    parsedValue = parsed,
                    isApplicable = false,
                    severity = ConfigFeedbackSeverity.ERROR,
                    message = "Alchemist tile ${parsed}×$parsed exceeds AI Horde's 3072×3072 pixel limit.",
                )
            }
        }
        is UpscaleModeConfig.Img2Img -> {
            val limitErr = img2ImgLimitError(parsed, mode)
            if (limitErr != null) {
                return TilingInputFeedback(
                    parsedValue = parsed,
                    isApplicable = false,
                    severity = ConfigFeedbackSeverity.ERROR,
                    message = limitErr,
                )
            }
        }
    }
    if (parsed > 1024) {
        return TilingInputFeedback(
            parsedValue = parsed,
            isApplicable = true,
            severity = ConfigFeedbackSeverity.WARNING,
            message = "Large tiles ($parsed px) demand more worker VRAM/kudos and may have fewer active workers.",
        )
    }
    return TilingInputFeedback(
        parsedValue = parsed,
        isApplicable = true,
        severity = ConfigFeedbackSeverity.NONE,
        message = null,
    )
}

private fun img2ImgLimitError(tileSize: Int, mode: UpscaleModeConfig.Img2Img): String? {
    if (tileSize > AppSettings.MAX_I2I_INPUT_DIMENSION) {
        return "i2i tile size ($tileSize px) exceeds AI Horde's ${AppSettings.MAX_I2I_INPUT_DIMENSION} px input limit."
    }
    val scale = mode.scaleFactor
    val multiple = AppSettings.I2I_DIMENSION_MULTIPLE
    val scaledRaw = kotlin.math.max(1, kotlin.math.round(tileSize * scale).toInt())
    val outDim = ceilToMultiple(scaledRaw, multiple)
    if (outDim > AppSettings.MAX_I2I_OUTPUT_DIMENSION) {
        return "i2i tile output ($outDim px at ${scale}×) exceeds AI Horde's ${AppSettings.MAX_I2I_OUTPUT_DIMENSION} px output limit. Reduce tile size or scale."
    }
    val effectiveInput = kotlin.math.max(tileSize, kotlin.math.round(outDim / scale).toInt())
    if (effectiveInput > AppSettings.MAX_I2I_INPUT_DIMENSION) {
        return "Padded i2i tile input ($effectiveInput px) exceeds ${AppSettings.MAX_I2I_INPUT_DIMENSION} px limit."
    }
    val pre = mode.preUpscale
    if (pre is PreUpscaleConfig.RemoteAlchemist &&
        pre.mismatchStrategy != ScaleMismatchStrategy.RESIZE_BEFORE_I2I &&
        kotlin.math.abs(pre.upscaler.scaleFactor.toDouble() - scale) > 1e-4
    ) {
        val nativePadded = ceilToMultiple(tileSize * pre.upscaler.scaleFactor, multiple)
        if (nativePadded > AppSettings.MAX_I2I_INPUT_DIMENSION) {
            return "Native pre-upscaled tile ($nativePadded px) exceeds ${AppSettings.MAX_I2I_INPUT_DIMENSION} px for ${pre.mismatchStrategy}."
        }
    }
    return null
}
