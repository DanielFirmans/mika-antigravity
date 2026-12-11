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
        lower.startsWith("gpt-")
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
            else -> cur.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString() }
        }
        i++
    }
    return out.joinToString(" ").ifEmpty { base } to badge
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
