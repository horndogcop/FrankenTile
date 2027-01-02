// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.imaging

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BenchmarkSamplesTest {

    private val generator = DefaultSyntheticSampleGenerator()

    @Test
    fun allPresetsGenerateDeterministicImagesWithExpectedDimensions() {
        for (preset in BenchmarkSamplePreset.entries) {
            val first = generator.generate(preset)
            val second = generator.generate(preset)
            assertEquals(preset.defaultWidth, first.width, "width mismatch for ${preset.id}")
            assertEquals(preset.defaultHeight, first.height, "height mismatch for ${preset.id}")
            assertEquals(first.width * first.height * 4, first.rgba.size)
            assertContentEquals(first.rgba, second.rgba, "non-deterministic pixels for ${preset.id}")
        }
    }

    @Test
    fun alphaSamplesContainBothTransparentAndOpaquePixels() {
        for (preset in listOf(
            BenchmarkSamplePreset.PIXEL_SPRITE,
            BenchmarkSamplePreset.PORTRAIT_ALPHA_CUTOUT,
            BenchmarkSamplePreset.SYNTHETIC_GRID,
        )) {
            val image = generator.generate(preset)
            assertTrue(image.hasAlpha, "${preset.id} must declare hasAlpha = true")
            var hasTransparent = false
            var hasOpaque = false
            var i = 3
            while (i < image.rgba.size) {
                val a = image.rgba[i].toInt() and 0xFF
                if (a == 0) hasTransparent = true
                if (a == 255) hasOpaque = true
                if (hasTransparent && hasOpaque) break
                i += 4
            }
            assertTrue(hasTransparent, "${preset.id} must include transparent cutout pixels")
            assertTrue(hasOpaque, "${preset.id} must include opaque subject pixels")
        }
    }

    @Test
    fun lineArtAndBotanicalSamplesHaveExpectedContrastAndVariance() {
        val lineArt = generator.generate(BenchmarkSamplePreset.LINE_ART_MICRO_TEXT)
        var minLum = 255
        var maxLum = 0
        var i = 0
        while (i < lineArt.rgba.size) {
            val r = lineArt.rgba[i].toInt() and 0xFF
            if (r < minLum) minLum = r
            if (r > maxLum) maxLum = r
            i += 4
        }
        assertTrue(minLum < 30 && maxLum > 240, "line art must be high contrast (min=$minLum, max=$maxLum)")

        val foliage = generator.generate(BenchmarkSamplePreset.BOTANICAL_TEXTURE)
        val distinctGreens = HashSet<Int>()
        i = 1
        while (i < foliage.rgba.size) {
            distinctGreens.add(foliage.rgba[i].toInt() and 0xFF)
            if (distinctGreens.size >= 40) break
            i += 4
        }
        assertTrue(distinctGreens.size >= 40, "foliage sample must exhibit rich green tonal variance")
    }
}
