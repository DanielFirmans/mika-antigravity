package com.wangzan101.mika.finance

import com.wangzan101.mika.core.workspace.AtomicFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * Thread-safe persistent JSON store for Smart Finance (`settings/smart-finance.json`).
 */
class FinanceStore(
    private val settingsDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
    private val onChanged: (() -> Unit)? = null,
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
        val loaded = runCatching {
            json.decodeFromString(FinancePersistedState.serializer(), file.readText())
        }.getOrDefault(FinancePersistedState())
        if (loaded.assets.isEmpty() && loaded.assetCategories == LEGACY_DEFAULT_ASSET_CATEGORIES) {
            val cleaned = loaded.copy(assetCategories = emptyList())
            writeState(cleaned)
            return cleaned
        }
        return loaded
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
        onChanged?.invoke()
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

    fun addAssetCategory(name: String) = update { cur ->
        val clean = name.trim()
        if (clean.isEmpty() || clean in cur.assetCategories) cur
        else cur.copy(assetCategories = cur.assetCategories + clean)
    }

    fun removeAssetCategory(name: String) = update { cur ->
        val clean = name.trim()
        cur.copy(assetCategories = cur.assetCategories.filterNot { it.equals(clean, ignoreCase = true) })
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

    fun setImpulseThresholdIdr(thresholdIdr: Double) = update { cur ->
        cur.copy(impulseThresholdIdr = thresholdIdr.coerceAtLeast(0.0))
    }

    fun addWishlistItem(
        title: String,
        amount: Double,
        currencyCode: String = "IDR",
        category: String = "Belanja",
        note: String = "",
        coolingHours: Int = 48,
    ): WishlistItem? {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty() || amount <= 0.0) return null
        val now = clock()
        val safeHours = coolingHours.coerceIn(0, 24 * 30)
        val item = WishlistItem(
            id = "wish_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            title = cleanTitle.take(120),
            amount = amount,
            currencyCode = CurrencyCatalog.spec(currencyCode).code,
            category = category.trim().ifEmpty { "Belanja" },
            note = note.trim().take(240),
            coolingHours = safeHours,
            createdAtMs = now,
            unlockAtMs = now + safeHours * 3_600_000L,
            status = WishlistStatus.Cooling,
        )
        update { cur -> cur.copy(wishlist = listOf(item) + cur.wishlist) }
        return item
    }

    fun skipWishlistItem(id: String): WishlistItem? {
        var result: WishlistItem? = null
        val now = clock()
        update { cur ->
            val target = cur.wishlist.firstOrNull { it.id == id && it.status == WishlistStatus.Cooling }
                ?: return@update cur
            val savedIdr = CurrencyCatalog.convert(target.amount, target.currencyCode, "IDR", cur.fxRatesToIdr)
            val nextItem = target.copy(status = WishlistStatus.Skipped, resolvedAtMs = now)
            result = nextItem
            cur.copy(
                wishlist = cur.wishlist.map { if (it.id == id) nextItem else it },
                impulseSavedTotalIdr = cur.impulseSavedTotalIdr + savedIdr,
            )
        }
        return result
    }

    fun markWishlistPurchased(id: String, cardId: String): WishlistItem? {
        var result: WishlistItem? = null
        val now = clock()
        update { cur ->
            val target = cur.wishlist.firstOrNull { it.id == id && it.status == WishlistStatus.Cooling }
                ?: return@update cur
            val nextItem = target.copy(
                status = WishlistStatus.Purchased,
                resolvedAtMs = now,
                boughtCardId = cardId,
            )
            result = nextItem
            cur.copy(wishlist = cur.wishlist.map { if (it.id == id) nextItem else it })
        }
        return result
    }

    fun deleteWishlistItem(id: String): Boolean {
        var removed = false
        update { cur ->
            val filtered = cur.wishlist.filterNot { it.id == id }
            removed = filtered.size != cur.wishlist.size
            if (removed) cur.copy(wishlist = filtered) else cur
        }
        return removed
    }

    private fun writeState(state: FinancePersistedState) {
        runCatching {
            settingsDir.mkdirs()
            AtomicFiles.write(file, json.encodeToString(FinancePersistedState.serializer(), state), durable = false)
        }
    }

    companion object {
        private const val FILE_NAME = "smart-finance.json"
        private val LEGACY_DEFAULT_ASSET_CATEGORIES = listOf("Portofolio", "Cash", "Crypto", "Emas", "Saham", "Reksadana")
    }
}
