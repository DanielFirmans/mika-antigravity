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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.animateFloatAsState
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
import com.wangzan101.mika.finance.CardKind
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
import com.wangzan101.mika.ui.components.FinanceNumType
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaDropdownDivider
import com.wangzan101.mika.ui.components.MikaDropdownItem
import com.wangzan101.mika.ui.components.MikaDropdownMenu
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.mikaPressClickable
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

private enum class WalletSortMode(val label: String) {
    Custom("Custom Order"),
    BalanceHigh("Balance High"),
    BalanceLow("Balance Low"),
    Name("Name A–Z"),
}

private enum class AssetSortMode(val label: String) {
    Value("Highest Value"),
    PnlPct("PnL %"),
    Name("Name A–Z"),
}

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
    var showStatsSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    var showAssetSheet by remember { mutableStateOf(false) }
    var editingAsset by remember { mutableStateOf<PortfolioAsset?>(null) }
    var assetSheetManualMode by remember { mutableStateOf(false) }

    var showWishlistView by remember { mutableStateOf(false) }
    var showAddWishlist by remember { mutableStateOf(false) }
    var buyWishlistTarget by remember { mutableStateOf<WishlistItem?>(null) }
    var refreshingMarket by remember { mutableStateOf(false) }

    var walletKindFilter by remember { mutableStateOf<CardKind?>(null) }
    var walletGroupByType by remember { mutableStateOf(false) }
    var walletSortMode by remember { mutableStateOf(WalletSortMode.Custom) }
    var showReorderCards by remember { mutableStateOf(false) }
    var assetGroupFilter by remember { mutableStateOf<String?>(null) }
    var assetSortMode by remember { mutableStateOf(AssetSortMode.Value) }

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

    val backupPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
                if (raw.isNullOrBlank()) {
                    Toast.makeText(context, "Could not read selected backup file", Toast.LENGTH_SHORT).show()
                } else {
                    val res = manager.importBackup(raw)
                    Toast.makeText(
                        context,
                        "Imported ${res.format}: ${res.cardsAdded} cards, ${res.transactionsAdded} tx, ${res.assetsAdded} assets",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    fun launchBackupPicker() {
        backupPicker.launch(arrayOf("application/json", "text/csv", "text/comma-separated-values", "text/plain", "*/*"))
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

    CompositionLocalProvider(LocalFinanceCategoryDefs provides state.categoryDefs) {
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
                    walletKindFilter = walletKindFilter,
                    walletGroupByType = walletGroupByType,
                    walletSortMode = walletSortMode,
                    assetGroupFilter = assetGroupFilter,
                    assetCategories = state.assetCategories,
                    assetSortMode = assetSortMode,
                    onBack = onBack,
                    onSetWalletKindFilter = { walletKindFilter = it },
                    onToggleWalletGroupByType = { walletGroupByType = !walletGroupByType },
                    onSetWalletSortMode = { walletSortMode = it },
                    onOpenReorderCards = { showReorderCards = true },
                    onTogglePortfolioFilter = { showPortfolioOnly = !showPortfolioOnly },
                    onSetAssetGroupFilter = { assetGroupFilter = it },
                    onSetAssetSortMode = { assetSortMode = it },
                    onImportBackup = ::launchBackupPicker,
                    onRefreshPrices = ::triggerRefreshPrices,
                    onOpenSettings = { showSettingsSheet = true },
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
                        kindFilter = walletKindFilter,
                        groupByType = walletGroupByType,
                        sortMode = walletSortMode,
                        onToggleHide = { manager.store.setHideBalances(!state.hideBalances) },
                        onOpenCard = { card -> openedCardId = card.id },
                        onAddCard = { creatingCard = true },
                        onImportBackup = ::launchBackupPicker,
                        onTransfer = { showTransferSheet = true },
                    )
                    FinanceDockTab.Assets -> {
                        val rates = state.fxRatesToIdr
                        val displayAssets = remember(state.assets, assetGroupFilter, assetSortMode, rates) {
                            val filtered = if (assetGroupFilter == null) state.assets
                            else state.assets.filter { it.categoryGroup.equals(assetGroupFilter, ignoreCase = true) }
                            when (assetSortMode) {
                                AssetSortMode.Value -> filtered.sortedByDescending { it.currentValueIdr(rates) }
                                AssetSortMode.PnlPct -> filtered.sortedByDescending { it.unrealizedPnLPct(rates) }
                                AssetSortMode.Name -> filtered.sortedBy { it.symbol.lowercase(Locale.ROOT) }
                            }
                        }
                        FinanceAssetsTab(
                            state = if (displayAssets === state.assets) state else state.copy(assets = displayAssets),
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
                    }
                    FinanceDockTab.Spending -> SpendingTabContent(
                        state = state,
                        overview = overview,
                        year = selectedYear,
                        monthZeroBased = selectedMonth,
                        onAddTx = ::openNewTxSheet,
                        onOpenStats = { showStatsSheet = true },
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
        CardEditorSheet(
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

    if (showStatsSheet) {
        FinanceStatisticsSheet(
            manager = manager,
            state = state,
            initialYear = selectedYear,
            initialMonthZeroBased = selectedMonth,
            onEditBudget = { showBudgetSheet = true },
            onDismiss = { showStatsSheet = false },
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
            onImportBackup = ::launchBackupPicker,
            onExportJson = {
                val jsonBackup = manager.exportJsonBackup()
                context.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("Mika Finance JSON", jsonBackup))
                Toast.makeText(context, "JSON backup copied to clipboard", Toast.LENGTH_SHORT).show()
            },
        )
    }

    if (showReorderCards) {
        ReorderCardsSheet(
            cards = state.cards,
            onSaveOrder = { orderedIds ->
                manager.store.reorderCards(orderedIds)
                showReorderCards = false
            },
            onDismiss = { showReorderCards = false },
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
}

@Composable
private fun FinanceTopBar(
    activeTab: FinanceDockTab,
    showPortfolioOnly: Boolean,
    monthLabel: String,
    hideBalances: Boolean,
    walletKindFilter: CardKind?,
    walletGroupByType: Boolean,
    walletSortMode: WalletSortMode,
    assetGroupFilter: String?,
    assetCategories: List<String>,
    assetSortMode: AssetSortMode,
    onBack: () -> Unit,
    onSetWalletKindFilter: (CardKind?) -> Unit,
    onToggleWalletGroupByType: () -> Unit,
    onSetWalletSortMode: (WalletSortMode) -> Unit,
    onOpenReorderCards: () -> Unit,
    onTogglePortfolioFilter: () -> Unit,
    onSetAssetGroupFilter: (String?) -> Unit,
    onSetAssetSortMode: (AssetSortMode) -> Unit,
    onImportBackup: () -> Unit,
    onRefreshPrices: () -> Unit,
    onOpenSettings: () -> Unit,
    onStepMonth: (Int) -> Unit,
    onToggleHide: () -> Unit,
) {
    val c = MikaTheme.colors
    var headerMenuOpen by remember(activeTab) { mutableStateOf(false) }
    val titleText = when (activeTab) {
        FinanceDockTab.Overview -> stringResource(R.string.finance_tab_overview)
        FinanceDockTab.Wallet -> walletKindFilter?.let {
            when (it) {
                CardKind.Credit -> "Credit"
                CardKind.Debit -> "Debit"
                CardKind.EWallet -> "E-wallet"
                CardKind.Cash -> "Cash"
                CardKind.Savings -> "Savings"
            }
        } ?: stringResource(R.string.finance_tab_cards)
        FinanceDockTab.Assets -> assetGroupFilter
            ?: if (showPortfolioOnly) stringResource(R.string.finance_view_asset) else stringResource(R.string.finance_tab_assets)
        FinanceDockTab.Spending -> stringResource(R.string.finance_tab_spending)
        FinanceDockTab.Bills -> stringResource(R.string.finance_tab_bills)
    }
    val hasHeaderMenu = activeTab == FinanceDockTab.Overview ||
        activeTab == FinanceDockTab.Wallet ||
        activeTab == FinanceDockTab.Assets
    val chevronRot by animateFloatAsState(
        targetValue = if (headerMenuOpen) 180f else 0f,
        label = "header-chevron",
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .mikaPressClickable(clipShape = CircleShape, onClick = onBack)
                    .clip(CircleShape)
                    .background(c.surface)
                    .border(0.75.dp, c.hair, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(MikaIcons.Back, contentDescription = null, tint = c.ink, modifier = Modifier.size(18.dp))
            }
            Box {
                Row(
                    modifier = Modifier
                        .mikaPressClickable(enabled = hasHeaderMenu, clipShape = RoundedCornerShape(10.dp)) {
                            headerMenuOpen = true
                        }
                        .clip(RoundedCornerShape(10.dp))
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = titleText,
                        style = MikaType.LargeTitle.copy(fontWeight = FontWeight.Bold),
                        color = c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (hasHeaderMenu) {
                        Icon(
                            MikaIcons.ChevronDown,
                            contentDescription = null,
                            tint = c.ink2,
                            modifier = Modifier.size(16.dp).rotate(chevronRot),
                        )
                    }
                }
                if (hasHeaderMenu) {
                    MikaDropdownMenu(expanded = headerMenuOpen, onDismissRequest = { headerMenuOpen = false }) {
                        when (activeTab) {
                            FinanceDockTab.Wallet -> {
                                MikaDropdownItem("All Cards", onClick = {
                                    onSetWalletKindFilter(null); headerMenuOpen = false
                                }, icon = MikaIcons.Layers, selected = walletKindFilter == null)
                                MikaDropdownItem("Credit", onClick = {
                                    onSetWalletKindFilter(CardKind.Credit); headerMenuOpen = false
                                }, icon = MikaIcons.CreditCard, selected = walletKindFilter == CardKind.Credit)
                                MikaDropdownItem("Debit", onClick = {
                                    onSetWalletKindFilter(CardKind.Debit); headerMenuOpen = false
                                }, icon = MikaIcons.CreditCard, selected = walletKindFilter == CardKind.Debit)
                                MikaDropdownItem("E-wallet", onClick = {
                                    onSetWalletKindFilter(CardKind.EWallet); headerMenuOpen = false
                                }, icon = MikaIcons.Wallet, selected = walletKindFilter == CardKind.EWallet)
                                MikaDropdownItem("Cash & Savings", onClick = {
                                    onSetWalletKindFilter(CardKind.Cash); headerMenuOpen = false
                                }, icon = MikaIcons.Coins, selected = walletKindFilter == CardKind.Cash)
                                MikaDropdownDivider()
                                MikaDropdownItem("Group by Type", onClick = {
                                    onToggleWalletGroupByType(); headerMenuOpen = false
                                }, icon = MikaIcons.Apps, selected = walletGroupByType)
                                WalletSortMode.entries.forEach { mode ->
                                    MikaDropdownItem(
                                        label = "Sort: ${mode.label}",
                                        onClick = {
                                            onSetWalletSortMode(mode); headerMenuOpen = false
                                        },
                                        icon = MikaIcons.SortArrows,
                                        selected = walletSortMode == mode,
                                    )
                                }
                                MikaDropdownDivider()
                                MikaDropdownItem("Reorder Cards", onClick = {
                                    headerMenuOpen = false; onOpenReorderCards()
                                }, icon = MikaIcons.Reorder)
                            }
                            FinanceDockTab.Overview -> {
                                MikaDropdownItem("Import Backup (Worthful / JSON / CSV)", onClick = {
                                    headerMenuOpen = false; onImportBackup()
                                }, icon = MikaIcons.Upload)
                                MikaDropdownItem("Refresh Live Prices", onClick = {
                                    headerMenuOpen = false; onRefreshPrices()
                                }, icon = MikaIcons.Refresh)
                                MikaDropdownItem(
                                    label = if (hideBalances) "Show Balances" else "Hide Balances",
                                    onClick = {
                                        headerMenuOpen = false; onToggleHide()
                                    },
                                    icon = if (hideBalances) MikaIcons.Eye else MikaIcons.EyeOff,
                                )
                                MikaDropdownDivider()
                                MikaDropdownItem("Finance Settings", onClick = {
                                    headerMenuOpen = false; onOpenSettings()
                                }, icon = MikaIcons.Gear)
                            }
                            FinanceDockTab.Assets -> {
                                MikaDropdownItem(
                                    label = if (showPortfolioOnly) "Show All Assets & Cash" else "Focus Portfolio Only",
                                    onClick = {
                                        headerMenuOpen = false; onTogglePortfolioFilter()
                                    },
                                    icon = MikaIcons.TrendingUp,
                                    selected = showPortfolioOnly,
                                )
                                if (assetCategories.isNotEmpty()) {
                                    MikaDropdownDivider()
                                    MikaDropdownItem("All Asset Groups", onClick = {
                                        headerMenuOpen = false; onSetAssetGroupFilter(null)
                                    }, icon = MikaIcons.Layers, selected = assetGroupFilter == null)
                                    assetCategories.forEach { grp ->
                                        MikaDropdownItem(grp, onClick = {
                                            headerMenuOpen = false; onSetAssetGroupFilter(grp)
                                        }, icon = MikaIcons.Tag, selected = assetGroupFilter == grp)
                                    }
                                }
                                MikaDropdownDivider()
                                AssetSortMode.entries.forEach { mode ->
                                    MikaDropdownItem("Sort: ${mode.label}", onClick = {
                                        headerMenuOpen = false; onSetAssetSortMode(mode)
                                    }, icon = MikaIcons.SortArrows, selected = assetSortMode == mode)
                                }
                                MikaDropdownDivider()
                                MikaDropdownItem("Refresh Live Prices", onClick = {
                                    headerMenuOpen = false; onRefreshPrices()
                                }, icon = MikaIcons.Refresh)
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MonthSelectorPill(monthLabel = monthLabel, onPrev = { onStepMonth(-1) }, onNext = { onStepMonth(+1) })
            if (activeTab != FinanceDockTab.Wallet) {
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
    kindFilter: CardKind?,
    groupByType: Boolean,
    sortMode: WalletSortMode,
    onToggleHide: () -> Unit,
    onOpenCard: (WalletCard) -> Unit,
    onAddCard: () -> Unit,
    onImportBackup: () -> Unit,
    onTransfer: () -> Unit,
) {
    val c = MikaTheme.colors
    val hide = state.hideBalances
    fun fmt(v: Double) = if (hide) "••••" else CurrencyCatalog.formatClean(v, overview.baseCurrency, overview.baseCurrency)

    val displayCards = remember(state.cards, kindFilter, sortMode, state.fxRatesToIdr, overview.baseCurrency) {
        val baseFiltered = when (kindFilter) {
            null -> state.cards
            CardKind.Cash -> state.cards.filter { it.kind == CardKind.Cash || it.kind == CardKind.Savings }
            else -> state.cards.filter { it.kind == kindFilter }
        }
        when (sortMode) {
            WalletSortMode.Custom -> baseFiltered
            WalletSortMode.BalanceHigh -> baseFiltered.sortedByDescending {
                CurrencyCatalog.convert(it.balance, it.currencyCode, overview.baseCurrency, state.fxRatesToIdr)
            }
            WalletSortMode.BalanceLow -> baseFiltered.sortedBy {
                CurrencyCatalog.convert(it.balance, it.currencyCode, overview.baseCurrency, state.fxRatesToIdr)
            }
            WalletSortMode.Name -> baseFiltered.sortedBy { it.name.lowercase(Locale.ROOT) }
        }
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
                Text(fmt(overview.totalCashBalanceBase), style = FinanceNumType.Hero, color = c.ink)
                Box(modifier = Modifier.fillMaxWidth().height(0.6.dp).background(c.hair))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.finance_start_of_month), style = MikaType.Caption, color = c.ink3)
                    Text(fmt(overview.startOfMonthBase), style = FinanceNumType.Body, color = c.ink)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.finance_money_in), style = MikaType.Caption, color = c.ink3)
                    Text(fmt(overview.moneyInBase), style = FinanceNumType.Body, color = c.ok)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${stringResource(R.string.finance_used_this_month)} (${overview.usedPctOfAvailable}%)", style = MikaType.Caption, color = c.ink3)
                    Text(fmt(overview.spentThisMonthBase), style = FinanceNumType.Body, color = c.ink)
                }
            }
        }

        // Sleek full-width Worthful-style Transfer action bar (+ Add Card lives in bottom + menu)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .mikaPressClickable(clipShape = RoundedCornerShape(16.dp), onClick = onTransfer)
                .clip(RoundedCornerShape(16.dp))
                .background(c.surface)
                .border(0.75.dp, c.hair, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(MikaIcons.SwapVert, contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.finance_transfer_short), style = MikaType.BodyStrong, color = c.ink)
            }
            Icon(MikaIcons.ChevronRight, contentDescription = null, tint = c.ink3, modifier = Modifier.size(16.dp))
        }

        if (state.pendingReviews.isNotEmpty()) {
            PendingReviewsCard(manager = manager, state = state, hide = hide)
        }

        // Apple-Wallet / Worthful style overlapping card stack (1.586:1 landscape proportions)
        val overlapDp = 68.dp
        if (state.cards.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(c.surface)
                    .border(0.75.dp, c.hair, RoundedCornerShape(22.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(MikaIcons.CreditCard, contentDescription = null, tint = c.ink3, modifier = Modifier.size(28.dp))
                Text(stringResource(R.string.finance_no_cards_yet), style = MikaType.BodyStrong, color = c.ink)
                Text("Add a card from our High-Tier Global Gallery or restore from a Worthful / JSON / CSV backup.", style = MikaType.Caption, color = c.ink3)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MikaButton(text = "+ " + stringResource(R.string.finance_add_card), onClick = onAddCard, modifier = Modifier.weight(1f))
                    MikaButton(text = "Import Backup", onClick = onImportBackup, kind = ButtonKind.Secondary, modifier = Modifier.weight(1f))
                }
            }
        } else if (groupByType) {
            displayCards.groupBy { it.kind }.forEach { (k, groupCards) ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(k.name, style = MikaType.Label, color = c.ink)
                    Text("${groupCards.size} cards", style = MikaType.Caption, color = c.ink3)
                }
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val cardHeightDp = maxWidth / 1.586f
                    val stackHeightDp = cardHeightDp + overlapDp * (groupCards.size - 1).coerceAtLeast(0)
                    Box(modifier = Modifier.fillMaxWidth().height(stackHeightDp)) {
                        groupCards.forEachIndexed { idx, card ->
                            WalletCardGraphic(
                                card = card,
                                hideBalances = hide,
                                showTopRightBalancePill = true,
                                baseCurrency = state.baseCurrency,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .offset(y = overlapDp * idx)
                                    .mikaPressClickable(clipShape = RoundedCornerShape(18.dp)) { onOpenCard(card) },
                            )
                        }
                    }
                }
            }
        } else if (displayCards.isNotEmpty()) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val cardHeightDp = maxWidth / 1.586f
                val stackHeightDp = cardHeightDp + overlapDp * (displayCards.size - 1).coerceAtLeast(0)
                Box(modifier = Modifier.fillMaxWidth().height(stackHeightDp)) {
                    displayCards.forEachIndexed { idx, card ->
                        WalletCardGraphic(
                            card = card,
                            hideBalances = hide,
                            showTopRightBalancePill = true,
                            baseCurrency = state.baseCurrency,
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset(y = overlapDp * idx)
                                .mikaPressClickable(clipShape = RoundedCornerShape(18.dp)) { onOpenCard(card) },
                        )
                    }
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
                            .mikaPressClickable(clipShape = CircleShape) { menuOpen = true }
                            .clip(CircleShape)
                            .background(c.surface)
                            .border(0.75.dp, c.hair, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(MikaIcons.More, contentDescription = null, tint = c.ink, modifier = Modifier.size(18.dp))
                    }
                    MikaDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        MikaDropdownItem("Card Details", onClick = {
                            menuOpen = false
                            infoDialog = "Card: ${card.name}\nType: ${card.kind.name}\nBase: ${card.currencyCode}\nCurrencies: ${(listOf(card.currencyCode) + card.additionalCurrencies).distinct().joinToString(", ")}"
                        }, icon = MikaIcons.Info)
                        MikaDropdownItem("Balance Forecast", onClick = {
                            menuOpen = false
                            val ov = manager.computeOverview(year, monthZeroBased)
                            infoDialog = "Current balance: ${CurrencyCatalog.formatClean(card.balance, card.currencyCode, card.currencyCode, showBaseSymbol = true)}\nEnd-of-month forecast: ${CurrencyCatalog.formatClean(ov.balanceForecastBase, ov.baseCurrency, ov.baseCurrency, showBaseSymbol = true)}"
                        }, icon = MikaIcons.Spark)
                        MikaDropdownItem("Add Currency", onClick = {
                            menuOpen = false
                            showCurrencyPicker = true
                        }, icon = MikaIcons.Globe)
                        MikaDropdownItem("Interest & Fees", onClick = {
                            menuOpen = false
                            infoDialog = "Interest Rate: ${card.interestRatePct ?: 0.0}%\nAnnual Fee: ${CurrencyCatalog.formatClean(card.annualFee ?: 0.0, card.currencyCode, card.currencyCode, showBaseSymbol = true)}"
                        }, icon = MikaIcons.Coins)
                        MikaDropdownItem("Import Statement (CSV)", onClick = {
                            menuOpen = false
                            onImportCsv()
                        }, icon = MikaIcons.Upload)
                        MikaDropdownDivider()
                        MikaDropdownItem("Edit Card", onClick = {
                            menuOpen = false
                            onEditCard()
                        }, icon = MikaIcons.Edit)
                        MikaDropdownItem("Delete Card", onClick = {
                            menuOpen = false
                            onDeleteCard()
                        }, icon = MikaIcons.Trash, tint = c.bad)
                    }
                }
            }
        }

        WalletCardGraphic(card = card, hideBalances = state.hideBalances, baseCurrency = state.baseCurrency)

        GroupCard {
            Column(modifier = Modifier.fillMaxWidth().padding(MikaSpace.S16), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.finance_balance_label), style = MikaType.Caption, color = c.ink2)
                Text(
                    text = if (state.hideBalances) "••••" else CurrencyCatalog.formatClean(card.balance, card.currencyCode, card.currencyCode),
                    style = FinanceNumType.Hero,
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
                    Text(CurrencyCatalog.formatClean(stats.startOfMonth, card.currencyCode, card.currencyCode), style = FinanceNumType.Body, color = c.ink)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.finance_money_in), style = MikaType.Caption, color = c.ink3)
                    Text(CurrencyCatalog.formatClean(stats.moneyIn, card.currencyCode, card.currencyCode), style = FinanceNumType.Body, color = c.ok)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.finance_used_this_month), style = MikaType.Caption, color = c.ink3)
                    Text(CurrencyCatalog.formatClean(stats.usedThisMonth, card.currencyCode, card.currencyCode), style = FinanceNumType.Body, color = c.ink)
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MikaButton(
                text = stringResource(R.string.finance_transfer_short),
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
            CategoryIconBadge(category = tx.category, txType = tx.type, pending = tx.pending, size = 36.dp)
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
                text = if (hideBalances) "••••" else CurrencyCatalog.formatClean(
                    amount = if (tx.type == TxType.Transfer) tx.amount else if (isPositive) tx.amount else -tx.amount,
                    code = tx.currencyCode,
                    baseCurrency = tx.currencyCode,
                    signed = tx.type != TxType.Transfer,
                ),
                style = FinanceNumType.Body,
                color = if (tx.type == TxType.Transfer) c.ink else if (isPositive) c.ok else c.bad,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReorderCardsSheet(
    cards: List<WalletCard>,
    onSaveOrder: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    var ordered by remember(cards) { mutableStateOf(cards) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleSheetIconButton(MikaIcons.Close, onClick = onDismiss)
                Text("Reorder Cards", style = MikaType.Title, color = c.ink)
                CircleSheetIconButton(
                    icon = MikaIcons.Check,
                    highlighted = true,
                    onClick = { onSaveOrder(ordered.map { it.id }) },
                )
            }
            ordered.forEachIndexed { idx, card ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.fill)
                        .border(0.75.dp, c.hair, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    WalletCardThumb(card)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(card.name, style = MikaType.BodyStrong, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${card.kind.name} · ${card.currencyCode}", style = MikaType.Caption, color = c.ink3)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(c.surface)
                                .clickable(enabled = idx > 0) {
                                    val mutable = ordered.toMutableList()
                                    val moved = mutable.removeAt(idx)
                                    mutable.add(idx - 1, moved)
                                    ordered = mutable
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(MikaIcons.ChevronUp, contentDescription = null, tint = if (idx > 0) c.ink else c.ink3.copy(alpha = 0.35f), modifier = Modifier.size(16.dp))
                        }
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(c.surface)
                                .clickable(enabled = idx < ordered.lastIndex) {
                                    val mutable = ordered.toMutableList()
                                    val moved = mutable.removeAt(idx)
                                    mutable.add(idx + 1, moved)
                                    ordered = mutable
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(MikaIcons.ChevronDown, contentDescription = null, tint = if (idx < ordered.lastIndex) c.ink else c.ink3.copy(alpha = 0.35f), modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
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
