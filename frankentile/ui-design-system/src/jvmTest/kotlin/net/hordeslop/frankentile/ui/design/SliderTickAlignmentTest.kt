// SPDX-License-Identifier: Apache-2.0 OR Unlicense
package net.hordeslop.frankentile.ui.design

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SliderTickAlignmentTest {

    @Test
    fun sparseDiscreteSliderDrawsOneTickPerReachableStop() {
        val range = 0.5f..4.0f
        val ticks = resolveWin32SliderTickFractions(valueRange = range, steps = 13)
        assertEquals(15, ticks.size)
        ticks.forEachIndexed { idx, frac ->
            assertEquals(idx.toFloat() / 14f, frac, 1e-5f)
        }
    }

    @Test
    fun denoisingAndHiresDenoisingTicksMatchEveryStopFraction() {
        val denoiseRange = 0.05f..0.95f
        val denoiseTicks = resolveWin32SliderTickFractions(valueRange = denoiseRange, steps = 17)
        assertEquals(19, denoiseTicks.size)
        assertEquals(0f, denoiseTicks.first(), 1e-5f)
        assertEquals(1f, denoiseTicks.last(), 1e-5f)

        val hiresRange = 0.05f..1.0f
        val hiresTicks = resolveWin32SliderTickFractions(valueRange = hiresRange, steps = 18)
        assertEquals(20, hiresTicks.size)
        assertEquals(0f, hiresTicks.first(), 1e-5f)
        assertEquals(1f, hiresTicks.last(), 1e-5f)
    }

    @Test
    fun denseRangesUseCleanDivisorStrideSoEveryTickIsOnValidStop() {
        val cases = listOf(
            Triple(256f..2048f, 27, 15),
            Triple(0f..2.0f, 39, 21),
            Triple(0.5f..5.0f, 44, 16),
            Triple(0f..32f, 31, 17),
        )
        for ((range, steps, expectedCount) in cases) {
            val validStops = resolveSliderStopFractions(valueRange = range, steps = steps).toSet()
            val ticks = resolveWin32SliderTickFractions(valueRange = range, steps = steps)
            assertEquals(expectedCount, ticks.size)
            assertEquals(0f, ticks.first(), 1e-5f)
            assertEquals(1f, ticks.last(), 1e-5f)
            for (tick in ticks) {
                assertTrue(
                    validStops.any { abs(it - tick) < 1e-5f },
                    "Tick fraction $tick is not a reachable stop for range=$range steps=$steps",
                )
            }
        }
    }

    @Test
    fun nonUniformOverlapSnapStopsPlaceEveryTickOnExactStopCoordinate() {
        val overlapStops = buildList {
            var v = 0
            while (v < 255) {
                add(v.toFloat())
                v += 16
            }
            add(255f)
        }
        val range = 0f..255f
        val ticks = resolveWin32SliderTickFractions(valueRange = range, snapStops = overlapStops)
        assertEquals(overlapStops.size, ticks.size)
        ticks.forEachIndexed { idx, frac ->
            assertEquals(overlapStops[idx] / 255f, frac, 1e-5f)
        }
    }

    @Test
    fun degenerateAndContinuousSlidersProduceValidTickFractions() {
        val singleStop = resolveWin32SliderTickFractions(
            valueRange = 256f..256f,
            snapStops = listOf(256f),
        )
        assertEquals(listOf(0f), singleStop)

        val continuous = resolveWin32SliderTickFractions(valueRange = 0f..1f, steps = 0)
        assertEquals(WIN32_SLIDER_CONTINUOUS_INTERVALS + 1, continuous.size)
        assertEquals(0f, continuous.first(), 1e-5f)
        assertEquals(1f, continuous.last(), 1e-5f)
    }

    @Test
    fun win32SliderSetProgressSnapsToDiscreteStops() = runComposeUiTest {
        val skin = win32FrankenTileSkin(isDark = false)
        var current by mutableFloatStateOf(0.35f)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                FtSlider(
                    value = current,
                    onValueChange = { current = it },
                    valueRange = 0.05f..0.95f,
                    steps = 17,
                    modifier = Modifier.testTag("discrete_win32_slider"),
                )
            }
        }
        val setProgress = onNodeWithTag("discrete_win32_slider")
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsActions.SetProgress)
        assertTrue(setProgress != null)
        runOnUiThread {
            setProgress.action?.invoke(0.417f)
        }
        assertEquals(0.40f, current, 1e-4f)
    }

    @Test
    fun presetTickValuesStayVisibleForLowNonUniformOverlapRange() {
        val presets = listOf(0f, 32f, 64f, 96f)
        val range = 0f..127f
        val snapStops = listOf(0f, 16f, 32f, 48f, 64f, 80f, 96f, 112f, 127f)

        val direct = resolvePresetTickFractions(valueRange = range, tickValues = presets)
        val win32Ticks = resolveWin32SliderTickFractions(
            valueRange = range,
            steps = 0,
            snapStops = snapStops,
            tickValues = presets,
        )

        assertEquals(4, direct.size)
        assertEquals(direct, win32Ticks)
        presets.forEachIndexed { idx, preset ->
            assertEquals(preset / 127f, win32Ticks[idx], 1e-5f)
        }
    }

    @Test
    fun presetTickValuesExcludeOutOfRangePresetsAndSkipNonPresetStops() {
        val presets = listOf(256f, 512f, 768f, 1024f)
        val range = 256f..576f
        val ticks = resolvePresetTickFractions(valueRange = range, tickValues = presets)

        assertEquals(2, ticks.size)
        assertEquals(0f, ticks[0], 1e-5f)
        assertEquals((512f - 256f) / (576f - 256f), ticks[1], 1e-5f)
    }

    @Test
    fun modernSliderWithPresetTickValuesAcceptsNonUniformOverlapRange() = runComposeUiTest {
        val skin = modernFrankenTileSkin(isDark = false)
        var current by mutableFloatStateOf(32f)
        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                FtSlider(
                    value = current,
                    onValueChange = { current = it },
                    valueRange = 0f..127f,
                    steps = 0,
                    snapStops = listOf(0f, 16f, 32f, 48f, 64f, 80f, 96f, 112f, 127f),
                    tickValues = listOf(0f, 32f, 64f, 96f),
                    modifier = Modifier.testTag("preset_ticks_modern_slider"),
                )
            }
        }
        onNodeWithTag("preset_ticks_modern_slider").assertExists()
    }
}
