package com.wangzan101.mika.finance.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

internal enum class FinanceDockTab {
    Overview,
    Wallet,
    Assets,
    Spending,
    Bills,
}

internal enum class DockMenuOpen {
    None,
    SectionsLeft,
    CreateCenter,
    MoreRight,
}

/**
 * Floating 3-button bottom navigation & creation dock matching the user's screenshots:
 * Left section speed dial (`Assets`, `Bills`, `Spending`, `Wallet`),
 * Center `+` creation sheet (`Add Transaction`, `Log by Chat`, `Scan Receipt` UNLOCKED, `Add Card`, `Add Cash`, `Add Bill`, `Add Asset`),
 * Right grid speed dial (`Settings`, `Overview`).
 */
@Composable
internal fun FinanceBottomDock(
    activeTab: FinanceDockTab,
    openMenu: DockMenuOpen,
    onSetOpenMenu: (DockMenuOpen) -> Unit,
    onSelectTab: (FinanceDockTab) -> Unit,
    onOpenSettings: () -> Unit,
    onAddTransaction: () -> Unit,
    onLogByChat: () -> Unit,
    onScanReceipt: () -> Unit,
    onAddCard: () -> Unit,
    onAddCash: () -> Unit,
    onAddBill: () -> Unit,
    onAddAsset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MikaTheme.colors
    val scrimVisible = openMenu != DockMenuOpen.None

    Box(modifier = modifier.fillMaxSize()) {
        if (scrimVisible) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.56f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSetOpenMenu(DockMenuOpen.None) },
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Left vertical section speed dial (Assets, Bills, Spending, Wallet)
            AnimatedVisibility(
                visible = openMenu == DockMenuOpen.SectionsLeft,
                enter = fadeIn() + slideInVertically { it / 3 },
                exit = fadeOut() + slideOutVertically { it / 3 },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SpeedDialItem(
                        icon = MikaIcons.Briefcase,
                        label = stringResource(R.string.finance_tab_assets),
                        active = activeTab == FinanceDockTab.Assets,
                        onClick = {
                            onSetOpenMenu(DockMenuOpen.None)
                            onSelectTab(FinanceDockTab.Assets)
                        },
                    )
                    SpeedDialItem(
                        icon = MikaIcons.Calendar,
                        label = stringResource(R.string.finance_tab_bills),
                        active = activeTab == FinanceDockTab.Bills,
                        onClick = {
                            onSetOpenMenu(DockMenuOpen.None)
                            onSelectTab(FinanceDockTab.Bills)
                        },
                    )
                    SpeedDialItem(
                        icon = MikaIcons.ShoppingCart,
                        label = stringResource(R.string.finance_tab_spending),
                        active = activeTab == FinanceDockTab.Spending,
                        onClick = {
                            onSetOpenMenu(DockMenuOpen.None)
                            onSelectTab(FinanceDockTab.Spending)
                        },
                    )
                    SpeedDialItem(
                        icon = MikaIcons.CreditCard,
                        label = stringResource(R.string.finance_tab_cards),
                        active = activeTab == FinanceDockTab.Wallet,
                        onClick = {
                            onSetOpenMenu(DockMenuOpen.None)
                            onSelectTab(FinanceDockTab.Wallet)
                        },
                    )
                }
            }

            // Right vertical speed dial (Settings, Overview)
            AnimatedVisibility(
                visible = openMenu == DockMenuOpen.MoreRight,
                enter = fadeIn() + slideInVertically { it / 3 },
                exit = fadeOut() + slideOutVertically { it / 3 },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SpeedDialItem(
                        icon = MikaIcons.Gear,
                        label = stringResource(R.string.settings_title),
                        labelBeforeIcon = true,
                        onClick = {
                            onSetOpenMenu(DockMenuOpen.None)
                            onOpenSettings()
                        },
                    )
                    SpeedDialItem(
                        icon = MikaIcons.Apps,
                        label = stringResource(R.string.finance_tab_overview),
                        labelBeforeIcon = true,
                        active = activeTab == FinanceDockTab.Overview,
                        onClick = {
                            onSetOpenMenu(DockMenuOpen.None)
                            onSelectTab(FinanceDockTab.Overview)
                        },
                    )
                }
            }

            // Center '+' Action Menu Card (all items 100% unlocked!)
            AnimatedVisibility(
                visible = openMenu == DockMenuOpen.CreateCenter,
                enter = fadeIn() + slideInVertically { it / 3 },
                exit = fadeOut() + slideOutVertically { it / 3 },
                modifier = Modifier.padding(bottom = 16.dp),
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(min = 230.dp, max = 276.dp)
                        .shadow(16.dp, RoundedCornerShape(22.dp))
                        .clip(RoundedCornerShape(22.dp))
                        .background(c.surface)
                        .border(1.dp, c.hair, RoundedCornerShape(22.dp))
                        .padding(vertical = 6.dp),
                ) {
                    CenterActionMenuRow(MikaIcons.SwapVert, stringResource(R.string.finance_menu_add_tx)) {
                        onSetOpenMenu(DockMenuOpen.None); onAddTransaction()
                    }
                    DockDivider()
                    CenterActionMenuRow(MikaIcons.Message, stringResource(R.string.finance_menu_log_chat)) {
                        onSetOpenMenu(DockMenuOpen.None); onLogByChat()
                    }
                    DockDivider()
                    CenterActionMenuRow(MikaIcons.PhotoCamera, stringResource(R.string.finance_scan_receipt)) {
                        onSetOpenMenu(DockMenuOpen.None); onScanReceipt()
                    }
                    DockDivider()
                    CenterActionMenuRow(MikaIcons.CreditCard, stringResource(R.string.finance_add_card)) {
                        onSetOpenMenu(DockMenuOpen.None); onAddCard()
                    }
                    DockDivider()
                    CenterActionMenuRow(MikaIcons.Plus, stringResource(R.string.finance_menu_add_cash)) {
                        onSetOpenMenu(DockMenuOpen.None); onAddCash()
                    }
                    DockDivider()
                    CenterActionMenuRow(MikaIcons.Calendar, stringResource(R.string.finance_menu_add_bill)) {
                        onSetOpenMenu(DockMenuOpen.None); onAddBill()
                    }
                    DockDivider()
                    CenterActionMenuRow(MikaIcons.Briefcase, stringResource(R.string.finance_menu_add_asset)) {
                        onSetOpenMenu(DockMenuOpen.None); onAddAsset()
                    }
                }
            }

            // Bottom 3 floating circles
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val leftIcon = when {
                    openMenu == DockMenuOpen.SectionsLeft -> MikaIcons.Close
                    activeTab == FinanceDockTab.Assets -> MikaIcons.Briefcase
                    activeTab == FinanceDockTab.Bills -> MikaIcons.Calendar
                    activeTab == FinanceDockTab.Spending -> MikaIcons.ShoppingCart
                    else -> MikaIcons.CreditCard
                }
                DockCircleButton(
                    icon = leftIcon,
                    sizeDp = 56,
                    highlighted = openMenu == DockMenuOpen.SectionsLeft,
                    onClick = {
                        onSetOpenMenu(
                            if (openMenu == DockMenuOpen.SectionsLeft) DockMenuOpen.None
                            else DockMenuOpen.SectionsLeft,
                        )
                    },
                )

                DockCircleButton(
                    icon = if (openMenu == DockMenuOpen.CreateCenter) MikaIcons.Close else MikaIcons.Plus,
                    sizeDp = 64,
                    iconSizeDp = 24,
                    highlighted = openMenu == DockMenuOpen.CreateCenter,
                    onClick = {
                        onSetOpenMenu(
                            if (openMenu == DockMenuOpen.CreateCenter) DockMenuOpen.None
                            else DockMenuOpen.CreateCenter,
                        )
                    },
                )

                DockCircleButton(
                    icon = if (openMenu == DockMenuOpen.MoreRight) MikaIcons.Close else MikaIcons.Apps,
                    sizeDp = 56,
                    highlighted = openMenu == DockMenuOpen.MoreRight,
                    onClick = {
                        onSetOpenMenu(
                            if (openMenu == DockMenuOpen.MoreRight) DockMenuOpen.None
                            else DockMenuOpen.MoreRight,
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun DockCircleButton(
    icon: ImageVector,
    sizeDp: Int,
    iconSizeDp: Int = 21,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    val c = MikaTheme.colors
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .shadow(10.dp, CircleShape)
            .clip(CircleShape)
            .background(if (highlighted) c.accentSoft else c.surface.copy(alpha = 0.96f))
            .border(1.dp, if (highlighted) c.accent else c.hair, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (highlighted) c.accent else c.ink,
            modifier = Modifier.size(iconSizeDp.dp),
        )
    }
}

@Composable
private fun SpeedDialItem(
    icon: ImageVector,
    label: String,
    labelBeforeIcon: Boolean = false,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val c = MikaTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick,
        ),
    ) {
        if (labelBeforeIcon) {
            Text(
                text = label,
                style = MikaType.BodyStrong,
                color = if (active) c.accent else c.ink,
                modifier = Modifier
                    .clip(MikaShapes.Pill)
                    .background(c.surface.copy(alpha = 0.96f))
                    .border(1.dp, c.hair, MikaShapes.Pill)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(if (active) c.accent else c.surface.copy(alpha = 0.96f))
                .border(1.dp, c.hair, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) c.onAccent else c.ink,
                modifier = Modifier.size(20.dp),
            )
        }
        if (!labelBeforeIcon) {
            Text(
                text = label,
                style = MikaType.BodyStrong,
                color = if (active) c.accent else c.ink,
                modifier = Modifier
                    .clip(MikaShapes.Pill)
                    .background(c.surface.copy(alpha = 0.96f))
                    .border(1.dp, c.hair, MikaShapes.Pill)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun CenterActionMenuRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val c = MikaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = c.ink, modifier = Modifier.size(19.dp))
        Text(
            text = label,
            style = MikaType.Body.copy(fontWeight = FontWeight.Medium),
            color = c.ink,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DockDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(0.6.dp)
            .background(MikaTheme.colors.hair),
    )
}
