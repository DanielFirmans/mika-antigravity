package com.wangzan101.mika.finance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.finance.FinanceCategoryDef
import com.wangzan101.mika.finance.TxType
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import java.util.Locale

internal val LocalFinanceCategoryDefs = compositionLocalOf<List<FinanceCategoryDef>> { emptyList() }

internal val CATEGORY_ICON_OPTIONS: List<Pair<String, ImageVector>> = listOf(
    "Tag" to MikaIcons.Tag,
    "Utensils" to MikaIcons.Utensils,
    "Coffee" to MikaIcons.Coffee,
    "Car" to MikaIcons.Car,
    "Plane" to MikaIcons.Plane,
    "Bolt" to MikaIcons.Bolt,
    "Home" to MikaIcons.Home,
    "ShoppingCart" to MikaIcons.ShoppingCart,
    "ShoppingBag" to MikaIcons.ShoppingBag,
    "HeartPulse" to MikaIcons.HeartPulse,
    "Gamepad" to MikaIcons.Gamepad,
    "Briefcase" to MikaIcons.Briefcase,
    "TrendingUp" to MikaIcons.TrendingUp,
    "Coins" to MikaIcons.Coins,
    "Bank" to MikaIcons.Bank,
    "Wallet" to MikaIcons.Wallet,
    "Gift" to MikaIcons.Gift,
    "GraduationCap" to MikaIcons.GraduationCap,
    "Wifi" to MikaIcons.Wifi,
    "Receipt" to MikaIcons.Receipt,
)

internal val CATEGORY_COLOR_OPTIONS: List<Long> = listOf(
    0xFF34C759L, // Emerald
    0xFF0A84FFL, // Royal Blue
    0xFFF59E0BL, // Amber
    0xFFA78BFAL, // Violet
    0xFFFF5A5FL, // Coral
    0xFF38BDF8L, // Sky
    0xFF14B8A6L, // Teal
    0xFFEC4899L, // Pink
    0xFF6366F1L, // Indigo
    0xFF94A3B8L, // Slate
)

internal fun categoryIconForKey(key: String): ImageVector =
    CATEGORY_ICON_OPTIONS.firstOrNull { it.first.equals(key, ignoreCase = true) }?.second ?: MikaIcons.Tag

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
    customDefs: List<FinanceCategoryDef> = LocalFinanceCategoryDefs.current,
): FinanceCategoryVisual {
    val c = MikaTheme.colors
    val isDark = c.bg.red < 0.2f
    if (pending) {
        return FinanceCategoryVisual(
            icon = MikaIcons.Receipt,
            tint = Color(0xFFF59E0B),
            container = if (isDark) Color(0xFF332610) else Color(0xFFFEF3C7),
        )
    }
    if (txType == TxType.Transfer) {
        return FinanceCategoryVisual(
            icon = MikaIcons.Arrow,
            tint = Color(0xFF60A5FA),
            container = if (isDark) Color(0xFF17273E) else Color(0xFFDBEAFE),
        )
    }

    val customDef = customDefs.firstOrNull { it.name.equals(category.trim(), ignoreCase = true) }
    if (customDef != null) {
        // colorHex is 0xAARRGGBB stored as Long
        val resolvedTint = Color((customDef.colorHex and 0xFFFFFFFFL).toInt())
        return FinanceCategoryVisual(
            icon = categoryIconForKey(customDef.iconKey),
            tint = resolvedTint,
            container = if (isDark) resolvedTint.copy(alpha = 0.20f) else resolvedTint.copy(alpha = 0.14f),
        )
    }

    val key = category.trim().lowercase(Locale.ROOT)
    return when {
        key.contains("makan") || key.contains("jajan") || key.contains("food") ||
            key.contains("kopi") || key.contains("coffee") || key.contains("bensin") ||
            key.contains("lunch") || key.contains("dinner") -> FinanceCategoryVisual(
            icon = if (key.contains("kopi") || key.contains("coffee")) MikaIcons.Coffee else MikaIcons.Utensils,
            tint = Color(0xFF4ADE80),
            container = if (isDark) Color(0xFF142D1C) else Color(0xFFDCFCE7),
        )
        key.contains("transport") || key.contains("car") || key.contains("grab") ||
            key.contains("gojek") || key.contains("fuel") -> FinanceCategoryVisual(
            icon = MikaIcons.Car,
            tint = Color(0xFF38BDF8),
            container = if (isDark) Color(0xFF112939) else Color(0xFFE0F2FE),
        )
        key.contains("flight") || key.contains("travel") || key.contains("hotel") -> FinanceCategoryVisual(
            icon = MikaIcons.Plane,
            tint = Color(0xFF38BDF8),
            container = if (isDark) Color(0xFF112939) else Color(0xFFE0F2FE),
        )
        key.contains("util") || key.contains("listrik") || key.contains("air") ||
            key.contains("tagihan") || key.contains("bill") || key.contains("sub") -> FinanceCategoryVisual(
            icon = MikaIcons.Bolt,
            tint = Color(0xFF22C55E),
            container = if (isDark) Color(0xFF112C1B) else Color(0xFFDCFCE7),
        )
        key.contains("home") || key.contains("house") || key.contains("kost") ||
            key.contains("rent") || key.contains("family") -> FinanceCategoryVisual(
            icon = MikaIcons.Home,
            tint = Color(0xFF60A5FA),
            container = if (isDark) Color(0xFF16273E) else Color(0xFFDBEAFE),
        )
        key.contains("belanja") || key.contains("shop") || key.contains("grocer") -> FinanceCategoryVisual(
            icon = MikaIcons.ShoppingCart,
            tint = Color(0xFFA78BFA),
            container = if (isDark) Color(0xFF231D3A) else Color(0xFFEDE9FE),
        )
        key.contains("health") || key.contains("kesehatan") || key.contains("obat") -> FinanceCategoryVisual(
            icon = MikaIcons.HeartPulse,
            tint = Color(0xFFFF5A5F),
            container = if (isDark) Color(0xFF35171A) else Color(0xFFFEE2E2),
        )
        key.contains("hiburan") || key.contains("game") || key.contains("entertain") -> FinanceCategoryVisual(
            icon = MikaIcons.Gamepad,
            tint = Color(0xFFEC4899),
            container = if (isDark) Color(0xFF34182B) else Color(0xFFFCE7F3),
        )
        key.contains("gaji") || key.contains("salary") || key.contains("income") ||
            key.contains("bonus") -> FinanceCategoryVisual(
            icon = MikaIcons.Briefcase,
            tint = Color(0xFF34D399),
            container = if (isDark) Color(0xFF122C24) else Color(0xFFD1FAE5),
        )
        key.contains("invest") || key.contains("saham") || key.contains("crypto") -> FinanceCategoryVisual(
            icon = MikaIcons.TrendingUp,
            tint = Color(0xFF0A84FF),
            container = if (isDark) Color(0xFF16273E) else Color(0xFFDBEAFE),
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
    val radius = (size.value * 0.28f).dp
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(vis.container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = vis.icon,
            contentDescription = null,
            tint = vis.tint,
            modifier = Modifier.size((size.value * 0.50f).dp),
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
