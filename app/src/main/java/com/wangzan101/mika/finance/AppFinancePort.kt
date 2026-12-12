package com.wangzan101.mika.finance

import com.wangzan101.mika.core.general.FinanceOpResult
import com.wangzan101.mika.core.general.FinancePort
import com.wangzan101.mika.core.general.FinanceTxRequest
import com.wangzan101.mika.obsidian.ObsidianMarkdown
import java.util.Calendar
import java.util.Locale
import java.util.UUID

/** Bridges `:core` [com.wangzan101.mika.core.general.ManageFinance] tool calls into [FinanceManager]. */
class AppFinancePort(
    private val manager: FinanceManager,
    private val workspaceFileReader: ((String) -> String?)? = null,
) : FinancePort {

    private fun findCard(nameOrId: String?): WalletCard? {
        val cards = manager.state.value.cards
        if (cards.isEmpty()) return null
        val q = nameOrId?.trim().orEmpty()
        if (q.isEmpty()) return cards.first()
        val ql = q.lowercase(Locale.ROOT)
        return cards.firstOrNull { it.id.equals(q, ignoreCase = true) }
            ?: cards.firstOrNull { it.name.equals(q, ignoreCase = true) }
            ?: cards.firstOrNull { it.name.lowercase(Locale.ROOT).contains(ql) }
    }

    private fun findAsset(key: String): PortfolioAsset? {
        val q = key.trim()
        if (q.isEmpty()) return null
        val ql = q.lowercase(Locale.ROOT)
        val assets = manager.state.value.assets
        return assets.firstOrNull { it.id.equals(q, ignoreCase = true) }
            ?: assets.firstOrNull { it.symbol.equals(q, ignoreCase = true) }
            ?: assets.firstOrNull { it.name.equals(q, ignoreCase = true) }
            ?: assets.firstOrNull { it.symbol.lowercase(Locale.ROOT).contains(ql) || it.name.lowercase(Locale.ROOT).contains(ql) }
    }

    override suspend fun logTx(req: FinanceTxRequest): FinanceOpResult {
        val card = findCard(req.cardNameOrId)
            ?: return FinanceOpResult(false, "No wallet card found. Add a card first with op=upsert_card.")
        val type = if (req.type.equals("payment", ignoreCase = true)) TxType.Payment else TxType.Charge
        val tx = manager.logTransaction(
            type = type,
            amount = req.amount,
            currencyCode = req.currencyCode,
            cardId = card.id,
            merchantOrNote = req.merchantOrNote,
            category = req.category.ifBlank { "General" },
            pending = req.pending,
            source = TxSource.AiChat,
        ) ?: return FinanceOpResult(false, "Invalid transaction amount.")
        return FinanceOpResult(
            true,
            "Recorded ${tx.type.name} (${tx.id}): ${CurrencyCatalog.formatClean(tx.amount, tx.currencyCode, tx.currencyCode, showBaseSymbol = true)} on ${card.name} (${tx.category})",
        )
    }

    override suspend fun transfer(fromCard: String, toCard: String, amount: Double, adminFee: Double, note: String): FinanceOpResult {
        val src = findCard(fromCard) ?: return FinanceOpResult(false, "Source card '$fromCard' not found")
        val dst = findCard(toCard) ?: return FinanceOpResult(false, "Destination card '$toCard' not found")
        if (src.id == dst.id) return FinanceOpResult(false, "Source and destination cards must differ")
        val tx = manager.logTransaction(
            type = TxType.Transfer,
            amount = amount,
            currencyCode = src.currencyCode,
            cardId = src.id,
            toCardId = dst.id,
            merchantOrNote = note.ifEmpty { "Transfer to ${dst.name}" },
            category = "Transfer",
            adminFee = adminFee,
            source = TxSource.AiChat,
        ) ?: return FinanceOpResult(false, "Transfer failed")
        return FinanceOpResult(true, "Transferred ${CurrencyCatalog.formatClean(tx.amount, src.currencyCode, src.currencyCode, showBaseSymbol = true)} from ${src.name} to ${dst.name}")
    }

    override suspend fun summary(): String {
        val cal = Calendar.getInstance()
        val ov = manager.computeOverview(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH))
        val b = ov.baseCurrency
        return "Base=$b | Cash=${CurrencyCatalog.formatClean(ov.totalCashBalanceBase, b, b, showBaseSymbol = true)} | " +
            "Spent=${CurrencyCatalog.formatClean(ov.spentThisMonthBase, b, b, showBaseSymbol = true)} | " +
            "Budget=${CurrencyCatalog.formatClean(ov.monthlyBudgetBase, b, b, showBaseSymbol = true)} | " +
            "LeftToSpend(${ov.daysLeftInMonth}d)=${CurrencyCatalog.formatClean(ov.leftToSpendBase, b, b, showBaseSymbol = true)} | " +
            "Portfolio=${CurrencyCatalog.formatClean(ov.totalPortfolioValueBase, b, b, showBaseSymbol = true)} " +
            "(PnL=${CurrencyCatalog.formatClean(ov.totalUnrealizedPnLBase, b, b, signed = true, showBaseSymbol = true)}) | " +
            "NetWorth=${CurrencyCatalog.formatClean(ov.totalNetWorthBase, b, b, showBaseSymbol = true)}"
    }

    override suspend fun listCards(): String =
        manager.state.value.cards.joinToString("\n") {
            "- [${it.id}] ${it.name} (${it.kind.name}, skin=${it.skinPreset.name}): ${CurrencyCatalog.formatClean(it.balance, it.currencyCode, it.currencyCode, showBaseSymbol = true)}"
        }.ifEmpty { "No cards yet." }

    override suspend fun upsertCard(
        name: String,
        kind: String,
        currencyCode: String,
        balance: Double,
        creditLimit: Double?,
        billingDay: Int?,
        skin: String?,
        cardId: String?,
    ): FinanceOpResult {
        val existing = cardId?.let { findCard(it) } ?: manager.state.value.cards.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
        val resolvedKind = when (kind.lowercase(Locale.ROOT).trim()) {
            "credit", "credit_card" -> CardKind.Credit
            "ewallet", "e_wallet", "wallet" -> CardKind.EWallet
            "cash" -> CardKind.Cash
            "savings" -> CardKind.Savings
            else -> CardKind.Debit
        }
        val resolvedSkin = skin?.trim()?.takeIf { it.isNotEmpty() }?.let { s ->
            CardSkinPreset.entries.firstOrNull { it.name.equals(s, ignoreCase = true) }
                ?: CardSkinPreset.entries.firstOrNull { it.name.contains(s.replace(" ", ""), ignoreCase = true) }
        } ?: existing?.skinPreset ?: CardSkinPreset.BcaSolitaire
        val curr = CurrencyCatalog.spec(currencyCode).code
        val card = (existing ?: WalletCard(
            id = cardId?.takeIf { it.isNotBlank() } ?: "card_${UUID.randomUUID().toString().replace("-", "").take(8)}",
            name = name.trim(),
        )).copy(
            name = name.trim(),
            kind = resolvedKind,
            currencyCode = curr,
            balance = balance,
            creditLimit = creditLimit ?: existing?.creditLimit,
            billingDay = billingDay ?: existing?.billingDay,
            skinPreset = resolvedSkin,
        )
        manager.store.upsertCard(card)
        return FinanceOpResult(true, "Saved card [${card.id}] ${card.name} (${card.kind.name}, ${card.currencyCode}, skin=${card.skinPreset.name})")
    }

    override suspend fun deleteCard(cardNameOrId: String): FinanceOpResult {
        val card = findCard(cardNameOrId) ?: return FinanceOpResult(false, "Card '$cardNameOrId' not found")
        manager.store.deleteCard(card.id)
        return FinanceOpResult(true, "Deleted card ${card.name}")
    }

    override suspend fun listTransactions(limit: Int, cardNameOrId: String?): String {
        val cur = manager.state.value
        val filterCard = cardNameOrId?.takeIf { it.isNotBlank() }?.let { findCard(it) }
        val cardsById = cur.cards.associateBy { it.id }
        val list = cur.transactions
            .filter { filterCard == null || it.cardId == filterCard.id || it.toCardId == filterCard.id }
            .take(limit.coerceIn(1, 100))
        if (list.isEmpty()) return "No transactions."
        return list.joinToString("\n") { tx ->
            val cardLabel = cardsById[tx.cardId]?.name ?: tx.cardId
            val date = ObsidianMarkdown.formatDate(tx.timestampMs)
            val flag = if (tx.pending) " [PENDING]" else ""
            "- [${tx.id}] $date ${tx.type.name} ${CurrencyCatalog.formatClean(tx.amount, tx.currencyCode, tx.currencyCode, showBaseSymbol = true)} | $cardLabel | ${tx.category} | ${tx.merchantOrNote}$flag"
        }
    }

    override suspend fun editTx(
        txId: String,
        amount: Double?,
        merchant: String?,
        category: String?,
        pending: Boolean?,
    ): FinanceOpResult {
        val old = manager.state.value.transactions.firstOrNull { it.id == txId || it.id.startsWith(txId) }
            ?: return FinanceOpResult(false, "Transaction '$txId' not found")
        val updated = old.copy(
            amount = amount ?: old.amount,
            merchantOrNote = merchant?.trim() ?: old.merchantOrNote,
            category = category?.trim()?.ifEmpty { old.category } ?: old.category,
            pending = pending ?: old.pending,
        )
        val ok = manager.editTransaction(old.id, updated)
        return FinanceOpResult(ok, if (ok) "Updated transaction ${old.id}" else "Failed to update ${old.id}")
    }

    override suspend fun deleteTx(txId: String): FinanceOpResult {
        val old = manager.state.value.transactions.firstOrNull { it.id == txId || it.id.startsWith(txId) }
            ?: return FinanceOpResult(false, "Transaction '$txId' not found")
        val ok = manager.deleteTransaction(old.id)
        return FinanceOpResult(ok, if (ok) "Deleted transaction ${old.id}" else "Failed to delete ${old.id}")
    }

    override suspend fun addAssetLot(symbol: String, side: String, quantity: Double, pricePerUnit: Double, currencyCode: String): FinanceOpResult {
        val lotSide = if (side.equals("sell", ignoreCase = true)) LotSide.Sell else LotSide.Buy
        val asset = manager.addAssetLot(
            symbol = symbol,
            side = lotSide,
            quantity = quantity,
            pricePerUnit = pricePerUnit,
            currencyCode = currencyCode,
        )
        return FinanceOpResult(true, "${lotSide.name} $quantity ${asset.symbol} @ ${CurrencyCatalog.formatClean(pricePerUnit, currencyCode, currencyCode, showBaseSymbol = true)}")
    }

    override suspend fun portfolio(): String {
        val cur = manager.state.value
        val rates = cur.fxRatesToIdr
        if (cur.assets.isEmpty()) return "Portfolio empty."
        return cur.assets.joinToString("\n") { a ->
            val valIdr = a.currentValueIdr(rates)
            val pnlIdr = a.unrealizedPnLIdr(rates)
            val pnlPct = a.unrealizedPnLPct(rates)
            "- [${a.id}] ${a.symbol} (${a.name}, ${a.categoryGroup}): qty=${a.netQuantity()} | value=${CurrencyCatalog.formatClean(valIdr, "IDR", "IDR", showBaseSymbol = true)} | PnL=${CurrencyCatalog.formatClean(pnlIdr, "IDR", "IDR", signed = true, showBaseSymbol = true)} (${String.format(Locale.US, "%+.2f%%", pnlPct)})"
        }
    }

    override suspend fun addManualAsset(
        name: String,
        value: Double,
        currencyCode: String,
        categoryGroup: String,
        kind: String,
    ): FinanceOpResult {
        val k = AssetKind.entries.firstOrNull { it.name.equals(kind.trim(), ignoreCase = true) } ?: AssetKind.Other
        val asset = manager.addManualAsset(
            name = name,
            valueInCurrency = value,
            currencyCode = currencyCode,
            categoryGroup = categoryGroup,
            kind = k,
        )
        return FinanceOpResult(true, "Added asset [${asset.id}] ${asset.name} (${asset.categoryGroup}) = ${CurrencyCatalog.formatClean(value, currencyCode, currencyCode, showBaseSymbol = true)}")
    }

    override suspend fun updateAsset(
        assetIdOrSymbol: String,
        newValueOrPrice: Double?,
        name: String?,
        categoryGroup: String?,
        isUnitPrice: Boolean,
    ): FinanceOpResult {
        val asset = findAsset(assetIdOrSymbol) ?: return FinanceOpResult(false, "Asset '$assetIdOrSymbol' not found")
        if (newValueOrPrice != null && newValueOrPrice >= 0.0) {
            val base = manager.state.value.baseCurrency
            val rates = manager.state.value.fxRatesToIdr
            val idrVal = CurrencyCatalog.convert(newValueOrPrice, base, "IDR", rates)
            val qty = asset.netQuantity()
            val priceIdr = if (isUnitPrice || qty <= 0.0) idrVal else idrVal / qty
            manager.updateAssetManualPrice(asset.id, priceIdr)
        }
        if (name != null || categoryGroup != null) {
            manager.updateAssetDetails(
                assetId = asset.id,
                name = name ?: asset.name,
                symbol = asset.symbol,
                kind = asset.kind,
                categoryGroup = categoryGroup ?: asset.categoryGroup,
                notes = asset.notes,
            )
        }
        return FinanceOpResult(true, "Updated asset [${asset.id}] ${name ?: asset.symbol}")
    }

    override suspend fun deleteAsset(assetIdOrSymbol: String): FinanceOpResult {
        val asset = findAsset(assetIdOrSymbol) ?: return FinanceOpResult(false, "Asset '$assetIdOrSymbol' not found")
        manager.deleteAsset(asset.id)
        return FinanceOpResult(true, "Deleted asset [${asset.id}] ${asset.symbol}")
    }

    override suspend fun refreshPrices(): FinanceOpResult {
        val res = manager.refreshMarketPricesAndFx()
        return res.fold(
            onSuccess = { msg -> FinanceOpResult(true, msg) },
            onFailure = { err -> FinanceOpResult(false, err.message ?: "Price refresh failed") },
        )
    }

    override suspend fun setSettings(baseCurrency: String?, monthlyBudget: Double?, hideBalances: Boolean?): FinanceOpResult {
        baseCurrency?.trim()?.takeIf { it.isNotEmpty() }?.let { manager.store.setBaseCurrency(it) }
        monthlyBudget?.takeIf { it >= 0.0 }?.let { manager.store.setMonthlyBudget(it) }
        hideBalances?.let { manager.store.setHideBalances(it) }
        val st = manager.state.value
        return FinanceOpResult(true, "Settings: base=${st.baseCurrency}, budget=${CurrencyCatalog.formatClean(st.monthlyBudget, st.baseCurrency, st.baseCurrency, showBaseSymbol = true)}, hide=${st.hideBalances}")
    }

    override suspend fun manageWishlist(
        action: String,
        title: String?,
        amount: Double?,
        currencyCode: String,
        id: String?,
        cardNameOrId: String?,
    ): String {
        return when (action.lowercase(Locale.ROOT)) {
            "add" -> {
                val item = manager.addWishlistItem(title.orEmpty(), amount ?: 0.0, currencyCode)
                    ?: return "Provide both title and positive amount to add to wishlist."
                "Added wishlist [${item.id}] ${item.title} (${CurrencyCatalog.formatClean(item.amount, item.currencyCode, item.currencyCode, showBaseSymbol = true)}, ${item.coolingHours}h cooling)."
            }
            "skip" -> {
                val item = id?.let { manager.store.skipWishlistItem(it) } ?: return "Wishlist item '$id' not found or not cooling."
                "Skipped '${item.title}', impulse money saved!"
            }
            "buy" -> {
                val card = findCard(cardNameOrId) ?: return "Target card not found."
                val tx = id?.let { manager.buyWishlistItem(it, card.id, bypassCooling = true) }
                    ?: return "Wishlist item '$id' not found."
                "Purchased onto ${card.name} (tx=${tx.id})."
            }
            "delete" -> {
                val ok = id != null && manager.store.deleteWishlistItem(id)
                if (ok) "Deleted wishlist item $id." else "Wishlist item '$id' not found."
            }
            else -> {
                val list = manager.state.value.wishlist
                if (list.isEmpty()) return "Wishlist is empty."
                list.joinToString("\n") {
                    "- [${it.id}] ${it.title} | ${CurrencyCatalog.formatClean(it.amount, it.currencyCode, it.currencyCode, showBaseSymbol = true)} | status=${it.status.name}"
                }
            }
        }
    }

    override suspend fun addRecurring(title: String, type: String, amount: Double, cardNameOrId: String, frequency: String, category: String): FinanceOpResult {
        val card = findCard(cardNameOrId) ?: return FinanceOpResult(false, "No wallet card found")
        val txType = if (type.equals("charge", ignoreCase = true)) TxType.Charge else TxType.Payment
        val freq = when (frequency.lowercase(Locale.ROOT)) {
            "daily" -> RepeatFrequency.Daily
            "weekly" -> RepeatFrequency.Weekly
            "yearly" -> RepeatFrequency.Yearly
            else -> RepeatFrequency.Monthly
        }
        val rule = manager.addRecurringRule(
            title = title,
            type = txType,
            amount = amount,
            currencyCode = card.currencyCode,
            cardId = card.id,
            category = category.ifBlank { "General" },
            frequency = freq,
            nextDueAtMs = System.currentTimeMillis() + 86_400_000L,
            isSubscription = txType == TxType.Charge,
        )
        return FinanceOpResult(true, "Added ${rule.frequency.name} rule '${rule.title}' on ${card.name}")
    }

    override suspend fun importBackup(
        filePath: String?,
        rawContent: String?,
        replaceExisting: Boolean,
        targetCardNameOrId: String?,
    ): FinanceOpResult {
        val raw = when {
            !rawContent.isNullOrBlank() -> rawContent
            !filePath.isNullOrBlank() -> workspaceFileReader?.invoke(filePath.trim())
                ?: return FinanceOpResult(false, "Could not read backup file '$filePath'. Ensure it is under /workspace/ or accessible storage.")
            else -> return FinanceOpResult(false, "Provide either file_path or raw_content for import_backup.")
        }
        val targetCardId = targetCardNameOrId?.takeIf { it.isNotBlank() }?.let { findCard(it)?.id }
        val res = manager.importBackup(rawText = raw, replaceExisting = replaceExisting, targetCardIdForCsv = targetCardId)
        val warnSuffix = if (res.warnings.isNotEmpty()) " Notes: ${res.warnings.joinToString("; ")}" else ""
        val ok = (res.cardsAdded + res.transactionsAdded + res.assetsAdded + res.recurringAdded + res.categoriesAdded) > 0 || res.warnings.isEmpty()
        return FinanceOpResult(
            ok = ok,
            message = "Imported ${res.format}: ${res.cardsAdded} cards, ${res.transactionsAdded} transactions, ${res.assetsAdded} assets, ${res.recurringAdded} bills/recurring, ${res.categoriesAdded} categories.$warnSuffix",
        )
    }
}
