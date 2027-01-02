// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.persistence

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import net.hordeslop.frankentile.core.model.AlchemistUpscaler
import net.hordeslop.frankentile.core.model.HordeTaskId
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.LocalResizeFilter
import net.hordeslop.frankentile.core.model.NavigationLayoutMode
import net.hordeslop.frankentile.core.model.PreUpscaleConfig
import net.hordeslop.frankentile.core.model.ThemeMode
import net.hordeslop.frankentile.core.model.TileConfig
import net.hordeslop.frankentile.core.model.TileId
import net.hordeslop.frankentile.core.model.TilePlan
import net.hordeslop.frankentile.core.model.TileRect
import net.hordeslop.frankentile.core.model.TileStatus
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.VisualStyle
import net.hordeslop.frankentile.core.testing.FakeAtomicTextStore
import net.hordeslop.frankentile.core.testing.FakeBlobStorage
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PersistenceFunctionalTest {

    private fun sampleJob(id: String, updatedAt: Long, status: JobStatus = JobStatus.RUNNING): JobRecord {
        val tileId = TileId("r0c0")
        val plan = TilePlan(
            sourceWidth = 512,
            sourceHeight = 512,
            outputWidth = 2048,
            outputHeight = 2048,
            cols = 1,
            rows = 1,
            config = TileConfig(tileSize = 512, overlap = 0, scaleFactor = 4.0),
            tiles = listOf(
                TileRect(
                    id = tileId,
                    col = 0,
                    row = 0,
                    srcX = 0,
                    srcY = 0,
                    srcWidth = 512,
                    srcHeight = 512,
                    padLeft = 0,
                    padTop = 0,
                    padRight = 0,
                    padBottom = 0,
                    targetX = 0,
                    targetY = 0,
                    targetWidth = 2048,
                    targetHeight = 2048,
                ),
            ),
        )
        return JobRecord(
            id = JobId(id),
            title = "Job $id",
            status = status,
            mode = UpscaleModeConfig.Alchemist(upscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS),
            plan = plan,
            sourceBlobKey = "job/$id/source.bin",
            thumbnailBlobKey = "job/$id/thumb.bin",
            createdAtEpochMs = updatedAt - 1_000L,
            updatedAtEpochMs = updatedAt,
            tiles = mapOf(
                tileId.value to TileCheckpoint(
                    tileId = tileId,
                    status = TileStatus.COMPLETED,
                    resultBlobKey = "job/$id/tile-r0c0.bin",
                    workerName = "worker-a",
                ),
            ),
        )
    }

    @Test
    fun settingsStorePersistsAcrossInstancesAndRecoversFromCorruptJson() = runTest {
        val disk = FakeAtomicTextStore()
        val store1 = LocalSettingsStore(disk)
        val savedMode = UpscaleModeConfig.Img2Img(
            models = listOf("Juggernaut XL"),
            prompt = "highly detailed botanical print",
            negativePrompt = "jpeg artifacts",
            denoisingStrength = 0.3f,
            steps = 24,
            cfgScale = 6.0f,
            inlineUpscaleFactor = 2.0,
            hiresFix = true,
            hiresFixDenoisingStrength = 0.45f,
            inlineUpscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS,
            nsfw = false,
            censorNsfw = false,
        )
        val savedTile = TileConfig(
            tileSize = 768,
            overlap = 96,
            scaleFactor = 2.0,
            stripTransparentRgb = false,
        )
        store1.update {
            it.copy(
                trustedWorkers = true,
                maxConcurrentTiles = 4,
                themeMode = ThemeMode.DARK,
                visualStyle = VisualStyle.CLASSIC_WIN32,
                navigationLayoutMode = NavigationLayoutMode.MENU_DRIVEN,
                hasInteractedWithApiKey = true,
                pinJobControlsToBottom = true,
                editorTabbedLayout = true,
                previousNonMenuLayoutMode = NavigationLayoutMode.TOP_TABS,
            ).rememberingEditorConfig(savedMode, savedTile)
        }

        // Fresh instance simulates app restart.
        val store2 = LocalSettingsStore(disk)
        val loaded = store2.settings.first()
        assertTrue(loaded.trustedWorkers)
        assertEquals(4, loaded.maxConcurrentTiles)
        assertEquals(ThemeMode.DARK, loaded.themeMode)
        assertEquals(VisualStyle.CLASSIC_WIN32, loaded.visualStyle)
        assertEquals(NavigationLayoutMode.MENU_DRIVEN, loaded.navigationLayoutMode)
        assertTrue(loaded.hasInteractedWithApiKey)
        assertTrue(loaded.pinJobControlsToBottom)
        assertTrue(loaded.editorTabbedLayout)
        assertEquals(NavigationLayoutMode.TOP_TABS, loaded.previousNonMenuLayoutMode)
        assertEquals(savedMode, loaded.lastModeConfig)
        assertEquals(savedTile, loaded.lastTileConfig)
        assertEquals("highly detailed botanical print", loaded.lastPrompt)
        assertEquals("jpeg artifacts", loaded.lastNegativePrompt)

        // Corrupt JSON falls back cleanly to defaults and reports error.
        disk.write("settings.json", "{not valid json")
        var corruptSeen = false
        val store3 = LocalSettingsStore(disk, onCorruptData = { corruptSeen = true })
        val fallback = store3.get()
        assertTrue(corruptSeen)
        assertEquals(ThemeMode.SYSTEM, fallback.themeMode)
        assertEquals(VisualStyle.MODERN, fallback.visualStyle)
        assertEquals(NavigationLayoutMode.ADAPTIVE, fallback.navigationLayoutMode)
        assertEquals(2, fallback.maxConcurrentTiles)
        assertEquals(false, fallback.hasInteractedWithApiKey)
        assertEquals(false, fallback.pinJobControlsToBottom)
        assertEquals(false, fallback.editorTabbedLayout)
        assertEquals(NavigationLayoutMode.BOTTOM_BAR, fallback.previousNonMenuLayoutMode)
        assertNull(fallback.lastModeConfig)
        assertNull(fallback.lastTileConfig)
        assertEquals("", fallback.lastPrompt)
    }

    @Test
    fun jobRepositoryPersistsUpsertSortAndDeleteAcrossRestarts() = runTest {
        val disk = FakeAtomicTextStore()
        val repo1 = LocalJobRepository(disk)
        repo1.upsert(sampleJob(id = "older", updatedAt = 10_000L))
        repo1.upsert(sampleJob(id = "newer", updatedAt = 20_000L))
        repo1.upsert(sampleJob(id = "older", updatedAt = 30_000L, status = JobStatus.COMPLETED))

        val repo2 = LocalJobRepository(disk)
        val all = repo2.jobs.first()
        assertEquals(listOf(JobId("older"), JobId("newer")), all.map { it.id })
        assertEquals(JobStatus.COMPLETED, repo2.getById(JobId("older"))?.status)

        repo2.delete(JobId("newer"))
        val repo3 = LocalJobRepository(disk)
        assertEquals(listOf(JobId("older")), repo3.jobs.first().map { it.id })
        assertNull(repo3.getById(JobId("newer")))
    }

    @Test
    fun jobRepositoryRecoversFromCorruptJsonWithoutCrashing() = runTest {
        val disk = FakeAtomicTextStore(mapOf("jobs.json" to "[corrupt"))
        var reported: Throwable? = null
        val repo = LocalJobRepository(disk, onCorruptData = { reported = it })
        assertEquals(emptyList(), repo.jobs.first())
        assertNotNull(reported)
    }

    @Test
    fun artifactCacheAccountsBytesPurgesOrphansAndClearsAll() = runTest {
        val blobs = FakeBlobStorage()
        val cache = LocalArtifactCache(blobs, keyPrefix = "job/")

        blobs.put("unrelated/keep.bin", ByteArray(100))
        cache.putBlob("job/a/source.bin", byteArrayOf(1, 2, 3, 4))
        cache.putBlob("job/a/tile.bin", byteArrayOf(5, 6, 7, 8, 9, 10))
        cache.putBlob("job/orphan/tile.bin", byteArrayOf(11, 12, 13))

        assertEquals(13L, cache.totalBytes())
        assertContentEquals(byteArrayOf(1, 2, 3, 4), cache.getBlob("job/a/source.bin"))

        val freed = cache.purgeUnused(setOf("job/a/source.bin", "job/a/tile.bin"))
        assertEquals(3L, freed)
        assertNull(cache.getBlob("job/orphan/tile.bin"))
        assertEquals(10L, cache.totalBytes())
        assertNotNull(blobs.get("unrelated/keep.bin"))

        cache.clearAll()
        assertEquals(0L, cache.totalBytes())
        assertNotNull(blobs.get("unrelated/keep.bin"))
    }

    @Test
    fun artifactCacheAccountingAndPurgeUseSizeOfWithoutLoadingBlobs() = runTest {
        var getCalls = 0
        val delegate = FakeBlobStorage()
        val tracking = object : net.hordeslop.frankentile.core.platform.BlobStorage by delegate {
            override suspend fun get(key: String): ByteArray? {
                getCalls++
                return delegate.get(key)
            }
        }
        val cache = LocalArtifactCache(tracking, keyPrefix = "job/")
        cache.putBlob("job/a/source.bin", ByteArray(10))
        cache.putBlob("job/orphan/tile.bin", ByteArray(25))

        assertEquals(35L, cache.totalBytes())
        assertEquals(25L, cache.purgeUnused(setOf("job/a/source.bin")))
        assertEquals(0, getCalls, "totalBytes and purgeUnused must use sizeOf() instead of reading full blobs")
    }

    @Test
    fun jobRecordReferencedBlobKeysIncludesSourceThumbnailOutputTilesAndPreUpscaleCache() {
        val job = sampleJob(id = "j1", updatedAt = 1_000L).copy(
            preUpscaleCacheEntries = mapOf(
                "job/j1/preupscale/full/RealESRGAN_x4plus/none" to PreUpscaleCacheEntry(
                    blobKey = "job/j1/preupscale-full.bin",
                    hordeTaskId = HordeTaskId("pass1-task-1"),
                    width = 2048,
                    height = 2048,
                ),
            ),
        )
        val keys = job.referencedBlobKeys(outputBlobKey = "job/j1/output.bin")
        assertEquals(
            setOf(
                "job/j1/source.bin",
                "job/j1/thumb.bin",
                "job/j1/output.bin",
                "job/j1/tile-r0c0.bin",
                "job/j1/preupscale-full.bin",
            ),
            keys,
        )
    }

    @Test
    fun purgeUnusedPreservesPreUpscaleCacheBlobsReferencedByActiveJob() = runTest {
        val blobs = FakeBlobStorage()
        val cache = LocalArtifactCache(blobs, keyPrefix = "job/")
        val job = sampleJob(id = "j1", updatedAt = 1_000L).copy(
            preUpscaleCacheEntries = mapOf(
                "k1" to PreUpscaleCacheEntry(blobKey = "job/j1/preupscale.bin"),
            ),
        )
        cache.putBlob("job/j1/source.bin", ByteArray(4))
        cache.putBlob("job/j1/thumb.bin", ByteArray(4))
        cache.putBlob("job/j1/tile-r0c0.bin", ByteArray(4))
        cache.putBlob("job/j1/preupscale.bin", ByteArray(8))
        cache.putBlob("job/deleted/preupscale.bin", ByteArray(12))

        val freed = cache.purgeUnused(job.referencedBlobKeys())
        assertEquals(12L, freed)
        assertNotNull(cache.getBlob("job/j1/preupscale.bin"))
        assertNull(cache.getBlob("job/deleted/preupscale.bin"))
    }

    @Test
    fun jobRepositoryDeserializesLegacyIntegerScaleFactorsAndMissingRequestDimensions() = runTest {
        val legacyJson = """
            [
              {
                "id": "legacy-1",
                "title": "legacy.png",
                "status": "IDLE",
                "mode": {
                  "type": "net.hordeslop.frankentile.core.model.UpscaleModeConfig.Img2Img",
                  "model": "stable_diffusion",
                  "prompt": "sharp",
                  "inlineUpscaleFactor": 2
                },
                "plan": {
                  "sourceWidth": 512,
                  "sourceHeight": 512,
                  "outputWidth": 1024,
                  "outputHeight": 1024,
                  "cols": 1,
                  "rows": 1,
                  "config": {
                    "tileSize": 512,
                    "overlap": 0,
                    "scaleFactor": 2
                  },
                  "tiles": [
                    {
                      "id": "r0_c0",
                      "col": 0,
                      "row": 0,
                      "srcX": 0,
                      "srcY": 0,
                      "srcWidth": 512,
                      "srcHeight": 512,
                      "padLeft": 0,
                      "padTop": 0,
                      "padRight": 0,
                      "padBottom": 0,
                      "targetX": 0,
                      "targetY": 0,
                      "targetWidth": 1024,
                      "targetHeight": 1024
                    }
                  ]
                },
                "sourceBlobKey": "job/legacy-1/source.bin",
                "createdAtEpochMs": 1000,
                "updatedAtEpochMs": 1000,
                "tiles": {}
              }
            ]
        """.trimIndent()
        val disk = FakeAtomicTextStore(mapOf("jobs.json" to legacyJson))
        val repo = LocalJobRepository(disk)
        val loaded = repo.jobs.first().single()
        assertEquals(2.0, loaded.mode.scaleFactor)
        assertEquals(2.0, loaded.plan.config.scaleFactor)
        assertEquals(1024, loaded.plan.tiles.single().effectiveRequestWidth)
        assertEquals(1024, loaded.plan.tiles.single().effectiveRequestHeight)
        val i2i = loaded.mode as UpscaleModeConfig.Img2Img
        assertEquals(
            PreUpscaleConfig.Local(filter = LocalResizeFilter.BICUBIC_CATMULL_ROM),
            i2i.preUpscale,
        )
        assertEquals(false, i2i.unsharpMask.enabled)
        assertTrue(loaded.preUpscaleCacheEntries.isEmpty())
    }

    @Test
    fun duplicateAsIdleCreatesIsolatedJobSurvivingOriginalDeletion() = runTest {
        val disk = FakeAtomicTextStore()
        val blobs = FakeBlobStorage()
        val repo = LocalJobRepository(disk)
        val cache = LocalArtifactCache(blobs, keyPrefix = "job/")

        val original = sampleJob(id = "orig", updatedAt = 1_000L, status = JobStatus.COMPLETED).copy(
            preUpscaleCacheEntries = mapOf("k1" to PreUpscaleCacheEntry(blobKey = "job/orig/preupscale.bin")),
        )
        cache.putBlob(original.sourceBlobKey, byteArrayOf(1, 2, 3, 4))
        cache.putBlob("job/orig/tile-r0c0.bin", byteArrayOf(5, 6))
        cache.putBlob("job/orig/preupscale.bin", byteArrayOf(7, 8))
        repo.upsert(original)

        val copySourceBytes = cache.getBlob(original.sourceBlobKey)!!
        val copySourceKey = "job/copy-1/source.bin"
        cache.putBlob(copySourceKey, copySourceBytes)
        val duplicate = original.duplicateAsIdle(
            newId = JobId("copy-1"),
            newSourceBlobKey = copySourceKey,
            nowEpochMs = 2_000L,
        )
        repo.upsert(duplicate)

        assertEquals(JobStatus.IDLE, duplicate.status)
        assertEquals(original.mode, duplicate.mode)
        assertEquals(original.plan, duplicate.plan)
        assertEquals(copySourceKey, duplicate.sourceBlobKey)
        assertNull(duplicate.thumbnailBlobKey)
        assertTrue(duplicate.preUpscaleCacheEntries.isEmpty())
        val cp = duplicate.tiles.values.single()
        assertEquals(TileStatus.QUEUED, cp.status)
        assertEquals(0, cp.attempts)
        assertNull(cp.hordeTaskId)
        assertNull(cp.resultBlobKey)

        // Deleting original and its referenced blobs must leave duplicate's source intact.
        repo.delete(original.id)
        original.referencedBlobKeys("job/orig/output.bin").forEach { cache.deleteBlob(it) }
        assertContentEquals(byteArrayOf(1, 2, 3, 4), cache.getBlob(duplicate.sourceBlobKey))
        assertNotNull(repo.getById(duplicate.id))
    }
}
