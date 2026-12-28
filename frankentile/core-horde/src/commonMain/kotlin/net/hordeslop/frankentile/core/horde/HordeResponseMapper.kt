// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.horde

import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import net.hordeslop.frankentile.core.model.ActiveGenerations
import net.hordeslop.frankentile.core.model.DryRunEstimate
import net.hordeslop.frankentile.core.model.FrankenTileError
import net.hordeslop.frankentile.core.model.HordeTaskId
import net.hordeslop.frankentile.core.model.InterrogationState
import net.hordeslop.frankentile.core.model.UserQuota

internal class HordeResponseMapper(
    private val pacer: RateLimitPacer,
    private val nowEpochMillis: () -> Long,
    internal val json: Json,
    private val log: (String) -> Unit,
) {
    suspend inline fun <reified T> decodeSuccessOrThrow(
        response: HttpResponse,
        contextModel: String?,
        headersAlreadyRecorded: Boolean = false,
        isTaskEndpoint: Boolean = false,
    ): T {
        val bodyText = readSuccessBodyOrThrow(
            response = response,
            contextModel = contextModel,
            headersAlreadyRecorded = headersAlreadyRecorded,
            isTaskEndpoint = isTaskEndpoint,
        )
        return decodeJsonSafely(bodyText)
    }

    suspend fun readSuccessBodyOrThrow(
        response: HttpResponse,
        contextModel: String?,
        headersAlreadyRecorded: Boolean = false,
        isTaskEndpoint: Boolean = false,
    ): String {
        if (!headersAlreadyRecorded) {
            recordRateLimitHeaders(response)
        }
        val bodyText = response.bodyAsText()
        log("HTTP ${response.status.value} ${response.call.request.method.value} ${response.call.request.url.encodedPath}")
        if (!response.status.isSuccess()) {
            throw HordeCallException(mapHttpError(response, bodyText, contextModel, isTaskEndpoint))
        }
        return bodyText
    }

    inline fun <reified T> decodeJsonSafely(bodyText: String): T = try {
        json.decodeFromString<T>(bodyText)
    } catch (e: SerializationException) {
        throw HordeCallException(
            FrankenTileError.Network("Failed to parse server response: ${e.message ?: "invalid JSON"}"),
            e,
        )
    } catch (e: IllegalArgumentException) {
        throw HordeCallException(
            FrankenTileError.Network("Failed to parse server response: ${e.message ?: "invalid JSON"}"),
            e,
        )
    }

    fun recordRateLimitHeaders(response: HttpResponse) {
        val limit = response.headers["X-RateLimit-Limit"]?.toIntOrNull()
        val headerRemaining = response.headers["X-RateLimit-Remaining"]?.toIntOrNull()
        val remaining = if (response.status == HttpStatusCode.TooManyRequests) 0 else headerRemaining
        val resetEpochSeconds = response.headers["X-RateLimit-Reset"]?.toLongOrNull()
        val retryAfterSeconds = response.headers[HttpHeaders.RetryAfter]?.toLongOrNull()
        if (limit != null || remaining != null || resetEpochSeconds != null || retryAfterSeconds != null) {
            pacer.recordHeaders(
                limit = limit,
                remaining = remaining,
                resetEpochSeconds = resetEpochSeconds,
                retryAfterSeconds = retryAfterSeconds,
            )
        }
    }

    fun mapHttpError(
        response: HttpResponse,
        bodyText: String,
        contextModel: String?,
        isTaskEndpoint: Boolean,
    ): FrankenTileError {
        val errorBody = try {
            if (bodyText.isNotBlank()) json.decodeFromString<HordeErrorBodyDto>(bodyText) else null
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        val rc = errorBody?.rc
        val fallbackBody = bodyText.trim().take(240).takeIf { it.isNotEmpty() }
        val message = errorBody?.message?.takeIf { it.isNotBlank() }
            ?: fallbackBody
            ?: "HTTP ${response.status.value}"
        val fieldErrors = extractFieldErrors(errorBody?.errors)

        if (rc.equals("InvalidAPIKey", ignoreCase = true) || rc.equals("UserNotFound", ignoreCase = true)) {
            return FrankenTileError.InvalidApiKey
        }
        if (rc.equals("KudosUpfront", ignoreCase = true) || rc.equals("InsufficientKudos", ignoreCase = true)) {
            return FrankenTileError.InsufficientKudos
        }
        if (rc.equals("NoActiveWorkers", ignoreCase = true)) {
            return FrankenTileError.NoActiveWorkers(contextModel ?: "unknown")
        }
        if (rc.equals("TooManyPrompts", ignoreCase = true)) {
            return FrankenTileError.RateLimited(computeRetryAfterMs(response))
        }

        return when (response.status.value) {
            400, 422 -> FrankenTileError.BadRequest(message = message, fieldErrors = fieldErrors)
            401, 403 -> FrankenTileError.InvalidApiKey
            402 -> FrankenTileError.InsufficientKudos
            404 -> if (isTaskEndpoint) {
                FrankenTileError.TaskExpired
            } else {
                FrankenTileError.Network("HTTP 404: $message")
            }
            429 -> FrankenTileError.RateLimited(computeRetryAfterMs(response))
            else -> FrankenTileError.Network("HTTP ${response.status.value}: $message")
        }
    }

    private fun extractFieldErrors(errors: JsonObject?): Map<String, String> {
        if (errors == null || errors.isEmpty()) return emptyMap()
        val parsed = linkedMapOf<String, String>()
        for ((field, element) in errors) {
            val detail = formatErrorElement(element)
            if (detail.isNotBlank()) {
                parsed[field] = detail
            }
        }
        return parsed
    }

    private fun formatErrorElement(element: JsonElement): String = when (element) {
        is JsonPrimitive -> element.contentOrNull?.trim().orEmpty()
        is JsonArray -> element.joinToString("; ") { formatErrorElement(it) }.trim()
        is JsonObject -> element.entries.joinToString(", ") { (k, v) -> "$k: ${formatErrorElement(v)}" }.trim()
    }

    private fun computeRetryAfterMs(response: HttpResponse): Long {
        val retryAfterSec = response.headers[HttpHeaders.RetryAfter]?.toLongOrNull()
        if (retryAfterSec != null && retryAfterSec > 0L) {
            return retryAfterSec * 1_000L
        }
        val resetEpochSec = response.headers["X-RateLimit-Reset"]?.toLongOrNull()
        if (resetEpochSec != null) {
            val deltaMs = resetEpochSec * 1_000L - nowEpochMillis()
            if (deltaMs > 0L) return deltaMs
        }
        return DEFAULT_RATE_LIMIT_RETRY_MS
    }

    companion object {
        private const val DEFAULT_RATE_LIMIT_RETRY_MS = 5_000L
    }
}

internal fun FindUserDto.toDomain(): UserQuota = UserQuota(
    username = username,
    kudos = kudos,
    evaluatingKudos = evaluatingKudos,
    concurrency = concurrency,
    sharedKeyIds = sharedKeyIds,
    activeGenerations = ActiveGenerations(
        text = activeGenerations.text,
        image = activeGenerations.image,
        alchemy = activeGenerations.alchemy,
    ),
)

internal fun DryRunResponseDto.toDomain(): DryRunEstimate = DryRunEstimate(
    kudos = kudos,
    resolvedModel = resolved?.models?.firstOrNull(),
    resolvedWidth = resolved?.params?.width,
    resolvedHeight = resolved?.params?.height,
)

internal fun GenerationCheckDto.toDomain(): GenerationCheckResult = GenerationCheckResult(
    done = done,
    faulted = faulted,
    waitTimeSeconds = waitTime,
    queuePosition = queuePosition,
    finished = finished,
    processing = processing,
)

internal fun GenerationStatusDto.toDomain(): List<GenerationImageResult> = generations.map {
    GenerationImageResult(
        imageUrlOrBase64 = it.img,
        workerName = it.worker,
        seed = it.seed,
        censored = it.censored,
    )
}

internal fun InterrogationStatusDto.toDomain(id: HordeTaskId): InterrogationResult {
    val results = linkedMapOf<String, String>()
    var caption: String? = null
    for (formResult in forms) {
        val element = formResult.result ?: continue
        val isCaptionForm = formResult.form.equals("caption", ignoreCase = true)
        when (element) {
            is JsonPrimitive -> {
                val value = element.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
                if (isCaptionForm) {
                    caption = value
                } else {
                    results[formResult.form] = value
                }
            }
            is JsonObject -> {
                if (isCaptionForm) {
                    val cap = (element["caption"] as? JsonPrimitive)?.contentOrNull
                        ?: (element[formResult.form] as? JsonPrimitive)?.contentOrNull
                    if (!cap.isNullOrBlank()) caption = cap
                } else {
                    for ((key, value) in element) {
                        val str = (value as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
                        if (key.equals("caption", ignoreCase = true)) {
                            caption = str
                        } else {
                            val mappedKey = if (key == "url" || key == "img" || key == "image") {
                                formResult.form
                            } else {
                                key
                            }
                            results[mappedKey] = str
                        }
                    }
                }
            }
            else -> Unit
        }
    }
    return InterrogationResult(
        id = id,
        state = parseInterrogationState(state),
        resultImageUrlsOrBase64 = results,
        caption = caption,
    )
}

internal fun parseInterrogationState(raw: String): InterrogationState =
    when (raw.trim().lowercase()) {
        "waiting" -> InterrogationState.WAITING
        "processing" -> InterrogationState.PROCESSING
        "done" -> InterrogationState.DONE
        "cancelled", "canceled" -> InterrogationState.CANCELLED
        "faulted" -> InterrogationState.FAULTED
        "partial" -> InterrogationState.PARTIAL
        else -> InterrogationState.PROCESSING
    }
