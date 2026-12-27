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
