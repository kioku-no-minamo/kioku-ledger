package com.kiokunominamo.ledger

import java.util.Locale

/**
 * 金额输入框里的四则运算：`12.5*2`、`(3+5)/2` 这类，支持 `+ - * /`、小数点与括号。
 *
 * 用它而不是「输入框只收数字」的原因：记账时经常要心算（三份平摊、含税价反推），
 * 先算再记容易错一位。表达式只在保存时求值一次，落库的永远是结果。
 *
 * 纯逻辑、不依赖 Android，`tools/LedgerTest.kt` 直接跑断言。
 * 递归下降求值：expr = term (('+'|'-') term)*，term = factor (('*'|'/') factor)*，
 * factor 支持一元负号与括号，不引入任何脚本引擎。
 */
object Calc {

    /** 表达式里的合法字符；键盘之外还有人用系统输入法打字，所以这里做白名单。 */
    fun sanitize(s: String): String =
        s.trim().replace(",", "").replace("×", "*").replace("÷", "/")
            .replace("−", "-").replace("（", "(").replace("）", ")")
            .replace(" ", "")

    /**
     * 求值。非法表达式（括号不配对、结尾是运算符、连续运算符、除零、空串等）返回 null——
     * 调用方据此提示「金额无效」，而不是悄悄当成 0。
     */
    fun eval(expr: String): Double? {
        var s = sanitize(expr)
        if (s.isEmpty()) return null
        // 开头允许一个 `+`：`+12.5` 等价于 `0+12.5`（记账页用它标示「收入」）。
        // 只允许在**最开头**，所以 `12++3` 依旧是非法输入。
        if (s.startsWith("+")) s = s.substring(1)
        if (s.isEmpty()) return null
        val p = Parser(s)
        val v = p.expr() ?: return null
        if (p.pos != s.length) return null     // 有剩余字符：比如 "12)" 或 "1 2"
        if (!v.isFinite()) return null
        return v
    }

    private class Parser(val s: String) {
        var pos = 0

        fun peek(): Char? = if (pos < s.length) s[pos] else null

        fun expr(): Double? {
            var left = term() ?: return null
            while (true) {
                val c = peek()
                if (c == '+' || c == '-') {
                    pos++
                    val right = term() ?: return null
                    left = if (c == '+') left + right else left - right
                } else {
                    return left
                }
            }
        }

        fun term(): Double? {
            var left = factor() ?: return null
            while (true) {
                val c = peek()
                if (c == '*' || c == '/') {
                    pos++
                    val right = factor() ?: return null
                    if (c == '/' && right == 0.0) return null
                    left = if (c == '*') left * right else left / right
                } else {
                    return left
                }
            }
        }

        fun factor(): Double? {
            val c = peek() ?: return null
            if (c == '-') {
                pos++
                val v = factor() ?: return null
                return -v
            }
            // 一元 `+` 故意不支持：`12++3` 这类输入应当被当成非法，而不是悄悄算成 15
            if (c == '(') {
                pos++
                val v = expr() ?: return null
                if (peek() != ')') return null
                pos++
                return v
            }
            return number()
        }

        fun number(): Double? {
            val start = pos
            var dot = false
            while (pos < s.length) {
                val ch = s[pos]
                if (ch.isDigit()) {
                    pos++
                } else if (ch == '.' && !dot) {
                    dot = true
                    pos++
                } else {
                    break
                }
            }
            if (pos == start) return null
            return s.substring(start, pos).toDoubleOrNull()
        }
    }

    /** 结果回填到输入框：整数不带小数点，一位小数不补零（12.5 而不是 12.50）。 */
    fun format(v: Double): String {
        val cents = Math.round(Math.abs(v) * 100.0)
        val sign = if (v < 0) "-" else ""
        val whole = cents / 100
        val frac = cents % 100
        return when {
            frac == 0L -> sign + whole
            frac % 10 == 0L -> sign + whole + "." + (frac / 10)
            else -> sign + whole + String.format(Locale.US, ".%02d", frac)
        }
    }

    /** 表达式里是否有运算符、括号或开头正负号（UI 用它决定要不要显示「= 结果」）。 */
    fun hasOperator(expr: String): Boolean {
        val s = sanitize(expr)
        if (s.isEmpty()) return false
        if (s.startsWith("+") || s.startsWith("-")) return true
        return s.drop(1).any { it == '+' || it == '-' || it == '*' || it == '/' }
    }


    /** 未闭合的左括号数量（`( )` 键据此决定该插左括号还是右括号）。 */
    fun openParens(expr: String): Int {
        var n = 0
        for (ch in sanitize(expr)) {
            if (ch == '(') n++ else if (ch == ')' && n > 0) n--
        }
        return n
    }
}
