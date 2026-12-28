// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.platform

import kotlinx.coroutines.test.runTest
import net.hordeslop.frankentile.core.model.SaveLocationMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AndroidPlatformContractTest {

    @Test
    fun androidFileBridgeExposesExpectedSaveLocationCapabilities() {
        val bridge = createPlatformFileBridge()
        assertTrue(bridge.supportsCustomDirectoryPicker)
        assertTrue(bridge.supportsNoMediaOption)
        assertTrue(bridge.supportsOpenExternal)
        assertEquals(
            listOf(
                SaveLocationMode.DOWNLOADS_SUBDIR,
                SaveLocationMode.PRIVATE_APP_DATA,
                SaveLocationMode.SAF_CUSTOM,
            ),
            bridge.supportedSaveLocations,
        )
        assertNull(platformKeyStorageNote())
    }

    @Test
    fun androidHostTargetBoundsLongStorageKeysWithIndexRoundTrip() = runTest {
        var rawIndex: String? = null
        val index = BoundedBlobKeyIndex(
            readRaw = { rawIndex },
            writeRaw = { rawIndex = it },
        )

        val shortKey = "job/a1/tile.bin"
        val shortEncoded = PlatformCodecHelpers.encodeStorageKey(shortKey)
        assertFalse(BlobKeyIndexCodec.isHashedStorageKey(shortEncoded))

        val longKey = "job/job-1798448800000-android/preupscale/tile-0001-0002/" +
            "RealESRGAN_x4plus_anime_6B/CodeFormers,GFPGAN,GFPGANv1.3,RestoreFormer.bin"
        val longEncoded = PlatformCodecHelpers.encodeStorageKey(longKey)
        assertTrue(BlobKeyIndexCodec.isHashedStorageKey(longEncoded))
        assertEquals(66, longEncoded.length)

        index.recordIfHashed(longKey, longEncoded)
        assertEquals(mapOf(longEncoded to longKey), index.snapshot())

        val resolved = BlobKeyIndexCodec.resolveKeys(
            physicalNames = listOf(BlobKeyIndexCodec.INDEX_FILE_NAME, shortEncoded, longEncoded),
            index = index.snapshot(),
            prefix = "job/",
        )
        assertEquals(listOf(shortKey, longKey).sorted(), resolved)

        index.removeIfHashed(longEncoded)
        assertTrue(index.snapshot().isEmpty())
    }
}
