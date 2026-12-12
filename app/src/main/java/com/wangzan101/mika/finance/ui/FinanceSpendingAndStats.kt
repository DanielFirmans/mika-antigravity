package com.wangzan101.mika.finance.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import com.wangzan101.mika.ui.components.FinanceNumType
import com.wangzan101.mika.ui.components.mikaPressClickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.R
import com.wangzan101.mika.finance.CardKind
import com.wangzan101.mika.finance.CurrencyCatalog
import com.wangzan101.mika.finance.FinanceManager
import com.wangzan101.mika.finance.FinanceOverviewSummary
import com.wangzan101.mika.finance.FinancePersistedState
import com.wangzan101.mika.finance.FinanceTransaction
import com.wangzan101.mika.finance.TxType
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class SpendingFilterType { All, Expenses, Income, Transfers }

/**
 * Screenshot-faithful Spending view:
 * - Header filter & Statistics pie button capsule
 * - 3-Month Spending Heatmap Calendar (`Mon..Sun`, today indicator dot)
 * - `Total expenses | Total income` card
 * - `Today | Daily average | vs <prevMonth>` 3-column metrics card
 * - Date-grouped transaction list with daily net subtotals & category icon badges
 */
@Composable
internal fun SpendingTabContent(
    state: FinancePersistedState,
    overview: FinanceOverviewSummary,
    year: Int,
    monthZeroBased: Int,
    onAddTx: () -> Unit,
    onOpenStats: () -> Unit,
    onInspectTx: (FinanceTransaction) -> Unit,
    onEditTx: (FinanceTransaction) -> Unit,
    onDeleteTx: (FinanceTransaction) -> Unit,
) {
    val c = MikaTheme.colors
    val hide = state.hideBalances
    val rates = state.fxRatesToIdr
    val base = overview.baseCurrency
    fun fmt(v: Double) = if (hide) "••••" else CurrencyCatalog.formatClean(v, base, base)
    fun fmtSigned(v: Double) = if (hide) "••••" else CurrencyCatalog.formatClean(v, base, base, signed = true)

    var showFilters by remember { mutableStateOf(false) }
    var filterType by remember { mutableStateOf(SpendingFilterType.All) }
    var filterCategory by remember { mutableStateOf<String?>(null) }

    val (monthStart, monthEnd) = remember(year, monthZeroBased) {
        FinanceManager.monthBounds(year, monthZeroBased)
    }
    val allMonthTx = remember(state.transactions, monthStart, monthEnd) {
        state.transactions.filter { it.timestampMs in monthStart until monthEnd }.sortedByDescending { it.timestampMs }
    }
    val filteredTx = remember(allMonthTx, filterType, filterCategory) {
        allMonthTx.filter { tx ->
            val matchesType = when (filterType) {
                SpendingFilterType.All -> true
                SpendingFilterType.Expenses -> tx.type == TxType.Charge
                SpendingFilterType.Income -> tx.type == TxType.Payment
                SpendingFilterType.Transfers -> tx.type == TxType.Transfer
            }
            val matchesCat = filterCategory == null || tx.category.equals(filterCategory, ignoreCase = true)
            matchesType && matchesCat
        }
    }

    val totalExpenses = remember(allMonthTx, base, rates) {
        allMonthTx.filter { it.type == TxType.Charge && !it.pending && !it.excludeFromReports && !it.reimbursed }
            .sumOf { CurrencyCatalog.convert(it.amount + it.adminFee, it.currencyCode, base, rates) }
    }
    val totalIncome = remember(allMonthTx, base, rates) {
        allMonthTx.filter { it.type == TxType.Payment && !it.pending && !it.excludeFromReports }
            .sumOf { CurrencyCatalog.convert(it.amount - it.adminFee, it.currencyCode, base, rates) }
    }

    val nowCal = remember { Calendar.getInstance() }
    val todayDayKey = nowCal.get(Calendar.YEAR) * 1000 + nowCal.get(Calendar.DAY_OF_YEAR)
    val todayTx = remember(allMonthTx, todayDayKey) {
        val cal = Calendar.getInstance()
        allMonthTx.filter {
            cal.timeInMillis = it.timestampMs
            cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR) == todayDayKey
        }
    }
    val todaySpent = remember(todayTx, base, rates) {
        todayTx.filter { it.type == TxType.Charge && !it.pending }
            .sumOf { CurrencyCatalog.convert(it.amount + it.adminFee, it.currencyCode, base, rates) }
    }

    val daysElapsed = remember(year, monthZeroBased) {
        val isCurrentMonth = year == nowCal.get(Calendar.YEAR) && monthZeroBased == nowCal.get(Calendar.MONTH)
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
        }
        if (isCurrentMonth) nowCal.get(Calendar.DAY_OF_MONTH).coerceAtLeast(1)
        else cal.getActualMaximum(Calendar.DAY_OF_MONTH).coerceAtLeast(1)
    }
    val dailyAverage = totalExpenses / daysElapsed.toDouble()

    val prevCal = remember(year, monthZeroBased) {
        Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            add(Calendar.MONTH, -1)
        }
    }
    val prevShortMonth = remember(prevCal) {
        DateFormatSymbols(Locale.ENGLISH).shortMonths.getOrElse(prevCal.get(Calendar.MONTH)) { "" }
    }
    val prevSamePeriodSpent = remember(state.transactions, prevCal, daysElapsed, base, rates) {
        val (pStart, pEnd) = FinanceManager.monthBounds(prevCal.get(Calendar.YEAR), prevCal.get(Calendar.MONTH))
        val cDay = Calendar.getInstance()
        state.transactions.filter {
            it.timestampMs in pStart until pEnd &&
                it.type == TxType.Charge && !it.pending && !it.excludeFromReports && !it.reimbursed &&
                run {
                    cDay.timeInMillis = it.timestampMs
                    cDay.get(Calendar.DAY_OF_MONTH) <= daysElapsed
                }
        }.sumOf { CurrencyCatalog.convert(it.amount + it.adminFee, it.currencyCode, base, rates) }
    }
    val vsPrevPct = if (prevSamePeriodSpent > 0.0) {
        ((totalExpenses - prevSamePeriodSpent) / prevSamePeriodSpent) * 100.0
    } else 0.0

    val monthShort = remember(monthZeroBased) {
        DateFormatSymbols(Locale.ENGLISH).shortMonths.getOrElse(monthZeroBased) { "" }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Control capsule header matching screenshot: All filter dropdown + Filter toggle + Pie stats icon
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "+ ${stringResource(R.string.finance_add_tx_title)}",
                style = MikaType.Label,
                color = c.accent,
                modifier = Modifier
                    .clip(MikaShapes.Pill)
                    .background(c.accentSoft)
                    .clickable(onClick = onAddTx)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
            Row(
                modifier = Modifier
                    .clip(MikaShapes.Pill)
                    .background(c.surface)
                    .border(0.8.dp, c.hair, MikaShapes.Pill)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable {
                        filterType = when (filterType) {
                            SpendingFilterType.All -> SpendingFilterType.Expenses
                            SpendingFilterType.Expenses -> SpendingFilterType.Income
                            SpendingFilterType.Income -> SpendingFilterType.Transfers
                            SpendingFilterType.Transfers -> SpendingFilterType.All
                        }
                    },
                ) {
                    Text("$monthShort $year", style = MikaType.Micro.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(filterCategory ?: filterType.name, style = MikaType.Micro, color = c.ink3)
                        Icon(MikaIcons.ChevronDown, contentDescription = null, tint = c.ink3, modifier = Modifier.size(11.dp))
                    }
                }
                Box(modifier = Modifier.width(0.8.dp).height(20.dp).background(c.hair))
                Icon(
                    imageVector = MikaIcons.Filter,
                    contentDescription = stringResource(R.string.finance_spending_filter),
                    tint = if (showFilters || filterCategory != null || filterType != SpendingFilterType.All) c.accent else c.ink2,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable { showFilters = !showFilters },
                )
                Icon(
                    imageVector = MikaIcons.PieChart,
                    contentDescription = stringResource(R.string.finance_stats_title),
                    tint = c.ink,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable(onClick = onOpenStats),
                )
            }
        }

        if (showFilters) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SpendingFilterType.entries.forEach { t ->
                    OptionalChip(t.name, filterType == t && filterCategory == null) {
                        filterType = t
                        filterCategory = null
                    }
                }
                state.categories.take(8).forEach { cat ->
                    OptionalChip(cat, filterCategory == cat) {
                        filterCategory = if (filterCategory == cat) null else cat
                    }
                }
            }
        }

        // 3-Month Spending Heatmap Calendar
        SpendingThreeMonthHeatmap(
            transactions = state.transactions,
            selectedYear = year,
            selectedMonthZeroBased = monthZeroBased,
            baseCurrency = base,
            rates = rates,
        )

        // Total expenses | Total income Card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(c.surface)
                .border(0.75.dp, c.hair, RoundedCornerShape(20.dp))
                .padding(vertical = 14.dp, horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(MikaIcons.Up, contentDescription = null, tint = c.bad, modifier = Modifier.size(12.dp))
                    Text(stringResource(R.string.finance_total_expenses), style = MikaType.Micro, color = c.ink3)
                }
                Text(fmt(totalExpenses), style = FinanceNumType.Title, color = c.ink)
            }
            Box(modifier = Modifier.width(0.8.dp).height(34.dp).background(c.hair))
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(MikaIcons.Down, contentDescription = null, tint = c.ok, modifier = Modifier.size(12.dp))
                    Text(stringResource(R.string.finance_total_income), style = MikaType.Micro, color = c.ink3)
                }
                Text(fmt(totalIncome), style = FinanceNumType.Title, color = c.ink)
            }
        }

        // Today | Daily average | vs prevMonth
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(c.surface)
                .border(0.75.dp, c.hair, RoundedCornerShape(20.dp))
                .padding(vertical = 14.dp, horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.finance_today_label), style = MikaType.Micro, color = c.ink3)
                Text(fmt(todaySpent), style = MikaType.BodyStrong.copy(fontWeight = FontWeight.Bold), color = c.ink)
                Text("${todayTx.size} ${stringResource(R.string.finance_trx_word)}", style = MikaType.Micro, color = c.ink3)
            }
            Box(modifier = Modifier.width(0.8.dp).height(42.dp).background(c.hair))
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.finance_daily_average), style = MikaType.Micro, color = c.ink3)
                Text(fmt(dailyAverage), style = MikaType.BodyStrong.copy(fontWeight = FontWeight.Bold), color = c.ink)
                Text(stringResource(R.string.finance_over_days, daysElapsed), style = MikaType.Micro, color = c.ink3)
            }
            Box(modifier = Modifier.width(0.8.dp).height(42.dp).background(c.hair))
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("vs $prevShortMonth", style = MikaType.Micro, color = c.ink3)
                val down = vsPrevPct <= 0.0
                val isDark = c.bg.red < 0.2f && c.bg.green < 0.2f
                val badgeBg = when {
                    down && isDark -> Color(0xFF153823)
                    down -> Color(0xFFDCFCE7)
                    isDark -> Color(0xFF3E1D21)
                    else -> Color(0xFFFEE2E2)
                }
                val badgeInk = if (down) Color(0xFF4ADE80) else Color(0xFFF87171)
                if (prevSamePeriodSpent > 0.0) {
                    Row(
                        modifier = Modifier
                            .clip(MikaShapes.Pill)
                            .background(badgeBg)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(if (down) MikaIcons.Down else MikaIcons.Up, contentDescription = null, tint = badgeInk, modifier = Modifier.size(10.dp))
                        Text(String.format(Locale.US, "%.1f%%", abs(vsPrevPct)), style = FinanceNumType.Badge, color = badgeInk)
                    }
                } else {
                    Text(
                        text = "—",
                        style = FinanceNumType.Badge,
                        color = c.ink3,
                        modifier = Modifier
                            .clip(MikaShapes.Pill)
                            .background(c.fill)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Text(stringResource(R.string.finance_same_days, daysElapsed), style = MikaType.Micro, color = c.ink3)
            }
        }

        // Date-grouped transactions list
        if (filteredTx.isEmpty()) {
            GroupCard {
                Box(modifier = Modifier.fillMaxWidth().padding(22.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.finance_no_tx_yet), style = MikaType.Caption, color = c.ink3)
                }
            }
        } else {
            val cardsById = remember(state.cards) { state.cards.associateBy { it.id } }
            val dayFmt = remember { SimpleDateFormat("EEE, MMM d", Locale.ENGLISH) }
            val yesterdayDayKey = remember {
                Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }.let {
                    it.get(Calendar.YEAR) * 1000 + it.get(Calendar.DAY_OF_YEAR)
                }
            }
            val grouped = remember(filteredTx) {
                val cal = Calendar.getInstance()
                val map = LinkedHashMap<String, MutableList<FinanceTransaction>>()
                for (tx in filteredTx) {
                    cal.timeInMillis = tx.timestampMs
                    val dk = cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
                    val label = when (dk) {
                        todayDayKey -> "Today"
                        yesterdayDayKey -> "Yesterday"
                        else -> dayFmt.format(Date(tx.timestampMs))
                    }
                    map.getOrPut(label) { mutableListOf() }.add(tx)
                }
                map
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                grouped.forEach { (dateLabel, txs) ->
                    val dailyNet = txs.filter { !it.pending }.sumOf { tx ->
                        val amt = CurrencyCatalog.convert(tx.amount + tx.adminFee, tx.currencyCode, base, rates)
                        when (tx.type) {
                            TxType.Payment -> amt
                            TxType.Charge -> -amt
                            TxType.Transfer -> 0.0
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(dateLabel, style = MikaType.Label, color = c.ink2)
                            if (dailyNet != 0.0) {
                                Text(
                                    text = fmtSigned(dailyNet),
                                    style = MikaType.Caption.copy(fontWeight = FontWeight.Medium),
                                    color = if (dailyNet > 0.0) c.ok else c.ink2,
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            txs.forEach { tx ->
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
        }
    }
}

@Composable
private fun SpendingThreeMonthHeatmap(
    transactions: List<FinanceTransaction>,
    selectedYear: Int,
    selectedMonthZeroBased: Int,
    baseCurrency: String,
    rates: Map<String, Double>,
) {
    val c = MikaTheme.colors
    val isDark = c.bg.red < 0.2f && c.bg.green < 0.2f
    val nowCal = remember { Calendar.getInstance() }
    val todayYear = nowCal.get(Calendar.YEAR)
    val todayMonth = nowCal.get(Calendar.MONTH)
    val todayDay = nowCal.get(Calendar.DAY_OF_MONTH)

    val dailyExpenseMap = remember(transactions, baseCurrency, rates) {
        val cal = Calendar.getInstance()
        val out = HashMap<Long, Double>()
        for (tx in transactions) {
            if (tx.type == TxType.Charge && !tx.pending && !tx.excludeFromReports) {
                cal.timeInMillis = tx.timestampMs
                val key = cal.get(Calendar.YEAR) * 10000L + cal.get(Calendar.MONTH) * 100L + cal.get(Calendar.DAY_OF_MONTH)
                val v = CurrencyCatalog.convert(tx.amount + tx.adminFee, tx.currencyCode, baseCurrency, rates)
                out[key] = (out[key] ?: 0.0) + v
            }
        }
        out
    }

    val months = remember(selectedYear, selectedMonthZeroBased) {
        listOf(-2, -1, 0).map { offset ->
            val cal = Calendar.getInstance().apply {
                set(Calendar.YEAR, selectedYear)
                set(Calendar.MONTH, selectedMonthZeroBased)
                set(Calendar.DAY_OF_MONTH, 1)
                add(Calendar.MONTH, offset)
            }
            cal.get(Calendar.YEAR) to cal.get(Calendar.MONTH)
        }
    }

    val maxDaily = remember(dailyExpenseMap, months) {
        var m = 1.0
        for ((yr, mo) in months) {
            for (d in 1..31) {
                val key = yr * 10000L + mo * 100L + d
                val v = dailyExpenseMap[key] ?: 0.0
                if (v > m) m = v
            }
        }
        m
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            months.forEachIndexed { idx, (yr, mo) ->
                val cal = Calendar.getInstance().apply { set(yr, mo, 1) }
                val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
                val firstDowMon0 = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Mon=0..Sun=6
                val totalCells = firstDowMon0 + daysInMonth
                val weekCols = ((totalCells + 6) / 7).coerceAtLeast(4)
                val shortLabel = DateFormatSymbols(Locale.ENGLISH).shortMonths.getOrElse(mo) { "" }.uppercase(Locale.ENGLISH)

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = shortLabel,
                        style = MikaType.Micro.copy(fontWeight = if (idx == 2) FontWeight.Bold else FontWeight.Medium),
                        color = if (idx == 2) c.ink else c.ink3,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        for (col in 0 until weekCols) {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                for (row in 0 until 7) {
                                    val cellIdx = col * 7 + row
                                    val dayNum = cellIdx - firstDowMon0 + 1
                                    if (dayNum in 1..daysInMonth) {
                                        val isToday = yr == todayYear && mo == todayMonth && dayNum == todayDay
                                        val isFuture = yr > todayYear ||
                                            (yr == todayYear && mo > todayMonth) ||
                                            (yr == todayYear && mo == todayMonth && dayNum > todayDay)
                                        val key = yr * 10000L + mo * 100L + dayNum
                                        val amt = dailyExpenseMap[key] ?: 0.0
                                        val intensity = if (amt > 0.0) (amt / maxDaily).toFloat().coerceIn(0.15f, 1f) else 0f
                                        val cellBg = when {
                                            isFuture -> Color.Transparent
                                            amt <= 0.0 -> if (isDark) Color(0xFF1F2128) else Color(0xFFE7EAF0)
                                            intensity > 0.66f -> Color(0xFFD94A82)
                                            intensity > 0.33f -> Color(0xFF9E335D)
                                            else -> Color(0xFF5D213B)
                                        }
                                        val cellBorder = if (isFuture) c.hair else Color.Transparent
                                        Box(
                                            modifier = Modifier
                                                .size(11.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(cellBg)
                                                .border(if (isFuture) 0.6.dp else 0.dp, cellBorder, RoundedCornerShape(3.dp)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (isToday) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(4.dp)
                                                        .clip(CircleShape)
                                                        .background(Color.White),
                                                )
                                            }
                                        }
                                    } else {
                                        Spacer(Modifier.size(11.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(3.dp), horizontalAlignment = Alignment.Start) {
            listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEach { d ->
                Box(modifier = Modifier.height(11.dp), contentAlignment = Alignment.CenterStart) {
                    Text(d, style = MikaType.Micro.copy(fontSize = 9.sp), color = c.ink3)
                }
            }
        }
    }
}

/**
 * Screenshot-faithful Budget & Statistics sheet (`Nov/Dec Monthly ⌄ | Budget | Statistics`):
 * Net balance hero, dual-line cumulative `Income vs. Expenses` Canvas curve, `Card Usage`,
 * `Most Frequent Categories` with icon badges + `N trx`, `Top Places`, auto `Insights`,
 * and `Download report` export CTA.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FinanceStatisticsSheet(
    manager: FinanceManager,
    state: FinancePersistedState,
    initialYear: Int,
    initialMonthZeroBased: Int,
    onEditBudget: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var statYear by remember { mutableIntStateOf(initialYear) }
    var statMonth by remember { mutableIntStateOf(initialMonthZeroBased) }
    var showBudgetTab by remember { mutableStateOf(false) }

    val overview = remember(state, statYear, statMonth) { manager.computeOverview(statYear, statMonth) }
    val base = state.baseCurrency
    val rates = state.fxRatesToIdr
    val hide = state.hideBalances
    fun fmt(v: Double) = if (hide) "••••" else CurrencyCatalog.formatClean(v, base, base)

    val (mStart, mEnd) = remember(statYear, statMonth) { FinanceManager.monthBounds(statYear, statMonth) }
    val monthTx = remember(state.transactions, mStart, mEnd) {
        state.transactions.filter { it.timestampMs in mStart until mEnd && !it.pending && !it.excludeFromReports }
    }
    val incomeTx = remember(monthTx) { monthTx.filter { it.type == TxType.Payment } }
    val expenseTx = remember(monthTx) { monthTx.filter { it.type == TxType.Charge && !it.reimbursed } }
    val totalIncome = remember(incomeTx, base, rates) {
        incomeTx.sumOf { CurrencyCatalog.convert(it.amount - it.adminFee, it.currencyCode, base, rates) }
    }
    val totalExpenses = remember(expenseTx, base, rates) {
        expenseTx.sumOf { CurrencyCatalog.convert(it.amount + it.adminFee, it.currencyCode, base, rates) }
    }
    val netMonth = totalIncome - totalExpenses

    val monthCal = remember(statYear, statMonth) {
        Calendar.getInstance().apply { set(statYear, statMonth, 1) }
    }
    val daysInMonth = monthCal.getActualMaximum(Calendar.DAY_OF_MONTH).coerceAtLeast(28)
    val nowCal = remember { Calendar.getInstance() }
    val isCurrentMonth = statYear == nowCal.get(Calendar.YEAR) && statMonth == nowCal.get(Calendar.MONTH)
    val cutoffDay = if (isCurrentMonth) nowCal.get(Calendar.DAY_OF_MONTH).coerceIn(1, daysInMonth) else daysInMonth
    val monthShort = DateFormatSymbols(Locale.ENGLISH).shortMonths.getOrElse(statMonth) { "" }

    val (cumIncome, cumExpenses) = remember(incomeTx, expenseTx, daysInMonth, cutoffDay, base, rates) {
        val incPerDay = DoubleArray(daysInMonth + 1)
        val expPerDay = DoubleArray(daysInMonth + 1)
        val cal = Calendar.getInstance()
        for (tx in incomeTx) {
            cal.timeInMillis = tx.timestampMs
            val d = cal.get(Calendar.DAY_OF_MONTH).coerceIn(1, daysInMonth)
            incPerDay[d] += CurrencyCatalog.convert(tx.amount - tx.adminFee, tx.currencyCode, base, rates)
        }
        for (tx in expenseTx) {
            cal.timeInMillis = tx.timestampMs
            val d = cal.get(Calendar.DAY_OF_MONTH).coerceIn(1, daysInMonth)
            expPerDay[d] += CurrencyCatalog.convert(tx.amount + tx.adminFee, tx.currencyCode, base, rates)
        }
        val cumI = mutableListOf<Double>()
        val cumE = mutableListOf<Double>()
        var accI = 0.0
        var accE = 0.0
        for (d in 1..cutoffDay) {
            accI += incPerDay[d]
            accE += expPerDay[d]
            cumI += accI
            cumE += accE
        }
        cumI to cumE
    }

    val cardsById = remember(state.cards) { state.cards.associateBy { it.id } }
    val cardKindBreakdown = remember(expenseTx, cardsById, base, rates) {
        val grouped = LinkedHashMap<CardKind, MutableList<FinanceTransaction>>()
        for (tx in expenseTx) {
            val k = cardsById[tx.cardId]?.kind ?: CardKind.Debit
            grouped.getOrPut(k) { mutableListOf() }.add(tx)
        }
        grouped.entries.map { (k, txs) ->
            val sum = txs.sumOf { CurrencyCatalog.convert(it.amount + it.adminFee, it.currencyCode, base, rates) }
            val distinctCards = txs.map { it.cardId }.distinct().size
            Triple(k, sum, distinctCards to txs.size)
        }.sortedByDescending { it.second }
    }

    val categoryCounts = remember(expenseTx, base, rates) {
        val counts = LinkedHashMap<String, Pair<Int, Double>>()
        for (tx in expenseTx) {
            val cur = counts[tx.category] ?: (0 to 0.0)
            val amt = CurrencyCatalog.convert(tx.amount + tx.adminFee, tx.currencyCode, base, rates)
            counts[tx.category] = (cur.first + 1) to (cur.second + amt)
        }
        counts.entries.sortedByDescending { it.value.second }.map { Triple(it.key, it.value.first, it.value.second) }
    }

    val topPlaces = remember(expenseTx, base, rates) {
        val map = LinkedHashMap<String, Triple<Int, String, Double>>()
        for (tx in expenseTx) {
            val label = tx.merchantOrNote.trim().ifEmpty { tx.category }
            val cur = map[label] ?: Triple(0, tx.category, 0.0)
            val amt = CurrencyCatalog.convert(tx.amount + tx.adminFee, tx.currencyCode, base, rates)
            map[label] = Triple(cur.first + 1, cur.second, cur.third + amt)
        }
        map.entries.sortedByDescending { it.value.third }.take(5).map { (place, info) ->
            Pair(place, info)
        }
    }

    val prevCal = remember(statYear, statMonth) {
        Calendar.getInstance().apply {
            set(statYear, statMonth, 1)
            add(Calendar.MONTH, -1)
        }
    }
    val prevExpenses = remember(state.transactions, prevCal, base, rates) {
        val (pStart, pEnd) = FinanceManager.monthBounds(prevCal.get(Calendar.YEAR), prevCal.get(Calendar.MONTH))
        state.transactions.filter {
            it.timestampMs in pStart until pEnd && it.type == TxType.Charge && !it.pending && !it.excludeFromReports && !it.reimbursed
        }.sumOf { CurrencyCatalog.convert(it.amount + it.adminFee, it.currencyCode, base, rates) }
    }

    fun stepStatMonth(delta: Int) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, statYear)
            set(Calendar.MONTH, statMonth)
            add(Calendar.MONTH, delta)
        }
        statYear = cal.get(Calendar.YEAR)
        statMonth = cal.get(Calendar.MONTH)
    }

    fun shareReport() {
        val reportText = buildString {
            appendLine("${context.getString(R.string.app_name)} Finance Report — $monthShort $statYear ($base)")
            appendLine("Net This Month: ${CurrencyCatalog.format(netMonth, base, signed = true)}")
            appendLine("Income: ${CurrencyCatalog.format(totalIncome, base)}")
            appendLine("Expenses: ${CurrencyCatalog.format(totalExpenses, base)}")
            appendLine()
            appendLine("Top Categories:")
            categoryCounts.take(6).forEach { (cat, cnt, sum) ->
                appendLine("- $cat ($cnt trx): ${CurrencyCatalog.format(sum, base)}")
            }
            appendLine()
            appendLine("CSV:")
            append(manager.exportCsv())
        }
        context.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText("Agent Mika Finance Report", reportText))
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Finance Report $monthShort $statYear")
            putExtra(Intent.EXTRA_TEXT, reportText)
        }
        runCatching {
            context.startActivity(Intent.createChooser(sendIntent, context.getString(R.string.finance_stats_download_report)))
        }.onFailure {
            Toast.makeText(context, context.getString(R.string.finance_csv_copied), Toast.LENGTH_SHORT).show()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.surface,
        shape = MikaShapes.SheetTop,
    ) {
        Box(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Top segmented capsule: <Month> Monthly | Budget | Statistics + X
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .clip(MikaShapes.Pill)
                            .background(c.fill)
                            .border(0.8.dp, c.hair, MikaShapes.Pill)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(MikaShapes.Pill)
                                .clickable { stepStatMonth(-1) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(MikaIcons.ChevronLeft, contentDescription = null, tint = c.ink2, modifier = Modifier.size(14.dp))
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("$monthShort $statYear", style = MikaType.Caption.copy(fontWeight = FontWeight.Bold), color = c.ink)
                            Text(stringResource(R.string.finance_stats_monthly), style = MikaType.Micro, color = c.ink3)
                        }
                        Box(
                            modifier = Modifier
                                .clip(MikaShapes.Pill)
                                .clickable { stepStatMonth(1) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(MikaIcons.ChevronRight, contentDescription = null, tint = c.ink2, modifier = Modifier.size(14.dp))
                        }
                        Box(modifier = Modifier.width(0.8.dp).height(20.dp).background(c.hair))
                        StatsSegmentPill(stringResource(R.string.finance_stats_budget_tab), showBudgetTab) { showBudgetTab = true }
                        StatsSegmentPill(stringResource(R.string.finance_stats_tab), !showBudgetTab) { showBudgetTab = false }
                    }
                    CircleSheetIconButton(MikaIcons.Close, onClick = onDismiss)
                }

                if (showBudgetTab) {
                    val budgetBase = overview.monthlyBudgetBase.coerceAtLeast(1.0)
                    val pct = ((totalExpenses / budgetBase) * 100.0).roundToInt()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(c.fill)
                            .border(0.8.dp, c.hair, RoundedCornerShape(20.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(stringResource(R.string.finance_left_to_spend), style = MikaType.Caption, color = c.ink3)
                        Text(
                            text = fmt(overview.leftToSpendBase),
                            style = MikaType.Display.copy(fontSize = 32.sp, fontWeight = FontWeight.Bold),
                            color = if (overview.leftToSpendBase >= 0.0) c.ink else c.bad,
                        )
                        Text("${stringResource(R.string.finance_used_this_month)}: ${fmt(totalExpenses)} ($pct%)", style = MikaType.Caption, color = c.ink2)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(MikaShapes.Pill)
                                .background(c.surface),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth((totalExpenses / budgetBase).toFloat().coerceIn(0.02f, 1f))
                                    .fillMaxHeight()
                                    .background(if (totalExpenses <= budgetBase) Color(0xFF4ADE80) else Color(0xFFF87171)),
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MikaShapes.Pill)
                                .background(c.accentSoft)
                                .clickable { onDismiss(); onEditBudget() }
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Text(stringResource(R.string.finance_edit_budget), style = MikaType.BodyStrong, color = c.accent)
                        }
                    }
                } else {
                    // Net This Month Card
                    val isDark = c.bg.red < 0.2f && c.bg.green < 0.2f
                    val overIncomePct = if (totalIncome > 0.0) {
                        (((totalExpenses - totalIncome) / totalIncome) * 100.0).roundToInt()
                    } else 0

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(c.fill)
                            .border(0.8.dp, c.hair, RoundedCornerShape(20.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(stringResource(R.string.finance_stats_net_month), style = MikaType.Caption, color = c.ink3)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = (if (netMonth < 0) "-" else "") + fmt(abs(netMonth)),
                                style = MikaType.Display.copy(fontSize = 30.sp, fontWeight = FontWeight.Bold),
                                color = c.ink,
                            )
                            if (totalIncome > 0.0 && totalExpenses > 0.0) {
                                val over = overIncomePct > 0
                                val pillBg = when {
                                    over && isDark -> Color(0xFF422126)
                                    over -> Color(0xFFFEE2E2)
                                    isDark -> Color(0xFF153823)
                                    else -> Color(0xFFDCFCE7)
                                }
                                Text(
                                    text = if (over) "${overIncomePct}% ${stringResource(R.string.finance_stats_over)}"
                                    else "${abs(overIncomePct)}% ${stringResource(R.string.finance_stats_saved)}",
                                    style = MikaType.Micro.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (over) Color(0xFFF87171) else Color(0xFF4ADE80),
                                    modifier = Modifier
                                        .clip(MikaShapes.Pill)
                                        .background(pillBg)
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                        SheetHairline()
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Icon(MikaIcons.Down, contentDescription = null, tint = c.ok, modifier = Modifier.size(13.dp))
                                Text(stringResource(R.string.finance_stats_income_word), style = MikaType.Caption, color = c.ink2)
                            }
                            Text(fmt(totalIncome), style = FinanceNumType.Body, color = c.ink)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Icon(MikaIcons.Up, contentDescription = null, tint = c.bad, modifier = Modifier.size(13.dp))
                                Text(stringResource(R.string.finance_stats_expenses_word), style = MikaType.Caption, color = c.ink2)
                            }
                            Text(fmt(totalExpenses), style = FinanceNumType.Body, color = c.ink)
                        }
                    }

                    // Income vs. Expenses Dual-Line Curve
                    Text(stringResource(R.string.finance_stats_income_vs_exp), style = MikaType.Title, color = c.ink)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(c.fill)
                            .border(0.8.dp, c.hair, RoundedCornerShape(20.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFF4C8DFF)))
                                        Text(stringResource(R.string.finance_stats_income_word), style = MikaType.Micro, color = c.ink2)
                                    }
                                    Text(fmt(totalIncome), style = MikaType.BodyStrong, color = c.ink)
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFE86B6B)))
                                        Text(stringResource(R.string.finance_stats_expenses_word), style = MikaType.Micro, color = c.ink2)
                                    }
                                    Text(fmt(totalExpenses), style = MikaType.BodyStrong, color = c.ink)
                                }
                            }
                            Text("$monthShort 1–$cutoffDay", style = MikaType.Micro, color = c.ink3)
                        }

                        DualCumulativeCurveCanvas(
                            incomePoints = cumIncome,
                            expensePoints = cumExpenses,
                            totalDaysInMonth = daysInMonth,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            listOf(1, 7, 13, 19, 25, daysInMonth).forEach { tick ->
                                Text(tick.toString(), style = MikaType.Micro, color = c.ink3)
                            }
                        }
                    }

                    // Card Usage
                    if (cardKindBreakdown.isNotEmpty()) {
                        Text(stringResource(R.string.finance_stats_card_usage), style = MikaType.Title, color = c.ink)
                        val totalCardSpend = cardKindBreakdown.sumOf { it.second }.coerceAtLeast(1.0)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(c.fill)
                                .border(0.8.dp, c.hair, RoundedCornerShape(20.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(MikaShapes.Pill)
                                    .background(c.surface),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                cardKindBreakdown.forEach { (k, amt, _) ->
                                    val w = (amt / totalCardSpend).toFloat().coerceAtLeast(0.03f)
                                    val barCol = when (k) {
                                        CardKind.Debit -> Color(0xFF22C55E)
                                        CardKind.Credit -> Color(0xFF4C8DFF)
                                        CardKind.EWallet -> Color(0xFFA78BFA)
                                        CardKind.Cash -> Color(0xFFF59E0B)
                                        CardKind.Savings -> Color(0xFF06B6D4)
                                    }
                                    Box(Modifier.weight(w).fillMaxHeight().background(barCol))
                                }
                            }
                            cardKindBreakdown.forEach { (k, amt, counts) ->
                                val share = ((amt / totalCardSpend) * 100.0).roundToInt()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(c.surface),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(MikaIcons.CreditCard, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(18.dp))
                                        }
                                        Column {
                                            Text("${k.name} Cards", style = MikaType.BodyStrong, color = c.ink)
                                            Text("${counts.first} cards · ${counts.second} ${stringResource(R.string.finance_trx_word)}", style = MikaType.Micro, color = c.ink3)
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(fmt(amt), style = MikaType.BodyStrong, color = c.ink)
                                        Text("$share%", style = MikaType.Micro, color = c.ink3)
                                    }
                                }
                            }
                        }
                    }

                    // Most Frequent Categories
                    if (categoryCounts.isNotEmpty()) {
                        Text(stringResource(R.string.finance_stats_freq_categories), style = MikaType.Title, color = c.ink)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(c.fill)
                                .border(0.8.dp, c.hair, RoundedCornerShape(20.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            categoryCounts.take(6).forEach { (cat, cnt, sum) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        CategoryIconBadge(category = cat, txType = TxType.Charge, pending = false, size = 34.dp)
                                        Text(cat, style = MikaType.BodyStrong, color = c.ink)
                                        Text(
                                            text = "$cnt trx",
                                            style = MikaType.Micro,
                                            color = c.ink2,
                                            modifier = Modifier
                                                .clip(MikaShapes.Pill)
                                                .background(c.surface)
                                                .padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                    Text(fmt(sum), style = MikaType.BodyStrong, color = c.ink)
                                }
                            }
                        }
                    }

                    // Top Places
                    if (topPlaces.isNotEmpty()) {
                        Text(stringResource(R.string.finance_stats_top_places), style = MikaType.Title, color = c.ink)
                        val expDenom = totalExpenses.coerceAtLeast(1.0)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(c.fill)
                                .border(0.8.dp, c.hair, RoundedCornerShape(20.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            topPlaces.forEach { (place, info) ->
                                val pct = ((info.third / expDenom) * 100.0).roundToInt().coerceIn(1, 100)
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(place, style = MikaType.BodyStrong, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${info.first} trx · ${info.second}", style = MikaType.Micro, color = c.ink3)
                                        }
                                        Text(fmt(info.third), style = MikaType.BodyStrong, color = c.ink)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(6.dp)
                                                .clip(MikaShapes.Pill)
                                                .background(c.surface),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth((pct / 100f).coerceIn(0.04f, 1f))
                                                    .fillMaxHeight()
                                                    .clip(MikaShapes.Pill)
                                                    .background(c.ink),
                                            )
                                        }
                                        Text("$pct%", style = MikaType.Micro, color = c.ink3)
                                    }
                                }
                            }
                        }
                    }

                    // Insights
                    if (expenseTx.isNotEmpty()) {
                        Text(stringResource(R.string.finance_stats_insights), style = MikaType.Title, color = c.ink)
                        val topCat = categoryCounts.firstOrNull()
                        val topCatPct = if (topCat != null && totalExpenses > 0.0) ((topCat.third / totalExpenses) * 100.0).roundToInt() else 0
                        val avgPerDay = expenseTx.size.toDouble() / cutoffDay.toDouble()
                        val momDiff = if (prevExpenses > 0.0) (((totalExpenses - prevExpenses) / prevExpenses) * 100.0).roundToInt() else 0

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(c.fill)
                                .border(0.8.dp, c.hair, RoundedCornerShape(20.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (topCat != null) {
                                Text(
                                    text = stringResource(R.string.finance_insight_biggest_cat, topCat.first, topCatPct),
                                    style = MikaType.Caption,
                                    color = c.ink2,
                                )
                            }
                            if (prevExpenses > 0.0) {
                                SheetHairline()
                                Text(
                                    text = if (momDiff <= 0) stringResource(R.string.finance_insight_down, abs(momDiff))
                                    else stringResource(R.string.finance_insight_up, momDiff),
                                    style = MikaType.Caption,
                                    color = c.ink2,
                                )
                            }
                            SheetHairline()
                            Text(
                                text = stringResource(R.string.finance_insight_velocity, expenseTx.size, String.format(Locale.US, "%.1f", avgPerDay)),
                                style = MikaType.Caption,
                                color = c.ink2,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(74.dp))
            }

            // Floating bottom Download report pill
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp)
                    .clip(MikaShapes.Pill)
                    .background(c.surface)
                    .border(1.dp, c.hair, MikaShapes.Pill)
                    .clickable(onClick = ::shareReport)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(MikaIcons.Download, contentDescription = null, tint = c.ink, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.finance_stats_download_report), style = MikaType.BodyStrong, color = c.ink)
            }
        }
    }
}

@Composable
private fun StatsSegmentPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = MikaTheme.colors
    Text(
        text = label,
        style = MikaType.Caption.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
        color = if (selected) c.ink else c.ink3,
        modifier = Modifier
            .clip(MikaShapes.Pill)
            .background(if (selected) c.surface else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

@Composable
private fun DualCumulativeCurveCanvas(
    incomePoints: List<Double>,
    expensePoints: List<Double>,
    totalDaysInMonth: Int,
) {
    val c = MikaTheme.colors
    val maxY = remember(incomePoints, expensePoints) {
        maxOf(incomePoints.maxOrNull() ?: 0.0, expensePoints.maxOrNull() ?: 0.0, 1.0)
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(128.dp),
    ) {
        val w = size.width
        val h = size.height
        val pad = 8.dp.toPx()
        val usableH = h - pad * 2f
        val stepsTotal = (totalDaysInMonth - 1).coerceAtLeast(1)

        fun pointAt(idx: Int, v: Double): Offset {
            val x = (idx.toFloat() / stepsTotal.toFloat()) * (w - pad * 2f) + pad
            val y = h - pad - ((v / maxY).toFloat().coerceIn(0f, 1f) * usableH)
            return Offset(x, y)
        }

        fun drawCurve(points: List<Double>, color: Color) {
            if (points.isEmpty()) return
            val path = Path()
            val mapped = points.mapIndexed { idx, v -> pointAt(idx, v) }
            path.moveTo(mapped.first().x, mapped.first().y)
            for (i in 1 until mapped.size) {
                val p0 = mapped[i - 1]
                val p1 = mapped[i]
                val cx = (p0.x + p1.x) / 2f
                path.cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
            }
            drawPath(
                path = path,
                color = color,
                style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            val last = mapped.last()
            drawCircle(color = color, radius = 4.5.dp.toPx(), center = last)
            drawCircle(color = c.bg, radius = 2.2.dp.toPx(), center = last)
        }

        drawCurve(incomePoints, Color(0xFF4C8DFF))
        drawCurve(expensePoints, Color(0xFFE86B6B))
    }
}
