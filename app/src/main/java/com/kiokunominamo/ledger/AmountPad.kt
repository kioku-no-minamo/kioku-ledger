package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.app.Activity
import android.content.Context
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout

/**
 * 金额输入条：**像系统 IME 一样从底部撑起半屏**（不是悬浮小窗）。
 *
 * 记账页的金额键盘就是这么用的，这里把它抽成公共实现，折扣 / 退款 / 预算 / 转账 /
 * 期初余额都走同一条输入体验：顶栏「标题 + 提示」、primaryContainer 大金额读数
 * （算式在右上、结果自动缩字）、全圆备注字段、取消 / 保存按钮，下面是同一块 [Keypad]。
 *
 * 直接挂在 Activity 的 content 根布局上，所以从任何页面（含 AccountsPage / RecurringPage）
 * 调用都行；收起时把自己从父容器移除。
 */
object AmountPad {

    /** 面板是否正在显示（返回键要先收面板，而不是直接退出页面）。 */
    fun isShowing(): Boolean = BottomSheet.isShowing()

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
        /** 允许负值（期初余额这类有符号输入用）。 */
        allowNegative: Boolean = false,
        onOk: (minor: Long, note: String) -> Unit
    ) {
        dismiss()
        val ctx: Context = act
        act.hideSystemKeyboard()

        var expr = if (initialMinor > 0) Calc.format(initialMinor / 100.0) else ""
        val fmt: (Double) -> String = { v -> moneyText(Math.round(v * 100), currency) }

        // M3 modal bottom sheet：surfaceContainerLow + 28dp 顶部圆角（Shape.XL）+ 拖拽条。
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBgCorners(
                c.surfaceContainerLow, floatArrayOf(Shape.XL, Shape.XL, 0f, 0f)
            )
        }

        // 拖拽条：32 × 4，居中
        panel.addView(
            View(ctx).apply {
                background = ctx.roundBg(withAlpha(c.onSurfaceVariant, 0.4f), Shape.FULL)
            },
            LinearLayout.LayoutParams(ctx.dp(Size.sheetHandleW), ctx.dp(Size.sheetHandleH)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = ctx.dp(Space.m)
            }
        )

        // 标题行：TitleLarge 500 + 48dp 关闭图标按钮（contentDescription = a11y_close）
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ctx.dp(Space.l), ctx.dp(Space.xs), ctx.dp(Space.xs), 0)
        }
        header.addView(
            ctx.txt(title, TypeRole.TitleLarge.size, c.onSurface, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = ctx.dp(Space.s) }
        )
        val close = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(c.onSurfaceVariant)
            val p = ctx.dp(Space.m)
            setPadding(p, p, p, p)
            background = ctx.rippleBg(0x00000000, Shape.FULL, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            contentDescription = L.t("a11y_close")
            setOnClickListener { dismiss() }
            with(Components) { pressScale() }
        }
        header.addView(close, LinearLayout.LayoutParams(ctx.dp(Size.touchMin), ctx.dp(Size.touchMin)))
        panel.addView(header, LinearLayout.LayoutParams(MATCH, WRAP))
        if (!hint.isNullOrEmpty()) {
            panel.addView(
                ctx.txt(hint, TypeRole.BodyMedium.size, c.onSurfaceVariant),
                LinearLayout.LayoutParams(MATCH, WRAP).apply {
                    leftMargin = ctx.dp(Space.xl)
                    rightMargin = ctx.dp(Space.xl)
                    topMargin = ctx.dp(Space.xs)
                }
            )
        }

        // 金额读数：primaryContainer + 非对称 28/28/16/28 圆角；在 modal sheet 里是唯一 hero。
        val display = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBgCorners(
                c.primaryContainer,
                floatArrayOf(Shape.XL, Shape.XL, Shape.L, Shape.XL)
            )
            clipToOutline = true
            setPadding(ctx.dp(Space.l), ctx.dp(Space.m), ctx.dp(Space.l), ctx.dp(Space.m))
        }
        val displayTop = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        displayTop.addView(
            ctx.txt(L.t("amount"), TypeRole.LabelLarge.size, c.onPrimaryContainer, heavy = true),
            LinearLayout.LayoutParams(WRAP, WRAP)
        )
        val exprView = ctx.txt(
            "", TypeRole.BodyMedium.size, withAlpha(c.onPrimaryContainer, 0.78f), medium = true
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.START
        }
        displayTop.addView(
            exprView,
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = ctx.dp(Space.m) }
        )
        display.addView(displayTop, LinearLayout.LayoutParams(MATCH, WRAP))
        val amountView = ctx.txt(
            "", TypeRole.DisplayMedium.size, c.onPrimaryContainer, heavy = true
        ).apply {
            gravity = Gravity.START
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setAutoSizeTextTypeUniformWithPresetSizes(
                (22..TypeRole.DisplayMedium.size.toInt()).toList().toIntArray(),
                TypedValue.COMPLEX_UNIT_SP
            )
        }
        display.addView(
            amountView,
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.xs) }
        )
        panel.addView(display, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            leftMargin = ctx.dp(Space.xl)
            rightMargin = ctx.dp(Space.xl)
            topMargin = ctx.dp(Space.l)
        })

        // 备注：M3E full-round / Shape.XL（28dp）字段，聚焦时描边走 effects spring。
        val noteBg = ctx.roundBg(c.surfaceContainerHigh, Shape.XL, c.outlineVariant)
        val note = EditText(ctx).apply {
            setHint(noteHint.ifEmpty { L.t("note_hint") })
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeRole.BodyLarge.size)
            typeface = Font.of(ctx, 400)
            setTextColor(c.onSurface)
            setHintTextColor(withAlpha(c.onSurfaceVariant, 0.7f))
            inputType = InputType.TYPE_CLASS_TEXT
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            minHeight = ctx.dp(Size.textField)
            background = noteBg
            includeFontPadding = false
            setPadding(ctx.dp(Space.l), 0, ctx.dp(Space.l), 0)
            visibility = if (allowNote) View.VISIBLE else View.GONE
        }
        if (allowNote) {
            panel.addView(note, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                leftMargin = ctx.dp(Space.xl)
                rightMargin = ctx.dp(Space.xl)
                topMargin = ctx.dp(Space.m)
            })
        }

        // 保存动作抽出来给按钮用
        fun confirm() {
            val v = Calc.eval(expr)
            if (v == null || (Math.abs(v) <= 0.0 && !allowZero)) {
                android.widget.Toast.makeText(
                    ctx, L.t("invalid_amount"), android.widget.Toast.LENGTH_SHORT
                ).show()
            } else {
                val minor = Math.round((if (allowNegative) v else Math.abs(v)) * 100.0)
                val text = note.text.toString().trim()
                dismiss()
                onOk(minor, text)
            }
        }

        // 动作区：M3 右对齐 —— 取消是 text button，保存是带勾的 filled button，48dp 触摸高度。
        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(
                ctx.dp(Space.xl), ctx.dp(Space.xs), ctx.dp(Space.xl), ctx.dp(Space.xs)
            )
        }
        val cancelBtn = with(Components) {
            ctx.m3Button(L.t("cancel"), Components.ButtonStyle.TEXT, c) { dismiss() }
        }
        val saveBtn = with(Components) {
            ctx.m3Button(
                L.t("save"), Components.ButtonStyle.FILLED, c, iconRes = R.drawable.ic_check
            ) { confirm() }
        }
        actions.addView(cancelBtn, LinearLayout.LayoutParams(WRAP, ctx.dp(Size.touchMin)))
        actions.addView(
            saveBtn,
            LinearLayout.LayoutParams(WRAP, ctx.dp(Size.touchMin)).apply { leftMargin = ctx.dp(Space.s) }
        )
        panel.addView(actions, LinearLayout.LayoutParams(MATCH, WRAP))

        // 刷新金额读数（键盘按键后调用；算式与结果一起更新，空 / 非法表达式显示占位 0.00）
        fun render() {
            exprView.text = if (expr.isEmpty()) "" else Keypad.display(expr)
            val v = Calc.eval(expr)
            val positive = v != null && Math.abs(v) > 0.0
            amountView.text = if (positive) fmt(Math.abs(v!!)) else fmt(0.0)
            amountView.setTextColor(
                if (positive) c.onPrimaryContainer else withAlpha(c.onPrimaryContainer, 0.45f)
            )
        }

        // 按键后必须 refresh / render：面板里的算式与读数不会自己更新（记账页那边是 refreshAmount 做的）
        var keypad: Keypad? = null
        val kp = Keypad(
            ctx, c, currency,
            { v -> fmt(v) },
            { key ->
                expr = applyKey(expr, key, allowNegative)
                render()
                keypad?.refresh(expr)
            },
            showHead = false,
            onCurrency = { }
        )
        keypad = kp
        kp.refresh(expr)
        render()
        kp.view.setPadding(ctx.dp(Space.s), ctx.dp(Space.xs), ctx.dp(Space.s), ctx.dp(Space.l))
        panel.addView(kp.view, LinearLayout.LayoutParams(MATCH, WRAP))

        // 备注聚焦：让出内置键盘（系统 IME 接手），描边 outlineVariant → primary（1 → 2dp）
        var noteFocus = 0f
        note.setOnFocusChangeListener { _, has ->
            keypad?.view?.visibility = if (has) View.GONE else View.VISIBLE
            val to = if (has) 1f else 0f
            if (!Motion.enabled(ctx)) {
                noteFocus = to
                noteBg.setStroke(
                    ctx.dp(Size.hairline * (1f + to)).coerceAtLeast(1),
                    mix(c.outlineVariant, c.primary, to)
                )
                note.invalidate()
            } else {
                val from = noteFocus
                MotionSpec.runSprings(ctx, effects = M3ESpring.expressiveFastEffects) { _, ef ->
                    noteFocus = from + (to - from) * ef
                    noteBg.setStroke(
                        ctx.dp(Size.hairline * (1f + noteFocus)).coerceAtLeast(1),
                        mix(c.outlineVariant, c.primary, noteFocus)
                    )
                    note.invalidate()
                }
            }
        }

        // 叠层、滑入、下拉关闭统一交给 BottomSheet（含全屏对话框的挂载点）
        BottomSheet.show(act, c, panel)
    }

    /** 收起并移除（幂等）。 */
    fun dismiss() = BottomSheet.dismiss()

    /** 与记账页一致的按键规则（连续运算符替换、括号按上下文、小数点去重）。 */
    internal fun applyKey(current: String, key: String, allowNegative: Boolean = false): String {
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
            Keypad.EQUALS -> Calc.eval(current)?.let {
                // 普通金额面板只收正数；期初余额允许负数（信用卡溢缴款），按等号不能把负号抹掉。
                Calc.format(if (allowNegative) it else Math.abs(it))
            } ?: current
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
