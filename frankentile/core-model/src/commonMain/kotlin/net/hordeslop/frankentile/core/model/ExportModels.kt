// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.model

import kotlinx.serialization.Serializable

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
            val activeModels = mode.effectiveModels()
            if (activeModels.isNotEmpty()) {
                putStr("model", activeModels.first())
                val encodedModels = activeModels.joinToString(",") { "\"${escapeJsonAscii(it)}\"" }
                putRaw("models", "[$encodedModels]")
            }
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
