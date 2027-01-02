// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.horde

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import net.hordeslop.frankentile.core.model.HordeModelInfo
import net.hordeslop.frankentile.core.model.HordeModelRequirements
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.model.formatCleanDecimal
import kotlin.math.roundToInt

/**
 * Pure compatibility and restriction rules derived from `models.aihorde.net` and
 * Haidra-Org's AI-Horde / hordelib contracts for `source_processing = "img2img"`.
 */
object HordeModelCompatibility {

    /**
     * Baselines whose hordelib inference pipelines have no source-image img2img wiring
     * (only `EMPTY_LATENT`), or are incompatible with maskless img2img upscaling.
     */
    val NON_IMG2IMG_BASELINES: Set<String> = setOf(
        "qwen_image",
        "z_image_turbo",
        "anima",
        "krea2_turbo",
        "moss_image",
    )

    fun isInpaintingOnly(
        modelName: String,
        inpaintingFlag: Boolean?,
    ): Boolean {
        if (inpaintingFlag == true) return true
        // Fallback heuristic only when the model reference has no record for this model.
        return inpaintingFlag == null && modelName.contains("inpainting", ignoreCase = true)
    }

    fun isImg2ImgSupported(
        modelName: String,
        baseline: String?,
        inpaintingFlag: Boolean?,
    ): Boolean {
        if (isInpaintingOnly(modelName, inpaintingFlag)) return false
        val normalizedBaseline = baseline?.trim()?.lowercase()
        if (normalizedBaseline != null && normalizedBaseline in NON_IMG2IMG_BASELINES) return false
        return true
    }

    fun filterImg2ImgSupported(models: List<HordeModelInfo>): List<HordeModelInfo> =
        models.filter { it.supportsImg2Img && !it.inpaintingOnly }

    fun parseRequirements(raw: JsonObject?): HordeModelRequirements? {
        if (raw == null || raw.isEmpty()) return null
        val minSteps = raw.intField("min_steps")
        val maxSteps = raw.intField("max_steps")
        val cfgScale = raw.floatField("cfg_scale")
        val minCfgScale = raw.floatField("min_cfg_scale")
        val maxCfgScale = raw.floatField("max_cfg_scale")
        val clipSkip = raw.intField("clip_skip")
        val samplers = raw.stringListField("samplers")
        val schedulers = raw.stringListField("schedulers")
        val req = HordeModelRequirements(
            minSteps = minSteps,
            maxSteps = maxSteps,
            cfgScale = cfgScale,
            minCfgScale = minCfgScale,
            maxCfgScale = maxCfgScale,
            clipSkip = clipSkip,
            samplers = samplers,
            schedulers = schedulers,
        )
        return req.takeIf {
            it.minSteps != null ||
                it.maxSteps != null ||
                it.cfgScale != null ||
                it.minCfgScale != null ||
                it.maxCfgScale != null ||
                it.clipSkip != null ||
                it.samplers.isNotEmpty() ||
                it.schedulers.isNotEmpty()
        }
    }

    fun formatBaselineLabel(baseline: String?): String = when (baseline?.trim()?.lowercase()) {
        null, "" -> "Unknown"
        "stable_diffusion_1" -> "SD 1.5"
        "stable_diffusion_2_512" -> "SD 2 (512)"
        "stable_diffusion_2_768" -> "SD 2.1 (768)"
        "stable_diffusion_xl" -> "SDXL"
        "stable_cascade" -> "Stable Cascade"
        "flux_1", "flux_schnell", "flux_dev" -> "Flux"
        "qwen_image" -> "Qwen-Image"
        "z_image_turbo" -> "Z-Image"
        "krea2_turbo" -> "Krea 2"
        "moss_image" -> "MOSS"
        "anima" -> "Anima"
        "infer" -> "Inferred"
        else -> baseline
    }

    fun formatRequirementsSummary(req: HordeModelRequirements?): String? {
        if (req == null) return null
        val minSteps = req.minSteps
        val maxSteps = req.maxSteps
        val cfgScale = req.cfgScale
        val minCfgScale = req.minCfgScale
        val maxCfgScale = req.maxCfgScale
        val clipSkip = req.clipSkip
        val parts = buildList {
            when {
                minSteps != null && maxSteps != null -> {
                    if (minSteps == maxSteps) add("steps $minSteps") else add("steps $minSteps–$maxSteps")
                }
                minSteps != null -> add("steps ≥ $minSteps")
                maxSteps != null -> add("steps ≤ $maxSteps")
            }
            when {
                cfgScale != null -> add("CFG ${formatCleanFloat(cfgScale)}")
                minCfgScale != null && maxCfgScale != null -> {
                    if (minCfgScale == maxCfgScale) {
                        add("CFG ${formatCleanFloat(minCfgScale)}")
                    } else {
                        add("CFG ${formatCleanFloat(minCfgScale)}–${formatCleanFloat(maxCfgScale)}")
                    }
                }
                minCfgScale != null -> add("CFG ≥ ${formatCleanFloat(minCfgScale)}")
                maxCfgScale != null -> add("CFG ≤ ${formatCleanFloat(maxCfgScale)}")
            }
            if (clipSkip != null) {
                add("clip skip $clipSkip")
            }
            if (req.samplers.isNotEmpty()) {
                val preview = req.samplers.take(2).joinToString(", ")
                val suffix = if (req.samplers.size > 2) " +${req.samplers.size - 2}" else ""
                add("samplers: $preview$suffix")
            }
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    fun aggregateWorkerCount(models: List<HordeModelInfo>): Int =
        models.sumOf { it.workerCount }

    /**
     * Computes the safest lowest-common-denominator parameter requirements across [models].
     * Minimum bounds take the highest floor and maximum bounds take the lowest ceiling so
     * a single request payload satisfies every selected model whenever an intersection exists.
     */
    fun lowestCommonRequirements(models: List<HordeModelInfo>): HordeModelRequirements? {
        val reqs = models.mapNotNull { it.requirements }
        if (reqs.isEmpty()) return null
        val minSteps = reqs.mapNotNull { it.minSteps }.maxOrNull()
        val maxSteps = reqs.mapNotNull { it.maxSteps }.minOrNull()
        val fixedCfgs = reqs.mapNotNull { it.cfgScale }
        val minCfgScale = reqs.mapNotNull { it.minCfgScale ?: it.cfgScale }.maxOrNull()
        val maxCfgScale = reqs.mapNotNull { it.maxCfgScale ?: it.cfgScale }.minOrNull()
        val agreedCfg = when {
            fixedCfgs.size == reqs.size && fixedCfgs.isNotEmpty() &&
                fixedCfgs.all { kotlin.math.abs(it - fixedCfgs.first()) <= 0.05f } -> fixedCfgs.first()
            fixedCfgs.size == 1 && reqs.size == 1 -> fixedCfgs.first()
            else -> null
        }
        val clipSkips = reqs.mapNotNull { it.clipSkip }.distinct()
        val clipSkip = clipSkips.singleOrNull()
        val samplerLists = reqs.map { it.samplers }.filter { it.isNotEmpty() }
        val samplers = if (samplerLists.isEmpty()) {
            emptyList()
        } else {
            samplerLists.reduce { acc, next -> acc.intersect(next.toSet()).toList() }
        }
        val schedulerLists = reqs.map { it.schedulers }.filter { it.isNotEmpty() }
        val schedulers = if (schedulerLists.isEmpty()) {
            emptyList()
        } else {
            schedulerLists.reduce { acc, next -> acc.intersect(next.toSet()).toList() }
        }
        return HordeModelRequirements(
            minSteps = minSteps,
            maxSteps = maxSteps,
            cfgScale = agreedCfg,
            minCfgScale = if (agreedCfg == null) minCfgScale else null,
            maxCfgScale = if (agreedCfg == null) maxCfgScale else null,
            clipSkip = clipSkip,
            samplers = samplers,
            schedulers = schedulers,
        ).takeIf {
            it.minSteps != null ||
                it.maxSteps != null ||
                it.cfgScale != null ||
                it.minCfgScale != null ||
                it.maxCfgScale != null ||
                it.clipSkip != null ||
                it.samplers.isNotEmpty() ||
                it.schedulers.isNotEmpty()
        }
    }

    fun checkCompatibilityIssues(
        mode: UpscaleModeConfig.Img2Img,
        model: HordeModelInfo?,
    ): List<String> = checkCompatibilityIssues(mode, listOfNotNull(model))

    fun checkCompatibilityIssues(
        mode: UpscaleModeConfig.Img2Img,
        models: List<HordeModelInfo>,
    ): List<String> {
        val req = lowestCommonRequirements(models) ?: return emptyList()
        val minSteps = req.minSteps
        val maxSteps = req.maxSteps
        val cfgScale = req.cfgScale
        val minCfgScale = req.minCfgScale
        val maxCfgScale = req.maxCfgScale
        val isMulti = models.size > 1
        val scopeLabel = if (isMulti) "selected models" else "model"
        return buildList {
            if (minSteps != null && maxSteps != null && minSteps > maxSteps) {
                add("Selected models have conflicting step limits (min $minSteps > max $maxSteps).")
            } else {
                if (minSteps != null && mode.steps < minSteps) {
                    add("Steps (${mode.steps}) below $scopeLabel minimum ($minSteps).")
                }
                if (maxSteps != null && mode.steps > maxSteps) {
                    add("Steps (${mode.steps}) above $scopeLabel maximum ($maxSteps).")
                }
            }
            if (cfgScale != null && kotlin.math.abs(mode.cfgScale - cfgScale) > 0.05f) {
                val verb = if (isMulti) "Selected models recommend" else "Model recommends"
                add("$verb CFG ${formatCleanFloat(cfgScale)} (currently ${formatCleanFloat(mode.cfgScale)}).")
            } else if (minCfgScale != null && maxCfgScale != null && minCfgScale > maxCfgScale + 0.05f) {
                add(
                    "Selected models have conflicting CFG limits " +
                        "(min ${formatCleanFloat(minCfgScale)} > max ${formatCleanFloat(maxCfgScale)}).",
                )
            } else {
                if (minCfgScale != null && mode.cfgScale < minCfgScale - 0.05f) {
                    add("CFG (${formatCleanFloat(mode.cfgScale)}) below $scopeLabel minimum (${formatCleanFloat(minCfgScale)}).")
                }
                if (maxCfgScale != null && mode.cfgScale > maxCfgScale + 0.05f) {
                    add("CFG (${formatCleanFloat(mode.cfgScale)}) above $scopeLabel maximum (${formatCleanFloat(maxCfgScale)}).")
                }
            }
        }
    }

    fun clampToModelRequirements(
        mode: UpscaleModeConfig.Img2Img,
        model: HordeModelInfo?,
    ): UpscaleModeConfig.Img2Img = clampToModelRequirements(mode, listOfNotNull(model))

    fun clampToModelRequirements(
        mode: UpscaleModeConfig.Img2Img,
        models: List<HordeModelInfo>,
    ): UpscaleModeConfig.Img2Img {
        val req = lowestCommonRequirements(models) ?: return mode
        val minSteps = req.minSteps
        val maxSteps = req.maxSteps
        val cfgScale = req.cfgScale
        val minCfgScale = req.minCfgScale
        val maxCfgScale = req.maxCfgScale

        var nextSteps = mode.steps
        if (maxSteps != null && nextSteps > maxSteps) nextSteps = maxSteps
        if (minSteps != null && nextSteps < minSteps) nextSteps = minSteps
        nextSteps = nextSteps.coerceIn(1, 150)

        var nextCfg = cfgScale ?: mode.cfgScale
        if (cfgScale == null) {
            if (maxCfgScale != null && nextCfg > maxCfgScale) nextCfg = maxCfgScale
            if (minCfgScale != null && nextCfg < minCfgScale) nextCfg = minCfgScale
        }
        nextCfg = nextCfg.coerceIn(0f, 30f)

        return mode.copy(steps = nextSteps, cfgScale = nextCfg)
    }

    private fun JsonObject.intField(key: String): Int? {
        val prim = this[key] as? JsonPrimitive ?: return null
        return prim.intOrNull ?: prim.doubleOrNull?.roundToInt()
    }

    private fun JsonObject.floatField(key: String): Float? {
        val prim = this[key] as? JsonPrimitive ?: return null
        return prim.floatOrNull
    }

    private fun JsonObject.stringListField(key: String): List<String> {
        val arr = this[key] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotBlank() } }
    }

    private fun formatCleanFloat(value: Float): String = formatCleanDecimal(value.toDouble(), maxDecimals = 1)
}
