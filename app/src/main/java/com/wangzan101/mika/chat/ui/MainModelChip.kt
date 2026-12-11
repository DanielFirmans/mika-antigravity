package com.wangzan101.mika.chat.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.antigravity.AgyAccountUi
import com.wangzan101.mika.core.model.antigravity.AgyQuotaEntry
import com.wangzan101.mika.settings.ModelChoice
import com.wangzan101.mika.settings.ProviderConfig
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import com.wangzan101.mika.ui.theme.animationsOff
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val EffortBlue = Color(0xFF4D93F8)
private val EffortViolet = Color(0xFF8B5CF6)
private val SliderStartBlue = Color(0xFF4D93F8)
private val SliderMidViolet = Color(0xFF9333EA)
private val SliderEndPurple = Color(0xFFA855F7)
private val SliderTrackGlow = Color(0xFFA855F7)
private val ClaudeCoral = Color(0xFFE07A5F)

private data class StarParticle(val yFrac: Float, val phase: Float, val brightness: Float, val speedScale: Float)

private val GEMINI_STARFIELD: List<StarParticle> = List(22) { idx ->
    val golden = 0.6180339887498949
    val h1 = (((idx + 1) * 2654435761L) % 4294967296L).toInt().ushr(8).mod(1000) / 1000f
    val h2 = (((idx + 1) * 29L * 2654435761L) % 4294967296L).toInt().ushr(8).mod(1000) / 1000f
    StarParticle(
        yFrac = 0.12f + 0.76f * ((idx * 7 % 22) / 21f),
        phase = (((idx + 1) * golden) % 1.0).toFloat(),
        brightness = 0.5f + 0.5f * h1,
        speedScale = 0.85f + 0.3f * h2,
    )
}

/** Antigravity-styled model switcher pill inside the composer bottom bar. */
@Composable
fun MainModelChip(ui: MainModelUi, onClick: () -> Unit, onReset: () -> Unit, modifier: Modifier = Modifier) {
    if (!ui.available) return
    val rawLabel = ui.label ?: ui.globalLabel ?: return
    val c = MikaTheme.colors
    val customOverride = ui.override != null || ui.fallback
    val (formattedName, builtInBadge) = remember(rawLabel, ui.group) {
        if (ui.group) rawLabel to null else formatCompactModelLabel(rawLabel)
    }
    val activeEffort = (ui.effort ?: ui.globalEffort)?.takeIf { ui.efforts.isNotEmpty() }
    val effortText = remember(activeEffort, builtInBadge) {
        (activeEffort ?: builtInBadge)?.let(::formatEffortLabel)
    }
    val tint = if (ui.fallback) c.warn else c.ink

    Row(
        modifier
            .heightIn(min = 34.dp)
            .clip(CircleShape)
            .background(if (ui.fallback) c.warnSoft else if (customOverride) c.accentSoft else c.fill)
            .border(
                1.dp,
                when {
                    ui.fallback -> c.warn.copy(alpha = 0.5f)
                    customOverride -> c.accent.copy(alpha = 0.45f)
                    else -> c.edge
                },
                CircleShape,
            )
            .clickable(onClickLabel = stringResource(R.string.chat_model_switch), onClick = onClick)
            .padding(start = 10.dp, end = if (customOverride) 4.dp else 10.dp)
            .testTag("main-model-chip"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ModelFamilyIcon(modelId = rawLabel, isGroup = ui.group, size = 15.dp)
        Row(
            Modifier.widthIn(max = 260.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = formattedName,
                modifier = Modifier.weight(1f, fill = false),
                style = MikaType.Hint.copy(fontWeight = FontWeight.Medium),
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (effortText != null) {
                Text(
                    text = effortText,
                    style = MikaType.Hint.copy(fontWeight = FontWeight.SemiBold),
                    color = EffortViolet,
                    maxLines = 1,
                )
            }
        }
        if (customOverride) {
            Box(
                Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .clickable(onClickLabel = stringResource(R.string.chat_model_reset), onClick = onReset)
                    .testTag("main-model-chip-reset"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(MikaIcons.Close, stringResource(R.string.chat_model_reset), Modifier.size(12.dp), tint = c.ink3)
            }
        } else {
            Icon(MikaIcons.Down, null, Modifier.size(12.dp), tint = c.ink3)
        }
    }
}

/** Antigravity-styled model picker sheet with icon rows, gradient Reasoning Effort slider, and View Usage sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainModelSheet(
    ui: MainModelUi,
    onPick: (ModelChoice?) -> Unit,
    onMore: () -> Unit,
    onDismiss: () -> Unit,
    onPickEffort: (String?) -> Unit = {},
    onPickOption: ((MainModelOption?) -> Unit)? = null,
) {
    val c = MikaTheme.colors
    var usageSheetOpen by remember { mutableStateOf(false) }

    val selectOption: (MainModelOption?) -> Unit = { opt ->
        if (onPickOption != null) onPickOption(opt)
        else onPick(opt?.choice)
    }

    val activeModelId = ui.label ?: ui.globalLabel
    val activeBaseKey = activeModelId?.let(::modelEffortBaseKey)
    val activeEffortBadge = activeModelId?.let { formatModelDisplay(it).second }
    val groupedRows = remember(ui.options, ui.override, activeEffortBadge, ui.effort, ui.globalEffort) {
        groupModelOptions(
            options = ui.options,
            overrideChoice = ui.override,
            preferredEffort = ui.effort ?: ui.globalEffort ?: activeEffortBadge,
        )
    }
    val siblingEffortOptions = remember(ui.options, ui.override, activeModelId, activeBaseKey) {
        if (ui.efforts.isNotEmpty() || activeBaseKey == null) emptyList()
        else {
            val selectedOpt = ui.options.firstOrNull { it.choice != null && it.choice == ui.override }
                ?: ui.options.firstOrNull { (it.modelId ?: it.title) == activeModelId }
            val pid = selectedOpt?.providerId
            ui.options.filter { opt ->
                !opt.group &&
                    (pid == null || opt.providerId == pid) &&
                    modelEffortBaseKey(opt.modelId ?: opt.title) == activeBaseKey &&
                    formatModelDisplay(opt.modelId ?: opt.title).second != null
            }.distinctBy { formatModelDisplay(it.modelId ?: it.title).second }
                .sortedBy { siblingEffortRank(formatModelDisplay(it.modelId ?: it.title).second) }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        shape = MikaShapes.SheetTop,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 10.dp)
                .testTag("main-model-sheet"),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.model_picker_header),
                    style = MikaType.Caption.copy(fontWeight = FontWeight.Medium),
                    color = c.ink3,
                )
                Spacer(Modifier.weight(1f))
                if (ui.override != null) {
                    Text(
                        text = stringResource(R.string.chat_model_chip_follow),
                        style = MikaType.Caption.copy(fontWeight = FontWeight.Medium),
                        color = c.accent,
                        modifier = Modifier
                            .clip(MikaShapes.Pill)
                            .clickable { selectOption(null); onDismiss() }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            if (ui.fallback) {
                Text(
                    text = stringResource(R.string.chat_model_unavailable),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    style = MikaType.Caption,
                    color = c.warn,
                )
            }
            LazyColumn(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                item(key = "follow") {
                    val isDefaultSelected = ui.override == null
                    AntigravityModelRow(
                        title = stringResource(R.string.chat_model_chip_follow),
                        effortBadge = null,
                        subtitle = ui.globalLabel?.let { stringResource(R.string.chat_model_follow_note, formatCompactModelLabel(it).first) }
                            ?: stringResource(R.string.chat_model_follow_none),
                        selected = isDefaultSelected,
                        modelId = ui.globalLabel,
                        isGroup = ui.group && ui.override == null,
                        providerKind = null,
                        onClick = { selectOption(null); onDismiss() },
                    )
                }
                items(
                    items = groupedRows,
                    key = { g ->
                        val o = g.representative
                        if (o.group) o.choice?.toString() ?: o.title
                        else "g:${o.providerId}:${modelEffortBaseKey(o.modelId ?: o.title)}"
                    },
                ) { grouped ->
                    val option = grouped.representative
                    val rawName = option.modelId ?: option.title
                    val formattedName = remember(rawName, option.group) {
                        if (option.group) option.title else formatCompactModelLabel(rawName).first
                    }
                    val sub = if (option.group) stringResource(R.string.chat_model_group_members, option.memberCount) else option.subtitle
                    AntigravityModelRow(
                        title = formattedName,
                        effortBadge = grouped.badge?.let(::formatEffortLabel),
                        subtitle = sub,
                        selected = grouped.selected,
                        modelId = rawName,
                        isGroup = option.group,
                        providerKind = option.providerKind,
                        onClick = { selectOption(option); onDismiss() },
                    )
                }
                item(key = "more") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onDismiss(); onMore() }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(MikaIcons.Apps, null, Modifier.size(18.dp), tint = c.ink3)
                        Text(
                            text = stringResource(R.string.chat_model_more),
                            modifier = Modifier.weight(1f),
                            style = MikaType.Body,
                            color = c.ink2,
                            maxLines = 1,
                        )
                        Icon(MikaIcons.Chevron, null, Modifier.size(14.dp), tint = c.ink3)
                    }
                }
            }

            if (ui.efforts.isNotEmpty()) {
                HorizontalDivider(color = c.hair, thickness = 0.75.dp, modifier = Modifier.padding(vertical = 6.dp))
                val stops: List<String?> = remember(ui.efforts) { listOf(null) + ui.efforts }
                val currentIdx = stops.indexOf(ui.effort).takeIf { it >= 0 } ?: 0
                val displayEffort = (ui.effort ?: ui.globalEffort)?.let(::formatEffortLabel)
                    ?: stringResource(R.string.thinking_level_follow_short)
                ReasoningEffortSliderSection(
                    activeLabel = displayEffort,
                    stopsCount = stops.size,
                    selectedIndex = currentIdx,
                    onSelectIndex = { idx -> onPickEffort(stops.getOrNull(idx)) },
                )
            } else if (siblingEffortOptions.size >= 2) {
                HorizontalDivider(color = c.hair, thickness = 0.75.dp, modifier = Modifier.padding(vertical = 6.dp))
                val activeBadge = activeModelId?.let { formatModelDisplay(it).second }
                val currentIdx = siblingEffortOptions.indexOfFirst {
                    formatModelDisplay(it.modelId ?: it.title).second == activeBadge
                }.coerceAtLeast(0)
                val displayEffort = activeBadge?.let(::formatEffortLabel) ?: ""
                ReasoningEffortSliderSection(
                    activeLabel = displayEffort,
                    stopsCount = siblingEffortOptions.size,
                    selectedIndex = currentIdx,
                    onSelectIndex = { idx ->
                        siblingEffortOptions.getOrNull(idx)?.let { selectOption(it) }
                    },
                )
            }

            HorizontalDivider(color = c.hair, thickness = 0.75.dp, modifier = Modifier.padding(top = 8.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { usageSheetOpen = true }
                    .padding(horizontal = 20.dp, vertical = 14.dp)
                    .testTag("main-model-view-usage"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GaugeIcon(Modifier.size(18.dp), color = c.ink2)
                Text(
                    text = stringResource(R.string.model_picker_view_usage),
                    modifier = Modifier.weight(1f),
                    style = MikaType.Body,
                    color = c.ink,
                    maxLines = 1,
                )
                Icon(MikaIcons.Chevron, null, Modifier.size(15.dp), tint = c.ink3)
            }
        }
    }

    if (usageSheetOpen) {
        UsageQuotaSheet(onDismiss = { usageSheetOpen = false })
    }
}

@Composable
private fun AntigravityModelRow(
    title: String,
    effortBadge: String?,
    subtitle: String?,
    selected: Boolean,
    modelId: String?,
    isGroup: Boolean,
    providerKind: ProviderConfig.Kind?,
    onClick: () -> Unit,
) {
    val c = MikaTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) c.fill else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ModelFamilyIcon(modelId = modelId, isGroup = isGroup, providerKind = providerKind, size = 18.dp)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = title,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MikaType.Body.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (effortBadge != null) {
                    Text(
                        text = effortBadge,
                        style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold),
                        color = EffortViolet,
                        maxLines = 1,
                    )
                }
            }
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
        if (selected) {
            Icon(MikaIcons.Check, null, Modifier.size(16.dp), tint = c.ink)
        }
    }
}

@Composable
private fun ReasoningEffortSliderSection(
    activeLabel: String,
    stopsCount: Int,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
) {
    val c = MikaTheme.colors
    val context = LocalContext.current
    val reduceMotion = remember(context) { animationsOff(context) }
    var widthPx by remember { mutableIntStateOf(0) }
    val clampedIndex = selectedIndex.coerceIn(0, (stopsCount - 1).coerceAtLeast(0))
    val targetFraction = if (stopsCount <= 1) 1f else clampedIndex.toFloat() / (stopsCount - 1).toFloat()
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 120),
        label = "effort-thumb-fraction",
    )
    // Scale Gemini starfield speed, star density & glow with reasoning intensity across all models.
    val energy = (0.20f + 0.80f * animatedFraction).coerceIn(0.2f, 1f)
    val labelColor by animateColorAsState(
        targetValue = lerp(EffortBlue, SliderEndPurple, targetFraction),
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 180),
        label = "effort-label-color",
    )
    val phase = if (reduceMotion) 0.25f else rememberInfiniteTransition(label = "gemini-effort-fx").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "gemini-effort-phase",
    ).value

    fun pickFromX(x: Float) {
        if (widthPx <= 0 || stopsCount <= 1) return
        val thumbR = widthPx.coerceAtMost(96) * 0.18f
        val usable = (widthPx - 2 * thumbR).coerceAtLeast(1f)
        val norm = ((x - thumbR) / usable).coerceIn(0f, 1f)
        val target = (norm * (stopsCount - 1)).roundToInt().coerceIn(0, stopsCount - 1)
        onSelectIndex(target)
    }

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.model_picker_reasoning_effort),
                style = MikaType.Body.copy(fontWeight = FontWeight.Medium),
                color = c.ink,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = activeLabel,
                style = MikaType.Body.copy(fontWeight = FontWeight.SemiBold),
                color = labelColor,
            )
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(17.dp))
                .clipToBounds()
                .onSizeChanged { widthPx = it.width }
                .pointerInput(stopsCount, widthPx) {
                    detectTapGestures { pos -> pickFromX(pos.x) }
                }
                .pointerInput(stopsCount, widthPx) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        pickFromX(change.position.x)
                    }
                }
                .testTag("reasoning-effort-slider"),
        ) {
            val h = size.height
            val r = h / 2f
            val pad = r
            val usable = (size.width - 2 * pad).coerceAtLeast(1f)
            val thumbX = pad + animatedFraction * usable

            // Inactive background capsule
            drawRoundRect(
                color = c.fill,
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = CornerRadius(r, r),
            )

            // Active gradient fill bar up to thumb center + subtle violet glow halo
            val fillRight = (thumbX + r * 0.4f).coerceAtMost(size.width)
            drawRoundRect(
                color = SliderTrackGlow.copy(alpha = 0.18f * energy),
                topLeft = Offset.Zero,
                size = Size((fillRight + 3.dp.toPx()).coerceAtMost(size.width), h),
                cornerRadius = CornerRadius(r, r),
            )
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(SliderStartBlue, SliderMidViolet, SliderEndPurple),
                    startX = 0f,
                    endX = fillRight.coerceAtLeast(h),
                ),
                topLeft = Offset.Zero,
                size = Size(fillRight, h),
                cornerRadius = CornerRadius(r, r),
            )

            // Clipped Gemini energy sweep & animated drifting starfield for every model
            clipRect(left = 0f, top = 0f, right = fillRight, bottom = h) {
                if (!reduceMotion && fillRight > h) {
                    val sweepSpan = fillRight + h * 1.4f
                    val sweepPhase = (phase * 1.5f) % 1f
                    val sweepStart = -h * 0.7f + sweepPhase * sweepSpan
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.24f * energy), Color.Transparent),
                            start = Offset(sweepStart, 0f),
                            end = Offset(sweepStart + h * 1.1f, h),
                        ),
                        topLeft = Offset(0f, 0f),
                        size = Size(fillRight, h),
                    )
                }

                val activeStars = (GEMINI_STARFIELD.size * (0.35f + 0.65f * energy)).roundToInt().coerceIn(5, GEMINI_STARFIELD.size)
                val speedFactor = 0.6f + 1.2f * energy
                for (i in 0 until activeStars) {
                    val star = GEMINI_STARFIELD[i]
                    val t = if (reduceMotion) star.phase else (star.phase + phase * speedFactor * star.speedScale) % 1f
                    val sx = (fillRight - r * 0.35f) * (1f - t)
                    if (sx > 2.dp.toPx() && sx < thumbX - r * 0.45f) {
                        val edgeFade = when {
                            t < 0.14f -> t / 0.14f
                            t > 0.85f -> (1f - t) / 0.15f
                            else -> 1f
                        }.coerceIn(0f, 1f)
                        val starAlpha = (0.45f + 0.5f * star.brightness) * (0.55f + 0.45f * energy) * edgeFade
                        val radiusPx = (1.1f + 0.9f * star.brightness).dp.toPx()
                        drawCircle(
                            color = Color(0xFFF5F3FF).copy(alpha = starAlpha),
                            radius = radiusPx,
                            center = Offset(sx, star.yFrac * h),
                        )
                    }
                }
            }

            // Discrete stop dots across the track
            if (stopsCount > 1) {
                for (i in 0 until stopsCount) {
                    val dotX = pad + (i.toFloat() / (stopsCount - 1)) * usable
                    drawCircle(
                        color = if (i <= clampedIndex) Color.White.copy(alpha = 0.72f) else c.ink3.copy(alpha = 0.5f),
                        radius = 2.dp.toPx(),
                        center = Offset(dotX, h / 2f),
                    )
                }
            }

            // Luminous white circular thumb
            drawCircle(
                color = Color.Black.copy(alpha = 0.25f),
                radius = r - 2.dp.toPx(),
                center = Offset(thumbX, h / 2f + 1.dp.toPx()),
            )
            drawCircle(
                color = Color.White,
                radius = r - 3.dp.toPx(),
                center = Offset(thumbX, h / 2f),
            )
        }
    }
}

/** Antigravity-styled quota & daily usage bottom sheet opened via `View Usage >`. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UsageQuotaSheet(onDismiss: () -> Unit) {
    val c = MikaTheme.colors
    val context = LocalContext.current
    val app = context.applicationContext as? MikaApp
    val agyStateFlow = app?.antigravity?.state
    val agyState = agyStateFlow?.collectAsState()?.value

    LaunchedEffect(app) {
        val mgr = app?.antigravity ?: return@LaunchedEffect
        val signed = mgr.state.value.accounts.filter { it.signedIn }
        for (acct in signed) {
            if (acct.quota == null && !acct.quotaLoading) {
                mgr.checkQuota(acct.id)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        shape = MikaShapes.SheetTop,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp)
                .testTag("model-usage-sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.model_usage_title), style = MikaType.Title, color = c.ink)
                Spacer(Modifier.weight(1f))
                if (app != null && agyState?.accounts?.any { it.signedIn } == true) {
                    val loading = agyState.quotaLoading || agyState.accounts.any { it.quotaLoading }
                    if (loading) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = c.accent, strokeWidth = 2.dp)
                    } else {
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .clickable {
                                    agyState.accounts.filter { it.signedIn }.forEach { app.antigravity.checkQuota(it.id) }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(MikaIcons.Refresh, stringResource(R.string.model_usage_refresh), Modifier.size(18.dp), tint = c.ink2)
                        }
                    }
                }
            }

            val signedAccounts = agyState?.accounts?.filter { it.signedIn }.orEmpty()
            if (signedAccounts.isNotEmpty()) {
                signedAccounts.forEach { acct ->
                    AccountQuotaSection(acct, showAccountLabel = signedAccounts.size > 1)
                }
            }

            val providers = app?.providers?.providers?.collectAsState()?.value.orEmpty()
            if (app != null && providers.isNotEmpty()) {
                val todayTotals = providers.mapNotNull { p ->
                    val tokens = app.usage.providerTokensToday(p.id)
                    if (tokens > 0L || signedAccounts.isEmpty()) p.name to tokens else null
                }
                if (todayTotals.isNotEmpty()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(c.fill)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            stringResource(R.string.model_usage_today_tokens),
                            style = MikaType.Label,
                            color = c.ink2,
                        )
                        todayTotals.forEach { (name, tokens) ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(name, Modifier.weight(1f), style = MikaType.Caption, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${formatCompactTokens(tokens)} tok", style = MikaType.Caption.copy(fontWeight = FontWeight.Medium), color = c.ink)
                            }
                        }
                    }
                }
            } else if (signedAccounts.isEmpty()) {
                Text(stringResource(R.string.model_usage_empty), style = MikaType.Caption, color = c.ink3)
            }
        }
    }
}

@Composable
private fun AccountQuotaSection(acct: AgyAccountUi, showAccountLabel: Boolean) {
    val c = MikaTheme.colors
    val quota = acct.quota
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(c.fill)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showAccountLabel) {
            Text(acct.label, style = MikaType.Label, color = c.accent)
        }
        val entries = quota?.models.orEmpty()
        if (entries.isEmpty()) {
            val summary = quota?.summary?.takeIf { it.isNotBlank() && !it.trimStart().startsWith("{") }
                ?: if (acct.quotaLoading) stringResource(R.string.model_usage_refresh)
                else stringResource(R.string.model_usage_empty)
            Text(summary, style = MikaType.Caption, color = c.ink2)
        } else {
            val groupedByName = entries.filter { !it.group.isNullOrBlank() }.groupBy { it.group!! }
            if (groupedByName.isNotEmpty()) {
                groupedByName.forEach { (groupName, groupEntries) ->
                    val localizedTitle = when {
                        groupName.contains("gemini", ignoreCase = true) -> stringResource(R.string.model_usage_gemini)
                        groupName.contains("claude", ignoreCase = true) || groupName.contains("gpt", ignoreCase = true) -> stringResource(R.string.model_usage_claude_gpt)
                        else -> groupName
                    }
                    QuotaFamilyBlock(localizedTitle, groupEntries)
                }
            } else {
                val geminiEntries = entries.filter { it.name.contains("gemini", ignoreCase = true) }
                val claudeGptEntries = entries.filter {
                    it.name.contains("claude", ignoreCase = true) || it.name.contains("gpt", ignoreCase = true)
                }
                val otherEntries = entries.filter { it !in geminiEntries && it !in claudeGptEntries }

                if (geminiEntries.isNotEmpty()) {
                    QuotaFamilyBlock(stringResource(R.string.model_usage_gemini), geminiEntries)
                }
                if (claudeGptEntries.isNotEmpty()) {
                    QuotaFamilyBlock(stringResource(R.string.model_usage_claude_gpt), claudeGptEntries)
                }
                if (otherEntries.isNotEmpty()) {
                    QuotaFamilyBlock(acct.label, otherEntries)
                }
            }
        }
    }
}

@Composable
private fun QuotaFamilyBlock(title: String, entries: List<AgyQuotaEntry>) {
    val c = MikaTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MikaType.Body.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
        entries.forEach { entry ->
            val pct = entry.remainingPercent?.coerceIn(0, 100)
            val resetText = formatResetCountdown(entry.resetAt)
            val displayName = formatModelDisplay(entry.name).let { (n, b) -> if (b != null) "$n ($b)" else n }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(displayName, style = MikaType.Caption, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (resetText != null) {
                        Text(
                            text = stringResource(R.string.model_usage_resets_in, resetText),
                            style = MikaType.Micro,
                            color = c.ink3,
                            maxLines = 1,
                        )
                    }
                }
                if (pct != null) {
                    Text(
                        text = stringResource(R.string.model_usage_left, pct),
                        style = MikaType.Body,
                        color = c.ink2,
                    )
                    QuotaRing(percent = pct, size = 20.dp)
                }
            }
        }
    }
}

@Composable
private fun QuotaRing(percent: Int, size: Dp) {
    val c = MikaTheme.colors
    val ringColor = when {
        percent > 40 -> Color(0xFF4CAF50)
        percent > 15 -> Color(0xFFFFA726)
        else -> Color(0xFFEF5350)
    }
    Canvas(Modifier.size(size)) {
        val stroke = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
        drawArc(
            color = c.edge,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            style = stroke,
        )
        drawArc(
            color = ringColor,
            startAngle = -90f,
            sweepAngle = 360f * (percent / 100f),
            useCenter = false,
            style = stroke,
        )
    }
}

@Composable
internal fun ModelFamilyIcon(
    modelId: String?,
    isGroup: Boolean = false,
    providerKind: ProviderConfig.Kind? = null,
    size: Dp = 16.dp,
) {
    val c = MikaTheme.colors
    if (isGroup) {
        Icon(MikaIcons.Apps, null, Modifier.size(size), tint = c.accent)
        return
    }
    val lower = modelId?.lowercase(Locale.ROOT).orEmpty()
    when {
        "gemini" in lower || "orch" in lower -> {
            Canvas(Modifier.size(size)) {
                val cx = this.size.width / 2f
                val cy = this.size.height / 2f
                val r = this.size.minDimension / 2f
                val inner = r * 0.28f
                val path = Path().apply {
                    moveTo(cx, cy - r)
                    quadraticTo(cx + inner, cy - inner, cx + r, cy)
                    quadraticTo(cx + inner, cy + inner, cx, cy + r)
                    quadraticTo(cx - inner, cy + inner, cx - r, cy)
                    quadraticTo(cx - inner, cy - inner, cx, cy - r)
                    close()
                }
                drawPath(
                    path = path,
                    brush = Brush.linearGradient(
                        listOf(Color(0xFFEA4335), Color(0xFFFBBC05), Color(0xFF34A853), Color(0xFF4285F4)),
                    ),
                )
            }
        }
        "claude" in lower || providerKind == ProviderConfig.Kind.Anthropic -> {
            Canvas(Modifier.size(size)) {
                val cx = this.size.width / 2f
                val cy = this.size.height / 2f
                val r = this.size.minDimension * 0.44f
                val strokeW = 1.6.dp.toPx()
                for (k in 0 until 6) {
                    val angle = k * Math.PI / 6.0
                    val dx = (cos(angle) * r).toFloat()
                    val dy = (sin(angle) * r).toFloat()
                    drawLine(
                        color = ClaudeCoral,
                        start = Offset(cx - dx, cy - dy),
                        end = Offset(cx + dx, cy + dy),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        else -> {
            Icon(MikaIcons.Spark, null, Modifier.size(size), tint = c.accent)
        }
    }
}

@Composable
private fun GaugeIcon(modifier: Modifier, color: Color) {
    Canvas(modifier) {
        val stroke = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round)
        drawArc(
            color = color,
            startAngle = 160f,
            sweepAngle = 220f,
            useCenter = false,
            style = stroke,
        )
        val cx = size.width / 2f
        val cy = size.height * 0.56f
        drawCircle(color, radius = 1.6.dp.toPx(), center = Offset(cx, cy))
        drawLine(color, start = Offset(cx, cy), end = Offset(cx + size.width * 0.25f, cy - size.height * 0.24f), strokeWidth = 1.7.dp.toPx(), cap = StrokeCap.Round)
    }
}

private fun formatEffortLabel(raw: String): String = when (raw.lowercase(Locale.ROOT)) {
    "xhigh" -> "Extra High"
    else -> raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
}

private fun siblingEffortRank(badge: String?): Int = when (badge?.lowercase(Locale.ROOT)) {
    "none" -> 0
    "minimal" -> 1
    "low" -> 2
    "medium" -> 3
    "high" -> 4
    "extra high", "xhigh" -> 5
    "max" -> 6
    else -> 10
}

private fun formatResetCountdown(raw: String?): String? {
    val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val target = runCatching { Instant.parse(trimmed) }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(trimmed).toInstant() }.getOrNull()
        ?: return trimmed
    val mins = Duration.between(Instant.now(), target).toMinutes().coerceAtLeast(0L)
    return when {
        mins >= 1440L -> "${mins / 1440L}d ${(mins % 1440L) / 60L}h"
        mins >= 60L -> "${mins / 60L}h ${mins % 60L}m"
        else -> "${mins}m"
    }
}

private fun formatCompactTokens(n: Long): String = when {
    n >= 1_000_000L -> String.format(Locale.ROOT, "%.1fM", n / 1_000_000.0)
    n >= 1_000L -> String.format(Locale.ROOT, "%.1fK", n / 1_000.0)
    else -> n.toString()
}
