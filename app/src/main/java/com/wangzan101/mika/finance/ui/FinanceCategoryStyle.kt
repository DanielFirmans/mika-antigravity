package com.wangzan101.mika.finance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.finance.TxType
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import java.util.Locale

internal data class FinanceCategoryVisual(
    val icon: ImageVector,
    val tint: Color,
    val container: Color,
)

@Composable
internal fun categoryVisual(
    category: String,
    txType: TxType = TxType.Charge,
    pending: Boolean = false,
): FinanceCategoryVisual {
    val c = MikaTheme.colors
    if (pending) {
        return FinanceCategoryVisual(
            icon = MikaIcons.Receipt,
            tint = Color(0xFFF59E0B),
            container = Color(0xFF332610).takeIf { c.bg.red < 0.2f } ?: Color(0xFFFEF3C7),
        )
    }
    if (txType == TxType.Transfer) {
        return FinanceCategoryVisual(
            icon = MikaIcons.Arrow,
            tint = Color(0xFF60A5FA),
            container = Color(0xFF17273E).takeIf { c.bg.red < 0.2f } ?: Color(0xFFDBEAFE),
        )
    }
    val key = category.trim().lowercase(Locale.ROOT)
    val isDark = c.bg.red < 0.2f && c.bg.green < 0.2f
    return when {
        key.contains("jajan") || key.contains("makan") || key.contains("food") ||
            key.contains("kopi") || key.contains("coffee") || key.contains("cafe") ||
            key.contains("snack") || key.contains("resto") -> FinanceCategoryVisual(
            icon = MikaIcons.Utensils,
            tint = Color(0xFF4ADE80),
            container = if (isDark) Color(0xFF142D1C) else Color(0xFFDCFCE7),
        )
        key.contains("util") || key.contains("listrik") || key.contains("internet") ||
            key.contains("wifi") || key.contains("pulsa") || key.contains("tagihan") ||
            key.contains("bill") || key.contains("token") -> FinanceCategoryVisual(
            icon = MikaIcons.Bolt,
            tint = Color(0xFF22C55E),
            container = if (isDark) Color(0xFF112C1B) else Color(0xFFDCFCE7),
        )
        key.contains("house") || key.contains("rumah") || key.contains("sewa") ||
            key.contains("kost") || key.contains("rent") -> FinanceCategoryVisual(
            icon = MikaIcons.Home,
            tint = Color(0xFF60A5FA),
            container = if (isDark) Color(0xFF16273E) else Color(0xFFDBEAFE),
        )
        key.contains("belanja") || key.contains("shop") || key.contains("mart") ||
            key.contains("grocery") || key.contains("minimarket") -> FinanceCategoryVisual(
            icon = MikaIcons.ShoppingCart,
            tint = Color(0xFFA78BFA),
            container = if (isDark) Color(0xFF231D3A) else Color(0xFFEDE9FE),
        )
        key.contains("transport") || key.contains("bensin") || key.contains("ojol") ||
            key.contains("parkir") || key.contains("tol") || key.contains("travel") -> FinanceCategoryVisual(
            icon = MikaIcons.Globe,
            tint = Color(0xFF38BDF8),
            container = if (isDark) Color(0xFF112939) else Color(0xFFE0F2FE),
        )
        key.contains("gaji") || key.contains("salary") || key.contains("income") ||
            key.contains("bonus") || txType == TxType.Payment -> FinanceCategoryVisual(
            icon = MikaIcons.Briefcase,
            tint = Color(0xFF34D399),
            container = if (isDark) Color(0xFF122C24) else Color(0xFFD1FAE5),
        )
        key.contains("transfer") -> FinanceCategoryVisual(
            icon = MikaIcons.SwapVert,
            tint = Color(0xFF60A5FA),
            container = if (isDark) Color(0xFF16273E) else Color(0xFFDBEAFE),
        )
        else -> FinanceCategoryVisual(
            icon = MikaIcons.Tag,
            tint = Color(0xFF4ADE80),
            container = if (isDark) Color(0xFF142B1B) else Color(0xFFDCFCE7),
        )
    }
}

@Composable
internal fun CategoryIconBadge(
    category: String,
    txType: TxType = TxType.Charge,
    pending: Boolean = false,
    size: Dp = 36.dp,
) {
    val vis = categoryVisual(category = category, txType = txType, pending = pending)
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(vis.container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = vis.icon,
            contentDescription = null,
            tint = vis.tint,
            modifier = Modifier.size(size * 0.52f),
        )
    }
}

@Composable
internal fun CategoryMiniIcon(
    category: String,
    modifier: Modifier = Modifier,
    size: Dp = 14.dp,
    tintOverride: Color? = null,
) {
    val vis = categoryVisual(category = category)
    Icon(
        imageVector = vis.icon,
        contentDescription = null,
        tint = tintOverride ?: vis.tint,
        modifier = modifier.size(size),
    )
}
