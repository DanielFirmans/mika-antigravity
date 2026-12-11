package com.wangzan101.mika.chat.ui

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.obsidian.ObsidianRedactor
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch

/**
 * Contextual Share Sheet / long-text quick actions (Summarize, Translate, To-Do, Save to Obsidian)
 * plus zero-auto-AI Smart Clipboard suggestion chip.
 */
@Composable
internal fun QuickActionChips(
    inputText: String,
    onSetInput: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = context.applicationContext as? MikaApp
    val scope = rememberCoroutineScope()
    val c = MikaTheme.colors

    var dismissedClipHash by remember { mutableStateOf(0) }
    var clipCandidate by remember { mutableStateOf<String?>(null) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val raw = readClipboardCandidate(context)
        if (raw != null && raw.hashCode() != dismissedClipHash && raw != inputText.trim()) {
            clipCandidate = raw
        }
    }

    val cleanInput = inputText.trim()
    val showTextActions = isLongOrUrl(cleanInput) &&
        !cleanInput.startsWith(tr(R.string.qa_prefix_summarize)) &&
        !cleanInput.startsWith(tr(R.string.qa_prefix_translate)) &&
        !cleanInput.startsWith(tr(R.string.qa_prefix_todo))

    val showClipboard = !showTextActions && cleanInput.isEmpty() && clipCandidate != null && clipCandidate.hashCode() != dismissedClipHash

    if (!showTextActions && !showClipboard) return

    Column(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (showTextActions) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActionChip(stringResource(R.string.qa_summarize)) {
                    onSetInput("${tr(R.string.qa_prefix_summarize)}\n\n$cleanInput")
                }
                ActionChip(stringResource(R.string.qa_translate)) {
                    onSetInput("${tr(R.string.qa_prefix_translate)}\n\n$cleanInput")
                }
                ActionChip(stringResource(R.string.qa_todo)) {
                    onSetInput("${tr(R.string.qa_prefix_todo)}\n\n$cleanInput")
                }
                if (app != null) {
                    ActionChip(stringResource(R.string.qa_save_obsidian)) {
                        scope.launch {
                            val res = app.obsidian.quickCapture(cleanInput, "Note")
                            if (res.isSuccess) {
                                Toast.makeText(context, tr(R.string.quick_capture_saved, res.getOrThrow()), Toast.LENGTH_SHORT).show()
                                onSetInput("")
                            }
                        }
                    }
                }
            }
        }

        if (showClipboard) {
            val clip = clipCandidate.orEmpty()
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(c.surface)
                        .border(0.75.dp, c.hair, CircleShape)
                        .clickable {
                            dismissedClipHash = clip.hashCode()
                            clipCandidate = null
                            onSetInput(clip)
                        }
                        .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(MikaIcons.Copy, null, Modifier.size(13.dp), tint = c.accent)
                    Text(
                        tr(R.string.qa_clipboard_prefix, clip.replace('\n', ' ').take(36)),
                        style = MikaType.Hint,
                        color = c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(
                        MikaIcons.Close,
                        contentDescription = stringResource(R.string.close),
                        modifier = Modifier.size(14.dp).clickable {
                            dismissedClipHash = clip.hashCode()
                            clipCandidate = null
                        },
                        tint = c.ink3,
                    )
                }
                if (app != null) {
                    ActionChip(stringResource(R.string.qa_save_obsidian)) {
                        dismissedClipHash = clip.hashCode()
                        clipCandidate = null
                        scope.launch {
                            val res = app.obsidian.quickCapture(clip, "Note")
                            if (res.isSuccess) {
                                Toast.makeText(context, tr(R.string.quick_capture_saved, res.getOrThrow()), Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionChip(label: String, onClick: () -> Unit) {
    val c = MikaTheme.colors
    Box(
        Modifier
            .clip(CircleShape)
            .background(c.fill)
            .border(0.75.dp, c.hair, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(label, style = MikaType.Hint, color = c.ink2, maxLines = 1)
    }
}

private fun isLongOrUrl(text: String): Boolean =
    text.length >= 24 || "http://" in text || "https://" in text

private fun readClipboardCandidate(context: Context): String? {
    val raw = runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
    }.getOrNull() ?: return null
    if (!isLongOrUrl(raw)) return null
    // Skip credentials/OTP/cards automatically so sensitive text never triggers clipboard chips.
    if (ObsidianRedactor.redact(raw, enabled = true) != raw) return null
    return raw
}
