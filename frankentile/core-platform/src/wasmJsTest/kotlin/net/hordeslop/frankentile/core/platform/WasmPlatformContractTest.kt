// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.platform

import kotlinx.coroutines.test.runTest
import net.hordeslop.frankentile.core.model.SaveLocationMode
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
    fun wasmStorageActualsHandleLongKeysKeyStoreAndAtomicTextInBrowser() = runTest {
        val blobs = createPlatformBlobStorage()
        val shortKey = "job/wasm-test/tile-0.bin"
        val longKey = "job/wasm-test/preupscale/tile-0001-0002/" +
            "RealESRGAN_x4plus_anime_6B/CodeFormers,GFPGAN,GFPGANv1.3,RestoreFormer.bin"
        val shortBytes = byteArrayOf(1, 2, 3, 4)
        val longBytes = byteArrayOf(9, 8, 7, 6, 5)

        try {
            blobs.put(shortKey, shortBytes)
            blobs.put(longKey, longBytes)

            assertContentEquals(shortBytes, blobs.get(shortKey))
            assertContentEquals(longBytes, blobs.get(longKey))
            assertEquals(4L, blobs.sizeOf(shortKey))
            assertEquals(5L, blobs.sizeOf(longKey))
            assertEquals(listOf(shortKey, longKey).sorted(), blobs.keys("job/wasm-test/"))
            assertTrue(blobs.totalBytes() >= 9L)
        } finally {
            blobs.delete(shortKey)
            blobs.delete(longKey)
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
