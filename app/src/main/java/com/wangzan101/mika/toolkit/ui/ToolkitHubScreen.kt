package com.wangzan101.mika.toolkit.ui

import android.widget.Toast
import com.wangzan101.mika.ui.components.mikaPressClickable
import com.wangzan101.mika.ui.theme.MikaShapes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.toolkit.SmartRoutine
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.components.RowChevron
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaSpace
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun ToolkitHubScreen(
    onBack: () -> Unit,
    onOpenEmail: () -> Unit,
    onOpenSnapAct: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenContacts: () -> Unit,
    onOpenScreenTime: () -> Unit,
    onOpenDigest: () -> Unit,
    onOpenBriefing: () -> Unit,
    onOpenFinance: () -> Unit,
    onOpenDeepWork: () -> Unit = {},
    onOpenPlaceTriggers: () -> Unit = {},
    onOpenHabits: () -> Unit = {},
    onOpenFlashcards: () -> Unit = {},
    onOpenScamShield: () -> Unit = {},
    onOpenShizukuTools: () -> Unit = {},
) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val device = remember { app.deviceControl }
    val routinesMgr = remember { app.routines }
    val scope = rememberCoroutineScope()
    val c = MikaTheme.colors

    val torchOn by device.torchOn.collectAsState()
    var dndOn by remember { mutableStateOf(device.isDndEnabled()) }
    var mediaVol by remember { mutableIntStateOf(device.getVolumePercent("media")) }
    var ringVol by remember { mutableIntStateOf(device.getVolumePercent("ring")) }
    var brightnessPct by remember { mutableIntStateOf(device.getBrightnessPercent().coerceIn(1, 100)) }
    val routines by routinesMgr.routines.collectAsState()

    var showNewRoutine by remember { mutableStateOf(false) }

    PageScaffold(title = stringResource(R.string.tk_hub_title), onBack = onBack) {
        GroupLabel(stringResource(R.string.tk_section_hardware))
        GroupCard {
            ListRow(
                icon = MikaIcons.Sun,
                tone = if (torchOn) TileTone.Warn else TileTone.Neutral,
                title = stringResource(R.string.tk_torch_title),
                subtitle = stringResource(R.string.tk_torch_sub),
                first = true,
            ) {
                MikaSwitch(checked = torchOn, onCheckedChange = { on ->
                    val res = device.setTorch(on)
                    if (!res.ok) Toast.makeText(context, res.detail, Toast.LENGTH_SHORT).show()
                })
            }
            ListRow(
                icon = MikaIcons.Moon,
                tone = if (dndOn) TileTone.Accent else TileTone.Neutral,
                title = stringResource(R.string.tk_dnd_title),
                subtitle = if (device.hasDndPermission()) stringResource(R.string.tk_dnd_ready) else stringResource(R.string.tk_dnd_need_perm),
                onClick = if (device.hasDndPermission()) null else { { device.openDndPermissionSettings() } },
            ) {
                if (device.hasDndPermission()) {
                    MikaSwitch(checked = dndOn, onCheckedChange = { on ->
                        val res = device.setDnd(on)
                        if (res.ok) dndOn = device.isDndEnabled() else Toast.makeText(context, res.detail, Toast.LENGTH_SHORT).show()
                    })
                } else {
                    MikaButton(
                        text = stringResource(R.string.tk_grant),
                        onClick = { device.openDndPermissionSettings() },
                        kind = ButtonKind.Tonal,
                        size = ButtonSize.Small,
                    )
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.tk_vol_media), style = MikaType.Body, color = c.ink)
                    Text("$mediaVol%", style = MikaType.Caption, color = c.ink3)
                }
                Slider(
                    value = mediaVol.toFloat(),
                    onValueChange = { v ->
                        mediaVol = v.roundToInt()
                        device.setVolumePercent("media", mediaVol)
                    },
                    valueRange = 0f..100f,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.tk_vol_ring), style = MikaType.Body, color = c.ink)
                    Text("$ringVol%", style = MikaType.Caption, color = c.ink3)
                }
                Slider(
                    value = ringVol.toFloat(),
                    onValueChange = { v ->
                        ringVol = v.roundToInt()
                        device.setVolumePercent("ring", ringVol)
                    },
                    valueRange = 0f..100f,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.tk_brightness), style = MikaType.Body, color = c.ink)
                    if (device.hasWriteSettingsPermission()) {
                        Text("$brightnessPct%", style = MikaType.Caption, color = c.ink3)
                    } else {
                        ToolkitPillChip(
                            label = stringResource(R.string.tk_grant),
                            selected = true,
                            onClick = { device.openWriteSettingsSettings() },
                        )
                    }
                }
                if (device.hasWriteSettingsPermission()) {
                    Slider(
                        value = brightnessPct.toFloat(),
                        onValueChange = { v ->
                            brightnessPct = v.roundToInt()
                            device.setBrightnessPercent(brightnessPct)
                        },
                        valueRange = 1f..100f,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MikaButton(
                        text = stringResource(R.string.tk_media_prev),
                        onClick = { Toast.makeText(context, device.mediaAction("prev").detail, Toast.LENGTH_SHORT).show() },
                        kind = ButtonKind.Secondary,
                        size = ButtonSize.Small,
                        modifier = Modifier.weight(1f),
                    )
                    MikaButton(
                        text = stringResource(R.string.tk_media_play_pause),
                        onClick = { Toast.makeText(context, device.mediaAction("play_pause").detail, Toast.LENGTH_SHORT).show() },
                        kind = ButtonKind.Tonal,
                        size = ButtonSize.Small,
                        modifier = Modifier.weight(1f),
                    )
                    MikaButton(
                        text = stringResource(R.string.tk_media_next),
                        onClick = { Toast.makeText(context, device.mediaAction("next").detail, Toast.LENGTH_SHORT).show() },
                        kind = ButtonKind.Secondary,
                        size = ButtonSize.Small,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MikaButton(
                        text = stringResource(R.string.tk_panel_network),
                        onClick = { device.openConnectivityPanel(context) },
                        kind = ButtonKind.Secondary,
                        size = ButtonSize.Small,
                        modifier = Modifier.weight(1f),
                    )
                    MikaButton(
                        text = stringResource(R.string.tk_panel_display),
                        onClick = { device.openDisplaySettings(context) },
                        kind = ButtonKind.Secondary,
                        size = ButtonSize.Small,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        Spacer(Modifier.height(MikaSpace.S16))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GroupLabel(stringResource(R.string.tk_section_routines))
            ToolkitPillChip(
                label = "+ ${stringResource(R.string.tk_routine_add)}",
                selected = true,
                onClick = { showNewRoutine = true },
            )
        }
        GroupCard {
            routines.forEachIndexed { idx, rt ->
                ListRow(
                    icon = MikaIcons.Play,
                    tone = TileTone.Accent,
                    title = rt.name,
                    subtitle = rt.subtitle,
                    first = idx == 0,
                    onClick = {
                        scope.launch {
                            val logs = routinesMgr.execute(rt)
                            dndOn = device.isDndEnabled()
                            mediaVol = device.getVolumePercent("media")
                            ringVol = device.getVolumePercent("ring")
                            Toast.makeText(context, logs.joinToString(" • ").ifEmpty { rt.name }, Toast.LENGTH_SHORT).show()
                            if (rt.openBriefing) onOpenBriefing() else if (rt.openFinance) onOpenFinance()
                        }
                    },
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (rt.id.startsWith("custom_")) {
                            Icon(
                                MikaIcons.Trash,
                                contentDescription = stringResource(R.string.tk_delete),
                                tint = c.bad,
                                modifier = Modifier
                                    .size(20.dp)
                                    .mikaPressClickable(clipShape = MikaShapes.Pill) { routinesMgr.delete(rt.id) }
                                    .padding(1.dp),
                            )
                        }
                        MikaButton(
                            text = stringResource(R.string.tk_run),
                            onClick = {
                                scope.launch {
                                    val logs = routinesMgr.execute(rt)
                                    dndOn = device.isDndEnabled()
                                    mediaVol = device.getVolumePercent("media")
                                    ringVol = device.getVolumePercent("ring")
                                    Toast.makeText(context, logs.joinToString(" • ").ifEmpty { rt.name }, Toast.LENGTH_SHORT).show()
                                    if (rt.openBriefing) onOpenBriefing() else if (rt.openFinance) onOpenFinance()
                                }
                            },
                            kind = ButtonKind.Tonal,
                            size = ButtonSize.Small,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(MikaSpace.S16))
        GroupLabel(stringResource(R.string.tk_section_focus_habits))
        GroupCard {
            ListRow(
                icon = MikaIcons.Clock,
                tone = TileTone.Accent,
                title = stringResource(R.string.dw_title),
                subtitle = stringResource(R.string.tk_mod_deepwork_sub),
                first = true,
                onClick = onOpenDeepWork,
            ) { RowChevron() }
            ListRow(
                icon = MikaIcons.Wifi,
                tone = TileTone.Ok,
                title = stringResource(R.string.trig_title),
                subtitle = stringResource(R.string.tk_mod_triggers_sub),
                onClick = onOpenPlaceTriggers,
            ) { RowChevron() }
            ListRow(
                icon = MikaIcons.ListChecks,
                tone = TileTone.Ok,
                title = stringResource(R.string.hb_title),
                subtitle = stringResource(R.string.tk_mod_habits_sub),
                onClick = onOpenHabits,
            ) { RowChevron() }
        }

        Spacer(Modifier.height(MikaSpace.S16))
        GroupLabel(stringResource(R.string.tk_section_study_safety))
        val scamState by app.scamShield.state.collectAsState()
        GroupCard {
            ListRow(
                icon = MikaIcons.Book,
                tone = TileTone.Accent,
                title = stringResource(R.string.fc_title),
                subtitle = stringResource(R.string.tk_mod_flashcards_sub),
                first = true,
                onClick = onOpenFlashcards,
            ) { RowChevron() }
            ListRow(
                icon = MikaIcons.Shield,
                tone = if (scamState.enabled) TileTone.Ok else TileTone.Neutral,
                title = stringResource(R.string.scam_title),
                subtitle = stringResource(R.string.tk_mod_scam_sub),
                onClick = onOpenScamShield,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MikaSwitch(checked = scamState.enabled, onCheckedChange = app.scamShield::setEnabled)
                    RowChevron()
                }
            }
            ListRow(
                icon = MikaIcons.Terminal,
                tone = TileTone.Warn,
                title = stringResource(R.string.shizuku_tools_title),
                subtitle = stringResource(R.string.tk_mod_shizuku_sub),
                onClick = onOpenShizukuTools,
            ) { RowChevron() }
        }

        Spacer(Modifier.height(MikaSpace.S16))
        GroupLabel(stringResource(R.string.tk_section_modules))
        GroupCard {
            ListRow(
                icon = MikaIcons.Mail,
                tone = TileTone.Accent,
                title = stringResource(R.string.tk_mod_email),
                subtitle = stringResource(R.string.tk_mod_email_sub),
                first = true,
                onClick = onOpenEmail,
            ) { RowChevron() }
            ListRow(
                icon = MikaIcons.Mark,
                tone = TileTone.Ok,
                title = stringResource(R.string.tk_mod_snap_clip),
                subtitle = stringResource(R.string.tk_mod_snap_clip_sub),
                onClick = onOpenSnapAct,
            ) { RowChevron() }
            ListRow(
                icon = MikaIcons.Scan,
                tone = TileTone.Warn,
                title = stringResource(R.string.tk_mod_scanner),
                subtitle = stringResource(R.string.tk_mod_scanner_sub),
                onClick = onOpenScanner,
            ) { RowChevron() }
            ListRow(
                icon = MikaIcons.Person,
                tone = TileTone.Accent,
                title = stringResource(R.string.tk_mod_contacts),
                subtitle = stringResource(R.string.tk_mod_contacts_sub),
                onClick = onOpenContacts,
            ) { RowChevron() }
            ListRow(
                icon = MikaIcons.Clock,
                tone = TileTone.Neutral,
                title = stringResource(R.string.tk_mod_screentime),
                subtitle = stringResource(R.string.tk_mod_screentime_sub),
                onClick = onOpenScreenTime,
            ) { RowChevron() }
            ListRow(
                icon = MikaIcons.Bell,
                tone = TileTone.Neutral,
                title = stringResource(R.string.tk_mod_digest),
                subtitle = stringResource(R.string.tk_mod_digest_sub),
                onClick = onOpenDigest,
            ) { RowChevron() }
        }
    }

    if (showNewRoutine) {
        NewRoutineDialog(
            onDismiss = { showNewRoutine = false },
            onSave = { name, dnd, vol, torch ->
                routinesMgr.addCustom(name, dnd, vol, torch)
                showNewRoutine = false
            },
        )
    }
}

@Composable
private fun NewRoutineDialog(
    onDismiss: () -> Unit,
    onSave: (String, Boolean?, Int?, Boolean?) -> Unit,
) {
    val c = MikaTheme.colors
    var name by remember { mutableStateOf("") }
    var dndChoice by remember { mutableStateOf<Boolean?>(true) }
    var volText by remember { mutableStateOf("20") }
    var torchChoice by remember { mutableStateOf<Boolean?>(null) }

    ToolkitModalDialog(onDismissRequest = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.tk_routine_new_title), style = MikaType.Body.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
            ToolkitInputField(value = name, onValueChange = { name = it }, hint = stringResource(R.string.tk_routine_name_hint))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ToolkitPillChip(label = "DND On", selected = dndChoice == true, onClick = { dndChoice = true })
                ToolkitPillChip(label = "DND Off", selected = dndChoice == false, onClick = { dndChoice = false })
                ToolkitPillChip(label = stringResource(R.string.tk_skip), selected = dndChoice == null, onClick = { dndChoice = null })
            }
            ToolkitInputField(value = volText, onValueChange = { volText = it }, hint = stringResource(R.string.tk_routine_vol_hint), numeric = true)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ToolkitPillChip(label = "Torch On", selected = torchChoice == true, onClick = { torchChoice = true })
                ToolkitPillChip(label = "Torch Off", selected = torchChoice == false, onClick = { torchChoice = false })
                ToolkitPillChip(label = stringResource(R.string.tk_skip), selected = torchChoice == null, onClick = { torchChoice = null })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                MikaButton(text = stringResource(R.string.cancel), onClick = onDismiss, kind = ButtonKind.Text, size = ButtonSize.Small)
                MikaButton(
                    text = stringResource(R.string.save),
                    onClick = {
                        val clean = name.trim()
                        if (clean.isNotEmpty()) {
                            onSave(clean, dndChoice, volText.trim().toIntOrNull()?.coerceIn(0, 100), torchChoice)
                        }
                    },
                    kind = ButtonKind.Primary,
                    size = ButtonSize.Small,
                    enabled = name.trim().isNotEmpty(),
                )
            }
        }
    }
}
