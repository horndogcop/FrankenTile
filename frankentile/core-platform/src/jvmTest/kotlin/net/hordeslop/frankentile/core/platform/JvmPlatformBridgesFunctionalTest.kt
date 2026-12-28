// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.platform

import kotlinx.coroutines.test.runTest
import net.hordeslop.frankentile.core.model.ExportConfig
import net.hordeslop.frankentile.core.model.ExportFormat
import net.hordeslop.frankentile.core.model.SaveLocationMode
import net.hordeslop.frankentile.core.model.UploadFormat
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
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
}
