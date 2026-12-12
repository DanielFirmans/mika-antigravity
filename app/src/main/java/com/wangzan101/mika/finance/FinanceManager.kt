package com.wangzan101.mika.finance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.cap.phone.a11y.PhoneOcr
import com.wangzan101.mika.obsidian.ObsidianMarkdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class FinanceOverviewSummary(
    val baseCurrency: String,
    val totalCashBalanceBase: Double,
    val totalPortfolioValueBase: Double,
    val totalPortfolioCostBase: Double,
    val totalUnrealizedPnLBase: Double,
    val totalUnrealizedPnLPct: Double,
    val totalNetWorthBase: Double,
    val startOfMonthBase: Double,
    val moneyInBase: Double,
    val spentThisMonthBase: Double,
    val usedPctOfAvailable: Int,
    val monthlyBudgetBase: Double,
    val leftToSpendBase: Double,
    val daysLeftInMonth: Int,
    val upcomingBillsBase: Double,
    val upcomingIncomeBase: Double,
    val cardBillsBase: Double,
    val subscriptionsBase: Double,
    val balanceForecastBase: Double,
    val previousMonthDeltaBase: Double = 0.0,
    val previousMonthDeltaPct: Double = 0.0,
    val categoryTotals: List<Pair<String, Double>>,
)

/**
 * Coordinates Smart Finance accounting, recurring salaries/bills, multi-currency FX conversion,
 * live Crypto/Asset PnL (CoinGecko/Binance/ER-API without API keys), receipt OCR, CSV import/export,
 * and opt-in banking/QRIS notification capture.
 */
class FinanceManager(private val app: MikaApp) {
    val store = FinanceStore(
        settingsDir = File(app.filesDir, "settings"),
        onChanged = { com.wangzan101.mika.widget.WidgetThemeHelper.refreshFinanceWidgets(app) },
    )
    val state: StateFlow<FinancePersistedState> = store.state

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    init {
        app.appScope.launch(Dispatchers.IO) {
            processDueRecurringRules()
        }
    }

    fun processDueRecurringRules(nowMs: Long = System.currentTimeMillis()): Int {
        var applied = 0
        store.update { cur ->
            var cards = cur.cards.toMutableList()
            val addedTx = mutableListOf<FinanceTransaction>()
            val nextRules = cur.recurringRules.map { rule ->
                if (!rule.enabled || rule.frequency == RepeatFrequency.None || rule.nextDueAtMs > nowMs) {
                    rule
                } else {
                    var cursorDue = rule.nextDueAtMs
                    var iterations = 0
                    while (cursorDue <= nowMs && iterations < 12) {
                        val cardIdx = cards.indexOfFirst { it.id == rule.cardId }
                        if (cardIdx >= 0) {
                            val card = cards[cardIdx]
                            val txAmountInCard = CurrencyCatalog.convert(
                                rule.amount,
                                rule.currencyCode,
                                card.currencyCode,
                                cur.fxRatesToIdr,
                            )
                            val delta = if (rule.type == TxType.Payment) txAmountInCard else -txAmountInCard
                            cards[cardIdx] = card.copy(balance = card.balance + delta)
                            addedTx += FinanceTransaction(
                                id = newId("tx"),
                                type = rule.type,
                                amount = rule.amount,
                                currencyCode = rule.currencyCode,
                                cardId = rule.cardId,
                                merchantOrNote = rule.title,
                                category = rule.category,
                                repeat = rule.frequency,
                                timestampMs = cursorDue,
                                source = TxSource.AutoSalary,
                            )
                            applied++
                        }
                        cursorDue = advanceDate(cursorDue, rule.frequency)
                        iterations++
                    }
                    rule.copy(nextDueAtMs = cursorDue)
                }
            }
            if (applied == 0) cur
            else cur.copy(
                cards = cards,
                transactions = (addedTx + cur.transactions).sortedByDescending { it.timestampMs },
                recurringRules = nextRules,
            )
        }
        return applied
    }

    fun logTransaction(
        type: TxType,
        amount: Double,
        currencyCode: String,
        cardId: String,
        toCardId: String? = null,
        merchantOrNote: String = "",
        category: String = "Jajan",
        isOnline: Boolean = false,
        repeat: RepeatFrequency = RepeatFrequency.None,
        pending: Boolean = false,
        tags: List<String> = emptyList(),
        adminFee: Double = 0.0,
        reimbursed: Boolean = false,
        excludeFromReports: Boolean = false,
        timestampMs: Long = System.currentTimeMillis(),
        source: TxSource = TxSource.Manual,
        isSubscription: Boolean = false,
    ): FinanceTransaction? {
        if (amount <= 0.0) return null
        var created: FinanceTransaction? = null
        store.update { cur ->
            val srcCard = cur.cards.firstOrNull { it.id == cardId } ?: return@update cur
            val cleanCurrency = CurrencyCatalog.spec(currencyCode).code
            val tx = FinanceTransaction(
                id = newId("tx"),
                type = type,
                amount = amount,
                currencyCode = cleanCurrency,
                cardId = cardId,
                toCardId = toCardId,
                merchantOrNote = merchantOrNote.trim(),
                category = category.trim().ifEmpty { "Jajan" },
                isOnline = isOnline,
                repeat = repeat,
                pending = pending,
                tags = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                adminFee = adminFee.coerceAtLeast(0.0),
                reimbursed = reimbursed,
                excludeFromReports = excludeFromReports,
                timestampMs = timestampMs,
                source = source,
            )
            created = tx

            var nextCards = cur.cards
            if (!pending) {
                nextCards = applyTransactionBalanceDelta(cur.cards, tx, reverse = false, liveRates = cur.fxRatesToIdr)
            }

            val nextRules = if (repeat != RepeatFrequency.None && type != TxType.Transfer) {
                val rule = RecurringRule(
                    id = newId("rec"),
                    title = tx.merchantOrNote.ifEmpty { tx.category },
                    type = type,
                    amount = amount,
                    currencyCode = cleanCurrency,
                    cardId = cardId,
                    category = tx.category,
                    frequency = repeat,
                    nextDueAtMs = advanceDate(timestampMs, repeat),
                    enabled = true,
                    isSubscription = isSubscription || (type == TxType.Charge && repeat == RepeatFrequency.Monthly),
                )
                cur.recurringRules + rule
            } else {
                cur.recurringRules
            }

            val nextCats = if (tx.category in cur.categories) cur.categories else cur.categories + tx.category
            cur.copy(
                cards = nextCards,
                transactions = (listOf(tx) + cur.transactions).sortedByDescending { it.timestampMs },
                recurringRules = nextRules,
                categories = nextCats,
            )
        }
        return created
    }

    fun markPendingBilled(txId: String): Boolean {
        var changed = false
        store.update { cur ->
            val target = cur.transactions.firstOrNull { it.id == txId && it.pending } ?: return@update cur
            changed = true
            val nextCards = applyTransactionBalanceDelta(cur.cards, target, reverse = false, liveRates = cur.fxRatesToIdr)
            val nextTx = cur.transactions.map { if (it.id == txId) it.copy(pending = false) else it }
            cur.copy(cards = nextCards, transactions = nextTx)
        }
        return changed
    }

    fun editTransaction(txId: String, updated: FinanceTransaction): Boolean {
        var changed = false
        store.update { cur ->
            val oldTx = cur.transactions.firstOrNull { it.id == txId } ?: return@update cur
            changed = true
            var cards = if (!oldTx.pending) {
                applyTransactionBalanceDelta(cur.cards, oldTx, reverse = true, liveRates = cur.fxRatesToIdr)
            } else cur.cards
            val normalized = updated.copy(
                id = oldTx.id,
                currencyCode = CurrencyCatalog.spec(updated.currencyCode).code,
                merchantOrNote = updated.merchantOrNote.trim(),
                category = updated.category.trim().ifEmpty { "Jajan" },
                tags = updated.tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                adminFee = updated.adminFee.coerceAtLeast(0.0),
            )
            if (!normalized.pending) {
                cards = applyTransactionBalanceDelta(cards, normalized, reverse = false, liveRates = cur.fxRatesToIdr)
            }
            val nextCats = if (normalized.category in cur.categories) cur.categories else cur.categories + normalized.category
            cur.copy(
                cards = cards,
                transactions = cur.transactions.map { if (it.id == txId) normalized else it }.sortedByDescending { it.timestampMs },
                categories = nextCats,
            )
        }
        return changed
    }

    fun deleteTransaction(txId: String): Boolean {
        var removed = false
        store.update { cur ->
            val target = cur.transactions.firstOrNull { it.id == txId } ?: return@update cur
            removed = true
            val nextCards = if (!target.pending) {
                applyTransactionBalanceDelta(cur.cards, target, reverse = true, liveRates = cur.fxRatesToIdr)
            } else cur.cards
            cur.copy(cards = nextCards, transactions = cur.transactions.filterNot { it.id == txId })
        }
        return removed
    }

    fun addWishlistItem(
        title: String,
        amount: Double,
        currencyCode: String = "IDR",
        category: String = "Belanja",
        note: String = "",
        coolingHours: Int = 48,
    ): WishlistItem? = store.addWishlistItem(title, amount, currencyCode, category, note, coolingHours)

    fun skipWishlistItem(id: String): WishlistItem? = store.skipWishlistItem(id)

    fun deleteWishlistItem(id: String): Boolean = store.deleteWishlistItem(id)

    /** Converts a wishlist item into a real Charge transaction and marks it purchased. */
    fun buyWishlistItem(
        id: String,
        cardId: String,
        bypassCooling: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): FinanceTransaction? {
        val item = store.current().wishlist.firstOrNull { it.id == id && it.status == WishlistStatus.Cooling }
            ?: return null
        if (!bypassCooling && !item.isCoolingDone(nowMs)) return null
        val tx = logTransaction(
            type = TxType.Charge,
            amount = item.amount,
            currencyCode = item.currencyCode,
            cardId = cardId,
            merchantOrNote = item.title,
            category = item.category,
            isOnline = true,
            source = TxSource.Manual,
        ) ?: return null
        store.markWishlistPurchased(id, cardId)
        return tx
    }

    private fun applyTransactionBalanceDelta(
        cards: List<WalletCard>,
        tx: FinanceTransaction,
        reverse: Boolean,
        liveRates: Map<String, Double>,
    ): List<WalletCard> {
        val sign = if (reverse) -1.0 else 1.0
        return cards.map { card ->
            when {
                tx.type == TxType.Transfer && card.id == tx.cardId -> {
                    val outInCard = CurrencyCatalog.convert(tx.amount + tx.adminFee, tx.currencyCode, card.currencyCode, liveRates)
                    card.copy(balance = card.balance - (outInCard * sign))
                }
                tx.type == TxType.Transfer && card.id == tx.toCardId -> {
                    val inInCard = CurrencyCatalog.convert(tx.amount, tx.currencyCode, card.currencyCode, liveRates)
                    card.copy(balance = card.balance + (inInCard * sign))
                }
                tx.type == TxType.Charge && card.id == tx.cardId -> {
                    val outInCard = CurrencyCatalog.convert(tx.amount + tx.adminFee, tx.currencyCode, card.currencyCode, liveRates)
                    card.copy(balance = card.balance - (outInCard * sign))
                }
                tx.type == TxType.Payment && card.id == tx.cardId -> {
                    val inInCard = CurrencyCatalog.convert(tx.amount - tx.adminFee, tx.currencyCode, card.currencyCode, liveRates)
                    card.copy(balance = card.balance + (inInCard * sign))
                }
                else -> card
            }
        }
    }

    fun addRecurringRule(
        title: String,
        type: TxType,
        amount: Double,
        currencyCode: String,
        cardId: String,
        category: String,
        frequency: RepeatFrequency,
        nextDueAtMs: Long,
        isSubscription: Boolean = false,
    ): RecurringRule {
        val rule = RecurringRule(
            id = newId("rec"),
            title = title.trim(),
            type = type,
            amount = amount,
            currencyCode = CurrencyCatalog.spec(currencyCode).code,
            cardId = cardId,
            category = category.trim().ifEmpty { if (type == TxType.Payment) "Gaji" else "Tagihan" },
            frequency = frequency,
            nextDueAtMs = nextDueAtMs,
            enabled = true,
            isSubscription = isSubscription,
        )
        store.upsertRecurring(rule)
        return rule
    }

    fun addAssetLot(
        symbol: String,
        name: String? = null,
        kind: AssetKind = AssetKind.Crypto,
        side: LotSide = LotSide.Buy,
        quantity: Double,
        pricePerUnit: Double,
        currencyCode: String = "IDR",
        fee: Double = 0.0,
        note: String = "",
        categoryGroup: String = "",
    ): PortfolioAsset {
        val cleanSym = symbol.trim().uppercase(Locale.ROOT)
        val cleanGroup = categoryGroup.trim()
        val lot = PortfolioLot(
            id = newId("lot"),
            side = side,
            quantity = quantity,
            pricePerUnit = pricePerUnit,
            currencyCode = CurrencyCatalog.spec(currencyCode).code,
            fee = fee,
            timestampMs = System.currentTimeMillis(),
            note = note.trim(),
        )
        var result: PortfolioAsset? = null
        store.update { cur ->
            val existing = cur.assets.firstOrNull { it.symbol.equals(cleanSym, ignoreCase = true) }
            val updatedAsset = if (existing != null) {
                existing.copy(
                    lots = existing.lots + lot,
                    categoryGroup = cleanGroup.ifEmpty { existing.categoryGroup },
                )
            } else {
                PortfolioAsset(
                    id = newId("asset"),
                    symbol = cleanSym,
                    name = name?.trim()?.takeIf { it.isNotEmpty() } ?: defaultAssetName(cleanSym),
                    kind = kind,
                    coingeckoId = MarketPriceFetcher.COINGECKO_IDS[cleanSym],
                    lots = listOf(lot),
                    categoryGroup = cleanGroup.ifEmpty { "Portofolio" },
                )
            }
            result = updatedAsset
            val nextList = if (existing != null) {
                cur.assets.map { if (it.id == existing.id) updatedAsset else it }
            } else {
                cur.assets + updatedAsset
            }
            val nextGroups = if (cleanGroup.isNotEmpty() && cleanGroup !in cur.assetCategories) {
                cur.assetCategories + cleanGroup
            } else {
                cur.assetCategories
            }
            cur.copy(assets = nextList, assetCategories = nextGroups)
        }
        return result!!
    }

    fun setManualAssetPrice(assetId: String, priceInBaseCurrency: Double?) {
        store.update { cur ->
            val priceIdr = priceInBaseCurrency?.let { CurrencyCatalog.convert(it, cur.baseCurrency, "IDR", cur.fxRatesToIdr) }
            cur.copy(
                assets = cur.assets.map { a ->
                    if (a.id == assetId) a.copy(manualPriceIdr = priceIdr, priceUpdatedAtMs = System.currentTimeMillis()) else a
                },
            )
        }
    }

    fun addManualAsset(
        name: String,
        valueInCurrency: Double,
        currencyCode: String = "IDR",
        categoryGroup: String = "Portofolio",
        kind: AssetKind = AssetKind.Other,
        notes: String = "",
    ): PortfolioAsset {
        val cleanName = name.trim().ifEmpty { "Asset" }
        val cleanSym = cleanName.uppercase(Locale.ROOT).filter { it.isLetterOrDigit() }.take(8).ifEmpty { "ASSET" }
        val cleanCur = CurrencyCatalog.spec(currencyCode).code
        val valueIdr = CurrencyCatalog.convert(valueInCurrency, cleanCur, "IDR", store.current().fxRatesToIdr)
        val now = System.currentTimeMillis()
        val asset = PortfolioAsset(
            id = newId("asset"),
            symbol = cleanSym,
            name = cleanName,
            kind = kind,
            lots = listOf(
                PortfolioLot(
                    id = newId("lot"),
                    side = LotSide.Buy,
                    quantity = 1.0,
                    pricePerUnit = valueInCurrency,
                    currencyCode = cleanCur,
                    timestampMs = now,
                    note = notes.trim(),
                ),
            ),
            manualPriceIdr = valueIdr,
            priceUpdatedAtMs = now,
            categoryGroup = categoryGroup.trim().ifEmpty { "Portofolio" },
            notes = notes.trim(),
        )
        store.update { cur ->
            val cleanCustomGroup = categoryGroup.trim()
            val nextGroups = if (cleanCustomGroup.isNotEmpty() && cleanCustomGroup !in cur.assetCategories) {
                cur.assetCategories + cleanCustomGroup
            } else {
                cur.assetCategories
            }
            cur.copy(assets = cur.assets + asset, assetCategories = nextGroups)
        }
        return asset
    }

    fun updateAssetDetails(
        assetId: String,
        name: String,
        symbol: String,
        kind: AssetKind,
        categoryGroup: String,
        notes: String,
        manualValueInCurrency: Double? = null,
        currencyCode: String = "IDR",
        quantity: Double? = null,
        avgBuyPrice: Double? = null,
    ): Boolean {
        var found = false
        val cleanCur = CurrencyCatalog.spec(currencyCode).code
        val now = System.currentTimeMillis()
        store.update { cur ->
            val nextAssets = cur.assets.map { a ->
                if (a.id != assetId) return@map a
                found = true
                val nextLots = when {
                    quantity != null && quantity > 0.0 && avgBuyPrice != null && avgBuyPrice >= 0.0 -> {
                        listOf(
                            PortfolioLot(
                                id = a.lots.firstOrNull()?.id ?: newId("lot"),
                                side = LotSide.Buy,
                                quantity = quantity,
                                pricePerUnit = avgBuyPrice,
                                currencyCode = cleanCur,
                                timestampMs = a.lots.firstOrNull()?.timestampMs ?: now,
                                note = notes.trim(),
                            ),
                        )
                    }
                    manualValueInCurrency != null && a.lots.isEmpty() -> {
                        listOf(
                            PortfolioLot(
                                id = newId("lot"),
                                side = LotSide.Buy,
                                quantity = 1.0,
                                pricePerUnit = manualValueInCurrency,
                                currencyCode = cleanCur,
                                timestampMs = now,
                            ),
                        )
                    }
                    else -> a.lots
                }
                val qty = nextLots.sumOf { if (it.side == LotSide.Buy) it.quantity else -it.quantity }.coerceAtLeast(1.0)
                val nextManualIdr = manualValueInCurrency?.let { v ->
                    val totalIdr = CurrencyCatalog.convert(v, cleanCur, "IDR", cur.fxRatesToIdr)
                    totalIdr / qty
                }
                a.copy(
                    name = name.trim().ifEmpty { a.name },
                    symbol = symbol.trim().uppercase(Locale.ROOT).ifEmpty { a.symbol },
                    kind = kind,
                    categoryGroup = categoryGroup.trim().ifEmpty { a.categoryGroup },
                    notes = notes.trim(),
                    lots = nextLots,
                    manualPriceIdr = nextManualIdr,
                    priceUpdatedAtMs = now,
                )
            }
            if (!found) cur
            else {
                val grp = categoryGroup.trim()
                val nextGroups = if (grp.isNotEmpty() && grp !in cur.assetCategories) cur.assetCategories + grp else cur.assetCategories
                cur.copy(assets = nextAssets, assetCategories = nextGroups)
            }
        }
        return found
    }

    fun addCashWallet(name: String, initialBalance: Double, currencyCode: String = "IDR"): WalletCard {
        val card = WalletCard(
            id = newId("cash"),
            name = name.trim().ifEmpty { "Cash Wallet" },
            kind = CardKind.Cash,
            currencyCode = CurrencyCatalog.spec(currencyCode).code,
            balance = initialBalance,
            skinPreset = CardSkinPreset.GradientEmerald,
        )
        store.upsertCard(card)
        return card
    }

    fun deleteAsset(assetId: String) {
        store.update { cur -> cur.copy(assets = cur.assets.filterNot { it.id == assetId }) }
    }

    suspend fun refreshMarketPricesAndFx(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val fx = MarketPriceFetcher.fetchFxRatesToIdr(client)
            val currentRates = fx ?: store.current().fxRatesToIdr
            if (fx != null) {
                store.updateFxRates(fx)
            }
            val usdToIdr = CurrencyCatalog.rateToIdr("USD", currentRates)
            val assets = store.current().assets
            val quotes = MarketPriceFetcher.fetchCryptoQuotes(client, assets, usdToIdr)
            if (quotes.isNotEmpty()) {
                val now = System.currentTimeMillis()
                store.update { cur ->
                    cur.copy(
                        assets = cur.assets.map { asset ->
                            val q = quotes[asset.id] ?: return@map asset
                            asset.copy(
                                lastMarketPriceUsd = q.priceUsd ?: asset.lastMarketPriceUsd,
                                lastMarketPriceIdr = q.priceIdr ?: asset.lastMarketPriceIdr,
                                priceChange24hPct = q.change24hPct ?: asset.priceChange24hPct,
                                priceUpdatedAtMs = now,
                            )
                        },
                    )
                }
            }
            "Updated FX (${fx?.size ?: 0}) & ${quotes.size} asset quotes"
        }
    }

    fun cardMonthStats(card: WalletCard, year: Int, monthZeroBased: Int): CardMonthStats {
        val cur = store.current()
        val (monthStart, monthEnd) = monthBounds(year, monthZeroBased)
        val rates = cur.fxRatesToIdr
        val cardTx = cur.transactions.filter { it.cardId == card.id || it.toCardId == card.id }

        fun cardDelta(tx: FinanceTransaction): Double {
            if (tx.pending) return 0.0
            return when {
                tx.type == TxType.Transfer && tx.cardId == card.id ->
                    -CurrencyCatalog.convert(tx.amount + tx.adminFee, tx.currencyCode, card.currencyCode, rates)
                tx.type == TxType.Transfer && tx.toCardId == card.id ->
                    CurrencyCatalog.convert(tx.amount, tx.currencyCode, card.currencyCode, rates)
                tx.type == TxType.Charge && tx.cardId == card.id ->
                    -CurrencyCatalog.convert(tx.amount + tx.adminFee, tx.currencyCode, card.currencyCode, rates)
                tx.type == TxType.Payment && tx.cardId == card.id ->
                    CurrencyCatalog.convert(tx.amount - tx.adminFee, tx.currencyCode, card.currencyCode, rates)
                else -> 0.0
            }
        }

        val deltaDuringMonth = cardTx.filter { it.timestampMs in monthStart until monthEnd }.sumOf(::cardDelta)
        val deltaAfterMonth = cardTx.filter { it.timestampMs >= monthEnd }.sumOf(::cardDelta)
        val endingBalance = card.balance - deltaAfterMonth
        val startOfMonth = endingBalance - deltaDuringMonth

        var moneyIn = 0.0
        var usedThisMonth = 0.0
        val monthList = cardTx.filter { it.timestampMs in monthStart until monthEnd }
            .sortedByDescending { it.timestampMs }
        for (tx in monthList) {
            val d = cardDelta(tx)
            if (d > 0.0) moneyIn += d else if (d < 0.0) usedThisMonth += abs(d)
        }

        return CardMonthStats(
            startOfMonth = startOfMonth,
            moneyIn = moneyIn,
            usedThisMonth = usedThisMonth,
            endingBalance = endingBalance,
            transactions = monthList,
        )
    }

    fun computeOverview(year: Int, monthZeroBased: Int): FinanceOverviewSummary {
        val cur = store.current()
        val base = cur.baseCurrency
        val rates = cur.fxRatesToIdr
        val (monthStart, monthEnd) = monthBounds(year, monthZeroBased)

        var totalCashBase = 0.0
        var startMonthBase = 0.0
        var moneyInBase = 0.0
        var usedCardsBase = 0.0
        var cardBillsBase = 0.0

        for (card in cur.cards) {
            val stats = cardMonthStats(card, year, monthZeroBased)
            totalCashBase += CurrencyCatalog.convert(card.balance, card.currencyCode, base, rates)
            startMonthBase += CurrencyCatalog.convert(stats.startOfMonth, card.currencyCode, base, rates)
            moneyInBase += CurrencyCatalog.convert(stats.moneyIn, card.currencyCode, base, rates)
            usedCardsBase += CurrencyCatalog.convert(stats.usedThisMonth, card.currencyCode, base, rates)
            if (card.kind == CardKind.Credit && card.balance < 0.0) {
                cardBillsBase += CurrencyCatalog.convert(abs(card.balance), card.currencyCode, base, rates)
            }
        }

        val monthTx = cur.transactions.filter { it.timestampMs in monthStart until monthEnd && !it.pending && !it.excludeFromReports }
        val spentThisMonthBase = monthTx.filter { it.type == TxType.Charge && !it.reimbursed }
            .sumOf { CurrencyCatalog.convert(it.amount + it.adminFee, it.currencyCode, base, rates) }

        val catMap = LinkedHashMap<String, Double>()
        for (tx in monthTx.filter { it.type == TxType.Charge && !it.reimbursed }) {
            val v = CurrencyCatalog.convert(tx.amount + tx.adminFee, tx.currencyCode, base, rates)
            catMap[tx.category] = (catMap[tx.category] ?: 0.0) + v
        }
        val categoryTotals = catMap.entries.sortedByDescending { it.value }.map { it.key to it.value }

        val denom = (startMonthBase + moneyInBase).coerceAtLeast(1.0)
        val usedPct = ((usedCardsBase / denom) * 100.0).toInt().coerceIn(0, 999)

        val portfolioValueIdr = cur.assets.sumOf { it.currentValueIdr(rates) }
        val portfolioCostIdr = cur.assets.sumOf { it.totalCostBasisIdr(rates) }
        val portfolioValBase = CurrencyCatalog.convert(portfolioValueIdr, "IDR", base, rates)
        val portfolioCostBase = CurrencyCatalog.convert(portfolioCostIdr, "IDR", base, rates)
        val pnlBase = portfolioValBase - portfolioCostBase
        val pnlPct = if (portfolioCostBase > 0.0) (pnlBase / portfolioCostBase) * 100.0 else 0.0

        val nowCal = Calendar.getInstance()
        val maxDay = nowCal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val daysLeft = (maxDay - nowCal.get(Calendar.DAY_OF_MONTH) + 1).coerceAtLeast(1)

        val activeRules = cur.recurringRules.filter { it.enabled }
        val upcomingBillsBase = activeRules.filter { it.type == TxType.Charge && it.nextDueAtMs < monthEnd }
            .sumOf { CurrencyCatalog.convert(it.amount, it.currencyCode, base, rates) }
        val upcomingIncomeBase = activeRules.filter { it.type == TxType.Payment && it.nextDueAtMs < monthEnd }
            .sumOf { CurrencyCatalog.convert(it.amount, it.currencyCode, base, rates) }
        val subscriptionsBase = activeRules.filter { it.isSubscription && it.type == TxType.Charge }
            .sumOf { CurrencyCatalog.convert(it.amount, it.currencyCode, base, rates) }

        val budgetBase = CurrencyCatalog.convert(cur.monthlyBudget, "IDR", base, rates)
        val leftToSpend = (budgetBase - spentThisMonthBase)

        val prevCal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            add(Calendar.MONTH, -1)
        }
        val (prevStart, prevEnd) = monthBounds(prevCal.get(Calendar.YEAR), prevCal.get(Calendar.MONTH))
        val prevNetFlow = cur.transactions
            .filter { it.timestampMs in prevStart until prevEnd && !it.pending && it.type != TxType.Transfer }
            .sumOf { tx ->
                val v = CurrencyCatalog.convert(tx.amount, tx.currencyCode, base, rates)
                if (tx.type == TxType.Payment) v else -v
            }
        val curNetFlow = moneyInBase - spentThisMonthBase
        val prevDeltaBase = curNetFlow - prevNetFlow
        val prevDeltaPct = if (abs(totalCashBase) > 1.0) (prevDeltaBase / abs(totalCashBase + portfolioValBase).coerceAtLeast(1.0)) * 100.0 else 0.0

        return FinanceOverviewSummary(
            baseCurrency = base,
            totalCashBalanceBase = totalCashBase,
            totalPortfolioValueBase = portfolioValBase,
            totalPortfolioCostBase = portfolioCostBase,
            totalUnrealizedPnLBase = pnlBase,
            totalUnrealizedPnLPct = pnlPct,
            totalNetWorthBase = totalCashBase + portfolioValBase,
            startOfMonthBase = startMonthBase,
            moneyInBase = moneyInBase,
            spentThisMonthBase = spentThisMonthBase,
            usedPctOfAvailable = usedPct,
            monthlyBudgetBase = budgetBase,
            leftToSpendBase = leftToSpend,
            daysLeftInMonth = daysLeft,
            upcomingBillsBase = upcomingBillsBase,
            upcomingIncomeBase = upcomingIncomeBase,
            cardBillsBase = cardBillsBase,
            subscriptionsBase = subscriptionsBase,
            balanceForecastBase = totalCashBase + upcomingIncomeBase - upcomingBillsBase,
            previousMonthDeltaBase = prevDeltaBase,
            previousMonthDeltaPct = prevDeltaPct,
            categoryTotals = categoryTotals,
        )
    }

    /** Copies and scales a gallery image into internal storage for a custom card artwork. */
    fun importCardImage(context: Context, uri: Uri, cardId: String): String? = runCatching {
        val dir = File(app.filesDir, "finance/card_images").apply { mkdirs() }
        val dest = File(dir, "$cardId.jpg")
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
        val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return@runCatching null
        val maxW = 900
        val scaled = if (bmp.width > maxW) {
            val h = (bmp.height * (maxW.toFloat() / bmp.width)).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bmp, maxW, h, true).also { if (it !== bmp) bmp.recycle() }
        } else bmp
        FileOutputStream(dest).use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        scaled.recycle()
        dest.absolutePath
    }.getOrNull()

    /** Scans a receipt photo using on-device ML Kit [PhoneOcr] to prefill Charge amount & merchant. */
    suspend fun scanReceiptFromUri(context: Context, uri: Uri): Pair<String, Double?> = withContext(Dispatchers.IO) {
        val raw = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            ?: return@withContext "" to null
        val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return@withContext "" to null
        val lines = runCatching { PhoneOcr.read(bmp.copy(Bitmap.Config.ARGB_8888, false)) }.getOrDefault(emptyList())
        if (!bmp.isRecycled) bmp.recycle()
        val allText = lines.map { it.text.trim() }.filter { it.isNotEmpty() }
        val merchant = allText.firstOrNull { l -> l.length in 3..42 && l.any { it.isLetter() } } ?: "Receipt"
        val parsedAmount = extractMonetaryAmount(allText.joinToString("\n"))
        merchant to parsedAmount
    }

    /** Opt-in bank/QRIS notification hook called safely from [com.wangzan101.mika.proactive.NoticeListenerService]. */
    fun onNotificationPosted(packageName: String, title: String, body: String) {
        if (!store.current().bankNotifCaptureEnabled) return
        val combined = "$title\n$body"
        val lower = combined.lowercase(Locale.ROOT)
        val pkgLower = packageName.lowercase(Locale.ROOT)
        val looksLikeFinance = FINANCE_KEYWORDS.any { it in lower } || FINANCE_PKG_HINTS.any { it in pkgLower }
        if (!looksLikeFinance) return
        val amount = extractMonetaryAmount(combined) ?: return
        if (amount < 100.0) return

        val suggestedType = if (INCOME_KEYWORDS.any { it in lower }) TxType.Payment else TxType.Charge
        val merchant = title.trim().ifEmpty { packageName.substringAfterLast('.') }
        val review = PendingReviewNotice(
            id = newId("rev"),
            appName = packageName.substringAfterLast('.'),
            title = title.take(80),
            body = body.take(220),
            detectedAmount = amount,
            currencyCode = "IDR",
            detectedMerchant = merchant.take(60),
            suggestedType = suggestedType,
            timestampMs = System.currentTimeMillis(),
        )
        store.update { cur ->
            val duplicate = cur.pendingReviews.any {
                it.detectedAmount == review.detectedAmount &&
                    it.title == review.title &&
                    abs(review.timestampMs - it.timestampMs) < 30_000L
            }
            if (duplicate) cur else cur.copy(pendingReviews = (listOf(review) + cur.pendingReviews).take(40))
        }
    }

    fun approveReview(reviewId: String, cardId: String, category: String = "Jajan") {
        val rev = store.current().pendingReviews.firstOrNull { it.id == reviewId } ?: return
        logTransaction(
            type = rev.suggestedType,
            amount = rev.detectedAmount,
            currencyCode = rev.currencyCode,
            cardId = cardId,
            merchantOrNote = rev.detectedMerchant,
            category = category,
            timestampMs = rev.timestampMs,
            source = TxSource.BankNotif,
        )
        dismissReview(reviewId)
    }

    fun dismissReview(reviewId: String) {
        store.update { cur -> cur.copy(pendingReviews = cur.pendingReviews.filterNot { it.id == reviewId }) }
    }

    fun importCsvStatement(csvText: String, cardId: String): Int {
        var count = 0
        val lines = csvText.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        for (line in lines) {
            if (line.startsWith("date", ignoreCase = true) || line.startsWith("tanggal", ignoreCase = true)) continue
            val cols = line.split(',', ';').map { it.trim().trim('"') }
            if (cols.size < 2) continue
            val amtRaw = cols.firstNotNullOfOrNull { c ->
                FinanceCalculator.parseSmartNumber(c, allowSmallDecimals = false)
            } ?: continue
            val note = cols.firstOrNull { c -> c.any { it.isLetter() } && c.length >= 2 } ?: "CSV Import"
            val txType = if (amtRaw < 0.0) TxType.Charge else TxType.Payment
            logTransaction(
                type = txType,
                amount = abs(amtRaw),
                currencyCode = store.current().cards.firstOrNull { it.id == cardId }?.currencyCode ?: "IDR",
                cardId = cardId,
                merchantOrNote = note,
                category = cols.getOrNull(3)?.takeIf { it.isNotBlank() } ?: "Jajan",
                source = TxSource.CsvImport,
            )
            count++
        }
        return count
    }

    fun exportCsv(): String = buildString {
        appendLine("id,date,type,amount,currency,cardId,toCardId,merchant,category,pending,reimbursed,adminFee,source")
        val cur = store.current()
        for (tx in cur.transactions) {
            val safeMerchant = tx.merchantOrNote.replace(',', ' ')
            val dateStr = ObsidianMarkdown.formatDate(tx.timestampMs)
            appendLine("${tx.id},$dateStr,${tx.type.name},${tx.amount},${tx.currencyCode},${tx.cardId},${tx.toCardId.orEmpty()},$safeMerchant,${tx.category},${tx.pending},${tx.reimbursed},${tx.adminFee},${tx.source.name}")
        }
    }

    suspend fun syncSummaryToObsidian(): Result<String> {
        val now = Calendar.getInstance()
        val ov = computeOverview(now.get(Calendar.YEAR), now.get(Calendar.MONTH))
        val monthStr = String.format(Locale.US, "%04d-%02d", now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1)
        val md = buildString {
            appendLine("### Finance Summary ($monthStr)")
            appendLine("- **Cash & Wallets:** ${CurrencyCatalog.format(ov.totalCashBalanceBase, ov.baseCurrency)}")
            appendLine("- **Portfolio Value:** ${CurrencyCatalog.format(ov.totalPortfolioValueBase, ov.baseCurrency)} (PnL ${CurrencyCatalog.format(ov.totalUnrealizedPnLBase, ov.baseCurrency, signed = true)})")
            appendLine("- **Net Worth:** ${CurrencyCatalog.format(ov.totalNetWorthBase, ov.baseCurrency)}")
            appendLine("- **Spent This Month:** ${CurrencyCatalog.format(ov.spentThisMonthBase, ov.baseCurrency)}")
            appendLine("- **Left to Spend (${ov.daysLeftInMonth}d):** ${CurrencyCatalog.format(ov.leftToSpendBase, ov.baseCurrency)}")
        }
        return app.obsidian.quickCapture(md, tag = "Finance")
    }

    companion object {
        private val FINANCE_KEYWORDS = listOf("rp", "idr", "qris", "transfer", "debit", "kredit", "pembayaran", "bayar", "masuk", "saldo")
        private val FINANCE_PKG_HINTS = listOf("bca", "mandiri", "bri", "bni", "jago", "seabank", "gopay", "ovo", "dana", "shopee", "uob", "dbs", "livin")
        private val INCOME_KEYWORDS = listOf("dana masuk", "transfer masuk", "kredit", "diterima", "top up", "gaji", "cashback")

        fun extractMonetaryAmount(text: String): Double? {
            val rx = Regex("""(?:Rp|IDR|Rp\.)\s*([0-9][0-9.,]{2,})""", RegexOption.IGNORE_CASE)
            val matches = rx.findAll(text).mapNotNull { m -> parseLooseIdrNumber(m.groupValues[1]) }.toList()
            if (matches.isNotEmpty()) return matches.maxOrNull()
            val numRx = Regex("""\b([0-9]{1,3}(?:[.,][0-9]{3})+)\b""")
            return numRx.findAll(text).mapNotNull { m -> parseLooseIdrNumber(m.groupValues[1]) }.maxOrNull()
        }

        private fun parseLooseIdrNumber(raw: String): Double? {
            val trimmed = raw.trim().trimEnd('.', ',')
            // If ends with .00 or ,00 decimal cents: strip fraction
            val noCents = trimmed.replace(Regex("""[.,]00$"""), "")
            val digitsOnly = noCents.replace(".", "").replace(",", "")
            return digitsOnly.toDoubleOrNull()?.takeIf { it > 0.0 }
        }

        fun advanceDate(fromMs: Long, freq: RepeatFrequency): Long {
            val cal = Calendar.getInstance().apply { timeInMillis = fromMs }
            when (freq) {
                RepeatFrequency.Daily -> cal.add(Calendar.DAY_OF_YEAR, 1)
                RepeatFrequency.Weekly -> cal.add(Calendar.WEEK_OF_YEAR, 1)
                RepeatFrequency.Monthly -> cal.add(Calendar.MONTH, 1)
                RepeatFrequency.Yearly -> cal.add(Calendar.YEAR, 1)
                RepeatFrequency.None -> Unit
            }
            return cal.timeInMillis
        }

        fun monthBounds(year: Int, monthZeroBased: Int): Pair<Long, Long> {
            val cal = Calendar.getInstance().apply {
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, monthZeroBased)
                set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val start = cal.timeInMillis
            cal.add(Calendar.MONTH, 1)
            return start to cal.timeInMillis
        }

        private fun defaultAssetName(sym: String): String = when (sym) {
            "BTC" -> "Bitcoin"
            "ETH" -> "Ethereum"
            "SOL" -> "Solana"
            "BNB" -> "BNB"
            "XRP" -> "Ripple XRP"
            "XAUT", "PAXG", "GOLD", "EMAS" -> "Gold (Gram)"
            else -> sym
        }

        private fun newId(prefix: String): String =
            "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(10)}"
    }
}
