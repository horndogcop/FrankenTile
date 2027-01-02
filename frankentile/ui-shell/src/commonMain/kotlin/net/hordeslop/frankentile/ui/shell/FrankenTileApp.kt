// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.mohamedrejeb.calf.core.LocalPlatformContext
import com.mohamedrejeb.calf.io.getName
import com.mohamedrejeb.calf.io.readByteArray
import com.mohamedrejeb.calf.picker.FilePickerFileType
import com.mohamedrejeb.calf.picker.FilePickerSelectionMode
import com.mohamedrejeb.calf.picker.rememberFilePickerLauncher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.EditorColumnLayout
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.ThemeMode
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.VisualStyle
import net.hordeslop.frankentile.core.model.runSuspendCatching
import net.hordeslop.frankentile.core.orchestrator.DefaultJobOrchestrator
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.feature.editor.EditorScreen
import net.hordeslop.frankentile.feature.editor.EditorUiState
import net.hordeslop.frankentile.feature.history.HistoryScreen
import net.hordeslop.frankentile.feature.history.HistoryUiState
import net.hordeslop.frankentile.feature.settings.SettingsScreen
import net.hordeslop.frankentile.feature.settings.SettingsUiState
import androidx.compose.runtime.CompositionLocalProvider
import net.hordeslop.frankentile.feature.settings.PreferencesDialog
import net.hordeslop.frankentile.ui.design.AboutFrankenTileDialog
import net.hordeslop.frankentile.ui.design.FrankenTileShellStatus
import net.hordeslop.frankentile.ui.design.FrankenTileTheme
import net.hordeslop.frankentile.ui.design.LocalFrankenTileShellStatus
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.LocalWin32MenuQuickToggles
import net.hordeslop.frankentile.ui.design.ProvideWin32WindowFocusState
import net.hordeslop.frankentile.ui.design.Win32MenuQuickToggles
import net.hordeslop.frankentile.ui.design.FtToastOverlay
import net.hordeslop.frankentile.ui.design.dismissKeyboardOnTap
import net.hordeslop.frankentile.ui.design.formatBytes
import net.hordeslop.frankentile.ui.design.formatDecimal

enum class FrankenTileDestination(val label: String) {
    EDITOR("Editor"),
    HISTORY("History"),
    SETTINGS("Settings"),
}

/**
 * Root Compose Multiplatform shell using commonMain navigation across all targets
 * (calf-navigation is intentionally excluded for best-effort iOS reliability).
 */
@Composable
fun FrankenTileApp(
    container: AppContainer = remember { AppContainer() },
    themeMode: ThemeMode? = null,
    visualStyle: VisualStyle? = null,
    systemDark: Boolean = true,
) {
    val scope = rememberCoroutineScope()
    val platformContext = LocalPlatformContext.current
    val controller = remember(container, scope) { AppController(container, scope) }

    val settings by container.settingsStore.settings.collectAsState(initial = AppSettings())
    val jobs by container.jobRepository.jobs.collectAsState(initial = emptyList())
    val activeJobState by container.jobOrchestrator.activeJobState.collectAsState()
    var activeToastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(activeToastMessage) {
        if (activeToastMessage != null) {
            delay(4500L)
            activeToastMessage = null
        }
    }

    // Keep synchronous settings cache in sync for KtorHordeClient providers.
    LaunchedEffect(settings) {
        container.cacheSettingsSnapshot(settings)
    }

    LaunchedEffect(controller) {
        controller.initialize()
    }

    LaunchedEffect(jobs, controller.activeJobId) {
        if (controller.activeJobId == null && jobs.isNotEmpty()) {
            controller.activeJobId = jobs.first().id
        } else if (controller.activeJobId != null && jobs.none { it.id == controller.activeJobId }) {
            controller.activeJobId = jobs.firstOrNull()?.id
        }
    }

    val activeJob: JobRecord? = remember(jobs, controller.activeJobId) {
        controller.activeJobId?.let { id -> jobs.firstOrNull { it.id == id } }
    }

    // Decode source preview only when switching jobs and we haven't already decoded it.
    LaunchedEffect(activeJob?.id, activeJob?.sourceBlobKey) {
        val job = activeJob
        if (job == null) {
            controller.loadedSourceJobId = null
            controller.sourcePreview = null
            controller.outputPreview = null
            return@LaunchedEffect
        }
        if (controller.loadedSourceJobId == job.id && controller.sourcePreview != null) return@LaunchedEffect
        controller.sourcePreview = runSuspendCatching {
            container.artifactCache.getBlob(job.sourceBlobKey)?.let { container.imageCodec.decodeRgba(it) }
                .also { controller.loadedSourceJobId = job.id }
        }.getOrElse { t ->
            controller.editorError = "Could not decode source preview: ${t.message}"
            null
        }
    }

    // Reload output preview only when switching jobs or explicitly after stitch/completion.
    LaunchedEffect(activeJob?.id, controller.outputReloadTick) {
        val job = activeJob ?: return@LaunchedEffect
        controller.outputPreview = runSuspendCatching {
            val outKey = DefaultJobOrchestrator.jobOutputBlobKey(job.id)
            container.artifactCache.getBlob(outKey)?.let { container.imageCodec.decodeRgba(it) }
        }.getOrNull()
    }

    val isImg2ImgMode = activeJob?.mode is UpscaleModeConfig.Img2Img
    LaunchedEffect(isImg2ImgMode) {
        if (isImg2ImgMode && controller.availableModels.isEmpty() && !controller.isLoadingModels) {
            controller.loadImageModels(forceRefresh = false)
        }
    }

    val imagePicker = rememberFilePickerLauncher(
        type = FilePickerFileType.Image,
        selectionMode = FilePickerSelectionMode.Single,
        onResult = { files ->
            val file = files.firstOrNull() ?: return@rememberFilePickerLauncher
            scope.launch {
                try {
                    val bytes = file.readByteArray(platformContext)
                    val name = file.getName(platformContext)?.takeIf { it.isNotBlank() } ?: "image.png"
                    controller.createJobFromImageBytes(bytes = bytes, title = name, settings = settings)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    controller.editorError = "Could not read selected file: ${t.message ?: "Unknown error"}"
                }
            }
        },
    )

    val effectiveTheme = themeMode ?: settings.themeMode
    val effectiveVisualStyle = visualStyle ?: settings.visualStyle
    val shellStatus = remember(
        activeJob,
        activeJobState,
        controller.settingsQuota,
        controller.hasStoredApiKey,
        controller.settingsVerifying,
    ) {
        val dimsText = activeJob?.let { job ->
            "${job.plan.sourceWidth}×${job.plan.sourceHeight} → ${job.plan.outputWidth}×${job.plan.outputHeight} · ${job.plan.totalTiles} tile(s)"
        } ?: "No image loaded"
        val statusText = when (activeJobState.status) {
            JobStatus.RUNNING -> "Running"
            JobStatus.PAUSED -> "Paused"
            JobStatus.COMPLETED -> "Completed"
            JobStatus.FAILED -> "Failed"
            JobStatus.CANCELLED -> "Cancelled"
            else -> "Ready"
        }
        val tileCountText = when {
            activeJobState.status == JobStatus.RUNNING || activeJobState.status == JobStatus.PAUSED ->
                "${activeJobState.completedTiles}/${activeJobState.totalTiles} tiles"
            activeJob != null -> "${activeJob.plan.totalTiles} tile(s)"
            else -> "—"
        }
        val quota = controller.settingsQuota
        val userIdText = when {
            controller.settingsVerifying -> "Checking Key…"
            quota != null -> quota.username?.takeIf { it.isNotBlank() } ?: "Anonymous#0"
            controller.hasStoredApiKey -> "Unverified Key"
            else -> "Anonymous"
        }
        val kudosText = quota?.let { "${formatDecimal(it.kudos, 1)} kudos" } ?: "—"
        FrankenTileShellStatus(
            statusText = statusText,
            jobNameText = activeJob?.title ?: "—",
            currentSizeText = activeJob?.let { "${it.plan.sourceWidth}×${it.plan.sourceHeight}" } ?: "—",
            newSizeText = activeJob?.let { "${it.plan.outputWidth}×${it.plan.outputHeight}" } ?: "—",
            tileCountText = tileCountText,
            userIdText = userIdText,
            kudosText = kudosText,
            dimensionsText = dimsText,
        )
    }
    val updateSettings: ((AppSettings) -> AppSettings) -> Unit = { transform ->
        scope.launch {
            controller.settingsError = null
            container.settingsStore.update(transform)
        }
    }
    val isFullscreen by container.fullscreenController.isFullscreen.collectAsState()
    var fullscreenError by remember { mutableStateOf<String?>(null) }
    val toggleFullscreen: () -> Unit = {
        scope.launch {
            fullscreenError = null
            container.fullscreenController.toggle().onFailure { t ->
                val message = "Could not toggle fullscreen: ${t.message ?: "Blocked by browser."}"
                fullscreenError = message
                activeToastMessage = message
            }
        }
    }
    val settingsUiState = SettingsUiState(
        settings = settings,
        apiKeyInput = controller.storedApiKey,
        hasStoredApiKey = controller.hasStoredApiKey,
        verifiedQuota = controller.settingsQuota,
        cacheBytes = controller.cacheBytes,
        supportedSaveLocations = container.fileBridge.supportedSaveLocations,
        supportsCustomDirectoryPicker = container.fileBridge.supportsCustomDirectoryPicker,
        supportsNoMediaOption = container.fileBridge.supportsNoMediaOption,
        supportsPhotosLibraryExport = container.fileBridge.supportsPhotosLibraryExport,
        supportsFullscreen = container.fullscreenController.isSupported,
        isFullscreen = isFullscreen,
        fullscreenError = fullscreenError,
        isVerifying = controller.settingsVerifying,
        apiKeyStatusMessage = controller.apiKeyStatus,
        apiKeyErrorMessage = controller.apiKeyError,
        statusMessage = controller.settingsStatus,
        errorMessage = controller.settingsError,
    )
    val win32QuickToggles = Win32MenuQuickToggles(
        themeMode = settings.themeMode,
        visualStyle = settings.visualStyle,
        tabbedEditor = settings.editorTabbedLayout,
        pinJobControls = settings.pinJobControlsToBottom,
        historyThumbnails = settings.showHistoryThumbnails,
        keepScreenAwake = settings.keepScreenAwake,
        editorColumnLayout = settings.editorColumnLayout,
        fullscreenSupported = container.fullscreenController.isSupported,
        isFullscreen = isFullscreen,
        onSelectThemeMode = { mode -> updateSettings { it.copy(themeMode = mode) } },
        onSelectVisualStyle = { style -> updateSettings { it.copy(visualStyle = style) } },
        onToggleTabbedEditor = { enabled -> updateSettings { it.copy(editorTabbedLayout = enabled) } },
        onTogglePinJobControls = { enabled -> updateSettings { it.copy(pinJobControlsToBottom = enabled) } },
        onToggleHistoryThumbnails = { enabled -> updateSettings { it.copy(showHistoryThumbnails = enabled) } },
        onToggleKeepScreenAwake = { enabled -> updateSettings { it.copy(keepScreenAwake = enabled) } },
        onToggleFullscreen = toggleFullscreen,
        onSelectEditorColumnLayout = { cols -> updateSettings { it.copy(editorColumnLayout = cols) } },
        onOpenPreferencesDialog = { controller.showPreferencesDialog = true },
    )
    FrankenTileTheme(
        themeMode = effectiveTheme,
        visualStyle = effectiveVisualStyle,
        systemDark = systemDark,
        materialPaletteVariant = settings.materialPaletteVariant,
        contrastLevel = settings.contrastLevel,
        seedColorArgb = settings.seedColorArgb,
        useDynamicColor = settings.useDynamicColor,
    ) {
        ProvideWin32WindowFocusState {
            CompositionLocalProvider(
                LocalFrankenTileShellStatus provides shellStatus,
                LocalWin32MenuQuickToggles provides win32QuickToggles,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(LocalFrankenTileSkin.current.palette.windowBackground)
                        .dismissKeyboardOnTap(),
                ) {
                    FrankenTileNavigationShell(
                destination = controller.destination,
                layoutMode = settings.navigationLayoutMode,
                previousNonMenuLayoutMode = settings.previousNonMenuLayoutMode,
                hasStoredApiKey = controller.hasStoredApiKey,
                verifiedQuota = controller.settingsQuota,
                isVerifyingApiKey = controller.settingsVerifying,
                onSelectDestination = { controller.destination = it },
                onSelectLayoutMode = { mode ->
                    scope.launch {
                        container.settingsStore.update { it.withNavigationLayoutMode(mode) }
                    }
                },
                onOpenApiKeyDialog = { controller.showApiKeyDialog = true },
                onOpenAboutDialog = { controller.showAboutDialog = true },
                onOpenPreferencesDialog = { controller.showPreferencesDialog = true },
            ) { editorTabPlacement ->
                Column(modifier = Modifier.fillMaxSize()) {
                    when (controller.destination) {
                        FrankenTileDestination.EDITOR -> EditorScreen(
                            state = EditorUiState(
                                activeJob = activeJob,
                                sourcePreview = controller.sourcePreview,
                                outputPreview = controller.outputPreview,
                                activeJobState = activeJobState,
                                availableModels = controller.availableModels,
                                isLoadingModels = controller.isLoadingModels,
                                dryRunEstimate = controller.dryRunEstimate,
                                pinJobControlsToBottom = settings.pinJobControlsToBottom,
                                editorTabbedLayout = settings.editorTabbedLayout,
                                editorColumnLayout = settings.editorColumnLayout,
                                editorSplitFraction = settings.editorSplitFraction,
                                editorTabPlacement = editorTabPlacement,
                                canShareOutput = container.fileBridge.supportsShare,
                                canCopyOutput = container.clipboardBridge.supportsImageWrite,
                                canOpenExternal = container.fileBridge.supportsOpenExternal,
                                isBusy = controller.editorBusy,
                                statusMessage = controller.editorStatus,
                                errorMessage = controller.editorError,
                            ),
                            onPickImage = { imagePicker.launch() },
                            onLoadSyntheticSample = { controller.loadSyntheticSample(settings) },
                            onLoadBenchmarkSample = { preset -> controller.loadBenchmarkSample(preset, settings) },
                            onUpdateJobConfig = { mode, tileConfig ->
                                activeJob?.let { controller.updateJobConfig(it, mode, tileConfig) }
                            },
                            onStartUpscale = { activeJob?.let { controller.startUpscale(it.id) } },
                            onPause = { activeJob?.let { controller.pauseJob(it.id) } },
                            onResume = { activeJob?.let { controller.resumeUpscale(it.id) } },
                            onCancel = { activeJob?.let { controller.cancelJob(it.id) } },
                            onReStitchOffline = { activeJob?.let { controller.reStitchOffline(it) } },
                            onTestTile = { tileId, override ->
                                activeJob?.let { controller.testTile(it.id, tileId, override) }
                            },
                            onRetryTile = { tileId, override ->
                                activeJob?.let { controller.retryTile(it.id, tileId, override) }
                            },
                            onEstimateCost = { i2iMode, tileConfig ->
                                controller.estimateCost(activeJob, i2iMode, tileConfig)
                            },
                            onFetchModels = {
                                scope.launch { controller.loadImageModels(forceRefresh = true) }
                            },
                            onExportOutput = {
                                val current = activeJob ?: return@EditorScreen
                                val preview = controller.outputPreview ?: return@EditorScreen
                                controller.exportOutput(current, preview, settings)
                            },
                            onShareOutput = {
                                val current = activeJob ?: return@EditorScreen
                                val preview = controller.outputPreview ?: return@EditorScreen
                                controller.shareOutput(current, preview, settings)
                            },
                            onCopyOutput = {
                                val preview = controller.outputPreview ?: return@EditorScreen
                                controller.copyOutput(preview)
                            },
                            onUpdateSplitFraction = { frac ->
                                updateSettings { it.copy(editorSplitFraction = frac) }
                            },
                            onCollapseToSingleColumn = { toastMsg ->
                                activeToastMessage = toastMsg
                                controller.editorStatus = toastMsg
                                updateSettings { it.copy(editorColumnLayout = EditorColumnLayout.SINGLE_COLUMN) }
                            },
                            onOpenInput = {
                                activeJob?.let { controller.openInput(it) }
                            },
                            onOpenOutput = {
                                val current = activeJob ?: return@EditorScreen
                                val preview = controller.outputPreview ?: return@EditorScreen
                                controller.openOutput(current, preview, settings)
                            },
                            onClearPreUpscaleCache = {
                                activeJob?.let { controller.clearPreUpscaleCache(it) }
                            },
                            onDuplicateJob = {
                                activeJob?.let { controller.duplicateJob(it) }
                            },
                            onRenameJob = { newTitle ->
                                activeJob?.let { controller.renameJob(it.id, newTitle) }
                            },
                            onLoadTileOutput = { blobKey ->
                                container.artifactCache.getBlob(blobKey)?.let { container.imageCodec.decodeRgba(it) }
                            },
                        )

                        FrankenTileDestination.HISTORY -> HistoryScreen(
                            state = HistoryUiState(
                                jobs = jobs,
                                activeQuota = controller.historyQuota,
                                isRefreshingAccount = controller.historyRefreshing,
                                showThumbnails = settings.showHistoryThumbnails,
                                statusMessage = controller.historyStatus,
                                errorMessage = controller.historyError,
                            ),
                            onRefreshAccount = controller::refreshAccount,
                            onOpenJob = { jobId ->
                                controller.activeJobId = jobId
                                controller.destination = FrankenTileDestination.EDITOR
                            },
                            onResumeJob = { jobId ->
                                controller.activeJobId = jobId
                                controller.destination = FrankenTileDestination.EDITOR
                                controller.resumeUpscale(jobId)
                            },
                            onReconcileJob = controller::reconcileJob,
                            onDeleteJob = { jobId -> controller.deleteJob(jobId, jobs) },
                            onDuplicateJob = { jobId ->
                                jobs.firstOrNull { it.id == jobId }?.let { controller.duplicateJob(it) }
                            },
                            onRenameJob = { jobId, newTitle ->
                                controller.renameJob(jobId, newTitle)
                            },
                            onToggleShowThumbnails = { enabled ->
                                scope.launch {
                                    container.settingsStore.update { it.copy(showHistoryThumbnails = enabled) }
                                }
                            },
                            onLoadThumbnail = controller::loadHistoryThumbnail,
                        )

                        FrankenTileDestination.SETTINGS -> SettingsScreen(
                            state = settingsUiState,
                            onValidateAndSaveApiKey = { rawKey ->
                                scope.launch { controller.validateAndSaveApiKey(rawKey, saveIfValid = true) }
                            },
                            onSaveApiKey = controller::saveApiKeyWithoutCheck,
                            onClearApiKey = controller::useAnonymousKey,
                            onSaveBaseUrl = controller::saveBaseUrl,
                            onUpdateSettings = updateSettings,
                            onPickCustomDirectory = controller::pickCustomSaveDirectory,
                            onClearCustomDirectory = controller::clearCustomSaveDirectory,
                            onToggleFullscreen = toggleFullscreen,
                            onRefreshCacheSize = {
                                scope.launch {
                                    controller.refreshCacheBytes()
                                    controller.settingsStatus = "Cache size: ${formatBytes(controller.cacheBytes)}"
                                }
                            },
                            onPurgeUnusedCache = { controller.purgeUnusedCache(jobs) },
                            onClearAllCache = { controller.clearAllCache(jobs) },
                        )
                    }
                }
            }
            val toast = activeToastMessage
            if (toast != null) {
                FtToastOverlay(
                    message = toast,
                    onDismiss = { activeToastMessage = null },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }

        if (controller.showApiKeyDialog) {
            ApiKeyDialog(
                initialKey = controller.storedApiKey,
                hasStoredApiKey = controller.hasStoredApiKey,
                verifiedQuota = controller.settingsQuota,
                isVerifying = controller.settingsVerifying,
                statusMessage = controller.apiKeyStatus,
                errorMessage = controller.apiKeyError,
                onValidateAndSave = { rawKey ->
                    scope.launch { controller.validateAndSaveApiKey(rawKey, saveIfValid = true) }
                },
                onUseAnonymous = controller::useAnonymousKey,
                onDismiss = { controller.showApiKeyDialog = false },
            )
        }

        if (controller.showAboutDialog) {
            AboutFrankenTileDialog(
                onDismiss = { controller.showAboutDialog = false },
            )
        }

        if (controller.showPreferencesDialog) {
            PreferencesDialog(
                state = settingsUiState,
                onValidateAndSaveApiKey = { rawKey ->
                    scope.launch { controller.validateAndSaveApiKey(rawKey, saveIfValid = true) }
                },
                onSaveApiKey = controller::saveApiKeyWithoutCheck,
                onClearApiKey = controller::useAnonymousKey,
                onSaveBaseUrl = controller::saveBaseUrl,
                onUpdateSettings = updateSettings,
                onPickCustomDirectory = controller::pickCustomSaveDirectory,
                onClearCustomDirectory = controller::clearCustomSaveDirectory,
                onRefreshCacheSize = {
                    scope.launch {
                        controller.refreshCacheBytes()
                        controller.settingsStatus = "Cache size: ${formatBytes(controller.cacheBytes)}"
                    }
                },
                onPurgeUnusedCache = { controller.purgeUnusedCache(jobs) },
                onClearAllCache = { controller.clearAllCache(jobs) },
                onDismiss = { controller.showPreferencesDialog = false },
            )
        }
            }
        }
    }
}
