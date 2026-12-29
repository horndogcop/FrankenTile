// SPDX-License-Identifier: Apache-2.0 OR Unlicense

@file:OptIn(ExperimentalWasmJsInterop::class)

package net.hordeslop.frankentile.core.platform

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.test.runTest
import net.hordeslop.frankentile.core.model.SaveLocationMode
import net.hordeslop.frankentile.core.model.UploadFormat
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun jsPutLegacyBase64Blob(
    encodedKey: String,
    base64Value: String,
    onDone: () -> Unit,
    onErr: (String) -> Unit,
): Unit = js(
    """(() => {
        try {
            if (typeof indexedDB === 'undefined') { onDone(); return; }
            const req = indexedDB.open('frankentile_blobs', 1);
            req.onupgradeneeded = () => {
                const db = req.result;
                if (!db.objectStoreNames.contains('blobs')) db.createObjectStore('blobs');
            };
            req.onerror = () => onErr('IDB open failed');
            req.onsuccess = () => {
                const db = req.result;
                const tx = db.transaction('blobs', 'readwrite');
                tx.objectStore('blobs').put(base64Value, encodedKey);
                tx.oncomplete = () => { db.close(); onDone(); };
                tx.onerror = () => { db.close(); onErr('IDB put failed'); };
            };
        } catch (err) {
            onErr(String(err));
        }
    })()""",
)

class WasmPlatformContractTest {
    @Test
    fun wasmFileBridgeCapabilitiesAndStorageNotesMatchBrowserTarget() = runTest {
        val bridge = createPlatformFileBridge()
        assertFalse(bridge.supportsCustomDirectoryPicker)
        assertFalse(bridge.supportsNoMediaOption)
        assertFalse(bridge.supportsOpenExternal)
        assertEquals(listOf(SaveLocationMode.DOWNLOADS_SUBDIR), bridge.supportedSaveLocations)
        assertTrue(bridge.openImage(byteArrayOf(1, 2, 3), "test.png", "image/png").isFailure)
        assertNotNull(platformKeyStorageNote())
    }

    @Test
    fun binaryUint8ArrayBridgeRoundTripsAllByteValuesAndChunkBoundaries() {
        val lengths = listOf(0, 1, 2, 3, 4, 7, 31, 32, 33, 35, 256, 4099)
        for (len in lengths) {
            val source = ByteArray(len) { idx -> ((idx * 37 + 13) and 0xFF).toByte() }
            val roundTripped = source.toJsUint8Array().toKotlinByteArray()
            assertContentEquals(source, roundTripped, "Mismatch for length=$len")
        }

        // Explicitly confirm full 0x00..0xFF byte range including alpha extremes.
        val allBytes = ByteArray(256) { it.toByte() }
        assertContentEquals(allBytes, allBytes.toJsUint8Array().toKotlinByteArray())
    }

    @Test
    fun wasmImageCodecRoundTripsBinaryRgbaPreservingAlphaAndFormats() = runTest {
        val codec = createPlatformImageCodec()
        val raw = RawPixelImage(
            width = 2,
            height = 2,
            rgba = byteArrayOf(
                255.toByte(), 0, 0, 255.toByte(),
                0, 255.toByte(), 0, 128.toByte(),
                0, 0, 255.toByte(), 0,
                255.toByte(), 255.toByte(), 255.toByte(), 255.toByte(),
            ),
            hasAlpha = true,
        )

        val pngBytes = codec.encode(raw, UploadFormat.PNG, quality = 90)
        assertEquals(UploadFormat.PNG, PlatformCodecHelpers.detectUploadFormat(pngBytes))
        val meta = codec.decodeMetadata(pngBytes, "sample.png")
        assertEquals(2, meta.width)
        assertEquals(2, meta.height)
        val decoded = codec.decodeRgba(pngBytes)
        assertEquals(2, decoded.width)
        assertEquals(2, decoded.height)
        assertTrue(decoded.hasAlpha)
        assertEquals(255, decoded.rgba[3].toInt() and 0xFF)
        assertEquals(128, decoded.rgba[7].toInt() and 0xFF)
        assertEquals(0, decoded.rgba[11].toInt() and 0xFF)
        assertEquals(255, decoded.rgba[15].toInt() and 0xFF)

        val jpegBytes = codec.encode(raw, UploadFormat.JPEG, quality = 85)
        assertEquals(UploadFormat.JPEG, PlatformCodecHelpers.detectUploadFormat(jpegBytes))
    }

    @Test
    fun wasmStorageActualsHandleLongKeysLegacyBase64KeyStoreAndAtomicTextInBrowser() = runTest {
        val blobs = createPlatformBlobStorage()
        val shortKey = "job/wasm-test/tile-0.bin"
        val longKey = "job/wasm-test/preupscale/tile-0001-0002/" +
            "RealESRGAN_x4plus_anime_6B/CodeFormers,GFPGAN,GFPGANv1.3,RestoreFormer.bin"
        val legacyB64Key = "job/wasm-test/legacy-b64.bin"
        val shortBytes = byteArrayOf(1, 2, 3, 4)
        val longBytes = byteArrayOf(9, 8, 7, 6, 5)
        val legacyBytes = byteArrayOf(0, 127, 128.toByte(), 255.toByte(), 42)
        try {
            blobs.put(shortKey, shortBytes)
            blobs.put(longKey, longBytes)
            assertContentEquals(shortBytes, blobs.get(shortKey))
            assertContentEquals(longBytes, blobs.get(longKey))
            assertEquals(4L, blobs.sizeOf(shortKey))
            assertEquals(5L, blobs.sizeOf(longKey))
            assertEquals(listOf(shortKey, longKey).sorted(), blobs.keys("job/wasm-test/"))
            assertTrue(blobs.totalBytes() >= 9L)

            // Backward compatibility: legacy base64 string stored in IndexedDB remains readable.
            val encodedLegacyKey = PlatformCodecHelpers.encodeStorageKey(legacyB64Key)
            val legacyB64 = PlatformCodecHelpers.base64Encode(legacyBytes)
            suspendCancellableCoroutine<Unit> { cont ->
                jsPutLegacyBase64Blob(
                    encodedKey = encodedLegacyKey,
                    base64Value = legacyB64,
                    onDone = { if (cont.isActive) cont.resume(Unit) },
                    onErr = { msg -> if (cont.isActive) cont.resumeWithException(IllegalStateException(msg)) },
                )
            }
            assertContentEquals(legacyBytes, blobs.get(legacyB64Key))
            assertEquals(legacyBytes.size.toLong(), blobs.sizeOf(legacyB64Key))
        } finally {
            blobs.delete(shortKey)
            blobs.delete(longKey)
            blobs.delete(legacyB64Key)
        }
        assertNull(blobs.get(longKey))
        assertEquals(emptyList(), blobs.keys("job/wasm-test/"))

        val keyStore = createPlatformSecureKeyStore()
        try {
            keyStore.writeApiKey("  wasm-key-123  ")
            assertEquals("wasm-key-123", keyStore.readApiKey())
        } finally {
            keyStore.clearApiKey()
        }
        assertNull(keyStore.readApiKey())

        val textStore = createPlatformAtomicTextStore()
        try {
            textStore.write("../wasm-settings.json", """{"ok":true}""")
            assertEquals("""{"ok":true}""", textStore.read("wasm-settings.json"))
        } finally {
            textStore.delete("wasm-settings.json")
        }
        assertNull(textStore.read("wasm-settings.json"))
    }
}
