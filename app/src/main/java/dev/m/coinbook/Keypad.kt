package dev.m.coinbook

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout

/**
 * 记账页的内置键盘（不弹系统输入法）。
 *
 * ```
 * (货币符号)(算式)            ← 顶栏，货币符号是个可点的接口（多币种稍后接）
 * [ C ][ × ][ ÷ ][ ⌫ ]
 * [ 7 ][ 8 ][ 9 ][ − ]
 * [ 4 ][ 5 ][ 6 ][ + ]
 * [ 1 ][ 2 ][ 3 ][ =  ]      ← = 跨两行
 * [ ( ) ][ 0 ][ . ][ =  ]
 * ```
 *
 * 金额常要心算（三份平摊、含税价反推），所以支持 `+ - * /` 与括号；
 * 表达式在保存时求值一次（[Calc]），落库的永远是结果。
 */
class Keypad(
    private val ctx: Context,
    private val c: Colors,
    private val currency: String,
    private val money: (Double) -> String,
    private val onKey: (String) -> Unit,
    private val onCurrency: () -> Unit
) {

    val view: LinearLayout
    private val exprView: android.widget.TextView
    private val resultView: android.widget.TextView

    init {
        view = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(8f), ctx.dp(4f), ctx.dp(8f), ctx.dp(8f))
            background = ctx.roundBg(c.surfaceContainerLow, Shape.L)
        }

        // 顶栏：货币符号（可点）+ 算式
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ctx.dp(6f), 0, ctx.dp(6f), 0)
        }
        val coin = ctx.txt(currency, 22f, c.primary, true).apply {
            setPadding(ctx.dp(8f), ctx.dp(6f), ctx.dp(8f), ctx.dp(6f))
            background = ctx.rippleBg(0x00000000, Shape.S, withAlpha(c.primary, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { onCurrency() }
        }
        coin.contentDescription = L.t("currency")
        head.addView(coin, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        exprView = ctx.txt("", 26f, c.onSurface, true).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.START
        }
        head.addView(
            exprView,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = ctx.dp(6f)
            }
        )
        view.addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        resultView = ctx.txt("", 13f, c.onSurfaceVariant).apply {
            gravity = Gravity.END
            setPadding(0, 0, ctx.dp(10f), ctx.dp(4f))
            visibility = View.GONE
        }
        view.addView(resultView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // 1–3 行：整行四格
        view.addView(row(listOf(CLEAR, "*", "/", BACKSPACE), null))
        view.addView(row(listOf("7", "8", "9", "-"), null))
        view.addView(row(listOf("4", "5", "6", "+"), null))

        // 4–5 行：左边三列 + 右边跨两行的等号
        val bottom = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val leftCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        leftCol.addView(row(listOf("1", "2", "3"), 3))
        leftCol.addView(row(listOf(PAREN, "0", "."), 3))
        bottom.addView(
            leftCol,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 3f)
        )
        bottom.addView(
            keyView(EQUALS),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                setMargins(ctx.dp(3f), ctx.dp(3f), ctx.dp(3f), ctx.dp(3f))
            }
        )
        view.addView(bottom, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        refresh("")
    }

    /** [cols] 为 null 时按 4 列均分；给 3 表示只画左边三列（第 4 列让给跨行的等号）。 */
    private fun row(keys: List<String>, cols: Int?): LinearLayout {
        val line = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val n = cols ?: keys.size
        for (i in 0 until n) {
            line.addView(
                keyView(keys[i]),
                LinearLayout.LayoutParams(0, ctx.dp(50f), 1f).apply {
                    setMargins(ctx.dp(3f), ctx.dp(3f), ctx.dp(3f), ctx.dp(3f))
                }
            )
        }
        return line
    }

    private fun keyView(key: String): View {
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
        // 键值走 ASCII（+ - * /），显示走排版符号（− × ÷）：Calc 与 appendKey 只认 ASCII
        val label = when (key) {
            BACKSPACE -> "⌫"
            "*" -> "×"
            "/" -> "÷"
            "-" -> "−"
            else -> key
        }
        val size = if (key == PAREN) 15f else 20f
        return ctx.txt(label, size, fg, !digit).apply {
            gravity = Gravity.CENTER
            background = bg
            isClickable = true
            setOnClickListener { onKey(key) }
        }
    }

    /** 刷新顶栏：算式与「= 结果」。空表达式显示 0.00 占位。 */
    fun refresh(expr: String) {
        if (expr.isEmpty()) {
            exprView.text = "0.00"
            exprView.setTextColor(withAlpha(c.onSurfaceVariant, 0.45f))
        } else {
            exprView.text = expr
            exprView.setTextColor(c.onSurface)
        }
        val v = if (Calc.hasOperator(expr)) Calc.eval(expr) else null
        if (v != null && v > 0) {
            resultView.text = "= " + money(v)
            resultView.visibility = View.VISIBLE
        } else {
            resultView.visibility = View.GONE
        }
    }

    companion object {
        const val CLEAR = "C"
        const val BACKSPACE = "⌫"
        const val EQUALS = "="
        /** 括号键：按上下文决定插左括号还是右括号。 */
        const val PAREN = "( )"
    }
}
