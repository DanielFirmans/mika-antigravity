package com.wangzan101.mika.assistant.ui

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.assistant.AssistantUi
import com.wangzan101.mika.capsule.CapsuleTalk
import com.wangzan101.mika.chat.ui.rememberAssistantNickname
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import com.wangzan101.mika.voice.HoldToTalk

/** 按住话筒这么久才算按住说话;更短的是点一下(开始 / 结束听写)。 */
private const val HOLD_MS = 300L

/**
 * 默认数字助理的面板:铺在系统给助手的窗口底部,点上面空白处收起。上面一行是这一屏(缩略图、App 名,可以不附;
 * 防截屏的页面只说截不到;禁止名单里的 App 先问放不放行),中间是在听的字和提示,底下输入框、话筒、发送。
 */
@Composable
internal fun AssistantPanel(
    ui: AssistantUi,
    talk: CapsuleTalk,
    onSend: () -> Unit,
    onDismiss: () -> Unit,
    onMicTap: () -> Unit,
    onHoldStart: () -> Unit,
    onHoldEnd: () -> Unit,
    onShareChoice: (Int) -> Unit,
    onOpenMika: () -> Unit,
) {
    val colors = MikaTheme.colors
    val none = remember { MutableInteractionSource() }
    val nickname = rememberAssistantNickname()
    val view = LocalView.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val targetInsetPx = maxOf(WindowInsets.ime.getBottom(density), WindowInsets.navigationBars.getBottom(density))
    var viewBottomOnScreen by remember { mutableIntStateOf(0) }
    val screenHeightPx = remember(context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds.height()
        } else {
            context.resources.displayMetrics.heightPixels
        }
    }
    // Compute only residual overlap between the assistant window's actual bottom and IME top so
    // OEM skins (HyperOS/MIUI) that already resize SoftInputWindow above the IME don't double-pad.
    val residualPaddingPx = if (viewBottomOnScreen > 0) {
        (viewBottomOnScreen - (screenHeightPx - targetInsetPx)).coerceAtLeast(0)
    } else {
        targetInsetPx
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f))
            .onGloballyPositioned { coords ->
                val loc = IntArray(2)
                view.getLocationOnScreen(loc)
                viewBottomOnScreen = loc[1] + coords.size.height
            }
            .clickable(interactionSource = none, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .padding(bottom = with(density) { residualPaddingPx.toDp() })
                .padding(10.dp)
                .clip(RoundedCornerShape(24.dp)).background(colors.surface)
                .clickable(interactionSource = none, indication = null) {}
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("assistant-panel"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(nickname, style = MikaType.BodyStrong, color = colors.ink)
                Spacer(Modifier.weight(1f))
                Icon(
                    MikaIcons.Close, stringResource(R.string.cancel), tint = colors.ink3,
                    modifier = Modifier.size(22.dp).clickable(onClick = onDismiss),
                )
            }
            ScreenRow(ui, onShareChoice)
            Heard(ui, talk, onOpenMika)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.weight(1f).clip(MikaShapes.Chip).background(colors.fill)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    if (ui.draft.isEmpty()) Text(stringResource(R.string.assistant_hint_named, nickname), style = MikaType.Body, color = colors.ink3)
                    BasicTextField(
                        ui.draft, { ui.draft = it },
                        textStyle = MikaType.Body.copy(color = colors.ink, fontFamily = MikaTheme.fontFamily),
                        cursorBrush = SolidColor(colors.accent),
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 22.dp).testTag("assistant-input"),
                    )
                }
                MicButton(talk, onMicTap, onHoldStart, onHoldEnd)
                val canSend = ui.draft.isNotBlank() || (ui.screen != null && ui.attach && ui.shareBlocked == null) || (ui.collecting && ui.autoAttach)
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(if (canSend) colors.accent else colors.fill)
                        .clickable(enabled = canSend, onClick = onSend).testTag("assistant-send"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(MikaIcons.Up, stringResource(R.string.chat_send), tint = if (canSend) colors.onAccent else colors.ink3, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun ScreenRow(ui: AssistantUi, onShareChoice: (Int) -> Unit) {
    val colors = MikaTheme.colors
    if (ui.collecting) {
        if (ui.autoAttach) {
            Text(stringResource(R.string.assistant_screen_reading), style = MikaType.Caption, color = colors.ink3)
        }
        return
    }
    val screen = ui.screen ?: return
    val app = screen.shot.screen.app
    ui.shareBlocked?.let { (_, label) ->
        if (!ui.attach) {
            AskAboutScreenChip(onClick = { ui.attach = true })
            return
        }
        Text(stringResource(R.string.assistant_share_blocked, label), style = MikaType.Caption, color = colors.ink2)
        Row {
            TextButton({ onShareChoice(1) }) { Text(stringResource(R.string.appaccess_share_allow)) }
            TextButton({ onShareChoice(2) }) { Text(stringResource(R.string.appaccess_share_unblock)) }
        }
        return
    }
    if (screen.shot.screen.blocked) {
        if (ui.attach) {
            Text(stringResource(R.string.assistant_screen_blocked, app), style = MikaType.Caption, color = colors.ink3)
        }
        return
    }
    if (!ui.attach) {
        AskAboutScreenChip(onClick = { ui.attach = true })
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        screen.thumb?.let {
            Image(
                it, null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(width = 36.dp, height = 64.dp).clip(MikaShapes.Micro)
                    .background(colors.fill),
            )
            Spacer(Modifier.width(10.dp))
        }
        Text(
            stringResource(R.string.assistant_screen_of, app),
            style = MikaType.Caption, color = colors.ink2,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        TextButton({ ui.attach = false }) {
            Text(stringResource(R.string.assistant_screen_remove))
        }
    }
}

@Composable
private fun AskAboutScreenChip(onClick: () -> Unit) {
    val colors = MikaTheme.colors
    Row(
        Modifier
            .clip(CircleShape)
            .background(colors.accentSoft)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .testTag("assistant-ask-screen"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(MikaIcons.Camera, null, Modifier.size(15.dp), tint = colors.accent)
        Text(stringResource(R.string.assistant_ask_about_screen), style = MikaType.Label, color = colors.accent)
    }
}

/** 在听时的字(按住说的、点一下听写的都显示在这里),或一句提示。 */
@Composable
private fun Heard(ui: AssistantUi, talk: CapsuleTalk, onOpenMika: () -> Unit) {
    val colors = MikaTheme.colors
    val state by talk.hold.state.collectAsState()
    when (val s = state) {
        is HoldToTalk.State.Listening -> Text(
            (s.stable + s.tail).ifBlank { stringResource(R.string.voice_listening) + "…" },
            style = MikaType.Body, color = colors.ink, maxLines = 4, overflow = TextOverflow.Ellipsis,
        )
        HoldToTalk.State.Converting -> Text(stringResource(R.string.voice_converting), style = MikaType.Caption, color = colors.ink3)
        else -> ui.note?.let {
            Text(
                it, style = MikaType.Caption, color = colors.warn,
                modifier = if (ui.noteOpensMika) Modifier.clickable(onClick = onOpenMika) else Modifier,
            )
        }
    }
}

/** 话筒:按住说话、松开发出;点一下开始听写、再点一下结束(字进输入框)。 */
@Composable
private fun MicButton(talk: CapsuleTalk, onTap: () -> Unit, onHoldStart: () -> Unit, onHoldEnd: () -> Unit) {
    val colors = MikaTheme.colors
    val listening = talk.active && !talk.released
    val desc = stringResource(R.string.assistant_mic)
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(if (listening) colors.accent else colors.fill)
            .semantics { contentDescription = desc }
            .testTag("assistant-mic")
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    // null:按满了还没松开;true:点了一下;false:手势被别处收走
                    val tapped = withTimeoutOrNull(HOLD_MS) { waitForUpOrCancellation() != null }
                    if (tapped != null) {
                        if (tapped) onTap()
                        return@awaitEachGesture
                    }
                    onHoldStart()
                    do {
                        val e = awaitPointerEvent()
                    } while (e.changes.any { it.pressed })
                    onHoldEnd()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(MikaIcons.Mic, null, tint = if (listening) colors.onAccent else colors.ink2, modifier = Modifier.size(20.dp))
    }
}
