package com.wangzan101.mika.toolkit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wangzan101.mika.ui.components.mikaPressClickable
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

@Composable
internal fun ToolkitModalDialog(
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(MikaShapes.Sheet)
                .background(MikaTheme.colors.surface)
                .padding(18.dp),
            content = content,
        )
    }
}

@Composable
internal fun ToolkitInputField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    numeric: Boolean = false,
    secret: Boolean = false,
    singleLine: Boolean = true,
    minHeightDp: Int = 0,
) {
    val c = MikaTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (minHeightDp > 0) Modifier.heightIn(min = minHeightDp.dp) else Modifier)
            .clip(MikaShapes.Chip)
            .background(c.fill)
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        if (value.isEmpty()) {
            Text(hint, style = MikaType.Body, color = c.ink3)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = MikaType.Body.copy(color = c.ink),
            cursorBrush = SolidColor(c.accent),
            singleLine = singleLine,
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = when {
                    numeric -> KeyboardType.Number
                    secret -> KeyboardType.Password
                    else -> KeyboardType.Text
                },
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun ToolkitPillChip(
    label: String,
    selected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MikaTheme.colors
    Text(
        text = label,
        style = MikaType.Caption.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
        color = if (selected) c.accent else c.ink2,
        modifier = modifier
            .mikaPressClickable(clipShape = MikaShapes.Pill, onClick = onClick)
            .background(if (selected) c.accentSoft else c.fill)
            .border(1.dp, if (selected) c.accent else c.hair, MikaShapes.Pill)
            .padding(horizontal = 11.dp, vertical = 6.dp),
    )
}
