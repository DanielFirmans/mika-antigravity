package com.wangzan101.mika.finance.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.finance.CurrencyCatalog
import com.wangzan101.mika.finance.FinanceCalculator
import com.wangzan101.mika.finance.FinanceManager
import com.wangzan101.mika.finance.FinanceOverviewSummary
import com.wangzan101.mika.finance.FinancePersistedState
import com.wangzan101.mika.finance.WalletCard
import com.wangzan101.mika.finance.WishlistItem
import com.wangzan101.mika.finance.WishlistStatus
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.components.SegmentedControl
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaSpace
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

@Composable
internal fun WishlistOverviewSection(
    manager: FinanceManager,
    state: FinancePersistedState,
    overview: FinanceOverviewSummary,
    onAddWishlist: () -> Unit,
    onOpenWishlist: () -> Unit,
    onBuyRequest: (WishlistItem) -> Unit,
) {
    val c = MikaTheme.colors
    val cooling = state.wishlist.filter { it.status == WishlistStatus.Cooling }
    val savedBase = CurrencyCatalog.convert(state.impulseSavedTotalIdr, "IDR", overview.baseCurrency, state.fxRatesToIdr)

    GroupLabel(stringResource(R.string.finance_wishlist_title))
    GroupCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(MikaSpace.S16),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.finance_wishlist_saved_fmt, CurrencyCatalog.format(savedBase, overview.baseCurrency)),
                        style = MikaType.BodyStrong,
                        color = c.ok,
                    )
                    Text(
                        text = stringResource(R.string.finance_wishlist_cooling_count, cooling.size),
                        style = MikaType.Caption,
                        color = c.ink3,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MikaButton(
                        text = stringResource(R.string.finance_wishlist_manage),
                        onClick = onOpenWishlist,
                        kind = ButtonKind.Tonal,
                        size = ButtonSize.Small,
                    )
                    MikaButton(
                        text = "+ " + stringResource(R.string.finance_wishlist_add_short),
                        onClick = onAddWishlist,
                        size = ButtonSize.Small,
                    )
                }
            }

            if (cooling.isEmpty()) {
                Text(
                    text = stringResource(R.string.finance_wishlist_empty),
                    style = MikaType.Caption,
                    color = c.ink3,
                )
            } else {
                cooling.take(3).forEach { item ->
                    WishlistItemCardBody(
                        item = item,
                        state = state,
                        overview = overview,
                        onSkip = { manager.skipWishlistItem(item.id) },
                        onBuy = { onBuyRequest(item) },
                        onDelete = null,
                    )
                }
            }
        }
    }
}

@Composable
internal fun WishlistDetailView(
    manager: FinanceManager,
    state: FinancePersistedState,
    overview: FinanceOverviewSummary,
    onAddWishlist: () -> Unit,
    onBuyRequest: (WishlistItem) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }
    val c = MikaTheme.colors
    var filterTab by remember { mutableIntStateOf(0) } // 0 = Cooling, 1 = History
    val savedBase = CurrencyCatalog.convert(state.impulseSavedTotalIdr, "IDR", overview.baseCurrency, state.fxRatesToIdr)
    val nowMs = System.currentTimeMillis()
    val coolingItems = state.wishlist.filter { it.status == WishlistStatus.Cooling }
    val historyItems = state.wishlist.filter { it.status != WishlistStatus.Cooling }
    val visible = if (filterTab == 0) coolingItems else historyItems

    PageScaffold(
        title = stringResource(R.string.finance_wishlist_title),
        onBack = onBack,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            MikaButton(
                text = "+ " + stringResource(R.string.finance_wishlist_add_short),
                onClick = onAddWishlist,
                size = ButtonSize.Small,
            )
        }
        Spacer(Modifier.height(8.dp))
        GroupCard {
            Column(
                modifier = Modifier.fillMaxWidth().padding(MikaSpace.S16),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.finance_wishlist_guard_sub), style = MikaType.Caption, color = c.ink2)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text(stringResource(R.string.finance_wishlist_saved_label), style = MikaType.Caption, color = c.ink3)
                        Text(CurrencyCatalog.format(savedBase, overview.baseCurrency), style = MikaType.Title, color = c.ok)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(stringResource(R.string.finance_left_to_spend_days, overview.daysLeftInMonth), style = MikaType.Caption, color = c.ink3)
                        Text(
                            CurrencyCatalog.format(overview.leftToSpendBase, overview.baseCurrency),
                            style = MikaType.Title,
                            color = if (overview.leftToSpendBase >= 0.0) c.ink else c.bad,
                        )
                    }
                }
                Text(stringResource(R.string.finance_wishlist_threshold_label), style = MikaType.Caption, color = c.ink3)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(100_000.0, 300_000.0, 500_000.0, 1_000_000.0).forEach { thr ->
                        OptionalChip(
                            label = CurrencyCatalog.formatCompactIdr(thr),
                            selected = state.impulseThresholdIdr == thr,
                            onClick = { manager.store.setImpulseThresholdIdr(thr) },
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        SegmentedControl(
            options = listOf(
                stringResource(R.string.finance_wishlist_tab_cooling, coolingItems.size),
                stringResource(R.string.finance_wishlist_tab_history, historyItems.size),
            ),
            selected = filterTab,
            onSelect = { filterTab = it },
        )

        Spacer(Modifier.height(12.dp))

        if (visible.isEmpty()) {
            GroupCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(R.string.finance_wishlist_empty), style = MikaType.Caption, color = c.ink3)
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                visible.forEach { item ->
                    GroupCard {
                        Column(modifier = Modifier.fillMaxWidth().padding(MikaSpace.S16)) {
                            WishlistItemCardBody(
                                item = item,
                                state = state,
                                overview = overview,
                                nowMs = nowMs,
                                onSkip = { manager.skipWishlistItem(item.id) },
                                onBuy = { onBuyRequest(item) },
                                onDelete = { manager.deleteWishlistItem(item.id) },
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun WishlistItemCardBody(
    item: WishlistItem,
    state: FinancePersistedState,
    overview: FinanceOverviewSummary,
    nowMs: Long = System.currentTimeMillis(),
    onSkip: () -> Unit,
    onBuy: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val c = MikaTheme.colors
    val itemBase = CurrencyCatalog.convert(item.amount, item.currencyCode, overview.baseCurrency, state.fxRatesToIdr)
    val withinBudget = itemBase <= overview.leftToSpendBase
    val priceInIdr = CurrencyCatalog.convert(item.amount, item.currencyCode, "IDR", state.fxRatesToIdr)
    val aboveThreshold = state.impulseThresholdIdr > 0.0 && priceInIdr >= state.impulseThresholdIdr
    val remainingMs = item.remainingCoolingMs(nowMs)
    val coolingDone = item.isCoolingDone(nowMs)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MikaShapes.Chip)
            .background(c.fill.copy(alpha = 0.65f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = item.title,
                style = MikaType.BodyStrong,
                color = c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = CurrencyCatalog.format(item.amount, item.currencyCode),
                style = MikaType.BodyStrong,
                color = if (withinBudget) c.ink else c.bad,
            )
        }

        val budgetNote = if (withinBudget) {
            stringResource(R.string.finance_wishlist_fits_budget)
        } else {
            stringResource(R.string.finance_wishlist_over_budget)
        }
        val extraFlag = if (aboveThreshold) " • " + stringResource(R.string.finance_wishlist_impulse_flag) else ""
        Text(
            text = "${item.category} • $budgetNote$extraFlag",
            style = MikaType.Caption,
            color = if (withinBudget) c.ok else c.bad,
        )

        if (item.status == WishlistStatus.Cooling) {
            LinearProgressIndicator(
                progress = { item.coolingProgress(nowMs) },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(MikaShapes.Micro),
                color = if (coolingDone) c.ok else c.warn,
                trackColor = c.surface,
            )
            val statusLabel = if (coolingDone) {
                stringResource(R.string.finance_wishlist_ready)
            } else {
                val hours = (remainingMs / 3_600_000L).toInt()
                val mins = ((remainingMs % 3_600_000L) / 60_000L).toInt()
                stringResource(R.string.finance_wishlist_wait_fmt, hours, mins)
            }
            Text(statusLabel, style = MikaType.Caption, color = if (coolingDone) c.ok else c.warn)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MikaButton(
                    text = stringResource(R.string.finance_wishlist_skip_btn),
                    onClick = onSkip,
                    kind = ButtonKind.Tonal,
                    size = ButtonSize.Small,
                    modifier = Modifier.weight(1f),
                )
                MikaButton(
                    text = if (coolingDone) stringResource(R.string.finance_wishlist_buy_btn) else stringResource(R.string.finance_wishlist_buy_early_btn),
                    onClick = onBuy,
                    size = ButtonSize.Small,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            val doneLabel = if (item.status == WishlistStatus.Skipped) {
                stringResource(R.string.finance_wishlist_status_skipped)
            } else {
                stringResource(R.string.finance_wishlist_status_purchased)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = doneLabel,
                    style = MikaType.Caption,
                    color = if (item.status == WishlistStatus.Skipped) c.ok else c.ink2,
                )
                if (onDelete != null) {
                    MikaButton(
                        text = stringResource(R.string.delete),
                        onClick = onDelete,
                        kind = ButtonKind.Text,
                        size = ButtonSize.Small,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AddWishlistDialog(
    manager: FinanceManager,
    categories: List<String>,
    baseCurrency: String,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    var title by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf(baseCurrency) }
    var category by remember { mutableStateOf(categories.firstOrNull { it == "Belanja" } ?: categories.firstOrNull() ?: "Belanja") }
    var coolingHours by remember { mutableIntStateOf(48) }

    val amount = FinanceCalculator.parseSmartNumber(amountText, currency) ?: 0.0

    FinanceModalDialog(onDismissRequest = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.finance_wishlist_add_title), style = MikaType.Title, color = c.ink)
            FinanceInputField(value = title, onValueChange = { title = it }, hint = stringResource(R.string.finance_wishlist_name_hint))
            FinanceInputField(value = amountText, onValueChange = { amountText = it }, hint = "0", numeric = true)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CurrencyCatalog.ALL.take(8).forEach { sp ->
                    OptionalChip(sp.code, currency == sp.code) { currency = sp.code }
                }
            }
            Text(stringResource(R.string.finance_wishlist_cooling_period), style = MikaType.Caption, color = c.ink3)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(24, 48, 72, 168).forEach { hrs ->
                    val label = if (hrs >= 168) "7d" else "${hrs}h"
                    OptionalChip(label, coolingHours == hrs) { coolingHours = hrs }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                categories.take(6).forEach { cat ->
                    OptionalChip(cat, category == cat) { category = cat }
                }
            }
            FinanceInputField(value = note, onValueChange = { note = it }, hint = stringResource(R.string.finance_wishlist_note_hint))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MikaButton(text = stringResource(R.string.cancel), onClick = onDismiss, kind = ButtonKind.Tonal, modifier = Modifier.weight(1f))
                MikaButton(
                    text = stringResource(R.string.finance_save),
                    onClick = {
                        manager.addWishlistItem(title, amount, currency, category, note, coolingHours)
                        onDismiss()
                    },
                    enabled = title.isNotBlank() && amount > 0.0,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
internal fun BuyWishlistConfirmDialog(
    item: WishlistItem,
    cards: List<WalletCard>,
    onConfirm: (cardId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    var selectedCardId by remember { mutableStateOf(cards.firstOrNull()?.id.orEmpty()) }
    val coolingDone = item.isCoolingDone()

    FinanceModalDialog(onDismissRequest = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.finance_wishlist_buy_confirm_title), style = MikaType.Title, color = c.ink)
            Text(
                text = "${item.title} • ${CurrencyCatalog.format(item.amount, item.currencyCode)}",
                style = MikaType.BodyStrong,
                color = c.ink,
            )
            if (!coolingDone) {
                Text(
                    text = stringResource(R.string.finance_wishlist_early_warn),
                    style = MikaType.Caption,
                    color = c.warn,
                )
            }
            if (cards.isNotEmpty()) {
                CardChipStrip(cards = cards, selectedId = selectedCardId, onSelect = { selectedCardId = it })
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MikaButton(text = stringResource(R.string.cancel), onClick = onDismiss, kind = ButtonKind.Tonal, modifier = Modifier.weight(1f))
                MikaButton(
                    text = stringResource(R.string.finance_wishlist_confirm_buy),
                    onClick = { onConfirm(selectedCardId) },
                    enabled = selectedCardId.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
