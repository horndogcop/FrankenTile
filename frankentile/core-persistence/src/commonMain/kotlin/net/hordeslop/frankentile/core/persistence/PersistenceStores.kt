// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.persistence

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.platform.AtomicTextStore
import net.hordeslop.frankentile.core.platform.BlobStorage

val DEFAULT_PERSISTENCE_JSON: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

/**
 * Shared mutex-guarded, lazily loaded atomic JSON document store with corrupt-file fallback.
 */
internal class AtomicJsonStore<T>(
    private val textStore: AtomicTextStore,
    private val serializer: KSerializer<T>,
    private val json: Json,
    private val fileName: String,
    private val defaultValue: () -> T,
    private val normalize: (T) -> T = { it },
    private val onCorruptData: (Throwable) -> Unit = {},
) {
    private val mutex = Mutex()
    private val state = MutableStateFlow(defaultValue())
    private var loaded = false

    val flow: Flow<T> = flow {
        get()
        emitAll(state)
    }.distinctUntilChanged()

    suspend fun get(): T = mutex.withLock {
        ensureLoadedLocked()
    }

    suspend fun update(transform: (T) -> T) {
        mutex.withLock {
            val current = ensureLoadedLocked()
            val updated = normalize(transform(current))
            textStore.write(fileName, json.encodeToString(serializer, updated))
            state.value = updated
        }
    }

    suspend fun updateIfChanged(transform: (T) -> T) {
        mutex.withLock {
            val current = ensureLoadedLocked()
            val updated = normalize(transform(current))
            if (updated != current) {
                textStore.write(fileName, json.encodeToString(serializer, updated))
                state.value = updated
            }
        }
    }

    private suspend fun ensureLoadedLocked(): T {
        if (loaded) return state.value
        val raw = textStore.read(fileName)
        val decoded = if (raw.isNullOrBlank()) {
            defaultValue()
        } else {
            try {
                normalize(json.decodeFromString(serializer, raw))
            } catch (e: Exception) {
                onCorruptData(e)
                defaultValue()
            }
        }
        state.value = decoded
        loaded = true
        return decoded
    }
}

/**
 * Atomic JSON-backed [SettingsStore]. Corrupt or missing files safely fall back to
 * default [AppSettings] without crashing startup.
 */
class LocalSettingsStore(
    textStore: AtomicTextStore,
    json: Json = DEFAULT_PERSISTENCE_JSON,
    fileName: String = "settings.json",
    onCorruptData: (Throwable) -> Unit = {},
) : SettingsStore {

    private val store = AtomicJsonStore(
        textStore = textStore,
        serializer = AppSettings.serializer(),
        json = json,
        fileName = fileName,
        defaultValue = { AppSettings() },
        onCorruptData = onCorruptData,
    )

    override val settings: Flow<AppSettings> = store.flow

    override suspend fun get(): AppSettings = store.get()

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.update(transform)
    }
}

/**
 * Atomic JSON-backed [JobRepository] storing job index records sorted by most recently updated.
 * Platform [AtomicTextStore] implementations handle temp-file + atomic rename semantics.
 */
class LocalJobRepository(
    textStore: AtomicTextStore,
    json: Json = DEFAULT_PERSISTENCE_JSON,
    fileName: String = "jobs.json",
    onCorruptData: (Throwable) -> Unit = {},
) : JobRepository {

    private val store = AtomicJsonStore(
        textStore = textStore,
        serializer = ListSerializer(JobRecord.serializer()),
        json = json,
        fileName = fileName,
        defaultValue = { emptyList() },
        normalize = ::sortJobs,
        onCorruptData = onCorruptData,
    )

    override val jobs: Flow<List<JobRecord>> = store.flow

    override suspend fun getById(id: JobId): JobRecord? =
        store.get().firstOrNull { it.id == id }

    override suspend fun upsert(record: JobRecord) {
        store.update { current -> current.filterNot { it.id == record.id } + record }
    }

    override suspend fun delete(id: JobId) {
        store.updateIfChanged { current -> current.filterNot { it.id == id } }
    }

    private fun sortJobs(records: List<JobRecord>): List<JobRecord> =
        records.sortedWith(compareByDescending<JobRecord> { it.updatedAtEpochMs }.thenBy { it.id.value })
}

/**
 * [ArtifactCache] backed by platform [BlobStorage] with deterministic orphan purging
 * and byte accounting.
 */
class LocalArtifactCache(
    private val blobStorage: BlobStorage,
    private val keyPrefix: String = "",
) : ArtifactCache {

    override suspend fun putBlob(key: String, bytes: ByteArray) {
        blobStorage.put(key, bytes)
    }

    override suspend fun getBlob(key: String): ByteArray? = blobStorage.get(key)

    override suspend fun deleteBlob(key: String) {
        blobStorage.delete(key)
    }

    override suspend fun totalBytes(): Long {
        if (keyPrefix.isEmpty()) return blobStorage.totalBytes()
        return blobStorage.keys(keyPrefix).sumOf { blobStorage.sizeOf(it) ?: 0L }
    }

    override suspend fun purgeUnused(referencedKeys: Set<String>): Long {
        var freedBytes = 0L
        for (key in blobStorage.keys(keyPrefix)) {
            if (key !in referencedKeys) {
                freedBytes += blobStorage.sizeOf(key) ?: 0L
                blobStorage.delete(key)
            }
        }
        return freedBytes
    }

    override suspend fun clearAll() {
        for (key in blobStorage.keys(keyPrefix)) {
            blobStorage.delete(key)
        }
    }
}
