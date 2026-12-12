package com.wangzan101.mika.finance

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

/**
 * Pure-Kotlin calculator expression evaluator & smart localized number parser for Finance UI.
 * Handles Indonesian thousands separators (`68.000`, `1.450.000`), US grouping (`10,000.5`),
 * and small crypto decimals (`0.0002`) accurately.
 */
object FinanceCalculator {
    private val THOUSANDS_DOTS = Regex("""^\d{1,3}(\.\d{3})+$""")
    private val THOUSANDS_COMMAS = Regex("""^\d{1,3}(,\d{3})+(\.\d+)?$""")
    private val COMMA_DECIMAL = Regex("""^\d+,\d{1,4}$""")

    fun parseSmartNumber(
        raw: String,
        currencyCode: String = "IDR",
        allowSmallDecimals: Boolean = false,
    ): Double? {
        val cleaned = raw
            .replace("Rp.", "", ignoreCase = true)
            .replace("Rp", "", ignoreCase = true)
            .replace("IDR", "", ignoreCase = true)
            .replace("$", "")
            .replace(" ", "")
            .trim()
        if (cleaned.isEmpty()) return null

        val negative = cleaned.startsWith("-")
        val body = cleaned.removePrefix("-").removePrefix("+")
        if (body.isEmpty()) return null

        val absVal: Double? = when {
            // Multiple dots (e.g. 1.450.000) -> always IDR thousands grouping
            body.count { it == '.' } > 1 && body.replace(".", "").all { it.isDigit() } -> {
                body.replace(".", "").toDoubleOrNull()
            }
            // Single dot + exact 3 digits (e.g. 68.000) -> treat as thousands unless small fractional qty like 0.001
            THOUSANDS_DOTS.matches(body) && (!allowSmallDecimals || currencyCode.equals("IDR", true)) && !body.startsWith("0.") -> {
                body.replace(".", "").toDoubleOrNull()
            }
            THOUSANDS_COMMAS.matches(body) -> {
                body.replace(",", "").toDoubleOrNull()
            }
            COMMA_DECIMAL.matches(body) -> {
                body.replace(',', '.').toDoubleOrNull()
            }
            else -> {
                val noCommas = body.replace(",", "")
                noCommas.toDoubleOrNull()
            }
        }
        return absVal?.let { if (negative) -it else it }
    }

    fun evaluateExpression(expr: String): Double? {
        val normalized = expr
            .replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace(",", "")
            .replace(" ", "")
            .trim()
        if (normalized.isEmpty()) return null

        // Tokenize unsigned/signed numbers and + - * /
        val nums = mutableListOf<Double>()
        val ops = mutableListOf<Char>()
        var i = 0
        while (i < normalized.length) {
            val ch = normalized[i]
            val expectNumStart = nums.size == ops.size
            if (expectNumStart && (ch.isDigit() || ch == '.' || (ch == '-' && i + 1 < normalized.length))) {
                val start = i
                if (ch == '-') i++
                while (i < normalized.length && (normalized[i].isDigit() || normalized[i] == '.')) i++
                val token = normalized.substring(start, i)
                val v = token.toDoubleOrNull() ?: return null
                nums += v
            } else if (!expectNumStart && ch in setOf('+', '-', '*', '/')) {
                ops += ch
                i++
            } else {
                return null
            }
        }
        if (nums.isEmpty()) return null
        if (ops.size >= nums.size) {
            // Ignore trailing operator so partial expressions still evaluate cleanly
            val trimmedOps = ops.take(nums.size - 1).toMutableList()
            return evalTokens(nums, trimmedOps)
        }
        return evalTokens(nums, ops)
    }

    private fun evalTokens(nums: MutableList<Double>, ops: MutableList<Char>): Double? {
        // Pass 1: * and /
        var idx = 0
        while (idx < ops.size) {
            when (ops[idx]) {
                '*' -> {
                    nums[idx] = nums[idx] * nums[idx + 1]
                    nums.removeAt(idx + 1)
                    ops.removeAt(idx)
                }
                '/' -> {
                    val divisor = nums[idx + 1]
                    if (divisor == 0.0) return null
                    nums[idx] = nums[idx] / divisor
                    nums.removeAt(idx + 1)
                    ops.removeAt(idx)
                }
                else -> idx++
            }
        }
        // Pass 2: + and -
        var acc = nums.firstOrNull() ?: return null
        for (k in ops.indices) {
            acc = if (ops[k] == '+') acc + nums[k + 1] else acc - nums[k + 1]
        }
        return if (acc.isFinite()) acc else null
    }

    fun hasOperator(expr: String): Boolean {
        val stripped = expr.trimStart('-', ' ')
        return stripped.any { it == '+' || it == '-' || it == '−' || it == '*' || it == '×' || it == '/' || it == '÷' }
    }

    fun formatDisplay(expr: String): String {
        val raw = expr.trim()
        if (raw.isEmpty()) return "0"
        val out = StringBuilder()
        val buf = StringBuilder()
        fun flushNum() {
            if (buf.isEmpty()) return
            val s = buf.toString()
            buf.clear()
            if ('.' in s) {
                val intPart = s.substringBefore('.')
                val decPart = s.substringAfter('.')
                val formattedInt = intPart.toLongOrNull()?.let { NumberFormat.getNumberInstance(Locale.US).format(it) } ?: intPart
                out.append(formattedInt).append('.').append(decPart)
            } else {
                val formatted = s.toLongOrNull()?.let { NumberFormat.getNumberInstance(Locale.US).format(it) } ?: s
                out.append(formatted)
            }
        }
        for (ch in raw) {
            if (ch.isDigit() || ch == '.') {
                buf.append(ch)
            } else {
                flushNum()
                when (ch) {
                    '+' -> out.append(" + ")
                    '-', '−' -> out.append(" − ")
                    '*', '×' -> out.append(" × ")
                    '/', '÷' -> out.append(" ÷ ")
                }
            }
        }
        flushNum()
        return out.toString().ifEmpty { "0" }
    }

    data class LiveCalcDisplay(
        val primary: String,
        val formulaHint: String?,
    )

    fun formatLiveResult(expr: String): LiveCalcDisplay {
        val raw = expr.trim()
        if (raw.isEmpty()) return LiveCalcDisplay("0", null)
        if (!hasOperator(raw)) return LiveCalcDisplay(formatDisplay(raw), null)
        val evaluated = evaluateExpression(raw)
            ?: return LiveCalcDisplay(formatDisplay(raw), null)
        val sign = if (evaluated < 0.0) "-" else ""
        return LiveCalcDisplay(
            primary = "$sign${formatDisplay(doubleToInputString(abs(evaluated)))}",
            formulaHint = formatDisplay(raw),
        )
    }

    fun doubleToInputString(value: Double): String {
        val a = abs(value)
        if (a == 0.0) return "0"
        val rounded = a.toLong()
        return if (abs(a - rounded.toDouble()) < 0.00001) {
            rounded.toString()
        } else {
            String.format(Locale.US, "%.6f", a).trimEnd('0').trimEnd('.')
        }
    }
}
