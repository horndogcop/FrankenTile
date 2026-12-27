// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.model

import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Rounds positive [value] up to the nearest multiple of [multiple] (returns 0 for non-positive inputs).
 */
fun ceilToMultiple(value: Int, multiple: Int): Int {
    require(multiple > 0) { "multiple must be positive" }
    if (value <= 0) return 0
    val remainder = value % multiple
    return if (remainder == 0) value else value + (multiple - remainder)
}

/**
 * Computes `ceil(numerator / denominator)` using integer arithmetic (returns 0 for non-positive numerators).
 */
fun ceilDiv(numerator: Int, denominator: Int): Int {
    require(denominator > 0) { "denominator must be positive" }
    if (numerator <= 0) return 0
    return (numerator + denominator - 1) / denominator
}

/**
 * Equivalent to [runCatching] for `suspend` blocks, rethrowing [CancellationException]
 * so structured coroutine cancellation is never swallowed.
 */
suspend inline fun <T> runSuspendCatching(block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        Result.failure(t)
    }

/**
 * Strips any accidental `data:image/...;base64,` prefix and surrounding whitespace so
 * base64 payloads strictly conform to AI Horde's raw-base64 contract.
 */
fun stripDataUrlPrefix(input: String): String {
    val trimmed = input.trim()
    val marker = ";base64,"
    return if (trimmed.startsWith("data:", ignoreCase = true) && trimmed.contains(marker, ignoreCase = true)) {
        val idx = trimmed.indexOf(marker, ignoreCase = true)
        trimmed.substring(idx + marker.length).trim()
    } else {
        trimmed
    }
}

/**
 * Formats a finite [Double] with fixed decimal places (0..4) identically across JVM,
 * Android, iOS, and Kotlin/Wasm without relying on JVM-only `String.format`.
 */
fun formatDecimal(value: Double, decimals: Int = 2): String {
    val clampedDecimals = decimals.coerceIn(0, 4)
    if (clampedDecimals == 0) return value.roundToLong().toString()
    var factor = 1L
    repeat(clampedDecimals) { factor *= 10L }
    val scaled = (value * factor).roundToLong()
    val sign = if (scaled < 0L) "-" else ""
    val absScaled = abs(scaled)
    val whole = absScaled / factor
    val frac = (absScaled % factor).toString().padStart(clampedDecimals, '0')
    return "$sign$whole.$frac"
}

/** Formats a decimal without trailing fractional zeroes (e.g. `7.0` → `"7"`, `7.50` → `"7.5"`). */
fun formatCleanDecimal(value: Double, maxDecimals: Int = 1): String =
    formatDecimal(value, maxDecimals).let { formatted ->
        if ('.' in formatted) formatted.trimEnd('0').trimEnd('.') else formatted
    }

/** Formats a millisecond poll interval as clean seconds (e.g. `2000L` → `"2"`, `2500L` → `"2.5"`). */
fun formatPollIntervalSeconds(intervalMs: Long): String =
    formatCleanDecimal(intervalMs.toDouble() / 1_000.0, maxDecimals = 3)

/**
 * Parses a decimal seconds string (supporting `.` or `,` decimal separators) into milliseconds,
 * returning `null` for blank, non-numeric, non-finite, negative, or out-of-range inputs.
 */
fun parsePollIntervalSecondsToMs(raw: String): Long? {
    val normalized = raw.trim().replace(',', '.')
    if (normalized.isEmpty()) return null
    val seconds = normalized.toDoubleOrNull() ?: return null
    if (!seconds.isFinite() || seconds < 0.0 || seconds > 86_400.0) return null
    return (seconds * 1_000.0).roundToLong()
}
