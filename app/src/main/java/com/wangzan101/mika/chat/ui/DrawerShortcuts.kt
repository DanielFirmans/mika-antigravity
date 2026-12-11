package com.wangzan101.mika.chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.chat.DrawerShortcutId
import com.wangzan101.mika.chat.DrawerShortcutsCatalog
import com.wangzan101.mika.settings.FeatureFlags
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

/**
 * Uniform 2x3 customizable sidebar shortcut grid (up to [DrawerShortcutsCatalog.MAX_SHORTCUTS] identical tiles).
 * Every tile shares exact dimensions ([70.dp] height, 1/3 row width) and icon-over-label typography.
 */
@Composable
internal fun DrawerShortcuts(
    assistantNickname: String,
    onBrowser: () -> Unit,
    onTeach: () -> Unit,
    onCalls: () -> Unit,
    onMeeting: () -> Unit,
    onQuickCapture: () -> Unit,
    onBriefing: () -> Unit,
    onReminders: () -> Unit,
    onGhostMemory: () -> Unit,
    onGhostPure: () -> Unit,
    onPlans: () -> Unit,
    onMemory: () -> Unit,
    onPersonal: () -> Unit,
    onScreens: () -> Unit,
    onDownloads: () -> Unit,
    onScreenTranslate: () -> Unit,
    onDocFinder: () -> Unit,
    onFinance: () -> Unit = {},
    onToolkit: () -> Unit = {},
    onDeepWork: () -> Unit = {},
    onPlaceTriggers: () -> Unit = {},
    onHabits: () -> Unit = {},
    onVault: () -> Unit = {},
    onScamShield: () -> Unit = {},
    onFlashcards: () -> Unit = {},
    onShizukuTools: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val c = MikaTheme.colors
    val context = LocalContext.current
    val flags = remember(context) { FeatureFlags.get(context) }
    val selected by remember(flags) { flags.drawerShortcutsChanges() }.collectAsState(flags.drawerShortcuts())
    var customizing by remember { mutableStateOf(false) }

    fun trigger(id: DrawerShortcutId) = when (id) {
        DrawerShortcutId.Browser -> onBrowser()
        DrawerShortcutId.Teach -> onTeach()
        DrawerShortcutId.Calls -> onCalls()
        DrawerShortcutId.Meeting -> onMeeting()
        DrawerShortcutId.QuickCapture -> onQuickCapture()
        DrawerShortcutId.Briefing -> onBriefing()
        DrawerShortcutId.Reminders -> onReminders()
        DrawerShortcutId.GhostMemory -> onGhostMemory()
        DrawerShortcutId.GhostPure -> onGhostPure()
        DrawerShortcutId.Plans -> onPlans()
        DrawerShortcutId.Memory -> onMemory()
        DrawerShortcutId.Personal -> onPersonal()
        DrawerShortcutId.Screens -> onScreens()
        DrawerShortcutId.Downloads -> onDownloads()
        DrawerShortcutId.ScreenTranslate -> onScreenTranslate()
        DrawerShortcutId.DocFinder -> onDocFinder()
        DrawerShortcutId.Finance -> onFinance()
        DrawerShortcutId.Toolkit -> onToolkit()
        DrawerShortcutId.DeepWork -> onDeepWork()
        DrawerShortcutId.PlaceTriggers -> onPlaceTriggers()
        DrawerShortcutId.Habits -> onHabits()
        DrawerShortcutId.Vault -> onVault()
        DrawerShortcutId.ScamShield -> onScamShield()
        DrawerShortcutId.Flashcards -> onFlashcards()
        DrawerShortcutId.ShizukuTools -> onShizukuTools()
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.drawer_shortcuts_header),
                style = MikaType.Label,
                color = c.ink3,
                modifier = Modifier.padding(start = 4.dp),
            )
            Row(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.drawer_shortcuts_customize)) { customizing = true }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("drawer-customize-shortcuts"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(MikaIcons.Edit, null, Modifier.size(12.dp), tint = c.ink3)
                Text(stringResource(R.string.drawer_shortcuts_customize), style = MikaType.Hint, color = c.ink3)
            }
        }

        selected.chunked(3).forEach { rowItems ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowItems.forEach { id ->
                    Shortcut(
                        icon = shortcutIcon(id),
                        label = shortcutLabel(id, assistantNickname),
                        tag = id.tag,
                        onClick = { trigger(id) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(3 - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }

    if (customizing) {
        DrawerShortcutsCustomizeSheet(
            selected = selected,
            assistantNickname = assistantNickname,
            onSave = { flags.setDrawerShortcuts(it) },
            onDismiss = { customizing = false },
        )
    }
}

private fun shortcutIcon(id: DrawerShortcutId): ImageVector = when (id) {
    DrawerShortcutId.Browser -> MikaIcons.Globe
    DrawerShortcutId.Teach -> MikaIcons.Hand
    DrawerShortcutId.Calls -> MikaIcons.Handset
    DrawerShortcutId.Meeting -> MikaIcons.Mic
    DrawerShortcutId.QuickCapture -> MikaIcons.New
    DrawerShortcutId.Briefing -> MikaIcons.Clock
    DrawerShortcutId.Reminders -> MikaIcons.Bell
    DrawerShortcutId.GhostMemory -> MikaIcons.Eye
    DrawerShortcutId.GhostPure -> MikaIcons.EyeOff
    DrawerShortcutId.Plans -> MikaIcons.Calendar
    DrawerShortcutId.Memory -> MikaIcons.Book
    DrawerShortcutId.Personal -> MikaIcons.Spark
    DrawerShortcutId.Screens -> MikaIcons.Phone
    DrawerShortcutId.Downloads -> MikaIcons.Download
    DrawerShortcutId.ScreenTranslate -> MikaIcons.Globe
    DrawerShortcutId.DocFinder -> MikaIcons.Search
    DrawerShortcutId.Finance -> MikaIcons.Chart
    DrawerShortcutId.Toolkit -> MikaIcons.Apps
    DrawerShortcutId.DeepWork -> MikaIcons.Clock
    DrawerShortcutId.PlaceTriggers -> MikaIcons.Route
    DrawerShortcutId.Habits -> MikaIcons.ListChecks
    DrawerShortcutId.Vault -> MikaIcons.Lock
    DrawerShortcutId.ScamShield -> MikaIcons.Shield
    DrawerShortcutId.Flashcards -> MikaIcons.Book
    DrawerShortcutId.ShizukuTools -> MikaIcons.Terminal
}

@Composable
private fun shortcutLabel(id: DrawerShortcutId, assistantNickname: String): String = when (id) {
    DrawerShortcutId.Browser -> stringResource(R.string.drawer_browser)
    DrawerShortcutId.Teach -> stringResource(R.string.teach_title_named, assistantNickname)
    DrawerShortcutId.Calls -> stringResource(R.string.drawer_calls)
    DrawerShortcutId.Meeting -> stringResource(R.string.drawer_meeting)
    DrawerShortcutId.QuickCapture -> stringResource(R.string.drawer_quick_capture)
    DrawerShortcutId.Briefing -> stringResource(R.string.drawer_briefing)
    DrawerShortcutId.Reminders -> stringResource(R.string.reminders_title)
    DrawerShortcutId.GhostMemory -> stringResource(R.string.ghost_mode_short)
    DrawerShortcutId.GhostPure -> stringResource(R.string.ghost_pure_short)
    DrawerShortcutId.Plans -> stringResource(R.string.drawer_plans)
    DrawerShortcutId.Memory -> stringResource(R.string.memory_and_skills)
    DrawerShortcutId.Personal -> assistantNickname
    DrawerShortcutId.Screens -> stringResource(R.string.screens_title)
    DrawerShortcutId.Downloads -> stringResource(R.string.downloads_short)
    DrawerShortcutId.ScreenTranslate -> stringResource(R.string.translate_short)
    DrawerShortcutId.DocFinder -> stringResource(R.string.docfinder_short)
    DrawerShortcutId.Finance -> stringResource(R.string.finance_short)
    DrawerShortcutId.Toolkit -> stringResource(R.string.toolkit_short)
    DrawerShortcutId.DeepWork -> stringResource(R.string.dw_short)
    DrawerShortcutId.PlaceTriggers -> stringResource(R.string.trig_short)
    DrawerShortcutId.Habits -> stringResource(R.string.hb_short)
    DrawerShortcutId.Vault -> stringResource(R.string.vault_short)
    DrawerShortcutId.ScamShield -> stringResource(R.string.scam_short)
    DrawerShortcutId.Flashcards -> stringResource(R.string.fc_short)
    DrawerShortcutId.ShizukuTools -> stringResource(R.string.shizuku_short)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DrawerShortcutsCustomizeSheet(
    selected: List<DrawerShortcutId>,
    assistantNickname: String,
    onSave: (List<DrawerShortcutId>) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    var draft by remember(selected) { mutableStateOf(selected) }
    val unselected = remember(draft) { DrawerShortcutId.entries.filter { it !in draft } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        shape = MikaShapes.SheetTop,
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 16.dp)
                .testTag("drawer-shortcuts-sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.drawer_shortcuts_customize_title), style = MikaType.BodyStrong, color = c.ink)
                    Text(
                        stringResource(R.string.drawer_shortcuts_customize_sub, draft.size, DrawerShortcutsCatalog.MAX_SHORTCUTS),
                        style = MikaType.Hint,
                        color = c.ink3,
                    )
                }
                TextButton(onClick = { draft = DrawerShortcutsCatalog.DEFAULT }) {
                    Text(stringResource(R.string.drawer_shortcuts_reset), color = c.accent)
                }
            }

            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                item("hdr-selected") {
                    Text(
                        stringResource(R.string.drawer_shortcuts_active),
                        style = MikaType.Label,
                        color = c.ink3,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
                itemsIndexed(draft, key = { _, id -> "sel-${id.name}" }) { idx, id ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.fill.copy(alpha = 0.65f))
                            .clickable(enabled = draft.size > DrawerShortcutsCatalog.MIN_SHORTCUTS) {
                                draft = DrawerShortcutsCatalog.toggle(draft, id)
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(shortcutIcon(id), null, Modifier.size(18.dp), tint = c.accent)
                        Text(shortcutLabel(id, assistantNickname), style = MikaType.Body, color = c.ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { draft = DrawerShortcutsCatalog.move(draft, idx, -1) }, enabled = idx > 0, modifier = Modifier.size(32.dp)) {
                            Icon(MikaIcons.Up, null, Modifier.size(16.dp), tint = if (idx > 0) c.ink2 else c.ink3.copy(alpha = 0.35f))
                        }
                        IconButton(onClick = { draft = DrawerShortcutsCatalog.move(draft, idx, 1) }, enabled = idx < draft.lastIndex, modifier = Modifier.size(32.dp)) {
                            Icon(MikaIcons.Down, null, Modifier.size(16.dp), tint = if (idx < draft.lastIndex) c.ink2 else c.ink3.copy(alpha = 0.35f))
                        }
                        if (draft.size > DrawerShortcutsCatalog.MIN_SHORTCUTS) {
                            IconButton(onClick = { draft = DrawerShortcutsCatalog.toggle(draft, id) }, modifier = Modifier.size(32.dp)) {
                                Icon(MikaIcons.Close, null, Modifier.size(15.dp), tint = c.ink2)
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }

                if (unselected.isNotEmpty()) {
                    item("div") {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = c.hair.copy(alpha = 0.5f))
                        Text(
                            stringResource(R.string.drawer_shortcuts_available),
                            style = MikaType.Label,
                            color = c.ink3,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                    itemsIndexed(unselected, key = { _, id -> "avail-${id.name}" }) { _, id ->
                        val canAdd = draft.size < DrawerShortcutsCatalog.MAX_SHORTCUTS
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = canAdd) {
                                    draft = DrawerShortcutsCatalog.toggle(draft, id)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(shortcutIcon(id), null, Modifier.size(18.dp), tint = if (canAdd) c.ink2 else c.ink3)
                            Text(
                                shortcutLabel(id, assistantNickname),
                                style = MikaType.Body,
                                color = if (canAdd) c.ink else c.ink3,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Icon(MikaIcons.Plus, null, Modifier.size(16.dp), tint = if (canAdd) c.accent else c.ink3.copy(alpha = 0.4f))
                        }
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel), color = c.ink2)
                }
                TextButton(onClick = {
                    onSave(draft)
                    onDismiss()
                }) {
                    Text(stringResource(R.string.save), color = c.accent)
                }
            }
        }
    }
}

private val ShortcutShape = RoundedCornerShape(14.dp)

/** Uniform drawer card tile: icon on top, 1-line label below, shared by every slot in the 2x3 grid. */
@Composable
private fun Shortcut(icon: ImageVector, label: String, tag: String, onClick: () -> Unit, modifier: Modifier) {
    val c = MikaTheme.colors
    Column(
        modifier.height(70.dp).clip(ShortcutShape).background(c.fill)
            .clickable(role = Role.Button, onClick = onClick).testTag(tag)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(icon, null, Modifier.size(21.dp), tint = c.ink)
        Text(label, style = MikaType.Hint, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** 底部的设置:浅灰圆底的齿轮 + 文字。 */
@Composable
internal fun SettingsEntry(onClick: () -> Unit) {
    val c = MikaTheme.colors
    Row(
        Modifier.height(46.dp).clip(ShortcutShape).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp).testTag("drawer-settings"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(c.fill), contentAlignment = Alignment.Center) {
            Icon(MikaIcons.Gear, null, Modifier.size(18.dp), tint = c.ink)
        }
        Text(stringResource(R.string.settings_title), style = MikaType.Body, color = c.ink)
    }
}
