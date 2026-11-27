package dev.m.coinbook

import android.app.Activity
import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout

/**
 * 金额输入弹层：**统一用内置键盘**（不再弹系统输入法）。
 *
 * 之前折扣/退款/转账这类金额都是普通 `EditText` 对话框，会顶起系统键盘；
 * 记账页又有一套自绘键盘，两种输入体验并存很割裂。这里把「输入一个金额」抽成
 * 一处实现：顶栏「货币符号 + 算式」，下面就是同一块 [Keypad]，`+ - * / ( )` 都能用。
 *
 * @param allowNote 是否带备注输入框（退款用；备注仍走系统输入法）
 * @param onOk 回调拿到的是**求值后的分**（不是表达式）与备注
 */
object AmountPad {

    fun ask(
        act: Activity,
        c: Colors,
        currency: String,
        title: String,
        initialMinor: Long,
        body: String? = null,
        allowNote: Boolean = false,
        noteHint: String = "",
        onOk: (minor: Long, note: String) -> Unit
    ) {
        val ctx: Context = act
        act.hideKeyboardCompat()

        var expr = if (initialMinor > 0) Calc.format(initialMinor / 100.0) else ""
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        // 备注放最上面：它用系统输入法，键盘在下方不会被挡
        val note = EditText(ctx).apply {
            hint = noteHint.ifEmpty { L.t("note_hint") }
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Font.of(ctx, 400)
            setTextColor(c.onSurface)
            setHintTextColor(withAlpha(c.onSurfaceVariant, 0.6f))
            inputType = InputType.TYPE_CLASS_TEXT
            background = ctx.outlinedFieldBg(0x00000000, c.outline)
            setPadding(ctx.dp(14f), ctx.dp(10f), ctx.dp(14f), ctx.dp(10f))
            visibility = if (allowNote) ViewGroup.VISIBLE else ViewGroup.GONE
        }
        if (allowNote) {
            box.addView(note, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                bottomMargin = ctx.dp(10f)
            })
        }

        val keypad = Keypad(
            ctx, c, currency,
            { v -> moneyText(Math.round(v * 100), currency) },
            { key -> expr = applyKey(expr, key) },
            { }
        )
        keypad.refresh(expr)
        box.addView(
            keypad.view,
            LinearLayout.LayoutParams(MATCH, WRAP)
        )

        MdDialog(act, c)
            .title(title)
            .body(if (body != null) body else L.t("amount_pad_hint"))
            .content(box)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                val v = Calc.eval(expr)
                if (v == null || Math.abs(v) <= 0.0) {
                    toastOn(act, L.t("invalid_amount"))
                    return@positive
                }
                onOk(Math.round(Math.abs(v) * 100.0), note.text.toString().trim())
            }
            .show()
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

/** 弹层里的 toast：Activity 上拿不到 MainActivity 的私有方法，用最朴素的方式给个提示。 */
private fun toastOn(act: Activity, msg: String) {
    android.widget.Toast.makeText(act, msg, android.widget.Toast.LENGTH_SHORT).show()
}

private fun Activity.hideKeyboardCompat() {
    val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
    val f = currentFocus ?: return
    imm.hideSoftInputFromWindow(f.windowToken, 0)
}
