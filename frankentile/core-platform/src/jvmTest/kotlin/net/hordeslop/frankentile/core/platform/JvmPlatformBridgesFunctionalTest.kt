// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.platform

import kotlinx.coroutines.test.runTest
import net.hordeslop.frankentile.core.model.ExportConfig
import net.hordeslop.frankentile.core.model.ExportFormat
import net.hordeslop.frankentile.core.model.ExportMetadata
import net.hordeslop.frankentile.core.model.SaveLocationMode
import net.hordeslop.frankentile.core.model.TileConfig
import net.hordeslop.frankentile.core.model.UploadFormat
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.buildExportSettingsJson
import java.nio.file.Files
import java.util.zip.CRC32
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JvmPlatformBridgesFunctionalTest {

    @Test
    fun imageCodecRoundTripsPngAndFlattensAlphaForJpeg() = runTest {
        val codec = JvmImageCodec()
        val img = RawPixelImage(
            width = 2,
            height = 2,
            rgba = byteArrayOf(
                255.toByte(), 0, 0, 255.toByte(),
                0, 255.toByte(), 0, 128.toByte(),
                0, 0, 255.toByte(), 255.toByte(),
                255.toByte(), 255.toByte(), 0, 0,
            ),
            hasAlpha = true,
        )

        val pngBytes = codec.encode(img, UploadFormat.PNG, quality = 95)
        val meta = codec.decodeMetadata(pngBytes, fileName = "test.png")
        assertEquals(2, meta.width)
        assertEquals(2, meta.height)
        assertTrue(meta.hasAlpha)
        assertEquals(UploadFormat.PNG, meta.sourceFormat)

        val decodedPng = codec.decodeRgba(pngBytes)
        assertEquals(2, decodedPng.width)
        assertEquals(2, decodedPng.height)
        assertTrue(decodedPng.hasAlpha)
        assertEquals(255, decodedPng.rgba[0].toInt() and 0xFF)
        assertEquals(128, decodedPng.rgba[7].toInt() and 0xFF)
        assertEquals(0, decodedPng.rgba[15].toInt() and 0xFF)

        val jpgExport = codec.encodeExport(img, ExportConfig(ExportFormat.JPEG, quality = 90), UploadFormat.PNG)
        assertEquals(UploadFormat.JPEG, jpgExport.format)
        assertEquals("jpg", jpgExport.extension)
        assertEquals("image/jpeg", jpgExport.mimeType)
        assertEquals(UploadFormat.JPEG, PlatformCodecHelpers.detectUploadFormat(jpgExport.bytes))
        val decodedJpg = codec.decodeRgba(jpgExport.bytes)
        assertEquals(2, decodedJpg.width)
        assertEquals(2, decodedJpg.height)
        assertEquals(255, decodedJpg.rgba[15].toInt() and 0xFF)

        val webpExport = codec.encodeExport(img, ExportConfig(ExportFormat.WEBP, quality = 90), UploadFormat.PNG)
        val detectedWebp = PlatformCodecHelpers.detectUploadFormat(webpExport.bytes)
        assertEquals(detectedWebp, webpExport.format)
        assertEquals(PlatformCodecHelpers.extensionFor(detectedWebp), webpExport.extension)
        assertEquals(PlatformCodecHelpers.mimeTypeFor(detectedWebp), webpExport.mimeType)
    }

    @Test
    fun fileStoresHandleTraversalKeysAtomicUpdatesAndKeyStoreLifecycle() = runTest {
        val tempDir = Files.createTempDirectory("ft-platform-test")
        try {
            val blobs = JvmBlobStorage(tempDir.resolve("blobs"))
            val safeKey = "job/1/../tile.bin"
            blobs.put(safeKey, byteArrayOf(1, 2, 3, 4))
            blobs.put("other/a.bin", byteArrayOf(5, 6))

            assertContentEquals(byteArrayOf(1, 2, 3, 4), blobs.get(safeKey))
            assertEquals(listOf(safeKey), blobs.keys("job/"))
            assertEquals(6L, blobs.totalBytes())

            val longKey = "job/job-1798448800000-1/preupscale/tile-0001-0002/RealESRGAN_x4plus_anime_6B/CodeFormers,GFPGAN,GFPGANv1.3,RestoreFormer.bin"
            val longBytes = byteArrayOf(10, 20, 30)
            blobs.put(longKey, longBytes)
            assertContentEquals(longBytes, blobs.get(longKey))
            assertEquals(3L, blobs.sizeOf(longKey))
            assertEquals(9L, blobs.totalBytes())
            assertEquals(listOf(safeKey, longKey).sorted(), blobs.keys("job/"))
            blobs.delete(longKey)
            assertNull(blobs.get(longKey))
            assertFalse(blobs.keys("job/").contains(longKey))
            assertEquals(6L, blobs.totalBytes())

            // Legacy un-hashed hex blob (longer than 40 bytes, <= 200 hex chars) remains readable
            val legacyKey = "job/legacy-preupscale/RealESRGAN_x4plus/none.bin"
            val legacyPath = tempDir.resolve("blobs").resolve(PlatformCodecHelpers.encodeLegacyHexStorageKey(legacyKey))
            Files.write(legacyPath, byteArrayOf(7, 8, 9))
            assertContentEquals(byteArrayOf(7, 8, 9), blobs.get(legacyKey))
            assertEquals(3L, blobs.sizeOf(legacyKey))
            assertTrue(blobs.keys("job/legacy-").contains(legacyKey))
            blobs.delete(legacyKey)
            assertNull(blobs.get(legacyKey))

            blobs.delete(safeKey)
            assertNull(blobs.get(safeKey))

            val state = JvmAtomicTextStore(tempDir.resolve("state"))
            state.write("../settings.json", """{"v":1}""")
            state.write("settings.json", """{"v":2}""")
            assertEquals("""{"v":2}""", state.read("settings.json"))
            state.delete("settings.json")
            assertNull(state.read("settings.json"))

            val keys = JvmSecureKeyStore(tempDir.resolve("api.key"))
            assertNull(keys.readApiKey())
            keys.writeApiKey("  abc-123  ")
            assertEquals("abc-123", keys.readApiKey())
            keys.clearApiKey()
            assertNull(keys.readApiKey())

            val downloadsDir = tempDir.resolve("exports")
            val privateDir = tempDir.resolve("private-exports")
            val exporter = JvmFileBridge(
                privateDirProvider = { privateDir },
                exportDirProvider = { downloadsDir },
            )
            val p1 = exporter.saveImage(byteArrayOf(9, 8), "../../out.png", "image/png").getOrThrow()
            val p2 = exporter.saveImage(byteArrayOf(7, 6), "../../out.png", "image/png").getOrThrow()
            assertTrue(p1 != p2, "Duplicate save names must not overwrite existing files")
            assertTrue(p1.startsWith(downloadsDir.toAbsolutePath().toString()))
            val pPrivate = exporter.saveImage(
                byteArrayOf(5, 4),
                "priv.png",
                "image/png",
                SaveLocationMode.PRIVATE_APP_DATA,
            ).getOrThrow()
            assertTrue(pPrivate.startsWith(privateDir.toAbsolutePath().toString()))
            assertTrue(
                exporter.saveImage(
                    byteArrayOf(1),
                    "saf.png",
                    "image/png",
                    SaveLocationMode.SAF_CUSTOM,
                ).isFailure,
            )
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun exportMetadataRoundTripsPngJpegAndWebpWithoutSecrets() = runTest {
        val codec = JvmImageCodec()
        val img = RawPixelImage(
            width = 2,
            height = 2,
            rgba = byteArrayOf(
                255.toByte(), 0, 0, 255.toByte(),
                0, 255.toByte(), 0, 255.toByte(),
                0, 0, 255.toByte(), 255.toByte(),
                255.toByte(), 255.toByte(), 0, 128.toByte(),
            ),
            hasAlpha = true,
        )
        val settingsJson = buildExportSettingsJson(
            mode = UpscaleModeConfig.Img2Img(
                models = listOf("SDXL"),
                prompt = "crisp café landscape",
                negativePrompt = "blurry",
                denoisingStrength = 0.4f,
                steps = 25,
                cfgScale = 6.5f,
                sharedSeed = "42",
            ),
            tileConfig = TileConfig(tileSize = 512, overlap = 64, scaleFactor = 2.0),
            originalFileName = "photo-orig.png",
            jobTitle = "My Custom Job",
        )
        assertFalse(settingsJson.contains("apiKey", ignoreCase = true))
        assertFalse(settingsJson.contains("api_key", ignoreCase = true))
        assertTrue(settingsJson.contains("caf\\u00e9"))

        val metadata = ExportMetadata(
            software = ExportMetadata.DEFAULT_SOFTWARE,
            originalFileName = "photo-orig.png",
            jobTitle = "My Custom Job",
            settingsJson = settingsJson,
        )

        // PNG round-trip with iTXt + CRC32 verification
        val pngExport = codec.encodeExport(img, ExportConfig(ExportFormat.PNG, quality = 95), UploadFormat.PNG, metadata)
        val decodedPng = codec.decodeRgba(pngExport.bytes)
        assertEquals(2, decodedPng.width)
        assertEquals(2, decodedPng.height)
        val pngTexts = parsePngITxtChunks(pngExport.bytes)
        assertEquals(ExportMetadata.DEFAULT_SOFTWARE, pngTexts["Software"])
        assertEquals("photo-orig.png", pngTexts["FrankenTile-Original-Filename"])
        assertEquals(settingsJson, pngTexts["FrankenTile-Settings"])
        assertTrue(pngTexts["Description"]?.contains("photo-orig.png") == true)

        // JPEG round-trip with APP1 EXIF verification
        val jpgExport = codec.encodeExport(img, ExportConfig(ExportFormat.JPEG, quality = 90), UploadFormat.PNG, metadata)
        val decodedJpg = codec.decodeRgba(jpgExport.bytes)
        assertEquals(2, decodedJpg.width)
        assertEquals(2, decodedJpg.height)
        val jpegExif = parseJpegExifStrings(jpgExport.bytes)
        assertEquals(ExportMetadata.DEFAULT_SOFTWARE, jpegExif["Software"])
        assertTrue(jpegExif["ImageDescription"]?.contains("photo-orig.png") == true)
        assertTrue(jpegExif["UserComment"]?.startsWith("ASCII\u0000\u0000\u0000") == true)
        assertEquals(settingsJson, jpegExif["UserComment"]?.removePrefix("ASCII\u0000\u0000\u0000"))

        // Minimal valid lossless WebP (VP8L, 2x2) container embedding verification
        val vp8lPayload = byteArrayOf(0x2F, 0x01, 0x40, 0x00, 0x10) // width=2, height=2, alpha=1
        val vp8lFile = buildMinimalRiffWebp("VP8L", vp8lPayload)
        val webpWithMeta = ExportMetadataEmbedder.embed(vp8lFile, UploadFormat.WEBP, metadata)
        assertEquals(webpWithMeta.size - 8, readU32LEInt(webpWithMeta, 4))
        assertEquals("VP8X", webpWithMeta.copyOfRange(12, 16).decodeToString())
        assertTrue((webpWithMeta[20].toInt() and 0x08) != 0, "VP8X EXIF flag must be set")
        assertTrue((webpWithMeta[20].toInt() and 0x10) != 0, "VP8X alpha flag must be preserved")
        val webpExif = findRiffChunkPayload(webpWithMeta, "EXIF")
        assertTrue(webpExif != null, "WebP must contain EXIF chunk")
        val webpFields = parseTiffExifStrings(webpExif)
        assertEquals(ExportMetadata.DEFAULT_SOFTWARE, webpFields["Software"])
        assertEquals(settingsJson, webpFields["UserComment"]?.removePrefix("ASCII\u0000\u0000\u0000"))

        // Malformed input fails safely without modifying bytes
        val bad = byteArrayOf(1, 2, 3, 4, 5)
        assertContentEquals(bad, ExportMetadataEmbedder.embed(bad, UploadFormat.PNG, metadata))
    }

    private fun parsePngITxtChunks(bytes: ByteArray): Map<String, String> {
        val result = mutableMapOf<String, String>()
        var pos = 8
        while (pos + 12 <= bytes.size) {
            val len = readU32BEInt(bytes, pos)
            val type = bytes.copyOfRange(pos + 4, pos + 8).decodeToString()
            val dataStart = pos + 8
            val dataEnd = dataStart + len
            val storedCrc = readU32BEInt(bytes, dataEnd)
            val crc = CRC32().apply { update(bytes, pos + 4, 4 + len) }.value.toInt()
            assertEquals(crc, storedCrc, "Invalid CRC32 on PNG chunk $type")
            if (type == "iTXt") {
                val data = bytes.copyOfRange(dataStart, dataEnd)
                val keyEnd = data.indexOf(0)
                val key = data.copyOfRange(0, keyEnd).decodeToString()
                val text = data.copyOfRange(keyEnd + 5, data.size).decodeToString()
                result[key] = text
            }
            pos = dataEnd + 4
        }
        return result
    }

    private fun parseJpegExifStrings(bytes: ByteArray): Map<String, String> {
        var pos = 2
        while (pos + 4 <= bytes.size && bytes[pos] == 0xFF.toByte()) {
            val marker = bytes[pos + 1].toInt() and 0xFF
            if (marker == 0xDA || marker == 0xD9) break
            val segLen = ((bytes[pos + 2].toInt() and 0xFF) shl 8) or (bytes[pos + 3].toInt() and 0xFF)
            if (marker == 0xE1 && pos + 10 <= bytes.size && bytes.copyOfRange(pos + 4, pos + 10).decodeToString() == "Exif\u0000\u0000") {
                return parseTiffExifStrings(bytes.copyOfRange(pos + 10, pos + 2 + segLen))
            }
            pos += 2 + segLen
        }
        return emptyMap()
    }

    private fun parseTiffExifStrings(tiff: ByteArray): Map<String, String> {
        val result = mutableMapOf<String, String>()
        assertEquals("II", tiff.copyOfRange(0, 2).decodeToString())
        val ifd0 = readU32LEInt(tiff, 4)
        val count = readU16LEInt(tiff, ifd0)
        for (i in 0 until count) {
            val e = ifd0 + 2 + i * 12
            val tag = readU16LEInt(tiff, e)
            val cnt = readU32LEInt(tiff, e + 4)
            val valOff = readU32LEInt(tiff, e + 8)
            when (tag) {
                0x010E -> result["ImageDescription"] = readTiffBytes(tiff, e + 8, cnt, valOff).dropLastWhile { it == 0.toByte() }.toByteArray().decodeToString()
                0x0131 -> result["Software"] = readTiffBytes(tiff, e + 8, cnt, valOff).dropLastWhile { it == 0.toByte() }.toByteArray().decodeToString()
                0x8769 -> {
                    val ecnt = readU16LEInt(tiff, valOff)
                    for (j in 0 until ecnt) {
                        val ee = valOff + 2 + j * 12
                        if (readU16LEInt(tiff, ee) == 0x9286) {
                            val ccnt = readU32LEInt(tiff, ee + 4)
                            val coff = readU32LEInt(tiff, ee + 8)
                            result["UserComment"] = tiff.copyOfRange(coff, coff + ccnt).decodeToString()
                        }
                    }
                }
            }
        }
        return result
    }

    private fun readTiffBytes(tiff: ByteArray, inlinePos: Int, count: Int, offset: Int): ByteArray =
        if (count <= 4) tiff.copyOfRange(inlinePos, inlinePos + count) else tiff.copyOfRange(offset, offset + count)

    private fun buildMinimalRiffWebp(tag: String, payload: ByteArray): ByteArray {
        val pad = payload.size and 1
        val out = ByteArray(12 + 8 + payload.size + pad)
        "RIFF".encodeToByteArray().copyInto(out, 0)
        writeU32LEInt(out, 4, out.size - 8)
        "WEBP".encodeToByteArray().copyInto(out, 8)
        tag.encodeToByteArray().copyInto(out, 12)
        writeU32LEInt(out, 16, payload.size)
        payload.copyInto(out, 20)
        return out
    }

    private fun findRiffChunkPayload(bytes: ByteArray, target: String): ByteArray? {
        var pos = 12
        while (pos + 8 <= bytes.size) {
            val tag = bytes.copyOfRange(pos, pos + 4).decodeToString()
            val len = readU32LEInt(bytes, pos + 4)
            if (tag == target) return bytes.copyOfRange(pos + 8, pos + 8 + len)
            pos += 8 + len + (len and 1)
        }
        return null
    }

    private fun readU16LEInt(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    private fun readU32BEInt(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)

    private fun readU32LEInt(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or ((b[o + 3].toInt() and 0xFF) shl 24)

    private fun writeU32LEInt(b: ByteArray, o: Int, v: Int) {
        b[o] = (v and 0xFF).toByte()
        b[o + 1] = ((v ushr 8) and 0xFF).toByte()
        b[o + 2] = ((v ushr 16) and 0xFF).toByte()
        b[o + 3] = ((v ushr 24) and 0xFF).toByte()
    }
}
