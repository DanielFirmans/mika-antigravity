package com.wangzan101.mika.chat.ui

import com.wangzan101.mika.core.model.Capabilities
import com.wangzan101.mika.core.model.ChatModel
import com.wangzan101.mika.core.model.ListedModel
import com.wangzan101.mika.core.model.Message
import com.wangzan101.mika.core.model.ModelReply
import com.wangzan101.mika.core.model.StopReason
import com.wangzan101.mika.core.model.ToolSpec
import com.wangzan101.mika.core.model.Usage
import com.wangzan101.mika.settings.AesGcmKeyCipher
import com.wangzan101.mika.settings.ModelChoice
import com.wangzan101.mika.settings.ProviderConfig
import com.wangzan101.mika.settings.ProviderStore
import com.wangzan101.mika.settings.connect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.KeyGenerator

class MainModelDisplayTest {
    @get:Rule val tmp = TemporaryFolder()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private fun store() = ProviderStore(tmp.root, AesGcmKeyCipher { key }, userAgent = "Mika/test") { cfg, _, _, _ ->
        FakeModel(cfg.model, cfg.capabilities)
    }

    @Test fun formatsGeminiModelWithEffortBadge() {
        assertEquals("Gemini 4 Hydrogen" to "High", formatModelDisplay("gemini-4-hydrogen-high"))
        assertEquals("Gemini 2.5 Pro" to null, formatModelDisplay("gemini-2-5-pro"))
        assertEquals("Gemini 4 Neon" to "Medium", formatModelDisplay("gemini-4-neon-medium"))
    }

    @Test fun formatsClaudeAndGptVersionNumbersWithDots() {
        assertEquals("Claude Opus 4.5" to "Medium", formatModelDisplay("claude-opus-4-5-medium"))
        assertEquals("GPT 5.2" to "Extra High", formatModelDisplay("gpt-5-2-xhigh"))
    }

    @Test fun preservesCustomSlashModelNamesWithoutHumanizing() {
        assertEquals("deepseek/deepseek-r1" to null, formatModelDisplay("deepseek/deepseek-r1"))
        assertEquals("qwen2.5:14b-instruct" to null, formatModelDisplay("qwen2.5:14b-instruct"))
    }

    @Test fun compactsModelLabelsCleanlyWithoutRedundantPrefix() {
        assertEquals("Neon 4" to "High", formatCompactModelLabel("gemini-4-neon-high"))
        assertEquals("Hydrogen 4" to "High", formatCompactModelLabel("gemini-4-hydrogen-high"))
        assertEquals("Carbon 4" to "Medium", formatCompactModelLabel("gemini-4-carbon-medium"))
        assertEquals("Orch Neon" to "Extra High", formatCompactModelLabel("orchestrator-neon-xhigh"))
        assertEquals("Orch Argon" to null, formatCompactModelLabel("Orchestrator (Argon)"))
        assertEquals("Sonnet 5.5" to "High", formatCompactModelLabel("claude-sonnet-5-5-high"))
        assertEquals("Opus 5.5" to "Medium", formatCompactModelLabel("claude-opus-5-5-medium"))
    }

    @Test fun collapsesEffortVariantsToSingleRowPerModelAndProvider() {
        val opts = listOf(
            MainModelOption(ModelChoice.Model("c1"), "gemini-4-neon-low", "Antigravity", providerId = "p1", modelId = "gemini-4-neon-low"),
            MainModelOption(ModelChoice.Model("c2"), "gemini-4-neon-medium", "Antigravity", providerId = "p1", modelId = "gemini-4-neon-medium"),
            MainModelOption(ModelChoice.Model("c3"), "gemini-4-neon-high", "Antigravity", providerId = "p1", modelId = "gemini-4-neon-high"),
            MainModelOption(ModelChoice.Model("c4"), "gemini-4-neon-xhigh", "Antigravity", providerId = "p1", modelId = "gemini-4-neon-xhigh"),
            MainModelOption(ModelChoice.Model("c5"), "gemini-4-carbon-medium", "Antigravity", providerId = "p1", modelId = "gemini-4-carbon-medium"),
        )
        val grouped = groupModelOptions(opts, overrideChoice = ModelChoice.Model("c4"))
        assertEquals(2, grouped.size)
        assertEquals(ModelChoice.Model("c4"), grouped[0].representative.choice)
        assertEquals(true, grouped[0].selected)
        assertEquals("Extra High", grouped[0].badge)
        assertEquals(4, grouped[0].variants.size)
        assertEquals(ModelChoice.Model("c5"), grouped[1].representative.choice)
        assertEquals(false, grouped[1].selected)
        assertEquals("Medium", grouped[1].badge)
    }

    @Test fun exposesUnconfiguredProviderModelsAndResolvesOnPick() {
        val s = store()
        val p = s.connect(
            "Antigravity",
            ProviderConfig.Kind.Antigravity,
            "https://antigravity.test/v1",
            "tok",
            listOf(ListedModel("gemini-4-hydrogen-high"), ListedModel("claude-sonnet-4-5-medium")),
        )
        val catalog = ProviderMainModelCatalog(s)
        val options = catalog.options()
        assertEquals(listOf("gemini-4-hydrogen-high", "claude-sonnet-4-5-medium"), options.map { it.title })
        assertNull(options[1].choice)

        val resolved = catalog.resolveOption(options[1]) as? ModelChoice.Model
        assertNotNull(resolved)
        assertEquals("claude-sonnet-4-5-medium", catalog.label(resolved!!))
        assertEquals(p.id, s.configs.value.first { it.id == resolved.configId }.providerId)
    }

    private class FakeModel(override val name: String, override val capabilities: Capabilities) : ChatModel {
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply =
            ModelReply(emptyList(), StopReason.EndTurn, Usage(1, 1))
    }
}
