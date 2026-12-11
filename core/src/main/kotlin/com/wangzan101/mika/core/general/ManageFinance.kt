package com.wangzan101.mika.core.general

import com.wangzan101.mika.core.action.ActionRisk
import com.wangzan101.mika.core.action.Risk as ApprovalRisk
import com.wangzan101.mika.core.prompt.Prompts
import com.wangzan101.mika.core.tool.AgentTool
import com.wangzan101.mika.core.tool.Args
import com.wangzan101.mika.core.tool.Risk
import com.wangzan101.mika.core.tool.ToolContext
import com.wangzan101.mika.core.tool.ToolDef
import com.wangzan101.mika.core.tool.ToolExecution
import com.wangzan101.mika.core.tool.Verb
import com.wangzan101.mika.core.tool.bool
import com.wangzan101.mika.core.tool.num
import com.wangzan101.mika.core.tool.okObj
import com.wangzan101.mika.core.tool.str
import kotlinx.serialization.json.put

internal object ManageFinance : AgentTool {
    override val verb = Verb.FinanceManage
    override val risk = Risk.External
    override val approvalRisk = ApprovalRisk(ActionRisk.External)
    override val offScreen = true
    override val logged = true
    override val def = ToolDef(
        "finance_manage",
        Prompts.tool("finance_manage"),
        mapOf(
            "op" to str(
                "summary (default), list_cards, log_tx, transfer, portfolio, add_asset_lot, or add_recurring.",
                listOf("summary", "list_cards", "log_tx", "transfer", "portfolio", "add_asset_lot", "add_recurring"),
            ),
            "txType" to str("For log_tx or add_recurring: charge (expense) or payment (income).", listOf("charge", "payment")),
            "amount" to num("Numeric amount (in currencyCode or card's currency).", 0.01),
            "currencyCode" to str("Currency code e.g. IDR (default), USD, SGD, EUR, JPY, BTC."),
            "card" to str("Wallet card name or id."),
            "toCard" to str("Destination wallet card name or id for transfer."),
            "adminFee" to num("Optional transfer admin fee.", 0.0),
            "merchant" to str("Merchant name, salary label, or note."),
            "category" to str("Category such as Jajan, Makan, Transport, Utility, Tagihan, Gaji, Investasi."),
            "pending" to bool("Mark charge/payment as pending until billed."),
            "symbol" to str("For add_asset_lot: asset symbol e.g. BTC, ETH, SOL, XAU."),
            "side" to str("For add_asset_lot: buy or sell.", listOf("buy", "sell")),
            "quantity" to num("For add_asset_lot: unit quantity (e.g. 0.05 BTC).", 0.00000001),
            "pricePerUnit" to num("For add_asset_lot: unit buy/sell price.", 0.0001),
            "frequency" to str("For add_recurring: daily, weekly, monthly, or yearly.", listOf("daily", "weekly", "monthly", "yearly")),
        ),
        emptyList(),
    )

    override fun available(ctx: ToolContext) = ctx.config.finance != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val port = ctx.config.finance ?: return ToolExecution(okObj { put("ok", false); put("reason", "unavailable") })
        val op = a.str("op") ?: "summary"
        return when (op) {
            "summary" -> {
                val summary = port.summary()
                ToolExecution(okObj { put("ok", true); put("summary", summary) })
            }
            "list_cards" -> {
                val cards = port.listCards()
                ToolExecution(okObj { put("ok", true); put("cards", cards) })
            }
            "portfolio" -> {
                val portfolio = port.portfolio()
                ToolExecution(okObj { put("ok", true); put("portfolio", portfolio) })
            }
            "log_tx" -> {
                val amount = a.number("amount") ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_amount") })
                val res = port.logTx(
                    FinanceTxRequest(
                        type = a.str("txType") ?: "charge",
                        amount = amount,
                        currencyCode = a.str("currencyCode") ?: "IDR",
                        cardNameOrId = a.str("card"),
                        merchantOrNote = a.str("merchant", max = 200).orEmpty(),
                        category = a.str("category", max = 60) ?: "Jajan",
                        pending = a.bool("pending", false),
                    ),
                )
                ToolExecution(committed = res.ok, content = okObj { put("ok", res.ok); put("message", res.message) })
            }
            "transfer" -> {
                val from = a.str("card") ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_from_card") })
                val to = a.str("toCard") ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_to_card") })
                val amount = a.number("amount") ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_amount") })
                val res = port.transfer(
                    fromCard = from,
                    toCard = to,
                    amount = amount,
                    adminFee = a.number("adminFee") ?: 0.0,
                    note = a.str("merchant", max = 160).orEmpty(),
                )
                ToolExecution(committed = res.ok, content = okObj { put("ok", res.ok); put("message", res.message) })
            }
            "add_asset_lot" -> {
                val sym = a.str("symbol") ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_symbol") })
                val qty = a.number("quantity") ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_quantity") })
                val price = a.number("pricePerUnit") ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_price") })
                val res = port.addAssetLot(
                    symbol = sym,
                    side = a.str("side") ?: "buy",
                    quantity = qty,
                    pricePerUnit = price,
                    currencyCode = a.str("currencyCode") ?: "IDR",
                )
                ToolExecution(committed = res.ok, content = okObj { put("ok", res.ok); put("message", res.message) })
            }
            "add_recurring" -> {
                val title = a.str("merchant", max = 120) ?: a.str("category", max = 80)
                    ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_title") })
                val amount = a.number("amount") ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_amount") })
                val res = port.addRecurring(
                    title = title,
                    type = a.str("txType") ?: "payment",
                    amount = amount,
                    cardNameOrId = a.str("card").orEmpty(),
                    frequency = a.str("frequency") ?: "monthly",
                    category = a.str("category", max = 60) ?: "Gaji",
                )
                ToolExecution(committed = res.ok, content = okObj { put("ok", res.ok); put("message", res.message) })
            }
            else -> ToolExecution(okObj { put("ok", false); put("reason", "unknown_op") })
        }
    }
}
