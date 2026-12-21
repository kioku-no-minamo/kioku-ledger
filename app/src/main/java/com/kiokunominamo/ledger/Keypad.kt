package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView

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
 *
 * 3.57 M3E：按键统一 FULL 胶囊（数字 surfaceContainerHighest / 运算符 secondaryContainer /
 * `=` primary / C·⌫ surfaceContainerHigh）；高度走 [Size.keyHeight]，字号走 TypeRole；
 * 按压是 fast spatial 弹簧缩放（0.96 ↔ 1）+ 轻触感；退格长按连删保留。
 */
class Keypad(
    private val ctx: Context,
    private val c: Colors,
    private val currency: String,
    private val money: (Double) -> String,
    private val onKey: (String) -> Unit,
    /**
     * AmountPad 自带更大的金额读数时置 false：不画键盘顶栏（货币 / 算式 / 结果），只保留按键。
     * 默认 true，Editor 仍用键盘顶栏显示算式。
     */
    private val showHead: Boolean = true,
    private val onCurrency: () -> Unit
) {
    /** 每个按键自己的 scale 弹簧：按住 / 松开 / 再按从当前值与速度重定向。 */
    private val pressStates = HashMap<View, SpringValue>()

    val view: LinearLayout
    private val exprView: TextView
    private val resultView: TextView
    private val keyH = Size.keyHeight

    init {
        view = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(Space.s), ctx.dp(Space.s), ctx.dp(Space.s), ctx.dp(Space.s))
            background = ctx.roundBg(c.surfaceContainerLow, Shape.XL)
        }

        // 顶栏：货币符号 pill + 算式（靠左）+「= 结果」tonal 胶囊；整行 48dp。
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ctx.dp(Space.xs), 0, ctx.dp(Space.xs), 0)
        }
        val coin = ctx.txt(currency, TypeRole.TitleLarge.size, c.onSecondaryContainer, heavy = true).apply {
            // 货币按钮 48dp 高（拉满顶栏），不显式居中会贴顶，和右边垂直居中的算式错开
            gravity = Gravity.CENTER
            setPadding(ctx.dp(Space.m), 0, ctx.dp(Space.m), 0)
            background = ctx.rippleBg(
                c.secondaryContainer, Shape.FULL,
                withAlpha(c.onSecondaryContainer, StateLayer.PRESSED)
            )
            isClickable = true
            setOnClickListener { onCurrency() }
            contentDescription = L.t("currency")
        }
        head.addView(coin, LinearLayout.LayoutParams(WRAP, ctx.dp(Size.touchMin)))
        exprView = ctx.txt("", TypeRole.TitleLarge.size, c.onSurface, heavy = true).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            maxLines = 1
            setPadding(ctx.dp(Space.s), 0, ctx.dp(Space.s), 0)
            // 太长就从左边截：右边是「= 结果」，不能被挤掉
            ellipsize = android.text.TextUtils.TruncateAt.START
        }
        head.addView(
            exprView,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        )
        resultView = ctx.txt("", TypeRole.TitleMedium.size, c.onSecondaryContainer, heavy = true).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            background = ctx.roundBg(c.secondaryContainer, Shape.FULL)
            setPadding(ctx.dp(Space.m), 0, ctx.dp(Space.m), 0)
        }
        head.addView(
            resultView,
            LinearLayout.LayoutParams(WRAP, ctx.dp(Size.chip))
        )
        if (showHead) {
            view.addView(
                head,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(Size.touchMin))
            )
        }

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
                    height = ctx.dp(if (rowSpan == 1) keyH else keyH * 2 + Space.s)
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
        val operator = key == "/" || key == "*" || key == "-" || key == "+" || key == PAREN
        val fill = when {
            primary -> c.primary
            digit -> c.surfaceContainerHighest
            operator -> c.secondaryContainer
            else -> c.surfaceContainerHigh
        }
        val fg = when {
            primary -> c.onPrimary
            digit -> c.onSurface
            operator -> c.onSecondaryContainer
            else -> c.onSurfaceVariant
        }
        // 数字 / 运算符 / = 用 HeadlineSmall(24sp)；C / ⌫ / 括号降一档到 TitleMedium(16sp)。
        val size = when {
            key == PAREN || key == CLEAR || key == BACKSPACE -> TypeRole.TitleMedium.size
            else -> TypeRole.HeadlineSmall.size
        }
        val v = ctx.txt(
            glyph(key), size, fg,
            medium = key == PAREN, heavy = key != PAREN
        ).apply {
            gravity = Gravity.CENTER
            // M3E 键：全圆胶囊（44dp 高 → 22dp 半圆；= 跨两行是长胶囊）
            background = ctx.rippleBg(fill, Shape.FULL, withAlpha(fg, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { onKey(key) }
        }
        bindKeyFeedback(v, key)
        return v
    }

    /**
     * 按压反馈：fast spatial 弹簧缩到 0.96、松手回 1，并给一次轻触感。
     * 不用 Components.pressScale 是因为 ⌫ 的长按连删要挂在同一条 touch listener 上。
     */
    private fun bindKeyFeedback(v: View, key: String) {
        val repeatable = key == BACKSPACE
        val handler = Handler(Looper.getMainLooper())
        var tick: Runnable? = null
        if (repeatable) {
            v.setOnLongClickListener {
                stopRepeat(handler, tick)
                val r = object : Runnable {
                    override fun run() {
                        onKey(BACKSPACE)
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        handler.postDelayed(this, REPEAT_INTERVAL_MS)
                    }
                }
                tick = r
                handler.postDelayed(r, REPEAT_DELAY_MS)
                true
            }
            // 键盘 / 面板被收走时停掉连删，避免 handler 在已脱离的 view 上继续回调
            v.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) {}
                override fun onViewDetachedFromWindow(view: View) {
                    stopRepeat(handler, tick)
                    tick = null
                }
            })
        }
        v.setOnTouchListener { view, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    springPress(view, true)
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    springPress(view, false)
                    if (repeatable) stopRepeat(handler, tick.also { tick = null })
                }
            }
            false
        }
    }

    /** 真正的 SpringValue（等价于 Components.pressScale）：按住 / 松开都保留速度。 */
    private fun springPress(v: View, down: Boolean) {
        val target = if (down) 0.96f else 1f
        if (!Motion.enabled(v.context)) {
            v.scaleX = target
            v.scaleY = target
            return
        }
        val state = pressStates.getOrPut(v) { SpringValue(1f) }
        state.animateTo(
            v.context, M3ESpring.expressiveFastSpatial, target,
            onUpdate = { s ->
                v.scaleX = s
                v.scaleY = s
            }
        )
    }

    private fun stopRepeat(
        handler: Handler,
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

        /** 退格长按连删的节奏（行为参数，不是动画时长）。 */
        private const val REPEAT_DELAY_MS = 400L
        private const val REPEAT_INTERVAL_MS = 70L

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
