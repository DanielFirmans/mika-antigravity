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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

/**
 * Screenshot-faithful Asset / Update Value / Edit Sheet:
 * Top `Manual value | Market price` toggle (both UNLOCKED), Currency Picker pill,
 * Asset name & category chips (`Portofolio`, `Cash`, `Crypto`, ... + `+ Add new category`),
 * `+ Notes`, & Calculator Numpad.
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
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var marketMode by remember { mutableStateOf(!initialManualMode && existing?.lots?.isNotEmpty() == true) }
    var nameText by remember { mutableStateOf(existing?.name.orEmpty()) }
    var symbolText by remember { mutableStateOf(existing?.symbol ?: "BTC") }
    var kind by remember { mutableStateOf(existing?.kind ?: AssetKind.Crypto) }
    var categoryGroup by remember { mutableStateOf(existing?.categoryGroup ?: "Portofolio") }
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

    var activeNumField by remember { mutableIntStateOf(if (marketMode) 1 else 0) }
    var showCurrencyPicker by remember { mutableStateOf(false) }

    fun saveAsset() {
        if (!marketMode) {
            val v = FinanceCalculator.evaluateExpression(manualValueExpr) ?: 0.0
            if (v < 0.0) return
            val finalName = nameText.trim().ifEmpty { symbolText.trim() }.ifEmpty { "Portofolio" }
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
            val q = FinanceCalculator.parseSmartNumber(qtyExpr, currencyCode, allowSmallDecimals = true)
                ?: FinanceCalculator.evaluateExpression(qtyExpr) ?: 0.0
            val p = FinanceCalculator.evaluateExpression(buyPriceExpr)
                ?: FinanceCalculator.parseSmartNumber(buyPriceExpr, currencyCode, allowSmallDecimals = false) ?: 0.0
            if (q <= 0.0 || symbolText.isBlank()) return
            if (existing != null) {
                manager.updateAssetDetails(
                    assetId = existing.id,
                    name = nameText.trim().ifEmpty { symbolText.trim() },
                    symbol = symbolText,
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
                    symbol = symbolText,
                    name = nameText.trim().takeIf { it.isNotEmpty() },
                    kind = kind,
                    side = LotSide.Buy,
                    quantity = q,
                    pricePerUnit = p,
                    currencyCode = currencyCode,
                    note = notesText,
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
                ) {
                    ModeSwitchPill(
                        label = stringResource(R.string.finance_asset_manual_value),
                        selected = !marketMode,
                        onClick = { marketMode = false; activeNumField = 0 },
                    )
                    ModeSwitchPill(
                        label = stringResource(R.string.finance_asset_market_price),
                        selected = marketMode,
                        onClick = { marketMode = true; activeNumField = 1 },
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
                    Text(
                        text = FinanceCalculator.formatDisplay(manualValueExpr),
                        style = MikaType.Display.copy(fontSize = 36.sp, fontWeight = FontWeight.Bold),
                        color = if (manualValueExpr.isEmpty()) c.ink3 else c.ink,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                focusManager.clearFocus()
                                keyboard?.hide()
                                activeNumField = 0
                            }
                            .padding(vertical = 4.dp),
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("BTC", "ETH", "SOL", "BNB", "XAUT", "BBCA.JK").forEach { sym ->
                            OptionalChip(sym, symbolText.equals(sym, ignoreCase = true)) {
                                symbolText = sym
                                kind = if (sym == "XAUT") AssetKind.Gold else if (sym.endsWith(".JK")) AssetKind.Stock else AssetKind.Crypto
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f).clickable { activeNumField = -1 }) {
                            FinanceInputField(value = symbolText, onValueChange = { symbolText = it; activeNumField = -1 }, hint = "BTC")
                        }
                        Box(Modifier.weight(1f).clickable { activeNumField = -1 }) {
                            FinanceInputField(value = nameText, onValueChange = { nameText = it; activeNumField = -1 }, hint = stringResource(R.string.finance_asset_name_hint))
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(MikaShapes.Chip)
                                .background(if (activeNumField == 1) c.accentSoft else c.fill)
                                .border(1.dp, if (activeNumField == 1) c.accent else c.hair, MikaShapes.Chip)
                                .clickable {
                                    focusManager.clearFocus(); keyboard?.hide()
                                    activeNumField = 1
                                }
                                .padding(10.dp),
                        ) {
                            Text(stringResource(R.string.finance_asset_qty_hint), style = MikaType.Micro, color = c.ink3)
                            Text(qtyExpr.ifEmpty { "0.0002" }, style = MikaType.BodyStrong, color = c.ink)
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(MikaShapes.Chip)
                                .background(if (activeNumField == 2) c.accentSoft else c.fill)
                                .border(1.dp, if (activeNumField == 2) c.accent else c.hair, MikaShapes.Chip)
                                .clickable {
                                    focusManager.clearFocus(); keyboard?.hide()
                                    activeNumField = 2
                                }
                                .padding(10.dp),
                        ) {
                            Text(stringResource(R.string.finance_asset_price_hint), style = MikaType.Micro, color = c.ink3)
                            Text(FinanceCalculator.formatDisplay(buyPriceExpr), style = MikaType.BodyStrong, color = c.ink)
                        }
                    }
                }

                Text(
                    text = "$currencyCode ⌄",
                    style = MikaType.Caption,
                    color = c.ink,
                    modifier = Modifier
                        .clip(MikaShapes.Pill)
                        .background(c.fill)
                        .border(0.8.dp, c.hair, MikaShapes.Pill)
                        .clickable { showCurrencyPicker = true }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                )

                if (!marketMode) {
                    Box(Modifier.fillMaxWidth(0.7f).clickable { activeNumField = -1 }) {
                        FinanceInputField(
                            value = nameText,
                            onValueChange = { nameText = it; activeNumField = -1 },
                            hint = stringResource(R.string.finance_asset_name_hint),
                        )
                    }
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
                                .clickable { categoryGroup = cat }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                    DashedPillButton("+ ${stringResource(R.string.finance_add_category)}") {
                        addingCategory = !addingCategory
                    }
                }

                if (addingCategory) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        FinanceInputField(
                            value = newCategoryText,
                            onValueChange = { newCategoryText = it; activeNumField = -1 },
                            hint = stringResource(R.string.finance_new_category_hint),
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
                        onValueChange = { notesText = it; activeNumField = -1 },
                        hint = "Optional note",
                    )
                }
            }

            if (activeNumField >= 0) {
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
            Text(
                text = "Rp ${FinanceCalculator.formatDisplay(expr)}",
                style = MikaType.Display.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold),
                color = c.ink,
                modifier = Modifier.padding(vertical = 8.dp),
            )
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
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf("Cash Wallet") }
    var expr by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf(state.baseCurrency) }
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
            Text(
                text = FinanceCalculator.formatDisplay(expr),
                style = MikaType.Display.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold),
                color = c.ink,
            )
            Text(
                text = "$currency ⌄",
                style = MikaType.Caption,
                color = c.ink,
                modifier = Modifier
                    .clip(MikaShapes.Pill)
                    .background(c.fill)
                    .clickable { showCurrencyPicker = true }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
            FinanceInputField(value = name, onValueChange = { name = it }, hint = "Cash / Pocket Name")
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
