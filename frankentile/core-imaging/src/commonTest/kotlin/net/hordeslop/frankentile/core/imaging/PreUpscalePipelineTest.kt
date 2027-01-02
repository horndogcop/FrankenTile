// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.imaging

import kotlinx.coroutines.test.runTest
import net.hordeslop.frankentile.core.model.AlchemistUpscaler
import net.hordeslop.frankentile.core.model.ColorMatchMode
import net.hordeslop.frankentile.core.model.EdgePaddingMode
import net.hordeslop.frankentile.core.model.LocalResizeFilter
import net.hordeslop.frankentile.core.model.PreUpscaleConfig
import net.hordeslop.frankentile.core.model.ScaleMismatchStrategy
import net.hordeslop.frankentile.core.model.TileConfig
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.platform.RawPixelImage
import net.hordeslop.frankentile.core.testing.PixelAssertions
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PreUpscalePipelineTest {

    private fun makePattern(w: Int, h: Int): RawPixelImage {
        val rgba = ByteArray(w * h * 4)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val o = PixelOps.offset(x, y, w)
                rgba[o] = ((x * 29 + y * 7) and 0xFF).toByte()
                rgba[o + 1] = ((x * 13 + y * 31) and 0xFF).toByte()
                rgba[o + 2] = ((x * 17 + y * 11) and 0xFF).toByte()
                rgba[o + 3] = 255.toByte()
            }
        }
        return RawPixelImage(w, h, rgba, hasAlpha = false)
    }

    @Test
    fun exactScaleMatchProducesPixelIdenticalInteriorWithZeroResampling() {
        // 100x100 pre-upscaled tile @ 2x -> 200x200 exact target, padded to 256x256
        val preUpscaled = makePattern(200, 200)
        val prep = PreUpscalePipeline.prepareForI2i(
            preUpscaledTile = preUpscaled,
            targetWidth = 200,
            targetHeight = 200,
            edgePaddingMode = EdgePaddingMode.MIRROR_REFLECT,
            strategy = ScaleMismatchStrategy.RESIZE_BEFORE_I2I,
            reconcileFilter = LocalResizeFilter.LANCZOS3,
        )

        assertNull(prep.usedStrategy)
        assertEquals(256, prep.uploadTile.width)
        assertEquals(256, prep.uploadTile.height)
        assertEquals(256, prep.requestWidth)
        assertEquals(256, prep.requestHeight)
        assertEquals(56, prep.padRight)
        assertEquals(56, prep.padBottom)

        // Confirm interior [0..199, 0..199] is byte-for-byte identical (zero resampling).
        for (y in 0 until 200) {
            val srcOff = y * 200 * 4
            val dstOff = y * 256 * 4
            assertContentEquals(
                preUpscaled.rgba.copyOfRange(srcOff, srcOff + 200 * 4),
                prep.uploadTile.rgba.copyOfRange(dstOff, dstOff + 200 * 4),
            )
        }

        // Cropping returned tile recovers exact 200x200 pixels.
        val recovered = PreUpscalePipeline.cropAndReconcileReturnedTile(
            raw = prep.uploadTile,
            prep = prep,
            targetWidth = 200,
            targetHeight = 200,
            reconcileFilter = LocalResizeFilter.BICUBIC_CATMULL_ROM,
        )
        assertEquals(200, recovered.width)
        assertEquals(200, recovered.height)
        assertContentEquals(preUpscaled.rgba, recovered.rgba)
    }

    @Test
    fun allThreeMismatchStrategiesReconcileDimensionsAndCropPaddingCleanly() {
        // 4x Alchemist output for 64x64 tile -> 256x256, target is 2.5x -> 160x160
        val native = makePattern(256, 256)

        // 1. RESIZE_BEFORE_I2I
        val rBefore = PreUpscalePipeline.prepareForI2i(
            preUpscaledTile = native,
            targetWidth = 160,
            targetHeight = 160,
            edgePaddingMode = EdgePaddingMode.CLAMP_EDGE,
            strategy = ScaleMismatchStrategy.RESIZE_BEFORE_I2I,
            reconcileFilter = LocalResizeFilter.NOHALO,
        )
        assertEquals(ScaleMismatchStrategy.RESIZE_BEFORE_I2I, rBefore.usedStrategy)
        assertEquals(192, rBefore.uploadTile.width)
        assertEquals(192, rBefore.requestWidth)
        val outBefore = PreUpscalePipeline.cropAndReconcileReturnedTile(
            rBefore.uploadTile,
            rBefore,
            160,
            160,
            LocalResizeFilter.NOHALO,
        )
        assertEquals(160, outBefore.width)
        assertEquals(160, outBefore.height)

        // 2. I2I_AT_NATIVE_THEN_RESIZE
        val rNative = PreUpscalePipeline.prepareForI2i(
            preUpscaledTile = native,
            targetWidth = 160,
            targetHeight = 160,
            edgePaddingMode = EdgePaddingMode.MIRROR_REFLECT,
            strategy = ScaleMismatchStrategy.I2I_AT_NATIVE_THEN_RESIZE,
            reconcileFilter = LocalResizeFilter.LOHALO,
        )
        assertEquals(ScaleMismatchStrategy.I2I_AT_NATIVE_THEN_RESIZE, rNative.usedStrategy)
        assertEquals(256, rNative.uploadTile.width)
        assertEquals(256, rNative.requestWidth)
        val outNative = PreUpscalePipeline.cropAndReconcileReturnedTile(
            rNative.uploadTile,
            rNative,
            160,
            160,
            LocalResizeFilter.LOHALO,
        )
        assertEquals(160, outNative.width)
        assertEquals(160, outNative.height)

        // 3. SERVER_LATENT_RESIZE
        val rLatent = PreUpscalePipeline.prepareForI2i(
            preUpscaledTile = native,
            targetWidth = 160,
            targetHeight = 160,
            edgePaddingMode = EdgePaddingMode.MIRROR_REFLECT,
            strategy = ScaleMismatchStrategy.SERVER_LATENT_RESIZE,
            reconcileFilter = LocalResizeFilter.BICUBIC_CATMULL_ROM,
        )
        assertEquals(ScaleMismatchStrategy.SERVER_LATENT_RESIZE, rLatent.usedStrategy)
        assertEquals(256, rLatent.uploadTile.width)
        assertEquals(192, rLatent.requestWidth)
        // Simulate server returning 192x192 latent-resized output
        val simulatedServerOut = LocalResampler.resize(rLatent.uploadTile, 192, 192, LocalResizeFilter.BILINEAR)
        val outLatent = PreUpscalePipeline.cropAndReconcileReturnedTile(
            simulatedServerOut,
            rLatent,
            160,
            160,
            LocalResizeFilter.BICUBIC_CATMULL_ROM,
        )
        assertEquals(160, outLatent.width)
        assertEquals(160, outLatent.height)
    }

    @Test
    fun nativeAndLatentStrategiesEnforce2048pxInputCeiling() {
        val oversized = makePattern(2100, 512)
        assertFailsWith<IllegalArgumentException> {
            PreUpscalePipeline.prepareForI2i(
                preUpscaledTile = oversized,
                targetWidth = 1024,
                targetHeight = 512,
                edgePaddingMode = EdgePaddingMode.MIRROR_REFLECT,
                strategy = ScaleMismatchStrategy.I2I_AT_NATIVE_THEN_RESIZE,
                reconcileFilter = LocalResizeFilter.BICUBIC_CATMULL_ROM,
            )
        }
        assertFailsWith<IllegalArgumentException> {
            PreUpscalePipeline.prepareForI2i(
                preUpscaledTile = oversized,
                targetWidth = 1024,
                targetHeight = 512,
                edgePaddingMode = EdgePaddingMode.MIRROR_REFLECT,
                strategy = ScaleMismatchStrategy.SERVER_LATENT_RESIZE,
                reconcileFilter = LocalResizeFilter.BICUBIC_CATMULL_ROM,
            )
        }

        // Planner also rejects 640px tile with 4x Alchemist native strategy (640*4 = 2560 > 2048).
        val planner = DefaultTilePlanner()
        assertFailsWith<IllegalArgumentException> {
            planner.plan(
                sourceWidth = 640,
                sourceHeight = 640,
                config = TileConfig(tileSize = 640, overlap = 0, scaleFactor = 2.5),
                mode = UpscaleModeConfig.Img2Img(
                    inlineUpscaleFactor = 2.5,
                    preUpscale = PreUpscaleConfig.RemoteAlchemist(
                        upscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS,
                        mismatchStrategy = ScaleMismatchStrategy.I2I_AT_NATIVE_THEN_RESIZE,
                    ),
                ),
            )
        }
        // RESIZE_BEFORE_I2I succeeds for the same 640px tile @ 2.5x (target = 1600px).
        val plan = planner.plan(
            sourceWidth = 640,
            sourceHeight = 640,
            config = TileConfig(tileSize = 640, overlap = 0, scaleFactor = 2.5),
            mode = UpscaleModeConfig.Img2Img(
                inlineUpscaleFactor = 2.5,
                preUpscale = PreUpscaleConfig.RemoteAlchemist(
                    upscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS,
                    mismatchStrategy = ScaleMismatchStrategy.RESIZE_BEFORE_I2I,
                ),
            ),
        )
        assertEquals(1600, plan.outputWidth)
    }

    @Test
    fun colorMatchingRemainsAnchoredToOriginalSourceReference() = runTest {
        val original = RawPixelImage(
            width = 64,
            height = 64,
            rgba = ByteArray(64 * 64 * 4) { i -> if (i % 4 == 3) 255.toByte() else 100.toByte() },
            hasAlpha = false,
        )
        val config = TileConfig(
            tileSize = 64,
            overlap = 0,
            scaleFactor = 2.0,
            colorMatchMode = ColorMatchMode.LINEAR_GAIN_OFFSET,
            colorMatchClamp = 0.4f,
        )
        val plan = DefaultTilePlanner().plan(64, 64, config, UpscaleModeConfig.Img2Img(inlineUpscaleFactor = 2.0))
        // Simulate a brightened pre-upscaled + i2i tile (+40 brightness drift).
        val driftedTile = RawPixelImage(
            width = 128,
            height = 128,
            rgba = ByteArray(128 * 128 * 4) { i -> if (i % 4 == 3) 255.toByte() else 140.toByte() },
            hasAlpha = false,
        )
        val stitched = DefaultStreamingStitcher().stitch(
            plan = plan,
            tileProvider = { driftedTile },
            sourceReference = original,
        )
        val sample = PixelAssertions.pixelAt(stitched, 64, 64)
        assertTrue(sample[0] < 120, "Expected color match anchored to original (100) to pull drift (140) down, got ${sample[0]}")
    }

    @Test
    fun reconstructPreparationMatchesPrepareForI2iGeometry() {
        val native = makePattern(256, 256)
        ScaleMismatchStrategy.entries.forEach { strategy ->
            val live = PreUpscalePipeline.prepareForI2i(
                preUpscaledTile = native,
                targetWidth = 160,
                targetHeight = 160,
                edgePaddingMode = EdgePaddingMode.MIRROR_REFLECT,
                strategy = strategy,
                reconcileFilter = LocalResizeFilter.BICUBIC_CATMULL_ROM,
            )
            val reconstructed = PreUpscalePipeline.reconstructPreparation(
                preUpscaledWidth = 256,
                preUpscaledHeight = 256,
                targetWidth = 160,
                targetHeight = 160,
                strategy = strategy,
            )
            assertEquals(live.contentWidth, reconstructed.contentWidth)
            assertEquals(live.contentHeight, reconstructed.contentHeight)
            assertEquals(live.requestWidth, reconstructed.requestWidth)
            assertEquals(live.requestHeight, reconstructed.requestHeight)
            assertEquals(live.padRight, reconstructed.padRight)
            assertEquals(live.padBottom, reconstructed.padBottom)
            assertEquals(live.uploadTile.width, reconstructed.uploadTile.width)
            assertEquals(live.uploadTile.height, reconstructed.uploadTile.height)
            assertEquals(live.usedStrategy, reconstructed.usedStrategy)
        }
    }

    @Test
    fun planPass2DryRunPreviewPredictsResplitTileCountsAndWorkerCaps() {
        val planner = DefaultTilePlanner()
        val mode = UpscaleModeConfig.Img2Img(
            models = listOf("DreamShaper XL"),
            inlineUpscaleFactor = 4.0,
            preUpscale = PreUpscaleConfig.RemoteAlchemist(upscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS),
        )

        // 1. Within both 2048px and 1024px worker cap -> no re-split (1 tile at 1024x1024).
        val smallPlan = planner.plan(
            sourceWidth = 256,
            sourceHeight = 256,
            config = TileConfig(tileSize = 512, overlap = 0, scaleFactor = 4.0),
            mode = mode,
        )
        val noResplit = PreUpscalePipeline.planPass2DryRunPreview(
            plan = smallPlan,
            mode = mode,
            tilePlanner = planner,
            workerMaxDimension = 1024,
        )
        assertFalse(noResplit.resplitApplied)
        assertEquals(1, noResplit.tileCount)
        assertEquals(1024, noResplit.requestWidth)
        assertEquals(1024, noResplit.requestHeight)

        // 2. Tight worker cap (256 px) on 256x256 -> 1024x1024 Pass-1 predicts 16 Pass-2 tiles <= 256x256.
        val workerCapped = PreUpscalePipeline.planPass2DryRunPreview(
            plan = smallPlan,
            mode = mode,
            tilePlanner = planner,
            workerMaxDimension = 256,
        )
        assertTrue(workerCapped.resplitApplied)
        assertEquals(16, workerCapped.tileCount)
        assertEquals(256, workerCapped.requestWidth)
        assertEquals(256, workerCapped.requestHeight)
        assertEquals(256, workerCapped.workerMaxDimension)

        // 3. Large tile exceeding hard 2048px ceiling (640x640 -> 2560x2560 Pass-1) predicts re-split even with no worker cap.
        val hardCapPlan = planner.plan(
            sourceWidth = 640,
            sourceHeight = 640,
            config = TileConfig(tileSize = 640, overlap = 0, scaleFactor = 4.0),
            mode = mode,
        )
        val hardCapped = PreUpscalePipeline.planPass2DryRunPreview(
            plan = hardCapPlan,
            mode = mode,
            tilePlanner = planner,
            workerMaxDimension = null,
        )
        assertTrue(hardCapped.resplitApplied)
        assertEquals(16, hardCapped.tileCount)
        assertTrue(hardCapped.requestWidth <= 640 && hardCapped.requestHeight <= 640)
    }
}
