package com.openmausbot.companion.ui

import com.openmausbot.companion.core.Instance
import com.openmausbot.companion.core.ModelSelection
import com.openmausbot.companion.core.ModelVariant

/** One row of the model picker. */
data class ModelChoice(val id: String, val label: String)

/** One reasoning chip/row (either an effort level or a model variant). */
data class ReasoningChoice(val value: String?, val label: String, val isVariant: Boolean)

/** One provider and its matching model choices for the picker. */
data class FilteredInstanceModels(val instance: Instance, val models: List<ModelChoice>)

/**
 * The Model section of bot settings, as rules — the decision half of the
 * section `ios/App/AgentProfileView.swift` added in #699.
 *
 * The phone sees the catalog and the bot's current selection; provider
 * accounts and keys stay on the computer. What this decides is which rows the
 * pickers offer, what a provider change resets, and when "Apply model" is
 * allowed to send anything.
 */
object ModelRules {
    const val MAX_FALLBACK_MODELS: Int = 5

    const val FOOTER: String =
        "Provider accounts and API keys stay on your computer. Default sends no reasoning " +
            "level and lets the provider decide."

    const val LOADING: String = "Loading models"
    const val NONE_AVAILABLE: String = "No model providers are available"
    const val CURRENT_PROVIDER_UNAVAILABLE: String = "Current provider (unavailable)"
    const val DEFAULT_EFFORT_LABEL: String = "Default"
    const val NO_REASONING_SUPPORT: String = "This model does not support reasoning selection."

    // Private for the reason ProfileRules gives: each is one arm of a
    // state-dependent choice, reached only through [note].
    private const val BUSY_NOTE: String = "Stop this bot before changing its model."
    private const val UNAVAILABLE_NOTE: String = "Choose an available provider to change this bot's model."
    private val OPENAI_COMPAT_EFFORT_VARIANT_IDS = setOf(
        "off", "on", "none", "low", "medium", "high", "xhigh", "max",
    )

    const val FOOTER_JA: String =
        "プロバイダーのアカウントと API キーはコンピューター側に残ります。「デフォルト」は" +
            "推論レベルを送信せず、プロバイダーに任せます。"
    const val LOADING_JA: String = "モデルを読み込み中"
    const val NONE_AVAILABLE_JA: String = "利用できるモデルプロバイダーがありません"
    const val CURRENT_PROVIDER_UNAVAILABLE_JA: String = "現在のプロバイダー（利用不可）"
    const val DEFAULT_EFFORT_LABEL_JA: String = "デフォルト"
    const val NO_REASONING_SUPPORT_JA: String = "このモデルは推論レベルの選択に対応していません"
    private const val BUSY_NOTE_JA: String = "モデルを変更する前に、このボットを停止してください。"
    private const val UNAVAILABLE_NOTE_JA: String = "このボットのモデルを変更するには、利用可能なプロバイダーを選択してください。"

    fun footer(isJa: Boolean = false): String = if (isJa) FOOTER_JA else FOOTER

    fun loading(isJa: Boolean = false): String = if (isJa) LOADING_JA else LOADING

    fun noneAvailable(isJa: Boolean = false): String = if (isJa) NONE_AVAILABLE_JA else NONE_AVAILABLE

    fun currentProviderUnavailable(isJa: Boolean = false): String =
        if (isJa) CURRENT_PROVIDER_UNAVAILABLE_JA else CURRENT_PROVIDER_UNAVAILABLE

    fun defaultEffortLabel(isJa: Boolean = false): String =
        if (isJa) DEFAULT_EFFORT_LABEL_JA else DEFAULT_EFFORT_LABEL

    fun noReasoningSupport(isJa: Boolean = false): String =
        if (isJa) NO_REASONING_SUPPORT_JA else NO_REASONING_SUPPORT

    /**
     * The providers the picker offers: the available ones, with the bot's
     * current provider in front when it has gone unavailable, so the picker can
     * still show what the bot is set to.
     */
    fun instanceChoices(instances: List<Instance>, saved: ModelSelection): List<Instance> {
        val available = instances.filter { it.snapshot.isAvailable }
        val current = instances.firstOrNull { it.instanceId == saved.instanceId }
        return if (current != null && !current.snapshot.isAvailable) listOf(current) + available else available
    }

    /** True when the selected provider is not in the catalog at all. */
    fun providerMissing(instances: List<Instance>, selectedInstanceId: String): Boolean =
        instances.none { it.instanceId == selectedInstanceId }

    /**
     * The models the picker offers for one provider: its default first, then
     * the listed options, then the current selection if the catalog does not
     * carry it — each id once.
     */
    fun modelChoices(instance: Instance?, selectedModelId: String): List<ModelChoice> {
        if (instance == null) {
            return if (selectedModelId.isEmpty()) emptyList() else listOf(ModelChoice(selectedModelId, selectedModelId))
        }
        val seen = mutableSetOf<String>()
        val out = mutableListOf<ModelChoice>()
        val default = instance.models.defaultModel
        if (default.isNotEmpty() && seen.add(default)) {
            val label = instance.models.options.firstOrNull { it.id == default }?.label ?: default
            out += ModelChoice(default, label)
        }
        for (option in instance.models.options) {
            if (seen.add(option.id)) out += ModelChoice(option.id, option.label)
        }
        if (selectedModelId.isNotEmpty() && seen.add(selectedModelId)) {
            out += ModelChoice(selectedModelId, selectedModelId)
        }
        return out
    }

    /** True when the provider uses model variants instead of effort levels. */
    fun usesModelVariants(instance: Instance?): Boolean =
        instance?.capabilities?.modelVariants == true

    /**
     * The reasoning levels a provider/model offers, blanks dropped, each once.
     * Matches PC `offeredEffortLevels`: option > instance capabilities > adapter capabilities.
     * An explicit empty `option.effortLevels` intentionally suppresses fallback.
     */
    fun effortLevels(instance: Instance?, modelId: String? = null): List<String> {
        if (usesModelVariants(instance)) return emptyList()
        val option = modelId?.let { id -> instance?.models?.options?.firstOrNull { it.id == id } }
        val raw = option?.effortLevels
            ?: instance?.capabilities?.effortLevels
            ?: instance?.adapter?.capabilities?.effortLevels
            ?: emptyList()
        return raw.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    /** The static model variants offered for [modelId] when [usesModelVariants] is true. */
    fun modelVariants(instance: Instance?, modelId: String?): List<ModelVariant> {
        if (!usesModelVariants(instance)) return emptyList()
        val option = modelId?.let { id -> instance?.models?.options?.firstOrNull { it.id == id } }
        return (option?.variants ?: emptyList())
            .filter { it.id.isNotBlank() && it.label.isNotBlank() }
            .distinctBy { it.id }
    }

    /** Display label for a single [ModelVariant], matching PC `tt(variant, driverKind)`. */
    fun variantLabel(variant: ModelVariant, instance: Instance?, isJa: Boolean = false): String = when {
        variant.id == "default" && instance?.driverKind == "opencodeGo" ->
            if (isJa) "OpenCodeの既定" else "OpenCode default"
        instance?.driverKind == "openai-compat" && variant.id in OPENAI_COMPAT_EFFORT_VARIANT_IDS ->
            effortLabel(variant.id, isJa)
        else -> variant.label
    }

    /** Unified reasoning choices (effort levels or model variants) for pickers. */
    fun reasoningChoices(
        instance: Instance?,
        saved: ModelSelection,
        isJa: Boolean = false,
    ): List<ReasoningChoice> = if (usesModelVariants(instance)) {
        val variants = modelVariants(instance, saved.model)
        val savedVariant = saved.variant?.takeIf { it.isNotEmpty() }
        if (variants.isEmpty() && savedVariant == null) {
            emptyList()
        } else {
            buildList {
                if (savedVariant != null && variants.none { it.id == savedVariant }) {
                    val base = variantLabel(ModelVariant(savedVariant, savedVariant), instance, isJa)
                    val suffix = if (isJa) "（利用不可）" else " (unavailable)"
                    add(ReasoningChoice(value = savedVariant, label = "$base$suffix", isVariant = true))
                }
                variants.forEach { variant ->
                    add(ReasoningChoice(value = variant.id, label = variantLabel(variant, instance, isJa), isVariant = true))
                }
                add(ReasoningChoice(value = null, label = defaultEffortLabel(isJa), isVariant = true))
            }
        }
    } else {
        val levels = effortLevels(instance, saved.model)
        val hasSavedReasoning = !saved.effort.isNullOrEmpty() || !saved.variant.isNullOrEmpty()
        if (levels.isEmpty()) {
            if (hasSavedReasoning) {
                listOf(ReasoningChoice(value = null, label = defaultEffortLabel(isJa), isVariant = false))
            } else {
                emptyList()
            }
        } else {
            buildList {
                levels.forEach { level ->
                    add(ReasoningChoice(value = level, label = effortLabel(level, isJa), isVariant = false))
                }
                add(ReasoningChoice(value = null, label = defaultEffortLabel(isJa), isVariant = false))
            }
        }
    }

    /** Display label for the currently saved effort or variant, or Default when unset. */
    fun reasoningDisplayLabel(
        instance: Instance?,
        selection: ModelSelection,
        isJa: Boolean = false,
    ): String {
        val variant = selection.variant?.takeIf { it.isNotEmpty() }
        if (variant != null) {
            return if (usesModelVariants(instance)) {
                val match = modelVariants(instance, selection.model).firstOrNull { it.id == variant }
                    ?: ModelVariant(variant, variant)
                variantLabel(match, instance, isJa)
            } else {
                variant
            }
        }
        val effort = selection.effort?.takeIf { it.isNotEmpty() }
        return if (effort != null) effortLabel(effort, isJa) else defaultEffortLabel(isJa)
    }

    /**
     * Whether "Apply model" may send: the catalog has loaded, the bot is idle,
     * the chosen provider is available and actually offers the chosen model and
     * effort/variant (mutually exclusive), and the draft differs from what is saved.
     */
    fun canApply(
        loaded: Boolean,
        botBusy: Boolean?,
        instance: Instance?,
        draft: ModelSelection,
        saved: ModelSelection,
    ): Boolean {
        if (!loaded || botBusy == true || instance == null || !instance.snapshot.isAvailable) return false
        if (draft.effort != null && draft.variant != null) return false
        val modelOffered = draft.model == instance.models.defaultModel ||
            instance.models.options.any { it.id == draft.model }
        val reasoningOffered = if (usesModelVariants(instance)) {
            draft.effort == null &&
                (draft.variant == null || modelVariants(instance, draft.model).any { it.id == draft.variant })
        } else {
            draft.variant == null &&
                (draft.effort == null || draft.effort in effortLevels(instance, draft.model))
        }
        return modelOffered && reasoningOffered && draft != saved
    }

    /**
     * What choosing a provider selects: back on the saved provider, the saved
     * model and its effort/variant (if that provider still offers it); on any other,
     * the provider's default model and the engine-default reasoning setting.
     */
    fun defaultsFor(instance: Instance, saved: ModelSelection): ModelSelection =
        if (instance.instanceId == saved.instanceId) {
            if (usesModelVariants(instance)) {
                val keptVariant = saved.variant?.takeIf { v ->
                    modelVariants(instance, saved.model).any { it.id == v }
                }
                ModelSelection(
                    instanceId = instance.instanceId,
                    model = saved.model,
                    effort = null,
                    variant = keptVariant,
                )
            } else {
                ModelSelection(
                    instanceId = instance.instanceId,
                    model = saved.model,
                    effort = saved.effort?.takeIf { it in effortLevels(instance, saved.model) },
                    variant = null,
                )
            }
        } else {
            ModelSelection(
                instanceId = instance.instanceId,
                model = instance.models.defaultModel,
                effort = null,
                variant = null,
            )
        }

    /** Next [ModelSelection] when tapping a model row, matching PC `Li`. */
    fun selectionForModel(instance: Instance, modelId: String, saved: ModelSelection): ModelSelection {
        if (instance.instanceId != saved.instanceId) {
            return ModelSelection(instanceId = instance.instanceId, model = modelId)
        }
        return if (usesModelVariants(instance)) {
            val keptVariant = if (modelId == saved.model) saved.variant?.takeIf { it.isNotEmpty() } else null
            ModelSelection(instanceId = instance.instanceId, model = modelId, effort = null, variant = keptVariant)
        } else {
            ModelSelection(
                instanceId = instance.instanceId,
                model = modelId,
                effort = saved.effort?.takeIf { it in effortLevels(instance, modelId) },
                variant = null,
            )
        }
    }

    /** The line under the pickers, or null when nothing stands in the way. */
    fun note(botBusy: Boolean?, instance: Instance?, isJa: Boolean = false): String? = when {
        botBusy == true -> if (isJa) BUSY_NOTE_JA else BUSY_NOTE
        instance?.snapshot?.isAvailable != true -> if (isJa) UNAVAILABLE_NOTE_JA else UNAVAILABLE_NOTE
        else -> null
    }

    fun instanceLabel(instance: Instance, isJa: Boolean = false): String {
        val name = instance.displayName?.trim()?.takeIf { it.isNotEmpty() } ?: instance.instanceId
        return if (instance.snapshot.isAvailable) {
            name
        } else {
            if (isJa) "$name（利用不可）" else "$name (Unavailable)"
        }
    }

    /**
     * The trailing segment of a model id for the chat header's compact pill:
     * `deepseek/deepseek-v4.1` reads as `deepseek-v4.1`. A value without a slash
     * is already a short name and stays as it is; the picker keeps the full id.
     */
    fun shortModelLabel(model: String): String =
        if (model.contains('/')) model.substringAfterLast('/') else model

    fun effortLabel(effort: String, isJa: Boolean = false): String = when (effort.lowercase()) {
        "none" -> if (isJa) "なし (None)" else "None"
        "off" -> if (isJa) "オフ (Off)" else "Off"
        "on" -> if (isJa) "オン (On)" else "On"
        "low" -> if (isJa) "低 (Low)" else "Low"
        "medium" -> if (isJa) "中 (Medium)" else "Medium"
        "high" -> if (isJa) "高 (High)" else "High"
        "xhigh" -> "X-High"
        "max" -> if (isJa) "最大 (Max)" else "Max"
        "ultra" -> if (isJa) "ウルトラ (Ultra)" else "Ultra"
        "persistent" -> if (isJa) "継続 (Persistent)" else "Persistent"
        "quick" -> if (isJa) "速い (Quick)" else "Quick"
        "balanced" -> if (isJa) "バランス (Balanced)" else "Balanced"
        "deep" -> if (isJa) "深い (Deep)" else "Deep"
        "deeper" -> if (isJa) "より深い (Deeper)" else "Deeper"
        else -> effort.replaceFirstChar { it.uppercase() }
    }

    /** Legacy display helper kept for compatibility; UI uses [reasoningDisplayLabel]. */
    fun defaultEffortDisplay(isJa: Boolean = false): String = if (isJa) "中 (Medium)" else "Medium"

    /** Stable identity key for deduplicating primary and backup model entries. */
    fun fallbackKey(selection: ModelSelection): String = "${selection.instanceId}\u0000${selection.model}"

    /** Compact summary shown on the "Backup AIs" row in bot settings. */
    fun fallbackSummary(
        chain: List<ModelSelection>,
        instances: List<Instance>,
        isJa: Boolean,
    ): String {
        if (chain.isEmpty()) return if (isJa) "なし" else "None"
        val firstModel = chain.first().model
        val first = shortModelLabel(firstModel).ifEmpty { firstModel }
        return if (isJa) "${chain.size} 件（$first）" else "${chain.size} ($first)"
    }

    /**
     * Whether [candidate] may be appended to [chain] for a bot whose primary
     * model is [primary]: respects [MAX_FALLBACK_MODELS], non-blank ids,
     * effort/variant exclusivity, and deduplicates by [fallbackKey].
     */
    fun canAddFallback(
        chain: List<ModelSelection>,
        primary: ModelSelection,
        candidate: ModelSelection,
    ): Boolean {
        if (chain.size >= MAX_FALLBACK_MODELS) return false
        if (candidate.instanceId.isBlank() || candidate.model.isBlank()) return false
        if (candidate.effort != null && candidate.variant != null) return false
        val key = fallbackKey(candidate)
        if (key == fallbackKey(primary)) return false
        return chain.none { fallbackKey(it) == key }
    }

    /** Swaps the item at [index] with [index] + [delta], or returns [chain] unchanged if out of bounds. */
    fun moveFallback(chain: List<ModelSelection>, index: Int, delta: Int): List<ModelSelection> {
        val target = index + delta
        if (index !in chain.indices || target !in chain.indices || index == target) return chain
        val next = chain.toMutableList()
        val tmp = next[index]
        next[index] = next[target]
        next[target] = tmp
        return next
    }

    /**
     * Filters available providers and their models by [query] (trimmed, case-insensitive)
     * and excludes any model whose [fallbackKey] is in [excludedKeys].
     * When [query] is blank, returns all providers from [instanceChoices] with all their models.
     * When [query] matches a provider's id or display name, keeps all of that provider's models;
     * otherwise keeps only models whose id or label matches [query], dropping providers with no matches.
     */
    fun filterInstanceModels(
        instances: List<Instance>,
        saved: ModelSelection,
        query: String,
        excludedKeys: Set<String> = emptySet(),
    ): List<FilteredInstanceModels> {
        val q = query.trim()
        val choices = instanceChoices(instances, saved)
        return choices.mapNotNull { inst ->
            val selectedForInst = if (inst.instanceId == saved.instanceId) saved.model else ""
            val allModels = modelChoices(inst, selectedForInst).filterNot { choice ->
                excludedKeys.isNotEmpty() &&
                    fallbackKey(ModelSelection(inst.instanceId, choice.id)) in excludedKeys
            }
            if (allModels.isEmpty()) return@mapNotNull null
            if (q.isEmpty()) {
                FilteredInstanceModels(inst, allModels)
            } else {
                val providerMatches = inst.instanceId.contains(q, ignoreCase = true) ||
                    (inst.displayName?.contains(q, ignoreCase = true) == true)
                val matched = if (providerMatches) {
                    allModels
                } else {
                    allModels.filter {
                        it.id.contains(q, ignoreCase = true) || it.label.contains(q, ignoreCase = true)
                    }
                }
                if (matched.isEmpty()) null else FilteredInstanceModels(inst, matched)
            }
        }
    }
}
