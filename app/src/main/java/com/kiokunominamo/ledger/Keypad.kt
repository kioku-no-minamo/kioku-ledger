package com.kiokunominamo.ledger

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.LinearLayout

/**
 * 记账页的内置键盘（不弹系统输入法）。
 *
 * ```
 * (货币符号)(算式靠左)                     (= 结果)
 * [ C ][ ÷ ][ × ][ ⌫ ]
 * [ 7 ][ 8 ][ 9 ][ - ]
 * [ 4 ][ 5 ][ 6 ][ + ]
 * [ 1 ][ 2 ][ 3 ][ = ]      ← = 跨两行
 * [ ( ) ][ 0 ][ . ][ = ]
 * ```
 *
 * 金额常要心算（三份平摊、含税价反推），所以支持 `+ - * /` 与括号；
 * 表达式在保存时求值一次（[Calc]），落库的永远是结果。
 *
 * 键值一律用 ASCII（`*` `/` `-`），显示时才换成排版符号（`×` `÷` `−`）——
 * 计算器和表达式都只认 ASCII。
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

    private val keyH = 50f

    init {
        view = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(Space.s), ctx.dp(Space.s), ctx.dp(Space.s), ctx.dp(Space.s))
            background = ctx.roundBg(c.surfaceContainerLow, Shape.L)
        }

        // 顶栏：货币符号 + 算式（靠左），右侧挂「= 结果」；整行高度与按键一致
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ctx.dp(Space.xs), 0, ctx.dp(Space.m), 0)
        }
        val coin = ctx.txt(currency, TypeRole.TitleLarge.size, c.primary, true).apply {
            // 高度是 MATCH_PARENT，不显式居中会贴顶，和右边垂直居中的算式错开
            gravity = Gravity.CENTER
            setPadding(ctx.dp(Space.s), 0, ctx.dp(Space.s), 0)
            background = ctx.rippleBg(0x00000000, Shape.S, withAlpha(c.primary, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { onCurrency() }
        }
        coin.contentDescription = L.t("currency")
        head.addView(
            coin,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        exprView = ctx.txt("", TypeRole.TitleLarge.size, c.onSurface, true).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            maxLines = 1
            setPadding(ctx.dp(Space.xxs), 0, ctx.dp(Space.s), 0)
            // 太长就从左边截：右边是「= 结果」，不能被挤掉
            ellipsize = android.text.TextUtils.TruncateAt.START
        }
        head.addView(
            exprView,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        )
        resultView = ctx.txt("", TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            maxLines = 1
        }
        head.addView(
            resultView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        view.addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(keyH)))

        // 键区：GridLayout 保证四列等宽、五行等高，跨两行的 = 也和其它键一样齐
        val grid = GridLayout(ctx).apply {
            rowCount = 5
            columnCount = 4
            useDefaultMargins = false
        }
        val layout = listOf(
            listOf(CLEAR, "/", "*", BACKSPACE),
            listOf("7", "8", "9", "-"),
            listOf("4", "5", "6", "+"),
            listOf("1", "2", "3", EQUALS),
            listOf(PAREN, "0", ".", EQUALS)
        )
        for (r in layout.indices) {
            for (col in layout[r].indices) {
                val key = layout[r][col]
                if (key == EQUALS && r != 3) continue      // 等号只在第一处添加，跨两行
                val rowSpan = if (key == EQUALS) 2 else 1
                val lp = GridLayout.LayoutParams(
                    GridLayout.spec(r, rowSpan, GridLayout.FILL),
                    GridLayout.spec(col, 1f)
                ).apply {
                    width = 0
                    height = ctx.dp(if (rowSpan == 1) keyH else keyH * 2 + 6f)
                    setMargins(ctx.dp(Space.xs), ctx.dp(Space.xs), ctx.dp(Space.xs), ctx.dp(Space.xs))
                }
                grid.addView(keyView(key), lp)
            }
        }
        view.addView(
            grid,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        refresh("")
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
        val size = if (key == PAREN) 15f else 20f
        val v = ctx.txt(glyph(key), size, fg, !digit).apply {
            gravity = Gravity.CENTER
            background = bg
            isClickable = true
            setOnClickListener { onKey(key) }
        }
        if (key == BACKSPACE) makeRepeatable(v) else Unit
        return v
    }

    /** 退格支持长按连删：按住 400ms 后每 70ms 删一个，抬手就停。 */
    private fun makeRepeatable(v: View) {
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        var tick: Runnable? = null
        v.setOnLongClickListener {
            stopRepeat(handler, tick)
            val r = object : Runnable {
                override fun run() {
                    onKey(BACKSPACE)
                    handler.postDelayed(this, 70)
                }
            }
            tick = r
            handler.postDelayed(r, 400)
            true
        }
        v.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_UP,
                android.view.MotionEvent.ACTION_CANCEL -> stopRepeat(handler, tick.also { tick = null })
            }
            false
        }
    }

    private fun stopRepeat(
        handler: android.os.Handler,
        r: Runnable?
    ) {
        if (r != null) handler.removeCallbacks(r)
    }

    /** 刷新顶栏：算式与「= 结果」。空表达式显示 0.00 占位。 */
    fun refresh(expr: String) {
        if (expr.isEmpty()) {
            exprView.text = "0.00"
            exprView.setTextColor(withAlpha(c.onSurfaceVariant, 0.45f))
        } else {
            exprView.text = display(expr)
            exprView.setTextColor(c.onSurface)
        }
        val v = if (Calc.hasOperator(expr)) Calc.eval(expr) else null
        if (v != null && Math.abs(v) > 0) {
            // 开头的 + / - 表示收入/支出方向，结果行按绝对值显示
            resultView.text = "= " + money(Math.abs(v))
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

        /** ASCII → 排版符号（只影响显示）。 */
        fun glyph(key: String): String = when (key) {
            BACKSPACE -> "⌫"
            "*" -> "×"
            "/" -> "÷"
            "-" -> "−"
            else -> key
        }

        /** 算式显示：`*` `/` `-` 换成 `×` `÷` `−`，与键盘上的符号一致。 */
        fun display(expr: String): String {
            val sb = StringBuilder(expr.length)
            for (ch in expr) {
                sb.append(
                    when (ch) {
                        '*' -> '×'
                        '/' -> '÷'
                        '-' -> '−'
                        else -> ch
                    }
                )
            }
            return sb.toString()
        }
    }
}
