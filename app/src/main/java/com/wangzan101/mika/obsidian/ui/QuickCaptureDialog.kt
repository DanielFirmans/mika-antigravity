package com.wangzan101.mika.obsidian.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.components.MikaTextField
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch

/** Fast zero-quota note/task capture dialog writing directly to Obsidian Daily Note (`- [ ] ...`). */
@Composable
fun QuickCaptureDialog(
    initialText: String = "",
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val scope = rememberCoroutineScope()
    val c = MikaTheme.colors
    var text by remember { mutableStateOf(initialText) }
    var tag by remember { mutableStateOf("Note") }
    var saving by remember { mutableStateOf(false) }

    MikaDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.quick_capture_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.quick_capture_subtitle), style = MikaType.Caption, color = c.ink2)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Note", "Idea", "Task").forEach { item ->
                        val selected = tag == item
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(if (selected) c.accentSoft else c.fill)
                                .border(0.75.dp, if (selected) c.accent else c.hair, CircleShape)
                                .clickable { tag = item }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text("#$item", style = MikaType.Hint, color = if (selected) c.accent else c.ink2)
                        }
                    }
                }
                MikaTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5,
                    placeholder = { Text(stringResource(R.string.quick_capture_placeholder)) },
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank() && !saving,
                onClick = {
                    saving = true
                    scope.launch {
                        val res = app.obsidian.quickCapture(text, tag)
                        saving = false
                        if (res.isSuccess) {
                            Toast.makeText(context, tr(R.string.quick_capture_saved, res.getOrThrow()), Toast.LENGTH_SHORT).show()
                            onDismiss()
                        } else {
                            Toast.makeText(context, res.exceptionOrNull()?.message ?: "Error", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
