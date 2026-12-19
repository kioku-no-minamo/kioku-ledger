package com.kiokunominamo.ledger

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.YearMonth
import kotlin.math.abs

/**
 * 记账表单（3.50 起是独立的页面类）：金额键盘、分类 / 账户 / 维度 / 折扣 / 退款 / 标签 / 日期 / 时刻 / 汇率 / 保存。
 *
 * 草稿字段（amountText / draftXxx …）仍由 MainActivity 持有——openEditor 填草稿、旋转重建、物理键盘输入都要用；
 * 方法体用 act.run 借用宿主成员，与搬之前的扩展函数一致。
 */
internal class EditorPage(private val act: MainActivity) {
    /** 编辑页当前那次构建的滚动容器（换账户 / 改类型会重建，这里跟着换）。 */
    private var editorScroll: ScrollView? = null

    /**
     * 系统输入法弹出、宿主把底部让给 IME 之后调用：把滚动区滚到底，
     * 让「Optional note」和它下面的 Save 一起露出来（不然 Save 还藏在屏幕外）。
     */
    fun scrollToBottom() {
        val sv = editorScroll ?: return
        sv.post { sv.fullScroll(View.FOCUS_DOWN) }
    }

    fun numText(v: Double): String {
        act.run {
        val i = v.toLong()
        return if (v == i.toDouble()) i.toString() else v.toString()
        }
    }

    fun editorPage(): View {
        act.run {
        // 换账户会重建页面但不走 openEditor：这里按当前币种补一次「上次用过的汇率」
        if (draftRateMicro <= 0L && draftIsForeign()) {
            draftRateMicro = store.rateOf(draftCurrency()) ?: 0L
        }
        val (sv, col) = pageScroll()
        editorScroll = sv

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = ImageView(this).apply {
            setImageResource(R.drawable.ic_back)
            setColorFilter(c.onSurface)
            // M3 icon button：24dp 图标 + 40dp 容器（padding = (40-24)/2）
            val p = dp((Size.iconButton - Size.icon) / 2f)
            setPadding(p, p, p, p)
            background = rippleBg(c.surfaceContainer, Shape.FULL, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { panes.closeEditor() }
            with(Components) { pressScale() }
        }
        head.addView(back, LinearLayout.LayoutParams(dp(Size.iconButton), dp(Size.iconButton)))
        head.addView(
            // M3 top app bar 标题 = titleLarge(22sp)
            txt(
                if (editId >= 0) L.t("edit_entry") else L.t("new_entry"),
                TypeRole.TitleLarge.size,
                c.onSurface
            ).apply { setPadding(dp(Space.m), 0, 0, 0) }
        )
        col.addView(head)

        // 金额区：只显示结果（算式在底部键盘的顶栏里）。点它可把键盘调出来
        val amountCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.l), dp(Space.m), dp(Space.l), dp(Space.m))
        }
        amountCard.addView(txt(L.t("amount"), TypeRole.BodySmall.size, c.onSurfaceVariant))
        // 实付靠左，右侧跟一行小字「Orig price: ¥原价」（原价 = 实付 + 折扣）
        val amountLine = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(0, dp(Space.xs), 0, 0)
        }
        val amountValue = txt("", TypeRole.HeadlineLarge.size, c.onSurface, true).apply {
            gravity = Gravity.START
            maxLines = 1
        }
        amountValueView = amountValue
        amountLine.addView(amountValue, LinearLayout.LayoutParams(WRAP, WRAP))
        val origPrice = txt("", TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
            setPadding(dp(Space.s), 0, 0, dp(Space.xs))
            visibility = View.GONE
        }
        origPriceView = origPrice
        amountLine.addView(origPrice, LinearLayout.LayoutParams(WRAP, WRAP))
        amountCard.addView(amountLine, LinearLayout.LayoutParams(MATCH, WRAP))
        // 外币凭证：金额区下面补一行折成本位币的参考值（列表里不显示 ≈，只在这看）
        val baseHint = txt("", TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
            setPadding(0, dp(Space.xs), 0, 0)
            visibility = View.GONE
        }
        baseHintView = baseHint
        amountCard.addView(baseHint, LinearLayout.LayoutParams(MATCH, WRAP))
        col.addView(amountCard, lpw(top = 14f))

        // 汇率行：只在账户币种 != 本位币时出现。手工填、记住上次
        if (draftIsForeign()) {
            col.addView(
                dimensionRow(L.t("rate_label"), rateText()) { askRate() },
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
            )
        }

        // 折扣：只记录、不参与分录；金额栏用它显示原价
        val discountCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.m), dp(Space.xs), dp(Space.m), dp(Space.xs))
        }
        val dLabel = txt("", TypeRole.BodyMedium.size, c.onSurface)
        discountLabel = dLabel
        discountCard.addView(pickRow(L.t("discount"), dLabel) { askDiscount() })
        if (!draftTransfer) col.addView(discountCard, lpw(top = 12f))

        // 退款：单独一张凭证，关联回这条记录（只有编辑已有记录时才有）
        if (editId >= 0) {
            val refundCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundBg(c.surfaceContainer, Shape.M)
                setPadding(dp(Space.m), dp(Space.xs), dp(Space.m), dp(Space.xs))
            }
            val rLabel = txt("", TypeRole.BodyMedium.size, c.onSurface)
            val refunded = store.refundedOf(editId)
            rLabel.text = if (refunded > 0) String.format(L.t("refunded"), money(refunded / 100.0)) else L.t("none")
            rLabel.setTextColor(if (refunded > 0) c.primary else c.onSurfaceVariant)
            refundCard.addView(
                pickRow(L.t("refund"), rLabel) {
                    if (refunded > 0) {
                        MdDialog(this, c)
                            .title(L.t("refund"))
                            .items(listOf(L.t("refund_add"), L.t("refund_delete")), -1) { i ->
                                if (i == 0) {
                                    askRefund()
                                } else {
                                    val n = store.deleteRefundsOf(editId)
                                    toast(String.format(L.t("refund_deleted"), n))
                                    showPage(3, PageAnim.NONE)
                                }
                            }
                            .negative(L.t("cancel"))
                            .show()
                    } else {
                        askRefund()
                    }
                }
            )
            col.addView(refundCard, lpw(top = 12f))
        }
        dLabel.text = if (draftDiscount > 0) {
            money(draftDiscount / 100.0) + if (draftDiscountNote.isNotEmpty()) " · " + draftDiscountNote else ""
        } else L.t("none")
        dLabel.setTextColor(if (draftDiscount > 0) c.onSurface else c.onSurfaceVariant)

        // 类型
        col.addView(segControl(), lpw(top = Space.m, height = dp(Size.button)))

        // 分类
        val catCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.m), dp(Space.m), dp(Space.m), dp(Space.s))
        }
        catCard.addView(txt(L.t("category"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply { setPadding(dp(Space.s), 0, 0, 0) })
        catGrid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(Space.s), 0, 0) }
        catCard.addView(catGrid, LinearLayout.LayoutParams(MATCH, WRAP))
        refreshCats()
        if (!draftTransfer) col.addView(catCard, lpw(top = 12f))

        // 账户（复式的贷方落点）：支出从哪个账户扣、收入进哪个账户
        val payCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.m), dp(Space.m), dp(Space.m), dp(Space.s))
        }
        payCard.addView(
            txt(if (draftTransfer) L.t("transfer_from_short") else L.t("account"), TypeRole.BodySmall.size, c.onSurfaceVariant)
                .apply { setPadding(dp(Space.s), 0, 0, 0) }
        )
        payCard.addView(accountRow(), lpw(top = 8f))
        if (draftTransfer) {
            payCard.addView(
                View(this).apply { setBackgroundColor(withAlpha(c.outlineVariant, 0.5f)) },
                LinearLayout.LayoutParams(MATCH, dp(Size.hairline)).apply { topMargin = dp(Space.s) }
            )
            payCard.addView(
                txt(L.t("transfer_to_short"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                    setPadding(dp(Space.s), dp(Space.s), 0, 0)
                }
            )
            payCard.addView(toAccountRow(), lpw(top = 8f))
        }
        col.addView(payCard, lpw(top = 12f))

        // 提现手续费：只在「微信/支付宝 → 银行卡」时出现；不填就按 0.1%（微信最低 ¥0.01、支付宝最低 ¥0.10）
        if (draftTransfer) {
            val fromAcc = store.accountMap()[draftAccountId]
            val toAcc = store.accountMap()[draftToAccountId]
            val hasFee = fromAcc != null && toAcc != null &&
                Ledger.withdrawalFee(fromAcc, toAcc, feeBase()) > 0L
            if (hasFee) {
                val feeCard = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = roundBg(c.surfaceContainer, Shape.M)
                    setPadding(dp(Space.m), dp(Space.xs), dp(Space.m), dp(Space.xs))
                }
                val fl = txt("", TypeRole.BodyMedium.size, c.onSurface)
                feeLabel = fl
                feeCard.addView(pickRow(L.t("fee"), fl) { askFee() })
                col.addView(feeCard, lpw(top = 12f))
                refreshFeeLabel()
            } else {
                feeLabel = null
            }
        }

        // 维度（项目 / 商户）：可空，不影响凭证平衡；只在科目那条腿上
        val dimCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.m), dp(Space.xs), dp(Space.m), dp(Space.xs))
        }
        // 项目/商户挂在**科目腿**上；转账没有科目，选了也会被丢掉，所以转账模式下不显示
        if (!draftTransfer) {
            dimCard.addView(dimensionRow(L.t("project"), dimensionName(true)) { askDimension(true) })
            dimCard.addView(
                View(this).apply { setBackgroundColor(withAlpha(c.outlineVariant, 0.5f)) },
                LinearLayout.LayoutParams(MATCH, dp(Size.hairline))
            )
            dimCard.addView(dimensionRow(L.t("merchant"), dimensionName(false)) { askDimension(false) })
            dimCard.addView(
                View(this).apply { setBackgroundColor(withAlpha(c.outlineVariant, 0.5f)) },
                LinearLayout.LayoutParams(MATCH, dp(Size.hairline))
            )
        }
        dimCard.addView(dimensionRow(L.t("tags"), tagDraftLabel()) { askTags() })
        col.addView(dimCard, lpw(top = 12f))

        // 日期 + 备注
        val metaCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.l), dp(Space.s), dp(Space.l), dp(Space.m))
        }
        val dateRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Space.xs), dp(Space.m), dp(Space.xs), dp(Space.m))
            isClickable = true
            setOnClickListener { pickDate() }
        }
        dateRow.addView(txt(L.t("date"), TypeRole.BodyMedium.size, c.onSurfaceVariant), LinearLayout.LayoutParams(0, WRAP, 1f))
        dateValue = txt(L.dayLabel(draftDate), TypeRole.BodyMedium.size, c.onSurface)
        dateRow.addView(dateValue)
        metaCard.addView(dateRow)
        metaCard.addView(View(this).apply { setBackgroundColor(withAlpha(c.outlineVariant, 0.5f)) },
            LinearLayout.LayoutParams(MATCH, dp(Size.hairline)))

        // 时刻：可选。没设时显示「不记时刻」，点进去默认落在当前时间（不是零点）
        val timeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Space.xs), dp(Space.m), dp(Space.xs), dp(Space.m))
            background = rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { pickTime() }
        }
        timeRow.addView(txt(L.t("time"), TypeRole.BodyMedium.size, c.onSurfaceVariant), LinearLayout.LayoutParams(0, WRAP, 1f))
        timeValue = txt(timeLabel(), TypeRole.BodyMedium.size, if (draftTime.isEmpty()) c.onSurfaceVariant else c.onSurface)
        timeRow.addView(timeValue)
        timeRow.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.ic_chevron_right)
                setColorFilter(c.onSurfaceVariant)
            },
            LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Space.l)).apply { leftMargin = dp(Space.s) }
        )
        metaCard.addView(timeRow)
        metaCard.addView(View(this).apply { setBackgroundColor(withAlpha(c.outlineVariant, 0.5f)) },
            LinearLayout.LayoutParams(MATCH, dp(Size.hairline)))

        val note = EditText(this).apply {
            setText(draftNote)
            hint = L.t("note_hint")
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Font.of(context, 400)
            setTextColor(c.onSurface)
            setHintTextColor(withAlpha(c.onSurfaceVariant, 0.6f))
            background = null
            includeFontPadding = false
            maxLines = 12
            minLines = 1
            isVerticalScrollBarEnabled = true
            setPadding(dp(Space.xs), dp(Space.m), dp(Space.xs), dp(Space.m))
            // 备注要打中文，还是走系统输入法；此时把内置键盘让开，免得两套键盘叠在一起
            setOnFocusChangeListener { _, hasFocus -> setKeypadShown(!hasFocus) }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, count: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    draftNote = s?.toString() ?: ""
                }
            })
        }
        metaCard.addView(note, LinearLayout.LayoutParams(MATCH, WRAP))
        col.addView(metaCard, lpw(top = 12f))

        // 点金额区把键盘调出来（按过 = 之后键盘是收起的；备注用系统输入法后也能靠这个手势回来）
        amountCard.isClickable = true
        amountCard.setOnClickListener {
            note.clearFocus()
            hideKeyboard()
            setKeypadShown(true)
        }

        // 保存
        col.addView(saveButton(), LinearLayout.LayoutParams(MATCH, dp(Size.button)).apply { topMargin = dp(Space.xl) })

        if (editId >= 0) {
            col.addView(
                txt(L.t("delete"), TypeRole.BodyMedium.size, c.error, true).apply {
                    gravity = Gravity.CENTER
                    isClickable = true
                    setPadding(0, dp(Space.l), 0, dp(Space.s))
                    setOnClickListener { dialogs.confirmDeleteById(editId) }
                }
            )
        }

        // 备注用系统输入法时内置键盘让位；点键盘顶栏可把键盘要回来
        val pad = Keypad(this, c, Currencies.symbol(draftCurrency()), { v -> edMoney(v) }, { key -> onKeypad(key) }) {
            explainDraftCurrency()
        }.apply {
            // 手势导航下 systemWindowInsetBottom 常报 0，所以再补一段固定留白，别让最后一排压在手势条上
            view.setPadding(dp(Space.s), dp(Space.xs), dp(Space.s), dp(Space.l) + navInset)
            view.isClickable = true
            view.setOnClickListener {
                note.clearFocus()
                hideKeyboard()
                setKeypadShown(true)
            }
        }
        keypad = pad
        keypadView = pad.view

        // 内置键盘固定在底部：滚动区留在上面，记账时不用来回切输入法。
        // 宽屏上键盘跟表单同宽居中（垂直 LinearLayout 里 child gravity 管横向位置），
        // 直接挂在 root 上而不是再包一层，收起动画改的是它自己的 height，不受影响。
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(sv, LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(
            pad.view,
            LinearLayout.LayoutParams(panes.editorWidthPx(), WRAP).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
        )
        // 记下完全展开时的高度：收起动画按 0 ↔ 这个高度 插值
        pad.view.post { if (keypadFullHeight == 0) keypadFullHeight = pad.view.height }
        refreshAmount()
        // 平板上面板由 showEditorPane() 包一层卡片；这里始终返回表单本体
        return root
        }
    }

    /**
     * 键盘按键：数字/运算符追加，C 清空，⌫ 退格，= 把表达式折成结果并收起键盘
     * （收起来之后点金额区可以再调出来）。
     */
    fun onKeypad(key: String) {
        act.run {
        when (key) {
            Keypad.CLEAR -> amountText = ""
            Keypad.BACKSPACE -> if (amountText.isNotEmpty()) {
                amountText = amountText.dropLast(1)
            }
            Keypad.EQUALS -> {
                val v = Calc.eval(amountText)
                if (v != null) {
                    amountText = Calc.format(Math.abs(v))
                    setKeypadShown(false)
                }
            }
            else -> amountText = appendKey(amountText, key)
        }
        syncTypeFromSign()
        refreshAmount()
        }
    }

    /**
     * 算式开头的符号决定收支：`+` = 收入、`-` = 支出、数字开头默认支出。
     * 换了类型就把分类重置成新类型的第一项（与点分段控件的行为一致）。
     */
    fun syncTypeFromSign() {
        act.run {
        val first = amountText.firstOrNull()
        val income = first == '+'
        if (income == draftIncome) return
        draftIncome = income
        val type = if (income) AccType.INCOME else AccType.EXPENSE
        draftCatId = CategoryOrder.defaultCategory(store.accounts(), type)
        refreshSeg()
        refreshCats()
        }
    }

    /**
     * 往表达式里接一个键，顺手挡掉明显不合法的组合：
     * 连续运算符（第二个替换第一个）、同一段里两个小数点、小数点开头、
     * 括号前后的隐式乘法（`2(` 与 `)3` 都不接，宁可少一个字符也不要算出怪值）。
     */
    fun appendKey(current: String, key: String): String {
        act.run {
        val last = current.lastOrNull()
        val lastIsOp = last != null && last in "+-*/"
        val lastIsOpen = last == '('
        val lastEndsValue = last != null && (last.isDigit() || last == ')')

        if (key.length == 1 && key in "+-*/") {
            return when {
                current.isEmpty() -> if (key == "-" || key == "+") key else current
                lastIsOp -> current.dropLast(1) + key
                last == '(' -> if (key == "-") current + key else current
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
            return when {
                current.isEmpty() -> "0."
                lastIsOp || lastIsOpen -> current + "0."
                segmentHasDot(current) -> current
                else -> current + key
            }
        }
        // 数字：右括号后面不接（没有隐式乘法）
        return if (last == ')') current else current + key
        }
    }

    /** 当前这一段（最后一个运算符或左括号之后）是否已经有小数点。 */
    fun segmentHasDot(current: String): Boolean {
        act.run {
        val idx = current.indexOfLast { it in "+-*/(" }
        val seg = if (idx >= 0) current.substring(idx + 1) else current
        return seg.contains('.')
        }
    }

    /**
     * 收起/展开内置键盘，带高度动画。
     *
     * 之前直接 `visibility = GONE`：整个页面会「跳」一下（滚动区瞬间变高）。
     * 这里按高度做 0 ↔ h 的插值，同时淡出/淡入，收起结束才真正 GONE。
     */
    fun setKeypadShown(show: Boolean) {
        act.run {
        val pad = keypadView ?: return
        val target = if (keypadFullHeight > 0) keypadFullHeight else pad.height
        if (target <= 0) {
            pad.visibility = if (show) View.VISIBLE else View.GONE
            return
        }
        val current = if (pad.visibility == View.VISIBLE && pad.height > 0) pad.height else 0
        if (show && current == target) return
        if (!show && current == 0) {
            pad.visibility = View.GONE
            return
        }
        pad.visibility = View.VISIBLE
        val dur = Motion.scaled(this, if (show) Motion.MEDIUM2 else Motion.SHORT4)
        val anim = android.animation.ValueAnimator.ofInt(current, if (show) target else 0)
        anim.duration = dur
        anim.interpolator = if (show) Motion.emphasizedDecelerate else Motion.emphasizedAccelerate
        anim.addUpdateListener { a ->
            val h = a.animatedValue as Int
            pad.layoutParams = pad.layoutParams.apply { height = h }
            // 高度在变的同时淡入/淡出：展开 0.25→1，收起 1→0.25
            pad.alpha = 0.25f + 0.75f * (h.toFloat() / target)
            pad.requestLayout()
        }
        anim.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                if (!show) {
                    pad.visibility = View.GONE
                    pad.layoutParams = pad.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
                    pad.alpha = 1f
                    pad.requestLayout()
                } else {
                    pad.alpha = 1f
                }
            }
        })
        anim.start()
        }
    }

    /** 刷新键盘顶栏的算式、金额区里的结果。 */
    fun refreshAmount() {
        act.run {
        keypad?.refresh(amountText)
        val view = amountValueView ?: return
        val v = Calc.eval(amountText)
        if (v != null && Math.abs(v) > 0) {
            view.text = edMoney(Math.abs(v))
            view.setTextColor(c.onSurface)
        } else {
            view.text = moneyText(0L, Currencies.symbol(draftCurrency()))
            view.setTextColor(withAlpha(c.onSurfaceVariant, 0.45f))
        }
        // 外币：折成本位币的参考值（汇率没填就提示去填）
        baseHintView?.let { hint ->
            val cur = draftCurrency()
            val typed = v != null && Math.abs(v) >= 0.005
            if (cur == store.baseCurrency) {
                hint.visibility = View.GONE
            } else if (draftRateMicro <= 0L) {
                // 没填汇率：常驻提示，否则用户不知道为什么会保存失败
                hint.visibility = View.VISIBLE
                hint.text = L.t("rate_unset_hint")
            } else if (!typed) {
                // 金额还是 0：别显示「≈ ¥0.00」，那是噪声
                hint.visibility = View.GONE
            } else {
                val base = Ledger.baseOf(Math.round(Math.abs(v!!) * 100), draftRateMicro)
                hint.visibility = View.VISIBLE
                hint.text = String.format(L.t("approx_base"), moneyText(base, store.currency))
            }
        }
        if (draftTransfer) refreshFeeLabel()
        // 原价 = 实付 + 折扣（折扣只是记录，不参与分录）
        val orig = origPriceView ?: return
        if (draftDiscount > 0) {
            val paid = if (v != null) Math.abs(v) else 0.0
            orig.text = String.format(L.t("orig_price"), money(paid + draftDiscount / 100.0))
            orig.visibility = View.VISIBLE
        } else {
            orig.visibility = View.GONE
        }
        }
    }

    fun segControl(): FrameLayout {
        act.run {
        // M3 segmented button，两处细节决定了它"像不像"：
        // 1) 选中段的填充必须和描边**贴齐**（不能内缩 1dp）。内缩会让外框的圆弧和
        //    填充的圆弧变成两道同心弧，中间夹一条白缝——之前就是这里看着怪。
        // 2) 描边要画在填充**之上**，所以填充贴到边也仍然有清晰的外框。
        // 段的分界靠"选中段外侧圆角、靠中线一侧直角"来实现，不额外画分隔线。
        val frame = FrameLayout(this)

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val e = txt(L.t("expense"), TypeRole.BodyMedium.size, c.onSurface, true).apply {
            gravity = Gravity.CENTER
            isClickable = true
            setOnClickListener {
                draftIncome = false
                draftTransfer = false
                draftCatId = CategoryOrder.defaultCategory(store.accounts(), AccType.EXPENSE)
                refreshSeg()
                refreshCats()
            }
        }
        val i = txt(L.t("income"), TypeRole.BodyMedium.size, c.onSurface, true).apply {
            gravity = Gravity.CENTER
            isClickable = true
            setOnClickListener {
                draftIncome = true
                draftTransfer = false
                draftCatId = CategoryOrder.defaultCategory(store.accounts(), AccType.INCOME)
                refreshSeg()
                refreshCats()
            }
        }
        val tr = txt(L.t("transfer"), TypeRole.BodyMedium.size, c.onSurface, true).apply {
            gravity = Gravity.CENTER
            isClickable = true
            setOnClickListener {
                draftTransfer = true
                draftIncome = false
                val accs = store.accounts().filter { it.leaf && !it.archived && it.isBalanceSide }
                if (accs.none { it.id == draftAccountId }) draftAccountId = accs.firstOrNull()?.id ?: 0L
                if (accs.none { it.id == draftToAccountId }) {
                    draftToAccountId = accs.firstOrNull { it.id != draftAccountId }?.id ?: 0L
                }
                showPage(3, PageAnim.NONE)
            }
        }
        segExpense = e
        segIncome = i
        segTransfer = tr
        row.addView(e, LinearLayout.LayoutParams(0, MATCH, 1f))
        row.addView(tr, LinearLayout.LayoutParams(0, MATCH, 1f))
        row.addView(i, LinearLayout.LayoutParams(0, MATCH, 1f))
        frame.addView(row, FrameLayout.LayoutParams(MATCH, MATCH))

        val stroke = View(this).apply {
            background = roundBg(0x00000000, 20f, c.outline)
            isClickable = false
        }
        frame.addView(stroke, FrameLayout.LayoutParams(MATCH, MATCH))

        refreshSeg()
        return frame
        }
    }

    fun refreshSeg() {
        act.run {
        // 圆角与容器同值(20dp)：填充的圆弧和描边的圆弧是同一条线，只差 1dp 描边宽度
        val left = floatArrayOf(20f, 0f, 0f, 20f)    // TL,TR,BR,BL：靠中线一侧直角
        val right = floatArrayOf(0f, 20f, 20f, 0f)
        val plain = floatArrayOf(0f, 0f, 0f, 0f)
        segExpense?.let {
            val on = !draftIncome && !draftTransfer
            it.background = if (on) roundBgCorners(c.secondaryContainer, left) else null
            it.setTextColor(if (on) c.onSecondaryContainer else c.onSurface)
        }
        segTransfer?.let {
            val on = draftTransfer
            it.background = if (on) roundBgCorners(c.secondaryContainer, plain) else null
            it.setTextColor(if (on) c.onSecondaryContainer else c.onSurface)
        }
        segIncome?.let {
            val on = draftIncome && !draftTransfer
            it.background = if (on) roundBgCorners(c.secondaryContainer, right) else null
            it.setTextColor(if (on) c.onSecondaryContainer else c.onSurface)
        }
        }
    }

    /** 账户 chip 行：资产 / 负债的叶子节点，横向可滚动。 */
    /** 转账的「转入账户」选择行：与转出行同款 chip，只改 draftToAccountId。 */
    fun toAccountRow(): HorizontalScrollView {
        act.run {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val accs = store.accounts().filter { it.leaf && !it.archived && it.isBalanceSide }
        if (accs.isNotEmpty() && accs.none { it.id == draftToAccountId }) {
            draftToAccountId = accs.firstOrNull { it.id != draftAccountId }?.id ?: accs.first().id
        }
        for (a in accs) {
            val on = a.id == draftToAccountId
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(Space.m), 0, dp(Space.m), 0)
                background = if (on) roundBg(c.primaryContainer, Shape.S)
                else roundBg(0x00000000, Shape.S, c.outlineVariant)
                isClickable = true
                setOnClickListener {
                    draftToAccountId = a.id
                    showPage(3, PageAnim.NONE)
                }
            }
            val tint = if (on) c.onPrimaryContainer else c.onSurfaceVariant
            chip.addView(txt(accountLabel(a), TypeRole.BodyMedium.size, tint, on), LinearLayout.LayoutParams(WRAP, WRAP))
            row.addView(chip, LinearLayout.LayoutParams(WRAP, dp(Size.chip)).apply {
                setMargins(dp(Space.xxs), dp(Space.xxs), dp(Space.xxs), dp(Space.xxs))
            })
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row, ViewGroup.LayoutParams(WRAP, WRAP))
        }
        }
    }

    fun accountRow(): HorizontalScrollView {
        act.run {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val accs = store.accounts().filter { it.leaf && !it.archived && it.isBalanceSide }
        if (accs.isNotEmpty() && accs.none { it.id == draftAccountId }) draftAccountId = accs.first().id
        for (a in accs) {
            val on = a.id == draftAccountId
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(Space.m), 0, dp(Space.m), 0)
                background = if (on) roundBg(c.primaryContainer, Shape.S)
                else roundBg(0x00000000, Shape.S, c.outlineVariant)
                isClickable = true
                setOnClickListener {
                    draftAccountId = a.id
                    showPage(3, PageAnim.NONE)
                }
            }
            val tint = if (on) c.onPrimaryContainer else c.onSurfaceVariant
            chip.addView(txt(accountLabel(a), TypeRole.BodyMedium.size, tint, on), LinearLayout.LayoutParams(WRAP, WRAP))
            row.addView(chip, LinearLayout.LayoutParams(WRAP, dp(Size.chip)).apply {
                setMargins(dp(Space.xxs), dp(Space.xxs), dp(Space.xxs), dp(Space.xxs))
            })
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row, ViewGroup.LayoutParams(WRAP, WRAP))
        }
        }
    }

    /** 维度行的当前显示值；维度被删或归档时也回落到「无」。 */
    fun dimensionName(isProject: Boolean): String {
        act.run {
        if (isProject) {
            val id = draftProjectId ?: return L.t("none")
            return store.projects().firstOrNull { it.id == id }?.name ?: L.t("none")
        }
        val id = draftMerchantId ?: return L.t("none")
        return store.merchants().firstOrNull { it.id == id }?.name ?: L.t("none")
        }
    }

    /** 一行「标签 + 当前值」，点击开对话框（折扣这类单值行用）。 */
    fun pickRow(label: String, valueView: TextView, onClick: () -> Unit): LinearLayout {
        act.run {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Space.xs), dp(Space.m), dp(Space.xs), dp(Space.m))
            background = rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { onClick() }
        }
        row.addView(txt(label, TypeRole.BodyMedium.size, c.onSurfaceVariant), LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(valueView)
        return row
        }
    }

    /** 折扣：只记录、不参与分录；填 0 清除。金额输入走内置键盘。 */
    fun askDiscount() {
        act.run {
        AmountPad.show(
            this, c, Currencies.symbol(draftCurrency()), L.t("discount"), draftDiscount,
            hint = L.t("discount_hint"), allowNote = true, noteHint = L.t("discount_note_hint")
        ) { minor, note ->
            draftDiscount = minor
            draftDiscountNote = note
            discountLabel?.text = if (minor > 0) money(minor / 100.0) else L.t("none")
            discountLabel?.setTextColor(if (minor > 0) c.onSurface else c.onSurfaceVariant)
            refreshAmount()
        }
        }
    }

    /** 转账金额（分），用于算手续费默认值。 */
    fun feeBase(amountMinor: Long? = null): Long = act.run {
        amountMinor ?: Calc.eval(amountText)?.let { Math.round(Math.abs(it) * 100.0) } ?: 0L
    }

    /** 这笔转账该收多少手续费：手填优先，否则按转出账户的默认费率。 */
    fun feeFor(amountMinor: Long): Long {
        act.run {
        if (draftFee > 0L) return draftFee
        val acc = store.accountMap()
        val from = acc[draftAccountId] ?: return 0L
        val to = acc[draftToAccountId] ?: return 0L
        return Ledger.withdrawalFee(from, to, amountMinor)
        }
    }

    fun refreshFeeLabel() {
        act.run {
        val l = feeLabel ?: return
        val fee = feeFor(feeBase())
        l.text = if (fee > 0L) money(fee / 100.0) else L.t("none")
        l.setTextColor(if (fee > 0L) c.onSurface else c.onSurfaceVariant)
        }
    }

    fun askFee() {
        act.run {
        AmountPad.show(
            this, c, Currencies.symbol(draftCurrency()), L.t("fee"), feeFor(feeBase()),
            hint = L.t("fee_hint"), allowZero = true
        ) { minor, _ ->
            draftFee = minor
            refreshFeeLabel()
        }
        }
    }

    /** 记录退款：生成一张独立凭证（原路冲回）并指回原凭证；可带备注。 */
    fun askRefund() {
        act.run {
        if (editId < 0) return
        AmountPad.show(
            this, c, store.currency, L.t("refund"), 0L,
            hint = L.t("refund_q"), allowNote = true, noteHint = L.t("refund_note_hint")
        ) { minor, note ->
            val original = store.db.entry(editId)
            if (minor > 0 && original != null) {
                val id = store.addRefund(original, minor, draftIncome, LocalDate.now().toString(), note)
                if (id > 0) {
                    toast(L.t("saved"))
                    editId = -1L
                    amountText = ""
                    draftNote = ""
                    draftDiscount = 0L
                    draftTagIds.clear()
                    month = YearMonth.now()
                    showPage(0, PageAnim.FADE_THROUGH)
                } else {
                    toast(L.t("invalid_amount"))
                }
            }
        }
        }
    }

    /** 维度行：左标签、右当前值 + chevron，点击开选择框。 */
    fun dimensionRow(label: String, value: String, onClick: () -> Unit): LinearLayout {
        act.run {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Space.xs), dp(Space.m), dp(Space.xs), dp(Space.m))
            background = rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { onClick() }
        }
        row.addView(txt(label, TypeRole.BodyMedium.size, c.onSurfaceVariant), LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(txt(value, TypeRole.BodyMedium.size, if (value == L.t("none")) c.onSurfaceVariant else c.onSurface))
        row.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.ic_chevron_right)
                setColorFilter(c.onSurfaceVariant)
            },
            LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Space.l)).apply { leftMargin = dp(Space.s) }
        )
        return row
        }
    }

    /** 选维度：无 / 已有项 / 新增。 */
    fun askDimension(isProject: Boolean) {
        act.run {
        val items = arrayListOf(L.t("none"))
        val ids = arrayListOf<Long?>(null)
        if (isProject) {
            for (p in store.projects()) { items.add(p.name); ids.add(p.id) }
        } else {
            for (m in store.merchants()) { items.add(m.name); ids.add(m.id) }
        }
        items.add(L.t("add"))
        ids.add(NEW_DIM)
        MdDialog(this, c)
            .title(if (isProject) L.t("project") else L.t("merchant"))
            .items(items, -1) { i ->
                val id = ids[i]
                if (id == NEW_DIM) {
                    askDimensionName(isProject)
                } else {
                    if (isProject) draftProjectId = id else draftMerchantId = id
                    showPage(3, PageAnim.NONE)
                }
            }
            .negative(L.t("cancel"))
            .show()
        }
    }

    /** 编辑器里标签行的显示值。 */
    fun tagDraftLabel(): String {
        act.run {
        if (draftTagIds.isEmpty()) return L.t("none")
        val byId = store.tags().associateBy { it.id }
        return draftTagIds.mapNotNull { byId[it]?.name }.joinToString(" ") { "#$it" }
        }
    }

    /**
     * 标签多选：每点一次立即改草稿并重开对话框（[MdDialog.items] 是单选语义），
     * 末尾挂「新建标签」。
     */
    fun askTags() {
        act.run {
        fun open() {
            val tags = store.tags()
            val labels = tags.map { (if (it.id in draftTagIds) "☑ " else "☐ ") + it.name }.toMutableList()
            labels.add("+ " + L.t("tag_new"))
            MdDialog(this, c)
                .title(L.t("tags"))
                .body(L.t("tags_hint"))
                .items(labels, -1) { i ->
                    if (i < tags.size) {
                        val id = tags[i].id
                        if (!draftTagIds.add(id)) draftTagIds.remove(id)
                        showPage(3, PageAnim.NONE)
                        open()
                    } else {
                        val input = dialogs.fieldInput("", numeric = false)
                        MdDialog(this, c)
                            .title(L.t("tag_new"))
                            .content(input)
                            .negative(L.t("cancel"))
                            .positive(L.t("save")) {
                                val t = store.tagOf(input.text.toString())
                                if (t != null) {
                                    draftTagIds.add(t.id)
                                    showPage(3, PageAnim.NONE)
                                }
                                open()
                            }
                            .show()
                    }
                }
                .negative(L.t("done"))
                .show()
        }
        open()
        }
    }

    fun askDimensionName(isProject: Boolean) {
        act.run {
        val input = dialogs.fieldInput("", numeric = false)
        MdDialog(this, c)
            .title(if (isProject) L.t("project") else L.t("merchant"))
            .content(input)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                val v = input.text.toString().trim()
                if (v.isNotEmpty()) {
                    val id = if (isProject) store.db.insertProject(v) else store.db.insertMerchant(v)
                    if (id > 0L) {
                        if (isProject) draftProjectId = id else draftMerchantId = id
                        showPage(3, PageAnim.NONE)
                    }
                }
            }
            .show()
        input.post { input.requestFocus() }
        }
    }

    /** 科目 chip 行：数据来自 accounts（EXPENSE / INCOME 的叶子节点）。 */
    fun refreshCats() {
        act.run {
        val grid = catGrid ?: return
        grid.removeAllViews()
        val type = if (draftIncome) AccType.INCOME else AccType.EXPENSE
        // 可见科目按自定义顺序；若正在编辑的旧凭证挂在已隐藏的科目上，把它保留在末尾，
        // 避免 refreshCats 把 draftCatId 悄悄改成第一项（保存时就会记错分类）。
        val cats = CategoryOrder.pickerChoices(store.accounts(), type, draftCatId)
        if (cats.isNotEmpty() && cats.none { it.id == draftCatId }) draftCatId = cats.first().id
        for (chunk in cats.chunked(3)) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (a in chunk) {
                row.addView(
                    catChip(a),
                    LinearLayout.LayoutParams(0, dp(Size.chip), 1f).apply {
                        setMargins(dp(Space.xxs), dp(Space.xxs), dp(Space.xxs), dp(Space.xxs))
                    }
                )
            }
            for (k in chunk.size until 3) {
                row.addView(View(this), LinearLayout.LayoutParams(0, dp(Size.hairline), 1f))
            }
            grid.addView(row)
        }
        }
    }

    fun catChip(a: Account): LinearLayout {
        act.run {
        val act = this
        // M3 filter chip：32dp 高、8dp 圆角、1dp outline，选中改用 secondaryContainer
        // 且去掉描边；标签是 LabelLarge(14/500)，图标 18dp。
        val on = a.id == draftCatId
        val key = a.legacyKey ?: "other"
        val v = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(Space.s), 0, dp(Space.m), 0)
            background = if (on) roundBg(c.secondaryContainer, Shape.S)
            else roundBg(0x00000000, Shape.S, c.outlineVariant)
            isClickable = true
            setOnClickListener {
                draftCatId = a.id
                refreshCats()
            }
            if (on && Motion.enabled(act)) {
                scaleX = 0.94f
                scaleY = 0.94f
                animate().scaleX(1f).scaleY(1f)
                    .setDuration(Motion.scaled(act, Motion.SHORT3))
                    .setInterpolator(Motion.standardDecelerate).start()
            }
        }
        val tint = if (on) c.onSecondaryContainer else c.onSurfaceVariant
        val ic = ImageView(this).apply {
            setImageResource(categoryIconRes(key))
            setColorFilter(tint)
        }
        v.addView(ic, LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall)))
        v.addView(
            txt(accountLabel(a), TypeRole.BodyMedium.size, tint, on).apply {
                setPadding(dp(Space.s), 0, 0, 0)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        return v
        }
    }

    fun pickDate() {
        act.run {
        var chosen = draftDate
        val picker = MiniDatePicker(this, c, draftDate) { d -> chosen = d }
        MdDialog(this, c)
            .title(L.t("date"))
            .content(picker)
            .negative(L.t("cancel"))
            .positive(L.t("ok")) {
                draftDate = chosen
                dateValue?.text = L.dayLabel(draftDate)
            }
            .show()
        }
    }

    /** 表单上显示的当前时刻值；空 = 不记时刻（用弱化色，跟「无」「未选」一个口径）。 */
    fun timeLabel(): String = act.run { if (draftTime.isEmpty()) L.t("time_none") else draftTime }

    /**
     * 选时刻。对话框里给两列滚轮 + 「不记时刻」：时刻是可选的，
     * 清除必须一步做到，不能逼用户退出去再重新进来。
     */
    fun pickTime() {
        act.run {
        var chosen = draftTime
        val picker = MiniTimePicker(this, c, draftTime) { v -> chosen = v }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(picker, LinearLayout.LayoutParams(MATCH, WRAP))
        val dlg = MdDialog(this, c)
            .title(L.t("time"))
            .content(box)
            .negative(L.t("cancel"))
            .positive(L.t("ok")) { applyTime(chosen) }
        if (draftTime.isNotEmpty()) {
            // 已经有值时才给「不记时刻」：新记一笔本来就没值，多一个按钮只会让人犹豫
            box.addView(
                txt(L.t("time_none"), TypeRole.BodyMedium.size, c.primary, true).apply {
                    gravity = Gravity.CENTER
                    isClickable = true
                    setPadding(0, dp(Space.m), 0, dp(Space.xs))
                    background = rippleBg(0x00000000, Shape.FULL, withAlpha(c.primary, StateLayer.PRESSED))
                    setOnClickListener {
                        applyTime("")
                        dlg.dismissAnimated()
                    }
                },
                LinearLayout.LayoutParams(MATCH, WRAP)
            )
        }
        dlg.show()
        }
    }

    /** 把选中的时刻落到表单上（空串 = 不记时刻，用弱化色跟「无」一个口径）。 */
    /** 汇率：手工填，记住上次；填完重新构建表单让参考值/键盘符号跟上。 */
    fun askRate() {
        act.run {
        val cur = draftCurrency()
        if (cur == store.baseCurrency) return
        val initial = if (draftRateMicro > 0L) {
            String.format(java.util.Locale.US, "%.4f", draftRateMicro / 1_000_000.0)
        } else {
            ""
        }
        val input = dialogs.fieldInput(initial, numeric = false, hint = "7.1000")
        input.inputType = android.text.InputType.TYPE_CLASS_NUMBER or
            android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
        MdDialog(this, c)
            .title(
                String.format(
                    L.t("rate_title"),
                    Currencies.symbol(cur), Currencies.symbol(store.baseCurrency)
                )
            )
            .content(input)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                val v = input.text.toString().trim().toDoubleOrNull()
                if (v != null && v > 0) {
                    draftRateMicro = Math.round(v * 1_000_000)
                    store.setRate(cur, draftRateMicro)
                    showPage(3, PageAnim.NONE)
                }
            }
            .show()
        }
    }

    fun applyTime(v: String) {
        act.run {
        draftTime = v
        timeValue?.text = timeLabel()
        timeValue?.setTextColor(if (v.isEmpty()) c.onSurfaceVariant else c.onSurface)
        }
    }

    fun saveButton(): TextView {
        act.run {
        val b = txt(L.t("save"), TypeRole.BodyLarge.size, c.onPrimary, true).apply {
            gravity = Gravity.CENTER
            background = rippleBg(c.primary, Shape.FULL, withAlpha(c.onPrimary, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { saveEntry() }
        }
        return b
        }
    }

    fun saveEntry() {
        act.run {
        // 输入的是表达式：这里求值一次，落库的永远是结果（`12.5*2` → 25.00）。
        // 开头的 + / - 只表示收支方向，金额取绝对值。
        val signed = Calc.eval(amountText)
        val amt = signed?.let { Math.abs(it) }
        if (amt == null || amt <= 0.0) {
            toast(L.t("invalid_amount"))
            return
        }
        // 以算式首位为准（分段控件可能被上一次输入改过）
        draftIncome = amountText.firstOrNull() == '+'
        val minor = Math.round(amt * 100.0)
        if (draftCatId == 0L || draftAccountId == 0L) {
            toast(L.t("invalid_amount"))
            return
        }
        // 编辑 = 整条凭证原地替换（保证仍然平衡）；新增 = 两腿凭证
        val accMap = store.accountMap()
        // 外币：必须先有汇率。缺汇率宁可不记，也不按 1:1 把美元当人民币记进去
        if (draftIsForeign() && draftRateMicro <= 0L) {
            toast(L.t("rate_required"))
            return
        }
        val foreign = draftIsForeign()
        val cur = draftCurrency()
        val draft = when {
            draftTransfer -> {
                val from = accMap[draftAccountId]
                val to = accMap[draftToAccountId]
                if (from == null || to == null || from.id == to.id) {
                    toast(L.t("invalid_amount"))
                    return
                }
                // 转出是外币就按原币记；只有转入是外币时，输入的是本位币
                val fromForeign = from.currency != store.baseCurrency
                if (fromForeign || to.currency != store.baseCurrency) {
                    Ledger.transferFx(
                        draftDate.toString(), minor, if (fromForeign) from.currency else to.currency,
                        draftRateMicro, from, to, draftNote.trim(), origIsFrom = fromForeign
                    )
                } else {
                    Ledger.transfer(draftDate.toString(), minor, from, to, draftNote.trim())
                }
            }
            draftIncome -> if (foreign) {
                Ledger.incomeFx(
                    draftDate.toString(), minor, cur, draftRateMicro, draftCatId, draftAccountId,
                    draftNote.trim(), draftProjectId, draftMerchantId
                )
            } else {
                Ledger.income(
                    draftDate.toString(), minor, draftCatId, draftAccountId, draftNote.trim(),
                    draftProjectId, draftMerchantId
                )
            }
            else -> if (foreign) {
                Ledger.expenseFx(
                    draftDate.toString(), minor, cur, draftRateMicro, draftCatId, draftAccountId,
                    draftNote.trim(), draftProjectId, draftMerchantId
                )
            } else {
                Ledger.expense(
                    draftDate.toString(), minor, draftCatId, draftAccountId, draftNote.trim(),
                    draftProjectId, draftMerchantId
                )
            }
        }
        val draftWithMeta = draft.copy(discountMinor = draftDiscount, discountNote = draftDiscountNote)
        val err = Ledger.validate(draftWithMeta, store.accountMap())
        if (err != null) {
            toast(L.t("invalid_amount"))
            return
        }
        // 时刻由表单决定（空 = 不记时刻）。编辑时表单已经回填了原值，
        // 所以改金额/备注不会顺手把导入带进来的分钟抹掉。
        val withTime = draftWithMeta.copy(timeMin = draftTime)
        val entryId = if (editId >= 0) {
            store.db.updateEntry(withTime.copy(id = editId, updatedAt = System.currentTimeMillis()))
            editId
        } else {
            store.addEntry(withTime)
        }
        // 标签挂在凭证上，得等 entry id 出来再写
        if (entryId > 0) store.setEntryTags(entryId, draftTagIds.toList())
        // 转账手续费：独立凭证，指回这笔转账；从转出账户扣
        if (draftTransfer && entryId > 0) {
            val fee = feeFor(minor)
            val t = store.db.entry(entryId)
            if (fee > 0L && t != null) store.addFee(t, fee, draftAccountId, draftDate.toString())
        }
        toast(L.t("saved"))
        amountText = ""
        draftNote = ""
        draftTime = ""
        if (foreign) store.setRate(cur, draftRateMicro)
        draftProjectId = null
        draftMerchantId = null
        draftTagIds.clear()
        draftDiscount = 0L
        editId = -1L
        editorOpen = false
        val wasPane = editingInPane
        if (wasPane) {
            editingInPane = false
            panes.dismissEditorPane()
        }
        month = YearMonth.from(draftDate)
        showPage(0, if (wasPane) PageAnim.NONE else PageAnim.FADE_THROUGH)
        }
    }

    // ---------------------------------------------------------------- dialogs
}
