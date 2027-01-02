// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import net.hordeslop.frankentile.core.horde.HordeCallException
import net.hordeslop.frankentile.core.imaging.BenchmarkSamplePreset
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.DryRunEstimate
import net.hordeslop.frankentile.core.model.HordeModelInfo
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.TileConfig
import net.hordeslop.frankentile.core.model.TileId
import net.hordeslop.frankentile.core.model.TileOverride
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.UserQuota
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.core.platform.RawPixelImage
import net.hordeslop.frankentile.ui.design.formatFrankenTileError

/**
 * State holder coordinating Editor, History, and Settings actions outside the composable body.
 */
internal class AppController(
    container: AppContainer,
    scope: CoroutineScope,
) {
    var destination by mutableStateOf(FrankenTileDestination.EDITOR)
    var activeJobId by mutableStateOf<JobId?>(null)
    var outputReloadTick by mutableIntStateOf(0)
    var loadedSourceJobId by mutableStateOf<JobId?>(null)

    var sourcePreview by mutableStateOf<RawPixelImage?>(null)
    var outputPreview by mutableStateOf<RawPixelImage?>(null)
    var availableModels by mutableStateOf<List<HordeModelInfo>>(emptyList())
    var isLoadingModels by mutableStateOf(false)
    var dryRunEstimate by mutableStateOf<DryRunEstimate?>(null)

    var editorBusy by mutableStateOf(false)
    var editorStatus by mutableStateOf<String?>(null)
    var editorError by mutableStateOf<String?>(null)

    var historyQuota by mutableStateOf<UserQuota?>(null)
    var historyRefreshing by mutableStateOf(false)
    var historyStatus by mutableStateOf<String?>(null)
    var historyError by mutableStateOf<String?>(null)

    var storedApiKey by mutableStateOf("")
    var hasStoredApiKey by mutableStateOf(false)
    var settingsQuota by mutableStateOf<UserQuota?>(null)
    var cacheBytes by mutableLongStateOf(0L)
    var settingsVerifying by mutableStateOf(false)
    var apiKeyStatus by mutableStateOf<String?>(null)
    var apiKeyError by mutableStateOf<String?>(null)
    var showApiKeyDialog by mutableStateOf(false)
    var showAboutDialog by mutableStateOf(false)
    var showPreferencesDialog by mutableStateOf(false)
    var settingsStatus by mutableStateOf<String?>(null)
    var settingsError by mutableStateOf<String?>(null)

    internal var nextSeq = 1L

    private val thumbnailCoordinator = PreviewThumbnailCoordinator(container)
    private val settingsController = SettingsAndKeyController(container, scope, this)
    private val exportCoordinator = ExportAndShareCoordinator(container, scope, this)
    private val jobCoordinator = JobAndHistoryCoordinator(
        container = container,
        scope = scope,
        state = this,
        thumbnails = thumbnailCoordinator,
        settingsController = settingsController,
    )

    internal fun readableError(t: Throwable): String {
        val hordeErr = (t as? HordeCallException)?.error
        return if (hordeErr != null) formatFrankenTileError(hordeErr) else (t.message ?: "Unexpected error.")
    }

    suspend fun loadHistoryThumbnail(job: JobRecord): RawPixelImage? =
        thumbnailCoordinator.loadHistoryThumbnail(job)

    suspend fun initialize() =
        settingsController.initialize()

    suspend fun refreshCacheBytes() =
        settingsController.refreshCacheBytes()

    suspend fun validateAndSaveApiKey(rawKey: String, saveIfValid: Boolean = true) =
        settingsController.validateAndSaveApiKey(rawKey, saveIfValid)

    suspend fun loadImageModels(forceRefresh: Boolean) =
        jobCoordinator.loadImageModels(forceRefresh)

    suspend fun createJobFromImageBytes(
        bytes: ByteArray,
        title: String,
        settings: AppSettings,
        predecoded: RawPixelImage? = null,
    ) = jobCoordinator.createJobFromImageBytes(bytes, title, settings, predecoded)

    fun loadSyntheticSample(settings: AppSettings) =
        jobCoordinator.loadSyntheticSample(settings)

    fun loadBenchmarkSample(preset: BenchmarkSamplePreset, settings: AppSettings) =
        jobCoordinator.loadBenchmarkSample(preset, settings)

    fun updateJobConfig(current: JobRecord, mode: UpscaleModeConfig, tileConfig: TileConfig) =
        jobCoordinator.updateJobConfig(current, mode, tileConfig)

    fun duplicateJob(sourceJob: JobRecord) =
        jobCoordinator.duplicateJob(sourceJob)

    fun renameJob(jobId: JobId, newTitle: String) =
        jobCoordinator.renameJob(jobId, newTitle)

    fun startUpscale(jobId: JobId) =
        jobCoordinator.startUpscale(jobId)

    fun resumeUpscale(jobId: JobId) =
        jobCoordinator.resumeUpscale(jobId)

    fun testTile(jobId: JobId, tileId: TileId, override: TileOverride?) =
        jobCoordinator.testTile(jobId, tileId, override)

    fun retryTile(jobId: JobId, tileId: TileId, override: TileOverride?) =
        jobCoordinator.retryTile(jobId, tileId, override)

    fun pauseJob(jobId: JobId) =
        jobCoordinator.pauseJob(jobId)

    fun cancelJob(jobId: JobId) =
        jobCoordinator.cancelJob(jobId)

    fun clearPreUpscaleCache(job: JobRecord) =
        jobCoordinator.clearPreUpscaleCache(job)

    fun reStitchOffline(current: JobRecord) =
        jobCoordinator.reStitchOffline(current)

    fun estimateCost(activeJob: JobRecord?, i2iMode: UpscaleModeConfig.Img2Img, tileConfig: TileConfig) =
        jobCoordinator.estimateCost(activeJob, i2iMode, tileConfig)

    fun exportOutput(current: JobRecord, preview: RawPixelImage, settings: AppSettings) =
        exportCoordinator.exportOutput(current, preview, settings)

    fun pickCustomSaveDirectory() =
        settingsController.pickCustomSaveDirectory()

    fun clearCustomSaveDirectory() =
        settingsController.clearCustomSaveDirectory()

    fun shareOutput(current: JobRecord, preview: RawPixelImage, settings: AppSettings) =
        exportCoordinator.shareOutput(current, preview, settings)

    fun copyOutput(preview: RawPixelImage) =
        exportCoordinator.copyOutput(preview)

    fun openInput(current: JobRecord) =
        exportCoordinator.openInput(current)

    fun openOutput(current: JobRecord, preview: RawPixelImage, settings: AppSettings) =
        exportCoordinator.openOutput(current, preview, settings)

    fun refreshAccount() =
        jobCoordinator.refreshAccount()

    fun reconcileJob(jobId: JobId) =
        jobCoordinator.reconcileJob(jobId)

    fun deleteJob(jobId: JobId, jobs: List<JobRecord>) =
        jobCoordinator.deleteJob(jobId, jobs)

    fun saveApiKeyWithoutCheck(rawKey: String) =
        settingsController.saveApiKeyWithoutCheck(rawKey)

    fun useAnonymousKey() =
        settingsController.useAnonymousKey()

    fun saveBaseUrl(rawUrl: String) =
        settingsController.saveBaseUrl(rawUrl)

    fun purgeUnusedCache(jobs: List<JobRecord>) =
        settingsController.purgeUnusedCache(jobs)

    fun clearAllCache(jobs: List<JobRecord>) =
        settingsController.clearAllCache(jobs)
}
