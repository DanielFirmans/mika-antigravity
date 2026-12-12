package com.wangzan101.mika.finance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.R
import com.wangzan101.mika.finance.AssetKind
import com.wangzan101.mika.finance.CurrencyCatalog
import com.wangzan101.mika.finance.FinanceCalculator
import com.wangzan101.mika.finance.FinanceManager
import com.wangzan101.mika.finance.FinancePersistedState
import com.wangzan101.mika.finance.LotSide
import com.wangzan101.mika.finance.PortfolioAsset
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.components.mikaPressClickable
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

private data class AssetSuggestion(
    val symbol: String,
    val name: String,
    val kind: AssetKind,
)

private val ASSET_CATALOG_SUGGESTIONS = listOf(
    AssetSuggestion("BTC", "Bitcoin", AssetKind.Crypto),
    AssetSuggestion("ETH", "Ethereum", AssetKind.Crypto),
    AssetSuggestion("SOL", "Solana", AssetKind.Crypto),
    AssetSuggestion("BNB", "BNB", AssetKind.Crypto),
    AssetSuggestion("XRP", "Ripple", AssetKind.Crypto),
    AssetSuggestion("USDT", "Tether USD", AssetKind.Crypto),
    AssetSuggestion("USDC", "USD Coin", AssetKind.Crypto),
    AssetSuggestion("DOGE", "Dogecoin", AssetKind.Crypto),
    AssetSuggestion("TON", "Toncoin", AssetKind.Crypto),
    AssetSuggestion("ADA", "Cardano", AssetKind.Crypto),
    AssetSuggestion("AVAX", "Avalanche", AssetKind.Crypto),
    AssetSuggestion("SUI", "Sui", AssetKind.Crypto),
    AssetSuggestion("XAUT", "Tether Gold", AssetKind.Gold),
    AssetSuggestion("PAXG", "PAX Gold", AssetKind.Gold),
    AssetSuggestion("EMAS", "Emas Antam", AssetKind.Gold),
    AssetSuggestion("BBCA.JK", "Bank Central Asia", AssetKind.Stock),
    AssetSuggestion("BBRI.JK", "Bank Rakyat Indonesia", AssetKind.Stock),
    AssetSuggestion("BMRI.JK", "Bank Mandiri", AssetKind.Stock),
    AssetSuggestion("TLKM.JK", "Telkom Indonesia", AssetKind.Stock),
    AssetSuggestion("ASII.JK", "Astra International", AssetKind.Stock),
    AssetSuggestion("AAPL", "Apple Inc.", AssetKind.Stock),
    AssetSuggestion("NVDA", "NVIDIA", AssetKind.Stock),
    AssetSuggestion("MSFT", "Microsoft", AssetKind.Stock),
    AssetSuggestion("TSLA", "Tesla", AssetKind.Stock),
    AssetSuggestion("AMZN", "Amazon", AssetKind.Stock),
    AssetSuggestion("GOOGL", "Alphabet", AssetKind.Stock),
)

/**
 * Simplified Asset / Portfolio Editor Sheet:
 * - Top `Manual value | Market price` toggle (both unlocked)
 * - Market Price mode: 3 fields only (`Search/Type Asset` type-ahead dropdown shown ONLY when typing,
 *   `Quantity`, `Price per unit`) + Currency picker pill + custom Asset Categories (starts empty).
 * - Strict Keyboard vs Numpad mutual exclusion.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AssetEditorSheet(
    manager: FinanceManager,
    state: FinancePersistedState,
    existing: PortfolioAsset? = null,
    initialManualMode: Boolean = existing?.manualPriceIdr != null || existing == null,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var marketMode by remember { mutableStateOf(!initialManualMode) }
    var nameText by remember { mutableStateOf(existing?.name.orEmpty()) }
    var symbolText by remember { mutableStateOf(existing?.symbol.orEmpty()) }
    var assetQuery by remember {
        mutableStateOf(
            when {
                existing == null -> ""
                existing.name.isNotBlank() && !existing.name.equals(existing.symbol, true) -> "${existing.symbol} · ${existing.name}"
                else -> existing.symbol
            },
        )
    }
    var assetDropdownOpen by remember { mutableStateOf(false) }
    var kind by remember { mutableStateOf(existing?.kind ?: AssetKind.Crypto) }
    var categoryGroup by remember { mutableStateOf(existing?.categoryGroup.orEmpty()) }
    var currencyCode by remember {
        mutableStateOf(existing?.lots?.firstOrNull()?.currencyCode ?: state.baseCurrency)
    }
    var notesText by remember { mutableStateOf(existing?.notes.orEmpty()) }
    var showNotes by remember { mutableStateOf(existing?.notes?.isNotEmpty() == true) }
    var addingCategory by remember { mutableStateOf(false) }
    var newCategoryText by remember { mutableStateOf("") }

    val initManualVal = existing?.let {
        CurrencyCatalog.convert(it.currentValueIdr(state.fxRatesToIdr), "IDR", currencyCode, state.fxRatesToIdr)
    } ?: 0.0
    var manualValueExpr by remember {
        mutableStateOf(if (initManualVal > 0.0) FinanceCalculator.doubleToInputString(initManualVal) else "")
    }
    val initQty = existing?.netQuantity() ?: 0.0
    var qtyExpr by remember {
        mutableStateOf(if (initQty > 0.0) FinanceCalculator.doubleToInputString(initQty) else "")
    }
    val initAvg = existing?.let {
        CurrencyCatalog.convert(it.avgBuyPriceIdr(state.fxRatesToIdr), "IDR", currencyCode, state.fxRatesToIdr)
    } ?: 0.0
    var buyPriceExpr by remember {
        mutableStateOf(if (initAvg > 0.0) FinanceCalculator.doubleToInputString(initAvg) else "")
    }

    var activeNumField by remember { mutableIntStateOf(if (marketMode) -1 else 0) }
    var showCurrencyPicker by remember { mutableStateOf(false) }

    val filteredSuggestions = remember(assetQuery) {
        val q = assetQuery.trim()
        if (q.isEmpty()) emptyList()
        else ASSET_CATALOG_SUGGESTIONS.filter {
            it.symbol.contains(q, ignoreCase = true) ||
                it.name.contains(q, ignoreCase = true) ||
                it.kind.name.contains(q, ignoreCase = true)
        }.take(6)
    }

    fun resolvedSymbolAndName(): Pair<String, String> {
        val cleanSym = symbolText.trim().ifEmpty {
            assetQuery.substringBefore('·').trim().uppercase().replace(" ", "")
        }
        val cleanName = nameText.trim().ifEmpty {
            assetQuery.substringAfter('·', assetQuery).trim().ifEmpty { cleanSym }
        }
        return cleanSym to cleanName
    }

    fun saveAsset() {
        if (!marketMode) {
            val v = FinanceCalculator.evaluateExpression(manualValueExpr) ?: 0.0
            if (v < 0.0) return
            val finalName = nameText.trim().ifEmpty { assetQuery.trim() }.ifEmpty { "Asset" }
            if (existing != null) {
                manager.updateAssetDetails(
                    assetId = existing.id,
                    name = finalName,
                    symbol = symbolText.trim().ifEmpty { finalName },
                    kind = existing.kind,
                    categoryGroup = categoryGroup,
                    notes = notesText,
                    manualValueInCurrency = v,
                    currencyCode = currencyCode,
                )
            } else {
                if (v <= 0.0) return
                manager.addManualAsset(
                    name = finalName,
                    valueInCurrency = v,
                    currencyCode = currencyCode,
                    categoryGroup = categoryGroup,
                    kind = AssetKind.Other,
                    notes = notesText,
                )
            }
            onDismiss()
        } else {
            val q = FinanceCalculator.evaluateExpression(qtyExpr)
                ?: FinanceCalculator.parseSmartNumber(qtyExpr, currencyCode, allowSmallDecimals = true) ?: 0.0
            val p = FinanceCalculator.evaluateExpression(buyPriceExpr)
                ?: FinanceCalculator.parseSmartNumber(buyPriceExpr, currencyCode, allowSmallDecimals = false) ?: 0.0
            val (finalSym, finalName) = resolvedSymbolAndName()
            if (q <= 0.0 || finalSym.isBlank()) return
            if (existing != null) {
                manager.updateAssetDetails(
                    assetId = existing.id,
                    name = finalName,
                    symbol = finalSym,
                    kind = kind,
                    categoryGroup = categoryGroup,
                    notes = notesText,
                    manualValueInCurrency = null,
                    currencyCode = currencyCode,
                    quantity = q,
                    avgBuyPrice = p,
                )
            } else {
                manager.addAssetLot(
                    symbol = finalSym,
                    name = finalName,
                    kind = kind,
                    side = LotSide.Buy,
                    quantity = q,
                    pricePerUnit = p,
                    currencyCode = currencyCode,
                    note = notesText,
                    categoryGroup = categoryGroup,
                )
            }
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.surface,
        shape = MikaShapes.SheetTop,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleSheetIconButton(MikaIcons.Close, onClick = onDismiss)
                Row(
                    modifier = Modifier
                        .clip(MikaShapes.Pill)
                        .background(c.fill)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ModeSwitchPill(
                        label = stringResource(R.string.finance_asset_manual_value),
                        selected = !marketMode,
                        onClick = { marketMode = false; activeNumField = 0; focusManager.clearFocus(force = true); keyboard?.hide() },
                    )
                    ModeSwitchPill(
                        label = stringResource(R.string.finance_asset_market_price),
                        selected = marketMode,
                        onClick = { marketMode = true; activeNumField = -1 },
                    )
                }
                CircleSheetIconButton(
                    icon = MikaIcons.Check,
                    highlighted = true,
                    onClick = { saveAsset() },
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!marketMode) {
                    val liveManual = FinanceCalculator.formatLiveResult(manualValueExpr)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                focusManager.clearFocus(force = true)
                                keyboard?.hide()
                                activeNumField = 0
                            }
                            .padding(vertical = 4.dp),
                    ) {
                        Text(
                            text = liveManual.primary,
                            style = MikaType.Display.copy(fontSize = 36.sp, fontWeight = FontWeight.Bold),
                            color = if (manualValueExpr.isEmpty()) c.ink3 else c.ink,
                            textAlign = TextAlign.Center,
                        )
                        liveManual.formulaHint?.let { hint ->
                            Text(hint, style = MikaType.Micro, color = c.ink3)
                        }
                    }
                } else {
                    FinanceInputField(
                        value = assetQuery,
                        onValueChange = { typed ->
                            assetQuery = typed
                            symbolText = typed.substringBefore('·').trim().uppercase()
                            nameText = typed.substringAfter('·', "").trim()
                            assetDropdownOpen = typed.isNotBlank()
                            activeNumField = -1
                        },
                        hint = stringResource(R.string.finance_asset_search_hint),
                        onFocused = {
                            activeNumField = -1
                            if (assetQuery.isNotBlank()) assetDropdownOpen = true
                        },
                    )
                    if (assetDropdownOpen && filteredSuggestions.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.fill)
                                .border(0.8.dp, c.hair, RoundedCornerShape(14.dp)),
                        ) {
                            filteredSuggestions.forEachIndexed { idx, sug ->
                                if (idx > 0) SheetHairline()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            symbolText = sug.symbol
                                            nameText = sug.name
                                            kind = sug.kind
                                            assetQuery = "${sug.symbol} · ${sug.name}"
                                            assetDropdownOpen = false
                                            focusManager.clearFocus(force = true)
                                            keyboard?.hide()
                                            activeNumField = 1
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("${sug.symbol} — ${sug.name}", style = MikaType.BodyStrong, color = c.ink)
                                    Text(sug.kind.name, style = MikaType.Micro, color = c.ink3)
                                }
                            }
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val liveQty = FinanceCalculator.formatLiveResult(qtyExpr)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(MikaShapes.Chip)
                                .background(if (activeNumField == 1) c.accentSoft else c.fill)
                                .border(1.dp, if (activeNumField == 1) c.accent else c.hair, MikaShapes.Chip)
                                .clickable {
                                    focusManager.clearFocus(force = true)
                                    keyboard?.hide()
                                    assetDropdownOpen = false
                                    activeNumField = 1
                                }
                                .padding(10.dp),
                        ) {
                            Text(stringResource(R.string.finance_asset_qty_hint), style = MikaType.Micro, color = c.ink3)
                            Text(if (qtyExpr.isEmpty()) "0" else liveQty.primary, style = MikaType.BodyStrong, color = c.ink)
                            liveQty.formulaHint?.let { hint ->
                                Text(hint, style = MikaType.Micro, color = c.ink3)
                            }
                        }
                        val liveBuy = FinanceCalculator.formatLiveResult(buyPriceExpr)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(MikaShapes.Chip)
                                .background(if (activeNumField == 2) c.accentSoft else c.fill)
                                .border(1.dp, if (activeNumField == 2) c.accent else c.hair, MikaShapes.Chip)
                                .clickable {
                                    focusManager.clearFocus(force = true)
                                    keyboard?.hide()
                                    assetDropdownOpen = false
                                    activeNumField = 2
                                }
                                .padding(10.dp),
                        ) {
                            Text(stringResource(R.string.finance_asset_price_hint), style = MikaType.Micro, color = c.ink3)
                            Text(liveBuy.primary, style = MikaType.BodyStrong, color = c.ink)
                            liveBuy.formulaHint?.let { hint ->
                                Text(hint, style = MikaType.Micro, color = c.ink3)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .mikaPressClickable(clipShape = MikaShapes.Pill) { showCurrencyPicker = true }
                        .clip(MikaShapes.Pill)
                        .background(c.fill)
                        .border(0.8.dp, c.hair, MikaShapes.Pill)
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(currencyCode, style = MikaType.Caption, color = c.ink)
                    Icon(MikaIcons.ChevronDown, contentDescription = null, tint = c.ink3, modifier = Modifier.size(13.dp))
                }

                if (!marketMode) {
                    FinanceInputField(
                        value = nameText,
                        onValueChange = { nameText = it; activeNumField = -1 },
                        hint = stringResource(R.string.finance_asset_name_hint),
                        onFocused = { activeNumField = -1 },
                        modifier = Modifier.fillMaxWidth(0.75f),
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    state.assetCategories.forEach { cat ->
                        val on = categoryGroup == cat
                        Text(
                            text = cat,
                            style = MikaType.Caption.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal),
                            color = if (on) Color(0xFF7CB8FF) else c.ink2,
                            modifier = Modifier
                                .clip(MikaShapes.Pill)
                                .background(if (on) Color(0xFF19304D) else c.fill)
                                .border(1.dp, if (on) Color(0xFF3378DC) else c.hair, MikaShapes.Pill)
                                .clickable { categoryGroup = if (on) "" else cat }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                    DashedPillButton(stringResource(R.string.finance_add_category)) {
                        addingCategory = !addingCategory
                    }
                }

                if (addingCategory) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        FinanceInputField(
                            value = newCategoryText,
                            onValueChange = { newCategoryText = it },
                            hint = stringResource(R.string.finance_new_category_hint),
                            onFocused = { activeNumField = -1 },
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "OK",
                            style = MikaType.Label,
                            color = c.onAccent,
                            modifier = Modifier
                                .clip(MikaShapes.Pill)
                                .background(c.accent)
                                .clickable {
                                    val clean = newCategoryText.trim()
                                    if (clean.isNotEmpty()) {
                                        manager.store.addAssetCategory(clean)
                                        categoryGroup = clean
                                        newCategoryText = ""
                                        addingCategory = false
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }

                DashedPillButton("+ Notes", active = showNotes || notesText.isNotBlank()) { showNotes = !showNotes }
                if (showNotes) {
                    FinanceInputField(
                        value = notesText,
                        onValueChange = { notesText = it },
                        hint = "Optional note",
                        onFocused = { activeNumField = -1 },
                    )
                }
            }

            if (activeNumField >= 0 && !imeVisible) {
                val curExpr = when (activeNumField) {
                    1 -> qtyExpr
                    2 -> buyPriceExpr
                    else -> manualValueExpr
                }
                FinanceCalcNumpad(
                    expression = curExpr,
                    onExpressionChange = { next ->
                        when (activeNumField) {
                            1 -> qtyExpr = next
                            2 -> buyPriceExpr = next
                            else -> manualValueExpr = next
                        }
                    },
                    onConfirm = {
                        if (marketMode && activeNumField == 1) {
                            activeNumField = 2
                        } else {
                            saveAsset()
                        }
                    },
                )
            }
        }
    }

    if (showCurrencyPicker) {
        CurrencyPickerModal(
            selectedCode = currencyCode,
            baseCurrency = state.baseCurrency,
            cards = state.cards,
            fxRatesToIdr = state.fxRatesToIdr,
            onSelect = { currencyCode = it },
            onDismiss = { showCurrencyPicker = false },
        )
    }
}

@Composable
private fun ModeSwitchPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = MikaTheme.colors
    Text(
        text = label,
        style = MikaType.Caption.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
        color = if (selected) Color(0xFF101318) else c.ink2,
        modifier = Modifier
            .clip(MikaShapes.Pill)
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BudgetNumpadSheet(
    currentBudgetIdr: Double,
    onSave: (Double) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var expr by remember { mutableStateOf(FinanceCalculator.doubleToInputString(currentBudgetIdr)) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.surface,
        shape = MikaShapes.SheetTop,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                CircleSheetIconButton(MikaIcons.Close, onClick = onDismiss)
                Text(stringResource(R.string.finance_edit_budget), style = MikaType.Title, color = c.ink)
                CircleSheetIconButton(
                    icon = MikaIcons.Check,
                    highlighted = true,
                    onClick = {
                        FinanceCalculator.evaluateExpression(expr)?.let {
                            onSave(it)
                            onDismiss()
                        }
                    },
                )
            }
            val liveBudget = FinanceCalculator.formatLiveResult(expr)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(vertical = 8.dp),
            ) {
                Text(
                    text = "Rp ${liveBudget.primary}",
                    style = MikaType.Display.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold),
                    color = c.ink,
                )
                liveBudget.formulaHint?.let { hint ->
                    Text(hint, style = MikaType.Micro, color = c.ink3)
                }
            }
            FinanceCalcNumpad(
                expression = expr,
                onExpressionChange = { expr = it },
                onConfirm = { v ->
                    if (v != null && v >= 0.0) {
                        onSave(v)
                        onDismiss()
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddCashSheet(
    manager: FinanceManager,
    state: FinancePersistedState,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf("Cash Wallet") }
    var expr by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf(state.baseCurrency) }
    var showCurrencyPicker by remember { mutableStateOf(false) }
    var showNumpad by remember { mutableStateOf(true) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.surface,
        shape = MikaShapes.SheetTop,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                CircleSheetIconButton(MikaIcons.Close, onClick = onDismiss)
                Text(stringResource(R.string.finance_menu_add_cash), style = MikaType.Title, color = c.ink)
                CircleSheetIconButton(
                    icon = MikaIcons.Check,
                    highlighted = name.isNotBlank(),
                    onClick = {
                        val bal = FinanceCalculator.evaluateExpression(expr) ?: 0.0
                        manager.addCashWallet(name, bal, currency)
                        onDismiss()
                    },
                )
            }
            val liveCash = FinanceCalculator.formatLiveResult(expr)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        focusManager.clearFocus(force = true)
                        keyboard?.hide()
                        showNumpad = true
                    },
            ) {
                Text(
                    text = liveCash.primary,
                    style = MikaType.Display.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold),
                    color = c.ink,
                )
                liveCash.formulaHint?.let { hint ->
                    Text(hint, style = MikaType.Micro, color = c.ink3)
                }
            }
            Row(
                modifier = Modifier
                    .mikaPressClickable(clipShape = MikaShapes.Pill) { showCurrencyPicker = true }
                    .clip(MikaShapes.Pill)
                    .background(c.fill)
                    .border(0.8.dp, c.hair, MikaShapes.Pill)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(currency, style = MikaType.Caption, color = c.ink)
                Icon(MikaIcons.ChevronDown, contentDescription = null, tint = c.ink3, modifier = Modifier.size(13.dp))
            }
            FinanceInputField(
                value = name,
                onValueChange = { name = it },
                hint = "Cash / Pocket Name",
                onFocused = { showNumpad = false },
            )
            if (showNumpad && !imeVisible) {
                FinanceCalcNumpad(
                    expression = expr,
                    onExpressionChange = { expr = it },
                    onConfirm = { v ->
                        manager.addCashWallet(name, v ?: 0.0, currency)
                        onDismiss()
                    },
                )
            }
        }
    }

    if (showCurrencyPicker) {
        CurrencyPickerModal(
            selectedCode = currency,
            baseCurrency = state.baseCurrency,
            cards = state.cards,
            fxRatesToIdr = state.fxRatesToIdr,
            onSelect = { currency = it },
            onDismiss = { showCurrencyPicker = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FinanceSettingsSheet(
    manager: FinanceManager,
    state: FinancePersistedState,
    refreshing: Boolean,
    onRefreshPrices: () -> Unit,
    onEditBudget: () -> Unit,
    onExportCsv: () -> Unit,
    onSyncObsidian: () -> Unit,
    onDismiss: () -> Unit,
    onImportBackup: () -> Unit = {},
    onExportJson: () -> Unit = {},
) {
    val c = MikaTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showCurrencyPicker by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.surface,
        shape = MikaShapes.SheetTop,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                CircleSheetIconButton(MikaIcons.Close, onClick = onDismiss)
                Text(stringResource(R.string.finance_settings_sheet_title), style = MikaType.Title, color = c.ink)
                Spacer(Modifier.size(36.dp))
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(c.fill),
            ) {
                ListRow(
                    icon = MikaIcons.Globe,
                    title = stringResource(R.string.finance_base_currency_title),
                    subtitle = CurrencyCatalog.spec(state.baseCurrency).let { "${it.code} • ${it.name}" },
                    first = true,
                    onClick = { showCurrencyPicker = true },
                )
                ListRow(
                    icon = MikaIcons.Spark,
                    title = stringResource(R.string.finance_edit_budget),
                    subtitle = CurrencyCatalog.format(state.monthlyBudget, "IDR"),
                    onClick = { onDismiss(); onEditBudget() },
                )
                ListRow(
                    icon = MikaIcons.EyeOff,
                    title = stringResource(R.string.finance_hide_balances_title),
                    trailing = {
                        MikaSwitch(checked = state.hideBalances, onCheckedChange = manager.store::setHideBalances)
                    },
                )
                ListRow(
                    icon = MikaIcons.Bell,
                    title = stringResource(R.string.finance_bank_notif_title),
                    subtitle = stringResource(R.string.finance_bank_notif_sub),
                    tone = TileTone.Accent,
                    trailing = {
                        MikaSwitch(checked = state.bankNotifCaptureEnabled, onCheckedChange = manager.store::setBankNotifCapture)
                    },
                )
                ListRow(
                    icon = MikaIcons.Refresh,
                    title = stringResource(R.string.finance_refresh_prices),
                    subtitle = if (refreshing) stringResource(R.string.tk_loading) else null,
                    onClick = onRefreshPrices,
                )
                ListRow(
                    icon = MikaIcons.Upload,
                    title = "Import Backup (Worthful / JSON / CSV)",
                    subtitle = "Restore cards, transactions, assets, bills & budgets",
                    onClick = { onDismiss(); onImportBackup() },
                )
                ListRow(
                    icon = MikaIcons.Share,
                    title = "Export Full JSON Backup",
                    onClick = { onExportJson(); onDismiss() },
                )
                ListRow(
                    icon = MikaIcons.Share,
                    title = stringResource(R.string.finance_export_csv),
                    onClick = { onExportCsv(); onDismiss() },
                )
                ListRow(
                    icon = MikaIcons.Book,
                    title = stringResource(R.string.finance_sync_obsidian),
                    onClick = { onSyncObsidian(); onDismiss() },
                )
            }
            Spacer(Modifier.height(10.dp))
        }
    }

    if (showCurrencyPicker) {
        CurrencyPickerModal(
            selectedCode = state.baseCurrency,
            baseCurrency = state.baseCurrency,
            cards = state.cards,
            fxRatesToIdr = state.fxRatesToIdr,
            onSelect = manager.store::setBaseCurrency,
            onDismiss = { showCurrencyPicker = false },
        )
    }
}
