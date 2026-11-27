package com.nimbus.launcher.util

import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.abs
import kotlin.math.floor

/** Spotlight calculator: + - * / % ^ and parentheses. Returns null when the query is not math. */
object Calc {
    fun evaluate(input: String): Double? {
        val s = input.lowercase()
            .replace('×', '*').replace('÷', '/').replace('x', '*')
            .replace(" ", "").replace(",", "")
        if (s.length < 2) return null
        if (!s.any { it.isDigit() }) return null
        if (s.none { it in "+-*/^%" }) return null
        if (!s.all { it.isDigit() || it in "+-*/^%()." }) return null
        if (s.length == 2 && s[0] == '-') return null
        return try {
            val p = Parser(s)
            val v = p.expr()
            if (p.pos != s.length || v.isNaN() || v.isInfinite()) null else v
        } catch (e: Exception) {
            null
        }
    }

    fun format(v: Double): String {
        if (v == floor(v) && abs(v) < 1e15) return String.format(java.util.Locale.US, "%,d", v.toLong())
        return BigDecimal(v).round(MathContext(10)).stripTrailingZeros().toPlainString()
    }

    private class Parser(val s: String) {
        var pos = 0
        private fun peek(): Char = if (pos < s.length) s[pos] else '\u0000'

        fun expr(): Double {
            var v = term()
            while (true) {
                when (peek()) {
                    '+' -> { pos++; v += term() }
                    '-' -> { pos++; v -= term() }
                    else -> return v
                }
            }
        }

        private fun term(): Double {
            var v = factor()
            while (true) {
                when (peek()) {
                    '*' -> { pos++; v *= factor() }
                    '/' -> { pos++; v /= factor() }
                    '%' -> {
                        pos++
                        if (pos >= s.length || s[pos] in "+-*/)") v /= 100.0 else v %= factor()
                    }
                    else -> return v
                }
            }
        }

        private fun factor(): Double {
            val base = unary()
            if (peek() == '^') { pos++; return Math.pow(base, factor()) }
            return base
        }

        private fun unary(): Double {
            if (peek() == '-') { pos++; return -unary() }
            if (peek() == '+') { pos++; return unary() }
            return primary()
        }

        private fun primary(): Double {
            if (peek() == '(') {
                pos++
                val v = expr()
                if (peek() == ')') pos++
                return v
            }
            val start = pos
            while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
            require(start != pos)
            return s.substring(start, pos).toDouble()
        }
    }
}
