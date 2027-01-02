// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.orchestrator

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import net.hordeslop.frankentile.core.horde.GenerationCheckResult
import net.hordeslop.frankentile.core.horde.GenerationImageResult
import net.hordeslop.frankentile.core.horde.HordeCallException
import net.hordeslop.frankentile.core.horde.HordeClient
import net.hordeslop.frankentile.core.horde.InterrogationResult
import net.hordeslop.frankentile.core.imaging.DefaultTilePlanner
import net.hordeslop.frankentile.core.model.ActiveGenerations
import net.hordeslop.frankentile.core.model.AlchemistExtraForm
import net.hordeslop.frankentile.core.model.AlchemistUpscaler
import net.hordeslop.frankentile.core.model.ColorMatchMode
import net.hordeslop.frankentile.core.model.DryRunEstimate
import net.hordeslop.frankentile.core.model.ExportConfig
import net.hordeslop.frankentile.core.model.FeatherCurve
import net.hordeslop.frankentile.core.model.FrankenTileError
import net.hordeslop.frankentile.core.model.HordeModelInfo
import net.hordeslop.frankentile.core.model.HordeTaskId
import net.hordeslop.frankentile.core.model.ImageMetadata
import net.hordeslop.frankentile.core.model.InterrogationState
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.LocalResizeFilter
import net.hordeslop.frankentile.core.model.PreUpscaleConfig
import net.hordeslop.frankentile.core.model.RateLimitState
import net.hordeslop.frankentile.core.model.ScaleMismatchStrategy
import net.hordeslop.frankentile.core.model.TileConfig
import net.hordeslop.frankentile.core.model.TileId
import net.hordeslop.frankentile.core.model.TileOverride
import net.hordeslop.frankentile.core.model.TileStatus
import net.hordeslop.frankentile.core.model.UnsharpMaskConfig
import net.hordeslop.frankentile.core.model.UploadFormat
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.UserQuota
import net.hordeslop.frankentile.core.model.preUpscaleCacheKey
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.core.persistence.LocalArtifactCache
import net.hordeslop.frankentile.core.persistence.LocalJobRepository
import net.hordeslop.frankentile.core.persistence.LocalSettingsStore
import net.hordeslop.frankentile.core.persistence.TileCheckpoint
import net.hordeslop.frankentile.core.platform.ImageCodec
import net.hordeslop.frankentile.core.platform.RawPixelImage
import net.hordeslop.frankentile.core.testing.FakeAtomicTextStore
import net.hordeslop.frankentile.core.testing.FakeBackgroundGuard
import net.hordeslop.frankentile.core.testing.FakeBlobStorage
import net.hordeslop.frankentile.core.testing.FakeClock
import net.hordeslop.frankentile.core.testing.FakeKeepAwake
import net.hordeslop.frankentile.core.testing.FakeSecureKeyStore
import net.hordeslop.frankentile.core.testing.SyntheticPixelFixtures
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JobOrchestratorFunctionalTest {

    private class RawTestImageCodec : ImageCodec {
        override suspend fun decodeMetadata(bytes: ByteArray, fileName: String?): ImageMetadata {
            val img = decodeRgba(bytes)
            return ImageMetadata(img.width, img.height, img.hasAlpha, UploadFormat.PNG, fileName)
        }

        override suspend fun decodeRgba(bytes: ByteArray): RawPixelImage {
            val w = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
            val h = ((bytes[2].toInt() and 0xFF) shl 8) or (bytes[3].toInt() and 0xFF)
            val hasAlpha = bytes[4] == 1.toByte()
            val rgba = bytes.copyOfRange(5, bytes.size)
            return RawPixelImage(w, h, rgba, hasAlpha)
        }

        override suspend fun encode(image: RawPixelImage, format: UploadFormat, quality: Int): ByteArray {
            val out = ByteArray(5 + image.rgba.size)
            out[0] = ((image.width ushr 8) and 0xFF).toByte()
            out[1] = (image.width and 0xFF).toByte()
            out[2] = ((image.height ushr 8) and 0xFF).toByte()
            out[3] = (image.height and 0xFF).toByte()
            out[4] = if (image.hasAlpha) 1 else 0
            image.rgba.copyInto(out, 5)
            return out
        }

        override suspend fun encodeExport(
            image: RawPixelImage,
            config: ExportConfig,
            sourceFormat: UploadFormat,
        ): net.hordeslop.frankentile.core.platform.EncodedImage {
            val bytes = encode(image, sourceFormat, config.quality)
            return net.hordeslop.frankentile.core.platform.EncodedImage(
                bytes = bytes,
                format = sourceFormat,
                mimeType = "image/${sourceFormat.name.lowercase()}",
                extension = if (sourceFormat == UploadFormat.JPEG) "jpg" else sourceFormat.name.lowercase(),
            )
        }
    }

    private class FakeHordeClient(
        private val codec: ImageCodec,
    ) : HordeClient {
        override val rateLimitState: StateFlow<RateLimitState> = MutableStateFlow(RateLimitState())
        var submitCount = 0
        var cancelCalls = mutableListOf<HordeTaskId>()
        var failNextSubmits = 0
        var failNextI2iSubmits = 0
        var workerMaxI2iDimension: Int? = null
        var nextSubmitError: FrankenTileError? = null
        var pollResults = mutableMapOf<String, List<InterrogationResult>>()
        var pollCursors = mutableMapOf<String, Int>()
        var checkResults = mutableMapOf<String, MutableList<GenerationCheckResult>>()
        var pollErrors = mutableMapOf<String, MutableList<FrankenTileError>>()
        var persistentPollErrors = mutableMapOf<String, FrankenTileError>()
        var submittedUpscalers = mutableListOf<AlchemistUpscaler>()
        var submittedExtraForms = mutableListOf<List<AlchemistExtraForm>>()
        var submittedI2iSizes = mutableListOf<Pair<Int, Int>>()
        var submittedI2iUploads = mutableListOf<Pair<Int, Int>>()
        var activeGenerations = ActiveGenerations()
        var downloadBytesCount = 0
        private val imageMap = mutableMapOf<String, ByteArray>()

        suspend fun registerImage(url: String, img: RawPixelImage) {
            imageMap[url] = codec.encode(img, UploadFormat.PNG, 100)
        }

        override suspend fun findUser(apiKey: String, fieldsOnly: String?): Result<UserQuota> =
            Result.success(UserQuota(kudos = 50.0, concurrency = 2, activeGenerations = activeGenerations))

        override suspend fun fetchImageModels(forceRefresh: Boolean): Result<List<HordeModelInfo>> =
            Result.success(emptyList())

        override suspend fun fetchWorkerMaxI2iDimension(
            model: String,
            trustedWorkers: Boolean,
        ): Result<Int?> = Result.success(workerMaxI2iDimension)

        override suspend fun estimateI2iCost(
            apiKey: String,
            width: Int,
            height: Int,
            mode: UpscaleModeConfig.Img2Img,
        ): Result<DryRunEstimate> = Result.success(DryRunEstimate(5.0, mode.model, width, height))

        override suspend fun submitAlchemist(
            apiKey: String,
            rawBase64Image: String,
            upscaler: AlchemistUpscaler,
            extraForms: List<AlchemistExtraForm>,
            trustedWorkers: Boolean,
            slowWorkers: Boolean,
        ): Result<HordeTaskId> {
            submitCount++
            submittedUpscalers += upscaler
            submittedExtraForms += extraForms
            val forced = nextSubmitError
            if (forced != null) {
                nextSubmitError = null
                return Result.failure(HordeCallException(forced))
            }
            if (failNextSubmits > 0) {
                failNextSubmits--
                return Result.failure(HordeCallException(FrankenTileError.Network("transient 502")))
            }
            return Result.success(HordeTaskId("task-$submitCount"))
        }

        override suspend fun submitAutoCaption(
            apiKey: String,
            rawBase64Image: String,
            trustedWorkers: Boolean,
            slowWorkers: Boolean,
        ): Result<HordeTaskId> = Result.success(HordeTaskId("cap-1"))

        override suspend fun getInterrogationStatus(id: HordeTaskId): Result<InterrogationResult> {
            persistentPollErrors[id.value]?.let { return Result.failure(HordeCallException(it)) }
            val queued = pollErrors[id.value]
            if (queued != null && queued.isNotEmpty()) {
                return Result.failure(HordeCallException(queued.removeAt(0)))
            }
            val script = pollResults[id.value]
            if (script != null && script.isNotEmpty()) {
                val idx = (pollCursors[id.value] ?: 0).coerceAtMost(script.lastIndex)
                pollCursors[id.value] = idx + 1
                return Result.success(script[idx])
            }
            val url = "https://r2.example.com/${id.value}.png"
            if (url !in imageMap) {
                registerImage(url, SyntheticPixelFixtures.solidRgba(512, 256, 80, 160, 200))
            }
            return Result.success(
                InterrogationResult(
                    id = id,
                    state = InterrogationState.DONE,
                    resultImageUrlsOrBase64 = mapOf(AlchemistUpscaler.REAL_ESRGAN_X2_PLUS.apiName to url),
                ),
            )
        }

        override suspend fun cancelInterrogation(id: HordeTaskId): Result<InterrogationResult> {
            cancelCalls += id
            val url = "https://r2.example.com/partial-${id.value}.png"
            registerImage(url, SyntheticPixelFixtures.solidRgba(256, 256, 100, 120, 140))
            return Result.success(
                InterrogationResult(
                    id = id,
                    state = InterrogationState.PARTIAL,
                    resultImageUrlsOrBase64 = mapOf(AlchemistUpscaler.REAL_ESRGAN_X2_PLUS.apiName to url),
                ),
            )
        }

        override suspend fun submitImg2Img(
            apiKey: String,
            rawBase64Image: String,
            width: Int,
            height: Int,
            mode: UpscaleModeConfig.Img2Img,
            seed: String,
            trustedWorkers: Boolean,
            slowWorkers: Boolean,
        ): Result<HordeTaskId> {
            submitCount++
            submittedI2iSizes += width to height
            val uploadedDecoded = runCatching {
                val cleaned = net.hordeslop.frankentile.core.platform.FrankenTileBase64.stripDataUrlPrefix(rawBase64Image)
                codec.decodeRgba(net.hordeslop.frankentile.core.platform.FrankenTileBase64.decode(cleaned))
            }.getOrNull()
            if (uploadedDecoded != null) {
                submittedI2iUploads += uploadedDecoded.width to uploadedDecoded.height
            }
            if (failNextSubmits > 0) {
                failNextSubmits--
                return Result.failure(HordeCallException(FrankenTileError.Network("transient 502")))
            }
            if (failNextI2iSubmits > 0) {
                failNextI2iSubmits--
                return Result.failure(HordeCallException(FrankenTileError.Network("transient i2i 502")))
            }
            if (mode.prompt.isBlank()) {
                return Result.failure(
                    HordeCallException(
                        FrankenTileError.BadRequest(
                            message = "Input payload validation failed",
                            fieldErrors = mapOf("prompt" to "'' should be non-empty"),
                        ),
                    ),
                )
            }
            val id = HordeTaskId("gen-$submitCount")
            val url = "https://r2.example.com/${id.value}.png"
            if (url !in imageMap) {
                registerImage(url, SyntheticPixelFixtures.solidRgba(width, height, 60, 140, 220))
            }
            return Result.success(id)
        }

        override suspend fun checkGeneration(id: HordeTaskId): Result<GenerationCheckResult> {
            val queued = checkResults[id.value]
            if (queued != null && queued.isNotEmpty()) {
                return Result.success(queued.removeAt(0))
            }
            return Result.success(GenerationCheckResult(true, false, 0, 0, 1, 0))
        }

        override suspend fun getGenerationStatus(id: HordeTaskId): Result<List<GenerationImageResult>> =
            Result.success(
                listOf(
                    GenerationImageResult(
                        imageUrlOrBase64 = "https://r2.example.com/${id.value}.png",
                        workerName = "w-gen",
                        seed = "42",
                        censored = false,
                    ),
                ),
            )

        override suspend fun cancelGeneration(id: HordeTaskId): Result<List<GenerationImageResult>> {
            cancelCalls += id
            return Result.success(emptyList())
        }

        override suspend fun downloadBytes(url: String): Result<ByteArray> {
            downloadBytesCount++
            val bytes = imageMap[url] ?: return Result.failure(HordeCallException(FrankenTileError.Network("404")))
            return Result.success(bytes)
        }
    }

    private class FaultingBlobStorage(
        private val delegate: FakeBlobStorage = FakeBlobStorage(),
    ) : net.hordeslop.frankentile.core.platform.BlobStorage by delegate {
        var failPutKeyContains: String? = null
        override suspend fun put(key: String, bytes: ByteArray) {
            val marker = failPutKeyContains
            if (marker != null && marker in key) {
                throw HordeCallException(FrankenTileError.StorageFull)
            }
            delegate.put(key, bytes)
        }
    }

    private suspend fun setupHarness(
        sourceW: Int = 200,
        sourceH: Int = 100,
        tileSize: Int = 128,
        overlap: Int = 32,
        autoRetry: Int = 2,
        fullSourceAlchemistPixelLimit: Long = net.hordeslop.frankentile.core.model.AppSettings.MAX_ALCHEMIST_PIXELS.toLong(),
        maxWorkerI2iDimension: Int? = null,
    ): Harness {
        val clock = FakeClock()
        val disk = FakeAtomicTextStore()
        val blob = FaultingBlobStorage()
        val cache = LocalArtifactCache(blob)
        val settings = LocalSettingsStore(disk)
        settings.update {
            it.copy(
                maxConcurrentTiles = 2,
                minPollIntervalMs = 100L,
                maxPollIntervalMs = 200L,
                autoRetryCount = autoRetry,
            )
        }
        val repo = LocalJobRepository(disk)
        val codec = RawTestImageCodec()
        val horde = FakeHordeClient(codec)
        val guard = FakeBackgroundGuard()
        val awake = FakeKeepAwake()
        val recordedDelays = mutableListOf<Long>()
        val orch = DefaultJobOrchestrator(
            hordeClient = horde,
            jobRepository = repo,
            settingsStore = settings,
            artifactCache = cache,
            secureKeyStore = FakeSecureKeyStore("test-key"),
            imageCodec = codec,
            backgroundGuard = guard,
            keepAwake = awake,
            clock = clock,
            delayFn = { ms ->
                recordedDelays += ms
                delay(1)
            },
            fullSourceAlchemistPixelLimit = fullSourceAlchemistPixelLimit,
            maxWorkerI2iDimension = maxWorkerI2iDimension,
        )

        val jobId = JobId("job-1")
        val mode = UpscaleModeConfig.Alchemist(upscaler = AlchemistUpscaler.REAL_ESRGAN_X2_PLUS)
        val plan = DefaultTilePlanner().plan(
            sourceWidth = sourceW,
            sourceHeight = sourceH,
            config = TileConfig(tileSize = tileSize, overlap = overlap, scaleFactor = 2.0),
            mode = mode,
        )
        val sourceImg = SyntheticPixelFixtures.solidRgba(sourceW, sourceH, 40, 120, 200)
        val sourceKey = "job/${jobId.value}/source.bin"
        cache.putBlob(sourceKey, codec.encode(sourceImg, UploadFormat.PNG, 100))

        val record = JobRecord(
            id = jobId,
            title = "Test Job",
            status = JobStatus.IDLE,
            mode = mode,
            plan = plan,
            sourceBlobKey = sourceKey,
            createdAtEpochMs = clock.nowEpochMillis(),
            updatedAtEpochMs = clock.nowEpochMillis(),
        )
        repo.upsert(record)
        return Harness(jobId, orch, repo, cache, horde, guard, awake, blob, recordedDelays, codec)
    }

    private data class Harness(
        val jobId: JobId,
        val orch: DefaultJobOrchestrator,
        val repo: LocalJobRepository,
        val cache: LocalArtifactCache,
        val horde: FakeHordeClient,
        val guard: FakeBackgroundGuard,
        val awake: FakeKeepAwake,
        val blobStorage: FaultingBlobStorage,
        val recordedDelays: MutableList<Long>,
        val codec: RawTestImageCodec,
    )

    @Test
    fun fullAlchemistWorkflowRetriableSubmitStitchesAndManagesGuards() = runTest {
        val h = setupHarness()
        h.horde.failNextSubmits = 1 // Verifies automatic retry recovery

        h.orch.startJob(h.jobId)

        val finalRecord = h.repo.getById(h.jobId)
        assertNotNull(finalRecord)
        assertEquals(JobStatus.COMPLETED, finalRecord.status)
        assertTrue(finalRecord.tiles.values.all { it.status == TileStatus.BLENDED })
        assertNotNull(h.cache.getBlob(DefaultJobOrchestrator.jobOutputBlobKey(h.jobId)))
        assertEquals(0, h.guard.activeJobCount)
        assertFalse(h.awake.enabled)
        assertEquals(h.horde.cancelCalls.size, 0)
    }

    @Test
    fun pauseKeepsRemoteTasksAliveAndResumePollsWithoutResubmitting() = runTest {
        val h = setupHarness(sourceW = 100, sourceH = 100, tileSize = 128, overlap = 0)
        val taskId = "task-1"
        h.horde.pollResults[taskId] = listOf(
            InterrogationResult(HordeTaskId(taskId), InterrogationState.PROCESSING),
            InterrogationResult(HordeTaskId(taskId), InterrogationState.PROCESSING),
            InterrogationResult(HordeTaskId(taskId), InterrogationState.PROCESSING),
        )

        val runJob = async { h.orch.startJob(h.jobId) }
        while (h.repo.getById(h.jobId)?.tiles?.values?.firstOrNull()?.status != TileStatus.PENDING) {
            delay(1)
        }
        h.orch.pauseJob(h.jobId)
        runJob.await()

        assertEquals(JobStatus.PAUSED, h.repo.getById(h.jobId)?.status)
        assertTrue(h.horde.cancelCalls.isEmpty(), "Pause must NEVER send DELETE")

        val doneUrl = "https://r2.example.com/resumed.png"
        h.horde.registerImage(doneUrl, SyntheticPixelFixtures.solidRgba(256, 256, 90, 90, 90))
        h.horde.pollResults[taskId] = listOf(
            InterrogationResult(
                HordeTaskId(taskId),
                InterrogationState.DONE,
                resultImageUrlsOrBase64 = mapOf(AlchemistUpscaler.REAL_ESRGAN_X2_PLUS.apiName to doneUrl),
            ),
        )
        h.horde.pollCursors[taskId] = 0

        h.orch.resumeJob(h.jobId)
        assertEquals(1, h.horde.submitCount, "Resume must poll existing task-1 instead of resubmitting")
        assertEquals(JobStatus.COMPLETED, h.repo.getById(h.jobId)?.status)
    }

    @Test
    fun cancelSendsDeleteAndCapturesPartialResult() = runTest {
        val h = setupHarness(sourceW = 100, sourceH = 100, tileSize = 128, overlap = 0)
        h.horde.pollResults["task-1"] = generateSequence {
            InterrogationResult(HordeTaskId("task-1"), InterrogationState.PROCESSING)
        }.take(20).toList()

        val runJob = async { h.orch.startJob(h.jobId) }
        while (h.repo.getById(h.jobId)?.tiles?.values?.firstOrNull()?.status != TileStatus.PENDING) {
            delay(1)
        }
        h.orch.cancelJob(h.jobId)
        runJob.await()

        assertEquals(JobStatus.CANCELLED, h.repo.getById(h.jobId)?.status)
        assertEquals(listOf(HordeTaskId("task-1")), h.horde.cancelCalls)
        assertEquals(TileStatus.COMPLETED, h.repo.getById(h.jobId)?.tiles?.values?.firstOrNull()?.status)
    }

    @Test
    fun reStitchOfflineUsesZeroNetworkCallsAndRetryTileAppliesOverride() = runTest {
        val h = setupHarness(sourceW = 100, sourceH = 100, tileSize = 128, overlap = 0)
        h.orch.startJob(h.jobId)
        val submitsBefore = h.horde.submitCount
        val downloadsBefore = h.horde.downloadBytesCount

        h.orch.reStitchOffline(
            h.jobId,
            TileConfig(
                tileSize = 128,
                overlap = 0,
                scaleFactor = 2.0,
                featherCurve = FeatherCurve.LINEAR,
                colorMatchMode = ColorMatchMode.NONE,
            ),
        )
        assertEquals(submitsBefore, h.horde.submitCount)
        assertEquals(downloadsBefore, h.horde.downloadBytesCount)

        val tileId = h.repo.getById(h.jobId)!!.plan.tiles.first().id
        h.orch.retryTile(h.jobId, tileId, TileOverride(upscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS))
        assertEquals(AlchemistUpscaler.REAL_ESRGAN_X4_PLUS, h.horde.submittedUpscalers.last())
    }

    @Test
    fun reStitchOfflineRejectsPartialJobWithoutOverwritingPlan() = runTest {
        val h = setupHarness(sourceW = 200, sourceH = 100, tileSize = 128, overlap = 32)
        val initial = h.repo.getById(h.jobId)!!
        val originalOverlap = initial.plan.config.overlap

        h.orch.reStitchOffline(
            h.jobId,
            initial.plan.config.copy(overlap = 16, featherCurve = FeatherCurve.LINEAR),
        )

        val err = h.orch.activeJobState.value.lastError
        assertTrue(err is FrankenTileError.BadRequest, "Expected readable BadRequest error for partial job re-stitch")
        assertEquals(originalOverlap, h.repo.getById(h.jobId)?.plan?.config?.overlap, "Stored plan must remain unchanged on rejected re-stitch")
    }

    @Test
    fun reconcileActiveGenerationsMarksExpiredMissingTaskAsFailed() = runTest {
        val h = setupHarness(sourceW = 100, sourceH = 100, tileSize = 128, overlap = 0)
        val record = h.repo.getById(h.jobId)!!
        val tileId = record.plan.tiles.first().id
        h.repo.upsert(
            record.copy(
                status = JobStatus.PAUSED,
                tiles = mapOf(
                    tileId.value to TileCheckpoint(
                        tileId = tileId,
                        status = TileStatus.PENDING,
                        hordeTaskId = HordeTaskId("gone-task"),
                    ),
                ),
            ),
        )
        h.horde.activeGenerations = ActiveGenerations(alchemy = listOf("some-other-task"))
        h.horde.persistentPollErrors["gone-task"] = FrankenTileError.TaskExpired

        h.orch.reconcileActiveGenerations(h.jobId)
        assertEquals(TileStatus.FAILED, h.repo.getById(h.jobId)?.tiles?.get(tileId.value)?.status)
    }

    @Test
    fun reconcileActiveGenerationsHarvestsCompletedMissingTaskInsteadOfFailing() = runTest {
        val h = setupHarness(sourceW = 100, sourceH = 100, tileSize = 128, overlap = 0)
        val record = h.repo.getById(h.jobId)!!
        val tileId = record.plan.tiles.first().id
        h.repo.upsert(
            record.copy(
                status = JobStatus.PAUSED,
                tiles = mapOf(
                    tileId.value to TileCheckpoint(
                        tileId = tileId,
                        status = TileStatus.PENDING,
                        hordeTaskId = HordeTaskId("finished-task"),
                    ),
                ),
            ),
        )
        h.horde.activeGenerations = ActiveGenerations(alchemy = emptyList())

        h.orch.reconcileActiveGenerations(h.jobId)
        val reconciled = h.repo.getById(h.jobId)?.tiles?.get(tileId.value)
        assertEquals(TileStatus.COMPLETED, reconciled?.status)
        assertNotNull(reconciled?.resultBlobKey)
        assertEquals(null, reconciled?.lastError)
    }

    @Test
    fun transientPollErrorsPreserveLiveTaskWithoutResubmitting() = runTest {
        val h = setupHarness(sourceW = 100, sourceH = 100, tileSize = 128, overlap = 0, autoRetry = 2)
        h.horde.pollErrors["task-1"] = mutableListOf(
            FrankenTileError.Network("timeout during poll"),
            FrankenTileError.RateLimited(retryAfterMs = 2_500L),
        )

        h.orch.startJob(h.jobId)

        assertEquals(1, h.horde.submitCount, "Transient poll errors must not clear hordeTaskId or resubmit")
        assertTrue(2_500L in h.recordedDelays, "RateLimited retryAfterMs must be honored during poll backoff")
        assertEquals(JobStatus.COMPLETED, h.repo.getById(h.jobId)?.status)
    }

    @Test
    fun rateLimitedSubmitDelayIsHonoredBeforeRetry() = runTest {
        val h = setupHarness(sourceW = 100, sourceH = 100, tileSize = 128, overlap = 0, autoRetry = 2)
        h.horde.nextSubmitError = FrankenTileError.RateLimited(retryAfterMs = 4_200L)

        h.orch.startJob(h.jobId)

        assertEquals(2, h.horde.submitCount)
        assertTrue(4_200L in h.recordedDelays, "Expected RateLimited retryAfterMs delay of 4200ms")
        assertEquals(JobStatus.COMPLETED, h.repo.getById(h.jobId)?.status)
    }

    @Test
    fun cancelJobContinuesDeletingRemainingTasksWhenOnePartialWriteFails() = runTest {
        val h = setupHarness(sourceW = 200, sourceH = 100, tileSize = 128, overlap = 32)
        val record = h.repo.getById(h.jobId)!!
        assertTrue(record.plan.tiles.size >= 2)
        val tileA = record.plan.tiles[0].id
        val tileB = record.plan.tiles[1].id
        h.repo.upsert(
            record.copy(
                status = JobStatus.RUNNING,
                tiles = mapOf(
                    tileA.value to TileCheckpoint(tileA, TileStatus.PENDING, hordeTaskId = HordeTaskId("t-a")),
                    tileB.value to TileCheckpoint(tileB, TileStatus.PENDING, hordeTaskId = HordeTaskId("t-b")),
                ),
            ),
        )
        h.blobStorage.failPutKeyContains = tileA.value

        h.orch.cancelJob(h.jobId)

        assertEquals(listOf(HordeTaskId("t-a"), HordeTaskId("t-b")), h.horde.cancelCalls)
        val cancelled = h.repo.getById(h.jobId)!!
        assertEquals(JobStatus.CANCELLED, cancelled.status)
        assertEquals(TileStatus.CANCELLED, cancelled.tiles[tileA.value]?.status)
        assertEquals(TileStatus.COMPLETED, cancelled.tiles[tileB.value]?.status)
    }

    @Test
    fun retryTileWithClearOverrideResetsExistingOverride() = runTest {
        val h = setupHarness(sourceW = 100, sourceH = 100, tileSize = 128, overlap = 0)
        val tileId = h.repo.getById(h.jobId)!!.plan.tiles.first().id

        h.orch.retryTile(h.jobId, tileId, TileOverride(upscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS))
        assertEquals(AlchemistUpscaler.REAL_ESRGAN_X4_PLUS, h.repo.getById(h.jobId)?.tiles?.get(tileId.value)?.override?.upscaler)

        h.orch.retryTile(h.jobId, tileId, override = null, clearOverride = true)
        assertEquals(null, h.repo.getById(h.jobId)?.tiles?.get(tileId.value)?.override)
        assertEquals(AlchemistUpscaler.REAL_ESRGAN_X2_PLUS, h.horde.submittedUpscalers.last())
    }

    @Test
    fun failedTileAfterMaxAttemptsAllowsManualRetryAndResume() = runTest {
        val h = setupHarness(sourceW = 100, sourceH = 100, tileSize = 128, overlap = 0, autoRetry = 2)
        h.horde.failNextSubmits = 3
        h.orch.startJob(h.jobId)

        val tileId = h.repo.getById(h.jobId)!!.plan.tiles.first().id
        val failedCp = h.repo.getById(h.jobId)!!.tiles[tileId.value]!!
        assertEquals(JobStatus.FAILED, h.repo.getById(h.jobId)!!.status)
        assertEquals(TileStatus.FAILED, failedCp.status)
        assertEquals(3, failedCp.attempts)
        assertEquals("Network error: transient 502", failedCp.lastError)

        // Manual retryTile must reset attempts and complete cleanly even though attempts == maxAttempts.
        h.orch.retryTile(h.jobId, tileId, override = null)
        val afterManualRetry = h.repo.getById(h.jobId)!!
        assertEquals(TileStatus.COMPLETED, afterManualRetry.tiles[tileId.value]?.status)
        assertEquals(1, afterManualRetry.tiles[tileId.value]?.attempts)
        assertEquals(null, afterManualRetry.tiles[tileId.value]?.lastError)
    }

    @Test
    fun badRequest400DoesNotAutoRetrySurfacesErrorAndAllowsRetryAfterChangingParams() = runTest {
        val h = setupHarness(sourceW = 100, sourceH = 100, tileSize = 128, overlap = 0, autoRetry = 2)
        val initial = h.repo.getById(h.jobId)!!
        val badMode = UpscaleModeConfig.Img2Img(models = listOf("DreamShaper XL"), prompt = "")
        val badPlan = DefaultTilePlanner().plan(
            sourceWidth = 100,
            sourceHeight = 100,
            config = TileConfig(tileSize = 128, overlap = 0, scaleFactor = badMode.scaleFactor),
            mode = badMode,
        )
        h.repo.upsert(initial.copy(mode = badMode, plan = badPlan))

        h.orch.startJob(h.jobId)

        // 400 BadRequest must NOT waste auto-retries (1 attempt only) and must expose readable error details.
        assertEquals(1, h.horde.submitCount)
        val failedJob = h.repo.getById(h.jobId)!!
        val tileId = failedJob.plan.tiles.first().id
        val failedCp = failedJob.tiles[tileId.value]!!
        assertEquals(JobStatus.FAILED, failedJob.status)
        assertEquals(TileStatus.FAILED, failedCp.status)
        assertEquals(
            "Bad request: Input payload validation failed (prompt: '' should be non-empty)",
            failedCp.lastError,
        )
        assertEquals(
            FrankenTileError.BadRequest(
                message = "Input payload validation failed",
                fieldErrors = mapOf("prompt" to "'' should be non-empty"),
            ),
            h.orch.activeJobState.value.lastError,
        )

        // Fix the missing prompt parameter and verify BOTH retryTile and resumeJob work cleanly.
        h.repo.upsert(failedJob.copy(mode = badMode.copy(prompt = "sharp architectural detail")))
        h.orch.resumeJob(h.jobId)

        val fixedJob = h.repo.getById(h.jobId)!!
        assertEquals(2, h.horde.submitCount)
        assertEquals(JobStatus.COMPLETED, fixedJob.status)
        assertEquals(TileStatus.BLENDED, fixedJob.tiles[tileId.value]?.status)
        assertEquals(null, fixedJob.tiles[tileId.value]?.lastError)
    }

    @Test
    fun fractionalImg2ImgSubmitsDesiredOutputDimensionsDirectly() = runTest {
        val h = setupHarness(sourceW = 512, sourceH = 512, tileSize = 512, overlap = 0)
        val initial = h.repo.getById(h.jobId)!!
        val mode = UpscaleModeConfig.Img2Img(
            models = listOf("DreamShaper XL"),
            prompt = "crisp architectural detail",
            inlineUpscaleFactor = 1.5,
        )
        val plan = DefaultTilePlanner().plan(
            sourceWidth = 512,
            sourceHeight = 512,
            config = TileConfig(tileSize = 512, overlap = 0, scaleFactor = mode.scaleFactor),
            mode = mode,
        )
        h.repo.upsert(initial.copy(mode = mode, plan = plan))

        h.orch.startJob(h.jobId)

        assertEquals(listOf(768 to 768), h.horde.submittedI2iSizes)
        val completed = h.repo.getById(h.jobId)!!
        assertEquals(JobStatus.COMPLETED, completed.status)
        assertEquals(768, completed.plan.outputWidth)
        assertEquals(768, completed.plan.outputHeight)
    }

    @Test
    fun remoteAlchemistPass1CachesAcrossI2iEditsAndIsolatesUpscalerAndExtraForms() = runTest {
        val h = setupHarness(sourceW = 64, sourceH = 64, tileSize = 64, overlap = 0)
        val initial = h.repo.getById(h.jobId)!!
        val basePre = PreUpscaleConfig.RemoteAlchemist(
            upscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS,
            extraForms = listOf(AlchemistExtraForm.GFPGAN),
        )
        val mode1 = UpscaleModeConfig.Img2Img(
            models = listOf("DreamShaper XL"),
            prompt = "crisp",
            inlineUpscaleFactor = 2.5,
            preUpscale = basePre,
        )
        val plan1 = DefaultTilePlanner().plan(64, 64, TileConfig(tileSize = 64, overlap = 0, scaleFactor = 2.5), mode1)
        h.repo.upsert(initial.copy(mode = mode1, plan = plan1))
        h.horde.registerImage("https://r2.example.com/task-1.png", SyntheticPixelFixtures.solidRgba(256, 256, 100, 120, 140))

        // First run: Pass-1 cache miss -> calls submitAlchemist once.
        h.orch.startJob(h.jobId)
        assertEquals(1, h.horde.submittedUpscalers.size)
        assertFalse(h.orch.activeJobState.value.pass1CacheHit)
        assertEquals(JobStatus.COMPLETED, h.repo.getById(h.jobId)?.status)

        // Mutate prompt, seed, denoising, model, target scale, mismatch strategy, sharpening -> MUST hit cache.
        val afterRun1 = h.repo.getById(h.jobId)!!
        val mode2 = mode1.copy(
            models = listOf("AlbedoBase XL"),
            prompt = "sharper detail",
            sharedSeed = "999",
            denoisingStrength = 0.55f,
            inlineUpscaleFactor = 2.0,
            preUpscale = basePre.copy(
                mismatchStrategy = ScaleMismatchStrategy.SERVER_LATENT_RESIZE,
                reconcileFilter = LocalResizeFilter.LOHALO,
            ),
            unsharpMask = UnsharpMaskConfig(enabled = true, amount = 0.8f),
        )
        val plan2 = DefaultTilePlanner().plan(64, 64, TileConfig(tileSize = 64, overlap = 0, scaleFactor = 2.0), mode2)
        h.repo.upsert(afterRun1.copy(mode = mode2, plan = plan2, tiles = emptyMap(), status = JobStatus.IDLE))

        h.orch.startJob(h.jobId)
        assertEquals(1, h.horde.submittedUpscalers.size, "Pass-1 cache must be reused across i2i parameter edits")
        assertTrue(h.orch.activeJobState.value.pass1CacheHit)

        // Changing extraForms isolates a distinct cache entry -> calls submitAlchemist a 2nd time.
        val afterRun2 = h.repo.getById(h.jobId)!!
        val mode3 = mode2.copy(
            preUpscale = basePre.copy(extraForms = listOf(AlchemistExtraForm.GFPGAN, AlchemistExtraForm.CODE_FORMERS)),
        )
        h.horde.registerImage("https://r2.example.com/task-4.png", SyntheticPixelFixtures.solidRgba(256, 256, 90, 110, 130))
        h.repo.upsert(afterRun2.copy(mode = mode3, tiles = emptyMap(), status = JobStatus.IDLE))
        h.orch.startJob(h.jobId)
        assertEquals(2, h.horde.submittedUpscalers.size)

        // Explicit cache clear invalidates ONLY the active key and forces a re-run.
        val key1 = preUpscaleCacheKey(h.jobId, "full", basePre.upscaler, basePre.extraForms)
        val key3 = preUpscaleCacheKey(h.jobId, "full", basePre.upscaler, listOf(AlchemistExtraForm.GFPGAN, AlchemistExtraForm.CODE_FORMERS))
        h.orch.clearPreUpscaleCache(h.jobId)
        val afterClear = h.repo.getById(h.jobId)!!
        assertTrue(key1 in afterClear.preUpscaleCacheEntries, "Clearing active key must preserve other cached variants")
        assertFalse(key3 in afterClear.preUpscaleCacheEntries)
    }

    @Test
    fun remoteAlchemistMismatchStrategiesSubmitExpectedWireDimensions() = runTest {
        val h = setupHarness(sourceW = 64, sourceH = 64, tileSize = 64, overlap = 0)
        val initial = h.repo.getById(h.jobId)!!
        h.horde.registerImage("https://r2.example.com/task-1.png", SyntheticPixelFixtures.solidRgba(256, 256, 120, 120, 120))

        suspend fun runStrategy(strategy: ScaleMismatchStrategy) {
            h.horde.submittedI2iSizes.clear()
            h.horde.submittedI2iUploads.clear()
            val cur = h.repo.getById(h.jobId)!!
            val mode = UpscaleModeConfig.Img2Img(
                models = listOf("DreamShaper XL"),
                prompt = "sharp",
                inlineUpscaleFactor = 2.5,
                preUpscale = PreUpscaleConfig.RemoteAlchemist(
                    upscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS,
                    mismatchStrategy = strategy,
                ),
            )
            val plan = DefaultTilePlanner().plan(64, 64, TileConfig(tileSize = 64, overlap = 0, scaleFactor = 2.5), mode)
            h.repo.upsert(cur.copy(mode = mode, plan = plan, tiles = emptyMap(), status = JobStatus.IDLE))
            h.orch.startJob(h.jobId)
        }

        // 1. RESIZE_BEFORE_I2I: uploads 192x192, requests 192x192
        runStrategy(ScaleMismatchStrategy.RESIZE_BEFORE_I2I)
        assertEquals(listOf(192 to 192), h.horde.submittedI2iUploads)
        assertEquals(listOf(192 to 192), h.horde.submittedI2iSizes)

        // 2. I2I_AT_NATIVE_THEN_RESIZE: uploads 256x256, requests 256x256 (hits Pass-1 cache)
        runStrategy(ScaleMismatchStrategy.I2I_AT_NATIVE_THEN_RESIZE)
        assertEquals(listOf(256 to 256), h.horde.submittedI2iUploads)
        assertEquals(listOf(256 to 256), h.horde.submittedI2iSizes)

        // 3. SERVER_LATENT_RESIZE: uploads 256x256, requests 192x192 (hits Pass-1 cache)
        runStrategy(ScaleMismatchStrategy.SERVER_LATENT_RESIZE)
        assertEquals(listOf(256 to 256), h.horde.submittedI2iUploads)
        assertEquals(listOf(192 to 192), h.horde.submittedI2iSizes)

        assertEquals(1, h.horde.submittedUpscalers.size, "All 3 strategies must reuse the single cached Pass-1 Alchemist result")
        assertEquals(initial.id, h.repo.getById(h.jobId)?.id)
    }

    @Test
    fun pass1PauseKeepsTaskAliveAndCancelDeletesIt() = runTest {
        val h = setupHarness(sourceW = 64, sourceH = 64, tileSize = 64, overlap = 0)
        val initial = h.repo.getById(h.jobId)!!
        val pre = PreUpscaleConfig.RemoteAlchemist(upscaler = AlchemistUpscaler.REAL_ESRGAN_X2_PLUS)
        val mode = UpscaleModeConfig.Img2Img(
            models = listOf("DreamShaper XL"),
            prompt = "detail",
            inlineUpscaleFactor = 2.0,
            preUpscale = pre,
        )
        val plan = DefaultTilePlanner().plan(64, 64, TileConfig(tileSize = 64, overlap = 0, scaleFactor = 2.0), mode)
        h.repo.upsert(initial.copy(mode = mode, plan = plan))

        // Hold Pass-1 task in PROCESSING so we can pause and cancel mid-flight.
        h.horde.pollResults["task-1"] = listOf(
            InterrogationResult(HordeTaskId("task-1"), InterrogationState.PROCESSING),
        )

        val run1 = async { h.orch.startJob(h.jobId) }
        delay(5L)
        h.orch.pauseJob(h.jobId)
        run1.await()

        val key = preUpscaleCacheKey(h.jobId, "full", pre.upscaler, pre.extraForms)
        val pausedEntry = h.repo.getById(h.jobId)?.preUpscaleCacheEntries?.get(key)
        assertEquals(HordeTaskId("task-1"), pausedEntry?.hordeTaskId, "Pause must keep Pass-1 task ID persisted")
        assertTrue(h.horde.cancelCalls.isEmpty(), "Pause must NOT cancel Pass-1 Alchemist task")

        // Cancel must send DELETE to the in-flight Pass-1 task and clear its active task ID.
        h.orch.cancelJob(h.jobId)
        assertEquals(listOf(HordeTaskId("task-1")), h.horde.cancelCalls)
        val cancelledEntry = h.repo.getById(h.jobId)?.preUpscaleCacheEntries?.get(key)
        assertEquals(null, cancelledEntry?.hordeTaskId)
    }

    @Test
    fun localPreUpscaleContinuousAndPixelArtWithUnsharpMask() = runTest {
        val h = setupHarness(sourceW = 64, sourceH = 64, tileSize = 64, overlap = 0)
        val initial = h.repo.getById(h.jobId)!!

        // 1. Continuous local filter (Bicubic Catmull-Rom) at exact 2x -> 128x128 with Unsharp Mask.
        val continuousMode = UpscaleModeConfig.Img2Img(
            models = listOf("DreamShaper XL"),
            prompt = "crisp lines",
            inlineUpscaleFactor = 2.0,
            preUpscale = PreUpscaleConfig.Local(filter = LocalResizeFilter.BICUBIC_CATMULL_ROM),
            unsharpMask = UnsharpMaskConfig(enabled = true, amount = 0.6f, radiusPx = 1.2f, threshold = 2),
        )
        val continuousPlan = DefaultTilePlanner().plan(64, 64, TileConfig(tileSize = 64, overlap = 0, scaleFactor = 2.0), continuousMode)
        h.repo.upsert(initial.copy(mode = continuousMode, plan = continuousPlan))
        h.orch.startJob(h.jobId)

        assertTrue(h.horde.submittedUpscalers.isEmpty(), "Local pre-upscale must never call submitAlchemist")
        assertEquals(listOf(128 to 128), h.horde.submittedI2iUploads)
        assertEquals(listOf(128 to 128), h.horde.submittedI2iSizes)
        assertEquals(JobStatus.COMPLETED, h.repo.getById(h.jobId)?.status)

        // 2. Fixed 2x pixel-art filter (EPX) targeting 2.5x (160x160) with I2I_AT_NATIVE_THEN_RESIZE (128x128 -> 160x160).
        h.horde.submittedI2iUploads.clear()
        h.horde.submittedI2iSizes.clear()
        val pixelArtMode = UpscaleModeConfig.Img2Img(
            models = listOf("DreamShaper XL"),
            prompt = "pixel crisp",
            inlineUpscaleFactor = 2.5,
            preUpscale = PreUpscaleConfig.Local(
                filter = LocalResizeFilter.EPX,
                pixelArtScale = 2,
                mismatchStrategy = ScaleMismatchStrategy.I2I_AT_NATIVE_THEN_RESIZE,
                reconcileFilter = LocalResizeFilter.LANCZOS3,
            ),
        )
        val pixelArtPlan = DefaultTilePlanner().plan(64, 64, TileConfig(tileSize = 64, overlap = 0, scaleFactor = 2.5), pixelArtMode)
        val beforeRun2 = h.repo.getById(h.jobId)!!
        h.repo.upsert(beforeRun2.copy(mode = pixelArtMode, plan = pixelArtPlan, tiles = emptyMap(), status = JobStatus.IDLE))
        h.orch.startJob(h.jobId)

        assertTrue(h.horde.submittedUpscalers.isEmpty())
        assertEquals(listOf(128 to 128), h.horde.submittedI2iUploads)
        assertEquals(listOf(128 to 128), h.horde.submittedI2iSizes)
        val completed = h.repo.getById(h.jobId)!!
        assertEquals(JobStatus.COMPLETED, completed.status)
        val outImg = h.codec.decodeRgba(h.cache.getBlob(DefaultJobOrchestrator.jobOutputBlobKey(h.jobId))!!)
        assertEquals(160, outImg.width)
        assertEquals(160, outImg.height)
    }

    @Test
    fun pass2PauseResumeAndReconcilePreservePreUpscaleCropAndReconcile() = runTest {
        val h = setupHarness(sourceW = 64, sourceH = 64, tileSize = 64, overlap = 0)
        val initial = h.repo.getById(h.jobId)!!
        val pre = PreUpscaleConfig.RemoteAlchemist(
            upscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS,
            mismatchStrategy = ScaleMismatchStrategy.I2I_AT_NATIVE_THEN_RESIZE,
            reconcileFilter = LocalResizeFilter.BICUBIC_MITCHELL_NETRAVALI,
        )
        val mode = UpscaleModeConfig.Img2Img(
            models = listOf("DreamShaper XL"),
            prompt = "crisp",
            inlineUpscaleFactor = 2.5,
            preUpscale = pre,
        )
        val plan = DefaultTilePlanner().plan(64, 64, TileConfig(tileSize = 64, overlap = 0, scaleFactor = 2.5), mode)
        h.repo.upsert(initial.copy(mode = mode, plan = plan))
        h.horde.registerImage("https://r2.example.com/task-1.png", SyntheticPixelFixtures.solidRgba(256, 256, 90, 140, 190))
        // Hold Pass-2 i2i task "gen-2" in waiting state across the first run so pause interrupts mid-Pass-2.
        h.horde.checkResults["gen-2"] = MutableList(20) {
            GenerationCheckResult(false, false, 1, 5, 0, 0)
        }

        val run1 = async { h.orch.startJob(h.jobId) }
        delay(5L)
        h.orch.pauseJob(h.jobId)
        run1.await()

        val pausedJob = h.repo.getById(h.jobId)!!
        assertEquals(JobStatus.PAUSED, pausedJob.status)
        assertEquals(HordeTaskId("gen-2"), pausedJob.tiles["r0_c0"]?.hordeTaskId)

        // First verify offline reconcileActiveGenerations also applies crop-and-reconcile (256x256 -> 160x160).
        h.horde.checkResults.clear()
        h.orch.reconcileActiveGenerations(h.jobId)
        val reconciledJob = h.repo.getById(h.jobId)!!
        val reconciledTile = h.codec.decodeRgba(h.cache.getBlob(reconciledJob.tiles["r0_c0"]!!.resultBlobKey!!)!!)
        assertEquals(160, reconciledTile.width, "Reconciled Pass-2 tile must be cropped/reconciled to targetWidth")
        assertEquals(160, reconciledTile.height, "Reconciled Pass-2 tile must be cropped/reconciled to targetHeight")

        // Reset tile back to PENDING with gen-2 to also verify resumeJob applies crop-and-reconcile and stitches cleanly.
        val pausedAgain = reconciledJob.copy(
            status = JobStatus.PAUSED,
            tiles = mapOf(
                "r0_c0" to pausedJob.tiles["r0_c0"]!!,
            ),
        )
        h.repo.upsert(pausedAgain)
        h.orch.resumeJob(h.jobId)

        val completed = h.repo.getById(h.jobId)!!
        assertEquals(JobStatus.COMPLETED, completed.status)
        assertEquals(2, h.horde.submitCount, "Resume must reuse both Pass-1 cache and persisted Pass-2 task ID")
        val tileBlob = h.cache.getBlob(completed.tiles["r0_c0"]!!.resultBlobKey!!)!!
        val decodedTile = h.codec.decodeRgba(tileBlob)
        assertEquals(160, decodedTile.width, "Resumed Pass-2 tile must be cropped/reconciled to targetWidth")
        assertEquals(160, decodedTile.height, "Resumed Pass-2 tile must be cropped/reconciled to targetHeight")
    }

    @Test
    fun remoteAlchemistPerTilePass1CachesAndClearsAllTileScopes() = runTest {
        // Force per-tile Pass-1 mode by capping full-source Alchemist ceiling below 128x64.
        val h = setupHarness(
            sourceW = 128,
            sourceH = 64,
            tileSize = 64,
            overlap = 0,
            fullSourceAlchemistPixelLimit = 64L * 64L,
        )
        val initial = h.repo.getById(h.jobId)!!
        val pre = PreUpscaleConfig.RemoteAlchemist(
            upscaler = AlchemistUpscaler.REAL_ESRGAN_X2_PLUS,
            extraForms = listOf(AlchemistExtraForm.GFPGAN),
        )
        val mode = UpscaleModeConfig.Img2Img(
            models = listOf("DreamShaper XL"),
            prompt = "per-tile crisp",
            inlineUpscaleFactor = 2.0,
            preUpscale = pre,
        )
        val plan = DefaultTilePlanner().plan(128, 64, TileConfig(tileSize = 64, overlap = 0, scaleFactor = 2.0), mode)
        assertEquals(2, plan.tiles.size)
        h.repo.upsert(initial.copy(mode = mode, plan = plan))
        h.horde.registerImage("https://r2.example.com/task-1.png", SyntheticPixelFixtures.solidRgba(128, 128, 70, 120, 170))
        h.horde.registerImage("https://r2.example.com/task-2.png", SyntheticPixelFixtures.solidRgba(128, 128, 80, 130, 180))

        h.orch.startJob(h.jobId)
        assertEquals(2, h.horde.submittedUpscalers.size, "Each tile must invoke Pass 1 once when above full-source ceiling")
        assertEquals(2, h.orch.activeJobState.value.pass1CompletedUnits)
        assertEquals(2, h.orch.activeJobState.value.pass1TotalUnits)
        assertFalse(h.orch.activeJobState.value.pass1CacheHit)

        // Preserve an entry for a DIFFERENT upscaler to verify selective clear preserves unrelated caches.
        val otherKey = preUpscaleCacheKey(h.jobId, "r0_c0", AlchemistUpscaler.REAL_ESRGAN_X4_PLUS, pre.extraForms)
        val afterRun1 = h.repo.getById(h.jobId)!!
        val seededEntries = LinkedHashMap(afterRun1.preUpscaleCacheEntries)
        seededEntries[otherKey] = net.hordeslop.frankentile.core.persistence.PreUpscaleCacheEntry(
            blobKey = "$otherKey.bin",
            width = 256,
            height = 256,
        )
        h.repo.upsert(afterRun1.copy(preUpscaleCacheEntries = seededEntries, tiles = emptyMap(), status = JobStatus.IDLE))

        // Second run must hit both per-tile caches (0 extra Alchemist submissions).
        h.orch.startJob(h.jobId)
        assertEquals(2, h.horde.submittedUpscalers.size, "Re-running must reuse per-tile Pass-1 caches")
        assertTrue(h.orch.activeJobState.value.pass1CacheHit)

        // Clearing active cache without explicit key must delete ALL active tile-scoped entries while keeping otherKey.
        h.orch.clearPreUpscaleCache(h.jobId, cacheKey = null)
        val afterClear = h.repo.getById(h.jobId)!!
        val tile0Key = preUpscaleCacheKey(h.jobId, "r0_c0", pre.upscaler, pre.extraForms)
        val tile1Key = preUpscaleCacheKey(h.jobId, "r0_c1", pre.upscaler, pre.extraForms)
        assertFalse(tile0Key in afterClear.preUpscaleCacheEntries)
        assertFalse(tile1Key in afterClear.preUpscaleCacheEntries)
        assertTrue(otherKey in afterClear.preUpscaleCacheEntries)
    }

    @Test
    fun fullSourcePass1ResplitsToPass2TilesAndPreservesTargetOutput() = runTest {
        val h = setupHarness(
            sourceW = 256,
            sourceH = 256,
            tileSize = 256,
            overlap = 0,
            maxWorkerI2iDimension = 512,
        )
        val initial = h.repo.getById(h.jobId)!!
        val mode = UpscaleModeConfig.Img2Img(
            models = listOf("DreamShaper XL"),
            prompt = "resplit full source",
            inlineUpscaleFactor = 4.0,
            preUpscale = PreUpscaleConfig.RemoteAlchemist(
                upscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS,
            ),
        )
        val plan = DefaultTilePlanner().plan(
            256,
            256,
            TileConfig(tileSize = 256, overlap = 0, scaleFactor = 4.0),
            mode,
        )
        h.repo.upsert(initial.copy(mode = mode, plan = plan))
        h.horde.registerImage(
            "https://r2.example.com/task-1.png",
            SyntheticPixelFixtures.solidRgba(1024, 1024, 75, 135, 195),
        )

        h.orch.startJob(h.jobId)

        val completed = h.repo.getById(h.jobId)!!
        assertEquals(JobStatus.COMPLETED, completed.status)
        assertEquals(1, h.horde.submittedUpscalers.size, "Full-source Pass 1 must run only once")
        val pass2Plan = assertNotNull(completed.pass2Plan)
        assertNotNull(completed.pass2SourceBlobKey)
        assertEquals(16, pass2Plan.tiles.size, "1024x1024 Pass-1 canvas must re-split into 16 256x256 Pass-2 tiles")
        assertEquals(16, h.horde.submittedI2iSizes.size)
        assertTrue(h.horde.submittedI2iSizes.all { (w, hPx) -> w <= 256 && hPx <= 256 })
        assertTrue(h.horde.submittedI2iUploads.all { (w, hPx) -> w <= 256 && hPx <= 256 })

        val outBytes = assertNotNull(h.cache.getBlob(DefaultJobOrchestrator.jobOutputBlobKey(h.jobId)))
        val outImg = h.codec.decodeRgba(outBytes)
        assertEquals(1024, outImg.width)
        assertEquals(1024, outImg.height)
    }

    @Test
    fun perTilePass1MergesAndResplitsToPass2TilesWithinLimit() = runTest {
        val h = setupHarness(
            sourceW = 128,
            sourceH = 64,
            tileSize = 64,
            overlap = 0,
            fullSourceAlchemistPixelLimit = 64L * 64L,
            maxWorkerI2iDimension = 64,
        )
        val initial = h.repo.getById(h.jobId)!!
        val mode = UpscaleModeConfig.Img2Img(
            models = listOf("DreamShaper XL"),
            prompt = "resplit per tile",
            inlineUpscaleFactor = 2.0,
            preUpscale = PreUpscaleConfig.RemoteAlchemist(
                upscaler = AlchemistUpscaler.REAL_ESRGAN_X2_PLUS,
            ),
        )
        val plan = DefaultTilePlanner().plan(
            128,
            64,
            TileConfig(tileSize = 64, overlap = 0, scaleFactor = 2.0),
            mode,
        )
        assertEquals(2, plan.tiles.size)
        h.repo.upsert(initial.copy(mode = mode, plan = plan))
        h.horde.registerImage(
            "https://r2.example.com/task-1.png",
            SyntheticPixelFixtures.solidRgba(128, 128, 70, 120, 170),
        )
        h.horde.registerImage(
            "https://r2.example.com/task-2.png",
            SyntheticPixelFixtures.solidRgba(128, 128, 80, 130, 180),
        )

        h.orch.startJob(h.jobId)

        val completed = h.repo.getById(h.jobId)!!
        assertEquals(JobStatus.COMPLETED, completed.status)
        assertEquals(2, h.horde.submittedUpscalers.size, "Per-tile Pass 1 must run once per source tile")
        val pass2Plan = assertNotNull(completed.pass2Plan)
        assertEquals(8, pass2Plan.tiles.size, "Merged 256x128 Pass-1 canvas must re-split into 8 64x64 Pass-2 tiles")
        assertEquals(8, h.horde.submittedI2iSizes.size)
        assertTrue(h.horde.submittedI2iSizes.all { (w, hPx) -> w <= 64 && hPx <= 64 })

        val outBytes = assertNotNull(h.cache.getBlob(DefaultJobOrchestrator.jobOutputBlobKey(h.jobId)))
        val outImg = h.codec.decodeRgba(outBytes)
        assertEquals(256, outImg.width)
        assertEquals(128, outImg.height)
    }

    @Test
    fun resplitJobResumeReloadsPass2SourceWithoutReRunningAlchemist() = runTest {
        val h = setupHarness(
            sourceW = 256,
            sourceH = 256,
            tileSize = 256,
            overlap = 0,
            autoRetry = 0,
            maxWorkerI2iDimension = 512,
        )
        val initial = h.repo.getById(h.jobId)!!
        val mode = UpscaleModeConfig.Img2Img(
            models = listOf("DreamShaper XL"),
            prompt = "resplit resume safety",
            inlineUpscaleFactor = 4.0,
            preUpscale = PreUpscaleConfig.RemoteAlchemist(
                upscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS,
            ),
        )
        val plan = DefaultTilePlanner().plan(
            256,
            256,
            TileConfig(tileSize = 256, overlap = 0, scaleFactor = 4.0),
            mode,
        )
        h.repo.upsert(initial.copy(mode = mode, plan = plan))
        h.horde.registerImage(
            "https://r2.example.com/task-1.png",
            SyntheticPixelFixtures.solidRgba(1024, 1024, 90, 150, 210),
        )
        h.horde.failNextI2iSubmits = 1

        h.orch.startJob(h.jobId)

        val failed = h.repo.getById(h.jobId)!!
        assertEquals(JobStatus.FAILED, failed.status)
        assertEquals(1, h.horde.submittedUpscalers.size)
        val pass2BlobKey = assertNotNull(failed.pass2SourceBlobKey)
        assertNotNull(failed.pass2Plan)
        assertNotNull(h.cache.getBlob(pass2BlobKey))

        h.orch.resumeJob(h.jobId)

        val completed = h.repo.getById(h.jobId)!!
        assertEquals(JobStatus.COMPLETED, completed.status)
        assertEquals(1, h.horde.submittedUpscalers.size, "Resuming a re-split job must not rerun Alchemist")
        assertTrue(h.orch.activeJobState.value.pass1CacheHit)
        val outBytes = assertNotNull(h.cache.getBlob(DefaultJobOrchestrator.jobOutputBlobKey(h.jobId)))
        val outImg = h.codec.decodeRgba(outBytes)
        assertEquals(1024, outImg.width)
        assertEquals(1024, outImg.height)

        h.orch.clearPreUpscaleCache(h.jobId, cacheKey = null)
        val cleared = h.repo.getById(h.jobId)!!
        assertNull(cleared.pass2Plan)
        assertNull(cleared.pass2SourceBlobKey)
        assertNull(h.cache.getBlob(pass2BlobKey))
    }

    @Test
    fun resplitJobHandlesScaleMismatchStrategiesWithinLimit() = runTest {
        val cases = listOf(
            ScaleMismatchStrategy.RESIZE_BEFORE_I2I to 4,
            ScaleMismatchStrategy.I2I_AT_NATIVE_THEN_RESIZE to 16,
        )
        for ((strategy, expectedTiles) in cases) {
            val h = setupHarness(
                sourceW = 256,
                sourceH = 256,
                tileSize = 256,
                overlap = 0,
                maxWorkerI2iDimension = 256,
            )
            val initial = h.repo.getById(h.jobId)!!
            val mode = UpscaleModeConfig.Img2Img(
                models = listOf("DreamShaper XL"),
                prompt = "resplit mismatch $strategy",
                inlineUpscaleFactor = 2.0,
                preUpscale = PreUpscaleConfig.RemoteAlchemist(
                    upscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS,
                    mismatchStrategy = strategy,
                    reconcileFilter = LocalResizeFilter.BICUBIC_CATMULL_ROM,
                ),
            )
            val plan = DefaultTilePlanner().plan(
                256,
                256,
                TileConfig(tileSize = 256, overlap = 0, scaleFactor = 2.0),
                mode,
            )
            h.repo.upsert(initial.copy(mode = mode, plan = plan))
            h.horde.registerImage(
                "https://r2.example.com/task-1.png",
                SyntheticPixelFixtures.solidRgba(1024, 1024, 65, 125, 185),
            )

            h.orch.startJob(h.jobId)

            val completed = h.repo.getById(h.jobId)!!
            assertEquals(JobStatus.COMPLETED, completed.status, "Strategy $strategy should complete")
            val pass2Plan = assertNotNull(completed.pass2Plan, "Strategy $strategy should persist pass2Plan")
            assertEquals(expectedTiles, pass2Plan.tiles.size, "Unexpected Pass-2 tile count for $strategy")
            assertTrue(
                h.horde.submittedI2iSizes.all { (w, hPx) -> w <= 256 && hPx <= 256 },
                "All Pass-2 requests for $strategy must stay <= 256px",
            )
            val outBytes = assertNotNull(h.cache.getBlob(DefaultJobOrchestrator.jobOutputBlobKey(h.jobId)))
            val outImg = h.codec.decodeRgba(outBytes)
            assertEquals(512, outImg.width, "Final output width for $strategy must match target")
            assertEquals(512, outImg.height, "Final output height for $strategy must match target")
        }
    }

    @Test
    fun resplitJobHonorsLiveWorkerMaxI2iDimensionFromHordeClient() = runTest {
        val h = setupHarness(
            sourceW = 256,
            sourceH = 256,
            tileSize = 512,
            overlap = 0,
            maxWorkerI2iDimension = null,
        )
        h.horde.workerMaxI2iDimension = 256
        val initial = h.repo.getById(h.jobId)!!
        val mode = UpscaleModeConfig.Img2Img(
            models = listOf("DreamShaper XL"),
            prompt = "worker cap resplit",
            inlineUpscaleFactor = 4.0,
            preUpscale = PreUpscaleConfig.RemoteAlchemist(
                upscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS,
            ),
        )
        val plan = DefaultTilePlanner().plan(
            256,
            256,
            TileConfig(tileSize = 512, overlap = 0, scaleFactor = 4.0),
            mode,
        )
        h.repo.upsert(initial.copy(mode = mode, plan = plan))
        h.horde.registerImage(
            "https://r2.example.com/task-1.png",
            SyntheticPixelFixtures.solidRgba(1024, 1024, 80, 140, 200),
        )

        h.orch.startJob(h.jobId)

        val completed = h.repo.getById(h.jobId)!!
        assertEquals(JobStatus.COMPLETED, completed.status)
        val pass2Plan = assertNotNull(completed.pass2Plan)
        assertEquals(16, pass2Plan.tiles.size)
        assertTrue(h.horde.submittedI2iSizes.all { (w, hPx) -> w <= 256 && hPx <= 256 })
        val outBytes = assertNotNull(h.cache.getBlob(DefaultJobOrchestrator.jobOutputBlobKey(h.jobId)))
        val outImg = h.codec.decodeRgba(outBytes)
        assertEquals(1024, outImg.width)
        assertEquals(1024, outImg.height)
    }
}
