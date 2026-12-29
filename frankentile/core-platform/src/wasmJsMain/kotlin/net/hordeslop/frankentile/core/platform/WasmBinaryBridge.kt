// SPDX-License-Identifier: Apache-2.0 OR Unlicense

@file:OptIn(ExperimentalWasmJsInterop::class)

package net.hordeslop.frankentile.core.platform

import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny

private val jsIsLittleEndianHost: Boolean =
    js("new Uint8Array(new Uint16Array([1]).buffer)[0] === 1")

private fun jsNewUint8Array(length: Int): JsAny =
    js("new Uint8Array(length)")

private fun jsUint8ArrayLength(bytes: JsAny): Int =
    js("bytes.byteLength | 0")

private fun jsAlignedInt32View(bytes: JsAny): JsAny? =
    js("((bytes.byteOffset & 3) === 0) ? new Int32Array(bytes.buffer, bytes.byteOffset, bytes.byteLength >> 2) : null")

private fun jsReadByte(bytes: JsAny, index: Int): Int =
    js("bytes[index] | 0")

private fun jsWriteByte(bytes: JsAny, index: Int, value: Int): Unit =
    js("(() => { bytes[index] = value & 0xFF; })()")

private fun jsReadInt32(view: JsAny, intIndex: Int): Int =
    js("view[intIndex] | 0")

private fun jsWrite8Int32(
    view: JsAny,
    intIndex: Int,
    w0: Int,
    w1: Int,
    w2: Int,
    w3: Int,
    w4: Int,
    w5: Int,
    w6: Int,
    w7: Int,
): Unit = js(
    "(() => { view[intIndex] = w0; view[intIndex + 1] = w1; view[intIndex + 2] = w2; view[intIndex + 3] = w3; view[intIndex + 4] = w4; view[intIndex + 5] = w5; view[intIndex + 6] = w6; view[intIndex + 7] = w7; })()",
)

private fun jsWriteInt32(view: JsAny, intIndex: Int, value: Int): Unit =
    js("(() => { view[intIndex] = value; })()")

private fun packIntLE(bytes: ByteArray, offset: Int): Int =
    (bytes[offset].toInt() and 0xFF) or
        ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
        ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
        ((bytes[offset + 3].toInt() and 0xFF) shl 24)

private fun unpackIntLE(word: Int, out: ByteArray, offset: Int) {
    out[offset] = (word and 0xFF).toByte()
    out[offset + 1] = ((word ushr 8) and 0xFF).toByte()
    out[offset + 2] = ((word ushr 16) and 0xFF).toByte()
    out[offset + 3] = ((word ushr 24) and 0xFF).toByte()
}

/**
 * Copies a Kotlin/Wasm [ByteArray] into a JavaScript `Uint8Array` using batched
 * 32-bit word writes when aligned on little-endian hosts — zero base64 overhead.
 */
internal fun ByteArray.toJsUint8Array(): JsAny {
    val out = jsNewUint8Array(size)
    if (isEmpty()) return out
    var offset = 0
    if (jsIsLittleEndianHost) {
        val intView = jsAlignedInt32View(out)
        if (intView != null) {
            val intCount = size ushr 2
            var intIdx = 0
            while (intIdx + 8 <= intCount) {
                val base = intIdx shl 2
                jsWrite8Int32(
                    view = intView,
                    intIndex = intIdx,
                    w0 = packIntLE(this, base),
                    w1 = packIntLE(this, base + 4),
                    w2 = packIntLE(this, base + 8),
                    w3 = packIntLE(this, base + 12),
                    w4 = packIntLE(this, base + 16),
                    w5 = packIntLE(this, base + 20),
                    w6 = packIntLE(this, base + 24),
                    w7 = packIntLE(this, base + 28),
                )
                intIdx += 8
            }
            while (intIdx < intCount) {
                jsWriteInt32(intView, intIdx, packIntLE(this, intIdx shl 2))
                intIdx++
            }
            offset = intCount shl 2
        }
    }
    while (offset < size) {
        jsWriteByte(out, offset, this[offset].toInt() and 0xFF)
        offset++
    }
    return out
}

/**
 * Copies a JavaScript `Uint8Array` (or `Uint8ClampedArray`) into a Kotlin/Wasm [ByteArray]
 * using 32-bit word reads when aligned on little-endian hosts — zero base64 overhead.
 */
internal fun JsAny.toKotlinByteArray(): ByteArray {
    val len = jsUint8ArrayLength(this)
    if (len <= 0) return ByteArray(0)
    val out = ByteArray(len)
    var offset = 0
    if (jsIsLittleEndianHost) {
        val intView = jsAlignedInt32View(this)
        if (intView != null) {
            val intCount = len ushr 2
            var intIdx = 0
            while (intIdx < intCount) {
                unpackIntLE(jsReadInt32(intView, intIdx), out, intIdx shl 2)
                intIdx++
            }
            offset = intCount shl 2
        }
    }
    while (offset < len) {
        out[offset] = jsReadByte(this, offset).toByte()
        offset++
    }
    return out
}
