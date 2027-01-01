// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.feature.editor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.horde.HordeModelCompatibility
import net.hordeslop.frankentile.core.model.AlchemistExtraForm
import net.hordeslop.frankentile.core.model.AlchemistUpscaler
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.ColorMatchMode
import net.hordeslop.frankentile.core.model.DryRunEstimate
import net.hordeslop.frankentile.core.model.EdgePaddingMode
import net.hordeslop.frankentile.core.model.FeatherCurve
import net.hordeslop.frankentile.core.model.HordeModelInfo
import net.hordeslop.frankentile.core.model.TileConfig
import net.hordeslop.frankentile.core.model.UploadFormat
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.maxPlannableTileSize
import net.hordeslop.frankentile.core.model.validateOverlapInput
import net.hordeslop.frankentile.core.model.validateTileSizeInput
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.ui.design.FtBanner
import net.hordeslop.frankentile.ui.design.FtDropdownSelector
import net.hordeslop.frankentile.ui.design.FtLabeledField
import net.hordeslop.frankentile.ui.design.FtOptionRow
import net.hordeslop.frankentile.ui.design.OptionPresentation
import net.hordeslop.frankentile.ui.design.FtOutlinedButton
import net.hordeslop.frankentile.ui.design.FtSectionHeader
import net.hordeslop.frankentile.ui.design.FtSlider
import net.hordeslop.frankentile.ui.design.FtSliderNumericField
import net.hordeslop.frankentile.ui.design.FtSurfaceCard
import net.hordeslop.frankentile.ui.design.FtSwitchRow
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.displayLabel
import net.hordeslop.frankentile.ui.design.formatDecimal
import net.hordeslop.frankentile.ui.design.formatScaleFactor
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
internal fun ModeConfigCard(
    job: JobRecord,
    availableModels: List<HordeModelInfo>,
    isLoadingModels: Boolean,
    dryRunEstimate: DryRunEstimate?,
    onUpdateMode: (UpscaleModeConfig) -> Unit,
    onEstimateCost: (UpscaleModeConfig.Img2Img) -> Unit,
    onFetchModels: () -> Unit,
    onClearPreUpscaleCache: () -> Unit = {},
) {
    val isAlchemist = job.mode is UpscaleModeConfig.Alchemist

    FtSurfaceCard(
        title = "Upscale Mode",
        subtitle = if (isAlchemist) {
            "Alchemist (/interrogate/async) — direct upscaler models, up to 3072×3072 px."
        } else {
            "Img2Img (/generate/async) — prompt-guided detail, up to 2048×2048 input per tile."
        },
    ) {

        FtOptionRow(
            label = "Pipeline",
            options = listOf("Alchemist", "Img2Img"),
            selected = if (isAlchemist) "Alchemist" else "Img2Img",
            optionLabel = { it },
            presentation = OptionPresentation.RADIO,
            onSelect = { choice ->
                if (choice == "Alchemist" && !isAlchemist) {
                    onUpdateMode(UpscaleModeConfig.Alchemist())
                } else if (choice == "Img2Img" && isAlchemist) {
                    onUpdateMode(UpscaleModeConfig.Img2Img())
                }
            },
        )

        when (val mode = job.mode) {
            is UpscaleModeConfig.Alchemist -> {
                var targetScaleDraft by remember(job.id) {
                    mutableStateOf(
                        mode.targetScaleFactor?.let { formatScaleFactor(it).removeSuffix("×") }.orEmpty(),
                    )
                }
                LaunchedEffect(mode.targetScaleFactor) {
                    val external = mode.targetScaleFactor
                    val parsedDraft = targetScaleDraft.trim().toDoubleOrNull()
                    val inSync = (external == null && targetScaleDraft.isBlank()) ||
                        (external != null && parsedDraft != null && abs(parsedDraft - external) < 1e-4)
                    if (!inSync) {
                        targetScaleDraft = external?.let { formatScaleFactor(it).removeSuffix("×") }.orEmpty()
                    }
                }
                val alchemistScaleOptions = remember {
                    listOf<Double?>(null, 0.5, 1.0, 1.25, 1.5, 1.75, 2.0, 2.5, 3.0, 4.0)
                }

                FtDropdownSelector(
                    label = "Alchemist Upscaler",
                    options = AlchemistUpscaler.entries,
                    selected = mode.upscaler,
                    optionLabel = { "${it.apiName} (${it.scaleFactor}×)" },
                    onSelect = { onUpdateMode(mode.copy(upscaler = it)) },
                )

                val currentTarget = mode.targetScaleFactor
                FtOptionRow(
                    label = "Target Output Scale (optional)",
                    options = alchemistScaleOptions,
                    presentation = OptionPresentation.TOGGLE_BUTTONS,
                    selected = alchemistScaleOptions.firstOrNull { opt ->
                        if (opt == null) currentTarget == null
                        else currentTarget != null && abs(opt - currentTarget) < 1e-4
                    },
                    optionLabel = { it?.let(::formatScaleFactor) ?: "Native (${mode.upscaler.scaleFactor}×)" },
                    onSelect = { chosen ->
                        targetScaleDraft = chosen?.let { formatScaleFactor(it).removeSuffix("×") }.orEmpty()
                        onUpdateMode(mode.copy(targetScaleFactor = chosen))
                    },
                )

                val alchScaleInvalid = targetScaleDraft.isNotBlank() &&
                    (targetScaleDraft.toDoubleOrNull()?.let { !it.isFinite() || it !in AppSettings.MIN_SCALE_FACTOR..AppSettings.MAX_SCALE_FACTOR } != false)
                FtLabeledField(
                    label = "Custom output scale (blank = native ${mode.upscaler.scaleFactor}×)",
                    value = targetScaleDraft,
                    onValueChange = { raw ->
                        targetScaleDraft = raw
                        val trimmed = raw.trim()
                        if (trimmed.isEmpty()) {
                            onUpdateMode(mode.copy(targetScaleFactor = null))
                        } else {
                            val parsed = trimmed.toDoubleOrNull()
                            if (parsed != null && parsed.isFinite() && parsed in AppSettings.MIN_SCALE_FACTOR..AppSettings.MAX_SCALE_FACTOR) {
                                onUpdateMode(mode.copy(targetScaleFactor = parsed))
                            }
                        }
                    },
                    placeholder = "e.g. 1.5, 2.5, 3.0",
                    keyboardType = KeyboardType.Decimal,
                    isError = alchScaleInvalid,
                    supportingText = if (alchScaleInvalid) {
                        "Enter a number between ${AppSettings.MIN_SCALE_FACTOR} and ${AppSettings.MAX_SCALE_FACTOR}, or leave blank for native scale."
                    } else null,
                )

                AlchemistExtraFormsChecklist(
                    title = "Optional Post-Processing Forms",
                    selectedForms = mode.extraForms,
                    onUpdateForms = { next -> onUpdateMode(mode.copy(extraForms = next)) },
                )
            }

            is UpscaleModeConfig.Img2Img -> {
                var prompt by remember(job.id) { mutableStateOf(mode.prompt) }
                var negPrompt by remember(job.id) { mutableStateOf(mode.negativePrompt) }
                var sharedSeed by remember(job.id) { mutableStateOf(mode.sharedSeed) }
                var stepsText by remember(job.id) { mutableStateOf(mode.steps.toString()) }
                var cfgText by remember(job.id) { mutableStateOf(formatDecimal(mode.cfgScale.toDouble(), 1)) }

                var promptFocused by remember(job.id) { mutableStateOf(false) }
                var negPromptFocused by remember(job.id) { mutableStateOf(false) }
                var sharedSeedFocused by remember(job.id) { mutableStateOf(false) }
                var stepsFocused by remember(job.id) { mutableStateOf(false) }
                var cfgFocused by remember(job.id) { mutableStateOf(false) }

                LaunchedEffect(mode.prompt, promptFocused) {
                    if (!promptFocused && prompt != mode.prompt) {
                        prompt = mode.prompt
                    }
                }
                LaunchedEffect(mode.negativePrompt, negPromptFocused) {
                    if (!negPromptFocused && negPrompt != mode.negativePrompt) {
                        negPrompt = mode.negativePrompt
                    }
                }
                LaunchedEffect(mode.sharedSeed, sharedSeedFocused) {
                    if (!sharedSeedFocused && sharedSeed.trim() != mode.sharedSeed) {
                        sharedSeed = mode.sharedSeed
                    }
                }
                LaunchedEffect(mode.steps, stepsFocused) {
                    if (!stepsFocused && stepsText.trim().toIntOrNull() != mode.steps) {
                        stepsText = mode.steps.toString()
                    }
                }
                LaunchedEffect(mode.cfgScale, cfgFocused) {
                    val parsedCfg = cfgText.trim().toFloatOrNull()
                    if (!cfgFocused && (parsedCfg == null || abs(parsedCfg - mode.cfgScale) >= 1e-4f)) {
                        cfgText = formatDecimal(mode.cfgScale.toDouble(), 1)
                    }
                }

                val selectedModelInfo = remember(availableModels, mode.model) {
                    availableModels.firstOrNull { it.name == mode.model }
                }

                SearchableI2iModelDropdown(
                    selectedModelName = mode.model,
                    allModels = availableModels,
                    isLoadingModels = isLoadingModels,
                    onSelectModel = { picked ->
                        val cleaned = picked.trim().ifEmpty { "stable_diffusion" }
                        onUpdateMode(mode.copy(model = cleaned))
                    },
                )

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FtOutlinedButton(
                        label = if (isLoadingModels) "Loading Models…" else "Refresh Models",
                        onClick = onFetchModels,
                        enabled = !isLoadingModels,
                    )
                    FtOutlinedButton(label = "Estimate Kudos", onClick = { onEstimateCost(mode) })
                }

                val keepDisabled = LocalFrankenTileSkin.current.capabilities.keepDisabledActionsVisible
                val compatibleModel = selectedModelInfo?.takeIf { it.supportsImg2Img && !it.inpaintingOnly }
                val compatibilityIssues = compatibleModel
                    ?.let { HordeModelCompatibility.checkCompatibilityIssues(mode, it) }
                    .orEmpty()
                if (selectedModelInfo != null && compatibleModel == null) {
                    FtBanner(
                        message = "'${selectedModelInfo.name}' does not support maskless img2img on AI Horde. Select an i2i-compatible model.",
                        isError = true,
                    )
                } else if (compatibleModel != null) {
                    val reqSummary = HordeModelCompatibility.formatRequirementsSummary(compatibleModel.requirements)
                    if (reqSummary != null) {
                        Text(
                            text = "Model restrictions: $reqSummary",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (compatibilityIssues.isNotEmpty()) {
                        FtBanner(message = compatibilityIssues.joinToString(" "))
                    }
                }
                val canApplyLimits = compatibleModel != null && compatibilityIssues.isNotEmpty()
                if (canApplyLimits || keepDisabled) {
                    FtOutlinedButton(
                        label = "Apply Model Limits",
                        enabled = canApplyLimits,
                        onClick = {
                            val targetModel = compatibleModel ?: return@FtOutlinedButton
                            val clamped = HordeModelCompatibility.clampToModelRequirements(mode, targetModel)
                            stepsText = clamped.steps.toString()
                            cfgText = formatDecimal(clamped.cfgScale.toDouble(), 1)
                            onUpdateMode(clamped)
                        },
                    )
                }

                FtLabeledField(
                    label = "Prompt",
                    value = prompt,
                    onValueChange = {
                        prompt = it
                        onUpdateMode(mode.copy(prompt = it))
                    },
                    placeholder = "high detail, sharp focus, faithful texture",
                    singleLine = false,
                    modifier = Modifier.onFocusChanged { promptFocused = it.hasFocus },
                )
                if (prompt.isBlank()) {
                    Text(
                        text = "Leaving prompt blank submits '###' so AI Horde workers preserve image details without prompt guidance.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FtLabeledField(
                    label = "Negative prompt",
                    value = negPrompt,
                    onValueChange = {
                        negPrompt = it
                        onUpdateMode(mode.copy(negativePrompt = it))
                    },
                    placeholder = "blur, haze, low quality (appended after '###')",
                    singleLine = false,
                    modifier = Modifier.onFocusChanged { negPromptFocused = it.hasFocus },
                )

                Text(
                    text = "Denoising strength: ${formatDecimal(mode.denoisingStrength.toDouble(), 2)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FtSlider(
                    value = mode.denoisingStrength,
                    onValueChange = { raw ->
                        val snapped = ((raw * 20f).roundToInt() / 20f).coerceIn(0.05f, 0.95f)
                        onUpdateMode(mode.copy(denoisingStrength = snapped))
                    },
                    valueRange = 0.05f..0.95f,
                    steps = 17,
                    modifier = Modifier.semantics {
                        contentDescription = "Denoising strength"
                        stateDescription = formatDecimal(mode.denoisingStrength.toDouble(), 2)
                    },
                )

                val stepsInvalid = stepsText.trim().toIntOrNull()?.let { it !in 1..150 } != false
                val cfgInvalid = cfgText.trim().toFloatOrNull()?.let { !it.isFinite() || it !in 1f..30f } != false
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FtLabeledField(
                        label = "Steps",
                        value = stepsText,
                        onValueChange = {
                            stepsText = it
                            val parsed = it.trim().toIntOrNull()
                            if (parsed != null && parsed in 1..150) {
                                onUpdateMode(mode.copy(steps = parsed))
                            }
                        },
                        keyboardType = KeyboardType.Number,
                        isError = stepsInvalid,
                        supportingText = if (stepsInvalid) "1–150" else null,
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { stepsFocused = it.hasFocus },
                    )
                    FtLabeledField(
                        label = "CFG Scale",
                        value = cfgText,
                        onValueChange = {
                            cfgText = it
                            val parsed = it.trim().toFloatOrNull()
                            if (parsed != null && parsed.isFinite() && parsed in 1f..30f) {
                                onUpdateMode(mode.copy(cfgScale = parsed))
                            }
                        },
                        keyboardType = KeyboardType.Decimal,
                        isError = cfgInvalid,
                        supportingText = if (cfgInvalid) "1.0–30.0" else null,
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { cfgFocused = it.hasFocus },
                    )
                }

                var scaleDraft by remember(job.id) {
                    mutableStateOf(formatScaleFactor(mode.inlineUpscaleFactor).removeSuffix("×"))
                }
                LaunchedEffect(mode.inlineUpscaleFactor) {
                    val parsedDraft = scaleDraft.trim().toDoubleOrNull()
                    if (parsedDraft == null || abs(parsedDraft - mode.inlineUpscaleFactor) >= 1e-4) {
                        scaleDraft = formatScaleFactor(mode.inlineUpscaleFactor).removeSuffix("×")
                    }
                }
                val scaleOptions = remember { listOf(0.5, 1.0, 1.25, 1.5, 1.75, 2.0, 2.5, 3.0, 4.0) }
                val scaleInvalid = scaleDraft.trim().toDoubleOrNull()
                    ?.let { !it.isFinite() || it !in AppSettings.MIN_SCALE_FACTOR..AppSettings.MAX_SCALE_FACTOR } != false

                FtOptionRow(
                    label = "Output Scale Factor",
                    options = scaleOptions,
                    presentation = OptionPresentation.TOGGLE_BUTTONS,
                    selected = scaleOptions.firstOrNull { abs(it - mode.inlineUpscaleFactor) < 1e-4 } ?: -1.0,
                    optionLabel = ::formatScaleFactor,
                    onSelect = { chosen ->
                        scaleDraft = formatScaleFactor(chosen).removeSuffix("×")
                        onUpdateMode(mode.copy(inlineUpscaleFactor = chosen))
                    },
                )
                FtLabeledField(
                    label = "Custom scale (${AppSettings.MIN_SCALE_FACTOR}–${AppSettings.MAX_SCALE_FACTOR})",
                    value = scaleDraft,
                    onValueChange = { raw ->
                        scaleDraft = raw
                        val parsed = raw.trim().toDoubleOrNull()
                        if (parsed != null && parsed.isFinite() && parsed in AppSettings.MIN_SCALE_FACTOR..AppSettings.MAX_SCALE_FACTOR) {
                            onUpdateMode(mode.copy(inlineUpscaleFactor = parsed))
                        }
                    },
                    placeholder = "e.g. 1.5, 2.25, 3.0",
                    keyboardType = KeyboardType.Decimal,
                    isError = scaleInvalid,
                    supportingText = if (scaleInvalid) {
                        "Enter a number between ${AppSettings.MIN_SCALE_FACTOR} and ${AppSettings.MAX_SCALE_FACTOR}."
                    } else null,
                )
                if (!scaleInvalid) {
                    Text(
                        text = "Output ${job.plan.outputWidth}×${job.plan.outputHeight} px · tiles edge-padded to multiples of 64 and cropped cleanly after img2img.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                PreUpscaleAndSharpenSection(
                    job = job,
                    mode = mode,
                    onUpdateMode = { onUpdateMode(it) },
                    onClearPreUpscaleCache = onClearPreUpscaleCache,
                )

                FtSectionHeader(
                    title = "Hires Fix & Inline Upscaler",
                    subtitle = "AI Horde worker-side 2-pass refinement (hires_fix) and optional post_processing upscaler.",
                )

                FtSwitchRow(
                    label = "Enable hires_fix",
                    description = "Runs diffusion at base resolution before upscaling to tile target. Increases kudos cost and requires workers with hires_fix support.",
                    checked = mode.hiresFix,
                    onCheckedChange = { enabled -> onUpdateMode(mode.copy(hiresFix = enabled)) },
                )

                if (mode.hiresFix) {
                    FtBanner(
                        message = "hires_fix adds a second diffusion pass inside the worker (higher kudos cost; best when requested tile output exceeds model native resolution).",
                    )
                    FtSwitchRow(
                        label = "Custom hires_fix denoising strength",
                        description = "Override the worker's default second-pass denoising strength (0.05–1.00).",
                        checked = mode.hiresFixDenoisingStrength != null,
                        onCheckedChange = { custom ->
                            val nextStrength = if (custom) (mode.hiresFixDenoisingStrength ?: 0.45f) else null
                            onUpdateMode(mode.copy(hiresFixDenoisingStrength = nextStrength))
                        },
                    )
                    val strength = mode.hiresFixDenoisingStrength
                    if (strength != null) {
                        Text(
                            text = "Hires fix denoising strength: ${formatDecimal(strength.toDouble(), 2)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val hiresSteps = (((UpscaleModeConfig.Img2Img.MAX_HIRES_FIX_DENOISING_STRENGTH - 0.05f) * 20f).roundToInt() - 1).coerceAtLeast(0)
                        FtSlider(
                            value = strength,
                            onValueChange = { raw ->
                                val snapped = ((raw * 20f).roundToInt() / 20f).coerceIn(
                                    0.05f,
                                    UpscaleModeConfig.Img2Img.MAX_HIRES_FIX_DENOISING_STRENGTH,
                                )
                                onUpdateMode(mode.copy(hiresFixDenoisingStrength = snapped))
                            },
                            valueRange = 0.05f..UpscaleModeConfig.Img2Img.MAX_HIRES_FIX_DENOISING_STRENGTH,
                            steps = hiresSteps,
                            modifier = Modifier.semantics {
                                contentDescription = "Hires fix denoising strength"
                                stateDescription = formatDecimal(strength.toDouble(), 2)
                            },
                        )
                    }
                }

                val inlineUpscalerOptions = remember { listOf<AlchemistUpscaler?>(null) + AlchemistUpscaler.entries }
                FtDropdownSelector(
                    label = "Inline Upscaler (post_processing)",
                    options = inlineUpscalerOptions,
                    selected = mode.inlineUpscaler,
                    optionLabel = { it?.let { upscaler -> "${upscaler.apiName} (${upscaler.scaleFactor}×)" } ?: "None" },
                    onSelect = { chosen -> onUpdateMode(mode.copy(inlineUpscaler = chosen)) },
                )
                val selectedInlineUpscaler = mode.inlineUpscaler
                if (selectedInlineUpscaler != null) {
                    Text(
                        text = "Worker applies ${selectedInlineUpscaler.apiName} in post_processing after img2img diffusion (increases kudos cost; returned pixels are reconciled to tile target dimensions).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                FtSwitchRow(
                    label = "Use shared seed across tiles",
                    checked = mode.useSharedSeed,
                    onCheckedChange = { onUpdateMode(mode.copy(useSharedSeed = it)) },
                )
                if (mode.useSharedSeed) {
                    FtLabeledField(
                        label = "Shared seed (blank = random)",
                        value = sharedSeed,
                        onValueChange = {
                            sharedSeed = it
                            onUpdateMode(mode.copy(sharedSeed = it.trim()))
                        },
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.onFocusChanged { sharedSeedFocused = it.hasFocus },
                    )
                }

                FtSwitchRow(
                    label = "Allow NSFW",
                    description = "Permits unfiltered generation on AI Horde (mutually exclusive with Censor NSFW).",
                    checked = mode.nsfw,
                    onCheckedChange = { enabled -> onUpdateMode(mode.withNsfw(enabled)) },
                )
                FtSwitchRow(
                    label = "Censor NSFW",
                    description = "Requests server-side censoring of NSFW outputs (mutually exclusive with Allow NSFW).",
                    checked = mode.censorNsfw,
                    onCheckedChange = { enabled -> onUpdateMode(mode.withCensorNsfw(enabled)) },
                )

                if (dryRunEstimate != null) {
                    val tileCount = dryRunEstimate.tileCount.coerceAtLeast(1)
                    val totalKudos = dryRunEstimate.kudos * tileCount
                    val kudosSummary = if (tileCount > 1) {
                        "${formatDecimal(dryRunEstimate.kudos, 2)} kudos/tile × $tileCount tiles (~${formatDecimal(totalKudos, 2)} total)"
                    } else {
                        "${formatDecimal(dryRunEstimate.kudos, 2)} kudos (1 tile)"
                    }
                    val resplitNote = if (dryRunEstimate.resplitApplied) {
                        val capNote = dryRunEstimate.workerMaxDimension?.let { " · worker cap $it px" } ?: ""
                        " · Pass-2 auto re-split$capNote"
                    } else {
                        ""
                    }
                    FtBanner(
                        message = "Dry-run estimate: $kudosSummary" +
                            (dryRunEstimate.resolvedModel?.let { " · model $it" } ?: "") +
                            if (dryRunEstimate.resolvedWidth != null && dryRunEstimate.resolvedHeight != null) {
                                " · ${dryRunEstimate.resolvedWidth}×${dryRunEstimate.resolvedHeight} px"
                            } else {
                                ""
                            } +
                            resplitNote,
                    )
                }
            }
        }
    }
}

@Composable
internal fun TilingConfigCard(
    job: JobRecord,
    onUpdateTileConfig: (TileConfig) -> Unit,
    tileSizeDraft: String,
    onTileSizeDraftChange: (String) -> Unit,
    overlapDraft: String,
    onOverlapDraftChange: (String) -> Unit,
) {
    val cfg = job.plan.config
    val sampleTile = job.plan.tiles.firstOrNull()
    val actualTileLabel = if (sampleTile != null) {
        " · ${sampleTile.srcWidth}×${sampleTile.srcHeight} px"
    } else {
        ""
    }

    FtSurfaceCard(
        title = "Tiling & Stitching",
        subtitle = "${job.plan.cols} × ${job.plan.rows} = ${job.plan.totalTiles} tile(s)$actualTileLabel · overlap ${cfg.overlap} px",
    ) {

        val tileSliderMin = 256.coerceAtMost(maxPlannableTileSize(job.mode))
        val tileSliderMax = maxPlannableTileSize(job.mode).coerceAtLeast(tileSliderMin)
        val tileSnapStops = remember(tileSliderMin, tileSliderMax) {
            buildList {
                var v = tileSliderMin
                while (v < tileSliderMax) {
                    add(v.toFloat())
                    v += 64
                }
                add(tileSliderMax.toFloat())
            }
        }
        val tileSteps = if (tileSliderMax > tileSliderMin && (tileSliderMax - tileSliderMin) % 64 == 0) {
            ((tileSliderMax - tileSliderMin) / 64 - 1).coerceAtLeast(0)
        } else {
            0
        }
        val tilePresets = remember(tileSliderMax) {
            listOf(256, 512, 768, 1024, 1280, 1536).filter { it <= tileSliderMax }
        }
        val tileSizeFeedback = validateTileSizeInput(tileSizeDraft, job.mode)

        val overlapSliderMax = min(256, (cfg.tileSize / 2) - 1).coerceAtLeast(0)
        val overlapSnapStops = remember(overlapSliderMax) {
            buildList {
                var v = 0
                while (v < overlapSliderMax) {
                    add(v.toFloat())
                    v += 16
                }
                add(overlapSliderMax.toFloat())
            }
        }
        val overlapSteps = if (overlapSliderMax > 0 && overlapSliderMax % 16 == 0) {
            (overlapSliderMax / 16 - 1).coerceAtLeast(0)
        } else {
            0
        }
        val overlapPresets = remember(cfg.tileSize) {
            listOf(0, 32, 64, 96, 128, 256).filter { it < cfg.tileSize / 2 }
        }
        val overlapFeedback = validateOverlapInput(overlapDraft, cfg.tileSize)

        val applyTileSize = { size: Int ->
            val safeOverlap = min(cfg.overlap, (size / 2) - 1).coerceAtLeast(0)
            onOverlapDraftChange(safeOverlap.toString())
            onUpdateTileConfig(cfg.copy(tileSize = size, overlap = safeOverlap, featherWidthPx = safeOverlap))
        }

        FtSliderNumericField(
            label = "Max Tile Size (px)",
            valueText = tileSizeDraft,
            onValueTextChange = { raw ->
                onTileSizeDraftChange(raw)
                val check = validateTileSizeInput(raw, job.mode)
                val parsedTileSize = check.parsedValue
                if (check.isApplicable && parsedTileSize != null) {
                    applyTileSize(parsedTileSize)
                }
            },
            sliderValue = cfg.tileSize.toFloat(),
            sliderRange = tileSliderMin.toFloat()..tileSliderMax.toFloat(),
            onSliderValueChange = { raw ->
                val snapped = (((raw / 64f).roundToInt()) * 64).coerceIn(tileSliderMin, tileSliderMax)
                onTileSizeDraftChange(snapped.toString())
                applyTileSize(snapped)
            },
            feedbackSeverity = tileSizeFeedback.severity,
            feedbackMessage = tileSizeFeedback.message,
            quickPresets = tilePresets,
            selectedPreset = cfg.tileSize,
            onSelectPreset = { size ->
                onTileSizeDraftChange(size.toString())
                applyTileSize(size)
            },
            steps = tileSteps,
            snapStops = tileSnapStops,
        )

        FtSliderNumericField(
            label = "Overlap (px)",
            valueText = overlapDraft,
            onValueTextChange = { raw ->
                onOverlapDraftChange(raw)
                val check = validateOverlapInput(raw, cfg.tileSize)
                val parsedOverlap = check.parsedValue
                if (check.isApplicable && parsedOverlap != null) {
                    onUpdateTileConfig(
                        cfg.copy(
                            overlap = parsedOverlap,
                            featherWidthPx = parsedOverlap,
                        ),
                    )
                }
            },
            sliderValue = cfg.overlap.toFloat(),
            sliderRange = 0f..overlapSliderMax.toFloat(),
            onSliderValueChange = { raw ->
                val snapped = (((raw / 16f).roundToInt()) * 16).coerceIn(0, overlapSliderMax)
                onOverlapDraftChange(snapped.toString())
                onUpdateTileConfig(cfg.copy(overlap = snapped, featherWidthPx = snapped))
            },
            feedbackSeverity = overlapFeedback.severity,
            feedbackMessage = overlapFeedback.message,
            quickPresets = overlapPresets,
            selectedPreset = cfg.overlap,
            onSelectPreset = { overlap ->
                onOverlapDraftChange(overlap.toString())
                onUpdateTileConfig(cfg.copy(overlap = overlap, featherWidthPx = overlap))
            },
            steps = overlapSteps,
            snapStops = overlapSnapStops,
        )

        FtOptionRow(
            label = "Edge Padding",
            options = EdgePaddingMode.entries,
            selected = cfg.edgePaddingMode,
            optionLabel = EdgePaddingMode::displayLabel,
            onSelect = { onUpdateTileConfig(cfg.copy(edgePaddingMode = it)) },
        )

        FtOptionRow(
            label = "Feather Curve",
            options = FeatherCurve.entries,
            selected = cfg.featherCurve,
            optionLabel = FeatherCurve::displayLabel,
            onSelect = { onUpdateTileConfig(cfg.copy(featherCurve = it)) },
        )

        FtOptionRow(
            label = "Color Matching (source-anchored)",
            options = ColorMatchMode.entries,
            selected = cfg.colorMatchMode,
            optionLabel = ColorMatchMode::displayLabel,
            onSelect = { onUpdateTileConfig(cfg.copy(colorMatchMode = it)) },
        )

        FtOptionRow(
            label = "Upload Format",
            options = UploadFormat.entries,
            selected = cfg.uploadFormat,
            optionLabel = { it.name },
            onSelect = { onUpdateTileConfig(cfg.copy(uploadFormat = it)) },
        )

        FtSwitchRow(
            label = "Strip RGB where alpha == 0",
            description = "Prevents lossy WebP color bleed around transparent edges on upload.",
            checked = cfg.stripTransparentRgb,
            onCheckedChange = { onUpdateTileConfig(cfg.copy(stripTransparentRgb = it)) },
        )
    }
}

@Composable
internal fun AlchemistExtraFormsChecklist(
    title: String,
    selectedForms: List<AlchemistExtraForm>,
    onUpdateForms: (List<AlchemistExtraForm>) -> Unit,
) {
    val compactCheckboxes = LocalFrankenTileSkin.current.capabilities.usesCheckboxForSwitch
    Column(verticalArrangement = Arrangement.spacedBy(if (compactCheckboxes) 1.dp else 4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        for (form in AlchemistExtraForm.entries) {
            val enabled = form in selectedForms
            FtSwitchRow(
                label = form.apiName,
                checked = enabled,
                onCheckedChange = { checked ->
                    val next = if (checked) {
                        (selectedForms + form).distinct()
                    } else {
                        selectedForms - form
                    }
                    onUpdateForms(next)
                },
            )
        }
    }
}
