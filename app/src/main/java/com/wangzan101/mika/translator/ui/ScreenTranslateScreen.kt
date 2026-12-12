package com.wangzan101.mika.translator.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.cap.phone.a11y.ScreenAccessibility
import com.wangzan101.mika.translator.TranslateDisplayMode
import com.wangzan101.mika.translator.TranslateEngineMode
import com.wangzan101.mika.translator.TranslateStore
import kotlin.math.roundToInt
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
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaSpace
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScreenTranslateScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val manager = remember { app.translator }
    val cfg by manager.config.collectAsState()
    val ui by manager.session.collectAsState()
    val a11yService by ScreenAccessibility.instance.collectAsState()
    val localModels by app.localAi.store.config.collectAsState()
    val scope = rememberCoroutineScope()

    var quickInput by remember { mutableStateOf("") }
    var quickOutput by remember { mutableStateOf<String?>(null) }
    var quickEngineUsed by remember { mutableStateOf<TranslateEngineMode?>(null) }
    var quickBusy by remember { mutableStateOf(false) }
    var quickError by remember { mutableStateOf<String?>(null) }

    PageScaffold(
        title = stringResource(R.string.translate_title),
        onBack = onBack,
    ) {
        GroupLabel(stringResource(R.string.translate_overlay_heading))
        GroupCard {
            ListRow(
                icon = MikaIcons.Globe,
                title = stringResource(R.string.translate_overlay_toggle_title),
                subtitle = stringResource(
                    if (a11yService != null) R.string.translate_overlay_toggle_sub
                    else R.string.translate_needs_accessibility
                ),
                tone = if (ui.overlayVisible) TileTone.Ok else TileTone.Accent,
                first = true,
                onClick = { manager.toggleFloatingOverlay() },
                trailing = {
                    MikaButton(
                        text = stringResource(
                            if (ui.overlayVisible) R.string.translate_hide_overlay
                            else R.string.translate_show_overlay
                        ),
                        onClick = { manager.toggleFloatingOverlay() },
                        kind = if (ui.overlayVisible) ButtonKind.Tonal else ButtonKind.Primary,
                        size = ButtonSize.Small,
                    )
                },
            )
            ui.error?.let { err ->
                Text(
                    text = err,
                    style = MikaType.Caption,
                    color = MikaTheme.colors.bad,
                    modifier = Modifier.padding(horizontal = MikaSpace.S16, vertical = 10.dp),
                )
            }
        }

        GroupLabel(stringResource(R.string.translate_display_mode_heading))
        GroupCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(MikaSpace.S16),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TranslateDisplayMode.entries.forEach { mode ->
                        val selected = cfg.displayMode == mode
                        Text(
                            text = stringResource(displayModeTitle(mode)),
                            style = MikaType.Label,
                            color = if (selected) MikaTheme.colors.onAccent else MikaTheme.colors.ink,
                            modifier = Modifier
                                .clip(MikaShapes.Pill)
                                .background(if (selected) MikaTheme.colors.accent else MikaTheme.colors.fill)
                                .clickable { manager.setDisplayMode(mode) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
                Text(
                    text = stringResource(displayModeDescription(cfg.displayMode)),
                    style = MikaType.Caption,
                    color = MikaTheme.colors.ink2,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.translate_opacity_label),
                        style = MikaType.Label,
                        color = MikaTheme.colors.ink,
                    )
                    Text(
                        text = "${(cfg.overlayOpacity * 100f).roundToInt()}%",
                        style = MikaType.Caption,
                        color = MikaTheme.colors.accent,
                    )
                }
                Slider(
                    value = cfg.overlayOpacity,
                    onValueChange = { manager.store.setOverlayOpacity(it) },
                    valueRange = 0.50f..1.0f,
                    colors = SliderDefaults.colors(
                        thumbColor = MikaTheme.colors.accent,
                        activeTrackColor = MikaTheme.colors.accent,
                        inactiveTrackColor = MikaTheme.colors.fill,
                    ),
                )
            }
        }

        GroupLabel(stringResource(R.string.translate_engine_heading))
        GroupCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(MikaSpace.S16),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val modeOptions = listOf(
                    stringResource(R.string.translate_mode_mlkit_short),
                    stringResource(R.string.translate_mode_cloud),
                    stringResource(R.string.translate_mode_local),
                )
                val selectedIdx = when (cfg.engineMode) {
                    TranslateEngineMode.MlKitOffline -> 0
                    TranslateEngineMode.CloudFast -> 1
                    TranslateEngineMode.LocalAi -> 2
                }
                SegmentedControl(
                    options = modeOptions,
                    selected = selectedIdx,
                    onSelect = { idx ->
                        manager.setMode(
                            when (idx) {
                                0 -> TranslateEngineMode.MlKitOffline
                                1 -> TranslateEngineMode.CloudFast
                                else -> TranslateEngineMode.LocalAi
                            }
                        )
                    },
                )
                Text(
                    text = stringResource(
                        when (cfg.engineMode) {
                            TranslateEngineMode.MlKitOffline -> R.string.translate_mode_mlkit_desc
                            TranslateEngineMode.CloudFast -> R.string.translate_mode_cloud_desc
                            TranslateEngineMode.LocalAi -> R.string.translate_mode_local_desc
                        }
                    ),
                    style = MikaType.Caption,
                    color = MikaTheme.colors.ink2,
                )
                if (cfg.engineMode == TranslateEngineMode.LocalAi && localModels.models.isEmpty()) {
                    Text(
                        text = stringResource(R.string.translate_local_model_missing_hint),
                        style = MikaType.Caption,
                        color = MikaTheme.colors.warn,
                    )
                }
            }
            ListRow(
                icon = MikaIcons.Shield,
                title = stringResource(R.string.translate_fallback_local_title),
                subtitle = stringResource(R.string.translate_fallback_local_sub),
                tone = TileTone.Ok,
                trailing = {
                    MikaSwitch(
                        checked = cfg.autoFallbackToLocal,
                        onCheckedChange = manager.store::setAutoFallbackToLocal,
                    )
                },
            )
        }

        GroupLabel(stringResource(R.string.translate_target_lang_heading))
        GroupCard {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(MikaSpace.S16),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TranslateStore.LANGUAGES.forEach { lang ->
                    val selected = cfg.targetLanguage == lang
                    Text(
                        text = lang,
                        style = MikaType.Label,
                        color = if (selected) MikaTheme.colors.onAccent else MikaTheme.colors.ink,
                        modifier = Modifier
                            .clip(MikaShapes.Pill)
                            .background(if (selected) MikaTheme.colors.accent else MikaTheme.colors.fill)
                            .clickable { manager.store.setTargetLanguage(lang) }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }

        GroupLabel(stringResource(R.string.translate_quick_text_heading))
        GroupCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(MikaSpace.S16),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MikaShapes.Chip)
                        .background(MikaTheme.colors.fill)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                ) {
                    if (quickInput.isEmpty()) {
                        Text(
                            text = stringResource(R.string.translate_quick_text_hint),
                            style = MikaType.Body,
                            color = MikaTheme.colors.ink3,
                        )
                    }
                    BasicTextField(
                        value = quickInput,
                        onValueChange = { quickInput = it },
                        textStyle = MikaType.Body.copy(color = MikaTheme.colors.ink),
                        cursorBrush = SolidColor(MikaTheme.colors.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                MikaButton(
                    text = stringResource(R.string.translate_quick_text_action),
                    onClick = {
                        if (quickBusy || quickInput.isBlank()) return@MikaButton
                        quickBusy = true
                        quickError = null
                        scope.launch {
                            val res = manager.translateSingleText(quickInput)
                            quickBusy = false
                            res.onSuccess { (text, mode) ->
                                quickOutput = text
                                quickEngineUsed = mode
                            }.onFailure { err ->
                                quickError = err.message ?: "Error"
                            }
                        }
                    },
                    enabled = !quickBusy && quickInput.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (quickBusy) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(text = stringResource(R.string.translate_scanning), style = MikaType.Caption, color = MikaTheme.colors.ink2)
                    }
                }

                quickError?.let { err ->
                    Text(text = err, style = MikaType.Caption, color = MikaTheme.colors.bad)
                }

                quickOutput?.let { out ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MikaShapes.Chip)
                            .background(MikaTheme.colors.accentSoft)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(text = cfg.targetLanguage, style = MikaType.Label, color = MikaTheme.colors.accent)
                            quickEngineUsed?.let { used ->
                                Text(
                                    text = when (used) {
                                        TranslateEngineMode.MlKitOffline -> "ML Kit"
                                        TranslateEngineMode.CloudFast -> "Cloud"
                                        TranslateEngineMode.LocalAi -> "Local AI"
                                    },
                                    style = MikaType.Micro,
                                    color = MikaTheme.colors.accent,
                                )
                            }
                        }
                        Text(text = out, style = MikaType.Body, color = MikaTheme.colors.ink)
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun displayModeTitle(mode: TranslateDisplayMode): Int = when (mode) {
    TranslateDisplayMode.LiveAuto -> R.string.translate_mode_live_auto
    TranslateDisplayMode.FullScreenInPlace -> R.string.translate_mode_inplace
    TranslateDisplayMode.AreaSelect -> R.string.translate_mode_area
    TranslateDisplayMode.FixedRegionLive -> R.string.translate_mode_fixed_live
    TranslateDisplayMode.ComicManga -> R.string.translate_mode_comic
    TranslateDisplayMode.FloatingPanel -> R.string.translate_mode_panel
}

private fun displayModeDescription(mode: TranslateDisplayMode): Int = when (mode) {
    TranslateDisplayMode.LiveAuto -> R.string.translate_mode_live_auto_desc
    TranslateDisplayMode.FullScreenInPlace -> R.string.translate_mode_inplace_desc
    TranslateDisplayMode.AreaSelect -> R.string.translate_mode_area_desc
    TranslateDisplayMode.FixedRegionLive -> R.string.translate_mode_fixed_live_desc
    TranslateDisplayMode.ComicManga -> R.string.translate_mode_comic_desc
    TranslateDisplayMode.FloatingPanel -> R.string.translate_mode_panel_desc
}
