package com.wangzan101.mika.chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.settings.ModelChoice
import com.wangzan101.mika.ui.components.RadioRow
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

/** Always-visible quick model switcher pill beside `+` in the composer (Antigravity style). */
@Composable
fun MainModelChip(ui: MainModelUi, onClick: () -> Unit, onReset: () -> Unit, modifier: Modifier = Modifier) {
    if (!ui.available) return
    val label = ui.label ?: ui.globalLabel ?: return
    val c = MikaTheme.colors
    val tint = if (ui.fallback) c.warn else c.ink2
    val activeEffort = ui.effort ?: ui.globalEffort
    val effortSuffix = if (activeEffort != null && ui.efforts.isNotEmpty()) " · $activeEffort" else ""
    val customOverride = ui.override != null || ui.fallback

    Row(
        modifier
            .heightIn(min = 32.dp)
            .clip(CircleShape)
            .background(if (customOverride) c.accentSoft else c.neutralSoft)
            .border(0.75.dp, if (customOverride) c.accent.copy(alpha = 0.45f) else c.glassEdge, CircleShape)
            .clickable(onClickLabel = stringResource(R.string.chat_model_switch), onClick = onClick)
            .padding(start = 9.dp, end = if (customOverride) 2.dp else 9.dp)
            .testTag("main-model-chip"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(MikaIcons.Spark, null, Modifier.size(13.dp), tint = if (customOverride && !ui.fallback) c.accent else tint)
        Text(
            text = "$label$effortSuffix",
            modifier = Modifier.widthIn(max = 156.dp),
            style = MikaType.Hint,
            color = if (customOverride && !ui.fallback) c.ink else tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (customOverride) {
            Box(
                Modifier.size(26.dp).clip(CircleShape).clickable(onClickLabel = stringResource(R.string.chat_model_reset), onClick = onReset)
                    .testTag("main-model-chip-reset"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(MikaIcons.Close, stringResource(R.string.chat_model_reset), Modifier.size(12.dp), tint = c.ink3)
            }
        } else {
            Icon(MikaIcons.Down, null, Modifier.size(13.dp), tint = c.ink3)
        }
    }
}

/** Per-conversation model & reasoning effort sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainModelSheet(
    ui: MainModelUi,
    onPick: (ModelChoice?) -> Unit,
    onMore: () -> Unit,
    onDismiss: () -> Unit,
    onPickEffort: (String?) -> Unit = {},
) {
    val c = MikaTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        shape = MikaShapes.SheetTop,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp).testTag("main-model-sheet")) {
            Text(stringResource(R.string.chat_model_sheet_title), Modifier.padding(horizontal = 16.dp), style = MikaType.BodyStrong, color = c.ink)
            Text(stringResource(R.string.chat_model_sheet_note), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MikaType.Caption, color = c.ink3)
            if (ui.fallback) {
                Text(stringResource(R.string.chat_model_unavailable), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MikaType.Caption, color = c.warn)
            }
            if (ui.efforts.isNotEmpty()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EffortPill(
                        label = stringResource(R.string.thinking_level_follow_short),
                        selected = ui.effort == null,
                        onClick = { onPickEffort(null) },
                    )
                    ui.efforts.forEach { level ->
                        EffortPill(
                            label = level,
                            selected = ui.effort == level,
                            onClick = { onPickEffort(level) },
                        )
                    }
                }
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                item(key = "follow") {
                    RadioRow(
                        title = stringResource(R.string.chat_model_chip_follow),
                        subtitle = ui.globalLabel?.let { stringResource(R.string.chat_model_follow_note, it) }
                            ?: stringResource(R.string.chat_model_follow_none),
                        selected = ui.override == null,
                        first = true,
                        onClick = { onPick(null); onDismiss() },
                    )
                }
                items(ui.options, key = { it.choice.toString() }) { option ->
                    RadioRow(
                        title = option.title,
                        subtitle = if (option.group) stringResource(R.string.chat_model_group_members, option.memberCount) else option.subtitle,
                        selected = ui.override == option.choice,
                        onClick = { onPick(option.choice); onDismiss() },
                    )
                }
                item(key = "more") {
                    RadioRow(
                        title = stringResource(R.string.chat_model_more),
                        selected = false,
                        onClick = { onDismiss(); onMore() },
                    )
                }
            }
        }
    }
}

@Composable
private fun EffortPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = MikaTheme.colors
    Box(
        Modifier
            .clip(CircleShape)
            .background(if (selected) c.accentSoft else c.fill)
            .border(0.75.dp, if (selected) c.accent else c.hair, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            style = MikaType.Hint,
            color = if (selected) c.accent else c.ink2,
            maxLines = 1,
        )
    }
}
