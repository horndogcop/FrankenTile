// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.horde

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.HordeModelInfo

internal class HordeModelReferenceCache(
    private val httpClient: HttpClient,
    private val modelReferenceBaseUrlProvider: () -> String,
    private val endpointValidator: HordeEndpointValidator,
    private val nowEpochMillis: () -> Long,
    private val modelCacheTtlMs: Long,
    private val modelReferenceCacheTtlMs: Long,
    private val json: Json,
) {
    private data class ModelReferenceSnapshot(
        val records: Map<String, ModelReferenceRecordDto> = emptyMap(),
        val baselineNativeResolutions: Map<String, Int> = emptyMap(),
    )

    private val mutex = Mutex()
    private var cachedModels: List<HordeModelInfo>? = null
    private var cachedModelsAtMs: Long = Long.MIN_VALUE
    private var cachedReference: ModelReferenceSnapshot? = null
    private var cachedReferenceAtMs: Long = Long.MIN_VALUE

    suspend fun getOrFetch(
        forceRefresh: Boolean,
        fetchStatusModels: suspend () -> Result<List<ModelStatusDto>>,
    ): Result<List<HordeModelInfo>> = mutex.withLock {
        val now = nowEpochMillis()
        val cached = cachedModels
        if (!forceRefresh && cached != null && (now - cachedModelsAtMs) < modelCacheTtlMs) {
            return@withLock Result.success(cached)
        }
        val referenceSnapshot = fetchModelReferenceSnapshot(forceRefresh = forceRefresh)
        fetchStatusModels().map { dtos ->
            val merged = mergeModels(dtos, referenceSnapshot)
            cachedModels = merged
            cachedModelsAtMs = nowEpochMillis()
            merged
        }
    }

    private fun mergeModels(
        dtos: List<ModelStatusDto>,
        referenceSnapshot: ModelReferenceSnapshot,
    ): List<HordeModelInfo> {
        val knownNames = HashSet<String>(dtos.size + referenceSnapshot.records.size)
        val merged = buildList(dtos.size + referenceSnapshot.records.size) {
            dtos.forEach { status ->
                knownNames += status.name
                add(
                    toHordeModelInfo(
                        name = status.name,
                        workerCount = status.count,
                        queued = status.queued,
                        etaSeconds = status.eta,
                        ref = referenceSnapshot.records[status.name],
                        referenceSnapshot = referenceSnapshot,
                    ),
                )
            }
            referenceSnapshot.records.forEach { (keyName, ref) ->
                val modelName = ref.name.takeIf { it.isNotBlank() } ?: keyName
                if (knownNames.add(modelName)) {
                    add(
                        toHordeModelInfo(
                            name = modelName,
                            workerCount = 0,
                            queued = 0f,
                            etaSeconds = 0,
                            ref = ref,
                            referenceSnapshot = referenceSnapshot,
                        ),
                    )
                }
            }
        }
        return merged.sortedWith(
            compareByDescending<HordeModelInfo> { it.workerCount }.thenBy { it.name },
        )
    }

    private fun toHordeModelInfo(
        name: String,
        workerCount: Int,
        queued: Float,
        etaSeconds: Int,
        ref: ModelReferenceRecordDto?,
        referenceSnapshot: ModelReferenceSnapshot,
    ): HordeModelInfo {
        val baseline = ref?.baseline
        val inpaintingOnly = HordeModelCompatibility.isInpaintingOnly(
            modelName = name,
            inpaintingFlag = ref?.inpainting,
        )
        val supportsImg2Img = HordeModelCompatibility.isImg2ImgSupported(
            modelName = name,
            baseline = baseline,
            inpaintingFlag = ref?.inpainting,
        )
        val nativeRes = baseline?.let { referenceSnapshot.baselineNativeResolutions[it] }
        return HordeModelInfo(
            name = name,
            workerCount = workerCount,
            queued = queued,
            etaSeconds = etaSeconds,
            baseline = baseline,
            style = ref?.style,
            nsfw = ref?.nsfw == true,
            inpaintingOnly = inpaintingOnly,
            supportsImg2Img = supportsImg2Img,
            nativeResolution = nativeRes,
            requirements = HordeModelCompatibility.parseRequirements(ref?.requirements),
        )
    }

    private suspend fun fetchModelReferenceSnapshot(forceRefresh: Boolean): ModelReferenceSnapshot {
        val now = nowEpochMillis()
        val cached = cachedReference
        if (!forceRefresh && cached != null && (now - cachedReferenceAtMs) < modelReferenceCacheTtlMs) {
            return cached
        }
        val validatedRefBase = endpointValidator.validate(modelReferenceBaseUrlProvider()).getOrNull()
            ?: return cached ?: ModelReferenceSnapshot()

        val fetched = coroutineScope {
            val canonicalDeferred = async {
                fetchOptionalJson<Map<String, ModelReferenceRecordDto>>(
                    url = "$validatedRefBase/model_references/v2/image_generation",
                    apiKeyHeader = null,
                )
            }
            val pendingDeferred = async {
                fetchOptionalJson<Map<String, ModelReferenceRecordDto>>(
                    url = "$validatedRefBase/model_references/v2/image_generation/pending",
                    apiKeyHeader = AppSettings.ANONYMOUS_API_KEY,
                )
            }
            val baselinesDeferred = async {
                fetchOptionalJson<ImageBaselinesResponseDto>(
                    url = "$validatedRefBase/model_references/v2/image_generation/baselines/",
                    apiKeyHeader = null,
                )
            }

            val canonical = canonicalDeferred.await().orEmpty()
            val pending = pendingDeferred.await().orEmpty()
            val baselines = baselinesDeferred.await()?.items.orEmpty()

            if (canonical.isEmpty() && pending.isEmpty() && baselines.isEmpty()) {
                return@coroutineScope null
            }
            val mergedRecords = LinkedHashMap<String, ModelReferenceRecordDto>(canonical.size + pending.size).apply {
                putAll(canonical)
                // Pending (beta) models override/supplement canonical records cleanly, matching AI Horde server semantics.
                putAll(pending)
            }
            val nativeResMap = baselines.mapNotNull { rec ->
                rec.nativeResolution?.let { rec.name to it }
            }.toMap()
            ModelReferenceSnapshot(
                records = mergedRecords,
                baselineNativeResolutions = nativeResMap,
            )
        }

        return if (fetched != null) {
            cachedReference = fetched
            cachedReferenceAtMs = nowEpochMillis()
            fetched
        } else {
            cached ?: ModelReferenceSnapshot()
        }
    }

    private suspend inline fun <reified T> fetchOptionalJson(
        url: String,
        apiKeyHeader: String?,
    ): T? = try {
        val response = httpClient.get(url) {
            header(HttpHeaders.Accept, ContentType.Application.Json.toString())
            if (!apiKeyHeader.isNullOrBlank()) {
                header("apikey", apiKeyHeader)
            }
        }
        if (!response.status.isSuccess()) {
            null
        } else {
            json.decodeFromString<T>(response.bodyAsText())
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        null
    }
}
