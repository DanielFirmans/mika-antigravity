package com.wangzan101.mika.finance

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

data class FinanceImportResult(
    val format: String,
    val cardsAdded: Int,
    val transactionsAdded: Int,
    val assetsAdded: Int,
    val recurringAdded: Int,
    val categoriesAdded: Int,
    val warnings: List<String> = emptyList(),
)

data class FinanceBackupImportOutput(
    val nextState: FinancePersistedState,
    val result: FinanceImportResult,
)

/**
 * Parses and merges backups from:
 * 1. **Worthful v2 JSON** (`creditLines`, `transactions`, `spendingEntries` deduplication, `assets`, `bills`, `budgets`, `customCategories`, `currencyRates`)
 * 2. **Mika Native JSON** ([FinancePersistedState] full snapshot, merge or replace)
 * 3. **Dated Bank/Wallet CSV** (preserving transaction dates instead of importing everything as `now`)
 */
object FinanceBackupImporter {

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        encodeDefaults = true
        prettyPrint = true
    }

    fun exportMikaJson(state: FinancePersistedState): String =
        lenientJson.encodeToString(FinancePersistedState.serializer(), state)

    fun parseAndMerge(
        rawText: String,
        existing: FinancePersistedState,
        replaceExisting: Boolean = false,
        targetCardIdForCsv: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): FinanceBackupImportOutput {
        val trimmed = rawText.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) {
            return FinanceBackupImportOutput(
                nextState = existing,
                result = FinanceImportResult("empty", 0, 0, 0, 0, 0, listOf("Backup input is empty.")),
            )
        }

        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            val elem = runCatching { lenientJson.parseToJsonElement(trimmed) }.getOrNull()
            if (elem is JsonObject) {
                val appTag = elem["app"].strOrNull()?.lowercase(Locale.ROOT)
                val dataObj = elem["data"].objOrNull() ?: elem
                val isWorthful = appTag == "worthful" ||
                    dataObj.containsKey("creditLines") ||
                    dataObj.containsKey("spendingEntries")
                if (isWorthful) {
                    return importWorthful(elem, existing, replaceExisting, nowMs)
                }
                return importMikaJson(trimmed, elem, existing, replaceExisting)
            }
        }

        return importCsv(trimmed, existing, targetCardIdForCsv, nowMs)
    }

    private fun importMikaJson(
        rawJson: String,
        root: JsonObject,
        existing: FinancePersistedState,
        replaceExisting: Boolean,
    ): FinanceBackupImportOutput {
        val parsed = runCatching {
            lenientJson.decodeFromString(FinancePersistedState.serializer(), rawJson)
        }.getOrElse { err ->
            return FinanceBackupImportOutput(
                nextState = existing,
                result = FinanceImportResult("mika-json", 0, 0, 0, 0, 0, listOf("Invalid JSON: ${err.message}")),
            )
        }

        val hasKnownKey = root.keys.any {
            it in setOf("cards", "transactions", "assets", "recurringRules", "baseCurrency", "categories", "categoryDefs")
        }
        if (!hasKnownKey) {
            return FinanceBackupImportOutput(
                nextState = existing,
                result = FinanceImportResult("json-unknown", 0, 0, 0, 0, 0, listOf("Unrecognized JSON backup structure.")),
            )
        }

        if (replaceExisting) {
            return FinanceBackupImportOutput(
                nextState = parsed,
                result = FinanceImportResult(
                    format = "Mika JSON (Replaced)",
                    cardsAdded = parsed.cards.size,
                    transactionsAdded = parsed.transactions.size,
                    assetsAdded = parsed.assets.size,
                    recurringAdded = parsed.recurringRules.size,
                    categoriesAdded = parsed.categories.size,
                ),
            )
        }

        val existingCardIds = existing.cards.map { it.id }.toSet()
        val newCards = parsed.cards.filter { it.id !in existingCardIds }
        val mergedCards = existing.cards + newCards

        val existingTxIds = existing.transactions.map { it.id }.toSet()
        val newTxs = parsed.transactions.filter { it.id !in existingTxIds }
        val mergedTxs = (existing.transactions + newTxs).sortedByDescending { it.timestampMs }

        val existingRecIds = existing.recurringRules.map { it.id }.toSet()
        val newRecs = parsed.recurringRules.filter { it.id !in existingRecIds }
        val mergedRecs = existing.recurringRules + newRecs

        val existingAssetsById = existing.assets.associateBy { it.id }.toMutableMap()
        var assetsAdded = 0
        for (a in parsed.assets) {
            if (a.id !in existingAssetsById) assetsAdded++
            existingAssetsById[a.id] = a
        }

        val mergedCats = (existing.categories + parsed.categories)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase(Locale.ROOT) }
        val catsAdded = (mergedCats.size - existing.categories.size).coerceAtLeast(0)

        val defsByName = existing.categoryDefs.associateBy { it.name.lowercase(Locale.ROOT) }.toMutableMap()
        for (d in parsed.categoryDefs) {
            defsByName.putIfAbsent(d.name.lowercase(Locale.ROOT), d)
        }

        val mergedAssetCats = (existing.assetCategories + parsed.assetCategories)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase(Locale.ROOT) }

        val next = existing.copy(
            baseCurrency = parsed.baseCurrency.ifBlank { existing.baseCurrency },
            monthlyBudget = parsed.monthlyBudget.takeIf { it > 0.0 } ?: existing.monthlyBudget,
            fxRatesToIdr = existing.fxRatesToIdr + parsed.fxRatesToIdr,
            cards = mergedCards,
            transactions = mergedTxs,
            recurringRules = mergedRecs,
            assets = existingAssetsById.values.toList(),
            categories = mergedCats,
            categoryDefs = defsByName.values.toList(),
            assetCategories = mergedAssetCats,
            budgetsByCategory = existing.budgetsByCategory + parsed.budgetsByCategory,
        )
        return FinanceBackupImportOutput(
            nextState = next,
            result = FinanceImportResult(
                format = "Mika JSON",
                cardsAdded = newCards.size,
                transactionsAdded = newTxs.size,
                assetsAdded = assetsAdded,
                recurringAdded = newRecs.size,
                categoriesAdded = catsAdded,
            ),
        )
    }

    private fun importWorthful(
        root: JsonObject,
        existing: FinancePersistedState,
        replaceExisting: Boolean,
        nowMs: Long,
    ): FinanceBackupImportOutput {
        val data = root["data"].objOrNull() ?: root
        val warnings = mutableListOf<String>()
        val baseCurrRaw = data["mainCurrency"].strOrNull()
            ?: root["baseCurrency"].strOrNull()
            ?: existing.baseCurrency
        val baseCurr = CurrencyCatalog.spec(baseCurrRaw).code

        // Parse FX rates
        val fxRates = (if (replaceExisting) emptyMap() else existing.fxRatesToIdr).toMutableMap()
        data["currencyRates"].objOrNull()?.let { ratesObj ->
            val baseToIdr = CurrencyCatalog.rateToIdr(baseCurr, fxRates)
            for ((codeKey, el) in ratesObj) {
                val code = CurrencyCatalog.spec(codeKey).code
                val v = el.doubleValOrNull() ?: continue
                if (v <= 0.0 || code == "IDR") continue
                val idrRate = if (baseCurr == "IDR") {
                    if (v < 0.5 && CurrencyCatalog.rateToIdr(code, emptyMap()) > 50.0) 1.0 / v else v
                } else {
                    v * baseToIdr
                }
                if (idrRate > 0.0) fxRates[code] = idrRate
            }
        }

        val workingState = if (replaceExisting) {
            FinancePersistedState(baseCurrency = baseCurr, fxRatesToIdr = fxRates)
        } else {
            existing.copy(fxRatesToIdr = fxRates)
        }

        val cardMap = workingState.cards.associateBy { it.id }.toMutableMap()
        val txMap = workingState.transactions.associateBy { it.id }.toMutableMap()
        val newTransactions = mutableListOf<FinanceTransaction>()
        val importedSourceIds = mutableSetOf<String>()
        val categoryNames = linkedSetOf<String>().apply { addAll(workingState.categories) }
        val categoryDefsMap = workingState.categoryDefs.associateBy { it.name.lowercase(Locale.ROOT) }.toMutableMap()
        val assetCatNames = linkedSetOf<String>().apply { addAll(workingState.assetCategories) }

        var cardsAdded = 0

        fun registerCategory(rawCat: String) {
            val clean = rawCat.trim()
            if (clean.isEmpty()) return
            if (categoryNames.none { it.equals(clean, ignoreCase = true) }) {
                categoryNames += clean
            }
            val key = clean.lowercase(Locale.ROOT)
            if (key !in categoryDefsMap) {
                categoryDefsMap[key] = defaultCategoryDef(clean)
            }
        }

        // 1. Parse creditLines (cards/wallets) + nested card transactions
        val creditLines = data["creditLines"].arrOrEmpty()
        for ((idx, lineEl) in creditLines.withIndex()) {
            val line = lineEl.objOrNull() ?: continue
            val lineId = line["id"].strOrNull()?.takeIf { it.isNotBlank() } ?: "wf_card_${idx + 1}"
            val bank = line["bankName"].strOrNull().orEmpty().trim()
            val product = line["productName"].strOrNull().orEmpty().trim()
            val name = when {
                product.isNotEmpty() && bank.isNotEmpty() && !product.contains(bank, ignoreCase = true) -> "$bank $product"
                product.isNotEmpty() -> product
                bank.isNotEmpty() -> bank
                else -> "Card ${idx + 1}"
            }
            val typeStr = line["type"].strOrNull().orEmpty().lowercase(Locale.ROOT)
            val kind = when {
                "credit" in typeStr -> CardKind.Credit
                "wallet" in typeStr || "ewallet" in typeStr -> CardKind.EWallet
                "cash" in typeStr -> CardKind.Cash
                "saving" in typeStr -> CardKind.Savings
                else -> CardKind.Debit
            }
            val cardCurr = CurrencyCatalog.spec(line["currency"].strOrNull() ?: baseCurr).code
            val themeHint = line["theme"].strOrNull().orEmpty()
            val openingBalance = line["openingBalance"].doubleValOrNull()
                ?: line["initialBalance"].doubleValOrNull()
                ?: 0.0

            if (lineId !in cardMap) {
                cardsAdded++
                cardMap[lineId] = WalletCard(
                    id = lineId,
                    name = name,
                    kind = kind,
                    currencyCode = cardCurr,
                    balance = openingBalance,
                    creditLimit = line["totalLimit"].doubleValOrNull()?.takeIf { it > 0.0 },
                    skinPreset = guessSkinPreset("$name $themeHint"),
                    billingDay = line["dueDay"].intValOrNull(),
                    annualFee = line["annualFee"].doubleValOrNull(),
                )
            }

            // Nested transactions on this creditLine
            for ((tIdx, txEl) in line["transactions"].arrOrEmpty().withIndex()) {
                val txObj = txEl.objOrNull() ?: continue
                val txId = txObj["id"].strOrNull()?.takeIf { it.isNotBlank() } ?: "${lineId}_tx_${tIdx + 1}"
                importedSourceIds += txId
                if (txId in txMap) continue

                val rawAmt = txObj["amount"].doubleValOrNull() ?: continue
                if (rawAmt == 0.0) continue
                val tStr = (txObj["type"].strOrNull() ?: txObj["channel"].strOrNull() ?: "").lowercase(Locale.ROOT)
                val txType = when {
                    tStr in setOf("payment", "income", "deposit", "refund", "topup", "inflow", "repay", "repayment") -> TxType.Payment
                    tStr == "transfer" -> TxType.Transfer
                    rawAmt > 0.0 && tStr == "credit" -> TxType.Payment
                    else -> TxType.Charge
                }
                val cat = (txObj["category"].strOrNull() ?: "General").trim().ifEmpty { "General" }
                registerCategory(cat)
                val note = txObj["description"].strOrNull()
                    ?: txObj["merchant"].strOrNull()
                    ?: txObj["note"].strOrNull()
                    ?: txObj["channel"].strOrNull()
                    ?: cat
                val ts = parseTimestampMs(txObj["date"].strOrNull() ?: txObj["createdAt"].strOrNull(), nowMs)
                val adminFee = txObj["adminFee"].doubleValOrNull() ?: txObj["fee"].doubleValOrNull() ?: 0.0
                val tx = FinanceTransaction(
                    id = txId,
                    type = txType,
                    amount = abs(rawAmt),
                    currencyCode = CurrencyCatalog.spec(txObj["currency"].strOrNull() ?: cardCurr).code,
                    cardId = lineId,
                    merchantOrNote = note.trim(),
                    category = cat,
                    isOnline = (txObj["channel"].strOrNull() ?: "").contains("online", ignoreCase = true),
                    pending = txObj["pending"].boolOrNull() ?: false,
                    adminFee = adminFee.coerceAtLeast(0.0),
                    reimbursed = txObj["reimbursed"].boolOrNull() ?: false,
                    excludeFromReports = txObj["excludeFromReports"].boolOrNull() ?: false,
                    timestampMs = ts,
                    source = TxSource.CsvImport,
                )
                txMap[txId] = tx
                newTransactions += tx
            }
        }

        // 2. Parse spendingEntries (deduplicating against depositTransactionId already imported on creditLines)
        val spendingEntries = data["spendingEntries"].arrOrEmpty()
        var cashFallbackCreated = false
        for ((sIdx, spEl) in spendingEntries.withIndex()) {
            val sp = spEl.objOrNull() ?: continue
            val spId = sp["id"].strOrNull()?.takeIf { it.isNotBlank() } ?: "wf_sp_${sIdx + 1}"
            val depositTxId = sp["depositTransactionId"].strOrNull()?.takeIf { it.isNotBlank() }
            if (depositTxId != null && (depositTxId in importedSourceIds || depositTxId in txMap)) {
                continue
            }
            if (spId in txMap) continue

            val rawAmt = sp["amount"].doubleValOrNull() ?: continue
            if (rawAmt == 0.0) continue
            val typeStr = sp["type"].strOrNull()?.lowercase(Locale.ROOT) ?: "expense"
            val txType = if (typeStr == "income" || typeStr == "payment") TxType.Payment else TxType.Charge

            val targetLineId = sp["depositCreditLineId"].strOrNull()?.takeIf { it in cardMap } ?: run {
                val cashId = "wf_cash_general"
                if (cashId !in cardMap) {
                    cashFallbackCreated = true
                    cardsAdded++
                    cardMap[cashId] = WalletCard(
                        id = cashId,
                        name = "Cash / Spending",
                        kind = CardKind.Cash,
                        currencyCode = baseCurr,
                        skinPreset = CardSkinPreset.GradientObsidian,
                    )
                }
                cashId
            }

            val cat = (sp["category"].strOrNull() ?: "General").trim().ifEmpty { "General" }
            registerCategory(cat)
            val desc = sp["description"].strOrNull() ?: sp["note"].strOrNull() ?: cat
            val ts = parseTimestampMs(sp["date"].strOrNull() ?: sp["createdAt"].strOrNull(), nowMs)
            val cardCurr = cardMap[targetLineId]?.currencyCode ?: baseCurr
            val tx = FinanceTransaction(
                id = spId,
                type = txType,
                amount = abs(rawAmt),
                currencyCode = CurrencyCatalog.spec(sp["currency"].strOrNull() ?: cardCurr).code,
                cardId = targetLineId,
                merchantOrNote = desc.trim(),
                category = cat,
                pending = false,
                timestampMs = ts,
                source = TxSource.CsvImport,
            )
            txMap[spId] = tx
            newTransactions += tx
        }
        if (cashFallbackCreated && creditLines.isNotEmpty()) {
            warnings += "Created 'Cash / Spending' card for unlinked spendingEntries."
        }

        // Apply balance deltas ONLY for newly added non-pending transactions
        var cardList = cardMap.values.toList()
        for (tx in newTransactions) {
            if (!tx.pending) {
                cardList = applyDelta(cardList, tx, fxRates)
            }
        }

        // 3. Parse customCategories.asset
        data["customCategories"].objOrNull()?.get("asset")?.arrOrEmpty()?.forEach { el ->
            val catName = el.strOrNull()?.trim().orEmpty()
            if (catName.isNotEmpty()) assetCatNames += catName
        }

        // 4. Parse assets & lots
        val assetsById = workingState.assets.associateBy { it.id }.toMutableMap()
        var assetsAdded = 0
        for ((aIdx, aEl) in data["assets"].arrOrEmpty().withIndex()) {
            val a = aEl.objOrNull() ?: continue
            val assetId = a["id"].strOrNull()?.takeIf { it.isNotBlank() } ?: "wf_ast_${aIdx + 1}"
            val rawName = a["name"].strOrNull()?.trim().orEmpty().ifEmpty { "Asset ${aIdx + 1}" }
            val catGroup = a["category"].strOrNull()?.trim().orEmpty().ifEmpty { "Portofolio" }
            assetCatNames += catGroup

            val instrument = a["instrument"].objOrNull()
            val instKindStr = instrument?.get("kind")?.strOrNull().orEmpty().lowercase(Locale.ROOT)
            val rawInstSym = instrument?.get("symbol")?.strOrNull().orEmpty()
            val parsedMeta = resolveWorthfulInstrument(rawInstSym, instKindStr, rawName)

            val assetCurr = CurrencyCatalog.spec(
                a["lastPriceCurrency"].strOrNull()
                    ?: instrument?.get("currency")?.strOrNull()
                    ?: baseCurr
            ).code

            val lotsArr = a["lots"].arrOrEmpty()
            val parsedLots = lotsArr.mapIndexedNotNull { lIdx, lEl ->
                val lObj = lEl.objOrNull() ?: return@mapIndexedNotNull null
                val qty = lObj["units"].doubleValOrNull() ?: lObj["quantity"].doubleValOrNull() ?: return@mapIndexedNotNull null
                val price = lObj["price"].doubleValOrNull() ?: lObj["pricePerUnit"].doubleValOrNull() ?: 0.0
                if (qty <= 0.0) return@mapIndexedNotNull null
                val side = if (lObj["type"].strOrNull()?.equals("sell", ignoreCase = true) == true) LotSide.Sell else LotSide.Buy
                PortfolioLot(
                    id = lObj["id"].strOrNull()?.takeIf { it.isNotBlank() } ?: "${assetId}_l${lIdx + 1}",
                    side = side,
                    quantity = qty,
                    pricePerUnit = price,
                    currencyCode = CurrencyCatalog.spec(lObj["currency"].strOrNull() ?: assetCurr).code,
                    fee = lObj["fee"].doubleValOrNull() ?: 0.0,
                    timestampMs = parseTimestampMs(lObj["date"].strOrNull() ?: lObj["createdAt"].strOrNull(), nowMs),
                )
            }.toMutableList()

            val totalValue = a["value"].doubleValOrNull() ?: 0.0
            val unitsVal = a["units"].doubleValOrNull()
            val lastPriceRaw = a["lastPrice"].doubleValOrNull()
            if (parsedLots.isEmpty() && (totalValue > 0.0 || (unitsVal != null && unitsVal > 0.0))) {
                val qty = unitsVal?.takeIf { it > 0.0 } ?: 1.0
                val unitPrice = when {
                    totalValue > 0.0 -> totalValue / qty
                    lastPriceRaw != null && lastPriceRaw > 0.0 -> lastPriceRaw
                    else -> 0.0
                }
                parsedLots += PortfolioLot(
                    id = "${assetId}_l1",
                    side = LotSide.Buy,
                    quantity = qty,
                    pricePerUnit = unitPrice,
                    currencyCode = assetCurr,
                    timestampMs = parseTimestampMs(a["updatedAt"].strOrNull(), nowMs),
                )
            }

            val lastPriceIdr = lastPriceRaw?.takeIf { it > 0.0 }?.let {
                CurrencyCatalog.convert(it, assetCurr, "IDR", fxRates)
            }
            val lastPriceUsd = lastPriceRaw?.takeIf { it > 0.0 }?.let {
                if (assetCurr == "USD") it else CurrencyCatalog.convert(it, assetCurr, "USD", fxRates)
            }

            if (assetId !in assetsById) assetsAdded++
            assetsById[assetId] = PortfolioAsset(
                id = assetId,
                symbol = parsedMeta.symbol,
                name = instrument?.get("name")?.strOrNull()?.takeIf { it.isNotBlank() } ?: rawName,
                kind = parsedMeta.kind,
                coingeckoId = parsedMeta.coingeckoId,
                lots = parsedLots,
                lastMarketPriceUsd = lastPriceUsd,
                lastMarketPriceIdr = lastPriceIdr,
                priceUpdatedAtMs = parseTimestampMs(a["updatedAt"].strOrNull(), nowMs),
                categoryGroup = catGroup,
                notes = a["notes"].strOrNull().orEmpty(),
            )
        }

        // 5. Parse bills -> RecurringRule
        val rulesById = workingState.recurringRules.associateBy { it.id }.toMutableMap()
        var recurringAdded = 0
        val fallbackCardId = cardList.firstOrNull()?.id
        for ((bIdx, bEl) in data["bills"].arrOrEmpty().withIndex()) {
            val b = bEl.objOrNull() ?: continue
            val ruleId = b["id"].strOrNull()?.takeIf { it.isNotBlank() } ?: "wf_bill_${bIdx + 1}"
            if (ruleId in rulesById) continue
            val amount = b["amount"].doubleValOrNull()?.takeIf { it > 0.0 } ?: continue
            val cardId = b["paymentCreditLineId"].strOrNull()?.takeIf { id -> cardList.any { it.id == id } }
                ?: fallbackCardId
                ?: continue
            val cat = b["category"].strOrNull()?.trim()?.ifEmpty { "Bills" } ?: "Bills"
            registerCategory(cat)
            val freqStr = b["frequency"].strOrNull().orEmpty().lowercase(Locale.ROOT)
            val freq = when {
                "day" in freqStr || "daily" in freqStr -> RepeatFrequency.Daily
                "week" in freqStr -> RepeatFrequency.Weekly
                "year" in freqStr || "annual" in freqStr -> RepeatFrequency.Yearly
                else -> RepeatFrequency.Monthly
            }
            val dueDay = (b["dueDay"].intValOrNull() ?: 1).coerceIn(1, 28)
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMs
                set(Calendar.DAY_OF_MONTH, dueDay)
                if (timeInMillis < nowMs) add(Calendar.MONTH, 1)
            }
            recurringAdded++
            rulesById[ruleId] = RecurringRule(
                id = ruleId,
                title = b["name"].strOrNull()?.trim().orEmpty().ifEmpty { cat },
                type = TxType.Charge,
                amount = amount,
                currencyCode = cardList.firstOrNull { it.id == cardId }?.currencyCode ?: baseCurr,
                cardId = cardId,
                category = cat,
                frequency = freq,
                nextDueAtMs = cal.timeInMillis,
                enabled = true,
                isSubscription = true,
            )
        }

        // 6. Parse budgets
        val budgetsMap = workingState.budgetsByCategory.toMutableMap()
        var monthlyBudget = workingState.monthlyBudget
        var sumCategoryBudgets = 0.0
        for (bgEl in data["budgets"].arrOrEmpty()) {
            val bg = bgEl.objOrNull() ?: continue
            val key = bg["categoryKey"].strOrNull()?.trim().orEmpty()
            val amt = bg["amount"].doubleValOrNull() ?: continue
            if (amt < 0.0) continue
            if (key.equals("__total__", ignoreCase = true) || key.equals("total", ignoreCase = true) || key.isEmpty()) {
                if (amt > 0.0) monthlyBudget = amt
            } else {
                budgetsMap[key] = amt
                sumCategoryBudgets += amt
                registerCategory(key)
            }
        }
        if (monthlyBudget <= 0.0 && sumCategoryBudgets > 0.0) {
            monthlyBudget = sumCategoryBudgets
        }

        val finalCategories = categoryNames.toList()
        val catsAdded = (finalCategories.size - existing.categories.size).coerceAtLeast(0)

        val nextState = workingState.copy(
            baseCurrency = baseCurr,
            monthlyBudget = monthlyBudget,
            fxRatesToIdr = fxRates,
            fxUpdatedAtMs = nowMs,
            cards = cardList,
            transactions = txMap.values.sortedByDescending { it.timestampMs },
            recurringRules = rulesById.values.toList(),
            assets = assetsById.values.toList(),
            categories = finalCategories,
            categoryDefs = categoryDefsMap.values.toList(),
            assetCategories = assetCatNames.toList(),
            budgetsByCategory = budgetsMap,
        )

        return FinanceBackupImportOutput(
            nextState = nextState,
            result = FinanceImportResult(
                format = "Worthful v2 JSON",
                cardsAdded = cardsAdded,
                transactionsAdded = newTransactions.size,
                assetsAdded = assetsAdded,
                recurringAdded = recurringAdded,
                categoriesAdded = catsAdded,
                warnings = warnings,
            ),
        )
    }

    private fun importCsv(
        csvText: String,
        existing: FinancePersistedState,
        targetCardIdForCsv: String?,
        nowMs: Long,
    ): FinanceBackupImportOutput {
        val lines = csvText.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.isEmpty()) {
            return FinanceBackupImportOutput(existing, FinanceImportResult("CSV", 0, 0, 0, 0, 0, listOf("Empty CSV")))
        }

        val sep = if (lines.first().count { it == ';' } > lines.first().count { it == ',' }) ';' else ','
        val firstCols = splitCsvLine(lines.first(), sep).map { it.lowercase(Locale.ROOT) }
        val hasHeader = firstCols.any {
            it in setOf("date", "tanggal", "amount", "nominal", "debit", "credit", "merchant", "description", "category", "type")
        }

        val idxDate = firstCols.indexOfFirst { it in setOf("date", "tanggal", "time", "createdat") }.takeIf { hasHeader && it >= 0 } ?: 0
        val idxType = firstCols.indexOfFirst { it in setOf("type", "tipe") }.takeIf { hasHeader && it >= 0 }
        val idxAmt = firstCols.indexOfFirst { it in setOf("amount", "nominal", "value", "total") }.takeIf { hasHeader && it >= 0 }
        val idxCurr = firstCols.indexOfFirst { it in setOf("currency", "curr", "mata_uang") }.takeIf { hasHeader && it >= 0 }
        val idxCard = firstCols.indexOfFirst { it in setOf("card", "cardid", "wallet", "account") }.takeIf { hasHeader && it >= 0 }
        val idxNote = firstCols.indexOfFirst { it in setOf("merchant", "description", "note", "keterangan", "title") }.takeIf { hasHeader && it >= 0 }
        val idxCat = firstCols.indexOfFirst { it in setOf("category", "kategori") }.takeIf { hasHeader && it >= 0 }
        val idxFee = firstCols.indexOfFirst { it in setOf("adminfee", "fee", "admin") }.takeIf { hasHeader && it >= 0 }

        var cards = existing.cards
        var cardsAdded = 0
        val defaultCardId = targetCardIdForCsv?.takeIf { id -> cards.any { it.id == id } }
            ?: cards.firstOrNull()?.id
            ?: run {
                cardsAdded++
                val c = WalletCard(
                    id = "csv_wallet",
                    name = "Imported Wallet",
                    kind = CardKind.Debit,
                    currencyCode = existing.baseCurrency,
                    skinPreset = CardSkinPreset.GradientObsidian,
                )
                cards = cards + c
                c.id
            }

        val newTxs = mutableListOf<FinanceTransaction>()
        val catNames = linkedSetOf<String>().apply { addAll(existing.categories) }
        val defsMap = existing.categoryDefs.associateBy { it.name.lowercase(Locale.ROOT) }.toMutableMap()

        val startRow = if (hasHeader) 1 else 0
        for (i in startRow until lines.size) {
            val cols = splitCsvLine(lines[i], sep)
            if (cols.isEmpty()) continue
            val ts = parseTimestampMs(cols.getOrNull(idxDate), nowMs - (i * 1000L))

            val rawAmt = idxAmt?.let { cols.getOrNull(it) }?.let {
                FinanceCalculator.parseSmartNumber(it, allowSmallDecimals = true)
            } ?: cols.firstNotNullOfOrNull { FinanceCalculator.parseSmartNumber(it, allowSmallDecimals = false) }
                ?: continue
            if (rawAmt == 0.0) continue

            val typeHint = idxType?.let { cols.getOrNull(it) }.orEmpty().lowercase(Locale.ROOT)
            val txType = when {
                typeHint in setOf("payment", "income", "credit", "deposit", "pemasukan") -> TxType.Payment
                typeHint == "transfer" -> TxType.Transfer
                typeHint in setOf("charge", "expense", "debit", "pengeluaran") -> TxType.Charge
                rawAmt > 0.0 && hasHeader && idxType == null -> TxType.Charge
                rawAmt < 0.0 -> TxType.Charge
                else -> TxType.Payment
            }

            val resolvedCardId = idxCard?.let { cIdx ->
                val token = cols.getOrNull(cIdx).orEmpty().trim()
                cards.firstOrNull { it.id == token || it.name.equals(token, ignoreCase = true) }?.id
            } ?: defaultCardId

            val cardCurr = cards.firstOrNull { it.id == resolvedCardId }?.currencyCode ?: existing.baseCurrency
            val curr = idxCurr?.let { cols.getOrNull(it) }?.takeIf { it.isNotBlank() }
                ?.let { CurrencyCatalog.spec(it).code } ?: cardCurr

            val note = idxNote?.let { cols.getOrNull(it) }?.takeIf { it.isNotBlank() }
                ?: cols.firstOrNull { it.any { ch -> ch.isLetter() } && it.length >= 2 }
                ?: "CSV Import"

            val cat = idxCat?.let { cols.getOrNull(it) }?.trim()?.takeIf { it.isNotEmpty() } ?: "General"
            if (catNames.none { it.equals(cat, ignoreCase = true) }) catNames += cat
            defsMap.putIfAbsent(cat.lowercase(Locale.ROOT), defaultCategoryDef(cat))

            val fee = idxFee?.let { cols.getOrNull(it) }?.let {
                FinanceCalculator.parseSmartNumber(it, allowSmallDecimals = true)
            }?.coerceAtLeast(0.0) ?: 0.0

            val tx = FinanceTransaction(
                id = "csv_${nowMs}_$i",
                type = txType,
                amount = abs(rawAmt),
                currencyCode = curr,
                cardId = resolvedCardId,
                merchantOrNote = note.trim(),
                category = cat,
                adminFee = fee,
                timestampMs = ts,
                source = TxSource.CsvImport,
            )
            newTxs += tx
            cards = applyDelta(cards, tx, existing.fxRatesToIdr)
        }

        val next = existing.copy(
            cards = cards,
            transactions = (newTxs + existing.transactions).sortedByDescending { it.timestampMs },
            categories = catNames.toList(),
            categoryDefs = defsMap.values.toList(),
        )
        return FinanceBackupImportOutput(
            nextState = next,
            result = FinanceImportResult(
                format = "CSV Statement",
                cardsAdded = cardsAdded,
                transactionsAdded = newTxs.size,
                assetsAdded = 0,
                recurringAdded = 0,
                categoriesAdded = (catNames.size - existing.categories.size).coerceAtLeast(0),
            ),
        )
    }

    private fun applyDelta(
        cards: List<WalletCard>,
        tx: FinanceTransaction,
        liveRates: Map<String, Double>,
    ): List<WalletCard> = cards.map { card ->
        when {
            tx.type == TxType.Transfer && card.id == tx.cardId -> {
                val outInCard = CurrencyCatalog.convert(tx.amount + tx.adminFee, tx.currencyCode, card.currencyCode, liveRates)
                card.copy(balance = card.balance - outInCard)
            }
            tx.type == TxType.Transfer && card.id == tx.toCardId -> {
                val inInCard = CurrencyCatalog.convert(tx.amount, tx.currencyCode, card.currencyCode, liveRates)
                card.copy(balance = card.balance + inInCard)
            }
            tx.type == TxType.Charge && card.id == tx.cardId -> {
                val outInCard = CurrencyCatalog.convert(tx.amount + tx.adminFee, tx.currencyCode, card.currencyCode, liveRates)
                card.copy(balance = card.balance - outInCard)
            }
            tx.type == TxType.Payment && card.id == tx.cardId -> {
                val inInCard = CurrencyCatalog.convert(tx.amount - tx.adminFee, tx.currencyCode, card.currencyCode, liveRates)
                card.copy(balance = card.balance + inInCard)
            }
            else -> card
        }
    }

    private data class ResolvedInstrument(val symbol: String, val kind: AssetKind, val coingeckoId: String?)

    private fun resolveWorthfulInstrument(rawSym: String, instKind: String, name: String): ResolvedInstrument {
        val symLower = rawSym.lowercase(Locale.ROOT)
        if (symLower.startsWith("crypto:")) {
            val cgId = symLower.removePrefix("crypto:").trim()
            val ticker = COINGECKO_TO_TICKER[cgId] ?: cgId.uppercase(Locale.ROOT).take(8)
            return ResolvedInstrument(ticker, AssetKind.Crypto, cgId)
        }
        if (symLower.startsWith("stock:")) {
            return ResolvedInstrument(rawSym.substringAfter(':').uppercase(Locale.ROOT), AssetKind.Stock, null)
        }
        if (symLower.startsWith("gold:")) {
            return ResolvedInstrument("XAUT", AssetKind.Gold, "tether-gold")
        }
        if (symLower.startsWith("fx:")) {
            return ResolvedInstrument(rawSym.substringAfter(':').uppercase(Locale.ROOT), AssetKind.Forex, null)
        }
        val kind = when {
            "crypto" in instKind -> AssetKind.Crypto
            "stock" in instKind -> AssetKind.Stock
            "gold" in instKind -> AssetKind.Gold
            "fx" in instKind || "forex" in instKind -> AssetKind.Forex
            else -> AssetKind.Other
        }
        val fallbackSym = rawSym.ifBlank { name.uppercase(Locale.ROOT).replace(Regex("[^A-Z0-9.]"), "").take(10).ifEmpty { "ASSET" } }
        return ResolvedInstrument(fallbackSym, kind, if (kind == AssetKind.Crypto) MarketPriceFetcher.COINGECKO_IDS[fallbackSym] else null)
    }

    private val COINGECKO_TO_TICKER: Map<String, String> = mapOf(
        "bitcoin" to "BTC",
        "ethereum" to "ETH",
        "solana" to "SOL",
        "binancecoin" to "BNB",
        "ripple" to "XRP",
        "tether" to "USDT",
        "usd-coin" to "USDC",
        "cardano" to "ADA",
        "dogecoin" to "DOGE",
        "toncoin" to "TON",
        "tether-gold" to "XAUT",
    )

    private fun guessSkinPreset(hint: String): CardSkinPreset {
        val h = hint.lowercase(Locale.ROOT)
        return when {
            "solitaire" in h -> CardSkinPreset.BcaSolitaire
            "bca" in h && "xpresi" in h -> CardSkinPreset.XpresiDebit
            "bca" in h -> CardSkinPreset.BcaSolitaire
            "mandiri" in h -> CardSkinPreset.MandiriPrioritas
            "bri" in h -> CardSkinPreset.BriPrioritas
            "bni" in h || "emerald" in h -> CardSkinPreset.BniEmerald
            "cimb" in h -> CardSkinPreset.CimbPrivate
            "jago" in h -> CardSkinPreset.JagoBlack
            "centurion" in h -> CardSkinPreset.CenturionBlack
            "platinum" in h && "amex" in h -> CardSkinPreset.PlatinumMetal
            "morgan" in h -> CardSkinPreset.JpMorganReserve
            "apple" in h || "titanium" in h -> CardSkinPreset.AppleTitanium
            "insignia" in h -> CardSkinPreset.DbsInsignia
            "dbs" in h -> CardSkinPreset.DbsPlatinum
            "uob" in h && "reserve" in h -> CardSkinPreset.UobReserve
            "uob" in h -> CardSkinPreset.UobBlue
            "ocbc" in h -> CardSkinPreset.OcbcPremier
            "hsbc" in h -> CardSkinPreset.HsbcJade
            "jcb" in h -> CardSkinPreset.JcbTheClass
            "icbc" in h -> CardSkinPreset.IcbcPrivateGold
            "revolut" in h -> CardSkinPreset.RevolutUltra
            "coutts" in h -> CardSkinPreset.CouttsSilk
            "emirates" in h || "dubai" in h -> CardSkinPreset.EmiratesInfinite
            "sapphire" in h -> CardSkinPreset.SapphireReserve
            "chase" in h -> CardSkinPreset.ChaseDebit
            "xpresi" in h -> CardSkinPreset.XpresiDebit
            "bilibili" in h || "boc" in h || "unionpay" in h -> CardSkinPreset.BilibiliBoc
            "gold" in h -> CardSkinPreset.GradientGold
            else -> CardSkinPreset.GradientObsidian
        }
    }

    internal fun defaultCategoryDef(name: String): FinanceCategoryDef {
        val k = name.lowercase(Locale.ROOT)
        return when {
            "makan" in k || "jajan" in k || "food" in k -> FinanceCategoryDef(name, "Utensils", 0xFF34C759L)
            "kopi" in k || "coffee" in k || "cafe" in k -> FinanceCategoryDef(name, "Coffee", 0xFFF59E0BL)
            "transport" in k || "car" in k || "grab" in k || "gojek" in k -> FinanceCategoryDef(name, "Car", 0xFF38BDF8L)
            "belanja" in k || "shop" in k -> FinanceCategoryDef(name, "ShoppingCart", 0xFFA78BFAL)
            "util" in k || "tagihan" in k || "bill" in k -> FinanceCategoryDef(name, "Bolt", 0xFF22C55EL)
            "home" in k || "rent" in k || "kost" in k -> FinanceCategoryDef(name, "Home", 0xFF0A84FFL)
            "gaji" in k || "salary" in k || "income" in k -> FinanceCategoryDef(name, "Briefcase", 0xFF14B8A6L)
            "invest" in k || "saham" in k || "crypto" in k -> FinanceCategoryDef(name, "TrendingUp", 0xFF0A84FFL)
            "health" in k || "kesehatan" in k -> FinanceCategoryDef(name, "HeartPulse", 0xFFFF5A5FL)
            "hiburan" in k || "game" in k -> FinanceCategoryDef(name, "Gamepad", 0xFFEC4899L)
            else -> FinanceCategoryDef(name, "Tag", 0xFF34C759L)
        }
    }

    internal fun parseTimestampMs(raw: String?, fallbackMs: Long): Long {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return fallbackMs
        s.toLongOrNull()?.let { n ->
            return if (n < 10_000_000_000L) n * 1000L else n
        }
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd",
            "yyyy/MM/dd",
            "dd/MM/yyyy",
            "dd-MM-yyyy",
        )
        for (pat in patterns) {
            runCatching {
                SimpleDateFormat(pat, Locale.US).apply {
                    isLenient = false
                    if (pat.endsWith("'Z'")) timeZone = TimeZone.getTimeZone("UTC")
                }.parse(s)?.time
            }.getOrNull()?.let { return it }
        }
        return fallbackMs
    }

    private fun splitCsvLine(line: String, sep: Char): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == sep && !inQuotes -> {
                    out += sb.toString().trim()
                    sb.setLength(0)
                }
                else -> sb.append(ch)
            }
        }
        out += sb.toString().trim()
        return out
    }

    private fun JsonElement?.strOrNull(): String? = (this as? JsonPrimitive)?.contentOrNull
    private fun JsonElement?.doubleValOrNull(): Double? = (this as? JsonPrimitive)?.doubleOrNull
    private fun JsonElement?.intValOrNull(): Int? = (this as? JsonPrimitive)?.intOrNull
    private fun JsonElement?.boolOrNull(): Boolean? = (this as? JsonPrimitive)?.booleanOrNull
    private fun JsonElement?.objOrNull(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arrOrEmpty(): JsonArray = (this as? JsonArray) ?: JsonArray(emptyList())
}
