// SPDX-License-Identifier: Apache-2.0 OR Unlicense
package net.hordeslop.frankentile.ui.design

import kotlin.math.abs
import kotlin.math.roundToInt

/** Maximum discrete Win32 trackbar ticks drawn before a divisor stride decimates dense ranges. */
const val WIN32_SLIDER_MAX_TICKS: Int = 21

/** Default interval count used for unstepped continuous sliders (every position is reachable). */
const val WIN32_SLIDER_CONTINUOUS_INTERVALS: Int = 8

/**
 * Resolves normalized `[0f, 1f]` stop fractions for a slider from explicit [snapStops] or
 * uniform Material-style [steps] (interior stop count) using integer index division.
 *
 * Returns an empty list for unstepped continuous sliders (`steps <= 0 && snapStops.isEmpty()`).
 */
fun resolveSliderStopFractions(
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    snapStops: List<Float> = emptyList(),
): List<Float> {
    val span = valueRange.endInclusive - valueRange.start
    if (snapStops.isNotEmpty()) {
        if (span <= 0f) return listOf(0f)
        val sorted = snapStops
            .asSequence()
            .filter { it.isFinite() }
            .map { ((it - valueRange.start) / span).coerceIn(0f, 1f) }
            .sorted()
            .toList()
        if (sorted.isEmpty()) return emptyList()
        val deduped = ArrayList<Float>(sorted.size)
        for (frac in sorted) {
            if (deduped.isEmpty() || abs(frac - deduped.last()) > 1e-5f) {
                deduped.add(frac)
            }
        }
        return deduped
    }
    if (steps > 0) {
        if (span <= 0f) return listOf(0f)
        val intervals = steps + 1
        return List(intervals + 1) { index -> index.toFloat() / intervals.toFloat() }
    }
    return emptyList()
}

/**
 * Computes normalized `[0f, 1f]` tick coordinates for [ClassicWin32SkinRenderer.Slider] so that
 * 100% of rendered ticks fall on reachable thumb stop positions:
 * - Sparse discrete ranges (`<= maxTicks` stops): one tick at every valid stop.
 * - Dense discrete ranges (`> maxTicks` stops): selects a clean divisor stride over stop
 *   intervals (falling back to ceiling stride plus final stop for prime interval counts),
 *   always preserving both endpoints and landing strictly on reachable stop indices.
 * - Continuous sliders (`steps <= 0 && snapStops.isEmpty()`): evenly spaced ticks along `0f..1f`.
 */
/**
 * Maps explicit preset [tickValues] within [valueRange] to sorted, deduplicated normalized
 * `[0f, 1f]` fractions. Unlike uniform Material step ticks, preset ticks stay visible even
 * when the dynamic range endpoint is not a multiple of the snap interval (e.g. overlap max 127).
 */
fun resolvePresetTickFractions(
    valueRange: ClosedFloatingPointRange<Float>,
    tickValues: List<Float>,
): List<Float> {
    val span = valueRange.endInclusive - valueRange.start
    if (span <= 0f || tickValues.isEmpty()) {
        return if (tickValues.isNotEmpty() && valueRange.start in tickValues) listOf(0f) else emptyList()
    }
    val sorted = tickValues
        .asSequence()
        .filter { it.isFinite() && it >= valueRange.start - 1e-4f && it <= valueRange.endInclusive + 1e-4f }
        .map { ((it - valueRange.start) / span).coerceIn(0f, 1f) }
        .sorted()
        .toList()
    if (sorted.isEmpty()) return emptyList()
    val deduped = ArrayList<Float>(sorted.size)
    for (frac in sorted) {
        if (deduped.isEmpty() || abs(frac - deduped.last()) > 1e-5f) {
            deduped.add(frac)
        }
    }
    return deduped
}

fun resolveWin32SliderTickFractions(
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    snapStops: List<Float> = emptyList(),
    maxTicks: Int = WIN32_SLIDER_MAX_TICKS,
    tickValues: List<Float> = emptyList(),
): List<Float> {
    if (tickValues.isNotEmpty()) {
        return resolvePresetTickFractions(valueRange, tickValues)
    }
    val stopFractions = resolveSliderStopFractions(valueRange, steps, snapStops)
    if (stopFractions.isEmpty()) {
        if (valueRange.endInclusive <= valueRange.start) return listOf(0f)
        return List(WIN32_SLIDER_CONTINUOUS_INTERVALS + 1) { idx ->
            idx.toFloat() / WIN32_SLIDER_CONTINUOUS_INTERVALS.toFloat()
        }
    }
    val safeMaxTicks = maxTicks.coerceAtLeast(2)
    if (stopFractions.size <= safeMaxTicks) {
        return stopFractions
    }
    val intervals = stopFractions.size - 1
    var chosenStride: Int? = null
    for (stride in 2..intervals) {
        if (intervals % stride == 0) {
            val tickCount = (intervals / stride) + 1
            if (tickCount in 4..safeMaxTicks) {
                chosenStride = stride
                break
            }
        }
    }
    if (chosenStride != null) {
        return (0..intervals step chosenStride).map { stopFractions[it] }
    }
    val fallbackStride = ((intervals + safeMaxTicks - 2) / (safeMaxTicks - 1)).coerceAtLeast(2)
    val indices = LinkedHashSet<Int>()
    for (idx in 0 until intervals step fallbackStride) {
        indices.add(idx)
    }
    indices.add(intervals)
    return indices.map { stopFractions[it] }
}

/**
 * Checks whether explicit [snapStops] divide [valueRange] into uniform intervals so Material 3
 * [androidx.compose.material3.Slider] can safely receive `steps = snapStops.size - 2`.
 */
internal fun areSliderStopsUniform(
    valueRange: ClosedFloatingPointRange<Float>,
    snapStops: List<Float>,
): Boolean {
    if (snapStops.size < 2) return false
    val span = valueRange.endInclusive - valueRange.start
    if (span <= 0f) return false
    val intervals = snapStops.size - 1
    for (i in snapStops.indices) {
        val expected = valueRange.start + span * (i.toFloat() / intervals.toFloat())
        if (abs(snapStops[i] - expected) > span * 1e-4f + 1e-5f) {
            return false
        }
    }
    return true
}

/**
 * Snaps [raw] to the nearest valid stop within [valueRange] described by [snapStops] or [steps].
 */
fun snapSliderValue(
    raw: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    snapStops: List<Float> = emptyList(),
): Float {
    val clamped = raw.coerceIn(valueRange.start, valueRange.endInclusive)
    if (snapStops.isNotEmpty()) {
        var best = snapStops.first().coerceIn(valueRange.start, valueRange.endInclusive)
        var bestDist = abs(best - clamped)
        for (i in 1 until snapStops.size) {
            val candidate = snapStops[i].coerceIn(valueRange.start, valueRange.endInclusive)
            val dist = abs(candidate - clamped)
            if (dist < bestDist) {
                best = candidate
                bestDist = dist
            }
        }
        return best
    }
    if (steps > 0) {
        val span = valueRange.endInclusive - valueRange.start
        if (span <= 0f) return valueRange.start
        val intervals = steps + 1
        val index = (((clamped - valueRange.start) / span) * intervals)
            .roundToInt()
            .coerceIn(0, intervals)
        return when (index) {
            0 -> valueRange.start
            intervals -> valueRange.endInclusive
            else -> valueRange.start + (span * index.toFloat() / intervals.toFloat())
        }
    }
    return clamped
}
