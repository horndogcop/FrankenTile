// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.platform

import net.hordeslop.frankentile.core.model.ExportMetadata
import net.hordeslop.frankentile.core.model.UploadFormat

/**
 * Pure-Kotlin, dependency-free provenance metadata embedder supporting PNG (`iTXt`),
 * JPEG (`APP1` EXIF), and WebP (`RIFF`/`VP8X`/`EXIF`) across all KMP targets.
 * Fails safely by returning the original bytes untouched on malformed or unsupported inputs.
 */
internal object ExportMetadataEmbedder {

    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )
    private val EXIF_HEADER = byteArrayOf('E'.code.toByte(), 'x'.code.toByte(), 'i'.code.toByte(), 'f'.code.toByte(), 0, 0)
    private val USER_COMMENT_ASCII_PREFIX = byteArrayOf(
        'A'.code.toByte(), 'S'.code.toByte(), 'C'.code.toByte(), 'I'.code.toByte(),
        'I'.code.toByte(), 0, 0, 0,
    )
    private const val MAX_ASCII_FIELD_LEN = 2_048
    private const val MAX_JPEG_APP1_PAYLOAD = 65_533 // 65535 - 2-byte length field
    private const val MAX_TIFF_SIZE = MAX_JPEG_APP1_PAYLOAD - 6 // 6-byte "Exif\0\0"
    private const val MAX_USER_COMMENT_TEXT = 48_000

    private val CRC32_TABLE: IntArray = IntArray(256) { n ->
        var c = n
        repeat(8) {
            c = if ((c and 1) != 0) (c ushr 1) xor 0xEDB88320.toInt() else (c ushr 1)
        }
        c
    }

    fun embed(bytes: ByteArray, format: UploadFormat, metadata: ExportMetadata): ByteArray {
        val detected = if (bytes.size >= 3) PlatformCodecHelpers.detectUploadFormat(bytes) else format
        return when (detected) {
            UploadFormat.PNG -> embedPng(bytes, metadata)
            UploadFormat.JPEG -> embedJpeg(bytes, metadata)
            UploadFormat.WEBP -> embedWebp(bytes, metadata)
        }
    }

    private fun embedPng(bytes: ByteArray, metadata: ExportMetadata): ByteArray {
        if (bytes.size < 33) return bytes
        for (i in PNG_SIGNATURE.indices) {
            if (bytes[i] != PNG_SIGNATURE[i]) return bytes
        }
        val ihdrLen = readU32BE(bytes, 8)
        if (!matchesAscii(bytes, 12, "IHDR")) return bytes
        val insertPosLong = 8L + 4L + 4L + ihdrLen + 4L
        if (insertPosLong <= 8L || insertPosLong > bytes.size.toLong()) return bytes
        val insertPos = insertPosLong.toInt()

        val entries = buildList {
            add("Software" to metadata.software)
            add("Description" to metadata.description)
            metadata.originalFileName?.takeIf { it.isNotBlank() }?.let {
                add("FrankenTile-Original-Filename" to it)
            }
            metadata.settingsJson?.takeIf { it.isNotBlank() }?.let {
                add("FrankenTile-Settings" to it)
            }
        }
        val extra = entries.map { (k, v) -> makePngITxtChunk(k, v) }
        val totalExtra = extra.sumOf { it.size }
        val out = ByteArray(bytes.size + totalExtra)
        bytes.copyInto(out, 0, 0, insertPos)
        var pos = insertPos
        for (chunk in extra) {
            chunk.copyInto(out, pos)
            pos += chunk.size
        }
        bytes.copyInto(out, pos, insertPos, bytes.size)
        return out
    }

    private fun makePngITxtChunk(keyword: String, text: String): ByteArray {
        val keyBytes = keyword.encodeToByteArray()
        val textBytes = text.encodeToByteArray()
        // keyword + \0 + compressionFlag(0) + compressionMethod(0) + langTag(\0) + translatedKey(\0) + utf8 text
        val data = ByteArray(keyBytes.size + 5 + textBytes.size)
        keyBytes.copyInto(data, 0)
        // 5 zero bytes already initialized by ByteArray
        textBytes.copyInto(data, keyBytes.size + 5)

        val typeBytes = byteArrayOf('i'.code.toByte(), 'T'.code.toByte(), 'X'.code.toByte(), 't'.code.toByte())
        val crc = computePngCrc32(typeBytes, data)
        val chunk = ByteArray(4 + 4 + data.size + 4)
        writeU32BE(chunk, 0, data.size)
        typeBytes.copyInto(chunk, 4)
        data.copyInto(chunk, 8)
        writeU32BE(chunk, 8 + data.size, crc)
        return chunk
    }

    private fun embedJpeg(bytes: ByteArray, metadata: ExportMetadata): ByteArray {
        if (bytes.size < 4 || bytes[0] != 0xFF.toByte() || bytes[1] != 0xD8.toByte()) return bytes
        var insertPos = 2
        if (bytes.size >= 6 && bytes[2] == 0xFF.toByte() && bytes[3] == 0xE0.toByte()) {
            val app0Len = readU16BE(bytes, 4)
            if (app0Len >= 2 && 4 + app0Len <= bytes.size) {
                insertPos = 4 + app0Len
            }
        }
        val tiff = buildExifTiff(metadata)
        if (tiff.size > MAX_TIFF_SIZE) return bytes
        val payloadLen = EXIF_HEADER.size + tiff.size
        val segLen = 2 + payloadLen
        val app1 = ByteArray(2 + segLen)
        app1[0] = 0xFF.toByte()
        app1[1] = 0xE1.toByte()
        writeU16BE(app1, 2, segLen)
        EXIF_HEADER.copyInto(app1, 4)
        tiff.copyInto(app1, 4 + EXIF_HEADER.size)

        val out = ByteArray(bytes.size + app1.size)
        bytes.copyInto(out, 0, 0, insertPos)
        app1.copyInto(out, insertPos)
        bytes.copyInto(out, insertPos + app1.size, insertPos, bytes.size)
        return out
    }

    private fun embedWebp(bytes: ByteArray, metadata: ExportMetadata): ByteArray {
        if (bytes.size < 20) return bytes
        if (!matchesAscii(bytes, 0, "RIFF") || !matchesAscii(bytes, 8, "WEBP")) return bytes
        val firstSizeLong = readU32LE(bytes, 16)
        val firstPadded = firstSizeLong + (firstSizeLong and 1L)
        if (20L + firstPadded > bytes.size.toLong()) return bytes

        val tiff = buildExifTiff(metadata)
        val exifChunk = makeRiffChunk("EXIF", tiff)

        val body: ByteArray = when {
            matchesAscii(bytes, 12, "VP8X") -> {
                if (firstSizeLong != 10L) return bytes
                buildWebpFromVp8x(bytes, exifChunk) ?: return bytes
            }
            matchesAscii(bytes, 12, "VP8 ") -> {
                if (firstSizeLong < 10L) return bytes
                // VP8 keyframe start code 9D 01 2A at payload offsets 3..5
                if (bytes[23] != 0x9D.toByte() || bytes[24] != 0x01.toByte() || bytes[25] != 0x2A.toByte()) {
                    return bytes
                }
                val width = readU16LE(bytes, 26) and 0x3FFF
                val height = readU16LE(bytes, 28) and 0x3FFF
                if (width <= 0 || height <= 0) return bytes
                val vp8x = makeVp8xChunk(width, height, flags = 0x08)
                concat(vp8x, bytes.copyOfRange(12, bytes.size), exifChunk)
            }
            matchesAscii(bytes, 12, "VP8L") -> {
                if (firstSizeLong < 5L || bytes[20] != 0x2F.toByte()) return bytes
                val bits = readU32LE(bytes, 21)
                val width = ((bits and 0x3FFFL) + 1L).toInt()
                val height = (((bits ushr 14) and 0x3FFFL) + 1L).toInt()
                if (width <= 0 || height <= 0) return bytes
                val hasAlpha = ((bits ushr 28) and 1L) != 0L
                val flags = 0x08 or (if (hasAlpha) 0x10 else 0)
                val vp8x = makeVp8xChunk(width, height, flags = flags)
                concat(vp8x, bytes.copyOfRange(12, bytes.size), exifChunk)
            }
            else -> return bytes
        }

        val out = ByteArray(12 + body.size)
        writeAscii(out, 0, "RIFF")
        writeU32LE(out, 4, (4 + body.size).toLong())
        writeAscii(out, 8, "WEBP")
        body.copyInto(out, 12)
        return out
    }

    private fun buildWebpFromVp8x(bytes: ByteArray, exifChunk: ByteArray): ByteArray? {
        val parts = mutableListOf<ByteArray>()
        var pos = 12
        while (pos + 8 <= bytes.size) {
            val sizeLong = readU32LE(bytes, pos + 4)
            val paddedLong = sizeLong + (sizeLong and 1L)
            val endLong = pos.toLong() + 8L + paddedLong
            if (endLong > bytes.size.toLong()) return null
            val end = endLong.toInt()
            if (matchesAscii(bytes, pos, "EXIF")) {
                pos = end
                continue
            }
            val copy = bytes.copyOfRange(pos, end)
            if (pos == 12 && copy.size >= 18 && matchesAscii(copy, 0, "VP8X")) {
                copy[8] = (copy[8].toInt() or 0x08).toByte()
            }
            parts.add(copy)
            pos = end
        }
        parts.add(exifChunk)
        val total = parts.sumOf { it.size }
        val out = ByteArray(total)
        var offset = 0
        for (p in parts) {
            p.copyInto(out, offset)
            offset += p.size
        }
        return out
    }

    private fun makeVp8xChunk(width: Int, height: Int, flags: Int): ByteArray {
        val payload = ByteArray(10)
        payload[0] = flags.toByte()
        val wm1 = (width - 1).coerceIn(0, 0xFFFFFF)
        val hm1 = (height - 1).coerceIn(0, 0xFFFFFF)
        payload[4] = (wm1 and 0xFF).toByte()
        payload[5] = ((wm1 ushr 8) and 0xFF).toByte()
        payload[6] = ((wm1 ushr 16) and 0xFF).toByte()
        payload[7] = (hm1 and 0xFF).toByte()
        payload[8] = ((hm1 ushr 8) and 0xFF).toByte()
        payload[9] = ((hm1 ushr 16) and 0xFF).toByte()
        return makeRiffChunk("VP8X", payload)
    }

    private fun makeRiffChunk(tag: String, payload: ByteArray): ByteArray {
        val pad = payload.size and 1
        val out = ByteArray(8 + payload.size + pad)
        writeAscii(out, 0, tag)
        writeU32LE(out, 4, payload.size.toLong())
        payload.copyInto(out, 8)
        return out
    }

    private fun buildExifTiff(metadata: ExportMetadata): ByteArray {
        val descBytes = toAsciiCString(metadata.description)
        val swBytes = toAsciiCString(metadata.software)
        val commentJson = metadata.settingsJson?.takeIf { it.isNotBlank() }?.let { raw ->
            val ascii = toAsciiBytes(raw).let { if (it.size > MAX_USER_COMMENT_TEXT) it.copyOf(MAX_USER_COMMENT_TEXT) else it }
            val combined = ByteArray(USER_COMMENT_ASCII_PREFIX.size + ascii.size)
            USER_COMMENT_ASCII_PREFIX.copyInto(combined, 0)
            ascii.copyInto(combined, USER_COMMENT_ASCII_PREFIX.size)
            combined
        }

        val hasComment = commentJson != null
        val ifd0Count = if (hasComment) 3 else 2
        val ifd0Offset = 8
        val ifd0Size = 2 + ifd0Count * 12 + 4
        val exifIfdOffset = ifd0Offset + ifd0Size
        val exifIfdSize = if (hasComment) (2 + 12 + 4) else 0
        val dataStart = exifIfdOffset + exifIfdSize

        val extraChunks = mutableListOf<ByteArray>()
        var dataCursor = dataStart
        fun allocData(bytes: ByteArray): Int {
            val offset = dataCursor
            extraChunks.add(bytes)
            dataCursor += bytes.size
            return offset
        }

        val totalSize = dataStart +
            (if (descBytes.size > 4) descBytes.size else 0) +
            (if (swBytes.size > 4) swBytes.size else 0) +
            (commentJson?.size ?: 0)

        val tiff = ByteArray(totalSize)
        // TIFF header: little-endian ("II"), magic 0x002A, IFD0 offset 8
        tiff[0] = 'I'.code.toByte()
        tiff[1] = 'I'.code.toByte()
        writeU16LE(tiff, 2, 0x002A)
        writeU32LE(tiff, 4, ifd0Offset.toLong())

        var pos = ifd0Offset
        writeU16LE(tiff, pos, ifd0Count)
        pos += 2

        // IFD0 entries sorted in strictly ascending tag order: 0x010E, 0x0131, 0x8769
        pos = writeIfdAsciiEntry(tiff, pos, 0x010E, descBytes, ::allocData)
        pos = writeIfdAsciiEntry(tiff, pos, 0x0131, swBytes, ::allocData)
        if (commentJson != null) {
            writeU16LE(tiff, pos, 0x8769) // ExifIFDPointer
            writeU16LE(tiff, pos + 2, 4) // LONG
            writeU32LE(tiff, pos + 4, 1L)
            writeU32LE(tiff, pos + 8, exifIfdOffset.toLong())
            pos += 12
        }
        writeU32LE(tiff, pos, 0L) // next IFD = none

        if (commentJson != null) {
            var epos = exifIfdOffset
            writeU16LE(tiff, epos, 1)
            epos += 2
            val commentOffset = allocData(commentJson)
            writeU16LE(tiff, epos, 0x9286) // UserComment
            writeU16LE(tiff, epos + 2, 7) // UNDEFINED
            writeU32LE(tiff, epos + 4, commentJson.size.toLong())
            writeU32LE(tiff, epos + 8, commentOffset.toLong())
            epos += 12
            writeU32LE(tiff, epos, 0L)
        }

        var dpos = dataStart
        for (chunk in extraChunks) {
            chunk.copyInto(tiff, dpos)
            dpos += chunk.size
        }
        return tiff
    }

    private fun writeIfdAsciiEntry(
        tiff: ByteArray,
        pos: Int,
        tag: Int,
        value: ByteArray,
        allocData: (ByteArray) -> Int,
    ): Int {
        writeU16LE(tiff, pos, tag)
        writeU16LE(tiff, pos + 2, 2) // ASCII
        writeU32LE(tiff, pos + 4, value.size.toLong())
        if (value.size <= 4) {
            value.copyInto(tiff, pos + 8)
        } else {
            val offset = allocData(value)
            writeU32LE(tiff, pos + 8, offset.toLong())
        }
        return pos + 12
    }

    private fun toAsciiCString(input: String): ByteArray {
        val body = toAsciiBytes(input.take(MAX_ASCII_FIELD_LEN))
        val out = ByteArray(body.size + 1)
        body.copyInto(out, 0)
        return out
    }

    private fun toAsciiBytes(input: String): ByteArray {
        val out = ByteArray(input.length)
        for (i in input.indices) {
            val code = input[i].code
            out[i] = if (code in 0x20..0x7E) code.toByte() else '?'.code.toByte()
        }
        return out
    }

    private fun computePngCrc32(type: ByteArray, data: ByteArray): Int {
        var crc = 0xFFFFFFFF.toInt()
        for (b in type) {
            crc = CRC32_TABLE[(crc xor (b.toInt() and 0xFF)) and 0xFF] xor (crc ushr 8)
        }
        for (b in data) {
            crc = CRC32_TABLE[(crc xor (b.toInt() and 0xFF)) and 0xFF] xor (crc ushr 8)
        }
        return crc xor 0xFFFFFFFF.toInt()
    }

    private fun matchesAscii(bytes: ByteArray, offset: Int, text: String): Boolean {
        if (offset < 0 || offset + text.length > bytes.size) return false
        for (i in text.indices) {
            if (bytes[offset + i] != text[i].code.toByte()) return false
        }
        return true
    }

    private fun writeAscii(out: ByteArray, offset: Int, text: String) {
        for (i in text.indices) {
            out[offset + i] = text[i].code.toByte()
        }
    }

    private fun concat(vararg arrays: ByteArray): ByteArray {
        val total = arrays.sumOf { it.size }
        val out = ByteArray(total)
        var pos = 0
        for (a in arrays) {
            a.copyInto(out, pos)
            pos += a.size
        }
        return out
    }

    private fun readU16BE(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)

    private fun writeU16BE(b: ByteArray, o: Int, v: Int) {
        b[o] = ((v ushr 8) and 0xFF).toByte()
        b[o + 1] = (v and 0xFF).toByte()
    }

    private fun readU16LE(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    private fun writeU16LE(b: ByteArray, o: Int, v: Int) {
        b[o] = (v and 0xFF).toByte()
        b[o + 1] = ((v ushr 8) and 0xFF).toByte()
    }

    private fun readU32BE(b: ByteArray, o: Int): Long =
        ((b[o].toLong() and 0xFFL) shl 24) or
            ((b[o + 1].toLong() and 0xFFL) shl 16) or
            ((b[o + 2].toLong() and 0xFFL) shl 8) or
            (b[o + 3].toLong() and 0xFFL)

    private fun writeU32BE(b: ByteArray, o: Int, v: Int) {
        b[o] = ((v ushr 24) and 0xFF).toByte()
        b[o + 1] = ((v ushr 16) and 0xFF).toByte()
        b[o + 2] = ((v ushr 8) and 0xFF).toByte()
        b[o + 3] = (v and 0xFF).toByte()
    }

    private fun readU32LE(b: ByteArray, o: Int): Long =
        (b[o].toLong() and 0xFFL) or
            ((b[o + 1].toLong() and 0xFFL) shl 8) or
            ((b[o + 2].toLong() and 0xFFL) shl 16) or
            ((b[o + 3].toLong() and 0xFFL) shl 24)

    private fun writeU32LE(b: ByteArray, o: Int, v: Long) {
        b[o] = (v and 0xFFL).toByte()
        b[o + 1] = ((v ushr 8) and 0xFFL).toByte()
        b[o + 2] = ((v ushr 16) and 0xFFL).toByte()
        b[o + 3] = ((v ushr 24) and 0xFFL).toByte()
    }
}
