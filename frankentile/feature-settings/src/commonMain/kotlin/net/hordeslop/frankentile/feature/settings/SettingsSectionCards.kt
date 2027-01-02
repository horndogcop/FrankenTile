// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.CURATED_SEED_COLORS
import net.hordeslop.frankentile.core.model.ContrastLevel
import net.hordeslop.frankentile.core.model.EditorColumnLayout
import net.hordeslop.frankentile.core.model.ExportFormat
import net.hordeslop.frankentile.core.model.MaterialPaletteVariant
import net.hordeslop.frankentile.core.model.NavigationLayoutMode
import net.hordeslop.frankentile.core.model.SaveLocationMode
import net.hordeslop.frankentile.core.model.ThemeMode
import net.hordeslop.frankentile.core.model.UploadFormat
import net.hordeslop.frankentile.core.model.VisualStyle
import net.hordeslop.frankentile.core.model.CONCURRENT_TILES_SLIDER_STEPS
import net.hordeslop.frankentile.core.model.formatHexSeedColor
import net.hordeslop.frankentile.core.model.formatPollIntervalSeconds
import net.hordeslop.frankentile.core.model.parseHexSeedColor
import net.hordeslop.frankentile.core.model.parsePollIntervalSecondsToMs
import net.hordeslop.frankentile.core.model.validateMaxConcurrentTilesInput
import net.hordeslop.frankentile.core.platform.platformArtifactStorageDescription
import net.hordeslop.frankentile.core.platform.platformKeyStorageNote
import net.hordeslop.frankentile.ui.design.FtBanner
import net.hordeslop.frankentile.ui.design.FtButton
import net.hordeslop.frankentile.ui.design.FtDropdownSelector
import net.hordeslop.frankentile.ui.design.FtKeyValueRow
import net.hordeslop.frankentile.ui.design.FtLabeledField
import net.hordeslop.frankentile.ui.design.FtOptionRow
import net.hordeslop.frankentile.ui.design.FtOutlinedButton
import net.hordeslop.frankentile.ui.design.FtProgressBar
import net.hordeslop.frankentile.ui.design.FtQuotaSummaryCard
import net.hordeslop.frankentile.ui.design.FtSliderNumericField
import net.hordeslop.frankentile.ui.design.FtSurfaceCard
import net.hordeslop.frankentile.ui.design.FtSwitchRow
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.displayLabel
import net.hordeslop.frankentile.ui.design.formatBytes
import net.hordeslop.frankentile.ui.design.platformSupportsDynamicColor
import net.hordeslop.frankentile.ui.design.wcagContrastRatio
import kotlin.math.roundToInt

@Composable
fun ApiKeySettingsCard(
    keyDraft: String,
    onKeyDraftChange: (String) -> Unit,
    state: SettingsUiState,
    onValidateAndSaveApiKey: (String) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FtSurfaceCard(
        title = "AI Horde API Key",
        subtitle = "Enter your personal AI Horde API key or leave blank for anonymous access (0000000000). Validate to confirm your account name and kudos balance.",
        modifier = modifier,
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

@Composable
fun WorkersAndConcurrencySettingsCard(
    settings: AppSettings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    var minPollDraft by remember(settings.minPollIntervalMs) {
        mutableStateOf(formatPollIntervalSeconds(settings.minPollIntervalMs))
    }
    var maxPollDraft by remember(settings.maxPollIntervalMs) {
        mutableStateOf(formatPollIntervalSeconds(settings.maxPollIntervalMs))
    }

    FtSurfaceCard(
        title = "Workers, Concurrency & Polling",
        subtitle = "User caps layer on top of live X-RateLimit-* and Retry-After pacing.",
        modifier = modifier,
    ) {
        FtSwitchRow(
            label = "Trusted workers only",
            checked = settings.trustedWorkers,
            onCheckedChange = { checked -> onUpdateSettings { it.copy(trustedWorkers = checked) } },
        )
        FtSwitchRow(
            label = "Allow slow workers",
            checked = settings.slowWorkers,
            onCheckedChange = { checked -> onUpdateSettings { it.copy(slowWorkers = checked) } },
        )
        var concurrentDraft by remember { mutableStateOf(settings.maxConcurrentTiles.toString()) }
        LaunchedEffect(settings.maxConcurrentTiles) {
            if (concurrentDraft.trim().toIntOrNull() != settings.maxConcurrentTiles) {
                concurrentDraft = settings.maxConcurrentTiles.toString()
            }
        }
        val concurrentFeedback = validateMaxConcurrentTilesInput(concurrentDraft)
        val isWin32Skin = LocalFrankenTileSkin.current.capabilities.usesBeveledBorders
        FtSliderNumericField(
            label = "Max Concurrent Tiles",
            valueText = concurrentDraft,
            onValueTextChange = { raw ->
                concurrentDraft = raw
                val check = validateMaxConcurrentTilesInput(raw)
                val parsed = check.parsedValue
                if (check.isApplicable && parsed != null) {
                    onUpdateSettings { it.copy(maxConcurrentTiles = parsed) }
                }
            },
            sliderValue = settings.maxConcurrentTiles.toFloat()
                .coerceIn(AppSettings.MIN_CONCURRENT_TILES.toFloat(), AppSettings.MAX_CONCURRENT_TILES_SLIDER.toFloat()),
            sliderRange = AppSettings.MIN_CONCURRENT_TILES.toFloat()..AppSettings.MAX_CONCURRENT_TILES_SLIDER.toFloat(),
            onSliderValueChange = { raw ->
                val snapped = raw.roundToInt().coerceIn(AppSettings.MIN_CONCURRENT_TILES, AppSettings.MAX_CONCURRENT_TILES_SLIDER)
                concurrentDraft = snapped.toString()
                onUpdateSettings { it.copy(maxConcurrentTiles = snapped) }
            },
            unitLabel = "tiles",
            feedbackSeverity = concurrentFeedback.severity,
            feedbackMessage = concurrentFeedback.message,
            steps = CONCURRENT_TILES_SLIDER_STEPS,
            fieldWidthDp = if (isWin32Skin) 44 else 92,
        )
        FtOptionRow(
            label = "Auto-Retry Count",
            options = (0..5).toList(),
            selected = settings.autoRetryCount,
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

@Composable
fun AppearanceAndDefaultsSettingsCard(
    settings: AppSettings,
    state: SettingsUiState,
    showAppearanceControls: Boolean = true,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onPickCustomDirectory: () -> Unit = {},
    onClearCustomDirectory: () -> Unit = {},
    onToggleFullscreen: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val s = settings
    val effectiveLocation = s.saveLocationMode
        .takeIf { it in state.supportedSaveLocations }
        ?: state.supportedSaveLocations.firstOrNull()
        ?: SaveLocationMode.DOWNLOADS_SUBDIR

    FtSurfaceCard(
        title = if (showAppearanceControls) "Defaults & Appearance" else "Export & Defaults",
        modifier = modifier,
    ) {
        if (showAppearanceControls) {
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
                label = "Editor Column Layout",
                options = EditorColumnLayout.entries,
                selected = s.editorColumnLayout,
                optionLabel = EditorColumnLayout::displayLabel,
                onSelect = { cols -> onUpdateSettings { it.copy(editorColumnLayout = cols) } },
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
            if (s.visualStyle == VisualStyle.MODERN) {
                ModernMaterialPaletteControls(
                    settings = s,
                    onUpdateSettings = onUpdateSettings,
                )
            }
            FtSwitchRow(
                label = "Keep screen awake while running",
                checked = s.keepScreenAwake,
                onCheckedChange = { checked -> onUpdateSettings { it.copy(keepScreenAwake = checked) } },
            )
            if (state.supportsFullscreen) {
                FtSwitchRow(
                    label = "Fullscreen",
                    description = "Uses the browser Fullscreen API (press Esc to exit).",
                    checked = state.isFullscreen,
                    onCheckedChange = { onToggleFullscreen() },
                )
                if (!state.fullscreenError.isNullOrBlank()) {
                    FtBanner(message = state.fullscreenError, isError = true)
                }
            }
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
        }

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
                val keepDisabled = LocalFrankenTileSkin.current.capabilities.keepDisabledActionsVisible
                val hasCustomFolder = !savedUri.isNullOrBlank()
                if (hasCustomFolder || keepDisabled) {
                    FtOutlinedButton(
                        label = "Clear Folder",
                        onClick = onClearCustomDirectory,
                        enabled = hasCustomFolder,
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
        val keepDisabled = LocalFrankenTileSkin.current.capabilities.keepDisabledActionsVisible
        val hasRememberedDefaults = s.lastTileConfig != null ||
            s.lastModeConfig != null ||
            s.lastPrompt.isNotEmpty() ||
            s.lastNegativePrompt.isNotEmpty()
        if (hasRememberedDefaults || keepDisabled) {
            FtOutlinedButton(
                label = "Clear Remembered Editor Defaults",
                onClick = { onUpdateSettings { it.clearingRememberedEditorConfig() } },
                enabled = hasRememberedDefaults,
            )
        }
    }
}

@Composable
fun EndpointSettingsCard(
    initialBaseUrl: String,
    onSaveBaseUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var baseUrlDraft by remember(initialBaseUrl) { mutableStateOf(initialBaseUrl) }

    FtSurfaceCard(
        title = "AI Horde Endpoint",
        subtitle = "Must use https:// (http:// permitted only for localhost / 127.0.0.1).",
        modifier = modifier,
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

@Composable
fun CacheManagementSettingsCard(
    cacheBytes: Long,
    onRefreshCacheSize: () -> Unit,
    onPurgeUnusedCache: () -> Unit,
    onClearAllCache: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FtSurfaceCard(
        title = "Artifact Cache",
        subtitle = "Stores source images, tile checkpoints, and stitched outputs locally in ${platformArtifactStorageDescription()}.",
        modifier = modifier,
    ) {
        FtKeyValueRow("Stored Bytes", formatBytes(cacheBytes))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FtOutlinedButton(label = "Refresh Size", onClick = onRefreshCacheSize)
            FtOutlinedButton(label = "Purge Unused", onClick = onPurgeUnusedCache)
            FtOutlinedButton(label = "Clear All", onClick = onClearAllCache)
        }
    }
}

@Composable
private fun ModernMaterialPaletteControls(
    settings: AppSettings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
) {
    val skin = LocalFrankenTileSkin.current
    val supportsDynamicColor = remember { platformSupportsDynamicColor() }
    var hexDraft by remember(settings.seedColorArgb) {
        mutableStateOf(formatHexSeedColor(settings.seedColorArgb))
    }
    val parsedHex = parseHexSeedColor(hexDraft)
    val hexInvalid = hexDraft.isNotBlank() && parsedHex == null

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(skin.metrics.controlGap),
    ) {
        FtDropdownSelector(
            label = "Palette Variant",
            options = MaterialPaletteVariant.entries,
            selected = settings.materialPaletteVariant,
            optionLabel = MaterialPaletteVariant::displayLabel,
            onSelect = { variant ->
                onUpdateSettings { it.copy(materialPaletteVariant = variant) }
            },
        )
        FtOptionRow(
            label = "Contrast Level",
            options = ContrastLevel.entries,
            selected = settings.contrastLevel,
            optionLabel = ContrastLevel::displayLabel,
            onSelect = { contrast ->
                onUpdateSettings { it.copy(contrastLevel = contrast) }
            },
        )
        if (supportsDynamicColor) {
            FtSwitchRow(
                label = "Use Dynamic Color (Material You)",
                description = "Derives Modern palette accents and surfaces from your Android 12+ wallpaper.",
                checked = settings.useDynamicColor,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(useDynamicColor = enabled) }
                },
            )
        }
        if (!supportsDynamicColor || !settings.useDynamicColor) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Seed Color",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CURATED_SEED_COLORS.forEach { preset ->
                        val isSelected = (settings.seedColorArgb or 0xFF000000L) == preset.argb
                        val swatchColor = Color(preset.argb.toInt())
                        val checkColor = if (wcagContrastRatio(Color.White, swatchColor) >= wcagContrastRatio(Color.Black, swatchColor)) {
                            Color.White
                        } else {
                            Color.Black
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(swatchColor)
                                .border(
                                    width = if (isSelected) 2.5.dp else 1.dp,
                                    color = if (isSelected) skin.palette.ink else skin.palette.outline,
                                    shape = CircleShape,
                                )
                                .clickable(role = Role.RadioButton) {
                                    onUpdateSettings { it.copy(seedColorArgb = preset.argb) }
                                }
                                .semantics {
                                    contentDescription = "Seed color ${preset.name}"
                                    selected = isSelected
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = skin.icons.check,
                                    contentDescription = null,
                                    tint = checkColor,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    FtLabeledField(
                        label = "Custom Seed Hex",
                        value = hexDraft,
                        onValueChange = { hexDraft = it },
                        placeholder = "#0F766E",
                        isError = hexInvalid,
                        supportingText = if (hexInvalid) "Use #RRGGBB hex format." else null,
                        modifier = Modifier.weight(1f),
                    )
                    FtOutlinedButton(
                        label = "Apply",
                        enabled = parsedHex != null && parsedHex != (settings.seedColorArgb or 0xFF000000L),
                        onClick = {
                            val argb = parsedHex ?: return@FtOutlinedButton
                            hexDraft = formatHexSeedColor(argb)
                            onUpdateSettings { it.copy(seedColorArgb = argb) }
                        },
                    )
                }
            }
        }
    }
}

