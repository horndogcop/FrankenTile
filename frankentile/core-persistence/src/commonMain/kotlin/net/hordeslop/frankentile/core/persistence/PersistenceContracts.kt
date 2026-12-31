// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.persistence

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.HordeTaskId
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.TileId
import net.hordeslop.frankentile.core.model.TileOverride
import net.hordeslop.frankentile.core.model.TilePlan
import net.hordeslop.frankentile.core.model.TileStatus
import net.hordeslop.frankentile.core.model.UpscaleModeConfig

@Serializable
data class TileCheckpoint(
    val tileId: TileId,
    val status: TileStatus = TileStatus.QUEUED,
    val hordeTaskId: HordeTaskId? = null,
    val resultBlobKey: String? = null,
    val workerName: String? = null,
    val latencyMs: Long? = null,
    val attempts: Int = 0,
    val lastError: String? = null,
    val override: TileOverride? = null,
)

@Serializable
data class PreUpscaleCacheEntry(
    val blobKey: String,
    val hordeTaskId: HordeTaskId? = null,
    val width: Int = 0,
    val height: Int = 0,
)

@Serializable
data class JobRecord(
    val id: JobId,
    val title: String,
    val originalFileName: String? = null,
    val status: JobStatus,
    val mode: UpscaleModeConfig,
    val plan: TilePlan,
    val sourceBlobKey: String,
    val thumbnailBlobKey: String? = null,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val tiles: Map<String, TileCheckpoint> = emptyMap(),
    val preUpscaleCacheEntries: Map<String, PreUpscaleCacheEntry> = emptyMap(),
    val pass2Plan: TilePlan? = null,
    val pass2SourceBlobKey: String? = null,
) {
    /** Active tile plan executed and stitched for Pass 2 (re-split plan when present). */
    val effectivePlan: TilePlan
        get() = pass2Plan ?: plan

    /** Original source filename preserved even after the user renames the job. */
    val displayOriginalFileName: String
        get() = originalFileName?.takeIf { it.isNotBlank() } ?: title

    /** Returns all blob keys referenced by this job, optionally including a derived output key. */
    fun referencedBlobKeys(outputBlobKey: String? = null): Set<String> = buildSet {
        add(sourceBlobKey)
        thumbnailBlobKey?.let(::add)
        outputBlobKey?.let(::add)
        pass2SourceBlobKey?.let(::add)
        tiles.values.forEach { cp ->
            cp.resultBlobKey?.let(::add)
        }
        preUpscaleCacheEntries.values.forEach { entry ->
            add(entry.blobKey)
        }
    }

    /** Creates an independent idle copy of this job referencing [newSourceBlobKey] with clean tile checkpoints. */
    fun duplicateAsIdle(
        newId: JobId,
        newSourceBlobKey: String,
        nowEpochMs: Long,
        newTitle: String = "$title (copy)",
    ): JobRecord = JobRecord(
        id = newId,
        title = newTitle,
        originalFileName = displayOriginalFileName,
        status = JobStatus.IDLE,
        mode = mode,
        plan = plan,
        sourceBlobKey = newSourceBlobKey,
        thumbnailBlobKey = null,
        createdAtEpochMs = nowEpochMs,
        updatedAtEpochMs = nowEpochMs,
        tiles = plan.tiles.associate { rect ->
            rect.id.value to TileCheckpoint(tileId = rect.id)
        },
        preUpscaleCacheEntries = emptyMap(),
        pass2Plan = null,
        pass2SourceBlobKey = null,
    )
}

interface SettingsStore {
    val settings: Flow<AppSettings>
    suspend fun get(): AppSettings
    suspend fun update(transform: (AppSettings) -> AppSettings)
}

interface JobRepository {
    val jobs: Flow<List<JobRecord>>
    suspend fun getById(id: JobId): JobRecord?
    suspend fun upsert(record: JobRecord)
    suspend fun delete(id: JobId)
}

interface ArtifactCache {
    suspend fun putBlob(key: String, bytes: ByteArray)
    suspend fun getBlob(key: String): ByteArray?
    suspend fun deleteBlob(key: String)
    suspend fun totalBytes(): Long
    suspend fun purgeUnused(referencedKeys: Set<String>): Long
    suspend fun clearAll()
}
