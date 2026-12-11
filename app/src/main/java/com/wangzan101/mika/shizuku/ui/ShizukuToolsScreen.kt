package com.wangzan101.mika.shizuku.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.shizuku.InstalledAppInfo
import com.wangzan101.mika.toolkit.ui.ToolkitInputField
import com.wangzan101.mika.toolkit.ui.ToolkitPillChip
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaSpace
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun ShizukuToolsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val manager = remember { app.shizukuTools }
    val scope = rememberCoroutineScope()
    val c = MikaTheme.colors

    val shellReady = manager.isShellConnected()
    var apps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var ramLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var busyRam by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        apps = manager.listUserApps()
    }

    PageScaffold(title = stringResource(R.string.sz_title), onBack = onBack) {
        GroupCard {
            ListRow(
                icon = MikaIcons.Terminal,
                tone = if (shellReady) TileTone.Ok else TileTone.Warn,
                title = stringResource(if (shellReady) R.string.sz_shell_ready else R.string.sz_shell_needed),
                subtitle = stringResource(R.string.sz_shell_sub),
                first = true,
            )
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.sz_timeout_label), style = MikaType.Label, color = c.ink2)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(30 to "30s", 60 to "1m", 120 to "2m", 300 to "5m", 600 to "10m").forEach { (sec, lbl) ->
                        MikaButton(
                            text = lbl,
                            onClick = {
                                scope.launch {
                                    val res = manager.setScreenTimeoutSeconds(sec)
                                    Toast.makeText(context, res.fold(onSuccess = { it }, onFailure = { it.message ?: "Needs Shizuku" }), Toast.LENGTH_SHORT).show()
                                }
                            },
                            kind = ButtonKind.Secondary,
                            size = ButtonSize.Small,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Text(stringResource(R.string.sz_anim_label), style = MikaType.Label, color = c.ink2)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0f to "0x", 0.5f to "0.5x", 1f to "1.0x").forEach { (sc, lbl) ->
                        MikaButton(
                            text = lbl,
                            onClick = {
                                scope.launch {
                                    val res = manager.setAnimationScale(sc)
                                    Toast.makeText(context, res.fold(onSuccess = { it }, onFailure = { it.message ?: "Needs Shizuku" }), Toast.LENGTH_SHORT).show()
                                }
                            },
                            kind = ButtonKind.Secondary,
                            size = ButtonSize.Small,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(MikaSpace.S16))
        GroupLabel(stringResource(R.string.sz_ram_heading))
        GroupCard {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MikaButton(
                    text = if (busyRam) stringResource(R.string.tk_loading) else stringResource(R.string.sz_ram_btn),
                    onClick = {
                        if (!busyRam) {
                            busyRam = true
                            scope.launch {
                                val res = manager.inspectTopRamProcesses()
                                busyRam = false
                                res.onSuccess { ramLines = it }
                                    .onFailure { Toast.makeText(context, it.message ?: "Needs Shizuku", Toast.LENGTH_SHORT).show() }
                            }
                        }
                    },
                    kind = ButtonKind.Tonal,
                    size = ButtonSize.Small,
                    enabled = !busyRam,
                    modifier = Modifier.fillMaxWidth(),
                )
                ramLines.forEach { line ->
                    Text(line, style = MikaType.Micro, color = c.ink2)
                }
            }
        }

        Spacer(Modifier.height(MikaSpace.S16))
        GroupLabel("${stringResource(R.string.sz_apk_export_heading)} (${apps.size})")
        GroupCard {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                ToolkitInputField(value = search, onValueChange = { search = it }, hint = stringResource(R.string.sz_apk_search_hint))
            }
            val shown = remember(apps, search) {
                val q = search.trim()
                if (q.isEmpty()) apps.take(25)
                else apps.filter { it.label.contains(q, true) || it.packageName.contains(q, true) }.take(25)
            }
            shown.forEach { appItem ->
                ListRow(
                    icon = MikaIcons.Apps,
                    tone = TileTone.Accent,
                    title = appItem.label,
                    subtitle = "${appItem.packageName} • v${appItem.versionName} (${String.format(Locale.US, "%.1f MB", appItem.sizeMb)})",
                ) {
                    ToolkitPillChip(label = stringResource(R.string.sz_export_btn), onClick = {
                        scope.launch {
                            val res = manager.exportApkToDownloads(context, appItem)
                            Toast.makeText(
                                context,
                                res.fold(onSuccess = { "Backup: $it" }, onFailure = { it.message ?: "Export failed" }),
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    })
                }
            }
        }
    }
}
