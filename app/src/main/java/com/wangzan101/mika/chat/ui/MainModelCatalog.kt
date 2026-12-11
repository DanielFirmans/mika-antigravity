package com.wangzan101.mika.chat.ui

import com.wangzan101.mika.core.model.Capabilities
import com.wangzan101.mika.core.model.ModelRole
import com.wangzan101.mika.settings.ModelChoice
import com.wangzan101.mika.settings.ModelOptions
import com.wangzan101.mika.settings.Provider
import com.wangzan101.mika.settings.ProviderConfig
import com.wangzan101.mika.settings.ProviderStore
import com.wangzan101.mika.settings.ReasoningOptions
import com.wangzan101.mika.settings.configFor
import com.wangzan101.mika.settings.effectiveRoles
import com.wangzan101.mika.settings.ensureConfigId
import com.wangzan101.mika.settings.groupUsable
import com.wangzan101.mika.settings.listedOf
import com.wangzan101.mika.settings.usableMainChoice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.util.Locale

/** Entry in the chat main-model picker sheet (either a configured [choice] or a provider model resolved lazily on pick). */
data class MainModelOption(
    val choice: ModelChoice?,
    val title: String,
    val subtitle: String? = null,
    val group: Boolean = false,
    val memberCount: Int = 0,
    val providerId: String? = null,
    val providerKind: ProviderConfig.Kind? = null,
    val modelId: String? = null,
    val capabilities: Capabilities? = null,
)

/** Composer model chip UI state. */
data class MainModelUi(
    val available: Boolean = false,
    val override: ModelChoice? = null,
    val label: String? = null,
    val group: Boolean = false,
    val fallback: Boolean = false,
    val globalLabel: String? = null,
    val options: List<MainModelOption> = emptyList(),
    val effort: String? = null,
    val globalEffort: String? = null,
    val efforts: List<String> = emptyList(),
)

interface MainModelCatalog {
    val changes: Flow<Unit>
    fun options(): List<MainModelOption>
    fun usable(choice: ModelChoice?): ModelChoice?
    fun resolveOption(option: MainModelOption): ModelChoice? = option.choice
    fun label(choice: ModelChoice): String?
    fun globalLabel(): String?
    fun isGroup(choice: ModelChoice): Boolean
    fun reasoningLevels(choice: ModelChoice?): List<String> = emptyList()
    fun globalReasoningEffort(): String? = null
}

/**
 * Exposes all model groups plus every usable chat model across all connected providers
 * (Google Antigravity accounts, custom API providers, and Local AI), lazily creating
 * a [ProviderConfig] only when picked so [ConversationSettings] persistence stays intact.
 */
class ProviderMainModelCatalog(private val store: ProviderStore) : MainModelCatalog {
    override val changes: Flow<Unit> =
        combine(store.providers, store.configs, store.groups, store.roles) { _, _, _, _ -> }

    override fun options(): List<MainModelOption> {
        val groups = store.groups.value
            .filter { store.groupUsable(it, ModelRole.Main) }
            .sortedBy { it.name }
            .map { MainModelOption(ModelChoice.Group(it.id), it.name, group = true, memberCount = it.enabledMembers.size) }

        val providers = store.providers.value
        val providerById = providers.associateBy { it.id }
        val allConfigs = store.configs.value
        val usableConfigs = allConfigs.filter { cfg -> store.usableMainChoice(ModelChoice.Model(cfg.id)) != null }
        val configByProviderAndModel = usableConfigs.associateBy { it.providerId to it.model }
        val existingByProviderAndModel = allConfigs.associateBy { it.providerId to it.model }

        val models = ArrayList<MainModelOption>()
        val seen = HashSet<Pair<String, String>>()

        for (p in providers) {
            val providerLabel = providerDisplayName(p)
            val listed = ModelOptions.ofProvider(p, allConfigs, includeTts = false)
            for (opt in listed) {
                val cfg = configByProviderAndModel[p.id to opt.id]
                if (cfg == null && existingByProviderAndModel.containsKey(p.id to opt.id)) continue
                val allowChat = cfg != null || (
                    !ModelOptions.looksNonChat(opt) && (
                        opt.capabilities.toolCalls ||
                            p.kind == ProviderConfig.Kind.Antigravity ||
                            p.kind == ProviderConfig.Kind.ChatGpt ||
                            p.kind == ProviderConfig.Kind.Xai
                        )
                    )
                if (!allowChat) continue
                if (!seen.add(p.id to opt.id)) continue
                models += MainModelOption(
                    choice = cfg?.let { ModelChoice.Model(it.id) },
                    title = opt.id,
                    subtitle = providerLabel,
                    providerId = p.id,
                    providerKind = p.kind,
                    modelId = opt.id,
                    capabilities = opt.capabilities,
                )
            }
        }

        // Preserve any orphaned usable config not covered above (e.g., manual configs or tests).
        val providerOrder = providers.withIndex().associate { (i, p) -> p.id to i }
        val remaining = usableConfigs
            .filter { seen.add(it.providerId to it.model) }
            .sortedWith(compareBy({ providerOrder[it.providerId] ?: Int.MAX_VALUE }, { it.model }))
            .map { cfg ->
                val p = providerById[cfg.providerId]
                MainModelOption(
                    choice = ModelChoice.Model(cfg.id),
                    title = cfg.model,
                    subtitle = p?.let(::providerDisplayName) ?: cfg.name.ifBlank { null },
                    providerId = cfg.providerId,
                    providerKind = cfg.kind,
                    modelId = cfg.model,
                    capabilities = cfg.capabilities,
                )
            }

        return groups + models + remaining
    }

    override fun usable(choice: ModelChoice?): ModelChoice? = store.usableMainChoice(choice)

    override fun resolveOption(option: MainModelOption): ModelChoice? {
        option.choice?.let { existing -> return usable(existing) }
        val providerId = option.providerId ?: return null
        val modelId = option.modelId ?: return null
        val provider = store.provider(providerId) ?: return null
        val caps = option.capabilities ?: ModelOptions.baseOf(provider)
        val cfgId = store.ensureConfigId(providerId, modelId, caps) ?: return null
        return ModelChoice.Model(cfgId)
    }

    override fun label(choice: ModelChoice): String? = when (choice) {
        is ModelChoice.Model -> store.configs.value.firstOrNull { it.id == choice.configId }?.model
        is ModelChoice.Group -> store.groups.value.firstOrNull { it.id == choice.groupId }?.name
    }

    override fun globalLabel(): String? {
        val roles = store.roles.value
        roles.resolveGroup(ModelRole.Main)?.let { id ->
            store.groups.value.firstOrNull { it.id == id }?.name?.let { return it }
        }
        return roles.resolveConfig(ModelRole.Main)?.let { id -> store.configs.value.firstOrNull { it.id == id }?.model }
    }

    override fun isGroup(choice: ModelChoice): Boolean = choice is ModelChoice.Group

    override fun reasoningLevels(choice: ModelChoice?): List<String> {
        val cfg = store.configFor(ModelRole.Main, store.effectiveRoles(choice)) ?: return emptyList()
        return ReasoningOptions.of(cfg, store.listedOf(cfg))?.levels.orEmpty()
    }

    override fun globalReasoningEffort(): String? = store.roles.value.reasoningEffort(ModelRole.Main)

    private fun providerDisplayName(p: Provider): String =
        p.nickname?.takeIf { it.isNotBlank() }?.let { "${p.name} ($it)" } ?: p.name
}

/** Formats raw slug model IDs like `gemini-4-hydrogen-high` into `(Gemini 4 Hydrogen, High)`. */
internal fun formatModelDisplay(rawId: String): Pair<String, String?> {
    val trimmed = rawId.trim()
    if (trimmed.isEmpty()) return "" to null
    val known = KNOWN_EFFORT_SUFFIXES.entries.firstOrNull { (suffix, _) ->
        trimmed.endsWith("-$suffix", ignoreCase = true)
    }
    val base = if (known != null) trimmed.dropLast(known.key.length + 1) else trimmed
    val badge = known?.value

    val lower = base.lowercase(Locale.ROOT)
    val shouldHumanize = lower.startsWith("gemini-") ||
        lower.startsWith("claude-") ||
        lower.startsWith("gpt-") ||
        lower.startsWith("orchestrator-") ||
        lower.startsWith("orch-")
    if (!shouldHumanize || '/' in base) {
        return trimmed to null
    }

    val parts = base.split('-').filter { it.isNotEmpty() }
    val out = ArrayList<String>(parts.size)
    var i = 0
    while (i < parts.size) {
        val cur = parts[i]
        val next = parts.getOrNull(i + 1)
        if (cur.length in 1..2 && cur.all(Char::isDigit) && next != null && next.length in 1..2 && next.all(Char::isDigit) && i > 0) {
            out += "$cur.$next"
            i += 2
            continue
        }
        out += when (cur.lowercase(Locale.ROOT)) {
            "gpt" -> "GPT"
            "orch" -> "Orchestrator"
            else -> cur.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString() }
        }
        i++
    }
    return out.joinToString(" ").ifEmpty { base } to badge
}

/**
 * Formats compact Antigravity pill & sheet labels without redundant family names:
 * - `gemini-4-neon-high` -> `("Neon 4", "High")`
 * - `orchestrator-neon-xhigh` / `Orchestrator (Neon)` -> `("Orch Neon", "Extra High" / null)`
 * - `claude-sonnet-5-5-high` -> `("Sonnet 5.5", "High")`
 */
internal fun formatCompactModelLabel(rawId: String): Pair<String, String?> {
    val trimmed = rawId.trim()
    if (trimmed.isEmpty()) return "" to null
    if (trimmed.equals("Orchestrator", ignoreCase = true)) return "Orch" to null
    if (trimmed.startsWith("Orchestrator (", ignoreCase = true)) {
        val inner = trimmed.substringAfter('(').substringBefore(')').trim()
        val after = trimmed.substringAfter(')', "").trim().ifEmpty { null }
        val label = if (inner.isEmpty()) "Orch" else "Orch $inner"
        return label to after
    }

    val (full, badge) = formatModelDisplay(trimmed)
    val tokens = full.split(' ').filter { it.isNotEmpty() }
    val compact = when {
        tokens.size >= 3 && tokens[0].equals("Gemini", ignoreCase = true) && tokens[1].any(Char::isDigit) -> {
            // Turn "Gemini 4 Neon" into "Neon 4", "Gemini 2.5 Pro" into "Pro 2.5".
            (tokens.drop(2) + tokens[1]).joinToString(" ")
        }
        tokens.size >= 2 && tokens[0].equals("Gemini", ignoreCase = true) -> {
            tokens.drop(1).joinToString(" ")
        }
        tokens.size >= 2 && tokens[0].equals("Orchestrator", ignoreCase = true) -> {
            "Orch " + tokens.drop(1).joinToString(" ")
        }
        tokens.size >= 2 && tokens[0].equals("Claude", ignoreCase = true) -> {
            tokens.drop(1).joinToString(" ")
        }
        else -> full
    }
    return compact.ifEmpty { full } to badge
}

/** Canonical base key used to collapse effort-suffixed variants (`-low`, `-medium`, `-high`, `-xhigh`) into 1 picker row. */
internal fun modelEffortBaseKey(rawId: String): String {
    val trimmed = rawId.trim()
    if ('/' in trimmed) return trimmed
    val known = KNOWN_EFFORT_SUFFIXES.keys.firstOrNull { suffix ->
        trimmed.endsWith("-$suffix", ignoreCase = true)
    } ?: return trimmed
    return trimmed.dropLast(known.length + 1)
}

internal data class GroupedModelOption(
    val representative: MainModelOption,
    val variants: List<MainModelOption>,
    val selected: Boolean,
    val badge: String?,
)

/** Groups sibling effort variants of each provider model into a single picker row. */
internal fun groupModelOptions(
    options: List<MainModelOption>,
    overrideChoice: ModelChoice?,
    preferredEffort: String? = null,
): List<GroupedModelOption> {
    data class BucketKey(val group: Boolean, val providerId: String?, val baseKey: String)
    val grouped = LinkedHashMap<BucketKey, MutableList<MainModelOption>>()
    for (opt in options) {
        val key = if (opt.group) {
            BucketKey(true, null, opt.choice?.toString() ?: opt.title)
        } else {
            BucketKey(false, opt.providerId, modelEffortBaseKey(opt.modelId ?: opt.title))
        }
        grouped.getOrPut(key) { ArrayList(4) }.add(opt)
    }

    val normalizedPref = preferredEffort?.lowercase(Locale.ROOT)?.let {
        if (it == "xhigh") "extra high" else it
    }
    return grouped.values.map { variants ->
        val selectedVariant = variants.firstOrNull { overrideChoice != null && overrideChoice == it.choice }
        val rep = selectedVariant
            ?: normalizedPref?.let { pref ->
                variants.firstOrNull { v ->
                    formatModelDisplay(v.modelId ?: v.title).second?.equals(pref, ignoreCase = true) == true
                }
            }
            ?: variants.firstOrNull { formatModelDisplay(it.modelId ?: it.title).second.equals("High", ignoreCase = true) }
            ?: variants.firstOrNull { formatModelDisplay(it.modelId ?: it.title).second.equals("Medium", ignoreCase = true) }
            ?: variants.first()
        val badge = if (rep.group) null else formatCompactModelLabel(rep.modelId ?: rep.title).second
        GroupedModelOption(
            representative = rep,
            variants = variants,
            selected = selectedVariant != null,
            badge = badge,
        )
    }
}

private val KNOWN_EFFORT_SUFFIXES = linkedMapOf(
    "xhigh" to "Extra High",
    "high" to "High",
    "medium" to "Medium",
    "low" to "Low",
    "minimal" to "Minimal",
    "none" to "None",
    "thinking" to "Thinking",
    "max" to "Max",
)
