package com.wangzan101.mika.triggers.ui

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.wangzan101.mika.toolkit.ui.ToolkitInputField
import com.wangzan101.mika.toolkit.ui.ToolkitModalDialog
import com.wangzan101.mika.toolkit.ui.ToolkitPillChip
import com.wangzan101.mika.triggers.PlaceTriggerKind
import com.wangzan101.mika.triggers.PlaceTriggerManager
import com.wangzan101.mika.triggers.PlaceTriggerRule
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.components.SegmentedControl
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.components.mikaPressClickable
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaSpace
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch

@Composable
fun PlaceTriggersScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val manager = remember { app.placeTriggers }
    val state by manager.state.collectAsState()
    val routines by app.routines.routines.collectAsState()
    val scope = rememberCoroutineScope()
    val c = MikaTheme.colors

    var hasLocPerm by remember { mutableStateOf(manager.hasLocationPermission(context)) }
    var showAddDialog by remember { mutableStateOf(false) }

    val reqLocPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasLocPerm = granted || manager.hasLocationPermission(context)
    }

    PageScaffold(title = stringResource(R.string.pt_title), onBack = onBack) {
        GroupCard {
            ListRow(
                icon = MikaIcons.Route,
                tone = if (state.monitoringEnabled) TileTone.Ok else TileTone.Neutral,
                title = stringResource(R.string.pt_monitor_title),
                subtitle = state.lastEventNote.ifBlank { stringResource(R.string.pt_monitor_sub) },
                first = true,
            ) {
                MikaSwitch(checked = state.monitoringEnabled, onCheckedChange = manager::setMonitoring)
            }
            if (!hasLocPerm) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.pt_perm_hint), style = MikaType.Caption, color = c.warn)
                    MikaButton(
                        text = stringResource(R.string.pt_grant_loc),
                        onClick = { reqLocPerm.launch(Manifest.permission.ACCESS_FINE_LOCATION) },
                        kind = ButtonKind.Tonal,
                        size = ButtonSize.Small,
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
            GroupLabel("${stringResource(R.string.pt_rules_heading)} (${state.rules.size})")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolkitPillChip(
                    label = stringResource(R.string.pt_check_now),
                    onClick = {
                        scope.launch {
                            val res = manager.evaluateNow()
                            Toast.makeText(
                                context,
                                if (res.isEmpty()) context.getString(R.string.pt_no_match) else res.joinToString("\n"),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                )
                ToolkitPillChip(label = "+ ${stringResource(R.string.pt_add_rule)}", selected = true, onClick = { showAddDialog = true })
            }
        }

        GroupCard {
            if (state.rules.isEmpty()) {
                Text(stringResource(R.string.pt_empty), style = MikaType.Caption, color = c.ink3, modifier = Modifier.padding(16.dp))
            } else {
                state.rules.forEachIndexed { idx, rule ->
                    val desc = if (rule.kind == PlaceTriggerKind.WifiSsid) {
                        "Wi-Fi: ${rule.ssid}"
                    } else {
                        "GPS (${rule.radiusMeters}m): ${String.format("%.4f, %.4f", rule.latitude, rule.longitude)}"
                    }
                    ListRow(
                        icon = if (rule.kind == PlaceTriggerKind.WifiSsid) MikaIcons.Ripple else MikaIcons.Globe,
                        tone = if (rule.enabled) TileTone.Accent else TileTone.Neutral,
                        title = rule.name,
                        subtitle = desc,
                        first = idx == 0,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            ToolkitPillChip(label = stringResource(R.string.tk_run), onClick = {
                                scope.launch {
                                    Toast.makeText(context, manager.runRuleActions(rule), Toast.LENGTH_SHORT).show()
                                }
                            })
                            MikaSwitch(checked = rule.enabled, onCheckedChange = { manager.toggleRule(rule.id, it) })
                            Icon(
                                imageVector = MikaIcons.Trash,
                                contentDescription = stringResource(R.string.delete),
                                tint = c.bad,
                                modifier = Modifier
                                    .size(20.dp)
                                    .mikaPressClickable(clipShape = MikaShapes.Pill) { manager.deleteRule(rule.id) }
                                    .padding(1.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddPlaceTriggerDialog(
            manager = manager,
            routineIds = routines.map { it.id to it.name },
            onDismiss = { showAddDialog = false },
            onSave = { rule ->
                manager.addRule(rule)
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun AddPlaceTriggerDialog(
    manager: PlaceTriggerManager,
    routineIds: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onSave: (PlaceTriggerRule) -> Unit,
) {
    val context = LocalContext.current
    val c = MikaTheme.colors
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(PlaceTriggerKind.WifiSsid) }
    var ssid by remember { mutableStateOf(manager.currentWifiSsid()) }
    var latText by remember { mutableStateOf("") }
    var lonText by remember { mutableStateOf("") }
    var radiusText by remember { mutableStateOf("150") }
    var dndChoice by remember { mutableStateOf<Boolean?>(true) }
    var volText by remember { mutableStateOf("") }
    var selectedRoutineId by remember { mutableStateOf<String?>(null) }

    ToolkitModalDialog(onDismissRequest = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.pt_add_rule), style = MikaType.Title.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
            SegmentedControl(
                options = listOf("Wi-Fi SSID", "GPS Geofence"),
                selected = if (kind == PlaceTriggerKind.WifiSsid) 0 else 1,
                onSelect = { kind = if (it == 0) PlaceTriggerKind.WifiSsid else PlaceTriggerKind.Geofence },
            )
            ToolkitInputField(value = name, onValueChange = { name = it }, hint = stringResource(R.string.pt_rule_name_hint))

            if (kind == PlaceTriggerKind.WifiSsid) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToolkitInputField(value = ssid, onValueChange = { ssid = it }, hint = "Wi-Fi SSID", modifier = Modifier.weight(1f))
                    MikaButton(
                        text = stringResource(R.string.pt_use_current),
                        onClick = {
                            val cur = manager.currentWifiSsid()
                            if (cur.isNotEmpty()) ssid = cur
                            else Toast.makeText(context, context.getString(R.string.pt_wifi_unknown), Toast.LENGTH_SHORT).show()
                        },
                        kind = ButtonKind.Secondary,
                        size = ButtonSize.Small,
                    )
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToolkitInputField(value = latText, onValueChange = { latText = it }, hint = "Latitude", modifier = Modifier.weight(1f))
                    ToolkitInputField(value = lonText, onValueChange = { lonText = it }, hint = "Longitude", modifier = Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToolkitInputField(value = radiusText, onValueChange = { radiusText = it }, hint = "Radius (m)", numeric = true, modifier = Modifier.weight(1f))
                    MikaButton(
                        text = stringResource(R.string.pt_use_current),
                        onClick = {
                            val loc = manager.currentLocation()
                            if (loc != null) {
                                latText = String.format("%.6f", loc.first)
                                lonText = String.format("%.6f", loc.second)
                            } else {
                                Toast.makeText(context, context.getString(R.string.pt_loc_unknown), Toast.LENGTH_SHORT).show()
                            }
                        },
                        kind = ButtonKind.Secondary,
                        size = ButtonSize.Small,
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ToolkitPillChip(label = "DND On", selected = dndChoice == true, onClick = { dndChoice = true })
                ToolkitPillChip(label = "DND Off", selected = dndChoice == false, onClick = { dndChoice = false })
                ToolkitPillChip(label = stringResource(R.string.tk_skip), selected = dndChoice == null, onClick = { dndChoice = null })
            }
            ToolkitInputField(value = volText, onValueChange = { volText = it }, hint = stringResource(R.string.tk_routine_vol_hint), numeric = true)
            if (routineIds.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    routineIds.take(3).forEach { (rid, rname) ->
                        ToolkitPillChip(
                            label = rname.take(14),
                            selected = selectedRoutineId == rid,
                            onClick = { selectedRoutineId = if (selectedRoutineId == rid) null else rid },
                        )
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                MikaButton(text = stringResource(R.string.cancel), onClick = onDismiss, kind = ButtonKind.Text, size = ButtonSize.Small)
                MikaButton(
                    text = stringResource(R.string.save),
                    onClick = {
                        val cleanName = name.trim()
                        if (cleanName.isNotEmpty()) {
                            onSave(
                                PlaceTriggerRule(
                                    id = "",
                                    name = cleanName,
                                    kind = kind,
                                    ssid = ssid.trim(),
                                    latitude = latText.toDoubleOrNull() ?: 0.0,
                                    longitude = lonText.toDoubleOrNull() ?: 0.0,
                                    radiusMeters = radiusText.toIntOrNull()?.coerceIn(30, 5000) ?: 150,
                                    routineId = selectedRoutineId,
                                    dndOn = dndChoice,
                                    mediaVolumePct = volText.toIntOrNull()?.coerceIn(0, 100),
                                ),
                            )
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
