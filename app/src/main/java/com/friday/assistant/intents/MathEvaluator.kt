package com.friday.assistant.intents

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Safe evaluator for simple arithmetic expressions: +, -, *, /, %, ^,
 * parentheses, decimals, and unary signs. There is no scripting engine and
 * no code execution. Returns null when the expression is invalid, too long,
 * too large, or divides by zero.
 */
object MathEvaluator {
    private const val MAX_EXPRESSION_CHARS = 60
    private const val MAX_ABS_EXPONENT = 64.0
    private const val OUTPUT_SCALE = 10

    fun evaluate(expression: String): Double? {
        if (expression.isBlank() || expression.length > MAX_EXPRESSION_CHARS) return null
        return runCatching { Parser(expression).parse() }
            .getOrNull()
            ?.takeIf { it.isFinite() }
    }

    /** Formats a computed value without floating-point noise (0.1 + 0.2 -> "0.3"). */
    fun format(value: Double): String {
        if (!value.isFinite()) return value.toString()
        if (value == 0.0) return "0"
        return BigDecimal.valueOf(value)
            .setScale(OUTPUT_SCALE, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
    }

    private class Parser(private val text: String) {
        private var pos = 0
        private var operations = 0

        fun parse(): Double? {
            val value = expression()
            skipSpaces()
            if (pos != text.length || operations == 0) return null
            return value
        }

        private fun expression(): Double {
            var value = term()
            while (true) {
                skipSpaces()
                when (peek()) {
                    '+' -> {
                        pos++
                        value += term()
                        operations++
                    }
                    '-' -> {
                        pos++
                        value -= term()
                        operations++
                    }
                    else -> return value
                }
            }
        }

        private fun term(): Double {
            var value = unary()
            while (true) {
                skipSpaces()
                when (peek()) {
                    '*' -> {
                        pos++
                        value *= unary()
                        operations++
                    }
                    '/' -> {
                        pos++
                        val divisor = unary()
                        if (divisor == 0.0) error("division by zero")
                        value /= divisor
                        operations++
                    }
                    '%' -> {
                        pos++
                        val divisor = unary()
                        if (divisor == 0.0) error("division by zero")
                        value %= divisor
                        operations++
                    }
                    else -> return value
                }
            }
        }

        private fun unary(): Double {
            skipSpaces()
            return when (peek()) {
                '-' -> {
                    pos++
                    -unary()
                }
                '+' -> {
                    pos++
                    unary()
                }
                else -> power()
            }
        }

        private fun power(): Double {
            val base = primary()
            skipSpaces()
            if (peek() == '^') {
                pos++
                val exponent = unary()
                if (abs(exponent) > MAX_ABS_EXPONENT) error("exponent too large")
                operations++
                return Math.pow(base, exponent)
            }
            return base
        }

        private fun primary(): Double {
            skipSpaces()
            if (peek() == '(') {
                pos++
                val value = expression()
                skipSpaces()
                if (peek() != ')') error("missing closing parenthesis")
                pos++
                return value
            }
            return number()
        }

        private fun number(): Double {
            skipSpaces()
            val start = pos
            var dotSeen = false
            while (pos < text.length) {
                val c = text[pos]
                if (c.isDigit()) {
                    pos++
                    continue
                }
                if (c == '.' && !dotSeen) {
                    dotSeen = true
                    pos++
                    continue
                }
                break
            }
            if (pos == start) error("number expected")
            return text.substring(start, pos).toDouble()
        }

        private fun peek(): Char? = if (pos < text.length) text[pos] else null

        private fun skipSpaces() {
            while (pos < text.length && text[pos].isWhitespace()) pos++
        }
    }
}
