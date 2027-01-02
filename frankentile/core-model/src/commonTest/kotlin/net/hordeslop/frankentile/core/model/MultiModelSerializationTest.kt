// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MultiModelSerializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    @Test
    fun deserializesLegacySingleModelJsonIntoModelsList() {
        val legacyJson = """
            {
              "type": "net.hordeslop.frankentile.core.model.UpscaleModeConfig.Img2Img",
              "model": "AlbedoBase XL",
              "prompt": "sharp detail",
              "inlineUpscaleFactor": 2.0
            }
        """.trimIndent()
        val decoded = json.decodeFromString<UpscaleModeConfig>(legacyJson) as UpscaleModeConfig.Img2Img
        assertEquals(listOf("AlbedoBase XL"), decoded.models)
        assertEquals("AlbedoBase XL", decoded.model)
        assertEquals("AlbedoBase XL", decoded.formatModelsSummary())
    }

    @Test
    fun roundTripsMultipleModelsWithoutLegacyModelField() {
        val original = UpscaleModeConfig.Img2Img(
            models = listOf("AlbedoBase XL", " Deliberate ", "AlbedoBase XL", ""),
            prompt = "crisp",
        )
        val encoded = json.encodeToString<UpscaleModeConfig>(original)
        assertTrue(encoded.contains(""""models":["AlbedoBase XL","Deliberate"]"""))
        assertFalse(encoded.contains(""""model":"""))

        val decoded = json.decodeFromString<UpscaleModeConfig>(encoded) as UpscaleModeConfig.Img2Img
        assertEquals(listOf("AlbedoBase XL", "Deliberate"), decoded.models)
        assertEquals("2 selected · AlbedoBase XL…", decoded.formatModelsSummary())
    }

    @Test
    fun emptyModelsListRoundTripsAsHordeAutoFallback() {
        val autoMode = UpscaleModeConfig.Img2Img(models = emptyList())
        val encoded = json.encodeToString<UpscaleModeConfig>(autoMode)
        val decoded = json.decodeFromString<UpscaleModeConfig>(encoded) as UpscaleModeConfig.Img2Img
        assertTrue(decoded.effectiveModels().isEmpty())
        assertEquals("", decoded.model)
        assertEquals("Auto (any i2i model)", decoded.formatModelsSummary())
    }

    @Test
    fun exportSettingsJsonIncludesPrimaryModelAndModelsArray() {
        val mode = UpscaleModeConfig.Img2Img(models = listOf("Model A", "Model B"))
        val exported = buildExportSettingsJson(mode = mode, tileConfig = TileConfig())
        assertTrue(exported.contains(""""model":"Model A""""))
        assertTrue(exported.contains(""""models":["Model A","Model B"]"""))
    }
}
