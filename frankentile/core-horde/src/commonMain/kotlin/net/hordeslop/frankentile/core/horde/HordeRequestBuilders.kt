// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.horde

import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.FrankenTileError
import net.hordeslop.frankentile.core.model.UpscaleModeConfig

internal object HordeRequestBuilders {

    fun validateI2iDimensions(outputWidth: Int, outputHeight: Int) {
        if (outputWidth <= 0 || outputHeight <= 0) {
            throw HordeCallException(FrankenTileError.InvalidDimensions("Output dimensions must be positive."))
        }
        if (outputWidth % 64 != 0 || outputHeight % 64 != 0) {
            throw HordeCallException(
                FrankenTileError.InvalidDimensions(
                    "i2i output ${outputWidth}x${outputHeight} must be multiples of 64.",
                ),
            )
        }
        if (outputWidth > AppSettings.MAX_I2I_OUTPUT_DIMENSION || outputHeight > AppSettings.MAX_I2I_OUTPUT_DIMENSION) {
            throw HordeCallException(
                FrankenTileError.InvalidDimensions(
                    "i2i output ${outputWidth}x${outputHeight} exceeds ${AppSettings.MAX_I2I_OUTPUT_DIMENSION}x${AppSettings.MAX_I2I_OUTPUT_DIMENSION}.",
                ),
            )
        }
    }

    fun composePrompt(positive: String, negative: String): String {
        val pos = positive.trim()
        val neg = negative.trim()
        return when {
            pos.isEmpty() && neg.isEmpty() -> "###"
            neg.isEmpty() -> pos
            pos.isEmpty() -> "### $neg"
            else -> "$pos ### $neg"
        }
    }

    fun buildI2iRequest(
        width: Int,
        height: Int,
        mode: UpscaleModeConfig.Img2Img,
        seed: String?,
        trustedWorkers: Boolean,
        slowWorkers: Boolean,
        dryRun: Boolean,
        normalizedSourceImage: String?,
    ): GenerationSubmitRequestDto = GenerationSubmitRequestDto(
        prompt = composePrompt(mode.prompt, mode.negativePrompt),
        params = GenerationParamsDto(
            width = width,
            height = height,
            steps = mode.steps,
            cfgScale = mode.cfgScale,
            denoisingStrength = mode.denoisingStrength,
            seed = seed,
            n = 1,
            postProcessing = mode.effectivePostProcessing(),
            hiresFix = mode.hiresFix,
            hiresFixDenoisingStrength = mode.hiresFixDenoisingStrength.takeIf { mode.hiresFix },
        ),
        models = mode.effectiveModels(),
        nsfw = mode.nsfw,
        censorNsfw = mode.censorNsfw,
        trustedWorkers = trustedWorkers,
        slowWorkers = slowWorkers,
        r2 = true,
        dryRun = dryRun,
        sourceImage = normalizedSourceImage,
        sourceProcessing = "img2img",
    )

    fun buildInterrogationRequest(
        formNames: List<String>,
        normalizedSourceImage: String,
        trustedWorkers: Boolean,
        slowWorkers: Boolean,
    ): InterrogationSubmitRequestDto = InterrogationSubmitRequestDto(
        forms = formNames.map { InterrogationFormDto(name = it) },
        sourceImage = normalizedSourceImage,
        trustedWorkers = trustedWorkers,
        slowWorkers = slowWorkers,
    )

    fun HttpRequestBuilder.applyHordeHeaders(clientAgent: String, apiKey: String?) {
        header("Client-Agent", clientAgent)
        header(HttpHeaders.Accept, ContentType.Application.Json.toString())
        if (!apiKey.isNullOrBlank()) {
            header("apikey", apiKey)
        }
    }

    inline fun <reified T> HttpRequestBuilder.setJsonBody(json: Json, payload: T) {
        contentType(ContentType.Application.Json)
        setBody(json.encodeToString(payload))
    }
}
