// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.model

import kotlin.math.abs
import kotlin.math.roundToLong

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
