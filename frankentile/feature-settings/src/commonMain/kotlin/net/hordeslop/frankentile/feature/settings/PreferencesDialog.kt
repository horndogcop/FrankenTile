// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.ui.design.FtBanner
import net.hordeslop.frankentile.ui.design.FtButton
import net.hordeslop.frankentile.ui.design.FtConfirmDialog
import net.hordeslop.frankentile.ui.design.FtDialogFrame
import net.hordeslop.frankentile.ui.design.FtTabBar
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.win32RaisedBevel

/**
 * Authentic Win32 modal property sheet dialog housing remaining configuration options
 * (workers, concurrency, polling, endpoint URL, storage, cache, and API key) while
 * quick toggles (Theme, Style, Layout, Tabbed Editor, Pin Controls) live directly
 * inside the Win32 `View` drop-down menu.
 *
 * About FrankenTile details are omitted from this dialog per Issue #157 and live
 * exclusively under `Help -> About FrankenTile…`.
 */
@Composable
fun PreferencesDialog(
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
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val skin = LocalFrankenTileSkin.current
    val tabs = remember { listOf("Workers & Network", "Storage & Cache", "API Key & Account") }
    var selectedTab by remember { mutableIntStateOf(0) }
    var keyDraft by remember(state.apiKeyInput) { mutableStateOf(state.apiKeyInput) }
    var confirmClearCache by remember { mutableStateOf(false) }

    FtDialogFrame(
        title = "Preferences",
        icon = skin.icons.settings,
        onDismissRequest = onDismiss,
        modifier = modifier.testTag("win32_preferences_dialog"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp),
            verticalArrangement = Arrangement.spacedBy(skin.metrics.controlGap),
        ) {
            if (!state.statusMessage.isNullOrBlank()) FtBanner(message = state.statusMessage)
            if (!state.errorMessage.isNullOrBlank()) FtBanner(message = state.errorMessage, isError = true)

            FtTabBar(
                selectedIndex = selectedTab,
                tabs = tabs,
                onSelectTab = { selectedTab = it },
                modifier = Modifier.fillMaxWidth(),
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(skin.palette.surface)
                    .then(
                        if (skin.capabilities.usesBeveledBorders) {
                            Modifier.win32RaisedBevel(skin.palette)
                        } else {
                            Modifier
                        },
                    )
                    .padding(skin.metrics.cardPadding)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(skin.metrics.sectionGap),
            ) {
                when (selectedTab) {
                    0 -> {
                        WorkersAndConcurrencySettingsCard(
                            settings = state.settings,
                            onUpdateSettings = onUpdateSettings,
                        )
                        EndpointSettingsCard(
                            initialBaseUrl = state.settings.hordeBaseUrl,
                            onSaveBaseUrl = onSaveBaseUrl,
                        )
                    }
                    1 -> {
                        AppearanceAndDefaultsSettingsCard(
                            settings = state.settings,
                            state = state,
                            showAppearanceControls = false,
                            onUpdateSettings = onUpdateSettings,
                            onPickCustomDirectory = onPickCustomDirectory,
                            onClearCustomDirectory = onClearCustomDirectory,
                        )
                        CacheManagementSettingsCard(
                            cacheBytes = state.cacheBytes,
                            onRefreshCacheSize = onRefreshCacheSize,
                            onPurgeUnusedCache = onPurgeUnusedCache,
                            onClearAllCache = { confirmClearCache = true },
                        )
                    }
                    2 -> {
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
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                FtButton(
                    label = "OK",
                    onClick = onDismiss,
                    modifier = Modifier.widthIn(min = 84.dp),
                )
            }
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
