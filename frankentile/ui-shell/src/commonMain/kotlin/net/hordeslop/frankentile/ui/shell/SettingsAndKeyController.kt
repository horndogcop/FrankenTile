// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.shell

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.SaveLocationMode
import net.hordeslop.frankentile.core.model.runSuspendCatching
import net.hordeslop.frankentile.core.orchestrator.DefaultJobOrchestrator
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.core.persistence.TileCheckpoint
import net.hordeslop.frankentile.ui.design.formatBytes
import net.hordeslop.frankentile.ui.design.formatDecimal

internal class SettingsAndKeyController(
    private val container: AppContainer,
    private val scope: CoroutineScope,
    private val state: AppController,
) {
    suspend fun initialize() {
        val loadedKey = runSuspendCatching {
            container.secureKeyStore.readApiKey()
        }.onFailure { err ->
            container.logger.warn("SettingsInit", "Failed to read stored API key: ${err.message}")
        }.getOrNull().orEmpty()
        state.storedApiKey = loadedKey
        state.hasStoredApiKey = loadedKey.isNotBlank()
        refreshCacheBytes()
        if (loadedKey.isNotBlank()) {
            markApiKeyInteracted()
            validateAndSaveApiKey(loadedKey, saveIfValid = false)
        }
    }

    private suspend fun markApiKeyInteracted() {
        runSuspendCatching {
            container.settingsStore.update { current ->
                if (current.hasInteractedWithApiKey) current else current.copy(hasInteractedWithApiKey = true)
            }
        }.onFailure { err ->
            container.logger.warn("SettingsInit", "Failed to persist API key interaction flag: ${err.message}")
        }
    }

    suspend fun refreshCacheBytes() {
        state.cacheBytes = runSuspendCatching {
            container.artifactCache.totalBytes()
        }.onFailure { err ->
            container.logger.warn("Cache", "Failed to calculate artifact cache size: ${err.message}")
        }.getOrDefault(0L)
    }

    suspend fun effectiveApiKey(overrideDraft: String? = null): String {
        val candidate = overrideDraft?.trim()?.takeIf { it.isNotEmpty() }
            ?: container.secureKeyStore.readApiKey()?.trim()?.takeIf { it.isNotEmpty() }
        return candidate ?: AppSettings.ANONYMOUS_API_KEY
    }

    suspend fun validateAndSaveApiKey(rawKey: String, saveIfValid: Boolean = true) {
        if (state.settingsVerifying) return
        state.settingsVerifying = true
        state.settingsError = null
        state.settingsStatus = null
        state.apiKeyError = null
        state.apiKeyStatus = null
        val trimmed = rawKey.trim()
        val lookupKey = trimmed.ifEmpty { AppSettings.ANONYMOUS_API_KEY }
        try {
            if (saveIfValid) {
                markApiKeyInteracted()
            }
            container.hordeClient.findUser(apiKey = lookupKey)
                .onSuccess { quota ->
                    state.settingsQuota = quota
                    state.historyQuota = quota
                    if (saveIfValid) {
                        try {
                            if (trimmed.isEmpty()) {
                                container.secureKeyStore.clearApiKey()
                                state.storedApiKey = ""
                                state.hasStoredApiKey = false
                            } else {
                                container.secureKeyStore.writeApiKey(trimmed)
                                state.storedApiKey = trimmed
                                state.hasStoredApiKey = true
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            val msg = "API key validated, but could not be saved: ${t.message ?: "storage error"}"
                            state.apiKeyStatus = null
                            state.settingsStatus = null
                            state.apiKeyError = msg
                            state.settingsError = msg
                            return@onSuccess
                        }
                    }
                    val name = quota.username?.takeIf { it.isNotBlank() } ?: "Anonymous#0"
                    val summary = "Validated $name (${formatDecimal(quota.kudos, 1)} kudos)."
                    state.apiKeyStatus = summary
                    state.settingsStatus = summary
                }
                .onFailure { err ->
                    state.settingsQuota = null
                    val msg = state.readableError(err)
                    state.apiKeyError = msg
                    state.settingsError = msg
                }
        } finally {
            state.settingsVerifying = false
        }
    }

    fun saveApiKeyWithoutCheck(rawKey: String) {
        scope.launch {
            state.settingsError = null
            state.apiKeyError = null
            markApiKeyInteracted()
            val trimmed = rawKey.trim()
            try {
                if (trimmed.isEmpty()) {
                    container.secureKeyStore.clearApiKey()
                    state.storedApiKey = ""
                    state.hasStoredApiKey = false
                    state.settingsQuota = null
                    val msg = "Cleared API key. Using anonymous access (0000000000)."
                    state.apiKeyStatus = msg
                    state.settingsStatus = msg
                } else {
                    container.secureKeyStore.writeApiKey(trimmed)
                    state.storedApiKey = trimmed
                    state.hasStoredApiKey = true
                    state.settingsQuota = null
                    val msg = "Saved API key locally (not yet validated)."
                    state.apiKeyStatus = msg
                    state.settingsStatus = msg
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val msg = "Could not save API key: ${t.message ?: "storage error"}"
                state.apiKeyStatus = null
                state.settingsStatus = null
                state.apiKeyError = msg
                state.settingsError = msg
            }
        }
    }

    fun useAnonymousKey() {
        scope.launch {
            markApiKeyInteracted()
            container.secureKeyStore.clearApiKey()
            state.storedApiKey = ""
            state.hasStoredApiKey = false
            validateAndSaveApiKey("", saveIfValid = false)
        }
    }

    fun saveBaseUrl(rawUrl: String) {
        scope.launch {
            state.settingsError = null
            container.endpointValidator.validate(rawUrl)
                .onSuccess { validated ->
                    container.settingsStore.update { it.copy(hordeBaseUrl = validated) }
                    state.settingsStatus = "Endpoint saved: $validated"
                }
                .onFailure { err ->
                    state.settingsError = state.readableError(err)
                }
        }
    }

    fun pickCustomSaveDirectory() {
        scope.launch {
            state.settingsError = null
            state.settingsStatus = null
            container.fileBridge.pickExportDirectory()
                .onSuccess { uri ->
                    if (!uri.isNullOrBlank()) {
                        container.settingsStore.update {
                            it.copy(
                                saveLocationMode = SaveLocationMode.SAF_CUSTOM,
                                customSaveUri = uri,
                            )
                        }
                        state.settingsStatus = "Saved custom export folder."
                    }
                }
                .onFailure { err ->
                    state.settingsError = "Could not select folder: ${err.message ?: "Unknown error"}"
                }
        }
    }

    fun clearCustomSaveDirectory() {
        scope.launch {
            state.settingsError = null
            container.settingsStore.update {
                it.copy(
                    customSaveUri = null,
                    saveLocationMode = SaveLocationMode.DOWNLOADS_SUBDIR,
                )
            }
            state.settingsStatus = "Cleared custom folder. Exports reset to Downloads / FrankenTile."
        }
    }

    fun purgeUnusedCache(jobs: List<JobRecord>) {
        scope.launch {
            val referenced = buildSet {
                jobs.forEach { job ->
                    addAll(job.referencedBlobKeys(DefaultJobOrchestrator.jobOutputBlobKey(job.id)))
                }
            }
            val freed = container.artifactCache.purgeUnused(referenced)
            refreshCacheBytes()
            state.settingsStatus = "Purged ${formatBytes(freed)} of unused cached blobs."
        }
    }

    fun clearAllCache(jobs: List<JobRecord>) {
        scope.launch {
            jobs.forEach { job ->
                if (job.status == JobStatus.RUNNING) {
                    container.jobOrchestrator.cancelJob(job.id)
                }
            }
            container.artifactCache.clearAll()
            val now = container.clock.nowEpochMillis()
            jobs.forEach { job ->
                val resetTiles = job.plan.tiles.associate { rect ->
                    rect.id.value to TileCheckpoint(tileId = rect.id)
                }
                container.jobRepository.upsert(
                    job.copy(
                        status = JobStatus.IDLE,
                        thumbnailBlobKey = null,
                        tiles = resetTiles,
                        preUpscaleCacheEntries = emptyMap(),
                        updatedAtEpochMs = now,
                    ),
                )
            }
            state.sourcePreview = null
            state.outputPreview = null
            state.loadedSourceJobId = null
            state.dryRunEstimate = null
            refreshCacheBytes()
            state.settingsStatus = "Cleared all cached blobs and reset job checkpoints."
        }
    }
}
