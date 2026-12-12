package com.wangzan101.mika.finance.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.finance.CurrencyCatalog
import com.wangzan101.mika.finance.FinanceManager
import com.wangzan101.mika.finance.FinanceOverviewSummary
import com.wangzan101.mika.finance.FinancePersistedState
import com.wangzan101.mika.finance.FinanceTransaction
import com.wangzan101.mika.finance.PortfolioAsset
import com.wangzan101.mika.finance.RepeatFrequency
import com.wangzan101.mika.finance.TxType
import com.wangzan101.mika.finance.WalletCard
import com.wangzan101.mika.finance.WishlistItem
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaSwitch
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
import kotlin.math.roundToInt

/** Main Smart Finance & Portfolio dashboard harmonized with Mika Dark/Light surfaces. */
@Composable
fun FinanceScreen(
    onBack: () -> Unit,
    onOpenChatWithDraft: ((String) -> Unit)? = null,
) {
    val c = MikaTheme.colors
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val manager = remember { app.finance }
    val state by manager.state.collectAsState()
    val scope = rememberCoroutineScope()

    val initCal = remember { Calendar.getInstance() }
    var selectedYear by remember { mutableIntStateOf(initCal.get(Calendar.YEAR)) }
    var selectedMonth by remember { mutableIntStateOf(initCal.get(Calendar.MONTH)) }
    var activeTab by remember { mutableStateOf(FinanceDockTab.Overview) }
    var openDockMenu by remember { mutableStateOf(DockMenuOpen.None) }
    var openedCardId by remember { mutableStateOf<String?>(null) }
    var showPortfolioOnly by remember { mutableStateOf(false) }

    var showTxSheet by remember { mutableStateOf(false) }
    var editingTx by remember { mutableStateOf<FinanceTransaction?>(null) }
    var detailTx by remember { mutableStateOf<FinanceTransaction?>(null) }
    var receiptPrefillMerchant by remember { mutableStateOf<String?>(null) }
    var receiptPrefillAmount by remember { mutableStateOf<Double?>(null) }
    var fromReceiptOcr by remember { mutableStateOf(false) }

    var showTransferSheet by remember { mutableStateOf(false) }
    var creatingCard by remember { mutableStateOf(false) }
    var editingCard by remember { mutableStateOf<WalletCard?>(null) }
    var showAddCash by remember { mutableStateOf(false) }
    var showAddRecurring by remember { mutableStateOf(false) }
    var showCsvImportCardId by remember { mutableStateOf<String?>(null) }
    var showBudgetSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    var showAssetSheet by remember { mutableStateOf(false) }
    var editingAsset by remember { mutableStateOf<PortfolioAsset?>(null) }
    var assetSheetManualMode by remember { mutableStateOf(false) }

    var showWishlistView by remember { mutableStateOf(false) }
    var showAddWishlist by remember { mutableStateOf(false) }
    var buyWishlistTarget by remember { mutableStateOf<WishlistItem?>(null) }
    var refreshingMarket by remember { mutableStateOf(false) }

    val receiptPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val (merchant, amt) = manager.scanReceiptFromUri(context, uri)
                editingTx = null
                receiptPrefillMerchant = merchant
                receiptPrefillAmount = amt
                fromReceiptOcr = true
                showTxSheet = true
            }
        }
    }

    val openedCard = remember(state.cards, openedCardId) {
        openedCardId?.let { id -> state.cards.firstOrNull { it.id == id } }
    }
    if (openedCard != null) {
        BackHandler { openedCardId = null }
    } else if (openDockMenu != DockMenuOpen.None) {
        BackHandler { openDockMenu = DockMenuOpen.None }
    }

    val overview = remember(state, selectedYear, selectedMonth) {
        manager.computeOverview(selectedYear, selectedMonth)
    }

    fun stepMonth(delta: Int) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, selectedYear)
            set(Calendar.MONTH, selectedMonth)
            add(Calendar.MONTH, delta)
        }
        selectedYear = cal.get(Calendar.YEAR)
        selectedMonth = cal.get(Calendar.MONTH)
    }

    val monthLabel = remember(selectedYear, selectedMonth) {
        val shortMonth = DateFormatSymbols(Locale.ENGLISH).shortMonths.getOrElse(selectedMonth) { "" }
        "$shortMonth $selectedYear"
    }

    fun triggerRefreshPrices() {
        refreshingMarket = true
        scope.launch {
            val res = manager.refreshMarketPricesAndFx()
            refreshingMarket = false
            res.onSuccess { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                .onFailure { err -> Toast.makeText(context, err.message ?: "Error", Toast.LENGTH_SHORT).show() }
        }
    }

    fun openNewTxSheet() {
        editingTx = null
        receiptPrefillMerchant = null
        receiptPrefillAmount = null
        fromReceiptOcr = false
        showTxSheet = true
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
            onAddTx = ::openNewTxSheet,
            onTransfer = { showTransferSheet = true },
            onEditCard = { editingCard = openedCard },
            onImportCsv = { showCsvImportCardId = openedCard.id },
            onInspectTx = { tx -> detailTx = tx },
            onEditTx = { tx ->
                editingTx = tx
                receiptPrefillMerchant = null
                receiptPrefillAmount = null
                fromReceiptOcr = false
                showTxSheet = true
            },
            onDeleteTx = { tx -> manager.deleteTransaction(tx.id) },
            onDeleteCard = {
                manager.store.deleteCard(openedCard.id)
                openedCardId = null
            },
        )
    } else {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(c.bg)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
            ) {
                Spacer(Modifier.height(8.dp))
                FinanceTopBar(
                    activeTab = activeTab,
                    showPortfolioOnly = showPortfolioOnly,
                    monthLabel = monthLabel,
                    hideBalances = state.hideBalances,
                    onBack = onBack,
                    onTogglePortfolioFilter = {
                        if (activeTab == FinanceDockTab.Assets) {
                            showPortfolioOnly = !showPortfolioOnly
                        }
                    },
                    onStepMonth = ::stepMonth,
                    onToggleHide = { manager.store.setHideBalances(!state.hideBalances) },
                )
                Spacer(Modifier.height(14.dp))

                when (activeTab) {
                    FinanceDockTab.Overview -> FinanceOverviewTab(
                        manager = manager,
                        state = state,
                        overview = overview,
                        year = selectedYear,
                        monthZeroBased = selectedMonth,
                        onEditBudget = { showBudgetSheet = true },
                        onOpenSettings = { showSettingsSheet = true },
                        onOpenAssets = { activeTab = FinanceDockTab.Assets },
                        onOpenBills = { activeTab = FinanceDockTab.Bills },
                        onOpenWallet = { activeTab = FinanceDockTab.Wallet },
                        onAddWishlist = { showAddWishlist = true },
                        onOpenWishlist = { showWishlistView = true },
                        onBuyWishlist = { buyWishlistTarget = it },
                    )
                    FinanceDockTab.Wallet -> WalletTabContent(
                        manager = manager,
                        state = state,
                        overview = overview,
                        onToggleHide = { manager.store.setHideBalances(!state.hideBalances) },
                        onOpenCard = { card -> openedCardId = card.id },
                        onAddCard = { creatingCard = true },
                        onTransfer = { showTransferSheet = true },
                    )
                    FinanceDockTab.Assets -> FinanceAssetsTab(
                        state = state,
                        overview = overview,
                        showPortfolioOnly = showPortfolioOnly,
                        refreshing = refreshingMarket,
                        onSetShowPortfolioOnly = { showPortfolioOnly = it },
                        onToggleHide = { manager.store.setHideBalances(!state.hideBalances) },
                        onRefreshPrices = ::triggerRefreshPrices,
                        onOpenCash = { activeTab = FinanceDockTab.Wallet },
                        onAddAsset = {
                            editingAsset = null
                            assetSheetManualMode = false
                            showAssetSheet = true
                        },
                        onAddCash = { showAddCash = true },
                        onUpdateAssetValue = { asset ->
                            editingAsset = asset
                            assetSheetManualMode = true
                            showAssetSheet = true
                        },
                        onEditAsset = { asset ->
                            editingAsset = asset
                            assetSheetManualMode = asset.lots.isEmpty()
                            showAssetSheet = true
                        },
                        onDeleteAsset = { asset -> manager.deleteAsset(asset.id) },
                    )
                    FinanceDockTab.Spending -> SpendingTabContent(
                        state = state,
                        overview = overview,
                        year = selectedYear,
                        monthZeroBased = selectedMonth,
                        onAddTx = ::openNewTxSheet,
                        onInspectTx = { tx -> detailTx = tx },
                        onEditTx = { tx ->
                            editingTx = tx
                            receiptPrefillMerchant = null
                            receiptPrefillAmount = null
                            fromReceiptOcr = false
                            showTxSheet = true
                        },
                        onDeleteTx = { tx -> manager.deleteTransaction(tx.id) },
                    )
                    FinanceDockTab.Bills -> BillsTabContent(
                        manager = manager,
                        state = state,
                        onAddRecurring = { showAddRecurring = true },
                    )
                }

                Spacer(Modifier.height(108.dp))
            }

            FinanceBottomDock(
                activeTab = activeTab,
                openMenu = openDockMenu,
                onSetOpenMenu = { openDockMenu = it },
                onSelectTab = { activeTab = it },
                onOpenSettings = { showSettingsSheet = true },
                onAddTransaction = ::openNewTxSheet,
                onLogByChat = {
                    val prompt = "Catat transaksi keuangan: nominal [isi], kategori [isi], kartu [${state.cards.firstOrNull()?.name ?: "Dompet"}], keterangan [isi]"
                    if (onOpenChatWithDraft != null) {
                        onOpenChatWithDraft(prompt)
                    } else {
                        Toast.makeText(context, context.getString(R.string.finance_menu_log_chat), Toast.LENGTH_SHORT).show()
                    }
                },
                onScanReceipt = { receiptPicker.launch("image/*") },
                onAddCard = { creatingCard = true },
                onAddCash = { showAddCash = true },
                onAddBill = { showAddRecurring = true },
                onAddAsset = {
                    editingAsset = null
                    assetSheetManualMode = false
                    showAssetSheet = true
                },
            )
        }
    }

    if (showTxSheet) {
        TransactionEditorSheet(
            manager = manager,
            state = state,
            initialCardId = openedCardId,
            existing = editingTx,
            prefillMerchant = receiptPrefillMerchant,
            prefillAmount = receiptPrefillAmount,
            fromReceiptOcr = fromReceiptOcr,
            onSwitchToTransfer = {
                showTxSheet = false
                editingTx = null
                showTransferSheet = true
            },
            onDismiss = {
                showTxSheet = false
                editingTx = null
                receiptPrefillMerchant = null
                receiptPrefillAmount = null
                fromReceiptOcr = false
            },
        )
    }

    if (showTransferSheet) {
        TransferBalanceSheet(
            manager = manager,
            state = state,
            initialFromId = openedCardId,
            onDismiss = { showTransferSheet = false },
        )
    }

    detailTx?.let { tx ->
        val card = state.cards.firstOrNull { it.id == tx.cardId }
        TransactionDetailSheet(
            tx = tx,
            card = card,
            onEdit = {
                detailTx = null
                editingTx = tx
                receiptPrefillMerchant = null
                receiptPrefillAmount = null
                fromReceiptOcr = false
                showTxSheet = true
            },
            onMarkBilled = {
                manager.markPendingBilled(tx.id)
                detailTx = null
            },
            onDelete = {
                manager.deleteTransaction(tx.id)
                detailTx = null
            },
            onDismiss = { detailTx = null },
        )
    }

    if (showAssetSheet) {
        AssetEditorSheet(
            manager = manager,
            state = state,
            existing = editingAsset,
            initialManualMode = assetSheetManualMode,
            onDismiss = {
                showAssetSheet = false
                editingAsset = null
            },
        )
    }

    if (showAddCash) {
        AddCashSheet(
            manager = manager,
            state = state,
            onDismiss = { showAddCash = false },
        )
    }

    if (creatingCard || editingCard != null) {
        CardEditorDialog(
            manager = manager,
            existing = editingCard,
            onDismiss = { creatingCard = false; editingCard = null },
        )
    }

    if (showAddRecurring) {
        AddRecurringDialog(
            manager = manager,
            cards = state.cards,
            onDismiss = { showAddRecurring = false },
        )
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

    if (showBudgetSheet) {
        BudgetNumpadSheet(
            currentBudgetIdr = state.monthlyBudget,
            onSave = { newVal ->
                manager.store.setMonthlyBudget(newVal)
                showBudgetSheet = false
            },
            onDismiss = { showBudgetSheet = false },
        )
    }

    if (showSettingsSheet) {
        FinanceSettingsSheet(
            manager = manager,
            state = state,
            refreshing = refreshingMarket,
            onRefreshPrices = ::triggerRefreshPrices,
            onEditBudget = { showBudgetSheet = true },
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
            onDismiss = { showSettingsSheet = false },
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
private fun FinanceTopBar(
    activeTab: FinanceDockTab,
    showPortfolioOnly: Boolean,
    monthLabel: String,
    hideBalances: Boolean,
    onBack: () -> Unit,
    onTogglePortfolioFilter: () -> Unit,
    onStepMonth: (Int) -> Unit,
    onToggleHide: () -> Unit,
) {
    val c = MikaTheme.colors
    val titleRes = when (activeTab) {
        FinanceDockTab.Overview -> R.string.finance_tab_overview
        FinanceDockTab.Wallet -> R.string.finance_tab_cards
        FinanceDockTab.Assets -> if (showPortfolioOnly) R.string.finance_view_asset else R.string.finance_tab_assets
        FinanceDockTab.Spending -> R.string.finance_tab_spending
        FinanceDockTab.Bills -> R.string.finance_tab_bills
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(c.surface)
                    .border(0.75.dp, c.hair, CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(MikaIcons.Back, contentDescription = null, tint = c.ink, modifier = Modifier.size(18.dp))
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = activeTab == FinanceDockTab.Assets, onClick = onTogglePortfolioFilter)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(titleRes),
                    style = MikaType.LargeTitle.copy(fontWeight = FontWeight.Bold),
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (activeTab == FinanceDockTab.Assets) {
                    Icon(
                        MikaIcons.Chevron,
                        contentDescription = null,
                        tint = c.ink2,
                        modifier = Modifier.size(16.dp).rotate(90f),
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MonthSelectorPill(monthLabel = monthLabel, onPrev = { onStepMonth(-1) }, onNext = { onStepMonth(+1) })
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(c.surface)
                    .border(0.75.dp, c.hair, CircleShape)
                    .clickable(onClick = onToggleHide),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (hideBalances) MikaIcons.EyeOff else MikaIcons.Eye,
                    contentDescription = null,
                    tint = c.ink2,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun MonthSelectorPill(monthLabel: String, onPrev: () -> Unit, onNext: () -> Unit) {
    val c = MikaTheme.colors
    Row(
        modifier = Modifier
            .clip(MikaShapes.Pill)
            .background(c.surface)
            .border(0.75.dp, c.hair, MikaShapes.Pill)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            MikaIcons.Back,
            contentDescription = null,
            tint = c.ink2,
            modifier = Modifier.size(13.dp).clickable(onClick = onPrev),
        )
        Text(monthLabel, style = MikaType.Label, color = c.ink)
        Icon(
            MikaIcons.Chevron,
            contentDescription = null,
            tint = c.ink2,
            modifier = Modifier.size(13.dp).clickable(onClick = onNext),
        )
    }
}

@Composable
private fun WalletTabContent(
    manager: FinanceManager,
    state: FinancePersistedState,
    overview: FinanceOverviewSummary,
    onToggleHide: () -> Unit,
    onOpenCard: (WalletCard) -> Unit,
    onAddCard: () -> Unit,
    onTransfer: () -> Unit,
) {
    val c = MikaTheme.colors
    val hide = state.hideBalances
    fun fmt(v: Double) = if (hide) "••••" else CurrencyCatalog.format(v, overview.baseCurrency)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(c.surface)
                .border(0.75.dp, c.hair, RoundedCornerShape(22.dp))
                .padding(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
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

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MikaButton(
                text = stringResource(R.string.finance_transfer_short),
                onClick = onTransfer,
                kind = ButtonKind.Tonal,
                modifier = Modifier.weight(1f),
            )
            MikaButton(
                text = "+ " + stringResource(R.string.finance_add_card),
                onClick = onAddCard,
                kind = ButtonKind.Secondary,
                modifier = Modifier.weight(1f),
            )
        }

        if (state.pendingReviews.isNotEmpty()) {
            PendingReviewsCard(manager = manager, state = state, hide = hide)
        }

        // Apple-Wallet style overlapping card stack
        val overlapDp = 150.dp
        val fullCardHeightDp = 220.dp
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
}

@Composable
private fun PendingReviewsCard(
    manager: FinanceManager,
    state: FinancePersistedState,
    hide: Boolean,
) {
    val c = MikaTheme.colors
    val targetCard = state.cards.firstOrNull()
    GroupCard {
        Column(
            modifier = Modifier.fillMaxWidth().padding(MikaSpace.S16),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "${stringResource(R.string.finance_to_review_heading)} (${state.pendingReviews.size})",
                style = MikaType.BodyStrong,
                color = c.ink,
            )
            state.pendingReviews.take(3).forEach { notice ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MikaShapes.Chip)
                        .background(c.fill)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(notice.detectedMerchant, style = MikaType.Label, color = c.ink, modifier = Modifier.weight(1f))
                        Text(
                            if (hide) "••••" else CurrencyCatalog.format(notice.detectedAmount, notice.currencyCode),
                            style = MikaType.BodyStrong,
                            color = c.warn,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MikaButton(
                            text = stringResource(R.string.finance_dismiss),
                            onClick = { manager.dismissReview(notice.id) },
                            kind = ButtonKind.Text,
                            size = ButtonSize.Small,
                        )
                        if (targetCard != null) {
                            MikaButton(
                                text = stringResource(R.string.finance_approve_to_card, targetCard.name),
                                onClick = { manager.approveReview(notice.id, targetCard.id) },
                                kind = ButtonKind.Tonal,
                                size = ButtonSize.Small,
                            )
                        }
                    }
                }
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
    onInspectTx: (FinanceTransaction) -> Unit,
    onEditTx: (FinanceTransaction) -> Unit,
    onDeleteTx: (FinanceTransaction) -> Unit,
    onDeleteCard: () -> Unit,
) {
    val c = MikaTheme.colors
    val stats = remember(card, state, year, monthZeroBased) {
        manager.cardMonthStats(card, year, monthZeroBased)
    }
    var menuOpen by remember { mutableStateOf(false) }
    var infoDialog by remember { mutableStateOf<String?>(null) }
    var showCurrencyPicker by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(c.surface)
                        .border(0.75.dp, c.hair, CircleShape)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(MikaIcons.Back, contentDescription = null, tint = c.ink, modifier = Modifier.size(18.dp))
                }
                Text(
                    card.name,
                    style = MikaType.Title,
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MonthSelectorPill(monthLabel = monthLabel, onPrev = { onStepMonth(-1) }, onNext = { onStepMonth(+1) })
                Box {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(c.surface)
                            .border(0.75.dp, c.hair, CircleShape)
                            .clickable { menuOpen = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(MikaIcons.More, contentDescription = null, tint = c.ink, modifier = Modifier.size(18.dp))
                    }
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
                        DropdownMenuItem(text = { Text("Add currency...") }, onClick = {
                            menuOpen = false
                            showCurrencyPicker = true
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
        }

        WalletCardGraphic(card = card, hideBalances = state.hideBalances)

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

        Text(stringResource(R.string.finance_transactions_heading), style = MikaType.Title, color = c.ink)
        if (stats.transactions.isEmpty()) {
            GroupCard {
                Box(modifier = Modifier.fillMaxWidth().padding(22.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.finance_no_tx_yet), style = MikaType.Caption, color = c.ink3)
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                stats.transactions.forEach { tx ->
                    val isCredit = tx.type == TxType.Payment || (tx.type == TxType.Transfer && tx.toCardId == card.id)
                    SwipeableTransactionRow(
                        tx = tx,
                        cardName = card.name,
                        isPositive = isCredit,
                        hideBalances = state.hideBalances,
                        onTap = { onInspectTx(tx) },
                        onEdit = { onEditTx(tx) },
                        onDelete = { onDeleteTx(tx) },
                    )
                }
            }
        }
        Spacer(Modifier.height(28.dp))
    }

    if (showCurrencyPicker) {
        CurrencyPickerModal(
            selectedCode = card.currencyCode,
            baseCurrency = state.baseCurrency,
            cards = state.cards,
            fxRatesToIdr = state.fxRatesToIdr,
            onSelect = { code ->
                if (code != card.currencyCode && code !in card.additionalCurrencies) {
                    manager.store.upsertCard(card.copy(additionalCurrencies = card.additionalCurrencies + code))
                }
                showCurrencyPicker = false
            },
            onDismiss = { showCurrencyPicker = false },
        )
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

@Composable
private fun SpendingTabContent(
    state: FinancePersistedState,
    overview: FinanceOverviewSummary,
    year: Int,
    monthZeroBased: Int,
    onAddTx: () -> Unit,
    onInspectTx: (FinanceTransaction) -> Unit,
    onEditTx: (FinanceTransaction) -> Unit,
    onDeleteTx: (FinanceTransaction) -> Unit,
) {
    val c = MikaTheme.colors
    val hide = state.hideBalances
    fun fmt(v: Double) = if (hide) "••••" else CurrencyCatalog.format(v, overview.baseCurrency)

    val monthTx = remember(state.transactions, year, monthZeroBased) {
        val (startMs, endMs) = FinanceManager.monthBounds(year, monthZeroBased)
        state.transactions.filter { it.timestampMs in startMs until endMs }.sortedByDescending { it.timestampMs }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(c.surface)
                .border(0.75.dp, c.hair, RoundedCornerShape(22.dp))
                .padding(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(stringResource(R.string.finance_used_this_month), style = MikaType.Caption, color = c.ink2)
                        Text(fmt(overview.spentThisMonthBase), style = MikaType.Display, color = c.ink)
                    }
                    MikaButton(
                        text = "+ " + stringResource(R.string.finance_add_tx_title),
                        onClick = onAddTx,
                        kind = ButtonKind.Tonal,
                        size = ButtonSize.Small,
                    )
                }
                if (overview.categoryTotals.isNotEmpty()) {
                    SheetHairline()
                    Text(stringResource(R.string.finance_spending_by_cat), style = MikaType.Label, color = c.ink2)
                    val topSum = overview.categoryTotals.maxOfOrNull { it.second }?.coerceAtLeast(1.0) ?: 1.0
                    overview.categoryTotals.take(6).forEach { (cat, amt) ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(cat, style = MikaType.Label, color = c.ink)
                                Text(fmt(amt), style = MikaType.Caption, color = c.ink2)
                            }
                            LinearProgressIndicator(
                                progress = { (amt / topSum).toFloat().coerceIn(0.04f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(MikaShapes.Micro),
                                color = c.accent,
                                trackColor = c.fill,
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.finance_transactions_heading), style = MikaType.Title, color = c.ink)
            Text(stringResource(R.string.finance_holdings_swipe_hint), style = MikaType.Micro, color = c.ink3)
        }

        if (monthTx.isEmpty()) {
            GroupCard {
                Box(modifier = Modifier.fillMaxWidth().padding(22.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.finance_no_tx_yet), style = MikaType.Caption, color = c.ink3)
                }
            }
        } else {
            val cardsById = remember(state.cards) { state.cards.associateBy { it.id } }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                monthTx.forEach { tx ->
                    SwipeableTransactionRow(
                        tx = tx,
                        cardName = cardsById[tx.cardId]?.name ?: "",
                        isPositive = tx.type == TxType.Payment,
                        hideBalances = hide,
                        onTap = { onInspectTx(tx) },
                        onEdit = { onEditTx(tx) },
                        onDelete = { onDeleteTx(tx) },
                    )
                }
            }
        }
    }
}

@Composable
private fun BillsTabContent(
    manager: FinanceManager,
    state: FinancePersistedState,
    onAddRecurring: () -> Unit,
) {
    val c = MikaTheme.colors
    val cardsById = remember(state.cards) { state.cards.associateBy { it.id } }
    val df = remember { SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.finance_recurring_heading), style = MikaType.Title, color = c.ink)
            MikaButton(
                text = "+ " + stringResource(R.string.finance_add),
                onClick = onAddRecurring,
                size = ButtonSize.Small,
            )
        }

        if (state.recurringRules.isEmpty()) {
            GroupCard {
                Box(modifier = Modifier.fillMaxWidth().padding(22.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.finance_recurring_empty), style = MikaType.Caption, color = c.ink3)
                }
            }
        } else {
            val salaryRules = state.recurringRules.filter { it.type == TxType.Payment }
            val billRules = state.recurringRules.filter { it.type != TxType.Payment }

            if (salaryRules.isNotEmpty()) {
                GroupLabel(stringResource(R.string.finance_recurring_salary))
                salaryRules.forEach { rule ->
                    RecurringRuleCard(
                        rule = rule,
                        cardName = cardsById[rule.cardId]?.name ?: "",
                        hide = state.hideBalances,
                        nextLabel = df.format(Date(rule.nextDueAtMs)),
                        onToggle = { enabled -> manager.store.upsertRecurring(rule.copy(enabled = enabled)) },
                        onDelete = { manager.store.deleteRecurring(rule.id) },
                    )
                }
            }
            if (billRules.isNotEmpty()) {
                GroupLabel(stringResource(R.string.finance_recurring_bill))
                billRules.forEach { rule ->
                    RecurringRuleCard(
                        rule = rule,
                        cardName = cardsById[rule.cardId]?.name ?: "",
                        hide = state.hideBalances,
                        nextLabel = df.format(Date(rule.nextDueAtMs)),
                        onToggle = { enabled -> manager.store.upsertRecurring(rule.copy(enabled = enabled)) },
                        onDelete = { manager.store.deleteRecurring(rule.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RecurringRuleCard(
    rule: com.wangzan101.mika.finance.RecurringRule,
    cardName: String,
    hide: Boolean,
    nextLabel: String,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val c = MikaTheme.colors
    val isSalary = rule.type == TxType.Payment
    val freqText = when (rule.frequency) {
        RepeatFrequency.Daily -> "Daily"
        RepeatFrequency.Weekly -> "Weekly"
        RepeatFrequency.Monthly -> "Monthly"
        RepeatFrequency.Yearly -> "Yearly"
        RepeatFrequency.None -> "Once"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(c.surface)
            .border(0.75.dp, c.hair, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(rule.title, style = MikaType.BodyStrong, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "$freqText • ${cardName.ifEmpty { rule.category }} • $nextLabel",
                style = MikaType.Caption,
                color = c.ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (hide) "••••" else CurrencyCatalog.format(rule.amount, rule.currencyCode),
                style = MikaType.Label,
                color = if (isSalary) c.ok else c.bad,
            )
        }
        MikaSwitch(checked = rule.enabled, onCheckedChange = onToggle)
        Icon(
            MikaIcons.Trash,
            contentDescription = stringResource(R.string.downloads_delete),
            tint = c.bad,
            modifier = Modifier
                .size(20.dp)
                .clickable(onClick = onDelete),
        )
    }
}

@Composable
internal fun SwipeableTransactionRow(
    tx: FinanceTransaction,
    cardName: String,
    isPositive: Boolean,
    hideBalances: Boolean,
    onTap: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = MikaTheme.colors
    val maxRevealPx = with(LocalDensity.current) { 124.dp.toPx() }
    var offsetX by remember(tx.id) { mutableFloatStateOf(0f) }
    val df = remember { SimpleDateFormat("EEE, MMM d", Locale.ENGLISH) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(18.dp))
            .background(c.fill),
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 50.dp, height = 44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.accentSoft)
                    .clickable {
                        offsetX = 0f
                        onEdit()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(MikaIcons.Edit, contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp))
            }
            Box(
                modifier = Modifier
                    .size(width = 50.dp, height = 44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.badSoft)
                    .clickable {
                        offsetX = 0f
                        onDelete()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(MikaIcons.Trash, contentDescription = null, tint = c.bad, modifier = Modifier.size(18.dp))
            }
        }

        Row(
            modifier = Modifier
                .offset { IntOffset(offsetX.roundToInt(), 0) }
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(c.surface)
                .border(0.75.dp, c.hair, RoundedCornerShape(18.dp))
                .pointerInput(tx.id, maxRevealPx) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            offsetX = (offsetX + dragAmount).coerceIn(-maxRevealPx, 0f)
                        },
                        onDragEnd = { offsetX = if (offsetX < -maxRevealPx * 0.4f) -maxRevealPx else 0f },
                        onDragCancel = { offsetX = if (offsetX < -maxRevealPx * 0.4f) -maxRevealPx else 0f },
                    )
                }
                .clickable {
                    if (offsetX < -10f) offsetX = 0f else onTap()
                }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val toneBg = if (tx.pending) c.warnSoft else if (isPositive) c.okSoft else c.fill
            val toneTint = if (tx.pending) c.warn else if (isPositive) c.ok else c.ink2
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(toneBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = when (tx.type) {
                        TxType.Transfer -> MikaIcons.SwapVert
                        TxType.Payment -> MikaIcons.Down
                        TxType.Charge -> MikaIcons.ShoppingCart
                    },
                    contentDescription = null,
                    tint = toneTint,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = tx.merchantOrNote.ifEmpty { tx.category },
                    style = MikaType.BodyStrong,
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(
                        df.format(Date(tx.timestampMs)),
                        tx.category,
                        cardName.takeIf { it.isNotEmpty() },
                        if (tx.pending) "Pending" else null,
                    ).joinToString(" • "),
                    style = MikaType.Caption,
                    color = c.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = if (hideBalances) "••••" else CurrencyCatalog.format(
                    amount = if (tx.type == TxType.Transfer) tx.amount else if (isPositive) tx.amount else -tx.amount,
                    code = tx.currencyCode,
                    includeSymbol = false,
                    signed = tx.type != TxType.Transfer,
                ),
                style = MikaType.BodyStrong,
                color = if (tx.type == TxType.Transfer) c.ink else if (isPositive) c.ok else c.bad,
            )
        }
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
