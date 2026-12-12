package com.wangzan101.mika.finance.ui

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.R
import com.wangzan101.mika.finance.CurrencyCatalog
import com.wangzan101.mika.finance.FinanceOverviewSummary
import com.wangzan101.mika.finance.FinancePersistedState
import com.wangzan101.mika.finance.PortfolioAsset
import com.wangzan101.mika.ui.components.FinanceNumType
import com.wangzan101.mika.ui.components.mikaPressClickable
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Screenshot-faithful Assets & Portfolio view (`media_1797044069713_64829855.jpg` & `media_1797044069754_497fde5f.jpg`):
 * - Summary card: `Total assets`, hide toggle, vs-last-month delta, & Cash vs Portofolio bar.
 * - Stacked warm-orange `Cash` card & blue `Portofolio` card with `View asset` + `+`.
 * - Interactive holdings list with horizontal Swipe-to-Edit & Delete (`Update value` / `Edit` / `Delete`).
 */
@Composable
internal fun FinanceAssetsTab(
    state: FinancePersistedState,
    overview: FinanceOverviewSummary,
    showPortfolioOnly: Boolean,
    refreshing: Boolean,
    onSetShowPortfolioOnly: (Boolean) -> Unit,
    onToggleHide: () -> Unit,
    onRefreshPrices: () -> Unit,
    onOpenCash: () -> Unit,
    onAddAsset: () -> Unit,
    onAddCash: () -> Unit,
    onUpdateAssetValue: (PortfolioAsset) -> Unit,
    onEditAsset: (PortfolioAsset) -> Unit,
    onDeleteAsset: (PortfolioAsset) -> Unit,
) {
    val c = MikaTheme.colors
    val hide = state.hideBalances
    val rates = state.fxRatesToIdr
    val base = overview.baseCurrency
    fun fmt(v: Double) = if (hide) "••••" else CurrencyCatalog.formatClean(v, base, base)
    fun fmtNum(v: Double) = if (hide) "••••" else CurrencyCatalog.formatClean(v, base, base)

    val cashTotal = overview.totalCashBalanceBase.coerceAtLeast(0.0)
    val portTotal = overview.totalPortfolioValueBase.coerceAtLeast(0.0)
    val combinedTotal = (cashTotal + portTotal).coerceAtLeast(1.0)
    val cashPct = ((cashTotal / combinedTotal) * 100.0).toFloat().coerceIn(0f, 100f)
    val portPct = (100f - cashPct).coerceIn(0f, 100f)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Summary card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(c.surface)
                .border(0.8.dp, c.hair, RoundedCornerShape(22.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (showPortfolioOnly) "Portofolio" else stringResource(R.string.finance_assets_total_title),
                    style = MikaType.Label,
                    color = c.ink2,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (refreshing) "..." else stringResource(R.string.finance_refresh_prices),
                        style = MikaType.Micro,
                        color = c.accent,
                        modifier = Modifier
                            .clip(MikaShapes.Pill)
                            .background(c.accentSoft)
                            .clickable(enabled = !refreshing, onClick = onRefreshPrices)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                    Icon(
                        imageVector = if (hide) MikaIcons.EyeOff else MikaIcons.Eye,
                        contentDescription = null,
                        tint = c.ink3,
                        modifier = Modifier.size(18.dp).clickable(onClick = onToggleHide),
                    )
                }
            }

            Text(
                text = fmt(if (showPortfolioOnly) portTotal else overview.totalNetWorthBase),
                style = FinanceNumType.Hero,
                color = c.ink,
            )

            val deltaCol = if (overview.previousMonthDeltaBase >= 0.0) c.ok else c.bad
            Text(
                text = "vs prev ${CurrencyCatalog.formatClean(overview.previousMonthDeltaBase, base, base, signed = true)} (${String.format(Locale.US, "%+.1f%%", overview.previousMonthDeltaPct)})",
                style = FinanceNumType.Caption,
                color = deltaCol,
            )

            // Allocation bar (Orange Cash vs Blue Portofolio)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(MikaShapes.Pill)
                    .background(c.fill),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (cashPct > 0.5f) {
                    Box(
                        modifier = Modifier
                            .weight(cashPct)
                            .fillMaxHeight()
                            .background(Color(0xFFD96B27)),
                    )
                }
                if (portPct > 0.5f) {
                    Box(
                        modifier = Modifier
                            .weight(portPct)
                            .fillMaxHeight()
                            .background(Color(0xFF2D74DA)),
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                LegendDotLabel(Color(0xFFD96B27), "Cash ${cashPct.toInt()}%")
                if (portTotal > 0.0) {
                    LegendDotLabel(Color(0xFF2D74DA), "${stringResource(R.string.finance_assets_portfolio_group)} ${String.format(Locale.US, "%.1f", portPct)}%")
                }
            }
        }

        if (!showPortfolioOnly) {
            // Stacked Gradient Cards matching 64829855
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFFC45C22), Color(0xFF7D340E))))
                    .clickable(onClick = onOpenCash)
                    .padding(16.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(MikaShapes.Tile)
                                .background(Color.White.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(MikaIcons.CreditCard, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
                        }
                        Column {
                            Text("Cash", style = MikaType.BodyStrong, color = Color.White)
                            Text("${state.cards.size} accounts", style = MikaType.Micro, color = Color.White.copy(alpha = 0.8f))
                        }
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(fmtNum(cashTotal), style = MikaType.BodyStrong, color = Color.White)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${cashPct.toInt()}%",
                                style = MikaType.Micro,
                                color = Color.White,
                                modifier = Modifier
                                    .clip(MikaShapes.Pill)
                                    .background(Color.Black.copy(alpha = 0.35f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                            Text(
                                text = "+",
                                style = MikaType.Label,
                                color = Color.White,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.35f))
                                    .clickable(onClick = onAddCash)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }

            val groupedAssets = remember(state.assets) {
                state.assets.groupBy { it.categoryGroup.ifBlank { "Portofolio" } }
            }
            groupedAssets.entries.forEachIndexed { idx, (groupName, groupAssets) ->
                val groupTotal = groupAssets.sumOf {
                    CurrencyCatalog.convert(it.currentValueIdr(rates), "IDR", base, rates)
                }
                val groupPct = ((groupTotal / combinedTotal) * 100.0).toFloat().coerceIn(0f, 100f)
                val gradient = when (idx % 3) {
                    0 -> listOf(Color(0xFF3378DC), Color(0xFF19458C))
                    1 -> listOf(Color(0xFF2B7A69), Color(0xFF15473C))
                    else -> listOf(Color(0xFF6B4FD3), Color(0xFF3A2484))
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(gradient))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(MikaShapes.Tile)
                                    .background(Color.White.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(MikaIcons.Chart, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
                            }
                            Column {
                                Text(groupName, style = MikaType.BodyStrong, color = Color.White)
                                Text("${groupAssets.size} assets", style = MikaType.Micro, color = Color.White.copy(alpha = 0.8f))
                            }
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(fmtNum(groupTotal), style = MikaType.BodyStrong, color = Color.White)
                            Text(
                                text = "${String.format(Locale.US, "%.1f", groupPct)}%",
                                style = MikaType.Micro,
                                color = Color.White,
                                modifier = Modifier
                                    .clip(MikaShapes.Pill)
                                    .background(Color.Black.copy(alpha = 0.35f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        groupAssets.take(3).forEach { a ->
                            val aVal = CurrencyCatalog.convert(a.currentValueIdr(rates), "IDR", base, rates)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(a.name, style = MikaType.Caption, color = Color.White.copy(alpha = 0.88f))
                                Text(fmtNum(aVal), style = MikaType.Caption, color = Color.White)
                            }
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(MikaShapes.Pill)
                                .background(Color.White)
                                .clickable { onSetShowPortfolioOnly(true) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(stringResource(R.string.finance_view_asset), style = MikaType.BodyStrong, color = Color(0xFF101318))
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.25f))
                                .border(0.8.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                                .clickable(onClick = onAddAsset),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(MikaIcons.Plus, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        } else {
            // Back to Assets Overview pill
            Row(
                modifier = Modifier
                    .mikaPressClickable(clipShape = MikaShapes.Pill) { onSetShowPortfolioOnly(false) }
                    .clip(MikaShapes.Pill)
                    .background(c.accentSoft)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(MikaIcons.Back, contentDescription = null, tint = c.accent, modifier = Modifier.size(13.dp))
                Text(
                    text = stringResource(R.string.finance_assets_all_groups),
                    style = MikaType.Label,
                    color = c.accent,
                )
            }
        }

        // Featured Asset Detail Card + Swipe-to-Edit/Delete Holdings List
        if (state.assets.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(c.surface)
                    .border(0.8.dp, c.hair, RoundedCornerShape(20.dp))
                    .clickable(onClick = onAddAsset)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("+ " + stringResource(R.string.finance_add_asset_title), style = MikaType.BodyStrong, color = c.accent)
            }
        } else {
            val df = remember { SimpleDateFormat("MMM d, yyyy", Locale.ENGLISH) }
            val heroAsset = state.assets.first()
            if (showPortfolioOnly) {
                val heroVal = CurrencyCatalog.convert(heroAsset.currentValueIdr(rates), "IDR", base, rates)
                val updatedLabel = if (heroAsset.priceUpdatedAtMs > 0L) df.format(Date(heroAsset.priceUpdatedAtMs)) else df.format(Date())
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF3378DC), Color(0xFF19458C))))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(heroAsset.name, style = MikaType.BodyStrong, color = Color.White)
                            Text("${heroAsset.categoryGroup} · ${heroAsset.symbol}", style = MikaType.Micro, color = Color.White.copy(alpha = 0.8f))
                        }
                        Text(fmtNum(heroVal), style = MikaType.BodyStrong, color = Color.White)
                    }
                    Column {
                        Text(stringResource(R.string.finance_updated_label), style = MikaType.Micro, color = Color.White.copy(alpha = 0.72f))
                        Text(updatedLabel, style = MikaType.Title.copy(fontWeight = FontWeight.Bold), color = Color.White)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(MikaShapes.Pill)
                                .background(Color.White)
                                .clickable { onUpdateAssetValue(heroAsset) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(stringResource(R.string.finance_update_value), style = MikaType.BodyStrong, color = Color(0xFF101318))
                        }
                        Box(
                            modifier = Modifier
                                .height(42.dp)
                                .clip(MikaShapes.Pill)
                                .background(Color.Black.copy(alpha = 0.28f))
                                .border(0.8.dp, Color.White.copy(alpha = 0.25f), MikaShapes.Pill)
                                .clickable { onEditAsset(heroAsset) }
                                .padding(horizontal = 20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(stringResource(R.string.edit), style = MikaType.BodyStrong, color = Color.White)
                        }
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.finance_holdings_swipe_hint), style = MikaType.Micro, color = c.ink3)
                Text(
                    text = "+ " + stringResource(R.string.finance_add),
                    style = MikaType.Label,
                    color = c.accent,
                    modifier = Modifier
                        .clip(MikaShapes.Pill)
                        .background(c.accentSoft)
                        .clickable(onClick = onAddAsset)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }

            state.assets.forEach { asset ->
                SwipeableAssetRow(
                    asset = asset,
                    baseCurrency = base,
                    rates = rates,
                    hideBalances = hide,
                    onTap = { onUpdateAssetValue(asset) },
                    onEdit = { onEditAsset(asset) },
                    onDelete = { onDeleteAsset(asset) },
                )
            }
        }
    }
}

@Composable
private fun LegendDotLabel(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
        Text(label, style = MikaType.Micro, color = MikaTheme.colors.ink2)
    }
}

/**
 * Interactive holding row supporting left swipe/slide to reveal Edit & Delete buttons cleanly
 * alongside vertical scroll (`detectHorizontalDragGestures`).
 */
@Composable
internal fun SwipeableAssetRow(
    asset: PortfolioAsset,
    baseCurrency: String,
    rates: Map<String, Double>,
    hideBalances: Boolean,
    onTap: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = MikaTheme.colors
    val maxRevealPx = with(LocalDensity.current) { 124.dp.toPx() }
    var offsetX by remember(asset.id) { mutableFloatStateOf(0f) }

    val qty = asset.netQuantity()
    val valBase = CurrencyCatalog.convert(asset.currentValueIdr(rates), "IDR", baseCurrency, rates)
    val costBase = CurrencyCatalog.convert(asset.totalCostBasisIdr(rates), "IDR", baseCurrency, rates)
    val pnlBase = CurrencyCatalog.convert(asset.unrealizedPnLIdr(rates), "IDR", baseCurrency, rates)
    val pnlPct = asset.unrealizedPnLPct(rates)
    val pos = pnlBase >= 0.0

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(18.dp))
            .background(c.fill),
    ) {
        // Revealed background action pills (Edit | Delete)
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
                    .size(width = 50.dp, height = 46.dp)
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
                    .size(width = 50.dp, height = 46.dp)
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

        // Foreground sliding row card
        Row(
            modifier = Modifier
                .offset { IntOffset(offsetX.roundToInt(), 0) }
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(c.surface)
                .border(0.75.dp, c.hair, RoundedCornerShape(18.dp))
                .pointerInput(asset.id, maxRevealPx) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            offsetX = (offsetX + dragAmount).coerceIn(-maxRevealPx, 0f)
                        },
                        onDragEnd = {
                            offsetX = if (offsetX < -maxRevealPx * 0.4f) -maxRevealPx else 0f
                        },
                        onDragCancel = {
                            offsetX = if (offsetX < -maxRevealPx * 0.4f) -maxRevealPx else 0f
                        },
                    )
                }
                .clickable {
                    if (offsetX < -10f) offsetX = 0f else onTap()
                }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(MikaShapes.Tile)
                    .background(if (pos) c.okSoft else c.badSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    MikaIcons.Chart,
                    contentDescription = null,
                    tint = if (pos) c.ok else c.bad,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (asset.symbol.equals(asset.name, ignoreCase = true)) asset.name else "${asset.symbol} (${asset.name})",
                    style = MikaType.BodyStrong,
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val avgStr = CurrencyCatalog.formatClean(CurrencyCatalog.convert(asset.avgBuyPriceIdr(rates), "IDR", baseCurrency, rates), baseCurrency, baseCurrency)
                val qtyStr = String.format(Locale.US, "%.6f", qty).trimEnd('0').trimEnd('.')
                Text(
                    text = if (hideBalances) "••••" else "Qty: $qtyStr • Avg: $avgStr",
                    style = FinanceNumType.Caption,
                    color = c.ink3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (hideBalances) "••••" else CurrencyCatalog.formatClean(valBase, baseCurrency, baseCurrency),
                    style = FinanceNumType.Body,
                    color = c.ink,
                )
                if (costBase > 0.0) {
                    Text(
                        text = if (hideBalances) "••••" else "${CurrencyCatalog.formatClean(pnlBase, baseCurrency, baseCurrency, signed = true)} (${String.format(Locale.US, "%+.1f%%", pnlPct)})",
                        style = FinanceNumType.Badge,
                        color = if (pos) c.ok else c.bad,
                    )
                }
            }
        }
    }
}
