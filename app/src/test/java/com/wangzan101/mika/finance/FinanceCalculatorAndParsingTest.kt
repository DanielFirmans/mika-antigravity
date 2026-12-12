package com.wangzan101.mika.finance

import com.wangzan101.mika.finance.ui.applyCalcKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FinanceCalculatorAndParsingTest {
    @Test
    fun parseSmartNumberHandlesIndonesianThousandsAndCryptoDecimals() {
        assertEquals(68_000.0, FinanceCalculator.parseSmartNumber("68.000", "IDR")!!, 0.001)
        assertEquals(1_450_000.0, FinanceCalculator.parseSmartNumber("1.450.000", "IDR")!!, 0.001)
        assertEquals(250_000.0, FinanceCalculator.parseSmartNumber("Rp 250.000", "IDR")!!, 0.001)
        assertEquals(10_000.5, FinanceCalculator.parseSmartNumber("10,000.5", "USD")!!, 0.001)
        assertEquals(0.0002, FinanceCalculator.parseSmartNumber("0.0002", "IDR", allowSmallDecimals = true)!!, 0.000001)
        assertEquals(12.5, FinanceCalculator.parseSmartNumber("12.5", "IDR", allowSmallDecimals = true)!!, 0.001)
    }

    @Test
    fun calculatorEvaluatesArithmeticWithPrecedenceAndFormatting() {
        assertEquals(65_000.0, FinanceCalculator.evaluateExpression("50000+15000")!!, 0.001)
        assertEquals(75_000.0, FinanceCalculator.evaluateExpression("100000−25000")!!, 0.001)
        assertEquals(75_000.0, FinanceCalculator.evaluateExpression("25000×3")!!, 0.001)
        assertEquals(25_000.0, FinanceCalculator.evaluateExpression("100000÷4")!!, 0.001)
        assertEquals(20.0, FinanceCalculator.evaluateExpression("10+2×5")!!, 0.001)
        assertNull(FinanceCalculator.evaluateExpression("100÷0"))
        assertEquals("50,000 + 15,000", FinanceCalculator.formatDisplay("50000+15000"))

        val live = FinanceCalculator.formatLiveResult("100+1")
        assertEquals("101", live.primary)
        assertEquals("100 + 1", live.formulaHint)
        assertEquals("101+", applyCalcKey("100+1", "+"))
        assertEquals("100", FinanceCalculator.formatLiveResult("100+").primary)
        assertEquals("101", FinanceCalculator.formatLiveResult("101").primary)
        assertNull(FinanceCalculator.formatLiveResult("101").formulaHint)
    }
}
