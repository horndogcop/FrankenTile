// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.horde

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.hordeslop.frankentile.core.model.AlchemistExtraForm
import net.hordeslop.frankentile.core.model.AlchemistUpscaler
import net.hordeslop.frankentile.core.model.FrankenTileError
import net.hordeslop.frankentile.core.model.HordeModelInfo
import net.hordeslop.frankentile.core.model.HordeModelRequirements
import net.hordeslop.frankentile.core.model.HordeTaskId
import net.hordeslop.frankentile.core.model.InterrogationState
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.toReadableMessage
import net.hordeslop.frankentile.core.testing.FakeClock
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HordeClientFunctionalTest {

    private val testJson = Json { ignoreUnknownKeys = true }

    private fun readBody(request: HttpRequestData): String = when (val body = request.body) {
        is TextContent -> body.text
        is OutgoingContent.ByteArrayContent -> body.bytes().decodeToString()
        else -> ""
    }

    private fun jsonHeaders(extra: Map<String, String> = emptyMap()) = headersOf(
        *buildList {
            add(HttpHeaders.ContentType to listOf(ContentType.Application.Json.toString()))
            extra.forEach { (k, v) -> add(k to listOf(v)) }
        }.toTypedArray(),
    )

    private fun createClient(
        engine: MockEngine,
        clock: FakeClock = FakeClock(),
        recordedDelays: MutableList<Long> = mutableListOf(),
        baseUrl: () -> String = { "https://aihorde.net/api/v2" },
        minIntervalMs: () -> Long = { 0L },
        maxIntervalMs: () -> Long = { 15_000L },
        modelCacheTtlMs: Long = 60_000L,
        logs: MutableList<String> = mutableListOf(),
    ): KtorHordeClient {
        val pacer = DefaultRateLimitPacer(
            nowEpochMillis = clock::nowEpochMillis,
            delayFn = { ms ->
                recordedDelays += ms
                clock.advanceByMillis(ms)
            },
        )
        return KtorHordeClient(
            httpClient = HttpClient(engine),
            baseUrlProvider = baseUrl,
            pacer = pacer,
            nowEpochMillis = clock::nowEpochMillis,
            minIntervalMsProvider = minIntervalMs,
            maxIntervalMsProvider = maxIntervalMs,
            modelCacheTtlMs = modelCacheTtlMs,
            log = { logs += it },
        )
    }

    @Test
    fun endpointPolicyAllowsHttpsAndLoopbackAndRejectsUnsafeUrls() = runTest {
        val validator = DefaultHordeEndpointValidator()
        assertEquals("https://aihorde.net/api/v2", validator.validate("https://aihorde.net/api/v2/").getOrThrow())
        assertEquals("http://localhost:8080/api/v2", validator.validate("http://localhost:8080/api/v2").getOrThrow())
        assertEquals("http://127.0.0.1:9000", validator.validate("http://127.0.0.1:9000/").getOrThrow())
        assertEquals("http://[::1]:8080", validator.validate("http://[::1]:8080").getOrThrow())

        val rejected = listOf(
            "",
            "http://aihorde.net/api/v2",
            "http://localhost.evil.com/api/v2",
            "https://aihorde.net/api/v2?apikey=secret",
            "https://aihorde.net/api/v2#frag",
            "https://user:pass@aihorde.net/api/v2",
            "ftp://aihorde.net/api/v2",
        )
        for (bad in rejected) {
            val failure = validator.validate(bad).exceptionOrNull()
            val wrapped = assertIs<HordeCallException>(failure, "Expected failure for $bad")
            assertIs<FrankenTileError.InvalidEndpointUrl>(wrapped.error, "Expected InvalidEndpointUrl for $bad")
        }

        val engine = MockEngine { request ->
            assertNull(request.headers["apikey"], "apikey must never be attached to downloads")
            respond(
                content = byteArrayOf(10, 20, 30),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "image/webp"),
            )
        }
        val client = createClient(engine)
        val evilDownload = client.downloadBytes("http://localhost.evil.com/tile.webp")
        assertIs<FrankenTileError.InvalidEndpointUrl>(
            assertIs<HordeCallException>(evilDownload.exceptionOrNull()).error,
        )
        val signedOk = client.downloadBytes("https://r2.example.com/tile.webp?X-Amz-Signature=abc123")
        assertContentEquals(byteArrayOf(10, 20, 30), signedOk.getOrThrow())
    }

    @Test
    fun alchemistWorkflowStripsDataUriSendsDirectFormNamesAndHandlesPartialDelete() = runTest {
        val logs = mutableListOf<String>()
        var statusCalls = 0
        val recordedRequests = mutableListOf<HttpRequestData>()
        val recordedBodies = mutableListOf<String>()

        val engine = MockEngine { request ->
            recordedRequests += request
            recordedBodies += readBody(request)
            when {
                request.method == HttpMethod.Post && request.url.encodedPath.endsWith("/interrogate/async") ->
                    respond("""{"id":"task-alch-1"}""", HttpStatusCode.Accepted, jsonHeaders())
                request.method == HttpMethod.Get && request.url.encodedPath.endsWith("/interrogate/status/task-alch-1") -> {
                    statusCalls++
                    val payload = when (statusCalls) {
                        1 -> """{"state":"waiting","forms":[]}"""
                        2 -> """{"state":"processing","forms":[]}"""
                        else -> """
                            {
                              "state":"done",
                              "forms":[
                                {"form":"RealESRGAN_x4plus","state":"done","result":{"RealESRGAN_x4plus":"https://r2.example.com/up.webp"}},
                                {"form":"GFPGANv1.3","state":"done","result":{"url":"https://r2.example.com/face.webp"}}
                              ]
                            }
                        """.trimIndent()
                    }
                    respond(payload, HttpStatusCode.OK, jsonHeaders())
                }
                request.method == HttpMethod.Delete && request.url.encodedPath.endsWith("/interrogate/status/task-alch-1") ->
                    respond(
                        """
                        {
                          "state":"partial",
                          "forms":[
                            {"form":"RealESRGAN_x4plus","state":"done","result":{"RealESRGAN_x4plus":"https://r2.example.com/partial.webp"}}
                          ]
                        }
                        """.trimIndent(),
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                request.method == HttpMethod.Delete && request.url.encodedPath.endsWith("/interrogate/status/expired") ->
                    respond("""{"message":"not found"}""", HttpStatusCode.NotFound, jsonHeaders())
                else -> respond("""{"message":"unexpected"}""", HttpStatusCode.BadRequest, jsonHeaders())
            }
        }

        val secretKey = "super-secret-api-key"
        val client = createClient(engine, logs = logs)
        val taskId = client.submitAlchemist(
            apiKey = secretKey,
            rawBase64Image = "  data:image/png;base64,Zm9vYmFy  ",
            upscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS,
            extraForms = listOf(AlchemistExtraForm.GFPGAN_V1_3, AlchemistExtraForm.GFPGAN_V1_3),
            trustedWorkers = true,
            slowWorkers = false,
        ).getOrThrow()

        assertEquals(HordeTaskId("task-alch-1"), taskId)
        assertEquals(KtorHordeClient.DEFAULT_CLIENT_AGENT, recordedRequests[0].headers["Client-Agent"])
        assertEquals(secretKey, recordedRequests[0].headers["apikey"])

        val submitJson = testJson.parseToJsonElement(recordedBodies[0]).jsonObject
        assertEquals("Zm9vYmFy", submitJson["source_image"]!!.jsonPrimitive.content)
        val forms = submitJson["forms"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertEquals(listOf("RealESRGAN_x4plus", "GFPGANv1.3"), forms)
        assertTrue(submitJson["trusted_workers"]!!.jsonPrimitive.boolean)
        assertEquals(false, submitJson["slow_workers"]!!.jsonPrimitive.boolean)

        assertEquals(InterrogationState.WAITING, client.getInterrogationStatus(taskId).getOrThrow().state)
        assertEquals(InterrogationState.PROCESSING, client.getInterrogationStatus(taskId).getOrThrow().state)
        val done = client.getInterrogationStatus(taskId).getOrThrow()
        assertEquals(InterrogationState.DONE, done.state)
        assertEquals("https://r2.example.com/up.webp", done.resultImageUrlsOrBase64["RealESRGAN_x4plus"])
        assertEquals("https://r2.example.com/face.webp", done.resultImageUrlsOrBase64["GFPGANv1.3"])

        val partial = client.cancelInterrogation(taskId).getOrThrow()
        assertEquals(InterrogationState.PARTIAL, partial.state)
        assertEquals("https://r2.example.com/partial.webp", partial.resultImageUrlsOrBase64["RealESRGAN_x4plus"])

        val expiredCancel = client.cancelInterrogation(HordeTaskId("expired")).getOrThrow()
        assertEquals(InterrogationState.CANCELLED, expiredCancel.state)

        assertTrue(logs.none { secretKey in it }, "Logs must never leak apikey")
        assertTrue(logs.none { "Zm9vYmFy" in it }, "Logs must never leak base64 payload")
    }

    @Test
    fun img2ImgWorkflowDryRunSubmitCheckStatusAndR2Download() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        val bodies = mutableListOf<String>()
        val imageBytes = byteArrayOf(82, 73, 70, 70, 1, 2, 3)

        val engine = MockEngine { request ->
            requests += request
            bodies += readBody(request)
            when {
                request.url.host == "r2.example.com" -> {
                    assertNull(request.headers["apikey"], "apikey must never be sent to R2 host")
                    respond(imageBytes, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "image/webp"))
                }
                request.method == HttpMethod.Post && request.url.encodedPath.endsWith("/generate/async") -> {
                    val body = readBody(request)
                    if (body.contains("\"dry_run\":true")) {
                        respond(
                            """{"kudos":6.5,"resolved":{"models":["EpicRealism"],"params":{"width":512,"height":512}}}""",
                            HttpStatusCode.OK,
                            jsonHeaders(),
                        )
                    } else {
                        respond("""{"id":"gen-1"}""", HttpStatusCode.Accepted, jsonHeaders())
                    }
                }
                request.method == HttpMethod.Get && request.url.encodedPath.endsWith("/generate/check/gen-1") ->
                    respond(
                        """{"done":true,"faulted":false,"wait_time":0,"queue_position":0,"finished":1,"processing":0}""",
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                request.method == HttpMethod.Get && request.url.encodedPath.endsWith("/generate/status/gen-1") ->
                    respond(
                        """{"done":true,"faulted":false,"generations":[{"img":"https://r2.example.com/gen-1.webp?sig=1","worker":"w1","seed":"42","censored":false}]}""",
                        HttpStatusCode.OK,
                        jsonHeaders(),
                    )
                else -> respond("""{"message":"unexpected"}""", HttpStatusCode.BadRequest, jsonHeaders())
            }
        }

        val mode = UpscaleModeConfig.Img2Img(
            models = listOf("EpicRealism"),
            prompt = "crisp photograph",
            negativePrompt = "blurry",
            denoisingStrength = 0.25f,
            steps = 18,
            cfgScale = 6.5f,
            sharedSeed = "42",
        )
        val client = createClient(engine)

        val tooBig = client.submitImg2Img("key", "AAAA", 4160, 512, mode, "42", false, true)
        assertIs<FrankenTileError.InvalidDimensions>(
            assertIs<HordeCallException>(tooBig.exceptionOrNull()).error,
        )
        val notMultiple = client.submitImg2Img("key", "AAAA", 500, 512, mode, "42", false, true)
        assertIs<FrankenTileError.InvalidDimensions>(
            assertIs<HordeCallException>(notMultiple.exceptionOrNull()).error,
        )

        val estimate = client.estimateI2iCost("key", 768, 576, mode).getOrThrow()
        assertEquals(6.5, estimate.kudos)
        assertEquals("EpicRealism", estimate.resolvedModel)
        val dryRunBody = testJson.parseToJsonElement(bodies[0]).jsonObject
        assertEquals("crisp photograph ### blurry", dryRunBody["prompt"]!!.jsonPrimitive.content)
        assertTrue(dryRunBody["dry_run"]!!.jsonPrimitive.boolean)
        assertEquals("768", dryRunBody["params"]!!.jsonObject["width"]!!.jsonPrimitive.content)
        assertEquals("576", dryRunBody["params"]!!.jsonObject["height"]!!.jsonPrimitive.content)
        assertNull(dryRunBody["source_image"])

        val taskId = client.submitImg2Img("key", "data:image/webp;base64,UklGRg==", 2560, 1536, mode, "42", false, true).getOrThrow()
        assertEquals(HordeTaskId("gen-1"), taskId)
        val submitBody = testJson.parseToJsonElement(bodies[1]).jsonObject
        assertEquals("UklGRg==", submitBody["source_image"]!!.jsonPrimitive.content)
        assertEquals("img2img", submitBody["source_processing"]!!.jsonPrimitive.content)
        assertEquals("2560", submitBody["params"]!!.jsonObject["width"]!!.jsonPrimitive.content)
        assertEquals("1536", submitBody["params"]!!.jsonObject["height"]!!.jsonPrimitive.content)
        assertTrue(submitBody["r2"]!!.jsonPrimitive.boolean)

        assertTrue(client.checkGeneration(taskId).getOrThrow().done)
        val results = client.getGenerationStatus(taskId).getOrThrow()
        assertEquals(1, results.size)
        assertEquals("w1", results[0].workerName)
        assertEquals("42", results[0].seed)
        assertContentEquals(imageBytes, client.downloadBytes(results[0].imageUrlOrBase64).getOrThrow())
    }

    @Test
    fun rateLimitPacerHonorsEpochResetAndRetryAfterWhenExhaustedOr429AndCachesModels() = runTest {
        val clock = FakeClock(currentEpochMillis = 1_000_000L)
        val delays = mutableListOf<Long>()
        var modelFetches = 0
        var lastXFields: String? = null

        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v2/find_user" -> {
                    lastXFields = request.headers["X-Fields"]
                    respond(
                        content = """{"kudos":120.5,"concurrency":4,"active_generations":{"image":["a"],"alchemy":["b"]}}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders(
                            mapOf(
                                "X-RateLimit-Limit" to "10",
                                "X-RateLimit-Remaining" to "9",
                                HttpHeaders.RetryAfter to "60",
                            ),
                        ),
                    )
                }
                "/api/v2/status/models" -> {
                    modelFetches++
                    respond(
                        content = """[{"name":"ModelB","count":2},{"name":"ModelA","count":10}]""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders(
                            mapOf(
                                "X-RateLimit-Limit" to "10",
                                "X-RateLimit-Remaining" to "0",
                                "X-RateLimit-Reset" to "1010", // 1_010_000 ms epoch
                            ),
                        ),
                    )
                }
                else -> respond("""{"message":"unexpected"}""", HttpStatusCode.BadRequest, jsonHeaders())
            }
        }

        val client = createClient(engine, clock = clock, recordedDelays = delays, modelCacheTtlMs = 60_000L)
        val quota = client.findUser("key", fieldsOnly = "kudos,concurrency,active_generations").getOrThrow()
        assertEquals("kudos,concurrency,active_generations", lastXFields)
        assertEquals(120.5, quota.kudos)
        assertEquals(4, quota.concurrency)
        assertEquals(listOf("a"), quota.activeGenerations.image)
        assertEquals(60L, client.rateLimitState.value.retryAfterSeconds)

        // HTTP 200 with remaining=9 must NOT stall for Flask-Limiter's 60s window-reset Retry-After header.
        val models = client.fetchImageModels().getOrThrow()
        assertEquals(emptyList(), delays)
        assertEquals(listOf("ModelA", "ModelB"), models.map { it.name })
        assertEquals(1, modelFetches)

        // Second fetch within TTL serves cache without hitting network or pacer.
        assertEquals(models, client.fetchImageModels().getOrThrow())
        assertEquals(1, modelFetches)
        assertEquals(emptyList(), delays)

        // Force refresh after remaining=0 MUST wait until X-RateLimit-Reset epoch (1_010_000 - 1_000_000 = 10_000ms).
        client.fetchImageModels(forceRefresh = true).getOrThrow()
        assertEquals(2, modelFetches)
        assertEquals(listOf(10_000L), delays)
    }

    private data class ErrorMappingCase(
        val status: HttpStatusCode,
        val body: String,
        val expectedError: FrankenTileError,
        val headers: Map<String, String> = emptyMap(),
    )

    @Test
    fun httpAndRcErrorsMapToTypedFrankenTileErrors() = runTest {
        val cases = listOf(
            ErrorMappingCase(HttpStatusCode.Unauthorized, """{"message":"bad"}""", FrankenTileError.InvalidApiKey),
            ErrorMappingCase(HttpStatusCode.PaymentRequired, """{"message":"no kudos"}""", FrankenTileError.InsufficientKudos),
            ErrorMappingCase(HttpStatusCode.NotFound, """{"message":"gone"}""", FrankenTileError.Network("HTTP 404: gone")),
            ErrorMappingCase(
                status = HttpStatusCode.TooManyRequests,
                body = """{"message":"slow down"}""",
                expectedError = FrankenTileError.RateLimited(7_000L),
                headers = mapOf(HttpHeaders.RetryAfter to "7"),
            ),
            ErrorMappingCase(HttpStatusCode.BadRequest, """{"rc":"KudosUpfront","message":"need kudos"}""", FrankenTileError.InsufficientKudos),
            ErrorMappingCase(HttpStatusCode.BadRequest, """{"rc":"NoActiveWorkers","message":"none"}""", FrankenTileError.NoActiveWorkers("caption")),
            ErrorMappingCase(
                status = HttpStatusCode.BadRequest,
                body = """{"rc":"TooManyPrompts","message":"queue full"}""",
                expectedError = FrankenTileError.RateLimited(3_000L),
                headers = mapOf(HttpHeaders.RetryAfter to "3"),
            ),
            ErrorMappingCase(
                status = HttpStatusCode.NotFound,
                body = """{"message":"User with api_key 'bad' not found.","rc":"UserNotFound"}""",
                expectedError = FrankenTileError.InvalidApiKey,
            ),
            ErrorMappingCase(
                status = HttpStatusCode.BadRequest,
                body = """{"errors":{"prompt":"'' should be non-empty"},"message":"Input payload validation failed"}""",
                expectedError = FrankenTileError.BadRequest(
                    message = "Input payload validation failed",
                    fieldErrors = mapOf("prompt" to "'' should be non-empty"),
                ),
            ),
        )

        for (case in cases) {
            val engine = MockEngine { respond(case.body, case.status, jsonHeaders(case.headers)) }
            val client = createClient(engine)
            val err = assertIs<HordeCallException>(
                client.submitAutoCaption("key", "Zm9v", false, true).exceptionOrNull(),
            ).error
            assertEquals(case.expectedError, err)
        }

        val badKeyEngine = MockEngine {
            respond(
                content = """{"message":"User with api_key 'bad-key' not found.","rc":"UserNotFound"}""",
                status = HttpStatusCode.NotFound,
                headers = jsonHeaders(),
            )
        }
        val badKeyErr = assertIs<HordeCallException>(
            createClient(badKeyEngine).findUser("bad-key").exceptionOrNull(),
        ).error
        assertEquals(FrankenTileError.InvalidApiKey, badKeyErr)

        val expiredEngine = MockEngine {
            respond(
                content = """{"message":"Task not found"}""",
                status = HttpStatusCode.NotFound,
                headers = jsonHeaders(),
            )
        }
        val expiredClient = createClient(expiredEngine)
        assertEquals(
            FrankenTileError.TaskExpired,
            assertIs<HordeCallException>(expiredClient.getInterrogationStatus(HordeTaskId("missing")).exceptionOrNull()).error,
        )
        assertEquals(
            FrankenTileError.TaskExpired,
            assertIs<HordeCallException>(expiredClient.checkGeneration(HordeTaskId("missing")).exceptionOrNull()).error,
        )

        val badReq = FrankenTileError.BadRequest(
            message = "Input payload validation failed",
            fieldErrors = mapOf("prompt" to "'' should be non-empty"),
        )
        assertEquals(
            "Bad request: Input payload validation failed (prompt: '' should be non-empty)",
            badReq.toReadableMessage(),
        )
    }

    @Test
    fun autoCaptionExtractsTextAndIgnoresUnexpectedNestedResultObject() = runTest {
        var call = 0
        val engine = MockEngine { request ->
            when {
                request.method == HttpMethod.Post -> {
                    val body = testJson.parseToJsonElement(readBody(request)).jsonObject
                    assertEquals("caption", body["forms"]!!.jsonArray[0].jsonObject["name"]!!.jsonPrimitive.content)
                    respond("""{"id":"cap-1"}""", HttpStatusCode.Accepted, jsonHeaders())
                }
                else -> {
                    call++
                    val payload = if (call == 1) {
                        """{"state":"done","forms":[{"form":"caption","state":"done","result":{"caption":"a sunlit forest"}}]}"""
                    } else {
                        """{"state":"done","forms":[{"form":"caption","state":"done","result":{"caption":{"nested":"unexpected"}}}]}"""
                    }
                    respond(payload, HttpStatusCode.OK, jsonHeaders())
                }
            }
        }
        val client = createClient(engine)
        val id = client.submitAutoCaption("key", "Zm9v", false, true).getOrThrow()
        assertEquals("a sunlit forest", client.getInterrogationStatus(id).getOrThrow().caption)
        assertNull(client.getInterrogationStatus(id).getOrThrow().caption)
    }

    @Test
    fun fetchImageModelsMergesModelReferenceRestrictionsAndFiltersNonImg2ImgModels() = runTest {
        val engine = MockEngine { request ->
            when {
                request.url.encodedPath == "/api/v2/status/models" -> respond(
                    content = """
                        [
                          {"name":"Juggernaut XL","count":8,"queued":0.0,"eta":0},
                          {"name":"DreamShaper XL","count":4,"queued":0.0,"eta":0},
                          {"name":"Flux.1-Schnell fp8 (Compact)","count":3,"queued":0.0,"eta":0},
                          {"name":"Deliberate Inpainting","count":5,"queued":0.0,"eta":0},
                          {"name":"Qwen-Image_fp8","count":2,"queued":0.0,"eta":0},
                          {"name":"Z-Image-Turbo","count":3,"queued":0.0,"eta":0},
                          {"name":"Anima-Turbo-v1.1","count":2,"queued":0.0,"eta":0},
                          {"name":"Unknown Inpainting","count":1,"queued":0.0,"eta":0}
                        ]
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders(),
                )
                request.url.encodedPath == "/model_references/v2/image_generation" -> respond(
                    content = """
                        {
                          "Juggernaut XL": {"name":"Juggernaut XL","baseline":"stable_diffusion_xl","nsfw":false},
                          "DreamShaper XL": {
                            "name":"DreamShaper XL",
                            "baseline":"stable_diffusion_xl",
                            "nsfw":false,
                            "requirements":{"min_steps":3,"max_steps":6,"cfg_scale":2,"samplers":["k_dpmpp_sde"],"schedulers":["karras"]}
                          },
                          "Flux.1-Schnell fp8 (Compact)": {
                            "name":"Flux.1-Schnell fp8 (Compact)",
                            "baseline":"flux_1",
                            "nsfw":false,
                            "requirements":{"min_steps":3,"max_steps":8,"min_cfg_scale":1,"max_cfg_scale":4,"clip_skip":1,"samplers":["k_euler"]}
                          },
                          "Deliberate Inpainting": {"name":"Deliberate Inpainting","baseline":"stable_diffusion_1","inpainting":true,"nsfw":false},
                          "Qwen-Image_fp8": {"name":"Qwen-Image_fp8","baseline":"qwen_image","nsfw":false,"requirements":{"min_steps":20,"max_steps":40}},
                          "Z-Image-Turbo": {"name":"Z-Image-Turbo","baseline":"z_image_turbo","nsfw":false}
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders(),
                )
                request.url.encodedPath == "/model_references/v2/image_generation/pending" -> respond(
                    content = """
                        {
                          "Anima-Turbo-v1.1": {"name":"Anima-Turbo-v1.1","baseline":"anima","nsfw":false,"requirements":{"min_steps":8,"max_steps":12}}
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders(),
                )
                request.url.encodedPath == "/model_references/v2/image_generation/baselines/" -> respond(
                    content = """
                        {
                          "items": [
                            {"name":"stable_diffusion_xl","native_resolution":1024},
                            {"name":"flux_1","native_resolution":1024},
                            {"name":"stable_diffusion_1","native_resolution":512}
                          ]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders(),
                )
                else -> respond("""{"message":"unexpected"}""", HttpStatusCode.NotFound, jsonHeaders())
            }
        }

        val client = createClient(engine)
        val allModels = client.fetchImageModels().getOrThrow()
        assertEquals(8, allModels.size)

        val i2iOnly = HordeModelCompatibility.filterImg2ImgSupported(allModels)
        assertEquals(
            listOf("Juggernaut XL", "DreamShaper XL", "Flux.1-Schnell fp8 (Compact)"),
            i2iOnly.map { it.name },
        )

        val dreamshaper = i2iOnly.first { it.name == "DreamShaper XL" }
        assertEquals("stable_diffusion_xl", dreamshaper.baseline)
        assertEquals(1024, dreamshaper.nativeResolution)
        assertEquals(3, dreamshaper.requirements?.minSteps)
        assertEquals(6, dreamshaper.requirements?.maxSteps)
        assertEquals(2f, dreamshaper.requirements?.cfgScale)
        assertEquals(listOf("k_dpmpp_sde"), dreamshaper.requirements?.samplers)

        val mode = UpscaleModeConfig.Img2Img(models = listOf("DreamShaper XL"), steps = 20, cfgScale = 7.0f)
        val issues = HordeModelCompatibility.checkCompatibilityIssues(mode, dreamshaper)
        assertEquals(2, issues.size)
        val clamped = HordeModelCompatibility.clampToModelRequirements(mode, dreamshaper)
        assertEquals(6, clamped.steps)
        assertEquals(2.0f, clamped.cfgScale)
        assertTrue(HordeModelCompatibility.checkCompatibilityIssues(clamped, dreamshaper).isEmpty())

        val deliberateInpaint = allModels.first { it.name == "Deliberate Inpainting" }
        assertTrue(deliberateInpaint.inpaintingOnly)
        assertEquals(false, deliberateInpaint.supportsImg2Img)

        val unknownInpaint = allModels.first { it.name == "Unknown Inpainting" }
        assertTrue(unknownInpaint.inpaintingOnly)
        assertEquals(false, unknownInpaint.supportsImg2Img)
    }

    @Test
    fun fetchImageModelsIncludesZeroWorkerReferenceModelsSortedAfterActiveOnes() = runTest {
        val engine = MockEngine { request ->
            when {
                request.url.encodedPath == "/api/v2/status/models" -> respond(
                    content = """[{"name":"Active Model","count":5,"queued":1.0,"eta":12}]""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders(),
                )
                request.url.encodedPath == "/model_references/v2/image_generation" -> respond(
                    content = """
                        {
                          "Active Model": {"name":"Active Model","baseline":"stable_diffusion_xl","nsfw":false},
                          "Offline Canonical Model": {"name":"Offline Canonical Model","baseline":"stable_diffusion_1","nsfw":false},
                          "Offline Inpaint Only": {"name":"Offline Inpaint Only","baseline":"stable_diffusion_1","inpainting":true,"nsfw":false}
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders(),
                )
                request.url.encodedPath == "/model_references/v2/image_generation/pending" -> respond(
                    content = """
                        {
                          "Offline Pending Model": {"name":"Offline Pending Model","baseline":"flux_1","nsfw":false}
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders(),
                )
                request.url.encodedPath == "/model_references/v2/image_generation/baselines/" -> respond(
                    content = """{"items":[{"name":"stable_diffusion_1","native_resolution":512}]}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders(),
                )
                else -> respond("""{"message":"unexpected"}""", HttpStatusCode.NotFound, jsonHeaders())
            }
        }

        val client = createClient(engine)
        val allModels = client.fetchImageModels().getOrThrow()
        assertEquals(
            listOf("Active Model", "Offline Canonical Model", "Offline Inpaint Only", "Offline Pending Model"),
            allModels.map { it.name },
        )

        val offlineCanonical = allModels.first { it.name == "Offline Canonical Model" }
        assertEquals(0, offlineCanonical.workerCount)
        assertEquals(0f, offlineCanonical.queued)
        assertEquals(0, offlineCanonical.etaSeconds)
        assertEquals(512, offlineCanonical.nativeResolution)

        val i2iOnly = HordeModelCompatibility.filterImg2ImgSupported(allModels)
        assertEquals(
            listOf("Active Model", "Offline Canonical Model", "Offline Pending Model"),
            i2iOnly.map { it.name },
        )
    }

    @Test
    fun composePrompt_formatsPromptAndNegativePromptCorrectlyIncludingBlankCases() = runTest {
        val recordedBodies = mutableListOf<String>()
        val engine = MockEngine { request ->
            recordedBodies += readBody(request)
            if (request.method == HttpMethod.Post && request.url.encodedPath.endsWith("/generate/async")) {
                respond("""{"id":"gen-blank"}""", HttpStatusCode.Accepted, jsonHeaders())
            } else {
                respond("""{"message":"unexpected"}""", HttpStatusCode.BadRequest, jsonHeaders())
            }
        }
        val client = createClient(engine)

        // Direct unit check on composePrompt contract
        assertEquals("###", client.composePrompt("", ""))
        assertEquals("###", client.composePrompt("   ", "  \n  "))
        assertEquals("### ugly, blurry", client.composePrompt("", "ugly, blurry"))
        assertEquals("### ugly, blurry", client.composePrompt("   ", "  ugly, blurry  "))
        assertEquals("sharp photo", client.composePrompt("sharp photo", ""))
        assertEquals("sharp photo", client.composePrompt("  sharp photo  ", "   "))
        assertEquals("sharp photo ### ugly, blurry", client.composePrompt("sharp photo", "ugly, blurry"))
        assertEquals("sharp photo ### ugly, blurry", client.composePrompt("  sharp photo  ", "  ugly, blurry  "))

        // End-to-end submit with blank prompt & negative prompt submits "###"
        val blankMode = UpscaleModeConfig.Img2Img(prompt = "", negativePrompt = "")
        val id = client.submitImg2Img("key", "UklGRg==", 512, 512, blankMode, "1", false, true).getOrThrow()
        assertEquals(HordeTaskId("gen-blank"), id)
        val bodyJson = testJson.parseToJsonElement(recordedBodies[0]).jsonObject
        assertEquals("###", bodyJson["prompt"]!!.jsonPrimitive.content)

        // End-to-end submit with blank prompt & non-empty negative prompt submits "### <neg>"
        val negOnlyMode = UpscaleModeConfig.Img2Img(prompt = "  ", negativePrompt = "blurry, artifacts")
        client.submitImg2Img("key", "UklGRg==", 512, 512, negOnlyMode, "1", false, true).getOrThrow()
        val negBodyJson = testJson.parseToJsonElement(recordedBodies[1]).jsonObject
        assertEquals("### blurry, artifacts", negBodyJson["prompt"]!!.jsonPrimitive.content)
    }

    @Test
    fun rateLimitPacerRecordHeadersPreservesMonotonicDeadlineAndMergesFields() = runTest {
        val clock = FakeClock(currentEpochMillis = 500_000L)
        val delays = mutableListOf<Long>()
        val pacer = DefaultRateLimitPacer(
            nowEpochMillis = clock::nowEpochMillis,
            delayFn = { ms ->
                delays += ms
                clock.advanceByMillis(ms)
            },
        )

        pacer.recordHeaders(limit = 20, remaining = 0, resetEpochSeconds = 520L, retryAfterSeconds = 10L)
        pacer.recordHeaders(limit = null, remaining = null, resetEpochSeconds = null, retryAfterSeconds = 1L)
        assertEquals(20, pacer.state.value.limit)
        assertEquals(0, pacer.state.value.remaining)
        assertEquals(520L, pacer.state.value.resetEpochSeconds)
        assertEquals(1L, pacer.state.value.retryAfterSeconds)

        pacer.awaitPermit(minIntervalMs = 0L, maxIntervalMs = 5_000L)
        assertEquals(listOf(20_000L), delays)
    }

    @Test
    fun submitImg2ImgSerializesAllThreeNsfwAndCensorNsfwStatesAccurately() = runTest {
        val recordedBodies = mutableListOf<String>()
        val engine = MockEngine { request ->
            recordedBodies += readBody(request)
            respond("""{"id":"gen-nsfw"}""", HttpStatusCode.Accepted, jsonHeaders())
        }
        val client = createClient(engine)

        val modes = listOf(
            UpscaleModeConfig.Img2Img(), // nsfw=false, censorNsfw=true
            UpscaleModeConfig.Img2Img().withNsfw(true), // nsfw=true, censorNsfw=false
            UpscaleModeConfig.Img2Img().withCensorNsfw(false), // nsfw=false, censorNsfw=false
        )
        modes.forEach { mode ->
            client.submitImg2Img("key", "UklGRg==", 512, 512, mode, "1", false, true).getOrThrow()
        }

        val payload0 = testJson.parseToJsonElement(recordedBodies[0]).jsonObject
        assertEquals(false, payload0["nsfw"]!!.jsonPrimitive.boolean)
        assertEquals(true, payload0["censor_nsfw"]!!.jsonPrimitive.boolean)

        val payload1 = testJson.parseToJsonElement(recordedBodies[1]).jsonObject
        assertEquals(true, payload1["nsfw"]!!.jsonPrimitive.boolean)
        assertEquals(false, payload1["censor_nsfw"]!!.jsonPrimitive.boolean)

        val payload2 = testJson.parseToJsonElement(recordedBodies[2]).jsonObject
        assertEquals(false, payload2["nsfw"]!!.jsonPrimitive.boolean)
        assertEquals(false, payload2["censor_nsfw"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun hiresFixAndInlineUpscalerSerializeAcrossDryRunAndSubmitImg2Img() = runTest {
        val recordedBodies = mutableListOf<String>()
        val engine = MockEngine { request ->
            val body = readBody(request)
            recordedBodies += body
            if (body.contains("\"dry_run\":true")) {
                respond(
                    """{"kudos":16.0,"resolved":{"models":["stable_diffusion"],"params":{"width":512,"height":512}}}""",
                    HttpStatusCode.OK,
                    jsonHeaders(),
                )
            } else {
                respond("""{"id":"gen-hires"}""", HttpStatusCode.Accepted, jsonHeaders())
            }
        }
        val client = createClient(engine)

        val enabledMode = UpscaleModeConfig.Img2Img(
            hiresFix = true,
            hiresFixDenoisingStrength = 0.4f,
            inlineUpscaler = AlchemistUpscaler.REAL_ESRGAN_X4_PLUS,
            inlinePostProcessing = listOf("GFPGAN"),
        )
        val estimate = client.estimateI2iCost("key", 512, 512, enabledMode).getOrThrow()
        assertEquals(16.0, estimate.kudos)

        client.submitImg2Img("key", "UklGRg==", 512, 512, enabledMode, "42", false, true).getOrThrow()

        val disabledWithStaleStrength = enabledMode.copy(hiresFix = false)
        client.submitImg2Img("key", "UklGRg==", 512, 512, disabledWithStaleStrength, "42", false, true).getOrThrow()

        val dryRunParams = testJson.parseToJsonElement(recordedBodies[0]).jsonObject["params"]!!.jsonObject
        assertTrue(dryRunParams["hires_fix"]!!.jsonPrimitive.boolean)
        assertEquals("0.4", dryRunParams["hires_fix_denoising_strength"]!!.jsonPrimitive.content)
        assertEquals(
            listOf("RealESRGAN_x4plus", "GFPGAN"),
            dryRunParams["post_processing"]!!.jsonArray.map { it.jsonPrimitive.content },
        )

        val submitParams = testJson.parseToJsonElement(recordedBodies[1]).jsonObject["params"]!!.jsonObject
        assertTrue(submitParams["hires_fix"]!!.jsonPrimitive.boolean)
        assertEquals("0.4", submitParams["hires_fix_denoising_strength"]!!.jsonPrimitive.content)
        assertEquals(
            listOf("RealESRGAN_x4plus", "GFPGAN"),
            submitParams["post_processing"]!!.jsonArray.map { it.jsonPrimitive.content },
        )

        val disabledParams = testJson.parseToJsonElement(recordedBodies[2]).jsonObject["params"]!!.jsonObject
        assertEquals(false, disabledParams["hires_fix"]!!.jsonPrimitive.boolean)
        assertNull(disabledParams["hires_fix_denoising_strength"])
    }

    @Test
    fun downloadBytesRejectsDisallowedRedirectsAndStopsLoops() = runTest {
        val seenHosts = mutableListOf<String>()
        val expectedBytes = byteArrayOf(1, 2, 3, 4)

        val engine = MockEngine { request ->
            seenHosts += request.url.host
            assertNull(request.headers["apikey"], "apikey must never be sent on CDN downloads or redirects")
            when (request.url.encodedPath) {
                "/to-http" -> respond(
                    content = "",
                    status = HttpStatusCode.Found,
                    headers = headersOf(HttpHeaders.Location, "http://evil.example/payload.webp"),
                )
                "/to-ftp" -> respond(
                    content = "",
                    status = HttpStatusCode.MovedPermanently,
                    headers = headersOf(HttpHeaders.Location, "ftp://evil.example/payload.webp"),
                )
                "/to-creds" -> respond(
                    content = "",
                    status = HttpStatusCode.TemporaryRedirect,
                    headers = headersOf(HttpHeaders.Location, "https://user:pass@evil.example/payload.webp"),
                )
                "/to-proto-rel-creds" -> respond(
                    content = "",
                    status = HttpStatusCode.Found,
                    headers = headersOf(HttpHeaders.Location, "//user:pass@evil.example/payload.webp"),
                )
                "/to-javascript" -> respond(
                    content = "",
                    status = HttpStatusCode.Found,
                    headers = headersOf(HttpHeaders.Location, "javascript:alert(1)"),
                )
                "/to-https-relative" -> respond(
                    content = "",
                    status = HttpStatusCode.Found,
                    headers = headersOf(HttpHeaders.Location, "/final.webp"),
                )
                "/final.webp" -> respond(
                    content = expectedBytes,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "image/webp"),
                )
                "/loop" -> respond(
                    content = "",
                    status = HttpStatusCode.Found,
                    headers = headersOf(HttpHeaders.Location, "https://r2.example.com/loop"),
                )
                else -> respond("missing", HttpStatusCode.NotFound)
            }
        }
        val client = createClient(engine)

        val rejectedPaths = listOf("/to-http", "/to-ftp", "/to-creds", "/to-proto-rel-creds", "/to-javascript")
        for (path in rejectedPaths) {
            val res = client.downloadBytes("https://r2.example.com$path")
            val err = assertIs<HordeCallException>(res.exceptionOrNull()).error
            assertIs<FrankenTileError.InvalidEndpointUrl>(err, "Expected InvalidEndpointUrl for $path")
        }
        assertTrue("evil.example" !in seenHosts, "Disallowed redirect host must never be fetched")

        val ok = client.downloadBytes("https://r2.example.com/to-https-relative").getOrThrow()
        assertContentEquals(expectedBytes, ok)

        seenHosts.clear()
        val loopRes = client.downloadBytes("https://r2.example.com/loop")
        val loopErr = assertIs<HordeCallException>(loopRes.exceptionOrNull()).error
        assertIs<FrankenTileError.Network>(loopErr)
        assertEquals(6, seenHosts.size, "Expected initial request plus 5 redirect hops")
    }

    @Test
    fun malformedJsonResponseMapsToNetworkError() = runTest {
        val engine = MockEngine {
            respond(
                content = "{not-valid-json",
                status = HttpStatusCode.OK,
                headers = jsonHeaders(),
            )
        }
        val client = createClient(engine)
        val err = assertIs<HordeCallException>(client.findUser("key").exceptionOrNull()).error
        val net = assertIs<FrankenTileError.Network>(err)
        assertTrue(net.message.startsWith("Failed to parse server response:"))
    }

    @Test
    fun fetchWorkerMaxI2iDimensionFiltersActiveWorkersAndFloorsToMultipleOf64() = runTest {
        var workerFetches = 0
        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/api/v2/workers" && request.url.parameters["type"] == "image") {
                workerFetches++
                respond(
                    content = """
                        [
                          {"models":["DreamShaper XL"],"max_pixels":4194304,"trusted":true,"online":false,"maintenance_mode":false,"img2img":true},
                          {"models":["DreamShaper XL"],"max_pixels":4194304,"trusted":true,"online":true,"maintenance_mode":true,"img2img":true},
                          {"models":["DreamShaper XL"],"max_pixels":4194304,"trusted":true,"online":true,"maintenance_mode":false,"img2img":false},
                          {"models":["OtherModel"],"max_pixels":4194304,"trusted":true,"online":true,"maintenance_mode":false,"img2img":true},
                          {"models":["DreamShaper XL"],"max_pixels":1048576,"trusted":false,"online":true,"maintenance_mode":false,"img2img":true},
                          {"models":["DreamShaper XL"],"max_pixels":300000,"trusted":true,"online":true,"maintenance_mode":false,"img2img":true}
                        ]
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders(),
                )
            } else {
                respond("""{"message":"unexpected"}""", HttpStatusCode.NotFound, jsonHeaders())
            }
        }
        val client = createClient(engine)

        assertEquals(1024, client.fetchWorkerMaxI2iDimension("DreamShaper XL", trustedWorkers = false).getOrThrow())
        assertEquals(512, client.fetchWorkerMaxI2iDimension("DreamShaper XL", trustedWorkers = true).getOrThrow())
        assertNull(client.fetchWorkerMaxI2iDimension("NonExistentModel", trustedWorkers = false).getOrThrow())
        assertEquals(1, workerFetches, "Worker cap queries within TTL should reuse cached /workers list")
    }

    @Test
    fun submitAndDryRunSendMultiModelArray() = runTest {
        val bodies = mutableListOf<String>()
        val engine = MockEngine { request ->
            val body = readBody(request)
            bodies.add(body)
            val parsed = testJson.parseToJsonElement(body).jsonObject
            val dryRun = parsed["dry_run"]?.jsonPrimitive?.boolean == true
            if (dryRun) {
                respond(
                    """{"kudos":8.0,"resolved":{"models":["EpicRealism","Deliberate"],"params":{"width":512,"height":512}}}""",
                    HttpStatusCode.OK,
                    jsonHeaders(),
                )
            } else {
                respond("""{"id":"multi-1"}""", HttpStatusCode.Accepted, jsonHeaders())
            }
        }
        val mode = UpscaleModeConfig.Img2Img(
            models = listOf("EpicRealism", "Deliberate", "EpicRealism", " "),
            prompt = "crisp",
        )
        val client = createClient(engine)
        client.estimateI2iCost("key", 512, 512, mode).getOrThrow()
        client.submitImg2Img("key", "AAAA", 512, 512, mode, "1", false, true).getOrThrow()

        val dryRunModels = testJson.parseToJsonElement(bodies[0]).jsonObject["models"]!!
            .jsonArray.map { it.jsonPrimitive.content }
        val submitModels = testJson.parseToJsonElement(bodies[1]).jsonObject["models"]!!
            .jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("EpicRealism", "Deliberate"), dryRunModels)
        assertEquals(listOf("EpicRealism", "Deliberate"), submitModels)
    }

    @Test
    fun lowestCommonRequirementsAggregatesBoundsAndFlagsConflicts() {
        val modelA = HordeModelInfo(
            name = "Model A",
            workerCount = 3,
            requirements = HordeModelRequirements(minSteps = 10, maxSteps = 30, minCfgScale = 4.0f, maxCfgScale = 8.0f),
        )
        val modelB = HordeModelInfo(
            name = "Model B",
            workerCount = 5,
            requirements = HordeModelRequirements(minSteps = 15, maxSteps = 25, minCfgScale = 5.0f, maxCfgScale = 7.0f),
        )
        assertEquals(8, HordeModelCompatibility.aggregateWorkerCount(listOf(modelA, modelB)))
        val common = HordeModelCompatibility.lowestCommonRequirements(listOf(modelA, modelB))!!
        assertEquals(15, common.minSteps)
        assertEquals(25, common.maxSteps)
        assertEquals(5.0f, common.minCfgScale)
        assertEquals(7.0f, common.maxCfgScale)

        val outOfBounds = UpscaleModeConfig.Img2Img(models = listOf("Model A", "Model B"), steps = 40, cfgScale = 10.0f)
        val issues = HordeModelCompatibility.checkCompatibilityIssues(outOfBounds, listOf(modelA, modelB))
        assertEquals(2, issues.size)
        val clamped = HordeModelCompatibility.clampToModelRequirements(outOfBounds, listOf(modelA, modelB))
        assertEquals(25, clamped.steps)
        assertEquals(7.0f, clamped.cfgScale)
        assertTrue(HordeModelCompatibility.checkCompatibilityIssues(clamped, listOf(modelA, modelB)).isEmpty())

        val conflictModel = HordeModelInfo(
            name = "Fast Turbo",
            workerCount = 2,
            requirements = HordeModelRequirements(minSteps = 2, maxSteps = 6),
        )
        val conflictIssues = HordeModelCompatibility.checkCompatibilityIssues(outOfBounds, listOf(modelB, conflictModel))
        assertTrue(conflictIssues.any { it.contains("conflicting step limits") })
    }
}
