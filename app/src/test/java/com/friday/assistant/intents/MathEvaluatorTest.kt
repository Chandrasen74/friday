package com.friday.assistant.intents

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MathEvaluatorTest {

    @Test
    fun additionAndSubtraction() {
        assertEquals(4.0, MathEvaluator.evaluate("2+2")!!, 0.0)
        assertEquals(7.0, MathEvaluator.evaluate("10 - 3")!!, 0.0)
    }

    @Test
    fun multiplicationAndDivisionWithPrecedence() {
        assertEquals(14.0, MathEvaluator.evaluate("2 + 3 * 4")!!, 0.0)
        assertEquals(20.0, MathEvaluator.evaluate("(2 + 3) * 4")!!, 0.0)
        assertEquals(2.5, MathEvaluator.evaluate("10 / 4")!!, 0.0)
        assertEquals(7.0, MathEvaluator.evaluate("10 - 6 / 2")!!, 0.0)
    }

    @Test
    fun unarySigns() {
        assertEquals(-3.0, MathEvaluator.evaluate("-5 + 2")!!, 0.0)
        assertEquals(-7.0, MathEvaluator.evaluate("-(3 + 4)")!!, 0.0)
        assertEquals(6.0, MathEvaluator.evaluate("+2 * 3")!!, 0.0)
    }

    @Test
    fun powerIsRightAssociativeAndBindsAfterUnaryMinus() {
        assertEquals(512.0, MathEvaluator.evaluate("2^3^2")!!, 0.0)
        assertEquals(-4.0, MathEvaluator.evaluate("-2^2")!!, 0.0)
        assertEquals(0.5, MathEvaluator.evaluate("2^-1")!!, 0.0)
    }

    @Test
    fun moduloWorksAndRejectsZeroDivisor() {
        assertEquals(1.0, MathEvaluator.evaluate("10 % 3")!!, 0.0)
        assertNull(MathEvaluator.evaluate("10 % 0"))
    }

    @Test
    fun divisionByZeroReturnsNull() {
        assertNull(MathEvaluator.evaluate("10 / 0"))
        assertNull(MathEvaluator.evaluate("1 / (2 - 2)"))
    }

    @Test
    fun malformedExpressionsReturnNull() {
        val inputs = listOf(
            "",
            "   ",
            "2+",
            "(2+3",
            "2..3",
            "abc",
            "1e3",
            "2(3+4)",
            "(2+3))",
            "0.5+1 +"
        )
        inputs.forEach { input ->
            assertNull("input: $input", MathEvaluator.evaluate(input))
        }
    }

    @Test
    fun plainNumberIsNotQuickMath() {
        assertNull(MathEvaluator.evaluate("42"))
        assertNull(MathEvaluator.evaluate("3.14"))
    }

    @Test
    fun expressionLengthLimit() {
        val tooLong = "1" + "+1".repeat(31)
        assertNull(MathEvaluator.evaluate(tooLong))

        val allowed = "1" + "+1".repeat(29)
        assertEquals(30.0, MathEvaluator.evaluate(allowed)!!, 0.0)
    }

    @Test
    fun exponentLimitRejectsHugePowers() {
        assertNull(MathEvaluator.evaluate("2^100"))
        assertNotNull(MathEvaluator.evaluate("2^64"))
    }

    @Test
    fun formatRemovesFloatingPointNoise() {
        assertEquals("4", MathEvaluator.format(4.0))
        assertEquals("2.5", MathEvaluator.format(2.5))
        assertEquals("0.3", MathEvaluator.format(0.1 + 0.2))
        assertEquals("0", MathEvaluator.format(-0.0))
        assertEquals("3.3333333333", MathEvaluator.format(10.0 / 3.0))
        assertEquals("NaN", MathEvaluator.format(Double.NaN))
    }

    @Test
    fun formatLargeIntegerStaysPlain() {
        assertEquals("1000000", MathEvaluator.format(1_000_000.0))
    }
}
