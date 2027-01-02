// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.horde

import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.statement.readRawBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlin.math.sqrt
import net.hordeslop.frankentile.core.horde.HordeRequestBuilders.applyHordeHeaders
import net.hordeslop.frankentile.core.horde.HordeRequestBuilders.setJsonBody
import net.hordeslop.frankentile.core.model.AlchemistExtraForm
import net.hordeslop.frankentile.core.model.AlchemistUpscaler
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.DryRunEstimate
import net.hordeslop.frankentile.core.model.FrankenTileError
import net.hordeslop.frankentile.core.model.HordeModelInfo
import net.hordeslop.frankentile.core.model.HordeTaskId
import net.hordeslop.frankentile.core.model.InterrogationState
import net.hordeslop.frankentile.core.model.RateLimitState
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.UserQuota

/**
 * Ktor-based AI Horde v2 client supporting Android, iOS, Desktop (JVM), and Web (Wasm).
 *
 * Uses explicit kotlinx.serialization encoding/decoding via [json] so it works identically
 * regardless of whether ContentNegotiation is installed on the caller's [HttpClient].
 * Never logs API keys or raw base64 payloads, and never attaches API keys to CDN/R2 downloads.
 */
class KtorHordeClient(
    private val httpClient: HttpClient,
    private val baseUrlProvider: () -> String = { AppSettings.DEFAULT_HORDE_BASE_URL },
    private val modelReferenceBaseUrlProvider: () -> String = { AppSettings.DEFAULT_MODEL_REFERENCE_URL },
    private val clientAgent: String = DEFAULT_CLIENT_AGENT,
    private val pacer: RateLimitPacer,
    private val endpointValidator: HordeEndpointValidator = DefaultHordeEndpointValidator(),
    private val nowEpochMillis: () -> Long,
    private val minIntervalMsProvider: () -> Long = { 2_000L },
    private val maxIntervalMsProvider: () -> Long = { 15_000L },
    private val modelCacheTtlMs: Long = 60_000L,
    private val modelReferenceCacheTtlMs: Long = 300_000L,
    private val json: Json = DEFAULT_HORDE_JSON,
    private val log: (String) -> Unit = {},
) : HordeClient {

    private val noRedirectClient: HttpClient = httpClient.config {
        followRedirects = false
    }

    private val responseMapper = HordeResponseMapper(
        pacer = pacer,
        nowEpochMillis = nowEpochMillis,
        json = json,
        log = log,
    )

    private val modelCache = HordeModelReferenceCache(
        httpClient = httpClient,
        modelReferenceBaseUrlProvider = modelReferenceBaseUrlProvider,
        endpointValidator = endpointValidator,
        nowEpochMillis = nowEpochMillis,
        modelCacheTtlMs = modelCacheTtlMs,
        modelReferenceCacheTtlMs = modelReferenceCacheTtlMs,
        json = json,
    )

    override val rateLimitState: StateFlow<RateLimitState> = pacer.state

    private val workersMutex = Mutex()
    private var cachedWorkers: List<WorkerSummaryDto>? = null
    private var cachedWorkersAtMs: Long = Long.MIN_VALUE

    override suspend fun findUser(
        apiKey: String,
        fieldsOnly: String?,
    ): Result<UserQuota> = runApiCall(pace = true) { baseUrl ->
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            throw HordeCallException(FrankenTileError.InvalidApiKey)
        }
        val response = httpClient.get("$baseUrl/find_user") {
            applyHordeHeaders(clientAgent, apiKey = cleanKey)
            if (!fieldsOnly.isNullOrBlank()) {
                header("X-Fields", fieldsOnly.trim())
            }
        }
        responseMapper.decodeSuccessOrThrow<FindUserDto>(response, contextModel = null).toDomain()
    }

    override suspend fun fetchImageModels(forceRefresh: Boolean): Result<List<HordeModelInfo>> =
        modelCache.getOrFetch(forceRefresh = forceRefresh) {
            runApiCall(pace = true) { baseUrl ->
                val response = httpClient.get("$baseUrl/status/models") {
                    applyHordeHeaders(clientAgent, apiKey = null)
                    parameter("type", "image")
                }
                responseMapper.decodeSuccessOrThrow(response, contextModel = null)
            }
        }

    override suspend fun fetchWorkerMaxI2iDimension(
        model: String,
        trustedWorkers: Boolean,
    ): Result<Int?> {
        val workers = getOrFetchWorkers().getOrElse { return Result.failure(it) }
        val cleanModel = model.trim()
        val eligibleMaxPixels = workers
            .asSequence()
            .filter { w ->
                w.online &&
                    !w.maintenanceMode &&
                    w.img2img &&
                    (!trustedWorkers || w.trusted) &&
                    w.maxPixels > 0L &&
                    (cleanModel.isEmpty() || w.models.isEmpty() || cleanModel in w.models)
            }
            .map { it.maxPixels }
            .maxOrNull()
            ?: return Result.success(null)

        val rawSide = sqrt(eligibleMaxPixels.toDouble()).toInt()
        val multiple = AppSettings.I2I_DIMENSION_MULTIPLE
        val snapped = ((rawSide / multiple) * multiple)
            .coerceAtLeast(multiple)
            .coerceAtMost(AppSettings.MAX_I2I_INPUT_DIMENSION)
        return Result.success(snapped)
    }

    override suspend fun fetchWorkerMaxI2iDimension(
        models: List<String>,
        trustedWorkers: Boolean,
    ): Result<Int?> {
        val cleanModels = models.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanModels.isEmpty()) return fetchWorkerMaxI2iDimension("", trustedWorkers)
        if (cleanModels.size == 1) return fetchWorkerMaxI2iDimension(cleanModels.first(), trustedWorkers)
        val caps = mutableListOf<Int>()
        for (model in cleanModels) {
            val result = fetchWorkerMaxI2iDimension(model, trustedWorkers)
            if (result.isFailure) return result
            result.getOrNull()?.let(caps::add)
        }
        return Result.success(caps.minOrNull())
    }

    private suspend fun getOrFetchWorkers(): Result<List<WorkerSummaryDto>> = workersMutex.withLock {
        val now = nowEpochMillis()
        val cached = cachedWorkers
        if (cached != null && (now - cachedWorkersAtMs) < modelCacheTtlMs) {
            return@withLock Result.success(cached)
        }
        runApiCall(pace = true) { baseUrl ->
            val response = httpClient.get("$baseUrl/workers") {
                applyHordeHeaders(clientAgent, apiKey = null)
                parameter("type", "image")
            }
            responseMapper.decodeSuccessOrThrow<List<WorkerSummaryDto>>(response, contextModel = null)
        }.onSuccess { fetched ->
            if (fetched.isNotEmpty()) {
                cachedWorkers = fetched
                cachedWorkersAtMs = nowEpochMillis()
            }
        }
    }

    override suspend fun estimateI2iCost(
        apiKey: String,
        width: Int,
        height: Int,
        mode: UpscaleModeConfig.Img2Img,
    ): Result<DryRunEstimate> = runApiCall(pace = true) { baseUrl ->
        HordeRequestBuilders.validateI2iDimensions(width, height)
        val payload = HordeRequestBuilders.buildI2iRequest(
            width = width,
            height = height,
            mode = mode,
            seed = mode.sharedSeed.takeIf { mode.useSharedSeed && it.isNotBlank() },
            trustedWorkers = false,
            slowWorkers = true,
            dryRun = true,
            normalizedSourceImage = null,
        )
        val response = httpClient.post("$baseUrl/generate/async") {
            applyHordeHeaders(clientAgent, apiKey = apiKey.trim())
            setJsonBody(json, payload)
        }
        val contextModel = mode.effectiveModels().joinToString(", ").ifBlank { "auto" }
        responseMapper.decodeSuccessOrThrow<DryRunResponseDto>(response, contextModel = contextModel).toDomain()
    }

    override suspend fun submitAlchemist(
        apiKey: String,
        rawBase64Image: String,
        upscaler: AlchemistUpscaler,
        extraForms: List<AlchemistExtraForm>,
        trustedWorkers: Boolean,
        slowWorkers: Boolean,
    ): Result<HordeTaskId> {
        // Per verified Haidra-Org/ai-horde contract, Alchemist operation names go directly in forms[i].name.
        val formNames = buildList {
            add(upscaler.apiName)
            extraForms.distinct().forEach { add(it.apiName) }
        }
        return submitInterrogation(
            apiKey = apiKey,
            rawBase64Image = rawBase64Image,
            formNames = formNames,
            contextModel = upscaler.apiName,
            trustedWorkers = trustedWorkers,
            slowWorkers = slowWorkers,
        )
    }

    override suspend fun submitAutoCaption(
        apiKey: String,
        rawBase64Image: String,
        trustedWorkers: Boolean,
        slowWorkers: Boolean,
    ): Result<HordeTaskId> = submitInterrogation(
        apiKey = apiKey,
        rawBase64Image = rawBase64Image,
        formNames = listOf("caption"),
        contextModel = "caption",
        trustedWorkers = trustedWorkers,
        slowWorkers = slowWorkers,
    )

    override suspend fun getInterrogationStatus(id: HordeTaskId): Result<InterrogationResult> =
        runApiCall(pace = true) { baseUrl ->
            val response = httpClient.get("$baseUrl/interrogate/status/${id.value}") {
                applyHordeHeaders(clientAgent, apiKey = null)
            }
            responseMapper.decodeSuccessOrThrow<InterrogationStatusDto>(
                response = response,
                contextModel = null,
                isTaskEndpoint = true,
            ).toDomain(id)
        }

    override suspend fun cancelInterrogation(id: HordeTaskId): Result<InterrogationResult> =
        runApiCall(pace = false) { baseUrl ->
            val response = httpClient.delete("$baseUrl/interrogate/status/${id.value}") {
                applyHordeHeaders(clientAgent, apiKey = null)
            }
            responseMapper.recordRateLimitHeaders(response)
            if (response.status == HttpStatusCode.NotFound || response.status == HttpStatusCode.MethodNotAllowed) {
                return@runApiCall InterrogationResult(id = id, state = InterrogationState.CANCELLED)
            }
            responseMapper.decodeSuccessOrThrow<InterrogationStatusDto>(
                response = response,
                contextModel = null,
                headersAlreadyRecorded = true,
                isTaskEndpoint = true,
            ).toDomain(id)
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
    ): Result<HordeTaskId> = runApiCall(pace = true) { baseUrl ->
        HordeRequestBuilders.validateI2iDimensions(width, height)
        val normalized = normalizeRawBase64(rawBase64Image)
        if (normalized.isEmpty()) {
            throw HordeCallException(FrankenTileError.InvalidDimensions("Source image payload is empty."))
        }
        val payload = HordeRequestBuilders.buildI2iRequest(
            width = width,
            height = height,
            mode = mode,
            seed = seed.takeIf { it.isNotBlank() },
            trustedWorkers = trustedWorkers,
            slowWorkers = slowWorkers,
            dryRun = false,
            normalizedSourceImage = normalized,
        )
        val response = httpClient.post("$baseUrl/generate/async") {
            applyHordeHeaders(clientAgent, apiKey = apiKey.trim())
            setJsonBody(json, payload)
        }
        val contextModel = mode.effectiveModels().joinToString(", ").ifBlank { "auto" }
        val accepted: AsyncAcceptedDto = responseMapper.decodeSuccessOrThrow(response, contextModel = contextModel)
        HordeTaskId(accepted.id)
    }

    override suspend fun checkGeneration(id: HordeTaskId): Result<GenerationCheckResult> =
        runApiCall(pace = true) { baseUrl ->
            val response = httpClient.get("$baseUrl/generate/check/${id.value}") {
                applyHordeHeaders(clientAgent, apiKey = null)
            }
            responseMapper.decodeSuccessOrThrow<GenerationCheckDto>(
                response = response,
                contextModel = null,
                isTaskEndpoint = true,
            ).toDomain()
        }

    override suspend fun getGenerationStatus(id: HordeTaskId): Result<List<GenerationImageResult>> =
        runApiCall(pace = true) { baseUrl ->
            val response = httpClient.get("$baseUrl/generate/status/${id.value}") {
                applyHordeHeaders(clientAgent, apiKey = null)
            }
            responseMapper.decodeSuccessOrThrow<GenerationStatusDto>(
                response = response,
                contextModel = null,
                isTaskEndpoint = true,
            ).toDomain()
        }

    override suspend fun cancelGeneration(id: HordeTaskId): Result<List<GenerationImageResult>> =
        runApiCall(pace = false) { baseUrl ->
            val response = httpClient.delete("$baseUrl/generate/status/${id.value}") {
                applyHordeHeaders(clientAgent, apiKey = null)
            }
            responseMapper.recordRateLimitHeaders(response)
            if (response.status == HttpStatusCode.NotFound || response.status == HttpStatusCode.MethodNotAllowed) {
                return@runApiCall emptyList()
            }
            responseMapper.decodeSuccessOrThrow<GenerationStatusDto>(
                response = response,
                contextModel = null,
                headersAlreadyRecorded = true,
                isTaskEndpoint = true,
            ).toDomain()
        }

    override suspend fun downloadBytes(url: String): Result<ByteArray> {
        try {
            var currentUrl = url.trim()
            var redirectsFollowed = 0
            while (true) {
                // Validate download scheme/host on every hop without rejecting signed R2 query strings, and never send apikey.
                if (!isAllowedSchemeAndHost(currentUrl)) {
                    return Result.failure(
                        HordeCallException(
                            FrankenTileError.InvalidEndpointUrl("Download URL must use https:// (or loopback http://) without embedded credentials."),
                        ),
                    )
                }
                // Deliberately omit apikey and custom headers to avoid leaking credentials or triggering R2 CORS issues.
                val response = noRedirectClient.get(currentUrl)
                if (response.status.value in REDIRECT_STATUS_CODES) {
                    if (redirectsFollowed >= MAX_DOWNLOAD_REDIRECTS) {
                        return Result.failure(
                            HordeCallException(
                                FrankenTileError.Network("Asset download exceeded maximum redirect limit ($MAX_DOWNLOAD_REDIRECTS)."),
                            ),
                        )
                    }
                    val location = response.headers[HttpHeaders.Location]?.trim()
                    if (location.isNullOrEmpty()) {
                        return Result.failure(
                            HordeCallException(
                                FrankenTileError.Network("Asset download received HTTP ${response.status.value} without a Location header."),
                            ),
                        )
                    }
                    val nextUrl = resolveRedirectUrl(currentUrl, location)
                        ?: return Result.failure(
                            HordeCallException(
                                FrankenTileError.InvalidEndpointUrl("Download redirect URL is invalid."),
                            ),
                        )
                    currentUrl = nextUrl
                    redirectsFollowed++
                    continue
                }
                return if (!response.status.isSuccess()) {
                    Result.failure(
                        HordeCallException(
                            FrankenTileError.Network("Asset download failed with HTTP ${response.status.value}."),
                        ),
                    )
                } else {
                    Result.success(response.readRawBytes())
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: HordeCallException) {
            return Result.failure(e)
        } catch (e: Throwable) {
            return Result.failure(HordeCallException(FrankenTileError.Network(e.message ?: "Download failed."), e))
        }
    }

    private suspend fun submitInterrogation(
        apiKey: String,
        rawBase64Image: String,
        formNames: List<String>,
        contextModel: String,
        trustedWorkers: Boolean,
        slowWorkers: Boolean,
    ): Result<HordeTaskId> = runApiCall(pace = true) { baseUrl ->
        val normalized = normalizeRawBase64(rawBase64Image)
        if (normalized.isEmpty()) {
            throw HordeCallException(FrankenTileError.InvalidDimensions("Source image payload is empty."))
        }
        val payload = HordeRequestBuilders.buildInterrogationRequest(
            formNames = formNames,
            normalizedSourceImage = normalized,
            trustedWorkers = trustedWorkers,
            slowWorkers = slowWorkers,
        )
        val response = httpClient.post("$baseUrl/interrogate/async") {
            applyHordeHeaders(clientAgent, apiKey = apiKey.trim())
            setJsonBody(json, payload)
        }
        val accepted: AsyncAcceptedDto = responseMapper.decodeSuccessOrThrow(response, contextModel = contextModel)
        HordeTaskId(accepted.id)
    }

    private suspend fun <T> runApiCall(
        pace: Boolean,
        block: suspend (validatedBaseUrl: String) -> T,
    ): Result<T> = try {
        val validatedBase = endpointValidator.validate(baseUrlProvider()).getOrThrow()
        if (pace) {
            pacer.awaitPermit(
                minIntervalMs = minIntervalMsProvider(),
                maxIntervalMs = maxIntervalMsProvider(),
            )
        }
        Result.success(block(validatedBase))
    } catch (e: CancellationException) {
        throw e
    } catch (e: HordeCallException) {
        Result.failure(e)
    } catch (e: Throwable) {
        Result.failure(HordeCallException(FrankenTileError.Network(e.message ?: "Network request failed."), e))
    }

    internal fun composePrompt(positive: String, negative: String): String =
        HordeRequestBuilders.composePrompt(positive, negative)

    companion object {
        const val DEFAULT_CLIENT_AGENT = AppSettings.DEFAULT_CLIENT_AGENT
        private const val MAX_DOWNLOAD_REDIRECTS = 5
        private val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)

        val DEFAULT_HORDE_JSON: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }
    }
}
