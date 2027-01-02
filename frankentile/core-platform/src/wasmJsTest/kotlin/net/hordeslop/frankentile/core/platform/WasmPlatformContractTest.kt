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

private fun jsPutObjectValue(
    encodedKey: String,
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
                tx.objectStore('blobs').put({ unexpected: true, count: 1 }, encodedKey);
                tx.oncomplete = () => { db.close(); onDone(); };
                tx.onerror = () => { db.close(); onErr('IDB put failed'); };
            };
        } catch (err) {
            onErr(String(err));
        }
    })()""",
)

private fun jsInstallIdbOpenMock(mode: String): Unit = js(
    """(() => {
        if (typeof indexedDB === 'undefined') return;
        if (!globalThis.__ftIdbOrigSaved) {
            globalThis.__ftIdbOrigSaved = true;
            globalThis.__ftIdbOrigDesc = Object.getOwnPropertyDescriptor(indexedDB, 'open') || null;
        }
        const state = { closeCount: 0, openCount: 0 };
        globalThis.__ftIdbMockState = state;
        Object.defineProperty(indexedDB, 'open', {
            configurable: true,
            writable: true,
            value: () => {
                state.openCount += 1;
                const req = {
                    result: null,
                    error: null,
                    onupgradeneeded: null,
                    onsuccess: null,
                    onerror: null,
                    onblocked: null,
                };
                setTimeout(() => {
                    if (mode === 'blocked') {
                        if (typeof req.onblocked === 'function') req.onblocked();
                        return;
                    }
                    if (mode === 'upgradeThrows') {
                        req.result = {
                            objectStoreNames: { contains: () => false },
                            createObjectStore: () => {
                                const err = new Error('upgrade failed');
                                err.name = 'AbortError';
                                throw err;
                            },
                            close: () => { state.closeCount += 1; },
                        };
                        if (typeof req.onupgradeneeded === 'function') req.onupgradeneeded();
                        return;
                    }
                    const db = {
                        objectStoreNames: { contains: () => true },
                        close: () => { state.closeCount += 1; },
                        transaction: () => {
                            if (mode === 'transactionThrows') {
                                const err = new Error('The database connection is closing.');
                                err.name = 'InvalidStateError';
                                throw err;
                            }
                            return {
                                error: null,
                                onabort: null,
                                oncomplete: null,
                                onerror: null,
                                objectStore: () => ({
                                    get: () => {
                                        const getReq = { result: null, error: null, onsuccess: null, onerror: null };
                                        setTimeout(() => {
                                            if (mode === 'corruptBase64') {
                                                getReq.result = '!!!not-base64!!!';
                                            }
                                            if (typeof getReq.onsuccess === 'function') getReq.onsuccess();
                                        }, 0);
                                        return getReq;
                                    },
                                }),
                            };
                        },
                    };
                    req.result = db;
                    if (typeof req.onsuccess === 'function') req.onsuccess();
                }, 0);
                return req;
            },
        });
    })()""",
)

private fun jsGetIdbMockCloseCount(): Int =
    js("(() => (globalThis.__ftIdbMockState ? globalThis.__ftIdbMockState.closeCount : -1))()")

private fun jsGetIdbMockOpenCount(): Int =
    js("(() => (globalThis.__ftIdbMockState ? globalThis.__ftIdbMockState.openCount : -1))()")

private fun jsRestoreIdbOpen(): Unit = js(
    """(() => {
        if (typeof indexedDB === 'undefined') return;
        if (globalThis.__ftIdbOrigSaved) {
            if (globalThis.__ftIdbOrigDesc) {
                Object.defineProperty(indexedDB, 'open', globalThis.__ftIdbOrigDesc);
            } else {
                delete indexedDB.open;
            }
            globalThis.__ftIdbOrigSaved = false;
            globalThis.__ftIdbOrigDesc = null;
        }
        globalThis.__ftIdbMockState = null;
    })()""",
)

class WasmPlatformContractTest {
    private suspend fun withMockedIdbOpen(mode: String, block: suspend () -> Unit) {
        jsInstallIdbOpenMock(mode)
        try {
            block()
        } finally {
            jsRestoreIdbOpen()
        }
    }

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

    @Test
    fun wasmIndexedDbCorruptLegacyAndUnsupportedValuesDegradeWithoutDisablingIdb() = runTest {
        val blobs = createPlatformBlobStorage()
        val goodKey = "job/wasm-test/healthy-after-corrupt.bin"
        val corruptB64Key = "job/wasm-test/corrupt-b64.bin"
        val unsupportedKey = "job/wasm-test/unsupported-obj.bin"
        val goodBytes = byteArrayOf(7, 8, 9, 10)
        try {
            blobs.put(goodKey, goodBytes)
            suspendCancellableCoroutine<Unit> { cont ->
                jsPutLegacyBase64Blob(
                    encodedKey = PlatformCodecHelpers.encodeStorageKey(corruptB64Key),
                    base64Value = "!!!not-base64!!!",
                    onDone = { if (cont.isActive) cont.resume(Unit) },
                    onErr = { msg -> if (cont.isActive) cont.resumeWithException(IllegalStateException(msg)) },
                )
            }
            suspendCancellableCoroutine<Unit> { cont ->
                jsPutObjectValue(
                    encodedKey = PlatformCodecHelpers.encodeStorageKey(unsupportedKey),
                    onDone = { if (cont.isActive) cont.resume(Unit) },
                    onErr = { msg -> if (cont.isActive) cont.resumeWithException(IllegalStateException(msg)) },
                )
            }

            // Single-record corruption must settle cleanly to null without hanging or disabling IDB.
            assertNull(blobs.get(corruptB64Key))
            assertNull(blobs.get(unsupportedKey))
            assertNull(blobs.sizeOf(unsupportedKey))
            assertContentEquals(goodBytes, blobs.get(goodKey))
        } finally {
            blobs.delete(goodKey)
            blobs.delete(corruptB64Key)
            blobs.delete(unsupportedKey)
        }
    }

    @Test
    fun wasmIndexedDbCorruptBase64ClosesDbHandle() = runTest {
        withMockedIdbOpen("corruptBase64") {
            val blobs = createPlatformBlobStorage()
            assertNull(blobs.get("job/wasm-test/corrupt-mock.bin"))
            assertEquals(1, jsGetIdbMockOpenCount())
            assertEquals(1, jsGetIdbMockCloseCount())
        }
    }

    @Test
    fun wasmIndexedDbTransactionErrorBlockedOpenAndUpgradeErrorFallBackSafely() = runTest {
        withMockedIdbOpen("transactionThrows") {
            val blobs = createPlatformBlobStorage()
            assertEquals(0L, blobs.totalBytes())
            assertNull(blobs.get("job/wasm-test/tx-err.bin"))
            assertEquals(1, jsGetIdbMockOpenCount())
            assertEquals(1, jsGetIdbMockCloseCount())
        }

        withMockedIdbOpen("blocked") {
            val blobs = createPlatformBlobStorage()
            assertNull(blobs.get("job/wasm-test/blocked.bin"))
            assertEquals(0L, blobs.totalBytes())
            assertEquals(1, jsGetIdbMockOpenCount())
        }

        withMockedIdbOpen("upgradeThrows") {
            val blobs = createPlatformBlobStorage()
            assertNull(blobs.get("job/wasm-test/upgrade-err.bin"))
            assertEquals(1, jsGetIdbMockOpenCount())
        }
    }

    @Test
    fun wasmFullscreenControllerDegradesGracefullyWhenUnsupportedOrInactive() = runTest {
        val controller = createPlatformFullscreenController()
        assertFalse(controller.isFullscreen.value)
        // Exiting while not fullscreen must succeed safely without throwing.
        assertTrue(controller.exit().isSuccess)
        if (!controller.isSupported) {
            assertTrue(controller.enter().isFailure)
        }
    }
}
