package com.wangzan101.mika.voice.ui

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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Gemini-style live voice input bar shown inline inside the chat composer during Tap-to-Talk:
 * shows live transcript on top and a bottom bar with Cancel, live symmetric audio waveform,
 * Stop (finish & fill text), and Send (finish & send immediately).
 */
@Composable
internal fun GeminiTapVoiceBar(
    level: Float,
    stable: String,
    tail: String,
    reduceMotion: Boolean,
    canSendNow: Boolean,
    onCancel: () -> Unit,
    onStopFill: () -> Unit,
    onSendNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MikaTheme.colors
    Column(
        modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 10.dp)
            .testTag("gemini-tap-voice-bar"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (stable.isBlank() && tail.isBlank()) {
            Text(
                text = stringResource(R.string.voice_tap_listening),
                style = MikaType.Body,
                color = c.ink3,
                maxLines = 1,
            )
        } else {
            HeardText(stable, tail, MikaType.Body, maxLines = 3, Modifier.fillMaxWidth())
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(c.fill)
                    .border(1.dp, c.edge, CircleShape)
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.cancel), onClick = onCancel)
                    .testTag("voice-tap-cancel"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(MikaIcons.Close, stringResource(R.string.cancel), Modifier.size(16.dp), tint = c.ink2)
            }
            GeminiReactiveWave(
                level = level,
                reduceMotion = reduceMotion,
                modifier = Modifier.weight(1f).height(30.dp),
            )
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(c.fill)
                    .border(1.dp, c.edge, CircleShape)
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.voice_tap_stop), onClick = onStopFill)
                    .testTag("voice-tap-stop"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(MikaIcons.Stop, stringResource(R.string.voice_tap_stop), Modifier.size(16.dp), tint = c.ink)
            }
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (canSendNow) c.accent else c.fill)
                    .clickable(
                        enabled = canSendNow,
                        role = Role.Button,
                        onClickLabel = stringResource(R.string.chat_send),
                        onClick = onSendNow,
                    )
                    .testTag("voice-tap-send"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    MikaIcons.Up,
                    stringResource(R.string.chat_send),
                    Modifier.size(18.dp),
                    tint = if (canSendNow) c.onAccent else c.ink3,
                )
            }
        }
    }
}

@Composable
private fun GeminiReactiveWave(
    level: Float,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val c = MikaTheme.colors
    val smoothLevel by animateFloatAsState(
        targetValue = level.coerceIn(0f, 1f),
        animationSpec = if (reduceMotion) snap() else tween(110),
        label = "gemini-wave-level",
    )
    val phase = if (reduceMotion) 0f else rememberInfiniteTransition(label = "gemini-wave").animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(950, easing = LinearEasing), RepeatMode.Restart),
        label = "gemini-wave-phase",
    ).value

    Canvas(modifier) {
        val bars = 17
        val center = (bars - 1) / 2f
        val barWidth = 3.dp.toPx()
        val gap = 4.dp.toPx()
        val totalWidth = bars * barWidth + (bars - 1) * gap
        val startX = ((size.width - totalWidth) / 2f).coerceAtLeast(0f)
        val midY = size.height / 2f
        val maxH = size.height * 0.92f
        val minH = 4.dp.toPx()

        for (i in 0 until bars) {
            val dist = abs(i - center) / center
            val envelope = 1f - 0.65f * dist
            val pulse = if (reduceMotion) 0.7f else 0.55f + 0.45f * sin(phase + i * 0.75f)
            val energy = (0.14f + 0.86f * smoothLevel) * envelope * pulse
            val h = (minH + (maxH - minH) * energy).coerceIn(minH, maxH)
            val x = startX + i * (barWidth + gap)
            val barColor = if (dist < 0.35f) c.accent else c.accent.copy(alpha = 0.72f)
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, midY - h / 2f),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}
