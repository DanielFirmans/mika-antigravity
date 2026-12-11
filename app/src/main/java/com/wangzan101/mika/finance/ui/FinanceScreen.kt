package com.wangzan101.mika.finance.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.finance.CurrencyCatalog
import com.wangzan101.mika.finance.FinanceManager
import com.wangzan101.mika.finance.FinanceOverviewSummary
import com.wangzan101.mika.finance.FinancePersistedState
import com.wangzan101.mika.finance.FinanceTransaction
import com.wangzan101.mika.finance.PortfolioAsset
import com.wangzan101.mika.finance.TxType
import com.wangzan101.mika.finance.WalletCard
import com.wangzan101.mika.finance.WishlistItem
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.components.SegmentedControl
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaSpace
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class FinanceTab { Overview, AllCards, Assets, Bills }

@Composable
fun FinanceScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val manager = remember { app.finance }
    val state by manager.state.collectAsState()
    val scope = rememberCoroutineScope()

    val initCal = remember { Calendar.getInstance() }
    var selectedYear by remember { mutableIntStateOf(initCal.get(Calendar.YEAR)) }
    var selectedMonth by remember { mutableIntStateOf(initCal.get(Calendar.MONTH)) }
    var tab by remember { mutableStateOf(FinanceTab.Overview) }
    var openedCardId by remember { mutableStateOf<String?>(null) }

    var showTxDialog by remember { mutableStateOf(false) }
    var showTransferDialog by remember { mutableStateOf(false) }
    var editingCard by remember { mutableStateOf<WalletCard?>(null) }
    var creatingCard by remember { mutableStateOf(false) }
    var showAddAsset by remember { mutableStateOf(false) }
    var showAddRecurring by remember { mutableStateOf(false) }
    var showCsvImportCardId by remember { mutableStateOf<String?>(null) }
    var showBudgetDialog by remember { mutableStateOf(false) }
    var showWishlistView by remember { mutableStateOf(false) }
    var showAddWishlist by remember { mutableStateOf(false) }
    var buyWishlistTarget by remember { mutableStateOf<WishlistItem?>(null) }
    var refreshingMarket by remember { mutableStateOf(false) }

    val openedCard = remember(state.cards, openedCardId) {
        openedCardId?.let { id -> state.cards.firstOrNull { it.id == id } }
    }
    if (showWishlistView) {
        WishlistDetailView(
            manager = manager,
            state = state,
            overview = overview,
            onAddWishlist = { showAddWishlist = true },
            onBuyRequest = { buyWishlistTarget = it },
            onBack = { showWishlistView = false },
        )
    } else if (openedCard != null) {
        BackHandler { openedCardId = null }
    }

    val overview = remember(state, selectedYear, selectedMonth) {
        manager.computeOverview(selectedYear, selectedMonth)
    }

    fun stepMonth(delta: Int) {
        val c = Calendar.getInstance().apply {
            set(Calendar.YEAR, selectedYear)
            set(Calendar.MONTH, selectedMonth)
            add(Calendar.MONTH, delta)
        }
        selectedYear = c.get(Calendar.YEAR)
        selectedMonth = c.get(Calendar.MONTH)
    }

    val monthLabel = remember(selectedYear, selectedMonth) {
        val shortMonth = DateFormatSymbols(Locale.ENGLISH).shortMonths.getOrElse(selectedMonth) { "" }
        "$shortMonth $selectedYear"
    }

    if (showWishlistView) {
        WishlistDetailView(
            manager = manager,
            state = state,
            overview = overview,
            onAddWishlist = { showAddWishlist = true },
            onBuyRequest = { buyWishlistTarget = it },
            onBack = { showWishlistView = false },
        )
    } else if (openedCard != null) {
        CardDetailView(
            manager = manager,
            card = openedCard,
            state = state,
            year = selectedYear,
            monthZeroBased = selectedMonth,
            monthLabel = monthLabel,
            onStepMonth = ::stepMonth,
            onBack = { openedCardId = null },
            onAddTx = { showTxDialog = true },
            onTransfer = { showTransferDialog = true },
            onEditCard = { editingCard = openedCard },
            onImportCsv = { showCsvImportCardId = openedCard.id },
            onDeleteCard = {
                manager.store.deleteCard(openedCard.id)
                openedCardId = null
            },
        )
    } else {
        PageScaffold(
            title = stringResource(R.string.finance_title),
            onBack = onBack,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MonthSelectorPill(monthLabel = monthLabel, onPrev = { stepMonth(-1) }, onNext = { stepMonth(+1) })
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MikaButton(
                        text = stringResource(R.string.finance_transfer_short),
                        onClick = { showTransferDialog = true },
                        kind = ButtonKind.Tonal,
                        size = ButtonSize.Small,
                    )
                    MikaButton(
                        text = "+ " + stringResource(R.string.finance_tx_short),
                        onClick = { showTxDialog = true },
                        size = ButtonSize.Small,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            val tabs = listOf(
                stringResource(R.string.finance_tab_overview),
                stringResource(R.string.finance_tab_cards),
                stringResource(R.string.finance_tab_assets),
                stringResource(R.string.finance_tab_bills),
            )
            SegmentedControl(
                options = tabs,
                selected = FinanceTab.entries.indexOf(tab).coerceAtLeast(0),
                onSelect = { idx -> tab = FinanceTab.entries.getOrElse(idx) { FinanceTab.Overview } },
            )

            Spacer(Modifier.height(12.dp))

            when (tab) {
                FinanceTab.Overview -> OverviewTabContent(
                    manager = manager,
                    state = state,
                    overview = overview,
                    onEditBudget = { showBudgetDialog = true },
                    onOpenAssets = { tab = FinanceTab.Assets },
                    onOpenBills = { tab = FinanceTab.Bills },
                    onAddWishlist = { showAddWishlist = true },
                    onOpenWishlist = { showWishlistView = true },
                    onBuyWishlist = { buyWishlistTarget = it },
                )
                FinanceTab.AllCards -> AllCardsTabContent(
                    state = state,
                    overview = overview,
                    onToggleHide = { manager.store.setHideBalances(!state.hideBalances) },
                    onOpenCard = { card -> openedCardId = card.id },
                    onAddCard = { creatingCard = true },
                )
                FinanceTab.Assets -> AssetsTabContent(
                    manager = manager,
                    state = state,
                    overview = overview,
                    refreshing = refreshingMarket,
                    onRefreshPrices = {
                        refreshingMarket = true
                        scope.launch {
                            val res = manager.refreshMarketPricesAndFx()
                            refreshingMarket = false
                            res.onSuccess { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                                .onFailure { err -> Toast.makeText(context, err.message ?: "Error", Toast.LENGTH_SHORT).show() }
                        }
                    },
                    onAddLot = { showAddAsset = true },
                )
                FinanceTab.Bills -> BillsAndSettingsTabContent(
                    manager = manager,
                    state = state,
                    onAddRecurring = { showAddRecurring = true },
                    onEditBudget = { showBudgetDialog = true },
                    onExportCsv = {
                        val csv = manager.exportCsv()
                        context.getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText("Mika Finance CSV", csv))
                        Toast.makeText(context, context.getString(R.string.finance_csv_copied), Toast.LENGTH_SHORT).show()
                    },
                    onSyncObsidian = {
                        scope.launch {
                            val res = manager.syncSummaryToObsidian()
                            Toast.makeText(
                                context,
                                res.fold(onSuccess = { "Obsidian synced" }, onFailure = { it.message ?: "Obsidian sync failed" }),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                )
            }
            Spacer(Modifier.height(28.dp))
        }
    }

    if (showTxDialog) {
        TransactionEditorDialog(
            manager = manager,
            cards = state.cards,
            categories = state.categories,
            initialCardId = openedCardId,
            onDismiss = { showTxDialog = false },
        )
    }
    if (showTransferDialog) {
        TransferDialog(
            manager = manager,
            cards = state.cards,
            initialFromId = openedCardId,
            onDismiss = { showTransferDialog = false },
        )
    }
    if (creatingCard || editingCard != null) {
        CardEditorDialog(
            manager = manager,
            existing = editingCard,
            onDismiss = { creatingCard = false; editingCard = null },
        )
    }
    if (showAddAsset) {
        AddAssetLotDialog(manager = manager, onDismiss = { showAddAsset = false })
    }
    if (showAddRecurring) {
        AddRecurringDialog(manager = manager, cards = state.cards, onDismiss = { showAddRecurring = false })
    }
    showCsvImportCardId?.let { cardId ->
        CsvImportDialog(
            onImport = { raw ->
                val n = manager.importCsvStatement(raw, cardId)
                Toast.makeText(context, "$n transactions imported", Toast.LENGTH_SHORT).show()
                showCsvImportCardId = null
            },
            onDismiss = { showCsvImportCardId = null },
        )
    }
    if (showBudgetDialog) {
        BudgetEditDialog(
            currentBudgetIdr = state.monthlyBudget,
            onSave = { newVal ->
                manager.store.setMonthlyBudget(newVal)
                showBudgetDialog = false
            },
            onDismiss = { showBudgetDialog = false },
        )
    }
    if (showAddWishlist) {
        AddWishlistDialog(
            manager = manager,
            categories = state.categories,
            baseCurrency = state.baseCurrency,
            onDismiss = { showAddWishlist = false },
        )
    }
    buyWishlistTarget?.let { target ->
        BuyWishlistConfirmDialog(
            item = target,
            cards = state.cards,
            onConfirm = { cardId ->
                manager.buyWishlistItem(target.id, cardId, bypassCooling = true)
                buyWishlistTarget = null
            },
            onDismiss = { buyWishlistTarget = null },
        )
    }
}

@Composable
private fun MonthSelectorPill(monthLabel: String, onPrev: () -> Unit, onNext: () -> Unit) {
    val c = MikaTheme.colors
    Row(
        modifier = Modifier
            .clip(MikaShapes.Pill)
            .background(c.surface)
            .border(1.dp, c.hair, MikaShapes.Pill)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("<", style = MikaType.BodyStrong, color = c.ink2, modifier = Modifier.clickable(onClick = onPrev).padding(horizontal = 8.dp, vertical = 2.dp))
        Text(monthLabel, style = MikaType.Label, color = c.ink)
        Text(">", style = MikaType.BodyStrong, color = c.ink2, modifier = Modifier.clickable(onClick = onNext).padding(horizontal = 8.dp, vertical = 2.dp))
    }
}

@Composable
private fun OverviewTabContent(
    manager: FinanceManager,
    state: FinancePersistedState,
    overview: FinanceOverviewSummary,
    onEditBudget: () -> Unit,
    onOpenAssets: () -> Unit,
    onOpenBills: () -> Unit,
    onAddWishlist: () -> Unit,
    onOpenWishlist: () -> Unit,
    onBuyWishlist: (WishlistItem) -> Unit,
) {
    val c = MikaTheme.colors
    val hide = state.hideBalances
    fun fmt(v: Double) = if (hide) "••••" else CurrencyCatalog.format(v, overview.baseCurrency)

    // Hero Left-to-spend split card (inspired by screenshot 053fc192, 100% unlocked)
    val budgetFrac = if (overview.monthlyBudgetBase > 0.0) {
        (overview.spentThisMonthBase / overview.monthlyBudgetBase).toFloat().coerceIn(0f, 1f)
    } else 0f

    GroupCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onEditBudget)
                .padding(MikaSpace.S16),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.finance_left_to_spend_days, overview.daysLeftInMonth),
                    style = MikaType.Caption,
                    color = c.ink2,
                )
                Text(stringResource(R.string.finance_edit_budget), style = MikaType.Caption, color = c.accent)
            }
            Text(
                text = if (hide) "••••" else if (overview.baseCurrency == "IDR") CurrencyCatalog.formatCompactIdr(overview.leftToSpendBase) else fmt(overview.leftToSpendBase),
                style = MikaType.Display,
                color = if (overview.leftToSpendBase >= 0.0) c.ink else c.bad,
            )
            LinearProgressIndicator(
                progress = { (1f - budgetFrac).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(MikaShapes.Micro),
                color = if (overview.leftToSpendBase >= 0.0) c.ink else c.bad,
                trackColor = c.fill,
            )
            Text(
                text = "${fmt(overview.spentThisMonthBase)} spent • ${fmt(overview.monthlyBudgetBase)} budget",
                style = MikaType.Caption,
                color = c.ink3,
            )
        }
    }

    // All previously-locked tiles are 100% open: Net Worth, Forecast, Card Bills, Subscriptions
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        MiniStatTile(
            title = stringResource(R.string.finance_tile_net_worth),
            value = fmt(overview.totalNetWorthBase),
            subtitle = "Cash ${fmt(overview.totalCashBalanceBase)}",
            accentColor = c.ok,
            onClick = onOpenAssets,
            modifier = Modifier.weight(1f),
        )
        MiniStatTile(
            title = stringResource(R.string.finance_tile_forecast),
            value = fmt(overview.balanceForecastBase),
            subtitle = "+${fmt(overview.upcomingIncomeBase)} / -${fmt(overview.upcomingBillsBase)}",
            accentColor = c.accent,
            onClick = onOpenBills,
            modifier = Modifier.weight(1f),
        )
    }

    Spacer(Modifier.height(10.dp))

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        MiniStatTile(
            title = stringResource(R.string.finance_tile_card_bills),
            value = fmt(overview.cardBillsBase),
            subtitle = stringResource(R.string.finance_tile_card_bills_sub),
            accentColor = c.warn,
            onClick = onOpenBills,
            modifier = Modifier.weight(1f),
        )
        MiniStatTile(
            title = stringResource(R.string.finance_tile_subscriptions),
            value = fmt(overview.subscriptionsBase),
            subtitle = "${state.recurringRules.count { it.isSubscription && it.enabled }} active",
            accentColor = c.accent,
            onClick = onOpenBills,
            modifier = Modifier.weight(1f),
        )
    }

    // Upcoming Bills & Salary schedule card
    if (state.recurringRules.isNotEmpty()) {
        GroupLabel(stringResource(R.string.finance_upcoming_heading))
        GroupCard {
            val df = remember { SimpleDateFormat("dd MMM", Locale.getDefault()) }
            state.recurringRules.take(5).forEachIndexed { idx, rule ->
                ListRow(
                    icon = if (rule.type == TxType.Payment) MikaIcons.Up else MikaIcons.Calendar,
                    title = rule.title,
                    subtitle = "${rule.frequency.name} • Next ${df.format(Date(rule.nextDueAtMs))}",
                    tone = if (rule.type == TxType.Payment) TileTone.Ok else TileTone.Warn,
                    first = idx == 0,
                    trailing = {
                        Text(
                            text = CurrencyCatalog.format(rule.amount, rule.currencyCode, signed = rule.type == TxType.Payment),
                            style = MikaType.BodyStrong,
                            color = if (rule.type == TxType.Payment) c.ok else c.ink,
                        )
                    },
                )
            }
        }
    }

    // To Review (opt-in bank/QRIS notifications)
    if (state.pendingReviews.isNotEmpty()) {
        GroupLabel(stringResource(R.string.finance_to_review_heading))
        GroupCard {
            state.pendingReviews.forEachIndexed { idx, rev ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(MikaSpace.S16),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${rev.appName}: ${rev.detectedMerchant}", style = MikaType.BodyStrong, color = c.ink, modifier = Modifier.weight(1f), maxLines = 1)
                        Text(CurrencyCatalog.format(rev.detectedAmount, rev.currencyCode), style = MikaType.BodyStrong, color = c.warn)
                    }
                    Text(rev.body, style = MikaType.Caption, color = c.ink3, maxLines = 2)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.cards.firstOrNull()?.let { card ->
                            MikaButton(
                                text = stringResource(R.string.finance_approve_to_card, card.name),
                                onClick = { manager.approveReview(rev.id, card.id) },
                                kind = ButtonKind.Tonal,
                                size = ButtonSize.Small,
                            )
                        }
                        MikaButton(
                            text = stringResource(R.string.finance_dismiss),
                            onClick = { manager.dismissReview(rev.id) },
                            kind = ButtonKind.Text,
                            size = ButtonSize.Small,
                        )
                    }
                }
            }
        }
    }

    // Smart Wishlist & Cooling-Off Anti-Impulse Guard
    WishlistOverviewSection(
        manager = manager,
        state = state,
        overview = overview,
        onAddWishlist = onAddWishlist,
        onOpenWishlist = onOpenWishlist,
        onBuyRequest = onBuyWishlist,
    )

    // Spending by category
    GroupLabel(stringResource(R.string.finance_spending_by_cat))
    GroupCard {
        if (overview.categoryTotals.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.finance_no_tx_yet), style = MikaType.Caption, color = c.ink3)
            }
        } else {
            val totalSpent = overview.spentThisMonthBase.coerceAtLeast(1.0)
            Column(modifier = Modifier.fillMaxWidth().padding(MikaSpace.S16), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                overview.categoryTotals.take(6).forEach { (cat, amt) ->
                    val frac = (amt / totalSpent).toFloat().coerceIn(0f, 1f)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(cat, style = MikaType.Body, color = c.ink)
                            Text(fmt(amt), style = MikaType.Label, color = c.ink2)
                        }
                        LinearProgressIndicator(
                            progress = { frac },
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(MikaShapes.Micro),
                            color = c.accent,
                            trackColor = c.fill,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniStatTile(
    title: String,
    value: String,
    subtitle: String,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MikaTheme.colors
    Column(
        modifier = modifier
            .clip(MikaShapes.Card)
            .background(c.surface)
            .border(0.75.dp, c.hair, MikaShapes.Card)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, style = MikaType.Label, color = accentColor, maxLines = 1)
        Text(value, style = MikaType.Title, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, style = MikaType.Micro, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AllCardsTabContent(
    state: FinancePersistedState,
    overview: FinanceOverviewSummary,
    onToggleHide: () -> Unit,
    onOpenCard: (WalletCard) -> Unit,
    onAddCard: () -> Unit,
) {
    val c = MikaTheme.colors
    val hide = state.hideBalances
    fun fmt(v: Double) = if (hide) "••••" else CurrencyCatalog.format(v, overview.baseCurrency)

    // Summary Card (Remaining / Start of month / Money in / Used %)
    GroupCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(MikaSpace.S16),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.finance_remaining), style = MikaType.Caption, color = c.ink2)
                Icon(
                    imageVector = if (hide) MikaIcons.EyeOff else MikaIcons.Eye,
                    contentDescription = null,
                    tint = c.ink3,
                    modifier = Modifier.size(18.dp).clickable(onClick = onToggleHide),
                )
            }
            Text(fmt(overview.totalCashBalanceBase), style = MikaType.Display, color = c.ink)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.finance_start_of_month), style = MikaType.Caption, color = c.ink3)
                Text(fmt(overview.startOfMonthBase), style = MikaType.Label, color = c.ink)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.finance_money_in), style = MikaType.Caption, color = c.ink3)
                Text(fmt(overview.moneyInBase), style = MikaType.Label, color = c.ok)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${stringResource(R.string.finance_used_this_month)} (${overview.usedPctOfAvailable}%)", style = MikaType.Caption, color = c.ink3)
                Text(fmt(overview.spentThisMonthBase), style = MikaType.Label, color = c.ink)
            }
        }
    }

    Spacer(Modifier.height(14.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${state.cards.size} cards", style = MikaType.Label, color = c.ink2)
        MikaButton(
            text = "+ " + stringResource(R.string.finance_add_card),
            onClick = onAddCard,
            kind = ButtonKind.Tonal,
            size = ButtonSize.Small,
        )
    }

    Spacer(Modifier.height(10.dp))

    // Apple-Wallet style overlapping card stack matching screenshot 46f4b2d8!
    val overlapDp = 152.dp
    val fullCardHeightDp = 225.dp
    if (state.cards.isNotEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(fullCardHeightDp + overlapDp * (state.cards.size - 1)),
        ) {
            state.cards.forEachIndexed { idx, card ->
                WalletCardGraphic(
                    card = card,
                    hideBalances = hide,
                    showTopRightBalancePill = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset(y = overlapDp * idx)
                        .clickable { onOpenCard(card) },
                )
            }
        }
    }
}

@Composable
private fun CardDetailView(
    manager: FinanceManager,
    card: WalletCard,
    state: FinancePersistedState,
    year: Int,
    monthZeroBased: Int,
    monthLabel: String,
    onStepMonth: (Int) -> Unit,
    onBack: () -> Unit,
    onAddTx: () -> Unit,
    onTransfer: () -> Unit,
    onEditCard: () -> Unit,
    onImportCsv: () -> Unit,
    onDeleteCard: () -> Unit,
) {
    val c = MikaTheme.colors
    val stats = remember(card, state, year, monthZeroBased) {
        manager.cardMonthStats(card, year, monthZeroBased)
    }
    var menuOpen by remember { mutableStateOf(false) }
    var infoDialog by remember { mutableStateOf<String?>(null) }

    PageScaffold(title = card.name, onBack = onBack) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MonthSelectorPill(monthLabel = monthLabel, onPrev = { onStepMonth(-1) }, onNext = { onStepMonth(+1) })
            Box {
                MikaButton(text = "...", onClick = { menuOpen = true }, kind = ButtonKind.Tonal, size = ButtonSize.Small)
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Card Details") }, onClick = {
                        menuOpen = false
                        infoDialog = "Card: ${card.name}\nType: ${card.kind.name}\nBase: ${card.currencyCode}\nCurrencies: ${(listOf(card.currencyCode) + card.additionalCurrencies).distinct().joinToString(", ")}"
                    })
                    DropdownMenuItem(text = { Text("Balance Forecast") }, onClick = {
                        menuOpen = false
                        val ov = manager.computeOverview(year, monthZeroBased)
                        infoDialog = "Current total balance: ${CurrencyCatalog.format(card.balance, card.currencyCode)}\nEnd-of-month wallet forecast: ${CurrencyCatalog.format(ov.balanceForecastBase, ov.baseCurrency)}"
                    })
                    DropdownMenuItem(text = { Text("Add currency (USD / SGD / JPY)") }, onClick = {
                        menuOpen = false
                        val extra = listOf("USD", "SGD", "JPY").firstOrNull { it !in card.additionalCurrencies && it != card.currencyCode }
                        if (extra != null) {
                            manager.store.upsertCard(card.copy(additionalCurrencies = card.additionalCurrencies + extra))
                            infoDialog = "Added $extra multi-currency support to ${card.name}."
                        }
                    })
                    DropdownMenuItem(text = { Text("Interest & Fees") }, onClick = {
                        menuOpen = false
                        infoDialog = "Interest Rate: ${card.interestRatePct ?: 0.0}%\nAnnual Fee: ${CurrencyCatalog.format(card.annualFee ?: 0.0, card.currencyCode)}"
                    })
                    DropdownMenuItem(text = { Text("Import Statement (CSV)") }, onClick = {
                        menuOpen = false
                        onImportCsv()
                    })
                    DropdownMenuItem(text = { Text("Edit Card") }, onClick = {
                        menuOpen = false
                        onEditCard()
                    })
                    DropdownMenuItem(text = { Text("Delete Card", color = c.bad) }, onClick = {
                        menuOpen = false
                        onDeleteCard()
                    })
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        WalletCardGraphic(card = card, hideBalances = state.hideBalances)
        Spacer(Modifier.height(12.dp))

        // Monthly Card Balance Overview (matching 1f144ea2 / ee21ec03)
        GroupCard {
            Column(modifier = Modifier.fillMaxWidth().padding(MikaSpace.S16), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.finance_balance_label), style = MikaType.Caption, color = c.ink2)
                Text(
                    text = if (state.hideBalances) "••••" else CurrencyCatalog.format(card.balance, card.currencyCode, includeSymbol = false),
                    style = MikaType.Display,
                    color = c.ink,
                )
                val avail = (stats.startOfMonth + stats.moneyIn).coerceAtLeast(1.0)
                val barFrac = (card.balance / avail).toFloat().coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { barFrac },
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(MikaShapes.Micro),
                    color = c.ink,
                    trackColor = c.fill,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.finance_start_of_month), style = MikaType.Caption, color = c.ink3)
                    Text(CurrencyCatalog.format(stats.startOfMonth, card.currencyCode, includeSymbol = false), style = MikaType.Label, color = c.ink)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.finance_money_in), style = MikaType.Caption, color = c.ink3)
                    Text(CurrencyCatalog.format(stats.moneyIn, card.currencyCode, includeSymbol = false), style = MikaType.Label, color = c.ok)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.finance_used_this_month), style = MikaType.Caption, color = c.ink3)
                    Text(CurrencyCatalog.format(stats.usedThisMonth, card.currencyCode, includeSymbol = false), style = MikaType.Label, color = c.ink)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MikaButton(
                text = "→ " + stringResource(R.string.finance_transfer_short),
                onClick = onTransfer,
                kind = ButtonKind.Secondary,
                modifier = Modifier.weight(1f),
            )
            MikaButton(
                text = "+ " + stringResource(R.string.finance_tx_short),
                onClick = onAddTx,
                modifier = Modifier.weight(1f),
            )
        }

        GroupLabel(stringResource(R.string.finance_transactions_heading))
        GroupCard {
            if (stats.transactions.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().padding(22.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.finance_no_tx_yet), style = MikaType.Caption, color = c.ink3)
                }
            } else {
                val df = remember { SimpleDateFormat("EEE, MMM d", Locale.getDefault()) }
                stats.transactions.forEachIndexed { idx, tx ->
                    val isIncome = tx.type == TxType.Payment || (tx.type == TxType.Transfer && tx.toCardId == card.id)
                    ListRow(
                        icon = if (tx.type == TxType.Transfer) MikaIcons.External else if (isIncome) MikaIcons.Down else MikaIcons.TagOrDefault,
                        title = tx.merchantOrNote.ifEmpty { tx.category },
                        subtitle = "${df.format(Date(tx.timestampMs))} • ${tx.category}${if (tx.pending) " • Pending" else ""}",
                        tone = if (tx.pending) TileTone.Warn else if (isIncome) TileTone.Ok else TileTone.Neutral,
                        first = idx == 0,
                        onClick = {
                            if (tx.pending) manager.markPendingBilled(tx.id)
                        },
                        trailing = {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = CurrencyCatalog.format(if (isIncome) tx.amount else -tx.amount, tx.currencyCode, includeSymbol = false, signed = true),
                                    style = MikaType.BodyStrong,
                                    color = if (isIncome) c.ok else c.bad,
                                )
                                if (tx.pending) {
                                    Text("Tap to bill", style = MikaType.Micro, color = c.warn)
                                }
                            }
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    infoDialog?.let { txt ->
        FinanceModalDialog(onDismissRequest = { infoDialog = null }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(card.name, style = MikaType.Title, color = c.ink)
                Text(txt, style = MikaType.Body, color = c.ink2)
                MikaButton(text = "OK", onClick = { infoDialog = null }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

private val MikaIcons.TagOrDefault get() = MikaIcons.Bookmark

@Composable
private fun AssetsTabContent(
    manager: FinanceManager,
    state: FinancePersistedState,
    overview: FinanceOverviewSummary,
    refreshing: Boolean,
    onRefreshPrices: () -> Unit,
    onAddLot: () -> Unit,
) {
    val c = MikaTheme.colors
    val rates = state.fxRatesToIdr
    val base = overview.baseCurrency

    GroupCard {
        Column(modifier = Modifier.fillMaxWidth().padding(MikaSpace.S16), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.finance_portfolio_value), style = MikaType.Caption, color = c.ink2)
                MikaButton(
                    text = if (refreshing) "..." else stringResource(R.string.finance_refresh_prices),
                    onClick = onRefreshPrices,
                    kind = ButtonKind.Tonal,
                    size = ButtonSize.Small,
                    enabled = !refreshing,
                )
            }
            Text(CurrencyCatalog.format(overview.totalPortfolioValueBase, base), style = MikaType.Display, color = c.ink)
            val pnlPositive = overview.totalUnrealizedPnLBase >= 0.0
            Text(
                text = "PnL: ${CurrencyCatalog.format(overview.totalUnrealizedPnLBase, base, signed = true)} (${String.format(Locale.US, "%+.2f%%", overview.totalUnrealizedPnLPct)})",
                style = MikaType.BodyStrong,
                color = if (pnlPositive) c.ok else c.bad,
            )
            MikaButton(
                text = "+ " + stringResource(R.string.finance_add_asset_title),
                onClick = onAddLot,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    GroupLabel(stringResource(R.string.finance_holdings_heading))
    GroupCard {
        if (state.assets.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().padding(22.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.finance_assets_empty), style = MikaType.Caption, color = c.ink3)
            }
        } else {
            state.assets.forEachIndexed { idx, asset ->
                AssetRow(
                    asset = asset,
                    baseCurrency = base,
                    rates = rates,
                    first = idx == 0,
                    onDelete = { manager.deleteAsset(asset.id) },
                )
            }
        }
    }
}

@Composable
private fun AssetRow(
    asset: PortfolioAsset,
    baseCurrency: String,
    rates: Map<String, Double>,
    first: Boolean,
    onDelete: () -> Unit,
) {
    val c = MikaTheme.colors
    val qty = asset.netQuantity()
    val valBase = CurrencyCatalog.convert(asset.currentValueIdr(rates), "IDR", baseCurrency, rates)
    val pnlBase = CurrencyCatalog.convert(asset.unrealizedPnLIdr(rates), "IDR", baseCurrency, rates)
    val pnlPct = asset.unrealizedPnLPct(rates)
    val pos = pnlBase >= 0.0

    ListRow(
        icon = MikaIcons.Chart,
        title = "${asset.symbol} (${asset.name})",
        subtitle = "Qty: ${String.format(Locale.US, "%.6f", qty).trimEnd('0').trimEnd('.')} • Avg: ${CurrencyCatalog.format(CurrencyCatalog.convert(asset.avgBuyPriceIdr(rates), "IDR", baseCurrency, rates), baseCurrency)}",
        tone = if (pos) TileTone.Ok else TileTone.Bad,
        first = first,
        onClick = {},
        trailing = {
            Column(horizontalAlignment = Alignment.End) {
                Text(CurrencyCatalog.format(valBase, baseCurrency), style = MikaType.BodyStrong, color = c.ink)
                Text(
                    text = "${CurrencyCatalog.format(pnlBase, baseCurrency, signed = true)} (${String.format(Locale.US, "%+.1f%%", pnlPct)})",
                    style = MikaType.Micro,
                    color = if (pos) c.ok else c.bad,
                )
            }
        },
    )
}

@Composable
private fun BillsAndSettingsTabContent(
    manager: FinanceManager,
    state: FinancePersistedState,
    onAddRecurring: () -> Unit,
    onEditBudget: () -> Unit,
    onExportCsv: () -> Unit,
    onSyncObsidian: () -> Unit,
) {
    val c = MikaTheme.colors
    GroupCard {
        Column(modifier = Modifier.fillMaxWidth().padding(MikaSpace.S16), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.finance_recurring_heading), style = MikaType.Title, color = c.ink)
                MikaButton(text = "+ " + stringResource(R.string.finance_add), onClick = onAddRecurring, size = ButtonSize.Small)
            }
            if (state.recurringRules.isEmpty()) {
                Text(stringResource(R.string.finance_recurring_empty), style = MikaType.Caption, color = c.ink3)
            } else {
                state.recurringRules.forEach { r ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(MikaShapes.Chip).background(c.fill).padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(r.title, style = MikaType.BodyStrong, color = c.ink)
                            Text("${r.frequency.name} • ${CurrencyCatalog.format(r.amount, r.currencyCode)}", style = MikaType.Caption, color = c.ink2)
                        }
                        MikaButton(
                            text = stringResource(R.string.downloads_delete),
                            onClick = { manager.store.deleteRecurring(r.id) },
                            kind = ButtonKind.Text,
                            size = ButtonSize.Small,
                        )
                    }
                }
            }
        }
    }

    GroupLabel(stringResource(R.string.finance_base_currency_title))
    GroupCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(MikaSpace.S16),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CurrencyCatalog.ALL.forEach { sp ->
                OptionalChip("${sp.symbol.trim()} ${sp.code}", state.baseCurrency == sp.code) {
                    manager.store.setBaseCurrency(sp.code)
                }
            }
        }
    }

    GroupLabel(stringResource(R.string.finance_automation_heading))
    GroupCard {
        ListRow(
            icon = MikaIcons.Bell,
            title = stringResource(R.string.finance_bank_notif_title),
            subtitle = stringResource(R.string.finance_bank_notif_sub),
            tone = TileTone.Accent,
            first = true,
            trailing = {
                MikaSwitch(checked = state.bankNotifCaptureEnabled, onCheckedChange = manager.store::setBankNotifCapture)
            },
        )
        ListRow(
            icon = MikaIcons.Spark,
            title = stringResource(R.string.finance_edit_budget),
            subtitle = CurrencyCatalog.format(state.monthlyBudget, "IDR"),
            onClick = onEditBudget,
        )
        ListRow(
            icon = MikaIcons.Share,
            title = stringResource(R.string.finance_export_csv),
            onClick = onExportCsv,
        )
        ListRow(
            icon = MikaIcons.Book,
            title = stringResource(R.string.finance_sync_obsidian),
            onClick = onSyncObsidian,
        )
    }
}

@Composable
private fun CsvImportDialog(onImport: (String) -> Unit, onDismiss: () -> Unit) {
    val c = MikaTheme.colors
    var csvText by remember { mutableStateOf("") }
    FinanceModalDialog(onDismissRequest = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Import Statement (CSV)", style = MikaType.Title, color = c.ink)
            Text("Format: date, merchant, amount, category (per line)", style = MikaType.Caption, color = c.ink3)
            FinanceInputField(value = csvText, onValueChange = { csvText = it }, hint = "2026-12-01, Kopi, -28000, Jajan")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MikaButton(text = stringResource(R.string.cancel), onClick = onDismiss, kind = ButtonKind.Tonal, modifier = Modifier.weight(1f))
                MikaButton(text = "Import", onClick = { onImport(csvText) }, enabled = csvText.isNotBlank(), modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun BudgetEditDialog(currentBudgetIdr: Double, onSave: (Double) -> Unit, onDismiss: () -> Unit) {
    val c = MikaTheme.colors
    var txt by remember { mutableStateOf(currentBudgetIdr.toLong().toString()) }
    FinanceModalDialog(onDismissRequest = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.finance_edit_budget), style = MikaType.Title, color = c.ink)
            FinanceInputField(value = txt, onValueChange = { txt = it }, hint = "5000000", numeric = true)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MikaButton(text = stringResource(R.string.cancel), onClick = onDismiss, kind = ButtonKind.Tonal, modifier = Modifier.weight(1f))
                MikaButton(
                    text = stringResource(R.string.finance_save),
                    onClick = { txt.replace(",", "").toDoubleOrNull()?.let(onSave) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
