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

    /** 面板是否正在显示（返回键要先收面板，而不是直接退出页面）。 */
    fun isShowing(): Boolean = current != null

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

        // 容器：上半是遮罩（点击取消），下半是面板（像系统 IME 一样从底部撑起）。
        val overlay = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(MATCH, MATCH)
        }
        val scrim = View(ctx).apply {
            setBackgroundColor(0x66000000)
            isClickable = true
            setOnClickListener { dismiss() }
        }
        overlay.addView(scrim, LinearLayout.LayoutParams(MATCH, 0, 1f))

        // M3 modal bottom sheet：surfaceContainerLow + 28dp 顶部圆角 + 拖拽条 + titleLarge 标题。
        // 之前是一个直角面板、标题只有 14sp、取消/保存挤在标题右侧，所以看着不像 M3。
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBgCorners(
                c.surfaceContainerLow, floatArrayOf(28f, 28f, 0f, 0f)
            )
        }
        overlay.addView(panel, LinearLayout.LayoutParams(MATCH, WRAP))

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

        // 标题：titleLarge（22sp），左右 24dp
        panel.addView(
            ctx.txt(title, TypeRole.TitleLarge.size, c.onSurface),
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                leftMargin = ctx.dp(Space.xl)
                rightMargin = ctx.dp(Space.xl)
                topMargin = ctx.dp(Space.l)
            }
        )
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

        // 备注：M3 outlined text field —— 56dp 高、4dp 圆角、1dp 描边、16dp 水平内边距
        val note = EditText(ctx).apply {
            setHint(noteHint.ifEmpty { L.t("note_hint") })
            setTextSize(
                android.util.TypedValue.COMPLEX_UNIT_SP, TypeRole.BodyLarge.size
            )
            typeface = Font.of(ctx, 400)
            setTextColor(c.onSurface)
            setHintTextColor(withAlpha(c.onSurfaceVariant, 0.7f))
            inputType = InputType.TYPE_CLASS_TEXT
            minHeight = ctx.dp(Size.textField)
            background = ctx.outlinedFieldBg(0x00000000, c.outline)
            setPadding(ctx.dp(Space.l), 0, ctx.dp(Space.l), 0)
            visibility = if (allowNote) View.VISIBLE else View.GONE
        }
        if (allowNote) {
            panel.addView(note, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                leftMargin = ctx.dp(Space.xl)
                rightMargin = ctx.dp(Space.xl)
                topMargin = ctx.dp(Space.l)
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

        // 动作区：M3 右对齐 —— 取消是 text button，保存是 filled button，都 40dp 高
        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(
                ctx.dp(Space.xl), ctx.dp(Space.s), ctx.dp(Space.xl), ctx.dp(Space.s)
            )
        }
        actions.addView(
            with(Components) {
                ctx.m3Button(L.t("cancel"), Components.ButtonStyle.TEXT, c) { dismiss() }
            }
        )
        actions.addView(
            with(Components) {
                ctx.m3Button(L.t("save"), Components.ButtonStyle.FILLED, c) { confirm() }
            },
            LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = ctx.dp(Space.s) }
        )
        panel.addView(actions, LinearLayout.LayoutParams(MATCH, WRAP))

        // 按键后必须 refresh：面板里的算式显示不会自己更新（记账页那边是 refreshAmount 做的）
        var keypad: Keypad? = null
        keypad = Keypad(
            ctx, c, currency,
            { v -> moneyText(Math.round(v * 100), currency) },
            { key ->
                expr = applyKey(expr, key)
                keypad?.refresh(expr)
            },
            { }
        )
        keypad.refresh(expr)
        keypad.view.setPadding(ctx.dp(Space.s), ctx.dp(Space.xs), ctx.dp(Space.s), ctx.dp(Space.l))
        panel.addView(keypad.view, LinearLayout.LayoutParams(MATCH, WRAP))
        note.setOnFocusChangeListener { _, has ->
            keypad.view.visibility = if (has) View.GONE else View.VISIBLE
        }
        // 挂在最上层的窗口里：全屏对话框有自己的全屏窗口，挂到 Activity 的 content
        // 会被它盖住（面板点不到，等于不能用）。
        val host = MdDialog.hostFor(act) ?: act.findViewById<ViewGroup>(android.R.id.content)
        host.addView(overlay)
        current = overlay

        // 从底部滑上来（面板高度未知时用 240dp 兜底）
        panel.post {
            val h = if (panel.height > 0) panel.height else act.dp(300f)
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
        val panel = (v as? ViewGroup)?.getChildAt(1)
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
