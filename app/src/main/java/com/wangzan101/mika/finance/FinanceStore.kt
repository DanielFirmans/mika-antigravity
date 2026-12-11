package com.wangzan101.mika.finance

import com.wangzan101.mika.core.workspace.AtomicFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Thread-safe persistent JSON store for Smart Finance (`settings/smart-finance.json`).
 */
class FinanceStore(
    private val settingsDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val file = File(settingsDir, FILE_NAME)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val _state = MutableStateFlow(loadInitial())
    val state: StateFlow<FinancePersistedState> = _state.asStateFlow()

    private fun loadInitial(): FinancePersistedState {
        if (!file.isFile) {
            val seed = seedStarterState()
            writeState(seed)
            return seed
        }
        return runCatching {
            json.decodeFromString(FinancePersistedState.serializer(), file.readText())
        }.getOrDefault(FinancePersistedState())
    }

    private fun seedStarterState(): FinancePersistedState {
        val starterCards = listOf(
            WalletCard(
                id = "card_uob",
                name = "UOB Preferred Cash",
                kind = CardKind.Debit,
                currencyCode = "IDR",
                balance = 0.0,
                skinPreset = CardSkinPreset.UobBlue,
            ),
            WalletCard(
                id = "card_chase_debit",
                name = "Chase Pay Debit",
                kind = CardKind.Debit,
                currencyCode = "USD",
                additionalCurrencies = listOf("IDR"),
                balance = 0.0,
                skinPreset = CardSkinPreset.ChaseDebit,
            ),
            WalletCard(
                id = "card_dbs",
                name = "DBS Multi-Currency",
                kind = CardKind.Debit,
                currencyCode = "SGD",
                additionalCurrencies = listOf("IDR", "USD"),
                balance = 0.0,
                skinPreset = CardSkinPreset.DbsPlatinum,
            ),
            WalletCard(
                id = "card_sapphire",
                name = "Sapphire Reserve",
                kind = CardKind.Credit,
                currencyCode = "IDR",
                balance = 0.0,
                creditLimit = 50_000_000.0,
                skinPreset = CardSkinPreset.SapphireReserve,
            ),
            WalletCard(
                id = "card_xpresi",
                name = "Xpresi Debit",
                kind = CardKind.Debit,
                currencyCode = "IDR",
                balance = 0.0,
                skinPreset = CardSkinPreset.XpresiDebit,
            ),
            WalletCard(
                id = "card_bilibili",
                name = "Bilibili UnionPay BOC",
                kind = CardKind.Debit,
                currencyCode = "CNY",
                additionalCurrencies = listOf("IDR"),
                balance = 0.0,
                skinPreset = CardSkinPreset.BilibiliBoc,
            ),
        )
        return FinancePersistedState(cards = starterCards)
    }

    fun current(): FinancePersistedState = _state.value

    fun update(transform: (FinancePersistedState) -> FinancePersistedState) {
        synchronized(lock) {
            val next = transform(_state.value)
            _state.value = next
            writeState(next)
        }
    }

    fun setBaseCurrency(code: String) = update {
        it.copy(baseCurrency = CurrencyCatalog.spec(code).code)
    }

    fun setHideBalances(hide: Boolean) = update { it.copy(hideBalances = hide) }

    fun setMonthlyBudget(budget: Double) = update { it.copy(monthlyBudget = budget.coerceAtLeast(0.0)) }

    fun setBankNotifCapture(enabled: Boolean) = update { it.copy(bankNotifCaptureEnabled = enabled) }

    fun addCategory(name: String) = update { cur ->
        val clean = name.trim()
        if (clean.isEmpty() || clean in cur.categories) cur
        else cur.copy(categories = cur.categories + clean)
    }

    fun upsertCard(card: WalletCard) = update { cur ->
        val exists = cur.cards.any { it.id == card.id }
        val next = if (exists) cur.cards.map { if (it.id == card.id) card else it } else cur.cards + card
        cur.copy(cards = next)
    }

    fun deleteCard(cardId: String) = update { cur ->
        cur.copy(cards = cur.cards.filterNot { it.id == cardId })
    }

    fun upsertRecurring(rule: RecurringRule) = update { cur ->
        val exists = cur.recurringRules.any { it.id == rule.id }
        val next = if (exists) cur.recurringRules.map { if (it.id == rule.id) rule else it } else cur.recurringRules + rule
        cur.copy(recurringRules = next)
    }

    fun deleteRecurring(ruleId: String) = update { cur ->
        cur.copy(recurringRules = cur.recurringRules.filterNot { it.id == ruleId })
    }

    fun updateFxRates(ratesToIdr: Map<String, Double>) = update { cur ->
        cur.copy(fxRatesToIdr = ratesToIdr, fxUpdatedAtMs = clock())
    }

    private fun writeState(state: FinancePersistedState) {
        runCatching {
            settingsDir.mkdirs()
            AtomicFiles.write(file, json.encodeToString(FinancePersistedState.serializer(), state), durable = false)
        }
    }

    companion object {
        private const val FILE_NAME = "smart-finance.json"
    }
}
