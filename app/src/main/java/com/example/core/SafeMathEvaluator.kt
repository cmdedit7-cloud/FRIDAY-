package com.example.core

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

object SafeMathEvaluator {
    private val percentOfRegex = Regex(
        """^\s*(\d+(?:\.\d+)?)\s*%\s*(?:of)\s*(\d+(?:\.\d+)?)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val pureExpressionRegex = Regex("""^[0-9+\-*/().\s^%x×÷]+$""")

    fun tryEvaluate(raw: String): String? {
        val cleaned = raw
            .replace(Regex("^(?:what is|what's|calculate|calc|compute|solve|eval)\\s+", RegexOption.IGNORE_CASE), "")
            .replace("?", "")
            .trim()
        if (cleaned.isBlank()) return null

        // Handle "25% of 400"
        percentOfRegex.matchEntire(cleaned)?.let { match ->
            val pct = match.groupValues[1].toDoubleOrNull() ?: return null
            val base = match.groupValues[2].toDoubleOrNull() ?: return null
            return formatNumber((pct / 100.0) * base)
        }

        val normalized = cleaned
            .replace("×", "*")
            .replace("x", "*", ignoreCase = true)
            .replace("÷", "/")
            .replace(",", "")

        if (!pureExpressionRegex.matches(normalized)) return null
        if (!normalized.any { it in "+-*/^%" }) return null

        return try {
            val result = Parser(normalized).parse()
            if (result.isNaN() || result.isInfinite()) null else formatNumber(result)
        } catch (_: Exception) {
            null
        }
    }

    private fun formatNumber(value: Double): String {
        val rounded = value.roundToLong()
        return if (abs(value - rounded.toDouble()) < 1e-9) {
            rounded.toString()
        } else {
            String.format("%.4f", value).trimEnd('0').trimEnd('.')
        }
    }

    private class Parser(private val src: String) {
        private var pos = 0

        fun parse(): Double {
            val value = parseExpression()
            skipWhitespace()
            if (pos < src.length) throw IllegalArgumentException("Unexpected char")
            return value
        }

        private fun parseExpression(): Double {
            var left = parseTerm()
            while (true) {
                skipWhitespace()
                left = when {
                    match('+') -> left + parseTerm()
                    match('-') -> left - parseTerm()
                    else -> return left
                }
            }
        }

        private fun parseTerm(): Double {
            var left = parsePower()
            while (true) {
                skipWhitespace()
                left = when {
                    match('*') -> left * parsePower()
                    match('/') -> {
                        val divisor = parsePower()
                        if (abs(divisor) < 1e-12) throw ArithmeticException("Divide by zero")
                        left / divisor
                    }
                    match('%') -> left % parsePower()
                    else -> return left
                }
            }
        }

        private fun parsePower(): Double {
            val base = parseUnary()
            skipWhitespace()
            return if (match('^')) base.pow(parsePower()) else base
        }

        private fun parseUnary(): Double {
            skipWhitespace()
            return when {
                match('+') -> parseUnary()
                match('-') -> -parseUnary()
                else -> parsePrimary()
            }
        }

        private fun parsePrimary(): Double {
            skipWhitespace()
            if (match('(')) {
                val inner = parseExpression()
                skipWhitespace()
                if (!match(')')) throw IllegalArgumentException("Missing ')'")
                return inner
            }
            val start = pos
            while (pos < src.length && (src[pos].isDigit() || src[pos] == '.')) {
                pos++
            }
            if (pos == start) throw IllegalArgumentException("Expected number")
            return src.substring(start, pos).toDouble()
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun match(ch: Char): Boolean {
            if (pos < src.length && src[pos] == ch) {
                pos++
                return true
            }
            return false
        }
    }
}
