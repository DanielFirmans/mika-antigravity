package com.wangzan101.mika.finance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.R
import com.wangzan101.mika.finance.CurrencyCatalog
import com.wangzan101.mika.finance.FinanceManager
import com.wangzan101.mika.finance.FinanceOverviewSummary
import com.wangzan101.mika.finance.FinancePersistedState
import com.wangzan101.mika.finance.WishlistItem
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.FinanceNumType
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaDropdownItem
import com.wangzan101.mika.ui.components.MikaDropdownMenu
import com.wangzan101.mika.ui.components.mikaPressClickable
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import androidx.compose.ui.graphics.vector.ImageVector
import java.util.Calendar
import java.util.Locale

private enum class OverviewScopeFilter(val labelRes: Int) {
    ComingUp(R.string.finance_filter_coming_up),
    ThisMonth(R.string.finance_filter_this_month),
    All(R.string.finance_filter_all),
}

/**
 * Screenshot-faithful Overview dashboard (100% unlocked — zero Premium locks):
 * - Two-tone Left-to-Spend hero budget card
 * - Coming up filter pill
 * - Tinted Upcoming calendar card (green tint)
 * - Card Bills (warm brown tint) & Subscriptions (slate-blue tint)
 * - To Review (plum tint)
 * - Unlocked Net Worth / Forecast & Wishlist cooling-off
 */
@Composable
internal fun FinanceOverviewTab(
    manager: FinanceManager,
    state: FinancePersistedState,
    overview: FinanceOverviewSummary,
    year: Int,
    monthZeroBased: Int,
    onEditBudget: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAssets: () -> Unit,
    onOpenBills: () -> Unit,
    onOpenWallet: () -> Unit,
    onAddWishlist: () -> Unit,
    onOpenWishlist: () -> Unit,
    onBuyWishlist: (WishlistItem) -> Unit,
) {
    val c = MikaTheme.colors
    val hide = state.hideBalances
    fun fmt(v: Double) = if (hide) "••••" else CurrencyCatalog.formatClean(v, overview.baseCurrency, overview.baseCurrency)
    fun fmtCompact(v: Double) = if (hide) "••••" else if (overview.baseCurrency == "IDR" && kotlin.math.abs(v) >= 10_000.0) CurrencyCatalog.formatCompactIdr(v) else fmt(v)

    var filter by remember { mutableStateOf(OverviewScopeFilter.ComingUp) }
    var showFilterMenu by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Two-tone split Hero Card: Left to spend • X days left
        val remFrac = if (overview.monthlyBudgetBase > 0.0) {
            (overview.leftToSpendBase / overview.monthlyBudgetBase).toFloat().coerceIn(0.08f, 1f)
        } else 0.35f
        val heroCardColor = Color(0xFF1A1D24)
        val splitTrackColor = Color(0xFFF3F4F7)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(heroCardColor)
                .border(0.8.dp, c.hair, RoundedCornerShape(22.dp))
                .clickable(onClick = onEditBudget),
        ) {
            Box(modifier = Modifier.matchParentSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(remFrac)
                        .background(splitTrackColor),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.finance_left_to_spend_days, overview.daysLeftInMonth),
                    style = MikaType.Label,
                    color = if (remFrac > 0.45f) Color(0xFF2B2F38) else Color(0xFFE6EAF2),
                )
                Text(
                    text = fmtCompact(overview.leftToSpendBase),
                    style = FinanceNumType.Hero,
                    color = if (overview.leftToSpendBase < 0.0) c.bad else if (remFrac > 0.28f) Color(0xFF101318) else Color.White,
                )
                Text(
                    text = "${fmtCompact(overview.spentThisMonthBase)} spent · ${fmtCompact(overview.monthlyBudgetBase)} budget",
                    style = FinanceNumType.Caption,
                    color = if (remFrac > 0.55f) Color(0xFF3E4452) else Color(0xFFCDD3DF),
                )
            }
        }

        // Filter row ("Coming up v" + settings button)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                Row(
                    modifier = Modifier
                        .mikaPressClickable(clipShape = MikaShapes.Pill) { showFilterMenu = true }
                        .clip(MikaShapes.Pill)
                        .background(c.surface)
                        .border(0.8.dp, c.hair, MikaShapes.Pill)
                        .padding(horizontal = 15.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(filter.labelRes),
                        style = MikaType.Label,
                        color = c.ink,
                        maxLines = 1,
                    )
                    Icon(
                        imageVector = MikaIcons.ChevronDown,
                        contentDescription = null,
                        tint = c.ink3,
                        modifier = Modifier.size(14.dp),
                    )
                }
                MikaDropdownMenu(expanded = showFilterMenu, onDismissRequest = { showFilterMenu = false }) {
                    OverviewScopeFilter.entries.forEach { opt ->
                        MikaDropdownItem(
                            label = stringResource(opt.labelRes),
                            icon = MikaIcons.Calendar,
                            selected = filter == opt,
                            onClick = { filter = opt; showFilterMenu = false },
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .mikaPressClickable(clipShape = CircleShape, onClick = onOpenSettings)
                    .clip(CircleShape)
                    .background(c.surface)
                    .border(0.8.dp, c.hair, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(MikaIcons.Gear, contentDescription = null, tint = c.ink2, modifier = Modifier.size(18.dp))
            }
        }

        // Green-tinted Upcoming Calendar Card (Unlocked)
        val activeRules = state.recurringRules.filter { it.enabled }
        val dueDaySet = remember(activeRules, year, monthZeroBased) {
            activeRules.mapNotNull { rule ->
                val cal = Calendar.getInstance().apply { timeInMillis = rule.nextDueAtMs }
                if (cal.get(Calendar.YEAR) == year && cal.get(Calendar.MONTH) == monthZeroBased) {
                    cal.get(Calendar.DAY_OF_MONTH)
                } else null
            }.toSet()
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF142117))
                .border(0.8.dp, Color(0xFF284730), RoundedCornerShape(22.dp))
                .clickable(onClick = onOpenBills)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(MikaIcons.Calendar, contentDescription = null, tint = Color(0xFF8FE39B), modifier = Modifier.size(17.dp))
                    Text(stringResource(R.string.finance_upcoming_heading), style = MikaType.Title, color = Color.White)
                }
                Text(
                    text = if (activeRules.isEmpty()) stringResource(R.string.finance_recurring_empty_short)
                    else "+${fmtCompact(overview.upcomingIncomeBase)} / -${fmtCompact(overview.upcomingBillsBase)}",
                    style = FinanceNumType.Caption,
                    color = Color(0xFF8FE39B),
                )
            }
            MiniMonthCalendarGrid(year = year, monthZeroBased = monthZeroBased, highlightedDays = dueDaySet)
        }

        // 2-column tinted cards: Card Bills (brown) & Subscriptions (slate-blue)
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TintedTileCard(
                title = stringResource(R.string.finance_tile_card_bills),
                value = fmtCompact(overview.cardBillsBase),
                subtitle = if (overview.cardBillsBase > 0.0) stringResource(R.string.finance_tile_card_bills_due) else stringResource(R.string.finance_tile_card_bills_sub),
                icon = MikaIcons.CreditCard,
                bg = Color(0xFF261914),
                borderCol = Color(0xFF472C22),
                accentCol = Color(0xFFF3B18C),
                onClick = onOpenWallet,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            TintedTileCard(
                title = stringResource(R.string.finance_tile_subscriptions),
                value = fmtCompact(overview.subscriptionsBase),
                subtitle = "${activeRules.count { it.isSubscription && it.enabled }} subscriptions active",
                icon = MikaIcons.Repeat,
                bg = Color(0xFF131D27),
                borderCol = Color(0xFF22364A),
                accentCol = Color(0xFF93C5FD),
                onClick = onOpenBills,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }

        // Plum-tinted To Review Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF211626))
                .border(0.8.dp, Color(0xFF3E2748), RoundedCornerShape(22.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(MikaIcons.Bell, contentDescription = null, tint = Color(0xFFD8B4FE), modifier = Modifier.size(17.dp))
                    Text(stringResource(R.string.finance_to_review_heading), style = MikaType.Title, color = Color.White)
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF35223D))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("${state.pendingReviews.size}", style = FinanceNumType.Badge, color = Color(0xFFE9D5FF))
                    Icon(MikaIcons.ChevronRight, contentDescription = null, tint = Color(0xFFD8B4FE), modifier = Modifier.size(12.dp))
                }
            }
            if (state.pendingReviews.isEmpty()) {
                Text(
                    text = stringResource(R.string.finance_to_review_empty),
                    style = MikaType.Caption,
                    color = Color(0xFFBBA8CC),
                )
            } else {
                state.pendingReviews.take(4).forEach { rev ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MikaShapes.Chip)
                            .background(Color.Black.copy(alpha = 0.28f))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${rev.appName}: ${rev.detectedMerchant}", style = MikaType.BodyStrong, color = Color.White, modifier = Modifier.weight(1f), maxLines = 1)
                            Text(CurrencyCatalog.format(rev.detectedAmount, rev.currencyCode), style = MikaType.Label, color = Color(0xFFFBBF24))
                        }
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

        // Unlocked Net Worth & Forecast Row
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TintedTileCard(
                title = stringResource(R.string.finance_tile_net_worth),
                value = fmt(overview.totalNetWorthBase),
                subtitle = "Assets ${fmtCompact(overview.totalPortfolioValueBase)}",
                icon = MikaIcons.TrendingUp,
                bg = c.surface,
                borderCol = c.hair,
                accentCol = c.ok,
                onClick = onOpenAssets,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            TintedTileCard(
                title = stringResource(R.string.finance_tile_forecast),
                value = fmt(overview.balanceForecastBase),
                subtitle = "Cash ${fmtCompact(overview.totalCashBalanceBase)}",
                icon = MikaIcons.Spark,
                bg = c.surface,
                borderCol = c.hair,
                accentCol = c.accent,
                onClick = onOpenBills,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }

        if (filter == OverviewScopeFilter.All || state.wishlist.any { it.status == com.wangzan101.mika.finance.WishlistStatus.Cooling }) {
            WishlistOverviewSection(
                manager = manager,
                state = state,
                overview = overview,
                onAddWishlist = onAddWishlist,
                onOpenWishlist = onOpenWishlist,
                onBuyRequest = onBuyWishlist,
            )
        }

        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun TintedTileCard(
    title: String,
    value: String,
    subtitle: String,
    bg: Color,
    borderCol: Color,
    accentCol: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    Column(
        modifier = modifier
            .mikaPressClickable(clipShape = RoundedCornerShape(20.dp), onClick = onClick)
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .border(0.8.dp, borderCol, RoundedCornerShape(20.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = accentCol, modifier = Modifier.size(14.dp))
            }
            Text(title, style = MikaType.BodyStrong, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(value, style = FinanceNumType.Title, color = accentCol, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, style = MikaType.Micro, color = Color.White.copy(alpha = 0.72f), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MiniMonthCalendarGrid(
    year: Int,
    monthZeroBased: Int,
    highlightedDays: Set<Int>,
) {
    val firstCal = remember(year, monthZeroBased) {
        Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
        }
    }
    val todayCal = remember { Calendar.getInstance() }
    val isCurrentMonth = todayCal.get(Calendar.YEAR) == year && todayCal.get(Calendar.MONTH) == monthZeroBased
    val todayDay = todayCal.get(Calendar.DAY_OF_MONTH)
    val offsetCols = (firstCal.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + 7) % 7
    val maxDay = firstCal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val headers = listOf("M", "T", "W", "T", "F", "S", "S")

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            headers.forEach { d ->
                Text(
                    text = d,
                    style = MikaType.Micro,
                    color = Color.White.copy(alpha = 0.55f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        val totalCells = ((offsetCols + maxDay + 6) / 7) * 7
        for (rowStart in 0 until totalCells step 7) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                for (col in 0 until 7) {
                    val dayNum = rowStart + col - offsetCols + 1
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(26.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (dayNum in 1..maxDay) {
                            val isDue = dayNum in highlightedDays
                            val isToday = isCurrentMonth && dayNum == todayDay
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            isDue -> Color(0xFF4ADE80)
                                            isToday -> Color.White.copy(alpha = 0.22f)
                                            else -> Color.Transparent
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "$dayNum",
                                    style = MikaType.Micro.copy(fontWeight = if (isDue || isToday) FontWeight.Bold else FontWeight.Normal),
                                    color = if (isDue) Color(0xFF0A1F10) else Color.White.copy(alpha = 0.85f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
