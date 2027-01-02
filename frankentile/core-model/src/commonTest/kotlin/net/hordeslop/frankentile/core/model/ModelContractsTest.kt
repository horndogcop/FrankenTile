// SPDX-License-Identifier: Apache-2.0 OR Unlicense
package net.hordeslop.frankentile.core.model

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModelContractsTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    @Test
    fun defaultUploadAndExportFormatsDefaultToPng() {
        val tileConfig = TileConfig()
        assertEquals(UploadFormat.PNG, tileConfig.uploadFormat)

        val exportConfig = ExportConfig()
        assertEquals(ExportFormat.PNG, exportConfig.format)

        val meta = ImageMetadata(width = 100, height = 100, hasAlpha = false)
        assertEquals(UploadFormat.PNG, meta.sourceFormat)

        val appSettings = AppSettings()
        assertEquals(UploadFormat.PNG, appSettings.defaultTileConfig.uploadFormat)
        assertEquals(ExportFormat.PNG, appSettings.defaultExportConfig.format)
    }

    @Test
    fun img2ImgDefaultsToCatmullRomLocalPreUpscaleAndDisabledUnsharpMask() {
        val mode = UpscaleModeConfig.Img2Img()
        val pre = mode.preUpscale as PreUpscaleConfig.Local
        assertEquals(LocalResizeFilter.BICUBIC_CATMULL_ROM, pre.filter)
        assertEquals(2, pre.pixelArtScale)
        assertEquals(ScaleMismatchStrategy.RESIZE_BEFORE_I2I, pre.mismatchStrategy)
        assertEquals(LocalResizeFilter.BICUBIC_CATMULL_ROM, pre.reconcileFilter)
        assertEquals(false, mode.unsharpMask.enabled)
        assertEquals(0.5f, mode.unsharpMask.amount)
        assertEquals(1.0f, mode.unsharpMask.radiusPx)
        assertEquals(4, mode.unsharpMask.threshold)
        assertTrue(mode.unsharpMask.luminanceOnly)
    }

    @Test
    fun allTwelveLocalFiltersAndElevenAlchemistUpscalersPresent() {
        assertEquals(12, LocalResizeFilter.entries.size)
        assertEquals(11, AlchemistUpscaler.entries.size)
        assertEquals(3, ScaleMismatchStrategy.entries.size)
    }

    @Test
    fun unsharpMaskAndPixelArtScaleValidateBounds() {
        assertFailsWith<IllegalArgumentException> { UnsharpMaskConfig(amount = -0.1f) }
        assertFailsWith<IllegalArgumentException> { UnsharpMaskConfig(amount = 2.1f) }
        assertFailsWith<IllegalArgumentException> { UnsharpMaskConfig(amount = Float.NaN) }
        assertFailsWith<IllegalArgumentException> { UnsharpMaskConfig(radiusPx = 0.4f) }
        assertFailsWith<IllegalArgumentException> { UnsharpMaskConfig(radiusPx = 5.1f) }
        assertFailsWith<IllegalArgumentException> { UnsharpMaskConfig(threshold = -1) }
        assertFailsWith<IllegalArgumentException> { UnsharpMaskConfig(threshold = 33) }
        assertFailsWith<IllegalArgumentException> { PreUpscaleConfig.Local(pixelArtScale = 1) }
        assertFailsWith<IllegalArgumentException> { PreUpscaleConfig.Local(pixelArtScale = 7) }
    }

    @Test
    fun preUpscaleCacheKeyIsOrderIndependentAndDeduplicatesExtraForms() {
        val id = JobId("job-42")
        val k1 = preUpscaleCacheKey(
            jobId = id,
            scope = "full",
            upscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS,
            extraForms = listOf(AlchemistExtraForm.GFPGAN, AlchemistExtraForm.CODE_FORMERS),
        )
        val k2 = preUpscaleCacheKey(
            jobId = id,
            scope = "full",
            upscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS,
            extraForms = listOf(AlchemistExtraForm.CODE_FORMERS, AlchemistExtraForm.GFPGAN, AlchemistExtraForm.GFPGAN),
        )
        val kOtherUpscaler = preUpscaleCacheKey(
            jobId = id,
            scope = "full",
            upscaler = AlchemistUpscaler.REAL_ESRGAN_X2_PLUS,
            extraForms = listOf(AlchemistExtraForm.CODE_FORMERS, AlchemistExtraForm.GFPGAN),
        )
        val kNone = preUpscaleCacheKey(
            jobId = id,
            scope = "full",
            upscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS,
            extraForms = emptyList(),
        )
        assertEquals(k1, k2)
        assertNotEquals(k1, kOtherUpscaler)
        assertNotEquals(k1, kNone)
        assertEquals("job/job-42/preupscale/full/RealESRGAN_x4plus/CodeFormers,GFPGAN", k1)
        assertEquals("job/job-42/preupscale/full/RealESRGAN_x4plus/none", kNone)
    }

    @Test
    fun preUpscaleConfigsRoundTripThroughJson() {
        val configs = listOf(
            PreUpscaleConfig.None,
            PreUpscaleConfig.Local(
                filter = LocalResizeFilter.LOHALO,
                pixelArtScale = 3,
                mismatchStrategy = ScaleMismatchStrategy.SERVER_LATENT_RESIZE,
                reconcileFilter = LocalResizeFilter.LANCZOS3,
            ),
            PreUpscaleConfig.RemoteAlchemist(
                upscaler = AlchemistUpscaler.NOMOS_8K_SC_4X,
                extraForms = listOf(AlchemistExtraForm.GFPGAN_V1_3),
                mismatchStrategy = ScaleMismatchStrategy.I2I_AT_NATIVE_THEN_RESIZE,
                reconcileFilter = LocalResizeFilter.NOHALO,
            ),
        )
        for (cfg in configs) {
            val encoded = json.encodeToString(PreUpscaleConfig.serializer(), cfg)
            val decoded = json.decodeFromString(PreUpscaleConfig.serializer(), encoded)
            assertEquals(cfg, decoded)
        }
    }

    @Test
    fun ceilToMultipleAndCeilDivHandleBoundaries() {
        assertEquals(0, ceilToMultiple(0, 64))
        assertEquals(0, ceilToMultiple(-5, 64))
        assertEquals(64, ceilToMultiple(1, 64))
        assertEquals(64, ceilToMultiple(64, 64))
        assertEquals(128, ceilToMultiple(65, 64))
        assertFailsWith<IllegalArgumentException> { ceilToMultiple(10, 0) }

        assertEquals(0, ceilDiv(0, 512))
        assertEquals(0, ceilDiv(-3, 512))
        assertEquals(1, ceilDiv(1, 512))
        assertEquals(1, ceilDiv(512, 512))
        assertEquals(2, ceilDiv(513, 512))
        assertFailsWith<IllegalArgumentException> { ceilDiv(10, 0) }
    }

    @Test
    fun pollIntervalSecondsFormattingAndParsingPreserveDecimalsCleanly() {
        assertEquals("2", formatPollIntervalSeconds(2_000L))
        assertEquals("2.5", formatPollIntervalSeconds(2_500L))
        assertEquals("1.25", formatPollIntervalSeconds(1_250L))
        assertEquals("0.1", formatPollIntervalSeconds(100L))
        assertEquals("15", formatPollIntervalSeconds(15_000L))

        assertEquals(1_500L, parsePollIntervalSecondsToMs("1.5"))
        assertEquals(250L, parsePollIntervalSecondsToMs("0,25"))
        assertEquals(2_000L, parsePollIntervalSecondsToMs(" 2.0 "))
        assertNull(parsePollIntervalSecondsToMs(""))
        assertNull(parsePollIntervalSecondsToMs("abc"))
        assertNull(parsePollIntervalSecondsToMs("-1"))
        assertNull(parsePollIntervalSecondsToMs("NaN"))
        assertNull(parsePollIntervalSecondsToMs("Infinity"))
    }

    @Test
    fun img2ImgNsfwAndCensorNsfwAreMutuallyExclusiveWhileAllowingNeither() {
        val defaultMode = UpscaleModeConfig.Img2Img()
        assertEquals(false, defaultMode.nsfw)
        assertTrue(defaultMode.censorNsfw)

        // Enabling NSFW turns off censorNsfw.
        val allowNsfw = defaultMode.withNsfw(true)
        assertTrue(allowNsfw.nsfw)
        assertEquals(false, allowNsfw.censorNsfw)

        // Disabling NSFW leaves both unset (neither).
        val neither = allowNsfw.withNsfw(false)
        assertEquals(false, neither.nsfw)
        assertEquals(false, neither.censorNsfw)

        // Enabling censorNsfw from NSFW turns off nsfw.
        val censoredFromNsfw = allowNsfw.withCensorNsfw(true)
        assertEquals(false, censoredFromNsfw.nsfw)
        assertTrue(censoredFromNsfw.censorNsfw)

        // Disabling censorNsfw leaves both unset (neither).
        val neitherAgain = censoredFromNsfw.withCensorNsfw(false)
        assertEquals(false, neitherAgain.nsfw)
        assertEquals(false, neitherAgain.censorNsfw)

        // Direct conflicting construction is rejected.
        assertFailsWith<IllegalArgumentException> {
            UpscaleModeConfig.Img2Img(nsfw = true, censorNsfw = true)
        }
    }

    @Test
    fun img2ImgHiresFixAndInlineUpscalerValidateAndDeduplicatePostProcessing() {
        val defaultMode = UpscaleModeConfig.Img2Img()
        assertEquals(false, defaultMode.hiresFix)
        assertNull(defaultMode.hiresFixDenoisingStrength)
        assertNull(defaultMode.inlineUpscaler)
        assertEquals(emptyList(), defaultMode.effectivePostProcessing())

        val combined = defaultMode.copy(
            hiresFix = true,
            hiresFixDenoisingStrength = 0.45f,
            inlineUpscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS,
            inlinePostProcessing = listOf("GFPGAN", "RealESRGAN_x4plus", "  "),
        )
        assertEquals(listOf("RealESRGAN_x4plus", "GFPGAN"), combined.effectivePostProcessing())

        assertFailsWith<IllegalArgumentException> {
            UpscaleModeConfig.Img2Img(hiresFix = true, hiresFixDenoisingStrength = 0.0f)
        }
        assertFailsWith<IllegalArgumentException> {
            UpscaleModeConfig.Img2Img(hiresFix = true, hiresFixDenoisingStrength = 1.1f)
        }
        assertFailsWith<IllegalArgumentException> {
            UpscaleModeConfig.Img2Img(hiresFix = true, hiresFixDenoisingStrength = Float.NaN)
        }
    }

    @Test
    fun appSettingsRememberAndResolveInitialEditorConfig() {
        val defaults = AppSettings()
        assertTrue(defaults.resolveInitialMode() is UpscaleModeConfig.Alchemist)
        assertEquals(4.0, defaults.resolveInitialTileConfig().scaleFactor)

        val customMode = UpscaleModeConfig.Img2Img(
            models = listOf("EpicRealism"),
            prompt = "crisp texture",
            negativePrompt = "blurry",
            denoisingStrength = 0.25f,
            steps = 28,
            cfgScale = 6.5f,
            inlineUpscaleFactor = 2.0,
            hiresFix = true,
            inlineUpscaler = AlchemistUpscaler.ANIME_SHARP_4X,
        )
        val customTile = TileConfig(
            tileSize = 768,
            overlap = 96,
            scaleFactor = 2.0,
            uploadFormat = UploadFormat.WEBP,
            stripTransparentRgb = false,
        )

        val remembered = defaults.rememberingEditorConfig(customMode, customTile)
        assertEquals(customMode, remembered.resolveInitialMode())
        assertEquals(customTile, remembered.resolveInitialTileConfig())
        assertEquals("crisp texture", remembered.lastPrompt)
        assertEquals("blurry", remembered.lastNegativePrompt)

        // Turning off rememberLastSettings preserves stored fields while resolving fresh defaults.
        val disabled = remembered.copy(rememberLastSettings = false)
        assertTrue(disabled.resolveInitialMode() is UpscaleModeConfig.Alchemist)
        assertEquals(defaults.defaultTileConfig.copy(scaleFactor = 4.0), disabled.resolveInitialTileConfig())

        val cleared = remembered.clearingRememberedEditorConfig()
        assertNull(cleared.lastModeConfig)
        assertNull(cleared.lastTileConfig)
        assertEquals("", cleared.lastPrompt)
        assertEquals("", cleared.lastNegativePrompt)
    }

    @Test
    fun validateOverlapInputSupports256AndFlagsWarningsAndErrorsWithoutCrashing() {
        val valid256 = validateOverlapInput("256", tileSize = 1024)
        assertEquals(256, valid256.parsedValue)
        assertTrue(valid256.isApplicable)
        assertEquals(ConfigFeedbackSeverity.NONE, valid256.severity)

        val highWarning = validateOverlapInput("256", tileSize = 768)
        assertEquals(256, highWarning.parsedValue)
        assertTrue(highWarning.isApplicable)
        assertEquals(ConfigFeedbackSeverity.NONE, highWarning.severity)

        val highOverlapWarning = validateOverlapInput("300", tileSize = 768)
        assertEquals(300, highOverlapWarning.parsedValue)
        assertTrue(highOverlapWarning.isApplicable)
        assertEquals(ConfigFeedbackSeverity.WARNING, highOverlapWarning.severity)

        val halfError = validateOverlapInput("256", tileSize = 512)
        assertEquals(256, halfError.parsedValue)
        assertEquals(false, halfError.isApplicable)
        assertEquals(ConfigFeedbackSeverity.ERROR, halfError.severity)

        val negativeError = validateOverlapInput("-8", tileSize = 512)
        assertEquals(false, negativeError.isApplicable)
        assertEquals(ConfigFeedbackSeverity.ERROR, negativeError.severity)

        val nonNumeric = validateOverlapInput("abc", tileSize = 512)
        assertNull(nonNumeric.parsedValue)
        assertEquals(false, nonNumeric.isApplicable)
        assertEquals(ConfigFeedbackSeverity.ERROR, nonNumeric.severity)
    }

    @Test
    fun validateTileSizeInputSupports1280And1536AndEnforcesModeLimits() {
        val alchemist = UpscaleModeConfig.Alchemist()
        val alch1280 = validateTileSizeInput("1280", alchemist)
        assertEquals(1280, alch1280.parsedValue)
        assertTrue(alch1280.isApplicable)
        assertEquals(ConfigFeedbackSeverity.WARNING, alch1280.severity)

        val alch1536 = validateTileSizeInput("1536", alchemist)
        assertEquals(1536, alch1536.parsedValue)
        assertTrue(alch1536.isApplicable)
        assertEquals(ConfigFeedbackSeverity.WARNING, alch1536.severity)

        val i2i2x = UpscaleModeConfig.Img2Img(inlineUpscaleFactor = 2.0)
        assertEquals(2048, maxPlannableTileSize(i2i2x))
        assertTrue(validateTileSizeInput("1536", i2i2x).isApplicable)

        // At 4x scale, 1280*4 = 5120 > 4096 max output so it must report an error without crashing.
        val i2i4x = UpscaleModeConfig.Img2Img(inlineUpscaleFactor = 4.0)
        assertEquals(1024, maxPlannableTileSize(i2i4x))
        val i2i4x1280 = validateTileSizeInput("1280", i2i4x)
        assertEquals(false, i2i4x1280.isApplicable)
        assertEquals(ConfigFeedbackSeverity.ERROR, i2i4x1280.severity)

        val nonMultiple = validateTileSizeInput("500", alchemist)
        assertEquals(false, nonMultiple.isApplicable)
        assertEquals(ConfigFeedbackSeverity.ERROR, nonMultiple.severity)

        val belowMin = validateTileSizeInput("32", alchemist)
        assertEquals(false, belowMin.isApplicable)
        assertEquals(ConfigFeedbackSeverity.ERROR, belowMin.severity)
    }

    @Test
    fun editorTabPlacementAndLayoutHistoryFollowNavigationMode() {
        assertEquals(
            EditorTabPlacement.TOP,
            resolveEditorTabPlacement(NavigationLayoutMode.TOP_TABS, NavigationLayoutMode.BOTTOM_BAR, 400),
        )
        assertEquals(
            EditorTabPlacement.BOTTOM,
            resolveEditorTabPlacement(NavigationLayoutMode.BOTTOM_BAR, NavigationLayoutMode.TOP_TABS, 1200),
        )
        assertEquals(
            EditorTabPlacement.BOTTOM,
            resolveEditorTabPlacement(NavigationLayoutMode.MENU_DRIVEN, NavigationLayoutMode.BOTTOM_BAR, 1200),
        )
        assertEquals(
            EditorTabPlacement.TOP,
            resolveEditorTabPlacement(NavigationLayoutMode.MENU_DRIVEN, NavigationLayoutMode.TOP_TABS, 400),
        )
        assertEquals(
            EditorTabPlacement.BOTTOM,
            resolveEditorTabPlacement(NavigationLayoutMode.ADAPTIVE, NavigationLayoutMode.TOP_TABS, 599),
        )
        assertEquals(
            EditorTabPlacement.TOP,
            resolveEditorTabPlacement(NavigationLayoutMode.ADAPTIVE, NavigationLayoutMode.BOTTOM_BAR, 600),
        )
        assertEquals(
            EditorTabPlacement.TOP,
            resolveEditorTabPlacement(NavigationLayoutMode.ADAPTIVE, NavigationLayoutMode.BOTTOM_BAR, 960),
        )

        val initial = AppSettings()
        assertEquals(NavigationLayoutMode.BOTTOM_BAR, initial.previousNonMenuLayoutMode)

        val topTabs = initial.withNavigationLayoutMode(NavigationLayoutMode.TOP_TABS)
        assertEquals(NavigationLayoutMode.TOP_TABS, topTabs.navigationLayoutMode)
        assertEquals(NavigationLayoutMode.TOP_TABS, topTabs.previousNonMenuLayoutMode)

        val menuAfterTop = topTabs.withNavigationLayoutMode(NavigationLayoutMode.MENU_DRIVEN)
        assertEquals(NavigationLayoutMode.MENU_DRIVEN, menuAfterTop.navigationLayoutMode)
        assertEquals(NavigationLayoutMode.TOP_TABS, menuAfterTop.previousNonMenuLayoutMode)

        val adaptiveAfterMenu = menuAfterTop.withNavigationLayoutMode(NavigationLayoutMode.ADAPTIVE)
        assertEquals(NavigationLayoutMode.TOP_TABS, adaptiveAfterMenu.previousNonMenuLayoutMode)

        val bottomAfterAdaptive = adaptiveAfterMenu.withNavigationLayoutMode(NavigationLayoutMode.BOTTOM_BAR)
        assertEquals(NavigationLayoutMode.BOTTOM_BAR, bottomAfterAdaptive.previousNonMenuLayoutMode)
    }

    @Test
    fun versionConstantsUseCanonicalBuildInfoWithoutStaleDrift() {
        val version = FrankenTileBuildInfo.APP_VERSION
        assertTrue(version.isNotBlank())
        assertNotEquals("0.1.0", version)
        assertTrue(FrankenTileBuildInfo.APP_VERSION_CODE > 1)
        assertEquals("FrankenTile $version", ExportMetadata.DEFAULT_SOFTWARE)
        assertEquals(
            "FrankenTile:$version:https://github.com/horndogcop/frankentile",
            AppSettings.DEFAULT_CLIENT_AGENT,
        )
    }

    @Test
    fun visualStyleDefaultsToModernAndRoundTripsThroughJson() {
        val defaults = AppSettings()
        assertEquals(VisualStyle.MODERN, defaults.visualStyle)

        val win32 = defaults.copy(visualStyle = VisualStyle.CLASSIC_WIN32, themeMode = ThemeMode.DARK)
        val encoded = json.encodeToString(AppSettings.serializer(), win32)
        val decoded = json.decodeFromString(AppSettings.serializer(), encoded)
        assertEquals(VisualStyle.CLASSIC_WIN32, decoded.visualStyle)
        assertEquals(ThemeMode.DARK, decoded.themeMode)

        // Legacy settings JSON without visualStyle falls back cleanly to MODERN.
        val legacyJson = """{"themeMode":"LIGHT","maxConcurrentTiles":3}"""
        val legacyDecoded = json.decodeFromString(AppSettings.serializer(), legacyJson)
        assertEquals(VisualStyle.MODERN, legacyDecoded.visualStyle)
        assertEquals(ThemeMode.LIGHT, legacyDecoded.themeMode)
        assertEquals(3, legacyDecoded.maxConcurrentTiles)
    }
}
