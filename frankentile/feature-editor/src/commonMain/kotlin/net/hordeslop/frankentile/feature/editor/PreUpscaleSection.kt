// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.feature.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.imaging.PreUpscalePipeline
import net.hordeslop.frankentile.core.model.AlchemistExtraForm
import net.hordeslop.frankentile.core.model.AlchemistUpscaler
import net.hordeslop.frankentile.core.model.LocalResizeFilter
import net.hordeslop.frankentile.core.model.PreUpscaleConfig
import net.hordeslop.frankentile.core.model.ScaleMismatchStrategy
import net.hordeslop.frankentile.core.model.UnsharpMaskConfig
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.preUpscaleCacheKey
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.ui.design.FtBanner
import net.hordeslop.frankentile.ui.design.FtOptionRow
import net.hordeslop.frankentile.ui.design.FtOutlinedButton
import net.hordeslop.frankentile.ui.design.FtSectionHeader
import net.hordeslop.frankentile.ui.design.FtSlider
import net.hordeslop.frankentile.ui.design.FtSwitchRow
import net.hordeslop.frankentile.ui.design.descriptionText
import net.hordeslop.frankentile.ui.design.displayLabel
import net.hordeslop.frankentile.ui.design.formatDecimal
import net.hordeslop.frankentile.ui.design.formatScaleFactor
import kotlin.math.roundToInt

private enum class PreUpscaleCategory(val label: String) {
    NONE("None (Latent)"),
    LOCAL("Local"),
    REMOTE_ALCHEMIST("Remote (Alchemist)"),
}

@Composable
internal fun PreUpscaleAndSharpenSection(
    job: JobRecord,
    mode: UpscaleModeConfig.Img2Img,
    onUpdateMode: (UpscaleModeConfig.Img2Img) -> Unit,
    onClearPreUpscaleCache: () -> Unit,
) {
    val pre = mode.preUpscale
    val category = when (pre) {
        PreUpscaleConfig.None -> PreUpscaleCategory.NONE
        is PreUpscaleConfig.Local -> PreUpscaleCategory.LOCAL
        is PreUpscaleConfig.RemoteAlchemist -> PreUpscaleCategory.REMOTE_ALCHEMIST
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FtSectionHeader(
            title = "Pre-Img2Img Upscale",
            subtitle = "Upscale tiles cleanly before Pass 2 (img2img) so AI Horde enhances real detail instead of blurry latents.",
        )

        FtOptionRow(
            label = "Pre-Upscale Method",
            options = PreUpscaleCategory.entries,
            selected = category,
            optionLabel = { it.label },
            onSelect = { chosen ->
                val nextPre = when (chosen) {
                    PreUpscaleCategory.NONE -> PreUpscaleConfig.None
                    PreUpscaleCategory.LOCAL -> (pre as? PreUpscaleConfig.Local) ?: PreUpscaleConfig.Local()
                    PreUpscaleCategory.REMOTE_ALCHEMIST ->
                        (pre as? PreUpscaleConfig.RemoteAlchemist) ?: PreUpscaleConfig.RemoteAlchemist()
                }
                onUpdateMode(mode.copy(preUpscale = nextPre))
            },
        )

        when (pre) {
            PreUpscaleConfig.None -> {
                Text(
                    text = "Pass 1 skipped — AI Horde will perform latent resizing directly on the uploaded tiles.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            is PreUpscaleConfig.Local -> {
                FtOptionRow(
                    label = "Local Resampling Filter",
                    options = LocalResizeFilter.entries,
                    selected = pre.filter,
                    optionLabel = { filter ->
                        if (filter.supportedFactors.size == 1) {
                            "${filter.displayName} (exact ${filter.supportedFactors.single()}×)"
                        } else {
                            filter.displayName
                        }
                    },
                    onSelect = { chosen ->
                        val clampedScale = PreUpscalePipeline.effectivePixelArtFactor(chosen, pre.pixelArtScale)
                        onUpdateMode(
                            mode.copy(
                                preUpscale = pre.copy(
                                    filter = chosen,
                                    pixelArtScale = clampedScale.coerceIn(2, 6),
                                ),
                            ),
                        )
                    },
                )

                Text(
                    text = "All 12 filters run identically offline in premultiplied linear RGB. Exact target matches use 64 px edge padding with zero resampling; NoHalo (Robidoux) and LoHalo (Robidoux EWA) suppress haloing vs. Lanczos-3.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (pre.filter.supportedFactors.size > 1) {
                    val effectiveFactor = PreUpscalePipeline.effectivePixelArtFactor(pre.filter, pre.pixelArtScale)
                    FtOptionRow(
                        label = "${pre.filter.displayName} Integer Factor",
                        options = pre.filter.supportedFactors,
                        selected = effectiveFactor,
                        optionLabel = { "${it}×" },
                        onSelect = { factor ->
                            onUpdateMode(mode.copy(preUpscale = pre.copy(pixelArtScale = factor)))
                        },
                    )
                } else if (pre.filter == LocalResizeFilter.EPX) {
                    Text(
                        text = "EPX always expands pixel art by an exact 2× integer factor.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            is PreUpscaleConfig.RemoteAlchemist -> {
                FtOptionRow(
                    label = "Pass-1 Alchemist Upscaler",
                    options = AlchemistUpscaler.entries,
                    selected = pre.upscaler,
                    optionLabel = { "${it.apiName} (${it.scaleFactor}×)" },
                    onSelect = { chosen ->
                        onUpdateMode(mode.copy(preUpscale = pre.copy(upscaler = chosen)))
                    },
                )

                Text(
                    text = "Optional Pass-1 Alchemist Extra Forms",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                for (form in AlchemistExtraForm.entries) {
                    val enabled = form in pre.extraForms
                    FtSwitchRow(
                        label = form.apiName,
                        checked = enabled,
                        onCheckedChange = { checked ->
                            val nextForms = if (checked) {
                                (pre.extraForms + form).distinct()
                            } else {
                                pre.extraForms - form
                            }
                            onUpdateMode(mode.copy(preUpscale = pre.copy(extraForms = nextForms)))
                        },
                    )
                }

                val fullKey = preUpscaleCacheKey(job.id, "full", pre.upscaler, pre.extraForms)
                val fullEntry = job.preUpscaleCacheEntries[fullKey]
                val formSuffix = pre.extraForms.map { it.apiName }.distinct().sorted().joinToString(",").ifEmpty { "none" }
                val variantSuffix = "/${pre.upscaler.apiName}/$formSuffix"
                val matchingEntries = job.preUpscaleCacheEntries.entries.count { (k, v) ->
                    k.endsWith(variantSuffix) && v.hordeTaskId == null
                }
                val isCached = fullEntry != null || matchingEntries > 0

                if (isCached) {
                    val detail = when {
                        fullEntry != null && fullEntry.width > 0 && fullEntry.height > 0 ->
                            "Cached locally (${fullEntry.width}×${fullEntry.height} px)"
                        fullEntry != null -> "Cached locally (full source)"
                        else -> "Cached locally ($matchingEntries tile(s))"
                    }
                    FtBanner(
                        message = "$detail for ${pre.upscaler.apiName} — iterating on img2img prompt, seed, denoising, scale, or sharpening skips Pass 1 and spends 0 Alchemist kudos.",
                    )
                    FtOutlinedButton(
                        label = "Clear / Re-run Remote Pass",
                        onClick = onClearPreUpscaleCache,
                    )
                } else {
                    FtBanner(
                        message = "Not cached yet — Pass 1 spends AI Horde Alchemist kudos once and caches the result locally. Dry-run estimate below covers Pass 2 (img2img) only.",
                    )
                }
            }
        }

        val nativeScaleDesc = when (pre) {
            is PreUpscaleConfig.Local -> if (pre.filter.supportedFactors.isNotEmpty()) {
                "${PreUpscalePipeline.effectivePixelArtFactor(pre.filter, pre.pixelArtScale)}×"
            } else null
            is PreUpscaleConfig.RemoteAlchemist -> "${pre.upscaler.scaleFactor}×"
            PreUpscaleConfig.None -> null
        }

        if (pre != PreUpscaleConfig.None && PreUpscalePipeline.hasScaleMismatch(pre, mode.inlineUpscaleFactor)) {
            val currentStrategy = when (pre) {
                is PreUpscaleConfig.Local -> pre.mismatchStrategy
                is PreUpscaleConfig.RemoteAlchemist -> pre.mismatchStrategy
                PreUpscaleConfig.None -> ScaleMismatchStrategy.RESIZE_BEFORE_I2I
            }
            val currentReconcileFilter = when (pre) {
                is PreUpscaleConfig.Local -> pre.reconcileFilter
                is PreUpscaleConfig.RemoteAlchemist -> pre.reconcileFilter
                PreUpscaleConfig.None -> LocalResizeFilter.BICUBIC_CATMULL_ROM
            }

            FtSectionHeader(
                title = "Scale-Mismatch Reconciliation",
                subtitle = "Pass 1 produces native ${nativeScaleDesc ?: "fixed"} output while target scale is ${formatScaleFactor(mode.inlineUpscaleFactor)}.",
            )
            FtOptionRow(
                label = "Reconciliation Strategy",
                options = ScaleMismatchStrategy.entries,
                selected = currentStrategy,
                optionLabel = ScaleMismatchStrategy::displayLabel,
                onSelect = { chosen ->
                    val nextPre = when (pre) {
                        is PreUpscaleConfig.Local -> pre.copy(mismatchStrategy = chosen)
                        is PreUpscaleConfig.RemoteAlchemist -> pre.copy(mismatchStrategy = chosen)
                        PreUpscaleConfig.None -> PreUpscaleConfig.None
                    }
                    onUpdateMode(mode.copy(preUpscale = nextPre))
                },
            )
            Text(
                text = currentStrategy.descriptionText(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (currentStrategy != ScaleMismatchStrategy.SERVER_LATENT_RESIZE) {
                val continuousFilters = LocalResizeFilter.entries.filter { it.supportedFactors.isEmpty() }
                FtOptionRow(
                    label = "Finish Resize Filter",
                    options = continuousFilters,
                    selected = if (currentReconcileFilter in continuousFilters) {
                        currentReconcileFilter
                    } else {
                        LocalResizeFilter.BICUBIC_CATMULL_ROM
                    },
                    optionLabel = { it.displayName },
                    onSelect = { chosen ->
                        val nextPre = when (pre) {
                            is PreUpscaleConfig.Local -> pre.copy(reconcileFilter = chosen)
                            is PreUpscaleConfig.RemoteAlchemist -> pre.copy(reconcileFilter = chosen)
                            PreUpscaleConfig.None -> PreUpscaleConfig.None
                        }
                        onUpdateMode(mode.copy(preUpscale = nextPre))
                    },
                )
            }
        }

        if (pre != PreUpscaleConfig.None) {
            val usm = mode.unsharpMask
            FtSwitchRow(
                label = "Unsharp Mask (pre-i2i sharpening)",
                description = "Sharpens pre-upscaled tiles before img2img upload for crisper textures.",
                checked = usm.enabled,
                onCheckedChange = { enabled ->
                    onUpdateMode(mode.copy(unsharpMask = usm.copy(enabled = enabled)))
                },
            )

            if (usm.enabled) {
                Text(
                    text = "Amount: ${formatDecimal(usm.amount.toDouble(), 2)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val amountSteps = (((UnsharpMaskConfig.MAX_AMOUNT - UnsharpMaskConfig.MIN_AMOUNT) * 20f).roundToInt() - 1).coerceAtLeast(0)
                FtSlider(
                    value = usm.amount,
                    onValueChange = { raw ->
                        val snapped = ((raw * 20f).roundToInt() / 20f).coerceIn(
                            UnsharpMaskConfig.MIN_AMOUNT,
                            UnsharpMaskConfig.MAX_AMOUNT,
                        )
                        onUpdateMode(mode.copy(unsharpMask = usm.copy(amount = snapped)))
                    },
                    valueRange = UnsharpMaskConfig.MIN_AMOUNT..UnsharpMaskConfig.MAX_AMOUNT,
                    steps = amountSteps,
                    modifier = Modifier.semantics {
                        contentDescription = "Unsharp Mask Amount"
                        stateDescription = formatDecimal(usm.amount.toDouble(), 2)
                    },
                )

                Text(
                    text = "Radius: ${formatDecimal(usm.radiusPx.toDouble(), 1)} px",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val radiusSteps = (((UnsharpMaskConfig.MAX_RADIUS_PX - UnsharpMaskConfig.MIN_RADIUS_PX) * 10f).roundToInt() - 1).coerceAtLeast(0)
                FtSlider(
                    value = usm.radiusPx,
                    onValueChange = { raw ->
                        val snapped = ((raw * 10f).roundToInt() / 10f).coerceIn(
                            UnsharpMaskConfig.MIN_RADIUS_PX,
                            UnsharpMaskConfig.MAX_RADIUS_PX,
                        )
                        onUpdateMode(mode.copy(unsharpMask = usm.copy(radiusPx = snapped)))
                    },
                    valueRange = UnsharpMaskConfig.MIN_RADIUS_PX..UnsharpMaskConfig.MAX_RADIUS_PX,
                    steps = radiusSteps,
                    modifier = Modifier.semantics {
                        contentDescription = "Unsharp Mask Radius"
                        stateDescription = "${formatDecimal(usm.radiusPx.toDouble(), 1)} pixels"
                    },
                )

                Text(
                    text = "Threshold: ${usm.threshold}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val thresholdSteps = (UnsharpMaskConfig.MAX_THRESHOLD - UnsharpMaskConfig.MIN_THRESHOLD - 1).coerceAtLeast(0)
                FtSlider(
                    value = usm.threshold.toFloat(),
                    onValueChange = { raw ->
                        val snapped = raw.roundToInt().coerceIn(
                            UnsharpMaskConfig.MIN_THRESHOLD,
                            UnsharpMaskConfig.MAX_THRESHOLD,
                        )
                        onUpdateMode(mode.copy(unsharpMask = usm.copy(threshold = snapped)))
                    },
                    valueRange = UnsharpMaskConfig.MIN_THRESHOLD.toFloat()..UnsharpMaskConfig.MAX_THRESHOLD.toFloat(),
                    steps = thresholdSteps,
                    modifier = Modifier.semantics {
                        contentDescription = "Unsharp Mask Threshold"
                        stateDescription = usm.threshold.toString()
                    },
                )

                FtSwitchRow(
                    label = "Luminance-only sharpening",
                    description = "Sharpens brightness channel only to avoid chromatic grain.",
                    checked = usm.luminanceOnly,
                    onCheckedChange = { luma ->
                        onUpdateMode(mode.copy(unsharpMask = usm.copy(luminanceOnly = luma)))
                    },
                )
            }
        }
    }
}
