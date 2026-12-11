package com.wangzan101.mika.finance

import com.wangzan101.mika.core.general.FinanceOpResult
import com.wangzan101.mika.core.general.FinancePort
import com.wangzan101.mika.core.general.FinanceTxRequest
import java.util.Calendar
import java.util.Locale

/** Bridges `:core` [ManageFinance] AI tool calls into [FinanceManager]. */
class AppFinancePort(private val manager: FinanceManager) : FinancePort {
    private fun findCard(nameOrId: String?): WalletCard? {
        val cards = manager.state.value.cards
        if (cards.isEmpty()) return null
        val q = nameOrId?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (q.isEmpty()) return cards.first()
        return cards.firstOrNull { it.id.equals(q, ignoreCase = true) }
            ?: cards.firstOrNull { it.name.lowercase(Locale.ROOT).contains(q) }
            ?: cards.first()
    }

    override suspend fun logTx(req: FinanceTxRequest): FinanceOpResult {
        val card = findCard(req.cardNameOrId)
            ?: return FinanceOpResult(false, "No wallet card exists yet.")
        val type = if (req.type.equals("payment", ignoreCase = true)) TxType.Payment else TxType.Charge
        val tx = manager.logTransaction(
            type = type,
            amount = req.amount,
            currencyCode = req.currencyCode,
            cardId = card.id,
            merchantOrNote = req.merchantOrNote,
            category = req.category,
            pending = req.pending,
            source = TxSource.AiChat,
        ) ?: return FinanceOpResult(false, "Invalid transaction amount.")
        return FinanceOpResult(
            true,
            "Recorded ${tx.type.name}: ${CurrencyCatalog.format(tx.amount, tx.currencyCode)} on ${card.name} (${tx.category})",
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
        return FinanceOpResult(true, "Transferred ${CurrencyCatalog.format(tx.amount, src.currencyCode)} from ${src.name} to ${dst.name}")
    }

    override suspend fun summary(): String {
        val cal = Calendar.getInstance()
        val ov = manager.computeOverview(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH))
        val b = ov.baseCurrency
        return "Base=$b | Cash=${CurrencyCatalog.format(ov.totalCashBalanceBase, b)} | " +
            "Spent=${CurrencyCatalog.format(ov.spentThisMonthBase, b)} | " +
            "LeftToSpend(${ov.daysLeftInMonth}d)=${CurrencyCatalog.format(ov.leftToSpendBase, b)} | " +
            "Portfolio=${CurrencyCatalog.format(ov.totalPortfolioValueBase, b)} " +
            "(PnL=${CurrencyCatalog.format(ov.totalUnrealizedPnLBase, b, signed = true)}) | " +
            "NetWorth=${CurrencyCatalog.format(ov.totalNetWorthBase, b)}"
    }

    override suspend fun listCards(): String =
        manager.state.value.cards.joinToString("\n") {
            "- ${it.name} (${it.kind.name}): ${CurrencyCatalog.format(it.balance, it.currencyCode)}"
        }.ifEmpty { "No cards" }

    override suspend fun addAssetLot(symbol: String, side: String, quantity: Double, pricePerUnit: Double, currencyCode: String): FinanceOpResult {
        val lotSide = if (side.equals("sell", ignoreCase = true)) LotSide.Sell else LotSide.Buy
        val asset = manager.addAssetLot(
            symbol = symbol,
            side = lotSide,
            quantity = quantity,
            pricePerUnit = pricePerUnit,
            currencyCode = currencyCode,
        )
        return FinanceOpResult(true, "${lotSide.name} $quantity ${asset.symbol} @ ${CurrencyCatalog.format(pricePerUnit, currencyCode)}")
    }

    override suspend fun portfolio(): String {
        val cur = manager.state.value
        val rates = cur.fxRatesToIdr
        if (cur.assets.isEmpty()) return "Portfolio empty."
        return cur.assets.joinToString("\n") { a ->
            val valIdr = a.currentValueIdr(rates)
            val pnlIdr = a.unrealizedPnLIdr(rates)
            val pnlPct = a.unrealizedPnLPct(rates)
            "- ${a.symbol}: qty=${a.netQuantity()} | value=${CurrencyCatalog.format(valIdr, "IDR")} | PnL=${CurrencyCatalog.format(pnlIdr, "IDR", signed = true)} (${String.format(Locale.US, "%+.2f%%", pnlPct)})"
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
            category = category,
            frequency = freq,
            nextDueAtMs = FinanceManager.advanceDate(System.currentTimeMillis(), freq),
        )
        return FinanceOpResult(true, "Scheduled ${rule.frequency.name} ${rule.type.name} '${rule.title}' (${CurrencyCatalog.format(rule.amount, rule.currencyCode)}) on ${card.name}")
    }
}
