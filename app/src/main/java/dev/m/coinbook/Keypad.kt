package dev.m.coinbook

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout

/**
 * 记账页的内置键盘（不弹系统输入法）。
 *
 * 除了 0–9 与小数点，还带 `+ - * /`：金额常要心算（三份平摊、含税价反推），
 * 先算再记容易错一位。表达式在保存时求值一次（[Calc]），落库的永远是结果。
 *
 * 布局 4 列 × 5 行：
 * ```
 *  C   ⌫   ÷   ×
 *  7   8   9   −
 *  4   5   6   +
 *  1   2   3   .
 *  0   0   =   =
 * ```
 * 其中 `0` 与 `=` 各跨两列（最后一行左边是 0，右边是等号）。
 */
object Keypad {

    const val CLEAR = "C"
    const val BACKSPACE = "⌫"
    const val EQUALS = "="

    /** 4 列 × 5 行；null 表示被上一格的跨列占掉了。 */
    private val ROWS: List<List<String?>> = listOf(
        listOf(CLEAR, BACKSPACE, "/", "*"),
        listOf("7", "8", "9", "-"),
        listOf("4", "5", "6", "+"),
        listOf("1", "2", "3", "."),
        listOf("0", null, EQUALS, null)
    )

    fun build(ctx: Context, c: Colors, onKey: (String) -> Unit): LinearLayout {
        val pad = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(8f), ctx.dp(6f), ctx.dp(8f), ctx.dp(8f))
            background = ctx.roundBg(c.surfaceContainerLow, Shape.L)
        }
        for (row in ROWS) {
            val line = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            var i = 0
            while (i < 4) {
                val key = row[i]
                if (key == null) {
                    i++
                    continue
                }
                // 0 与 = 各跨两列
                val span = if ((key == "0" || key == EQUALS) && i == 0) 2 else 1
                val weight = if (span == 2) 2f else 1f
                line.addView(
                    keyView(ctx, c, key, onKey),
                    LinearLayout.LayoutParams(0, ctx.dp(52f), weight).apply {
                        setMargins(ctx.dp(3f), ctx.dp(3f), ctx.dp(3f), ctx.dp(3f))
                    }
                )
                i += span
            }
            pad.addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        return pad
    }

    private fun keyView(ctx: Context, c: Colors, key: String, onKey: (String) -> Unit): View {
        val digit = key.length == 1 && (key[0].isDigit() || key == ".")
        val primary = key == EQUALS
        val bg = when {
            primary -> ctx.rippleBg(c.primary, Shape.M, withAlpha(c.onPrimary, StateLayer.PRESSED))
            digit -> ctx.rippleBg(c.surfaceContainerHigh, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
            else -> ctx.rippleBg(c.surfaceContainer, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
        }
        val fg = when {
            primary -> c.onPrimary
            digit -> c.onSurface
            else -> c.primary
        }
        val label = when (key) {
            BACKSPACE -> "⌫"
            "/" -> "÷"
            "*" -> "×"
            "-" -> "−"
            else -> key
        }
        return ctx.txt(label, 20f, fg, !digit).apply {
            gravity = Gravity.CENTER
            background = bg
            isClickable = true
            setOnClickListener { onKey(key) }
        }
    }
}
