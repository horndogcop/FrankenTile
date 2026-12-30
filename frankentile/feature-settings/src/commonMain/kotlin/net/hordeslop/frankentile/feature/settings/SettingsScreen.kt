// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.feature.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.ExportFormat
import net.hordeslop.frankentile.core.model.NavigationLayoutMode
import net.hordeslop.frankentile.core.model.SaveLocationMode
import net.hordeslop.frankentile.core.model.ThemeMode
import net.hordeslop.frankentile.core.model.UploadFormat
import net.hordeslop.frankentile.core.model.UserQuota
import net.hordeslop.frankentile.core.model.VisualStyle
import net.hordeslop.frankentile.core.model.formatPollIntervalSeconds
import net.hordeslop.frankentile.core.model.parsePollIntervalSecondsToMs
import net.hordeslop.frankentile.core.platform.platformArtifactStorageDescription
import net.hordeslop.frankentile.core.platform.platformKeyStorageNote
import net.hordeslop.frankentile.ui.design.FtBanner
import net.hordeslop.frankentile.ui.design.FtButton
import net.hordeslop.frankentile.ui.design.FtConfirmDialog
import net.hordeslop.frankentile.ui.design.FtKeyValueRow
import net.hordeslop.frankentile.ui.design.FtLabeledField
import net.hordeslop.frankentile.ui.design.FtLinkRow
import net.hordeslop.frankentile.ui.design.FtOptionRow
import net.hordeslop.frankentile.ui.design.FtOutlinedButton
import net.hordeslop.frankentile.ui.design.FtProgressBar
import net.hordeslop.frankentile.ui.design.FtQuotaSummaryCard
import net.hordeslop.frankentile.ui.design.FtSurfaceCard
import androidx.compose.foundation.background
import net.hordeslop.frankentile.ui.design.FtSwitchRow
import net.hordeslop.frankentile.ui.design.FtTabBar
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.ThirdPartyLicensesDialog
import net.hordeslop.frankentile.ui.design.displayLabel
import net.hordeslop.frankentile.ui.design.formatBytes
import net.hordeslop.frankentile.ui.design.win32RaisedBevel

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val apiKeyInput: String = "",
    val hasStoredApiKey: Boolean = false,
    val verifiedQuota: UserQuota? = null,
    val cacheBytes: Long = 0L,
    val supportedSaveLocations: List<SaveLocationMode> = listOf(
        SaveLocationMode.DOWNLOADS_SUBDIR,
        SaveLocationMode.PRIVATE_APP_DATA,
    ),
    val supportsCustomDirectoryPicker: Boolean = false,
    val supportsNoMediaOption: Boolean = false,
    val supportsPhotosLibraryExport: Boolean = false,
    val isVerifying: Boolean = false,
    val apiKeyStatusMessage: String? = null,
    val apiKeyErrorMessage: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onValidateAndSaveApiKey: (String) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onSaveBaseUrl: (String) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onPickCustomDirectory: () -> Unit = {},
    onClearCustomDirectory: () -> Unit = {},
    onRefreshCacheSize: () -> Unit,
    onPurgeUnusedCache: () -> Unit,
    onClearAllCache: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = state.settings
    var keyDraft by remember(state.apiKeyInput) { mutableStateOf(state.apiKeyInput) }
    var baseUrlDraft by remember(s.hordeBaseUrl) { mutableStateOf(s.hordeBaseUrl) }
    var minPollDraft by remember(s.minPollIntervalMs) {
        mutableStateOf(formatPollIntervalSeconds(s.minPollIntervalMs))
    }
    var maxPollDraft by remember(s.maxPollIntervalMs) {
        mutableStateOf(formatPollIntervalSeconds(s.maxPollIntervalMs))
    }
    var confirmClearCache by remember { mutableStateOf(false) }

    val skin = LocalFrankenTileSkin.current
    val usePropertySheet = skin.capabilities.prefersPropertySheetSubTabs
    var selectedCategory by remember { mutableStateOf(0) }
    val moveApiKeyToAdvanced = s.hasInteractedWithApiKey || state.hasStoredApiKey

    val apiKeyCard: @Composable () -> Unit = {
        ApiKeySettingsCard(
            keyDraft = keyDraft,
            onKeyDraftChange = { keyDraft = it },
            state = state,
            onValidateAndSaveApiKey = onValidateAndSaveApiKey,
            onSaveApiKey = onSaveApiKey,
            onClearApiKey = {
                keyDraft = ""
                onClearApiKey()
            },
        )
    }

    val workersCard: @Composable () -> Unit = {
        // Concurrency & Polling Card
        FtSurfaceCard(
            title = "Workers, Concurrency & Polling",
            subtitle = "User caps layer on top of live X-RateLimit-* and Retry-After pacing.",
        ) {
            FtSwitchRow(
                label = "Trusted workers only",
                checked = s.trustedWorkers,
                onCheckedChange = { checked -> onUpdateSettings { it.copy(trustedWorkers = checked) } },
            )
            FtSwitchRow(
                label = "Allow slow workers",
                checked = s.slowWorkers,
                onCheckedChange = { checked -> onUpdateSettings { it.copy(slowWorkers = checked) } },
            )
            FtOptionRow(
                label = "Max Concurrent Tiles",
                options = listOf(1, 2, 3, 4, 6),
                selected = s.maxConcurrentTiles,
                optionLabel = { it.toString() },
                onSelect = { cap -> onUpdateSettings { it.copy(maxConcurrentTiles = cap) } },
            )
            FtOptionRow(
                label = "Auto-Retry Count",
                options = (0..5).toList(),
                selected = s.autoRetryCount,
                optionLabel = { it.toString() },
                onSelect = { count -> onUpdateSettings { it.copy(autoRetryCount = count) } },
            )
            val parsedMinPoll = parsePollIntervalSecondsToMs(minPollDraft)
            val parsedMaxPoll = parsePollIntervalSecondsToMs(maxPollDraft)
            val minPollInvalid = parsedMinPoll == null || parsedMinPoll < 100L
            val maxPollInvalid = parsedMaxPoll == null || parsedMaxPoll < (parsedMinPoll ?: 100L)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FtLabeledField(
                    label = "Min Poll (s)",
                    value = minPollDraft,
                    onValueChange = { minPollDraft = it },
                    keyboardType = KeyboardType.Decimal,
                    isError = minPollInvalid,
                    supportingText = if (minPollInvalid) "≥ 0.1 s" else null,
                    modifier = Modifier.weight(1f),
                )
                FtLabeledField(
                    label = "Max Poll (s)",
                    value = maxPollDraft,
                    onValueChange = { maxPollDraft = it },
                    keyboardType = KeyboardType.Decimal,
                    isError = maxPollInvalid,
                    supportingText = if (maxPollInvalid) "≥ Min Poll" else null,
                    modifier = Modifier.weight(1f),
                )
            }
            FtOutlinedButton(
                label = "Apply Poll Intervals",
                enabled = !minPollInvalid && !maxPollInvalid,
                onClick = {
                    val minMs = parsedMinPoll ?: return@FtOutlinedButton
                    val maxMs = parsedMaxPoll ?: return@FtOutlinedButton
                    minPollDraft = formatPollIntervalSeconds(minMs)
                    maxPollDraft = formatPollIntervalSeconds(maxMs)
                    onUpdateSettings { it.copy(minPollIntervalMs = minMs, maxPollIntervalMs = maxMs) }
                },
            )
        }
    }

    val defaultsCard: @Composable () -> Unit = {
        // Defaults & Appearance Card
        FtSurfaceCard(title = "Defaults & Appearance") {
            FtOptionRow(
                label = "Interface Layout",
                options = NavigationLayoutMode.entries,
                selected = s.navigationLayoutMode,
                optionLabel = NavigationLayoutMode::displayLabel,
                onSelect = { mode -> onUpdateSettings { it.withNavigationLayoutMode(mode) } },
            )
            Text(
                text = "Adaptive uses bottom navigation (<600dp), top tabs (600–839dp), and a left navigation rail (≥840dp). Shared across Web, Desktop, Android, and iOS.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FtOptionRow(
                label = "Visual Style",
                options = VisualStyle.entries,
                selected = s.visualStyle,
                optionLabel = VisualStyle::displayLabel,
                onSelect = { style -> onUpdateSettings { it.copy(visualStyle = style) } },
            )
            FtOptionRow(
                label = "Theme",
                options = ThemeMode.entries,
                selected = s.themeMode,
                optionLabel = ThemeMode::displayLabel,
                onSelect = { mode -> onUpdateSettings { it.copy(themeMode = mode) } },
            )
            FtSwitchRow(
                label = "Keep screen awake while running",
                checked = s.keepScreenAwake,
                onCheckedChange = { checked -> onUpdateSettings { it.copy(keepScreenAwake = checked) } },
            )
            FtOptionRow(
                label = "Default Upload Format",
                options = UploadFormat.entries,
                selected = s.defaultTileConfig.uploadFormat,
                optionLabel = { it.name },
                onSelect = { fmt ->
                    onUpdateSettings { it.copy(defaultTileConfig = it.defaultTileConfig.copy(uploadFormat = fmt)) }
                },
            )
            FtOptionRow(
                label = "Default Export Format",
                options = ExportFormat.entries,
                selected = s.defaultExportConfig.format,
                optionLabel = ExportFormat::displayLabel,
                onSelect = { fmt ->
                    onUpdateSettings { it.copy(defaultExportConfig = it.defaultExportConfig.copy(format = fmt)) }
                },
            )
            val effectiveLocation = s.saveLocationMode
                .takeIf { it in state.supportedSaveLocations }
                ?: state.supportedSaveLocations.firstOrNull()
                ?: SaveLocationMode.DOWNLOADS_SUBDIR
            if (state.supportedSaveLocations.size > 1) {
                FtOptionRow(
                    label = "Export Save Location",
                    options = state.supportedSaveLocations,
                    selected = effectiveLocation,
                    optionLabel = { it.displayName },
                    onSelect = { loc -> onUpdateSettings { it.copy(saveLocationMode = loc) } },
                )
            } else {
                val only = state.supportedSaveLocations.firstOrNull()
                if (only != null) {
                    FtKeyValueRow("Export Save Location", only.displayName)
                }
            }
            if (state.supportsCustomDirectoryPicker && effectiveLocation == SaveLocationMode.SAF_CUSTOM) {
                val savedUri = s.customSaveUri
                FtKeyValueRow(
                    label = "Selected Folder",
                    value = savedUri?.takeIf { it.isNotBlank() } ?: "Not selected",
                )
                if (savedUri.isNullOrBlank()) {
                    FtBanner(message = "Choose a folder to enable Custom Folder (SAF) exports.")
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FtOutlinedButton(
                        label = if (savedUri.isNullOrBlank()) "Pick Custom Folder" else "Change Folder",
                        onClick = onPickCustomDirectory,
                    )
                    if (!savedUri.isNullOrBlank()) {
                        FtOutlinedButton(
                            label = "Clear Folder",
                            onClick = onClearCustomDirectory,
                        )
                    }
                }
            }
            if (state.supportsNoMediaOption) {
                FtSwitchRow(
                    label = "Create .nomedia in export folder",
                    description = "Helps gallery apps skip FrankenTile exports in Private App Data or custom SAF folders.",
                    checked = s.createNoMediaFile,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(createNoMediaFile = checked) } },
                )
                if (s.createNoMediaFile && effectiveLocation == SaveLocationMode.DOWNLOADS_SUBDIR) {
                    Text(
                        text = "Android scoped storage prevents creating .nomedia inside shared Downloads/FrankenTile. Choose Private App Data or a Custom Folder (SAF) to hide exports from gallery apps.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.supportsPhotosLibraryExport) {
                FtSwitchRow(
                    label = "Save exported images to Photos gallery",
                    description = "Copies exported images into Photos in addition to the app Files container. Turn off to export without Photos permission.",
                    checked = s.iosSaveToPhotos,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(iosSaveToPhotos = checked) } },
                )
            }
            FtSwitchRow(
                label = "Strip RGB where alpha == 0 by default",
                checked = s.defaultTileConfig.stripTransparentRgb,
                onCheckedChange = { checked ->
                    onUpdateSettings { it.copy(defaultTileConfig = it.defaultTileConfig.copy(stripTransparentRgb = checked)) }
                },
            )
            FtSwitchRow(
                label = "Remember editor tiling, mode & prompts across jobs",
                description = "Restores your last-used tile settings, upscale pipeline, model, prompt, negative prompt, and upscaler when loading a new image.",
                checked = s.rememberLastSettings,
                onCheckedChange = { checked ->
                    onUpdateSettings { it.copy(rememberLastSettings = checked) }
                },
            )
            FtSwitchRow(
                label = "Pin job controls to bottom of Editor",
                description = "Keeps the progress bar and action buttons anchored at the bottom while scrolling.",
                checked = s.pinJobControlsToBottom,
                onCheckedChange = { checked ->
                    onUpdateSettings { it.copy(pinJobControlsToBottom = checked) }
                },
            )
            FtSwitchRow(
                label = "Use tabbed Editor layout",
                description = "Groups Preview & Tile Inspector, Upscale Mode, and Tiling & Stitching into three tabs synced with navigation mode.",
                checked = s.editorTabbedLayout,
                onCheckedChange = { checked ->
                    onUpdateSettings { it.copy(editorTabbedLayout = checked) }
                },
            )
            if (s.lastTileConfig != null || s.lastModeConfig != null || s.lastPrompt.isNotEmpty() || s.lastNegativePrompt.isNotEmpty()) {
                FtOutlinedButton(
                    label = "Clear Remembered Editor Defaults",
                    onClick = { onUpdateSettings { it.clearingRememberedEditorConfig() } },
                )
            }
        }
    }

    val endpointCard: @Composable () -> Unit = {
        // Endpoint Card
        FtSurfaceCard(
            title = "AI Horde Endpoint",
            subtitle = "Must use https:// (http:// permitted only for localhost / 127.0.0.1).",
        ) {
            FtLabeledField(
                label = "Base URL",
                value = baseUrlDraft,
                onValueChange = { baseUrlDraft = it },
                placeholder = AppSettings.DEFAULT_HORDE_BASE_URL,
                keyboardType = KeyboardType.Uri,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FtButton(label = "Save URL", onClick = { onSaveBaseUrl(baseUrlDraft) })
                FtOutlinedButton(
                    label = "Reset Default",
                    onClick = {
                        baseUrlDraft = AppSettings.DEFAULT_HORDE_BASE_URL
                        onSaveBaseUrl(AppSettings.DEFAULT_HORDE_BASE_URL)
                    },
                )
            }
        }
    }

    val cacheCard: @Composable () -> Unit = {
        // Cache Management Card
        FtSurfaceCard(
            title = "Artifact Cache",
            subtitle = "Stores source images, tile checkpoints, and stitched outputs locally in ${platformArtifactStorageDescription()}.",
        ) {
            FtKeyValueRow("Stored Bytes", formatBytes(state.cacheBytes))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FtOutlinedButton(label = "Refresh Size", onClick = onRefreshCacheSize)
                FtOutlinedButton(label = "Purge Unused", onClick = onPurgeUnusedCache)
                FtOutlinedButton(label = "Clear All", onClick = { confirmClearCache = true })
            }
        }
    }

    val aboutCard: @Composable () -> Unit = {
        // About Card
        FtSurfaceCard(
            title = "About FrankenTile",
            subtitle = "100% client-side tiled image upscaler for AI Horde.",
        ) {
            FtKeyValueRow("Source License", "Apache-2.0 OR Unlicense")
            FtKeyValueRow("Bundled Font", "Wine Tahoma (LGPL-2.1+ & Bitstream Vera)")
            FtKeyValueRow("Client-Agent", AppSettings.DEFAULT_CLIENT_AGENT)
            val uriHandler = LocalUriHandler.current
            var linkError by remember { mutableStateOf<String?>(null) }
            var showThirdPartyLicenses by remember { mutableStateOf(false) }
            FtLinkRow(
                label = "Source",
                value = "github.com/horndogcop/frankentile",
                contentDescription = "Open FrankenTile GitHub repository",
                onClick = {
                    runCatching { uriHandler.openUri("https://github.com/horndogcop/frankentile") }
                        .onSuccess { linkError = null }
                        .onFailure {
                            linkError = "Could not open browser link; visit https://github.com/horndogcop/frankentile manually."
                        }
                },
            )
            linkError?.let { msg ->
                FtBanner(message = msg, isError = true)
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(skin.metrics.buttonGap),
            ) {
                FtOutlinedButton(
                    label = "Third-Party Licenses…",
                    onClick = { showThirdPartyLicenses = true },
                )
            }
            Text(
                text = "Distributed binaries include Wine Tahoma under LGPL-2.1-or-later and Bitstream Vera terms (not Unlicense). No telemetry, no analytics, no accounts, and no backend proxy servers.",
                style = MaterialTheme.typography.bodySmall,
                color = skin.palette.secondaryInk,
            )
            if (showThirdPartyLicenses) {
                ThirdPartyLicensesDialog(onDismiss = { showThirdPartyLicenses = false })
            }
        }
    }

    if (usePropertySheet) {
        val tabs = listOf("Appearance & Defaults", "Workers & Network", "Storage & Cache", "API Key & About")
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(skin.metrics.screenPadding),
            verticalArrangement = Arrangement.spacedBy(skin.metrics.sectionGap),
        ) {
            if (!state.statusMessage.isNullOrBlank()) FtBanner(message = state.statusMessage)
            if (!state.errorMessage.isNullOrBlank()) FtBanner(message = state.errorMessage, isError = true)
            Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                FtTabBar(
                    selectedIndex = selectedCategory,
                    tabs = tabs,
                    onSelectTab = { selectedCategory = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(skin.palette.surface)
                        .win32RaisedBevel(skin.palette)
                        .padding(skin.metrics.cardPadding)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(skin.metrics.sectionGap),
                ) {
                    when (selectedCategory) {
                        0 -> defaultsCard()
                        1 -> {
                            workersCard()
                            endpointCard()
                        }
                        2 -> cacheCard()
                        else -> {
                            apiKeyCard()
                            aboutCard()
                        }
                    }
                }
            }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(skin.metrics.screenPadding),
            verticalArrangement = Arrangement.spacedBy(skin.metrics.sectionGap),
        ) {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            if (!state.statusMessage.isNullOrBlank()) FtBanner(message = state.statusMessage)
            if (!state.errorMessage.isNullOrBlank()) FtBanner(message = state.errorMessage, isError = true)
            if (!moveApiKeyToAdvanced) apiKeyCard()
            workersCard()
            defaultsCard()
            if (moveApiKeyToAdvanced) apiKeyCard()
            endpointCard()
            cacheCard()
            aboutCard()
        }
    }

    if (confirmClearCache) {
        FtConfirmDialog(
            title = "Clear all cached artifacts?",
            message = "This cancels any running jobs, deletes all cached source images, tiles, and stitched outputs, and resets saved job checkpoints to Idle.",
            confirmLabel = "Clear All",
            onConfirm = {
                confirmClearCache = false
                onClearAllCache()
            },
            onDismiss = { confirmClearCache = false },
        )
    }
}

@Composable
private fun ApiKeySettingsCard(
    keyDraft: String,
    onKeyDraftChange: (String) -> Unit,
    state: SettingsUiState,
    onValidateAndSaveApiKey: (String) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
) {
    FtSurfaceCard(
        title = "AI Horde API Key",
        subtitle = "Enter your personal AI Horde API key or leave blank for anonymous access (0000000000). Validate to confirm your account name and kudos balance.",
    ) {
        FtLabeledField(
            label = "API Key",
            value = keyDraft,
            onValueChange = onKeyDraftChange,
            placeholder = if (state.hasStoredApiKey) "Stored key loaded" else AppSettings.ANONYMOUS_API_KEY,
            isPassword = true,
            supportingText = platformKeyStorageNote(),
        )
        if (state.isVerifying) {
            FtProgressBar(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Verifying AI Horde API key" },
            )
        }
        if (!state.apiKeyStatusMessage.isNullOrBlank()) {
            FtBanner(message = state.apiKeyStatusMessage)
        }
        if (!state.apiKeyErrorMessage.isNullOrBlank()) {
            FtBanner(message = state.apiKeyErrorMessage, isError = true)
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FtButton(
                label = if (state.isVerifying) "Validating…" else "Validate & Save",
                onClick = { onValidateAndSaveApiKey(keyDraft) },
                enabled = !state.isVerifying,
            )
            FtOutlinedButton(
                label = "Save Without Check",
                onClick = { onSaveApiKey(keyDraft) },
                enabled = !state.isVerifying,
            )
            FtOutlinedButton(
                label = "Use Anonymous",
                onClick = onClearApiKey,
                enabled = !state.isVerifying,
            )
        }
        state.verifiedQuota?.let { quota ->
            FtQuotaSummaryCard(quota = quota)
        }
    }
}
