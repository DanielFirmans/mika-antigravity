package com.wangzan101.mika.finance.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wangzan101.mika.R
import com.wangzan101.mika.finance.AssetKind
import com.wangzan101.mika.finance.CardKind
import com.wangzan101.mika.finance.CardSkinPreset
import com.wangzan101.mika.finance.CurrencyCatalog
import com.wangzan101.mika.finance.FinanceCalculator
import com.wangzan101.mika.finance.FinanceManager
import com.wangzan101.mika.finance.LotSide
import com.wangzan101.mika.finance.RepeatFrequency
import com.wangzan101.mika.finance.TxSource
import com.wangzan101.mika.finance.TxType
import com.wangzan101.mika.finance.WalletCard
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaDropdownDivider
import com.wangzan101.mika.ui.components.MikaDropdownItem
import com.wangzan101.mika.ui.components.MikaDropdownMenu
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.SegmentedControl
import com.wangzan101.mika.ui.components.mikaPressClickable
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TransactionEditorDialog(
    manager: FinanceManager,
    cards: List<WalletCard>,
    categories: List<String>,
    initialCardId: String?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val c = MikaTheme.colors

    var txType by remember { mutableStateOf(TxType.Charge) }
    var amountText by remember { mutableStateOf("") }
    var merchantText by remember { mutableStateOf("") }
    var selectedCardId by remember { mutableStateOf(initialCardId ?: cards.firstOrNull()?.id.orEmpty()) }
    var currencyCode by remember {
        mutableStateOf(cards.firstOrNull { it.id == selectedCardId }?.currencyCode ?: "IDR")
    }
    var category by remember { mutableStateOf(categories.firstOrNull().orEmpty()) }
    var isOnline by remember { mutableStateOf(false) }
    var repeat by remember { mutableStateOf(RepeatFrequency.None) }
    var pending by remember { mutableStateOf(false) }
    var showTags by remember { mutableStateOf(false) }
    var tagsText by remember { mutableStateOf("") }
    var showAdminFee by remember { mutableStateOf(false) }
    var adminFeeText by remember { mutableStateOf("") }
    var reimbursed by remember { mutableStateOf(false) }
    var excludeReports by remember { mutableStateOf(false) }
    var addingCategory by remember { mutableStateOf(false) }
    var newCategoryText by remember { mutableStateOf("") }
    var receiptLoading by remember { mutableStateOf(false) }

    val receiptPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            receiptLoading = true
            scope.launch {
                val (merchant, amt) = manager.scanReceiptFromUri(context, uri)
                if (merchant.isNotBlank() && merchantText.isBlank()) merchantText = merchant
                if (amt != null && amt > 0.0) amountText = amt.toLong().toString()
                receiptLoading = false
            }
        }
    }

    FinanceModalDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.finance_add_tx_title), style = MikaType.Title, color = c.ink)
                MikaButton(
                    text = if (receiptLoading) "..." else stringResource(R.string.finance_scan_receipt),
                    onClick = { receiptPicker.launch("image/*") },
                    kind = ButtonKind.Tonal,
                    size = ButtonSize.Small,
                )
            }

            SegmentedControl(
                options = listOf(stringResource(R.string.finance_type_charge), stringResource(R.string.finance_type_payment)),
                selected = if (txType == TxType.Charge) 0 else 1,
                onSelect = { idx -> txType = if (idx == 0) TxType.Charge else TxType.Payment },
            )

            FinanceInputField(
                value = amountText,
                onValueChange = { amountText = it },
                hint = stringResource(R.string.finance_amount_hint),
                numeric = true,
            )
            FinanceInputField(
                value = merchantText,
                onValueChange = { merchantText = it },
                hint = stringResource(R.string.finance_merchant_hint),
            )

            // Card picker strip with card thumbnails
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                cards.forEach { card ->
                    val on = card.id == selectedCardId
                    Row(
                        modifier = Modifier
                            .clip(MikaShapes.Chip)
                            .background(if (on) c.accentSoft else c.fill)
                            .border(1.dp, if (on) c.accent else c.hair, MikaShapes.Chip)
                            .clickable {
                                selectedCardId = card.id
                                currencyCode = card.currencyCode
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        WalletCardThumb(card)
                        Text(card.name, style = MikaType.Caption, color = if (on) c.accent else c.ink, maxLines = 1)
                    }
                }
            }

            // Currency chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CurrencyCatalog.ALL.take(12).forEach { curSpec ->
                    val on = curSpec.code == currencyCode
                    Text(
                        text = "${curSpec.symbol.trim()} ${curSpec.code}",
                        style = MikaType.Caption,
                        color = if (on) c.onAccent else c.ink2,
                        modifier = Modifier
                            .clip(MikaShapes.Pill)
                            .background(if (on) c.accent else c.fill)
                            .clickable { currencyCode = curSpec.code }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            // Online & Repeat
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.finance_online_chip),
                    style = MikaType.Caption,
                    color = if (isOnline) c.onAccent else c.ink2,
                    modifier = Modifier
                        .clip(MikaShapes.Pill)
                        .background(if (isOnline) c.accent else c.fill)
                        .clickable { isOnline = !isOnline }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
                val freqs = RepeatFrequency.entries
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    freqs.forEach { freq ->
                        val on = repeat == freq
                        Text(
                            text = if (freq == RepeatFrequency.None) stringResource(R.string.finance_repeat_none) else freq.name,
                            style = MikaType.Caption,
                            color = if (on) c.accent else c.ink2,
                            modifier = Modifier
                                .clip(MikaShapes.Pill)
                                .background(if (on) c.accentSoft else c.fill)
                                .clickable { repeat = freq }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            // Categories
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                categories.forEach { cat ->
                    val on = category == cat
                    Text(
                        text = cat,
                        style = MikaType.Caption,
                        color = if (on) c.onAccent else c.ink,
                        modifier = Modifier
                            .clip(MikaShapes.Pill)
                            .background(if (on) c.accent else c.fill)
                            .clickable { category = cat }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
                Text(
                    text = "+ " + stringResource(R.string.finance_add_category),
                    style = MikaType.Caption,
                    color = c.accent,
                    modifier = Modifier
                        .clip(MikaShapes.Pill)
                        .border(1.dp, c.hair, MikaShapes.Pill)
                        .clickable { addingCategory = !addingCategory }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }

            if (addingCategory) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FinanceInputField(
                        value = newCategoryText,
                        onValueChange = { newCategoryText = it },
                        hint = stringResource(R.string.finance_new_category_hint),
                        modifier = Modifier.weight(1f),
                    )
                    MikaButton(
                        text = "OK",
                        onClick = {
                            val clean = newCategoryText.trim()
                            if (clean.isNotEmpty()) {
                                manager.store.addCategory(clean)
                                category = clean
                                newCategoryText = ""
                                addingCategory = false
                            }
                        },
                        size = ButtonSize.Small,
                    )
                }
            }

            // Pending switch ("Not counted until billed")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MikaShapes.Chip)
                    .background(c.fill)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.finance_pending_title), style = MikaType.BodyStrong, color = c.ink)
                    Text(stringResource(R.string.finance_pending_sub), style = MikaType.Caption, color = c.ink3)
                }
                MikaSwitch(checked = pending, onCheckedChange = { pending = it })
            }

            // Optional pills (+ Tags, + Admin fee, + Reimbursed, + Exclude from monthly reports)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OptionalChip("+ Tags", showTags) { showTags = !showTags }
                OptionalChip("+ Admin fee", showAdminFee) { showAdminFee = !showAdminFee }
                OptionalChip("+ Reimbursed", reimbursed) { reimbursed = !reimbursed }
                OptionalChip(stringResource(R.string.finance_exclude_report), excludeReports) { excludeReports = !excludeReports }
            }

            if (showTags) {
                FinanceInputField(value = tagsText, onValueChange = { tagsText = it }, hint = "tag1, tag2...")
            }
            if (showAdminFee) {
                FinanceInputField(value = adminFeeText, onValueChange = { adminFeeText = it }, hint = "Admin fee (e.g. 2500)", numeric = true)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MikaButton(
                    text = stringResource(R.string.cancel),
                    onClick = onDismiss,
                    kind = ButtonKind.Tonal,
                    modifier = Modifier.weight(1f),
                )
                val amtVal = FinanceCalculator.parseSmartNumber(amountText, currencyCode) ?: 0.0
                MikaButton(
                    text = stringResource(R.string.finance_save),
                    onClick = {
                        if (amtVal > 0.0 && selectedCardId.isNotEmpty()) {
                            manager.logTransaction(
                                type = txType,
                                amount = amtVal,
                                currencyCode = currencyCode,
                                cardId = selectedCardId,
                                merchantOrNote = merchantText,
                                category = category,
                                isOnline = isOnline,
                                repeat = repeat,
                                pending = pending,
                                tags = tagsText.split(',').map { it.trim() }.filter { it.isNotEmpty() },
                                adminFee = FinanceCalculator.parseSmartNumber(adminFeeText, currencyCode) ?: 0.0,
                                reimbursed = reimbursed,
                                excludeFromReports = excludeReports,
                                source = if (receiptLoading) TxSource.ReceiptOcr else TxSource.Manual,
                            )
                            onDismiss()
                        }
                    },
                    enabled = amtVal > 0.0 && selectedCardId.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
internal fun TransferDialog(
    manager: FinanceManager,
    cards: List<WalletCard>,
    initialFromId: String?,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    var fromId by remember { mutableStateOf(initialFromId ?: cards.firstOrNull()?.id.orEmpty()) }
    var toId by remember {
        mutableStateOf(cards.firstOrNull { it.id != fromId }?.id ?: cards.firstOrNull()?.id.orEmpty())
    }
    var amountText by remember { mutableStateOf("") }
    var adminFeeText by remember { mutableStateOf("") }
    var showFee by remember { mutableStateOf(false) }

    val fromCard = cards.firstOrNull { it.id == fromId }
    val toCard = cards.firstOrNull { it.id == toId }

    FinanceModalDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.finance_transfer_title), style = MikaType.Title, color = c.ink)

            Text(stringResource(R.string.finance_transfer_from), style = MikaType.Label, color = c.ink2)
            CardChipStrip(cards, fromId) { picked ->
                fromId = picked
                if (toId == picked) toId = cards.firstOrNull { it.id != picked }?.id ?: picked
            }
            fromCard?.let {
                Text(
                    text = "Balance: ${CurrencyCatalog.format(it.balance, it.currencyCode)}",
                    style = MikaType.Caption,
                    color = c.ink3,
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                MikaButton(
                    text = "⇅ Swap",
                    onClick = {
                        val oldFrom = fromId
                        fromId = toId
                        toId = oldFrom
                    },
                    kind = ButtonKind.Tonal,
                    size = ButtonSize.Small,
                )
            }

            Text(stringResource(R.string.finance_transfer_to), style = MikaType.Label, color = c.ink2)
            CardChipStrip(cards, toId) { picked -> toId = picked }
            toCard?.let {
                Text(
                    text = "Balance: ${CurrencyCatalog.format(it.balance, it.currencyCode)}",
                    style = MikaType.Caption,
                    color = c.ink3,
                )
            }

            FinanceInputField(
                value = amountText,
                onValueChange = { amountText = it },
                hint = stringResource(R.string.finance_amount_hint),
                numeric = true,
            )

            OptionalChip("+ Admin fee", showFee) { showFee = !showFee }
            if (showFee) {
                FinanceInputField(value = adminFeeText, onValueChange = { adminFeeText = it }, hint = "Admin fee", numeric = true)
            }

            Text(stringResource(R.string.finance_transfer_note_info), style = MikaType.Caption, color = c.ink3)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MikaButton(text = stringResource(R.string.cancel), onClick = onDismiss, kind = ButtonKind.Tonal, modifier = Modifier.weight(1f))
                val amt = FinanceCalculator.parseSmartNumber(amountText, fromCard?.currencyCode ?: "IDR") ?: 0.0
                MikaButton(
                    text = stringResource(R.string.finance_transfer_confirm),
                    onClick = {
                        if (amt > 0.0 && fromCard != null && toCard != null && fromCard.id != toCard.id) {
                            manager.logTransaction(
                                type = TxType.Transfer,
                                amount = amt,
                                currencyCode = fromCard.currencyCode,
                                cardId = fromCard.id,
                                toCardId = toCard.id,
                                merchantOrNote = "Transfer to ${toCard.name}",
                                category = "Transfer",
                                adminFee = FinanceCalculator.parseSmartNumber(adminFeeText, fromCard.currencyCode) ?: 0.0,
                            )
                            onDismiss()
                        }
                    },
                    enabled = amt > 0.0 && fromCard != null && toCard != null && fromCard.id != toCard.id,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun CardEditorSheet(
    manager: FinanceManager,
    existing: WalletCard?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val c = MikaTheme.colors
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val persistedState by manager.store.state.collectAsState()
    val targetId = remember { existing?.id ?: "card_${UUID.randomUUID().toString().replace("-", "").take(8)}" }

    var bankText by remember { mutableStateOf(existing?.name.orEmpty()) }
    var productText by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(existing?.kind ?: CardKind.Credit) }
    var currency by remember { mutableStateOf(existing?.currencyCode ?: persistedState.baseCurrency) }
    var balanceExpr by remember {
        mutableStateOf(
            when {
                existing != null && existing.kind == CardKind.Credit ->
                    (existing.creditLimit ?: existing.balance).takeIf { it != 0.0 }?.let { FinanceCalculator.doubleToInputString(it) } ?: "0"
                existing != null -> FinanceCalculator.doubleToInputString(existing.balance)
                else -> "0"
            },
        )
    }
    var creditCurrBalExpr by remember {
        mutableStateOf(existing?.balance?.takeIf { existing.kind == CardKind.Credit && it != 0.0 }?.let { FinanceCalculator.doubleToInputString(it) } ?: "0")
    }
    var skinPreset by remember { mutableStateOf(existing?.skinPreset ?: CardSkinPreset.BcaSolitaire) }
    var customImagePath by remember { mutableStateOf(existing?.customImagePath) }
    var billingDay by remember { mutableIntStateOf(existing?.billingDay ?: 1) }
    var interestExpr by remember { mutableStateOf(existing?.interestRatePct?.let { FinanceCalculator.doubleToInputString(it) }.orEmpty()) }
    var feeExpr by remember { mutableStateOf(existing?.annualFee?.let { FinanceCalculator.doubleToInputString(it) }.orEmpty()) }
    var notesText by remember { mutableStateOf(existing?.notes.orEmpty()) }

    var showSkinDropdown by remember { mutableStateOf(false) }
    var showDesignGallery by remember { mutableStateOf(false) }
    var showCurrencyPicker by remember { mutableStateOf(false) }
    var showDueMenu by remember { mutableStateOf(false) }
    var showInterestRow by remember { mutableStateOf((existing?.interestRatePct ?: 0.0) > 0.0) }
    var showFeeRow by remember { mutableStateOf((existing?.annualFee ?: 0.0) > 0.0) }
    var showNotesRow by remember { mutableStateOf(existing?.notes?.isNotEmpty() == true) }
    var activeNumField by remember { mutableIntStateOf(-1) } // 0 = balance/limit, 1 = credit curr bal, 2 = interest %, 3 = annual fee

    val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            val savedPath = manager.importCardImage(context, uri, targetId)
            if (savedPath != null) {
                customImagePath = savedPath
                skinPreset = CardSkinPreset.CustomImage
            }
        }
    }

    val combinedName = listOf(bankText.trim(), productText.trim()).filter { it.isNotEmpty() }.joinToString(" ")
    val liveMainNum = FinanceCalculator.evaluateExpression(balanceExpr) ?: FinanceCalculator.parseSmartNumber(balanceExpr, currency) ?: 0.0
    val liveCreditBal = FinanceCalculator.evaluateExpression(creditCurrBalExpr) ?: FinanceCalculator.parseSmartNumber(creditCurrBalExpr, currency) ?: 0.0

    fun saveCard() {
        val cleanName = combinedName.ifEmpty { "My Card" }
        val finalLimit = if (kind == CardKind.Credit) liveMainNum.takeIf { it > 0.0 } else existing?.creditLimit
        val finalBalance = if (kind == CardKind.Credit && existing == null && creditCurrBalExpr == "0") {
            0.0
        } else if (kind == CardKind.Credit) {
            liveCreditBal
        } else {
            liveMainNum
        }
        manager.store.upsertCard(
            WalletCard(
                id = targetId,
                name = cleanName,
                kind = kind,
                currencyCode = currency,
                additionalCurrencies = existing?.additionalCurrencies.orEmpty(),
                balance = finalBalance,
                creditLimit = finalLimit,
                skinPreset = skinPreset,
                customImagePath = customImagePath,
                billingDay = if (kind == CardKind.Credit) billingDay else existing?.billingDay,
                interestRatePct = FinanceCalculator.evaluateExpression(interestExpr) ?: FinanceCalculator.parseSmartNumber(interestExpr, "USD", allowSmallDecimals = true),
                annualFee = FinanceCalculator.evaluateExpression(feeExpr) ?: FinanceCalculator.parseSmartNumber(feeExpr, currency),
                notes = notesText.trim(),
            ),
        )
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
                Text(
                    text = stringResource(if (existing == null) R.string.finance_add_card else R.string.finance_edit_card),
                    style = MikaType.Title,
                    color = c.ink,
                )
                CircleSheetIconButton(
                    icon = MikaIcons.Check,
                    highlighted = combinedName.isNotEmpty(),
                    onClick = { if (combinedName.isNotEmpty()) saveCard() },
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .clip(MikaShapes.Pill)
                        .background(c.accentSoft)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(MikaIcons.Spark, contentDescription = null, tint = c.accent, modifier = Modifier.size(13.dp))
                    Text(stringResource(R.string.finance_card_enough_hint), style = MikaType.Micro, color = c.accent)
                }

                Box(modifier = Modifier.fillMaxWidth(0.76f)) {
                    WalletCardGraphic(
                        card = WalletCard(
                            id = targetId,
                            name = combinedName.ifEmpty { "My Card" },
                            kind = kind,
                            currencyCode = currency,
                            balance = if (kind == CardKind.Credit) liveCreditBal else liveMainNum,
                            creditLimit = liveMainNum.takeIf { kind == CardKind.Credit },
                            skinPreset = skinPreset,
                            customImagePath = customImagePath,
                        ),
                        hideBalances = false,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        val activeSkinSpec = highTierCardSpec(skinPreset)
                        Row(
                            modifier = Modifier
                                .mikaPressClickable(clipShape = MikaShapes.Pill) { showSkinDropdown = true }
                                .clip(MikaShapes.Pill)
                                .background(c.fill)
                                .border(0.8.dp, c.hair, MikaShapes.Pill)
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(brushForPreset(skinPreset)),
                            )
                            Text(activeSkinSpec?.title ?: skinPreset.name, style = MikaType.Caption, color = c.ink)
                            Icon(MikaIcons.ChevronDown, contentDescription = null, tint = c.ink3, modifier = Modifier.size(13.dp))
                        }
                        MikaDropdownMenu(expanded = showSkinDropdown, onDismissRequest = { showSkinDropdown = false }) {
                            MikaDropdownItem(
                                label = "Browse All High-Tier Designs (${HIGH_TIER_CARD_CATALOG.size})",
                                icon = MikaIcons.CreditCard,
                                selected = true,
                                onClick = { showSkinDropdown = false; showDesignGallery = true },
                            )
                            MikaDropdownDivider()
                            HIGH_TIER_CARD_CATALOG.take(8).forEach { spec ->
                                MikaDropdownItem(
                                    label = spec.title,
                                    subtitle = "${spec.region.label} · ${spec.defaultCurrency}",
                                    selected = skinPreset == spec.preset,
                                    onClick = { skinPreset = spec.preset; showSkinDropdown = false },
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .mikaPressClickable(clipShape = MikaShapes.Pill) { showDesignGallery = true }
                                .clip(MikaShapes.Pill)
                                .background(if (showDesignGallery) c.accentSoft else c.fill)
                                .border(0.8.dp, if (showDesignGallery) c.accent else c.hair, MikaShapes.Pill)
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(MikaIcons.CreditCard, contentDescription = null, tint = c.accent, modifier = Modifier.size(14.dp))
                            Text(stringResource(R.string.finance_card_designs), style = MikaType.Caption, color = c.ink)
                        }
                        Row(
                            modifier = Modifier
                                .mikaPressClickable(clipShape = MikaShapes.Pill) { galleryPicker.launch("image/*") }
                                .clip(MikaShapes.Pill)
                                .background(c.fill)
                                .border(0.8.dp, c.hair, MikaShapes.Pill)
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(MikaIcons.Photo, contentDescription = null, tint = c.ink2, modifier = Modifier.size(14.dp))
                            Text(stringResource(R.string.finance_card_photo), style = MikaType.Caption, color = c.ink)
                        }
                    }
                }

                if (showDesignGallery) {
                    CardDesignPickerSheet(
                        selectedPreset = skinPreset,
                        onPickSpec = { spec ->
                            skinPreset = spec.preset
                            if (existing == null && bankText.isBlank() && productText.isBlank()) {
                                bankText = spec.title
                                kind = spec.defaultKind
                                currency = spec.defaultCurrency
                            }
                            showDesignGallery = false
                        },
                        onImportCustomPhoto = {
                            showDesignGallery = false
                            galleryPicker.launch("image/*")
                        },
                        onDismiss = { showDesignGallery = false },
                    )
                }

                // Bank + Product Name Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(c.fill)
                        .border(0.8.dp, c.hair, RoundedCornerShape(18.dp)),
                ) {
                    CardTextRow(
                        label = stringResource(R.string.finance_card_bank_label),
                        value = bankText,
                        hint = "BCA / UOB / Cash",
                        onValueChange = { bankText = it },
                        onFocused = { activeNumField = -1 },
                    )
                    SheetHairline()
                    CardTextRow(
                        label = stringResource(R.string.finance_card_product_label),
                        value = productText,
                        hint = "Everyday card",
                        onValueChange = { productText = it },
                        onFocused = { activeNumField = -1 },
                    )
                }

                // Segmented CardKind bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MikaShapes.Pill)
                        .background(c.fill)
                        .border(0.8.dp, c.hair, MikaShapes.Pill)
                        .horizontalScroll(rememberScrollState())
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CardKind.entries.forEach { k ->
                        val on = kind == k
                        Text(
                            text = k.name,
                            style = MikaType.Caption.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal),
                            color = if (on) Color(0xFF101318) else c.ink2,
                            modifier = Modifier
                                .clip(MikaShapes.Pill)
                                .background(if (on) Color.White else Color.Transparent)
                                .clickable { kind = k }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }

                // Currency + Credit limit / Balance Card
                val curSpec = CurrencyCatalog.spec(currency)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(c.fill)
                        .border(0.8.dp, c.hair, RoundedCornerShape(18.dp)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showCurrencyPicker = true }
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.finance_card_currency_label), style = MikaType.Body, color = c.ink)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = curSpec.symbol.trim(),
                                style = MikaType.Micro,
                                color = c.ink2,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(c.surface)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                            Text("${curSpec.name} ${curSpec.code}", style = MikaType.Caption, color = c.ink)
                            Icon(MikaIcons.ChevronDown, contentDescription = null, tint = c.ink3, modifier = Modifier.size(13.dp))
                        }
                    }
                    SheetHairline()
                    val liveAmt = FinanceCalculator.formatLiveResult(balanceExpr)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (activeNumField == 0) c.accentSoft else Color.Transparent)
                            .clickable {
                                focusManager.clearFocus(force = true)
                                keyboard?.hide()
                                activeNumField = 0
                            }
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (kind == CardKind.Credit) stringResource(R.string.finance_card_credit_limit) else stringResource(R.string.finance_card_balance_label),
                            style = MikaType.Body,
                            color = c.ink,
                        )
                        Column(horizontalAlignment = Alignment.End) {
                            Text(liveAmt.primary, style = MikaType.BodyStrong, color = c.ink)
                            liveAmt.formulaHint?.let { Text(it, style = MikaType.Micro, color = c.ink3) }
                        }
                    }
                    if (kind == CardKind.Credit) {
                        SheetHairline()
                        val liveCreditCurrent = FinanceCalculator.formatLiveResult(creditCurrBalExpr)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (activeNumField == 1) c.accentSoft else Color.Transparent)
                                .clickable {
                                    focusManager.clearFocus(force = true)
                                    keyboard?.hide()
                                    activeNumField = 1
                                }
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(stringResource(R.string.finance_card_balance_label), style = MikaType.Body, color = c.ink)
                            Text(liveCreditCurrent.primary, style = MikaType.BodyStrong, color = c.ink)
                        }
                    }
                }

                // Optional metadata pills (Due day, Interest %, Annual fee, Notes)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (kind == CardKind.Credit) {
                        Box {
                            DashedPillButton("Due day · $billingDay", active = true, trailingIcon = MikaIcons.ChevronDown) { showDueMenu = true }
                            MikaDropdownMenu(expanded = showDueMenu, onDismissRequest = { showDueMenu = false }) {
                                listOf(1, 5, 10, 15, 20, 25, 28).forEach { d ->
                                    MikaDropdownItem(
                                        label = "Day $d",
                                        icon = MikaIcons.Calendar,
                                        selected = billingDay == d,
                                        onClick = { billingDay = d; showDueMenu = false },
                                    )
                                }
                            }
                        }
                    }
                    DashedPillButton(
                        label = if (interestExpr.isNotBlank()) "Interest $interestExpr%" else "+ Interest %",
                        active = showInterestRow || activeNumField == 2,
                    ) {
                        focusManager.clearFocus(force = true)
                        keyboard?.hide()
                        showInterestRow = true
                        activeNumField = 2
                    }
                    DashedPillButton(
                        label = if (feeExpr.isNotBlank()) "Fee ${FinanceCalculator.formatLiveResult(feeExpr).primary}" else "+ Annual fee",
                        active = showFeeRow || activeNumField == 3,
                    ) {
                        focusManager.clearFocus(force = true)
                        keyboard?.hide()
                        showFeeRow = true
                        activeNumField = 3
                    }
                    DashedPillButton("+ Notes", active = showNotesRow || notesText.isNotBlank()) { showNotesRow = !showNotesRow }
                }

                if (showNotesRow) {
                    FinanceInputField(
                        value = notesText,
                        onValueChange = { notesText = it },
                        hint = "Optional card note",
                        onFocused = { activeNumField = -1 },
                    )
                }
            }

            if (activeNumField >= 0 && !imeVisible) {
                val curExpr = when (activeNumField) {
                    1 -> creditCurrBalExpr
                    2 -> interestExpr
                    3 -> feeExpr
                    else -> balanceExpr
                }
                FinanceCalcNumpad(
                    expression = curExpr,
                    onExpressionChange = { next ->
                        when (activeNumField) {
                            1 -> creditCurrBalExpr = next
                            2 -> interestExpr = next
                            3 -> feeExpr = next
                            else -> balanceExpr = next
                        }
                    },
                    onConfirm = {
                        if (activeNumField in 2..3) {
                            activeNumField = -1
                        } else if (combinedName.isNotEmpty()) {
                            saveCard()
                        } else {
                            activeNumField = -1
                        }
                    },
                )
            }
        }
    }

    if (showCurrencyPicker) {
        CurrencyPickerModal(
            selectedCode = currency,
            baseCurrency = persistedState.baseCurrency,
            cards = persistedState.cards,
            fxRatesToIdr = persistedState.fxRatesToIdr,
            onSelect = { currency = it },
            onDismiss = { showCurrencyPicker = false },
        )
    }
}

@Composable
private fun CardTextRow(
    label: String,
    value: String,
    hint: String,
    onValueChange: (String) -> Unit,
    onFocused: () -> Unit,
) {
    val c = MikaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MikaType.Body, color = c.ink, modifier = Modifier.weight(0.45f))
        Box(modifier = Modifier.weight(0.55f), contentAlignment = Alignment.CenterEnd) {
            if (value.isEmpty()) {
                Text(hint, style = MikaType.Body, color = c.ink3, textAlign = TextAlign.End)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = MikaType.Body.copy(color = c.ink, textAlign = TextAlign.End),
                cursorBrush = SolidColor(c.accent),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) onFocused() },
            )
        }
    }
}

@Composable
internal fun AddAssetLotDialog(
    manager: FinanceManager,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    var symbol by remember { mutableStateOf("BTC") }
    var kind by remember { mutableStateOf(AssetKind.Crypto) }
    var side by remember { mutableStateOf(LotSide.Buy) }
    var qtyText by remember { mutableStateOf("") }
    var priceText by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("IDR") }

    FinanceModalDialog(onDismissRequest = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.finance_add_asset_title), style = MikaType.Title, color = c.ink)
            SegmentedControl(
                options = listOf("Buy / DCA", "Sell"),
                selected = if (side == LotSide.Buy) 0 else 1,
                onSelect = { side = if (it == 0) LotSide.Buy else LotSide.Sell },
            )
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("BTC", "ETH", "SOL", "BNB", "EMAS", "USD").forEach { s ->
                    OptionalChip(s, symbol.equals(s, ignoreCase = true)) {
                        symbol = s
                        kind = if (s == "EMAS") AssetKind.Gold else if (s == "USD") AssetKind.Forex else AssetKind.Crypto
                    }
                }
            }
            FinanceInputField(value = symbol, onValueChange = { symbol = it }, hint = "Symbol (BTC, ETH, XAU, BBCA.JK)")
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AssetKind.entries.forEach { k -> OptionalChip(k.name, kind == k) { kind = k } }
            }
            FinanceInputField(value = qtyText, onValueChange = { qtyText = it }, hint = stringResource(R.string.finance_asset_qty_hint), numeric = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FinanceInputField(value = priceText, onValueChange = { priceText = it }, hint = stringResource(R.string.finance_asset_price_hint), numeric = true, modifier = Modifier.weight(1f))
                OptionalChip(currency, true) {
                    currency = if (currency == "IDR") "USD" else "IDR"
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MikaButton(text = stringResource(R.string.cancel), onClick = onDismiss, kind = ButtonKind.Tonal, modifier = Modifier.weight(1f))
                val q = FinanceCalculator.parseSmartNumber(qtyText, "USD", allowSmallDecimals = true) ?: 0.0
                val p = FinanceCalculator.parseSmartNumber(priceText, currency, allowSmallDecimals = true) ?: 0.0
                MikaButton(
                    text = stringResource(R.string.finance_save),
                    onClick = {
                        if (q > 0.0 && p > 0.0 && symbol.isNotBlank()) {
                            manager.addAssetLot(symbol = symbol, kind = kind, side = side, quantity = q, pricePerUnit = p, currencyCode = currency)
                            onDismiss()
                        }
                    },
                    enabled = q > 0.0 && p > 0.0 && symbol.isNotBlank(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
internal fun AddRecurringDialog(
    manager: FinanceManager,
    cards: List<WalletCard>,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    var type by remember { mutableStateOf(TxType.Payment) }
    var title by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var cardId by remember { mutableStateOf(cards.firstOrNull()?.id.orEmpty()) }
    var frequency by remember { mutableStateOf(RepeatFrequency.Monthly) }
    var isSubscription by remember { mutableStateOf(false) }

    FinanceModalDialog(onDismissRequest = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.finance_add_recurring_title), style = MikaType.Title, color = c.ink)
            SegmentedControl(
                options = listOf(stringResource(R.string.finance_recurring_salary), stringResource(R.string.finance_recurring_bill)),
                selected = if (type == TxType.Payment) 0 else 1,
                onSelect = { type = if (it == 0) TxType.Payment else TxType.Charge },
            )
            FinanceInputField(value = title, onValueChange = { title = it }, hint = stringResource(R.string.finance_recurring_title_hint))
            FinanceInputField(value = amountText, onValueChange = { amountText = it }, hint = stringResource(R.string.finance_amount_hint), numeric = true)
            CardChipStrip(cards, cardId) { cardId = it }
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(RepeatFrequency.Daily, RepeatFrequency.Weekly, RepeatFrequency.Monthly, RepeatFrequency.Yearly).forEach { f ->
                    OptionalChip(f.name, frequency == f) { frequency = f }
                }
            }
            if (type == TxType.Charge) {
                OptionalChip("Subscription / Langganan", isSubscription) { isSubscription = !isSubscription }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MikaButton(text = stringResource(R.string.cancel), onClick = onDismiss, kind = ButtonKind.Tonal, modifier = Modifier.weight(1f))
                val amt = FinanceCalculator.parseSmartNumber(amountText, cards.firstOrNull { it.id == cardId }?.currencyCode ?: "IDR") ?: 0.0
                MikaButton(
                    text = stringResource(R.string.finance_save),
                    onClick = {
                        val card = cards.firstOrNull { it.id == cardId }
                        if (amt > 0.0 && title.isNotBlank() && card != null) {
                            manager.addRecurringRule(
                                title = title,
                                type = type,
                                amount = amt,
                                currencyCode = card.currencyCode,
                                cardId = card.id,
                                category = if (type == TxType.Payment) "Gaji" else "Tagihan",
                                frequency = frequency,
                                nextDueAtMs = System.currentTimeMillis(),
                                isSubscription = isSubscription,
                            )
                            manager.processDueRecurringRules()
                            onDismiss()
                        }
                    },
                    enabled = amt > 0.0 && title.isNotBlank() && cardId.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
internal fun CardChipStrip(
    cards: List<WalletCard>,
    selectedId: String,
    onSelect: (String) -> Unit,
) {
    val c = MikaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        cards.forEach { card ->
            val on = card.id == selectedId
            Row(
                modifier = Modifier
                    .clip(MikaShapes.Chip)
                    .background(if (on) c.accentSoft else c.fill)
                    .border(1.dp, if (on) c.accent else c.hair, MikaShapes.Chip)
                    .clickable { onSelect(card.id) }
                    .padding(horizontal = 9.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                WalletCardThumb(card)
                Text(card.name, style = MikaType.Caption, color = if (on) c.accent else c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun FinanceModalDialog(
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(MikaShapes.Sheet)
                .background(MikaTheme.colors.surface)
                .padding(18.dp),
            content = content,
        )
    }
}

@Composable
internal fun FinanceInputField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    numeric: Boolean = false,
    onFocused: (() -> Unit)? = null,
) {
    val c = MikaTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(MikaShapes.Chip)
            .background(c.fill)
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        if (value.isEmpty()) {
            Text(hint, style = MikaType.Body, color = c.ink3)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = MikaType.Body.copy(color = c.ink),
            cursorBrush = SolidColor(c.accent),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { if (it.isFocused) onFocused?.invoke() },
        )
    }
}

@Composable
internal fun OptionalChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = MikaTheme.colors
    Text(
        text = label,
        style = MikaType.Caption.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
        color = if (selected) c.accent else c.ink2,
        modifier = Modifier
            .clip(MikaShapes.Pill)
            .background(if (selected) c.accentSoft else c.fill)
            .border(1.dp, if (selected) c.accent else c.hair, MikaShapes.Pill)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}
