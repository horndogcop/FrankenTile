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
import net.hordeslop.frankentile.ui.design.AboutFrankenTileDetails
import net.hordeslop.frankentile.ui.design.FtBanner
import net.hordeslop.frankentile.ui.design.FtButton
import net.hordeslop.frankentile.ui.design.FtConfirmDialog
import net.hordeslop.frankentile.ui.design.FtKeyValueRow
import net.hordeslop.frankentile.ui.design.FtLabeledField
import net.hordeslop.frankentile.ui.design.FtOptionRow
import net.hordeslop.frankentile.ui.design.FtOutlinedButton
import net.hordeslop.frankentile.ui.design.FtProgressBar
import net.hordeslop.frankentile.ui.design.FtQuotaSummaryCard
import net.hordeslop.frankentile.ui.design.FtSurfaceCard
import androidx.compose.foundation.background
import net.hordeslop.frankentile.ui.design.FtSwitchRow
import net.hordeslop.frankentile.ui.design.FtTabBar
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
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
        WorkersAndConcurrencySettingsCard(
            settings = s,
            onUpdateSettings = onUpdateSettings,
        )
    }

    val defaultsCard: @Composable () -> Unit = {
        AppearanceAndDefaultsSettingsCard(
            settings = s,
            state = state,
            showAppearanceControls = true,
            onUpdateSettings = onUpdateSettings,
            onPickCustomDirectory = onPickCustomDirectory,
            onClearCustomDirectory = onClearCustomDirectory,
        )
    }

    val endpointCard: @Composable () -> Unit = {
        EndpointSettingsCard(
            initialBaseUrl = s.hordeBaseUrl,
            onSaveBaseUrl = onSaveBaseUrl,
        )
    }

    val cacheCard: @Composable () -> Unit = {
        CacheManagementSettingsCard(
            cacheBytes = state.cacheBytes,
            onRefreshCacheSize = onRefreshCacheSize,
            onPurgeUnusedCache = onPurgeUnusedCache,
            onClearAllCache = { confirmClearCache = true },
        )
    }

    val aboutCard: @Composable () -> Unit = {
        FtSurfaceCard(
            title = "About FrankenTile",
            subtitle = "100% client-side tiled image upscaler for AI Horde.",
        ) {
            AboutFrankenTileDetails(showBrandHeader = false)
        }
    }

    if (usePropertySheet) {
        val tabs = listOf("Appearance & Defaults", "Workers & Network", "Storage & Cache", "API Key")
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
                        else -> apiKeyCard()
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
