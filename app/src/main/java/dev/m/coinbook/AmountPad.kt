package dev.m.coinbook

import android.app.Activity
import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout

/**
 * 金额输入条：**像系统 IME 一样从底部撑起半屏**（不是悬浮小窗）。
 *
 * 记账页的金额键盘就是这么用的，这里把它抽成公共实现，折扣 / 退款 / 预算 / 转账 /
 * 期初余额都走同一条输入体验：顶栏「标题 + 算式」、右侧 取消/保存，下面是同一块 [Keypad]。
 *
 * 直接挂在 Activity 的 content 根布局上，所以从任何页面（含 AccountsPage / RecurringPage）
 * 调用都行；收起时把自己从父容器移除。
 */
object AmountPad {

    private var current: View? = null

    fun show(
        act: Activity,
        c: Colors,
        currency: String,
        title: String,
        initialMinor: Long,
        hint: String? = null,
        allowNote: Boolean = false,
        noteHint: String = "",
        allowZero: Boolean = false,
        onOk: (minor: Long, note: String) -> Unit
    ) {
        dismiss()
        val ctx: Context = act
        act.hideSystemKeyboard()

        var expr = if (initialMinor > 0) Calc.format(initialMinor / 100.0) else ""

        val overlay = FrameLayout(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val scrim = View(ctx).apply {
            setBackgroundColor(0x66000000)
            isClickable = true
            setOnClickListener { dismiss() }
        }
        overlay.addView(scrim)

        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(c.surfaceContainerLow)
            setPadding(ctx.dp(10f), ctx.dp(8f), ctx.dp(10f), ctx.dp(10f))
            // 面板贴着屏幕底部，往上撑起键盘高度
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        }
        overlay.addView(panel)

        // 备注（退款用）：放最上面，打字时把键盘收起，避免系统输入法盖住它
        val note = EditText(ctx).apply {
            setHint(noteHint.ifEmpty { L.t("note_hint") })
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Font.of(ctx, 400)
            setTextColor(c.onSurface)
            setHintTextColor(withAlpha(c.onSurfaceVariant, 0.6f))
            inputType = InputType.TYPE_CLASS_TEXT
            background = ctx.outlinedFieldBg(0x00000000, c.outline)
            setPadding(ctx.dp(14f), ctx.dp(10f), ctx.dp(14f), ctx.dp(10f))
            visibility = if (allowNote) View.VISIBLE else View.GONE
        }
        if (allowNote) {
            panel.addView(note, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                bottomMargin = ctx.dp(8f)
            })
        }

        // 顶栏：标题（左）· 取消/保存（右）
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ctx.dp(4f), 0, ctx.dp(4f), ctx.dp(2f))
        }
        head.addView(
            ctx.txt(title, 15f, c.onSurface, true),
            LinearLayout.LayoutParams(0, ctx.dp(44f), 1f).apply { gravity = Gravity.CENTER_VERTICAL }
        )
        head.addView(ctx.txt(L.t("cancel"), 14f, c.onSurfaceVariant, true).apply {
            gravity = Gravity.CENTER
            setPadding(ctx.dp(12f), 0, ctx.dp(12f), 0)
            isClickable = true
            setOnClickListener { dismiss() }
        }, LinearLayout.LayoutParams(WRAP, ctx.dp(44f)))
        head.addView(ctx.txt(L.t("save"), 14f, c.primary, true).apply {
            gravity = Gravity.CENTER
            setPadding(ctx.dp(12f), 0, ctx.dp(12f), 0)
            isClickable = true
            setOnClickListener {
                val v = Calc.eval(expr)
                if (v == null || (Math.abs(v) <= 0.0 && !allowZero)) {
                    android.widget.Toast.makeText(ctx, L.t("invalid_amount"), android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    val minor = Math.round(Math.abs(v) * 100.0)
                    val text = note.text.toString().trim()
                    dismiss()
                    onOk(minor, text)
                }
            }
        }, LinearLayout.LayoutParams(WRAP, ctx.dp(44f)))
        panel.addView(head, LinearLayout.LayoutParams(MATCH, WRAP))
        if (!hint.isNullOrEmpty()) {
            panel.addView(ctx.txt(hint, 12f, c.onSurfaceVariant).apply {
                setPadding(ctx.dp(6f), 0, ctx.dp(6f), ctx.dp(4f))
            }, LinearLayout.LayoutParams(MATCH, WRAP))
        }

        val keypad = Keypad(
            ctx, c, currency,
            { v -> moneyText(Math.round(v * 100), currency) },
            { key -> expr = applyKey(expr, key) },
            { }
        )
        keypad.refresh(expr)
        panel.addView(keypad.view, LinearLayout.LayoutParams(MATCH, WRAP))
        note.setOnFocusChangeListener { _, has ->
            keypad.view.visibility = if (has) View.GONE else View.VISIBLE
        }

        val root = act.findViewById<ViewGroup>(android.R.id.content)
        root.addView(overlay)
        current = overlay

        // 从底部滑上来（面板高度未知时用 240dp 兜底）
        panel.post {
            val h = if (panel.height > 0) panel.height else act.dp(260f)
            panel.translationY = h.toFloat()
            scrim.alpha = 0f
            panel.animate().translationY(0f)
                .setDuration(Motion.scaled(act, Motion.MEDIUM2))
                .setInterpolator(Motion.emphasizedDecelerate).start()
            scrim.animate().alpha(1f).setDuration(Motion.scaled(act, Motion.SHORT4)).start()
        }
    }

    /** 收起并移除（幂等）。 */
    fun dismiss() {
        val v = current ?: return
        current = null
        val parent = v.parent as? ViewGroup ?: return
        val panel = (v as? FrameLayout)?.getChildAt(1)
        if (panel != null) {
            panel.animate().translationY(panel.height.toFloat())
                .setDuration(Motion.scaled(panel.context, Motion.SHORT4))
                .setInterpolator(Motion.emphasizedAccelerate)
                .withEndAction { parent.removeView(v) }
                .start()
            v.animate().alpha(0f).setDuration(Motion.scaled(panel.context, Motion.SHORT4)).start()
        } else {
            parent.removeView(v)
        }
    }

    /** 与记账页一致的按键规则（连续运算符替换、括号按上下文、小数点去重）。 */
    internal fun applyKey(current: String, key: String): String {
        val last = current.lastOrNull()
        val lastIsOp = last != null && last in "+-*/"
        val lastIsOpen = last == '('
        val lastEndsValue = last != null && (last.isDigit() || last == ')')
        if (key.length == 1 && key in "+-*/") {
            return when {
                current.isEmpty() -> if (key == "-" || key == "+") key else current
                lastIsOp -> current.dropLast(1) + key
                lastIsOpen -> if (key == "-") current + key else current
                last == '.' -> current.dropLast(1) + key
                else -> current + key
            }
        }
        if (key == Keypad.PAREN) {
            val closing = Calc.openParens(current) > 0
            return when {
                closing && lastEndsValue -> current + ")"
                !closing && (last == null || lastIsOp || lastIsOpen) -> current + "("
                else -> current
            }
        }
        if (key == ".") {
            val idx = current.indexOfLast { it in "+-*/(" }
            val seg = if (idx >= 0) current.substring(idx + 1) else current
            return when {
                current.isEmpty() -> "0."
                lastIsOp || lastIsOpen -> current + "0."
                seg.contains('.') -> current
                else -> current + key
            }
        }
        return when (key) {
            Keypad.CLEAR -> ""
            Keypad.BACKSPACE -> if (current.isEmpty()) current else current.dropLast(1)
            Keypad.EQUALS -> Calc.eval(current)?.let { Calc.format(Math.abs(it)) } ?: current
            else -> if (last == ')') current else current + key
        }
    }

    private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
}

private fun Activity.hideSystemKeyboard() {
    val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
    val f = currentFocus ?: return
    imm.hideSoftInputFromWindow(f.windowToken, 0)
}
