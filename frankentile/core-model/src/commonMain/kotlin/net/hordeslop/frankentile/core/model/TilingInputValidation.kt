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
