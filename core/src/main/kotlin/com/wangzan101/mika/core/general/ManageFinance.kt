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
import com.wangzan101.mika.core.tool.int
import com.wangzan101.mika.core.tool.num
import com.wangzan101.mika.core.tool.okObj
import com.wangzan101.mika.core.tool.str
import kotlinx.serialization.json.put

internal object ManageFinance : AgentTool {
    private val OPS = listOf(
        "summary",
        "list_cards",
        "upsert_card",
        "delete_card",
        "log_tx",
        "list_transactions",
        "edit_tx",
        "delete_tx",
        "transfer",
        "portfolio",
        "add_asset_lot",
        "add_manual_asset",
        "update_asset",
        "delete_asset",
        "add_recurring",
        "refresh_prices",
        "set_settings",
        "wishlist",
        "import_backup",
    )

    override val verb = Verb.FinanceManage
    override val risk = Risk.External
    override val approvalRisk = ApprovalRisk(ActionRisk.External)
    override val offScreen = true
    override val logged = true
    override val def = ToolDef(
        "finance_manage",
        Prompts.tool("finance_manage"),
        mapOf(
            "op" to str("Operation to perform.", OPS),
            "id" to str("Target id or symbol (for edit_tx, delete_tx, upsert_card edit, update_asset, delete_asset, wishlist action)."),
            "name" to str("Name (card name, asset name, or title)."),
            "kind" to str("Card kind (Debit, Credit, EWallet, Cash, Savings) or Asset kind (Crypto, Stock, Gold, Forex, Other)."),
            "txType" to str("For log_tx or add_recurring: charge (expense) or payment (income).", listOf("charge", "payment")),
            "amount" to num("Numeric amount (in currencyCode or card currency).", 0.0),
            "value" to num("Value or new price (for add_manual_asset or update_asset).", 0.0),
            "currencyCode" to str("Currency code e.g. IDR (default), USD, SGD, EUR, JPY, CNY."),
            "card" to str("Wallet card name or id."),
            "toCard" to str("Destination wallet card name or id for transfer."),
            "adminFee" to num("Optional transfer admin fee.", 0.0),
            "merchant" to str("Merchant name, salary label, or note."),
            "category" to str("Transaction or recurring category."),
            "group" to str("Portfolio asset category group name (e.g. Portofolio, Crypto, Properti)."),
            "pending" to bool("Mark charge/payment as pending until billed."),
            "creditLimit" to num("Credit limit for upsert_card when kind=Credit.", 0.0),
            "billingDay" to int("Credit card statement due day (1..28).", 1, 28),
            "skin" to str("High-tier card skin name/preset e.g. BcaSolitaire, CenturionBlack, MandiriPrioritas, DbsInsignia."),
            "symbol" to str("For add_asset_lot or update_asset: ticker e.g. BTC, ETH, SOL, BBCA.JK, XAUT."),
            "side" to str("For add_asset_lot: buy or sell.", listOf("buy", "sell")),
            "quantity" to num("For add_asset_lot: unit quantity (e.g. 0.05).", 0.00000001),
            "pricePerUnit" to num("For add_asset_lot: unit buy/sell price.", 0.0),
            "isUnitPrice" to bool("When true on update_asset, treats value as unit price instead of manual override."),
            "frequency" to str("For add_recurring: daily, weekly, monthly, or yearly.", listOf("daily", "weekly", "monthly", "yearly")),
            "limit" to int("Max transactions to return for list_transactions (1..100).", 1, 100),
            "baseCurrency" to str("For set_settings: change global base currency (IDR, USD, SGD, etc.)."),
            "monthlyBudget" to num("For set_settings: update monthly spending budget in base currency.", 0.0),
            "hideBalances" to bool("For set_settings: toggle privacy balance hiding."),
            "action" to str("For wishlist: list (default), add, skip, buy, or delete.", listOf("list", "add", "skip", "buy", "delete")),
            "file_path" to str("For import_backup: path to Worthful JSON, Mika JSON, or CSV file (e.g. /workspace/backup.json or /storage/emulated/0/...)."),
            "raw_content" to str("For import_backup: inline raw JSON or CSV text when not loading from file_path."),
            "replace_existing" to bool("For import_backup: when true, replaces existing Smart Finance state instead of merging."),
        ),
        emptyList(),
    )

    override fun available(ctx: ToolContext) = ctx.config.finance != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val port = ctx.config.finance ?: return ToolExecution(okObj { put("ok", false); put("reason", "unavailable") })
        val op = a.str("op") ?: "summary"
        return when (op) {
            "summary" -> {
                val summaryText = port.summary()
                ToolExecution(okObj { put("ok", true); put("summary", summaryText) })
            }
            "list_cards" -> {
                val cardsText = port.listCards()
                ToolExecution(okObj { put("ok", true); put("cards", cardsText) })
            }
            "upsert_card" -> {
                val cardName = a.str("name", max = 100) ?: a.str("card", max = 100)
                    ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_name") })
                val res = port.upsertCard(
                    name = cardName,
                    kind = a.str("kind") ?: "Debit",
                    currencyCode = a.str("currencyCode") ?: "IDR",
                    balance = a.number("amount") ?: a.number("value") ?: 0.0,
                    creditLimit = a.number("creditLimit"),
                    billingDay = a.int("billingDay", 1, 28),
                    skin = a.str("skin", max = 60),
                    cardId = a.str("id", max = 60),
                )
                ToolExecution(committed = res.ok, content = okObj { put("ok", res.ok); put("message", res.message) })
            }
            "delete_card" -> {
                val target = a.str("card") ?: a.str("id") ?: a.str("name")
                    ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_card") })
                val res = port.deleteCard(target)
                ToolExecution(committed = res.ok, content = okObj { put("ok", res.ok); put("message", res.message) })
            }
            "log_tx" -> {
                val amount = a.number("amount") ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_amount") })
                if (amount <= 0.0) return ToolExecution(okObj { put("ok", false); put("reason", "invalid_amount") })
                val res = port.logTx(
                    FinanceTxRequest(
                        type = a.str("txType") ?: "charge",
                        amount = amount,
                        currencyCode = a.str("currencyCode") ?: "IDR",
                        cardNameOrId = a.str("card"),
                        merchantOrNote = a.str("merchant", max = 200).orEmpty(),
                        category = a.str("category", max = 60) ?: "General",
                        pending = a.bool("pending", false),
                    ),
                )
                ToolExecution(committed = res.ok, content = okObj { put("ok", res.ok); put("message", res.message) })
            }
            "list_transactions" -> {
                val txs = port.listTransactions(
                    limit = a.int("limit", 1, 100) ?: 20,
                    cardNameOrId = a.str("card"),
                )
                ToolExecution(okObj { put("ok", true); put("transactions", txs) })
            }
            "edit_tx" -> {
                val id = a.str("id", max = 80) ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_id") })
                val res = port.editTx(
                    txId = id,
                    amount = a.number("amount"),
                    merchant = a.str("merchant", max = 200),
                    category = a.str("category", max = 60),
                    pending = if (a.o.containsKey("pending")) a.bool("pending", false) else null,
                )
                ToolExecution(committed = res.ok, content = okObj { put("ok", res.ok); put("message", res.message) })
            }
            "delete_tx" -> {
                val id = a.str("id", max = 80) ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_id") })
                val res = port.deleteTx(id)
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
            "portfolio" -> {
                val portfolioText = port.portfolio()
                ToolExecution(okObj { put("ok", true); put("portfolio", portfolioText) })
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
            "add_manual_asset" -> {
                val assetName = a.str("name", max = 100) ?: a.str("symbol", max = 40)
                    ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_name") })
                val v = a.number("value") ?: a.number("amount")
                    ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_value") })
                val res = port.addManualAsset(
                    name = assetName,
                    value = v,
                    currencyCode = a.str("currencyCode") ?: "IDR",
                    categoryGroup = a.str("group", max = 60) ?: "Portofolio",
                    kind = a.str("kind") ?: "Other",
                )
                ToolExecution(committed = res.ok, content = okObj { put("ok", res.ok); put("message", res.message) })
            }
            "update_asset" -> {
                val key = a.str("id", max = 80) ?: a.str("symbol", max = 40) ?: a.str("name", max = 100)
                    ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_asset_id") })
                val res = port.updateAsset(
                    assetIdOrSymbol = key,
                    newValueOrPrice = a.number("value") ?: a.number("pricePerUnit") ?: a.number("amount"),
                    name = a.str("name", max = 100),
                    categoryGroup = a.str("group", max = 60),
                    isUnitPrice = a.bool("isUnitPrice", false),
                )
                ToolExecution(committed = res.ok, content = okObj { put("ok", res.ok); put("message", res.message) })
            }
            "delete_asset" -> {
                val key = a.str("id", max = 80) ?: a.str("symbol", max = 40) ?: a.str("name", max = 100)
                    ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_asset_id") })
                val res = port.deleteAsset(key)
                ToolExecution(committed = res.ok, content = okObj { put("ok", res.ok); put("message", res.message) })
            }
            "add_recurring" -> {
                val title = a.str("merchant", max = 120) ?: a.str("name", max = 120) ?: a.str("category", max = 80)
                    ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_title") })
                val amount = a.number("amount") ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_amount") })
                val res = port.addRecurring(
                    title = title,
                    type = a.str("txType") ?: "payment",
                    amount = amount,
                    cardNameOrId = a.str("card").orEmpty(),
                    frequency = a.str("frequency") ?: "monthly",
                    category = a.str("category", max = 60) ?: "General",
                )
                ToolExecution(committed = res.ok, content = okObj { put("ok", res.ok); put("message", res.message) })
            }
            "refresh_prices" -> {
                val res = port.refreshPrices()
                ToolExecution(committed = res.ok, content = okObj { put("ok", res.ok); put("message", res.message) })
            }
            "set_settings" -> {
                val res = port.setSettings(
                    baseCurrency = a.str("baseCurrency", max = 10),
                    monthlyBudget = a.number("monthlyBudget"),
                    hideBalances = if (a.o.containsKey("hideBalances")) a.bool("hideBalances", false) else null,
                )
                ToolExecution(committed = res.ok, content = okObj { put("ok", res.ok); put("message", res.message) })
            }
            "wishlist" -> {
                val out = port.manageWishlist(
                    action = a.str("action") ?: "list",
                    title = a.str("name", max = 120) ?: a.str("merchant", max = 120),
                    amount = a.number("amount"),
                    currencyCode = a.str("currencyCode") ?: "IDR",
                    id = a.str("id", max = 80),
                    cardNameOrId = a.str("card"),
                )
                ToolExecution(committed = (a.str("action") ?: "list") != "list", content = okObj { put("ok", true); put("result", out) })
            }
            "import_backup" -> {
                val res = port.importBackup(
                    filePath = a.str("file_path", max = 512),
                    rawContent = a.str("raw_content", max = 1_500_000),
                    replaceExisting = a.bool("replace_existing", false),
                    targetCardNameOrId = a.str("card"),
                )
                ToolExecution(committed = res.ok, content = okObj { put("ok", res.ok); put("message", res.message) })
            }
            else -> ToolExecution(okObj { put("ok", false); put("reason", "unknown_op") })
        }
    }
}
