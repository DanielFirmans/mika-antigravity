package com.wangzan101.mika.finance.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.R
import com.wangzan101.mika.finance.CurrencyCatalog
import com.wangzan101.mika.finance.CurrencySpec
import com.wangzan101.mika.finance.FinanceCalculator
import com.wangzan101.mika.finance.FinanceCategoryDef
import com.wangzan101.mika.finance.FinanceManager
import com.wangzan101.mika.finance.FinancePersistedState
import com.wangzan101.mika.finance.FinanceTransaction
import com.wangzan101.mika.finance.RepeatFrequency
import com.wangzan101.mika.finance.TxSource
import com.wangzan101.mika.finance.TxType
import com.wangzan101.mika.finance.WalletCard
import com.wangzan101.mika.ui.components.MikaDropdownDivider
import com.wangzan101.mika.ui.components.MikaDropdownItem
import com.wangzan101.mika.ui.components.MikaDropdownMenu
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.mikaPressClickable
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Screenshot-faithful Currency Picker Sheet:
 * Search bar, `Your currencies` (`Main` badge + card currencies),
 * `Suggested` (major currencies with live rate hint), & `All Currencies`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CurrencyPickerModal(
    selectedCode: String,
    baseCurrency: String,
    cards: List<WalletCard>,
    fxRatesToIdr: Map<String, Double>,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    var query by remember { mutableStateOf("") }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val yourCodes = remember(baseCurrency, cards) {
        (listOf(baseCurrency) + cards.map { it.currencyCode } + cards.flatMap { it.additionalCurrencies }).distinct()
    }
    val suggestedCodes = listOf("USD", "SGD", "MYR", "EUR", "GBP", "JPY", "CNY", "AUD")

    val matches: (CurrencySpec) -> Boolean = { sp ->
        val q = query.trim().lowercase(Locale.ROOT)
        q.isEmpty() || sp.code.lowercase(Locale.ROOT).contains(q) || sp.name.lowercase(Locale.ROOT).contains(q)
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleSheetIconButton(MikaIcons.Close, onClick = onDismiss)
                Text(stringResource(R.string.finance_currency_picker_title), style = MikaType.Title, color = c.ink)
                Spacer(Modifier.size(36.dp))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MikaShapes.Pill)
                    .background(c.fill)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(MikaIcons.Search, contentDescription = null, tint = c.ink3, modifier = Modifier.size(16.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(stringResource(R.string.finance_search_currency_hint), style = MikaType.Body, color = c.ink3)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = MikaType.Body.copy(color = c.ink),
                        cursorBrush = SolidColor(c.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val yourSpecs = yourCodes.map { CurrencyCatalog.spec(it) }.distinctBy { it.code }.filter(matches)
                if (yourSpecs.isNotEmpty()) {
                    Text(stringResource(R.string.finance_currency_yours), style = MikaType.Label, color = c.ink3)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(c.fill),
                    ) {
                        yourSpecs.forEachIndexed { idx, sp ->
                            if (idx > 0) SheetHairline()
                            CurrencyPickerRow(
                                spec = sp,
                                selected = sp.code == selectedCode,
                                subtitle = null,
                                badge = if (sp.code == baseCurrency) "Main" else null,
                                onClick = { onSelect(sp.code); onDismiss() },
                            )
                        }
                    }
                }

                val suggSpecs = suggestedCodes
                    .filter { it !in yourCodes }
                    .map { CurrencyCatalog.spec(it) }
                    .filter(matches)
                if (suggSpecs.isNotEmpty()) {
                    Text(stringResource(R.string.finance_currency_suggested), style = MikaType.Label, color = c.ink3)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(c.fill),
                    ) {
                        suggSpecs.forEachIndexed { idx, sp ->
                            if (idx > 0) SheetHairline()
                            val unitRate = CurrencyCatalog.convert(1.0, sp.code, baseCurrency, fxRatesToIdr)
                            val rateHint = "${sp.symbol.trim()}1 = ${CurrencyCatalog.format(unitRate, baseCurrency)}"
                            CurrencyPickerRow(
                                spec = sp,
                                selected = sp.code == selectedCode,
                                subtitle = rateHint,
                                badge = null,
                                onClick = { onSelect(sp.code); onDismiss() },
                            )
                        }
                    }
                }

                val remainingSpecs = CurrencyCatalog.ALL.filter { sp ->
                    sp.code !in yourCodes && sp.code !in suggestedCodes && matches(sp)
                }
                if (remainingSpecs.isNotEmpty()) {
                    Text(stringResource(R.string.finance_currency_all), style = MikaType.Label, color = c.ink3)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(c.fill),
                    ) {
                        remainingSpecs.forEachIndexed { idx, sp ->
                            if (idx > 0) SheetHairline()
                            val unitRate = CurrencyCatalog.convert(1.0, sp.code, baseCurrency, fxRatesToIdr)
                            val rateHint = "${sp.symbol.trim()}1 = ${CurrencyCatalog.format(unitRate, baseCurrency)}"
                            CurrencyPickerRow(
                                spec = sp,
                                selected = sp.code == selectedCode,
                                subtitle = rateHint,
                                badge = null,
                                onClick = { onSelect(sp.code); onDismiss() },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun CurrencyPickerRow(
    spec: CurrencySpec,
    selected: Boolean,
    subtitle: String?,
    badge: String?,
    onClick: () -> Unit,
) {
    val c = MikaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(if (selected) c.accentSoft else c.surface),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = spec.symbol.trim().take(3),
                style = MikaType.Micro.copy(fontWeight = FontWeight.Bold),
                color = if (selected) c.accent else c.ink,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(spec.code, style = MikaType.BodyStrong, color = c.ink)
            Text(
                text = subtitle?.let { "${spec.name} · $it" } ?: spec.name,
                style = MikaType.Micro,
                color = c.ink3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (badge != null) {
            Text(
                text = badge,
                style = MikaType.Micro,
                color = c.ink2,
                modifier = Modifier
                    .clip(MikaShapes.Pill)
                    .background(c.surface)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        if (selected) {
            Icon(MikaIcons.Check, contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun TransactionEditorSheet(
    manager: FinanceManager,
    state: FinancePersistedState,
    initialCardId: String?,
    existing: FinanceTransaction? = null,
    prefillMerchant: String? = null,
    prefillAmount: Double? = null,
    fromReceiptOcr: Boolean = false,
    onSwitchToTransfer: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var txType by remember { mutableStateOf(existing?.type ?: TxType.Charge) }
    var amountExpr by remember {
        mutableStateOf(
            when {
                existing != null -> FinanceCalculator.doubleToInputString(existing.amount)
                prefillAmount != null && prefillAmount > 0.0 -> FinanceCalculator.doubleToInputString(prefillAmount)
                else -> ""
            },
        )
    }
    var merchantText by remember { mutableStateOf(existing?.merchantOrNote ?: prefillMerchant.orEmpty()) }
    var selectedCardId by remember {
        mutableStateOf(existing?.cardId ?: initialCardId ?: state.cards.firstOrNull()?.id.orEmpty())
    }
    var currencyCode by remember {
        mutableStateOf(
            existing?.currencyCode
                ?: state.cards.firstOrNull { it.id == selectedCardId }?.currencyCode
                ?: state.baseCurrency,
        )
    }
    var timestampMs by remember { mutableLongStateOf(existing?.timestampMs ?: System.currentTimeMillis()) }
    var category by remember { mutableStateOf(existing?.category ?: state.categories.firstOrNull().orEmpty()) }
    var isOnline by remember { mutableStateOf(existing?.isOnline ?: false) }
    var repeat by remember { mutableStateOf(existing?.repeat ?: RepeatFrequency.None) }
    var pending by remember { mutableStateOf(existing?.pending ?: false) }
    var tagsText by remember { mutableStateOf(existing?.tags?.joinToString(", ").orEmpty()) }
    var showTagsInput by remember { mutableStateOf(existing?.tags?.isNotEmpty() == true) }
    var adminFeeExpr by remember {
        mutableStateOf(existing?.adminFee?.takeIf { it > 0.0 }?.let { FinanceCalculator.doubleToInputString(it) }.orEmpty())
    }
    var showFeeInput by remember { mutableStateOf((existing?.adminFee ?: 0.0) > 0.0) }
    var reimbursed by remember { mutableStateOf(existing?.reimbursed ?: false) }
    var excludeReports by remember { mutableStateOf(existing?.excludeFromReports ?: false) }

    var editingTarget by remember { mutableIntStateOf(0) } // 0 = main amount, 1 = admin fee, -1 = soft keyboard note
    var showTypeMenu by remember { mutableStateOf(false) }
    var showCardDropdown by remember { mutableStateOf(false) }
    var showDateChips by remember { mutableStateOf(false) }
    var showRepeatMenu by remember { mutableStateOf(false) }
    var showCurrencySheet by remember { mutableStateOf(false) }
    var showCategoryEditor by remember { mutableStateOf(false) }
    var editingCategoryTarget by remember { mutableStateOf<FinanceCategoryDef?>(null) }

    val evaluatedAmount = FinanceCalculator.evaluateExpression(amountExpr) ?: 0.0
    val evaluatedFee = FinanceCalculator.evaluateExpression(adminFeeExpr) ?: 0.0
    val liveAmount = FinanceCalculator.formatLiveResult(amountExpr)
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val selectedCard = state.cards.firstOrNull { it.id == selectedCardId }
    val dateLabel = formatRelativeDay(timestampMs)

    fun saveAndClose() {
        val finalAmt = FinanceCalculator.evaluateExpression(amountExpr) ?: 0.0
        if (finalAmt <= 0.0 || selectedCardId.isEmpty()) return
        val feeVal = FinanceCalculator.evaluateExpression(adminFeeExpr) ?: 0.0
        val parsedTags = tagsText.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (existing != null) {
            manager.editTransaction(
                existing.id,
                existing.copy(
                    type = txType,
                    amount = finalAmt,
                    currencyCode = currencyCode,
                    cardId = selectedCardId,
                    merchantOrNote = merchantText,
                    category = category,
                    isOnline = isOnline,
                    repeat = repeat,
                    pending = pending,
                    tags = parsedTags,
                    adminFee = feeVal,
                    reimbursed = reimbursed,
                    excludeFromReports = excludeReports,
                    timestampMs = timestampMs,
                ),
            )
        } else {
            manager.logTransaction(
                type = txType,
                amount = finalAmt,
                currencyCode = currencyCode,
                cardId = selectedCardId,
                merchantOrNote = merchantText,
                category = category,
                isOnline = isOnline,
                repeat = repeat,
                pending = pending,
                tags = parsedTags,
                adminFee = feeVal,
                reimbursed = reimbursed,
                excludeFromReports = excludeReports,
                timestampMs = timestampMs,
                source = if (fromReceiptOcr) TxSource.ReceiptOcr else TxSource.Manual,
            )
        }
        onDismiss()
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

                Box {
                    Row(
                        modifier = Modifier
                            .mikaPressClickable(clipShape = MikaShapes.Pill) { showTypeMenu = true }
                            .clip(MikaShapes.Pill)
                            .background(c.fill)
                            .border(0.8.dp, c.hair, MikaShapes.Pill)
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = if (txType == TxType.Charge) MikaIcons.Up else MikaIcons.Down,
                            contentDescription = null,
                            tint = if (txType == TxType.Charge) c.bad else c.ok,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = if (txType == TxType.Charge) stringResource(R.string.finance_type_expense)
                            else stringResource(R.string.finance_type_payment),
                            style = MikaType.Label,
                            color = c.ink,
                        )
                        Icon(MikaIcons.ChevronDown, contentDescription = null, tint = c.ink3, modifier = Modifier.size(14.dp))
                    }
                    MikaDropdownMenu(expanded = showTypeMenu, onDismissRequest = { showTypeMenu = false }) {
                        MikaDropdownItem(
                            label = stringResource(R.string.finance_type_expense),
                            icon = MikaIcons.Up,
                            selected = txType == TxType.Charge,
                            onClick = { txType = TxType.Charge; showTypeMenu = false },
                        )
                        MikaDropdownItem(
                            label = stringResource(R.string.finance_type_payment),
                            icon = MikaIcons.Down,
                            selected = txType == TxType.Payment,
                            onClick = { txType = TxType.Payment; showTypeMenu = false },
                        )
                        if (existing == null && state.cards.size >= 2) {
                            MikaDropdownDivider()
                            MikaDropdownItem(
                                label = stringResource(R.string.finance_transfer_title),
                                icon = MikaIcons.SwapVert,
                                onClick = { showTypeMenu = false; onSwitchToTransfer() },
                            )
                        }
                    }
                }

                CircleSheetIconButton(
                    icon = MikaIcons.Check,
                    highlighted = evaluatedAmount > 0.0 && selectedCardId.isNotEmpty(),
                    onClick = { saveAndClose() },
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
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            focusManager.clearFocus(force = true)
                            keyboard?.hide()
                            editingTarget = 0
                        }
                        .padding(vertical = 4.dp),
                ) {
                    Text(
                        text = liveAmount.primary,
                        style = MikaType.Display.copy(fontSize = 38.sp, fontWeight = FontWeight.Bold),
                        color = if (amountExpr.isEmpty()) c.ink3 else c.ink,
                        textAlign = TextAlign.Center,
                    )
                    liveAmount.formulaHint?.let { hint ->
                        Text(hint, style = MikaType.Micro, color = c.ink3, textAlign = TextAlign.Center)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.8f)
                        .clip(MikaShapes.Pill)
                        .clickable { editingTarget = -1 }
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (merchantText.isEmpty()) {
                        Text(
                            text = stringResource(R.string.finance_merchant_hint),
                            style = MikaType.Body,
                            color = c.ink3,
                            textAlign = TextAlign.Center,
                        )
                    }
                    BasicTextField(
                        value = merchantText,
                        onValueChange = { merchantText = it; editingTarget = -1 },
                        singleLine = true,
                        textStyle = TextStyle(color = c.ink, fontSize = 15.sp, textAlign = TextAlign.Center),
                        cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            focusManager.clearFocus()
                            keyboard?.hide()
                            editingTarget = 0
                        }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { if (it.isFocused) editingTarget = -1 },
                    )
                }

                Box {
                    Row(
                        modifier = Modifier
                            .mikaPressClickable(clipShape = MikaShapes.Pill) { showCardDropdown = true }
                            .clip(MikaShapes.Pill)
                            .background(c.fill)
                            .border(0.8.dp, c.hair, MikaShapes.Pill)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        selectedCard?.let { WalletCardThumb(it) }
                        Text(selectedCard?.name ?: "Select Card", style = MikaType.Label, color = c.ink)
                        Icon(MikaIcons.ChevronDown, contentDescription = null, tint = c.ink3, modifier = Modifier.size(14.dp))
                    }

                    MikaDropdownMenu(
                        expanded = showCardDropdown,
                        onDismissRequest = { showCardDropdown = false },
                        minWidth = 240.dp,
                    ) {
                        Text(
                            "Wallet",
                            style = MikaType.Micro,
                            color = c.ink3,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                        MikaDropdownDivider()
                        state.cards.forEach { card ->
                            MikaDropdownItem(
                                label = card.name,
                                subtitle = CurrencyCatalog.formatClean(card.balance, card.currencyCode, state.baseCurrency),
                                icon = MikaIcons.CreditCard,
                                selected = card.id == selectedCardId,
                                onClick = {
                                    selectedCardId = card.id
                                    if (existing == null) currencyCode = card.currencyCode
                                    showCardDropdown = false
                                },
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier
                            .clip(MikaShapes.Pill)
                            .background(c.fill)
                            .border(0.8.dp, c.hair, MikaShapes.Pill)
                            .clickable { showDateChips = !showDateChips }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(MikaIcons.Calendar, contentDescription = null, tint = c.ink2, modifier = Modifier.size(14.dp))
                        Text(dateLabel, style = MikaType.Caption, color = c.ink)
                        Icon(MikaIcons.ChevronDown, contentDescription = null, tint = c.ink3, modifier = Modifier.size(13.dp))
                    }

                    val curSpec = CurrencyCatalog.spec(currencyCode)
                    Row(
                        modifier = Modifier
                            .mikaPressClickable(clipShape = MikaShapes.Pill) { showCurrencySheet = true }
                            .clip(MikaShapes.Pill)
                            .background(c.fill)
                            .border(0.8.dp, c.hair, MikaShapes.Pill)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text("${curSpec.symbol.trim()} ${curSpec.code}", style = MikaType.Caption, color = c.ink)
                        Icon(MikaIcons.ChevronDown, contentDescription = null, tint = c.ink3, modifier = Modifier.size(13.dp))
                    }
                }

                if (showDateChips) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0 to "Today", -1 to "Yesterday", -2 to "2d ago", -7 to "1w ago").forEach { (delta, lbl) ->
                            OptionalChip(lbl, false) {
                                val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, delta) }
                                timestampMs = cal.timeInMillis
                                showDateChips = false
                            }
                        }
                    }
                }

                @OptIn(ExperimentalFoundationApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    state.categories.forEach { cat ->
                        val on = category == cat
                        val vis = categoryVisual(cat)
                        val existingDef = state.categoryDefs.firstOrNull { it.name.equals(cat, ignoreCase = true) }
                        Row(
                            modifier = Modifier
                                .clip(MikaShapes.Pill)
                                .background(if (on) vis.container else c.fill)
                                .border(1.dp, if (on) vis.tint else c.hair, MikaShapes.Pill)
                                .combinedClickable(
                                    onClick = { category = cat },
                                    onLongClick = {
                                        editingCategoryTarget = existingDef ?: FinanceCategoryDef(cat, "Tag", 0xFF34C759L)
                                        showCategoryEditor = true
                                    },
                                )
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            CategoryMiniIcon(cat, tintOverride = vis.tint)
                            Text(
                                text = cat,
                                style = MikaType.Caption.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal),
                                color = if (on) c.ink else c.ink2,
                            )
                            if (on) {
                                Icon(
                                    MikaIcons.Edit,
                                    contentDescription = null,
                                    tint = c.ink3,
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clickable {
                                            editingCategoryTarget = existingDef ?: FinanceCategoryDef(cat, "Tag", 0xFF34C759L)
                                            showCategoryEditor = true
                                        },
                                )
                            }
                        }
                    }
                    DashedPillButton(stringResource(R.string.finance_add_category)) {
                        editingCategoryTarget = null
                        showCategoryEditor = true
                    }
                }

                if (showCategoryEditor) {
                    CategoryEditorDialog(
                        initial = editingCategoryTarget,
                        onSave = { def, oldName ->
                            manager.store.upsertCategoryDef(def, oldName)
                            category = def.name
                            showCategoryEditor = false
                        },
                        onDelete = editingCategoryTarget?.let { target ->
                            {
                                manager.store.deleteCategory(target.name)
                                if (category.equals(target.name, ignoreCase = true)) {
                                    category = manager.store.current().categories.firstOrNull { !it.equals(target.name, ignoreCase = true) }.orEmpty()
                                }
                                showCategoryEditor = false
                            }
                        },
                        onDismiss = { showCategoryEditor = false },
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.finance_online_chip),
                        style = MikaType.Caption,
                        color = if (isOnline) c.accent else c.ink2,
                        modifier = Modifier
                            .clip(MikaShapes.Pill)
                            .background(if (isOnline) c.accentSoft else c.fill)
                            .border(0.8.dp, if (isOnline) c.accent else c.hair, MikaShapes.Pill)
                            .clickable { isOnline = !isOnline }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                    Box {
                        Row(
                            modifier = Modifier
                                .mikaPressClickable(clipShape = MikaShapes.Pill) { showRepeatMenu = true }
                                .clip(MikaShapes.Pill)
                                .background(if (repeat != RepeatFrequency.None) c.accentSoft else c.fill)
                                .border(0.8.dp, if (repeat != RepeatFrequency.None) c.accent else c.hair, MikaShapes.Pill)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(MikaIcons.Repeat, contentDescription = null, tint = if (repeat != RepeatFrequency.None) c.accent else c.ink3, modifier = Modifier.size(13.dp))
                            Text(
                                text = if (repeat == RepeatFrequency.None) "Repeat" else repeat.name,
                                style = MikaType.Caption,
                                color = if (repeat != RepeatFrequency.None) c.accent else c.ink2,
                            )
                            Icon(MikaIcons.ChevronDown, contentDescription = null, tint = c.ink3, modifier = Modifier.size(13.dp))
                        }
                        MikaDropdownMenu(expanded = showRepeatMenu, onDismissRequest = { showRepeatMenu = false }) {
                            RepeatFrequency.entries.forEach { freq ->
                                MikaDropdownItem(
                                    label = if (freq == RepeatFrequency.None) stringResource(R.string.finance_repeat_none) else freq.name,
                                    icon = if (freq == RepeatFrequency.None) null else MikaIcons.Repeat,
                                    selected = repeat == freq,
                                    onClick = { repeat = freq; showRepeatMenu = false },
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.fill)
                        .border(0.8.dp, c.hair, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.finance_pending_title), style = MikaType.BodyStrong, color = c.ink)
                        Text(stringResource(R.string.finance_pending_sub), style = MikaType.Micro, color = c.ink3)
                    }
                    MikaSwitch(checked = pending, onCheckedChange = { pending = it })
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    DashedPillButton("+ Tags", active = showTagsInput || tagsText.isNotBlank()) { showTagsInput = !showTagsInput }
                    DashedPillButton(
                        label = if (evaluatedFee > 0.0) "Fee ${FinanceCalculator.formatDisplay(adminFeeExpr)}" else "+ Admin fee",
                        active = showFeeInput || evaluatedFee > 0.0,
                    ) {
                        focusManager.clearFocus()
                        keyboard?.hide()
                        showFeeInput = true
                        editingTarget = 1
                    }
                    DashedPillButton("+ Reimbursed", active = reimbursed) { reimbursed = !reimbursed }
                    DashedPillButton(stringResource(R.string.finance_exclude_report), active = excludeReports) { excludeReports = !excludeReports }
                }

                if (showTagsInput) {
                    FinanceInputField(
                        value = tagsText,
                        onValueChange = { tagsText = it },
                        hint = "tag1, tag2...",
                        onFocused = { editingTarget = -1 },
                    )
                }
                if (showFeeInput && editingTarget == 1) {
                    val liveFee = FinanceCalculator.formatLiveResult(adminFeeExpr)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MikaShapes.Chip)
                            .background(c.accentSoft)
                            .clickable {
                                focusManager.clearFocus(force = true)
                                keyboard?.hide()
                                editingTarget = 0
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Admin fee", style = MikaType.Caption, color = c.accent)
                        Text(liveFee.primary, style = MikaType.BodyStrong, color = c.ink)
                    }
                }
            }

            if (editingTarget >= 0 && !imeVisible) {
                FinanceCalcNumpad(
                    expression = if (editingTarget == 1) adminFeeExpr else amountExpr,
                    onExpressionChange = { next ->
                        if (editingTarget == 1) adminFeeExpr = next else amountExpr = next
                    },
                    onConfirm = {
                        if (editingTarget == 1) {
                            editingTarget = 0
                        } else {
                            saveAndClose()
                        }
                    },
                )
            }
        }
    }

    if (showCurrencySheet) {
        CurrencyPickerModal(
            selectedCode = currencyCode,
            baseCurrency = state.baseCurrency,
            cards = state.cards,
            fxRatesToIdr = state.fxRatesToIdr,
            onSelect = { currencyCode = it },
            onDismiss = { showCurrencySheet = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransferBalanceSheet(
    manager: FinanceManager,
    state: FinancePersistedState,
    initialFromId: String?,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showNumpad by remember { mutableStateOf(true) }
    var fromId by remember { mutableStateOf(initialFromId ?: state.cards.firstOrNull()?.id.orEmpty()) }
    var toId by remember {
        mutableStateOf(state.cards.firstOrNull { it.id != fromId }?.id ?: state.cards.firstOrNull()?.id.orEmpty())
    }
    var amountExpr by remember { mutableStateOf("") }
    var feeExpr by remember { mutableStateOf("") }
    var showFee by remember { mutableStateOf(false) }
    var editingFee by remember { mutableStateOf(false) }
    var showFromMenu by remember { mutableStateOf(false) }
    var showToMenu by remember { mutableStateOf(false) }
    val timestampMs = remember { System.currentTimeMillis() }

    val fromCard = state.cards.firstOrNull { it.id == fromId }
    val toCard = state.cards.firstOrNull { it.id == toId }
    val amt = FinanceCalculator.evaluateExpression(amountExpr) ?: 0.0
    val convertedTo = if (fromCard != null && toCard != null && amt > 0.0) {
        CurrencyCatalog.convert(amt, fromCard.currencyCode, toCard.currencyCode, state.fxRatesToIdr)
    } else 0.0

    fun submitTransfer() {
        if (amt > 0.0 && fromCard != null && toCard != null && fromCard.id != toCard.id) {
            manager.logTransaction(
                type = TxType.Transfer,
                amount = amt,
                currencyCode = fromCard.currencyCode,
                cardId = fromCard.id,
                toCardId = toCard.id,
                merchantOrNote = "Transfer to ${toCard.name}",
                category = "Transfer",
                adminFee = FinanceCalculator.evaluateExpression(feeExpr) ?: 0.0,
                timestampMs = timestampMs,
            )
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
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                CircleSheetIconButton(MikaIcons.Close, onClick = onDismiss)
                Text(stringResource(R.string.finance_transfer_title), style = MikaType.Title, color = c.ink)
                CircleSheetIconButton(
                    icon = MikaIcons.Check,
                    highlighted = amt > 0.0 && fromCard != null && toCard != null && fromCard.id != toCard.id,
                    onClick = { submitTransfer() },
                )
            }

            Box(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(c.fill)
                            .border(0.8.dp, c.hair, RoundedCornerShape(18.dp))
                            .clickable {
                                focusManager.clearFocus(force = true)
                                keyboard?.hide()
                                editingFee = false
                                showNumpad = true
                            }
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.finance_transfer_from), style = MikaType.Caption, color = c.ink3)
                            Box {
                                Row(
                                    modifier = Modifier
                                        .mikaPressClickable(clipShape = MikaShapes.Pill) { showFromMenu = true }
                                        .clip(MikaShapes.Pill)
                                        .background(c.surface)
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    fromCard?.let { WalletCardThumb(it) }
                                    Text(fromCard?.name ?: "Select", style = MikaType.Caption, color = c.ink, maxLines = 1)
                                    Icon(MikaIcons.ChevronDown, contentDescription = null, tint = c.ink3, modifier = Modifier.size(13.dp))
                                }
                                MikaDropdownMenu(expanded = showFromMenu, onDismissRequest = { showFromMenu = false }) {
                                    state.cards.forEach { card ->
                                        MikaDropdownItem(
                                            label = card.name,
                                            subtitle = CurrencyCatalog.formatClean(card.balance, card.currencyCode, state.baseCurrency),
                                            icon = MikaIcons.CreditCard,
                                            selected = card.id == fromId,
                                            onClick = {
                                                fromId = card.id
                                                if (toId == card.id) toId = state.cards.firstOrNull { it.id != card.id }?.id ?: card.id
                                                showFromMenu = false
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        val liveTransfer = FinanceCalculator.formatLiveResult(amountExpr)
                        Text(liveTransfer.primary, style = MikaType.Display.copy(fontSize = 30.sp, fontWeight = FontWeight.Bold), color = c.ink)
                        liveTransfer.formulaHint?.let { hint ->
                            Text(hint, style = MikaType.Micro, color = c.ink3)
                        }
                        fromCard?.let {
                            Text("Balance ${CurrencyCatalog.format(it.balance, it.currencyCode, includeSymbol = false)}", style = MikaType.Micro, color = c.ink3)
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(c.fill)
                            .border(0.8.dp, c.hair, RoundedCornerShape(18.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.finance_transfer_to), style = MikaType.Caption, color = c.ink3)
                            Box {
                                Row(
                                    modifier = Modifier
                                        .mikaPressClickable(clipShape = MikaShapes.Pill) { showToMenu = true }
                                        .clip(MikaShapes.Pill)
                                        .background(c.surface)
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    toCard?.let { WalletCardThumb(it) }
                                    Text(toCard?.name ?: "Select", style = MikaType.Caption, color = c.ink, maxLines = 1)
                                    Icon(MikaIcons.ChevronDown, contentDescription = null, tint = c.ink3, modifier = Modifier.size(13.dp))
                                }
                                MikaDropdownMenu(expanded = showToMenu, onDismissRequest = { showToMenu = false }) {
                                    state.cards.forEach { card ->
                                        MikaDropdownItem(
                                            label = card.name,
                                            subtitle = CurrencyCatalog.formatClean(card.balance, card.currencyCode, state.baseCurrency),
                                            icon = MikaIcons.CreditCard,
                                            selected = card.id == toId,
                                            onClick = { toId = card.id; showToMenu = false },
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            text = if (convertedTo > 0.0 && toCard != null) CurrencyCatalog.format(convertedTo, toCard.currencyCode, includeSymbol = false) else "0",
                            style = MikaType.Display.copy(fontSize = 30.sp, fontWeight = FontWeight.Bold),
                            color = c.ink2,
                        )
                        toCard?.let {
                            Text("Balance ${CurrencyCatalog.format(it.balance, it.currencyCode, includeSymbol = false)}", style = MikaType.Micro, color = c.ink3)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(c.surface)
                        .border(1.dp, c.hair, CircleShape)
                        .clickable {
                            val old = fromId
                            fromId = toId
                            toId = old
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(MikaIcons.SwapVert, contentDescription = null, tint = c.ink, modifier = Modifier.size(18.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .clip(MikaShapes.Pill)
                        .background(c.fill)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(MikaIcons.Calendar, contentDescription = null, tint = c.ink2, modifier = Modifier.size(14.dp))
                    Text("${formatRelativeDay(timestampMs)} ⌄", style = MikaType.Caption, color = c.ink)
                }
                DashedPillButton(
                    label = if (showFee && feeExpr.isNotEmpty()) "Fee ${FinanceCalculator.formatLiveResult(feeExpr).primary}" else "+ Admin fee",
                    active = editingFee || feeExpr.isNotEmpty(),
                ) {
                    focusManager.clearFocus(force = true)
                    keyboard?.hide()
                    showFee = true
                    editingFee = !editingFee
                    showNumpad = true
                }
            }

            Text(
                text = stringResource(R.string.finance_transfer_note_info),
                style = MikaType.Micro,
                color = c.ink3,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )

            if (showNumpad && !imeVisible) {
                FinanceCalcNumpad(
                    expression = if (editingFee) feeExpr else amountExpr,
                    onExpressionChange = { v -> if (editingFee) feeExpr = v else amountExpr = v },
                    onConfirm = {
                        if (editingFee) editingFee = false else submitTransfer()
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransactionDetailSheet(
    tx: FinanceTransaction,
    card: WalletCard?,
    onEdit: () -> Unit,
    onMarkBilled: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val df = remember { SimpleDateFormat("MMM d, yyyy · hh:mm a", Locale.ENGLISH) }
    val isIncome = tx.type == TxType.Payment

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
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                CircleSheetIconButton(MikaIcons.Close, onClick = onDismiss)
                Text(stringResource(R.string.finance_tx_detail_title), style = MikaType.Title, color = c.ink)
                Text(
                    text = stringResource(R.string.edit),
                    style = MikaType.Label,
                    color = c.ink,
                    modifier = Modifier
                        .clip(MikaShapes.Pill)
                        .background(c.fill)
                        .clickable(onClick = onEdit)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = tx.category,
                    style = MikaType.Label,
                    color = c.ok,
                    modifier = Modifier
                        .clip(MikaShapes.Pill)
                        .background(c.okSoft)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                )
                Text(
                    text = tx.merchantOrNote.ifEmpty { tx.category },
                    style = MikaType.Title,
                    color = c.ink,
                )
                Text(
                    text = CurrencyCatalog.format(
                        amount = if (isIncome) tx.amount else -tx.amount,
                        code = tx.currencyCode,
                        includeSymbol = true,
                        signed = true,
                    ),
                    style = MikaType.Display.copy(fontSize = 36.sp, fontWeight = FontWeight.Bold),
                    color = if (isIncome) c.ok else c.ink,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(c.fill)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.finance_paid_with), style = MikaType.Caption, color = c.ink3)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        card?.let { WalletCardThumb(it) }
                        Text(card?.name ?: tx.cardId, style = MikaType.BodyStrong, color = c.ink)
                    }
                }
                SheetHairline()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.finance_added_at), style = MikaType.Caption, color = c.ink3)
                    Text(df.format(Date(tx.timestampMs)), style = MikaType.Caption, color = c.ink2)
                }
                if (tx.adminFee > 0.0) {
                    SheetHairline()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Admin fee", style = MikaType.Caption, color = c.ink3)
                        Text(CurrencyCatalog.format(tx.adminFee, tx.currencyCode), style = MikaType.Caption, color = c.ink)
                    }
                }
                if (tx.tags.isNotEmpty()) {
                    SheetHairline()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Tags", style = MikaType.Caption, color = c.ink3)
                        Text(tx.tags.joinToString(", "), style = MikaType.Caption, color = c.accent)
                    }
                }
            }

            if (tx.pending) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(MikaShapes.Pill)
                        .background(c.okSoft)
                        .clickable(onClick = onMarkBilled),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.finance_mark_billed), style = MikaType.BodyStrong, color = c.ok)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(MikaShapes.Pill)
                    .background(c.badSoft)
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.finance_delete_tx), style = MikaType.BodyStrong, color = c.bad)
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun CircleSheetIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    val c = MikaTheme.colors
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(if (highlighted) c.accent else c.fill)
            .border(0.8.dp, if (highlighted) c.accent else c.hair, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (highlighted) c.onAccent else c.ink, modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun DashedPillButton(
    label: String,
    active: Boolean = false,
    trailingIcon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val c = MikaTheme.colors
    Row(
        modifier = Modifier
            .mikaPressClickable(clipShape = MikaShapes.Pill, onClick = onClick)
            .clip(MikaShapes.Pill)
            .background(if (active) c.accentSoft else Color.Transparent)
            .border(1.dp, if (active) c.accent else c.hair, MikaShapes.Pill)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = MikaType.Caption,
            color = if (active) c.accent else c.ink2,
        )
        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = if (active) c.accent else c.ink3,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

@Composable
internal fun SheetHairline() {
    Box(modifier = Modifier.fillMaxWidth().height(0.6.dp).background(MikaTheme.colors.hair))
}

/** Category Studio modal dialog: create/rename category, choose from 20 vector icons + 10 colors, or delete. */
@Composable
internal fun CategoryEditorDialog(
    initial: FinanceCategoryDef?,
    onSave: (FinanceCategoryDef, previousName: String?) -> Unit,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var iconKey by remember(initial) { mutableStateOf(initial?.iconKey ?: "Tag") }
    var colorHex by remember(initial) { mutableLongStateOf(initial?.colorHex ?: CATEGORY_COLOR_OPTIONS.first()) }
    val selectedColor = Color((colorHex and 0xFFFFFFFFL).toInt())

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            shape = RoundedCornerShape(24.dp),
            color = c.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, c.hair),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircleSheetIconButton(MikaIcons.Close, onClick = onDismiss)
                    Text(
                        text = if (initial == null) "New Category" else "Edit Category",
                        style = MikaType.Title,
                        color = c.ink,
                    )
                    CircleSheetIconButton(
                        icon = MikaIcons.Check,
                        highlighted = name.trim().isNotEmpty(),
                        onClick = {
                            val clean = name.trim()
                            if (clean.isNotEmpty()) {
                                onSave(FinanceCategoryDef(name = clean, iconKey = iconKey, colorHex = colorHex), initial?.name)
                            }
                        },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(selectedColor.copy(alpha = 0.18f))
                            .border(1.dp, selectedColor.copy(alpha = 0.5f), RoundedCornerShape(13.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = categoryIconForKey(iconKey),
                            contentDescription = null,
                            tint = selectedColor,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    FinanceInputField(
                        value = name,
                        onValueChange = { name = it },
                        hint = stringResource(R.string.finance_new_category_hint),
                        modifier = Modifier.weight(1f),
                    )
                }

                Text("Color", style = MikaType.Caption, color = c.ink3)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    CATEGORY_COLOR_OPTIONS.forEach { hex ->
                        val col = Color((hex and 0xFFFFFFFFL).toInt())
                        val chosen = colorHex == hex
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .mikaPressClickable(clipShape = CircleShape) { colorHex = hex }
                                .clip(CircleShape)
                                .background(col)
                                .border(
                                    width = if (chosen) 2.2.dp else 0.8.dp,
                                    color = if (chosen) c.ink else Color.Transparent,
                                    shape = CircleShape,
                                ),
                        )
                    }
                }

                Text("Icon", style = MikaType.Caption, color = c.ink3)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(CATEGORY_ICON_OPTIONS, key = { it.first }) { (key, vec) ->
                        val chosen = iconKey == key
                        Box(
                            modifier = Modifier
                                .height(42.dp)
                                .mikaPressClickable(clipShape = RoundedCornerShape(12.dp)) { iconKey = key }
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (chosen) selectedColor.copy(alpha = 0.2f) else c.fill)
                                .border(
                                    width = if (chosen) 1.2.dp else 0.8.dp,
                                    color = if (chosen) selectedColor else c.hair,
                                    shape = RoundedCornerShape(12.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(vec, contentDescription = key, tint = if (chosen) selectedColor else c.ink2, modifier = Modifier.size(19.dp))
                        }
                    }
                }

                if (onDelete != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .mikaPressClickable(clipShape = MikaShapes.Pill, onClick = onDelete)
                            .clip(MikaShapes.Pill)
                            .background(c.badSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(stringResource(R.string.delete), style = MikaType.BodyStrong, color = c.bad)
                    }
                }
            }
        }
    }
}

internal fun formatRelativeDay(timestampMs: Long): String {
    val cal = Calendar.getInstance().apply { timeInMillis = timestampMs }
    val now = Calendar.getInstance()
    return if (cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
        cal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
    ) "Today"
    else SimpleDateFormat("MMM d", Locale.ENGLISH).format(Date(timestampMs))
}
