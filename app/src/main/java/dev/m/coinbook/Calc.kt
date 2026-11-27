package dev.m.coinbook

import java.util.Locale

/**
 * 金额输入框里的四则运算：`12.5*2`、`100-30/2` 这类，只要 `+ - * /` 与小数点。
 *
 * 用它而不是「输入框只收数字」的原因：记账时经常要心算（三份平摊、含税价反推），
 * 先算再记容易错一位。表达式只在保存时求值一次，落库的永远是结果。
 *
 * 纯逻辑、不依赖 Android，`tools/LedgerTest.kt` 直接跑断言。
 * 求值走两遍扫描（先乘除后加减），不引入任何脚本引擎。
 */
object Calc {

    /** 表达式里的合法字符；键盘之外还有人用系统输入法打字，所以这里做白名单。 */
    fun sanitize(s: String): String =
        s.trim().replace(",", "").replace("×", "*").replace("÷", "/")
            .replace("−", "-").replace(" ", "")

    /**
     * 求值。非法表达式（结尾是运算符、连续运算符、除零、空串等）返回 null——
     * 调用方据此提示「金额无效」，而不是悄悄当成 0。
     */
    fun eval(expr: String): Double? {
        val s = sanitize(expr)
        if (s.isEmpty()) return null
        // 允许开头一个负号（退款场景），但金额本身要求 > 0，由调用方判断
        var i = 0
        val n = s.length
        val nums = ArrayList<Double>()
        val ops = ArrayList<Char>()

        fun readNumber(): Double? {
            val start = i
            var dot = false
            while (i < n) {
                val ch = s[i]
                if (ch.isDigit()) {
                    i++
                } else if (ch == '.' && !dot) {
                    dot = true
                    i++
                } else {
                    break
                }
            }
            if (i == start) return null
            return s.substring(start, i).toDoubleOrNull()
        }

        var expectNumber = true
        while (i < n) {
            val ch = s[i]
            if (ch == '+' || ch == '-' || ch == '*' || ch == '/') {
                if (expectNumber) {
                    // 开头的负号并到数字里
                    if (ch == '-' && nums.isEmpty() && ops.isEmpty() && i + 1 < n) {
                        i++
                        val v = readNumber() ?: return null
                        nums.add(-v)
                        expectNumber = false
                        continue
                    }
                    return null
                }
                ops.add(ch)
                i++
                expectNumber = true
            } else {
                if (!expectNumber) return null
                val v = readNumber() ?: return null
                nums.add(v)
                expectNumber = false
            }
        }
        if (expectNumber) return null          // 结尾是运算符
        if (nums.size != ops.size + 1) return null

        // 第一遍：乘除
        val flatNums = ArrayList<Double>()
        val flatOps = ArrayList<Char>()
        flatNums.add(nums[0])
        for (k in ops.indices) {
            val op = ops[k]
            val rhs = nums[k + 1]
            when (op) {
                '*' -> flatNums[flatNums.size - 1] = flatNums.last() * rhs
                '/' -> {
                    if (rhs == 0.0) return null
                    flatNums[flatNums.size - 1] = flatNums.last() / rhs
                }
                else -> {
                    flatOps.add(op)
                    flatNums.add(rhs)
                }
            }
        }
        // 第二遍：加减
        var acc = flatNums[0]
        for (k in flatOps.indices) {
            acc = if (flatOps[k] == '+') acc + flatNums[k + 1] else acc - flatNums[k + 1]
        }
        if (!acc.isFinite()) return null
        return acc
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

    /** 表达式是否含运算符（UI 用它决定要不要显示「= 结果」这一行）。 */
    fun hasOperator(expr: String): Boolean =
        sanitize(expr).drop(1).any { it == '+' || it == '-' || it == '*' || it == '/' }
}
