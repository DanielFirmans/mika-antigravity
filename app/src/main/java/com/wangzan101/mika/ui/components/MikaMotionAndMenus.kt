package com.wangzan101.mika.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

/** Sharp tabular numeric typography matching Worthful's high-legibility financial numbers. */
object FinanceNumType {
    val Hero = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 33.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.8).sp,
        fontFeatureSettings = "tnum",
    )
    val Title = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.4).sp,
        fontFeatureSettings = "tnum",
    )
    val Body = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.2).sp,
        fontFeatureSettings = "tnum",
    )
    val Caption = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = (-0.1).sp,
        fontFeatureSettings = "tnum",
    )
    val Badge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
    )
}

/**
 * Attaches lightweight GPU spring press-scale ([targetScale]) driven by an existing [interactionSource],
 * placed BEFORE `.clip`/`.background`/`.clickable` so the background & ripple both scale harmoniously.
 */
fun Modifier.mikaPressScale(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    targetScale: Float = 0.965f,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val reduce = MikaTheme.reduceMotion
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !reduce) targetScale else 1f,
        animationSpec = if (reduce) snap() else spring(dampingRatio = 0.75f, stiffness = 750f),
        label = "mika-press-scale",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Lightweight GPU-only tactile press-down micro-interaction (~120ms spring scale),
 * sharing one [MutableInteractionSource] so clicks and press physics stay 100% synchronized.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.mikaPressClickable(
    enabled: Boolean = true,
    targetScale: Float = 0.965f,
    clipShape: Shape? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val reduce = MikaTheme.reduceMotion
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !reduce) targetScale else 1f,
        animationSpec = if (reduce) snap() else spring(dampingRatio = 0.75f, stiffness = 750f),
        label = "mika-press",
    )
    val base = this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .let { if (clipShape != null) it.clip(clipShape) else it }
    if (onLongClick != null) {
        base.combinedClickable(
            interactionSource = source,
            indication = LocalIndication.current,
            enabled = enabled,
            role = Role.Button,
            onClick = onClick,
            onLongClick = onLongClick,
        )
    } else {
        base.clickable(
            interactionSource = source,
            indication = LocalIndication.current,
            enabled = enabled,
            role = Role.Button,
            onClick = onClick,
        )
    }
}

val MikaDropdownShape = RoundedCornerShape(18.dp)

/**
 * Unified rounded popover dropdown with subtle border, smooth elevation, and consistent padding
 * replacing sharp default Material boxes across Finance, Downloads, Translate, and Chat.
 */
@Composable
fun MikaDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    minWidth: Dp = 188.dp,
    maxWidth: Dp = 276.dp,
    offset: DpOffset = DpOffset(0.dp, 6.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = MikaTheme.colors
    val container = if (c.isDark) Color(0xFF1A1D24) else c.surface
    val borderColor = if (c.isDark) Color.White.copy(alpha = 0.11f) else c.hair
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        offset = offset,
        shape = MikaDropdownShape,
        containerColor = container,
        tonalElevation = 0.dp,
        shadowElevation = 12.dp,
        border = BorderStroke(0.9.dp, borderColor),
        modifier = modifier.widthIn(min = minWidth, max = maxWidth),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 4.dp),
            content = content,
        )
    }
}

/** Styled row inside [MikaDropdownMenu] with optional leading icon, active highlight, trailing icon, and divider. */
@Composable
fun MikaDropdownItem(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    subtitle: String? = null,
    selected: Boolean = false,
    trailingIcon: ImageVector? = null,
    tint: Color? = null,
    showDividerBelow: Boolean = true,
) {
    val c = MikaTheme.colors
    val effectiveTint = tint ?: if (selected) c.accent else c.ink
    val rowSource = remember { MutableInteractionSource() }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 2.dp)
                .mikaPressScale(interactionSource = rowSource)
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) c.accentSoft.copy(alpha = 0.55f) else Color.Transparent)
                .clickable(
                    interactionSource = rowSource,
                    indication = androidx.compose.foundation.LocalIndication.current,
                    role = Role.Button,
                    onClick = onClick,
                )
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (tint != null) tint else if (selected) c.accent else c.ink2,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = label,
                    style = MikaType.Body.copy(
                        fontSize = 14.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = effectiveTint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MikaType.Micro,
                        color = c.ink3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            when {
                trailingIcon != null -> Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = c.ink3,
                    modifier = Modifier.size(15.dp),
                )
                selected -> Icon(
                    imageVector = MikaIcons.Check,
                    contentDescription = null,
                    tint = c.accent,
                    modifier = Modifier.size(15.dp),
                )
                else -> Spacer(Modifier.size(15.dp))
            }
        }
        if (showDividerBelow) {
            HorizontalDivider(
                color = c.hair.copy(alpha = 0.65f),
                thickness = 0.65.dp,
                modifier = Modifier.padding(horizontal = 14.dp),
            )
        }
    }
}

@Composable
fun MikaDropdownDivider(modifier: Modifier = Modifier) {
    val c = MikaTheme.colors
    HorizontalDivider(
        color = c.hair,
        thickness = 1.dp,
        modifier = modifier.padding(vertical = 4.dp),
    )
}
