package com.wangzan101.mika.finance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.finance.FinanceCalculator
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

/** Mutates a calculator expression string in response to an in-app keypad press. */
internal fun applyCalcKey(expr: String, key: String): String {
    val cur = expr
    return when (key) {
        "C" -> ""
        "⌫" -> cur.dropLast(1)
        "+", "−", "×", "÷" -> {
            if (cur.isEmpty()) ""
            else if (cur.last() in setOf('+', '−', '×', '÷', '-', '*', '/')) cur.dropLast(1) + key
            else cur + key
        }
        "000" -> {
            val tail = cur.takeLastWhile { it.isDigit() || it == '.' }
            if (tail.isEmpty() || tail == "0") cur
            else cur + "000"
        }
        "." -> {
            val tail = cur.takeLastWhile { it.isDigit() || it == '.' }
            if ('.' in tail) cur
            else if (tail.isEmpty()) cur + "0." else cur + "."
        }
        else -> {
            val tail = cur.takeLastWhile { it.isDigit() || it == '.' }
            if (tail == "0") cur.dropLast(1) + key else cur + key
        }
    }
}

/**
 * In-app calculator numpad matching the user's Finance design screenshots:
 * - Row 1: `C`, `÷`, `×`, `⌫`
 * - Row 2: `7`, `8`, `9`, `−`
 * - Row 3: `4`, `5`, `6`, `+`
 * - Bottom 2 rows: left 3 columns (`1 2 3` / `000 0 .`), right tall confirm button (`✓` / `=`).
 */
@Composable
internal fun FinanceCalcNumpad(
    expression: String,
    onExpressionChange: (String) -> Unit,
    onConfirm: (Double?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MikaTheme.colors
    val hasPendingOp = FinanceCalculator.hasOperator(expression)

    fun press(k: String) {
        onExpressionChange(applyCalcKey(expression, k))
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CalcKeyButton("C", isOperator = true, onClick = { press("C") }, modifier = Modifier.weight(1f))
            CalcKeyButton("÷", isOperator = true, onClick = { press("÷") }, modifier = Modifier.weight(1f))
            CalcKeyButton("×", isOperator = true, onClick = { press("×") }, modifier = Modifier.weight(1f))
            CalcKeyButton("⌫", isOperator = true, onClick = { press("⌫") }, modifier = Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CalcKeyButton("7", onClick = { press("7") }, modifier = Modifier.weight(1f))
            CalcKeyButton("8", onClick = { press("8") }, modifier = Modifier.weight(1f))
            CalcKeyButton("9", onClick = { press("9") }, modifier = Modifier.weight(1f))
            CalcKeyButton("−", isOperator = true, onClick = { press("−") }, modifier = Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CalcKeyButton("4", onClick = { press("4") }, modifier = Modifier.weight(1f))
            CalcKeyButton("5", onClick = { press("5") }, modifier = Modifier.weight(1f))
            CalcKeyButton("6", onClick = { press("6") }, modifier = Modifier.weight(1f))
            CalcKeyButton("+", isOperator = true, onClick = { press("+") }, modifier = Modifier.weight(1f))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.weight(3f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CalcKeyButton("1", onClick = { press("1") }, modifier = Modifier.weight(1f))
                    CalcKeyButton("2", onClick = { press("2") }, modifier = Modifier.weight(1f))
                    CalcKeyButton("3", onClick = { press("3") }, modifier = Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CalcKeyButton("000", onClick = { press("000") }, modifier = Modifier.weight(1f))
                    CalcKeyButton("0", onClick = { press("0") }, modifier = Modifier.weight(1f))
                    CalcKeyButton(".", onClick = { press(".") }, modifier = Modifier.weight(1f))
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.accent)
                    .clickable {
                        val evaluated = FinanceCalculator.evaluateExpression(expression)
                        if (hasPendingOp && evaluated != null) {
                            onExpressionChange(FinanceCalculator.doubleToInputString(evaluated))
                        } else {
                            onConfirm(evaluated)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (hasPendingOp) {
                    Text(
                        text = "=",
                        style = MikaType.LargeTitle.copy(fontWeight = FontWeight.Bold, fontSize = 24.sp),
                        color = c.onAccent,
                    )
                } else {
                    Icon(
                        imageVector = MikaIcons.Check,
                        contentDescription = null,
                        tint = c.onAccent,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CalcKeyButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isOperator: Boolean = false,
) {
    val c = MikaTheme.colors
    Box(
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isOperator) c.fill.copy(alpha = 0.85f) else c.fill)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MikaType.Title.copy(
                fontSize = if (label == "000") 16.sp else 20.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = if (isOperator) c.ink else Color.Unspecified.takeIf { false } ?: c.ink,
        )
    }
}
