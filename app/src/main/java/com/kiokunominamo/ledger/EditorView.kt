package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.ColorStateList
import android.net.Uri
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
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
    /** 当前这次构建的 connected group：选中切换原地做 shape / color spring，不重建视图。 */
    private var heroSeg: HeroSegGroup? = null
    /** 分类 chip 缓存：分类集合没变时只切换选中态（原地 morph），变了才重建格子。 */
    private var catChipGrid: LinearLayout? = null
    private val catChips = ArrayList<ChoiceChip>()
    private var catIds: List<Long> = emptyList()
    /** 子分类 chip 行（v3.85）：只在当前 top-level 科目有子分类时显示。 */
    private var catSubGrid: LinearLayout? = null
    private var catSubLabel: TextView? = null
    private val catSubChips = ArrayList<ChoiceChip>()
    private var catSubIds: List<Long> = emptyList()
    private var catSubRoot: Long = -1L
    /** 原价 / 外币参考值这类行内 disclosure 的 spring 持有者。 */
    private val revealAnims = HashMap<View, ValueAnimator?>()
    private val revealWant = HashMap<View, Boolean>()
    /** 键盘高度 spring 的持有者（新的过渡开始前 cancel 旧的）。 */
    private var keypadAnim: ValueAnimator? = null
    /** 备注字段聚焦描边进度（0 = outlineVariant，1 = primary）。 */
    private var noteFocus = 0f
    private var noteFocusAnim: ValueAnimator? = null
    /** 汇率行右侧的值：保存汇率后原地更新，不再整页重建（避免 IME 还开着时重建导致布局错位）。 */
    private var rateValueView: TextView? = null
    /** 维度行右侧的值：选择后原地更新，不整页重建；滚动位置不跳。 */
    private var projectValueView: TextView? = null
    private var merchantValueView: TextView? = null
    private var tagValueView: TextView? = null

    /**
     * 系统输入法弹出、宿主把底部让给 IME 之后调用：把滚动区滚到底，
     * 让「Optional note」和它下面的 Save 一起露出来（不然 Save 还藏在屏幕外）。
     */
    fun scrollToBottom() {
        val sv = editorScroll ?: return
        sv.post { sv.fullScroll(View.FOCUS_DOWN) }
    }

    /** 多腿编辑器复用同一个滚动引用，让 IME 弹出时也能滚到底。 */
    fun attachEditorScroll(sv: ScrollView) {
        editorScroll = sv
    }

    fun numText(v: Double): String {
        act.run {
        val i = v.toLong()
        return if (v == i.toDouble()) i.toString() else v.toString()
        }
    }

    fun editorPage(): View {
        act.run {
        // 多腿 / 拆分为多腿：独立的高级表单，不显示内置金额键盘；默认单腿仍走下面的原路径。
        if (draftSplit) return SplitEditorPage(act).build()
        // 换账户会重建页面但不走 openEditor：这里按当前币种补一次「上次用过的汇率」
        if (draftRateMicro <= 0L && draftIsForeign()) {
            draftRateMicro = store.rateOf(draftCurrency()) ?: 0L
        }
        val (sv, col) = pageScroll()
        editorScroll = sv

        // 每次重建都是新视图：先取消上一轮还在跑的 spring、清掉旧引用，避免回调写到已脱离的 view。
        keypadAnim?.cancel()
        keypadAnim = null
        noteFocusAnim?.cancel()
        noteFocusAnim = null
        revealAnims.values.forEach { it?.cancel() }
        revealAnims.clear()
        revealWant.clear()
        heroSeg = null
        keypad = null
        keypadFullHeight = 0
        amountValueView = null
        origPriceView = null
        baseHintView = null
        dateValue = null
        timeValue = null
        projectValueView = null
        merchantValueView = null
        tagValueView = null
        discountLabel = null
        feeLabel = null
        segExpense = null
        segIncome = null
        segTransfer = null
        catGrid = null
        catSubGrid = null
        catSubLabel = null
        catSubChips.clear()
        catSubIds = emptyList()
        catSubRoot = -1L
        rateValueView = null
        noteFocus = 0f

        // 顶栏：48dp tonal 返回按钮 + TitleLarge 500 标题（M3E 顶栏标题用 500，不压 700）
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = ImageView(this).apply {
            setImageResource(R.drawable.ic_back)
            setColorFilter(c.onSurface)
            // M3E 图标按钮：48dp 触摸目标（24dp 图标 + 12dp 内边距），tonal 圆底
            val p = dp(Space.m)
            setPadding(p, p, p, p)
            background = rippleBg(c.surfaceContainerHigh, Shape.FULL, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            contentDescription = L.t("a11y_close")
            setOnClickListener { panes.closeEditor() }
            with(Components) { pressScale() }
        }
        head.addView(back, LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin)))
        head.addView(
            txt(
                if (editId >= 0) L.t("edit_entry") else L.t("new_entry"),
                TypeRole.TitleLarge.size,
                c.onSurface,
                heavy = true
            ).apply { setPadding(dp(Space.m), 0, 0, 0) }
        )
        col.addView(head)

        // ---------------- Hero：金额 + 收支/转账 connected group ----------------
        // 全屏唯一 primaryContainer hero，非对称 48/48/16/48；点它把内置键盘调出来。
        val amountCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rippleBgCorners(
                c.primaryContainer,
                floatArrayOf(Shape.XXL, Shape.XXL, Shape.L, Shape.XXL),
                withAlpha(c.onPrimaryContainer, StateLayer.PRESSED)
            )
            clipToOutline = true
            setPadding(dp(Space.xl), dp(Space.l), dp(Space.xl), dp(Space.l))
            isClickable = true
        }
        val heroTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heroTop.addView(
            txt(L.t("amount"), TypeRole.LabelLarge.size, c.onPrimaryContainer, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        // 品牌母题 Kioku Drop：hero 右上角的 tertiaryContainer 圆盘（与 Reports hero 同一语言）
        val orb = FrameLayout(this).apply {
            background = roundBg(c.tertiaryContainer, Shape.FULL)
        }
        orb.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.brand_kioku_mark)
                setColorFilter(c.onTertiaryContainer)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            FrameLayout.LayoutParams(dp(Size.icon), dp(Size.icon), Gravity.CENTER)
        )
        heroTop.addView(orb, LinearLayout.LayoutParams(dp(Size.actionIconOrb), dp(Size.actionIconOrb)))
        amountCard.addView(heroTop, LinearLayout.LayoutParams(MATCH, WRAP))

        // 大金额：DisplayMedium(45sp) 封顶、按宽度自动缩字；长算式不会撑破 hero。
        val amountValue = txt("", TypeRole.DisplayMedium.size, c.onPrimaryContainer, heavy = true).apply {
            gravity = Gravity.START
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setAutoSizeTextTypeUniformWithPresetSizes(
                (22..TypeRole.DisplayMedium.size.toInt()).toList().toIntArray(),
                TypedValue.COMPLEX_UNIT_SP
            )
        }
        amountValueView = amountValue
        amountCard.addView(
            amountValue,
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
        )
        // 原价 = 实付 + 折扣：有折扣才出现；显隐走 effects(alpha) + spatial(translation)
        val origPrice = txt(
            "", TypeRole.BodyMedium.size, withAlpha(c.onPrimaryContainer, 0.78f), medium = true
        ).apply {
            visibility = View.GONE
            alpha = 0f
            translationY = -dp(Space.s).toFloat()
        }
        origPriceView = origPrice
        amountCard.addView(origPrice, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) })
        // 外币凭证：金额区下面补一行折成本位币的参考值 / 缺汇率提示
        val baseHint = txt(
            "", TypeRole.BodyMedium.size, withAlpha(c.onPrimaryContainer, 0.82f), medium = true
        ).apply {
            visibility = View.GONE
            alpha = 0f
            translationY = -dp(Space.s).toFloat()
        }
        baseHintView = baseHint
        amountCard.addView(baseHint, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) })

        // 收支 / 转账：M3E connected button group（本地实现，选中时原地 morph 成胶囊）
        amountCard.addView(
            segControl(),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.l) }
        )
        col.addView(amountCard, lpw(top = Space.m))

        // 汇率行：只在账户币种 != 本位币时出现，紧跟金额（外币记账先看到它）。手工填、记住上次
        if (draftIsForeign()) {
            val rateValue = rowValue(rateText(), c.onSurface)
            rateValueView = rateValue
            col.addView(
                insetRow(L.t("rate_label"), rateValue) { askRate() },
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
            )
        }

        // ---------------- Details：分类 / 账户 / 维度 ----------------
        // 分类：M3E filter chip 网格（未选 12dp outline + 线图标；选中 FULL + secondaryContainer + filled 图标）
        if (!draftTransfer) {
            col.addView(sectionHeader(L.t("category")), lpw(top = Space.xl))
            val catCard = groupCard()
            catGrid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            catCard.addView(catGrid, LinearLayout.LayoutParams(MATCH, WRAP))
            catSubLabel = txt(L.t("subcategory"), TypeRole.BodySmall.size, c.onSurfaceVariant, medium = true).apply {
                visibility = View.GONE
                setPadding(dp(Space.xs), dp(Space.s), 0, 0)
            }
            catCard.addView(catSubLabel, LinearLayout.LayoutParams(MATCH, WRAP))
            catSubGrid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            catCard.addView(catSubGrid, LinearLayout.LayoutParams(MATCH, WRAP))
            col.addView(catCard, lpw(top = Space.s))
            refreshCats()
        }

        // 账户（复式的贷方落点）：支出从哪个账户扣、收入进哪个账户；转账是 From → To
        col.addView(
            sectionHeader(if (draftTransfer) L.t("transfer") else L.t("account")),
            lpw(top = Space.xl)
        )
        val payCard = groupCard()
        if (draftTransfer) {
            payCard.addView(subLabel(L.t("transfer_from_short")), LinearLayout.LayoutParams(MATCH, WRAP))
            payCard.addView(accountRow(), lpw(top = Space.xs))
            payCard.addView(
                cardDivider(),
                LinearLayout.LayoutParams(MATCH, dp(Size.hairline)).apply {
                    topMargin = dp(Space.m)
                    bottomMargin = dp(Space.m)
                }
            )
            payCard.addView(subLabel(L.t("transfer_to_short")), LinearLayout.LayoutParams(MATCH, WRAP))
            payCard.addView(toAccountRow(), lpw(top = Space.xs))

            // 提现手续费：只在「微信/支付宝 → 银行卡」时出现；不填就按 0.1%（微信最低 ¥0.01、支付宝最低 ¥0.10）
            val fromAcc = store.accountMap()[draftAccountId]
            val toAcc = store.accountMap()[draftToAccountId]
            val hasFee = fromAcc != null && toAcc != null &&
                Ledger.withdrawalFee(fromAcc, toAcc, feeBase()) > 0L
            if (hasFee) {
                val fl = rowValue("", c.onSurfaceVariant)
                feeLabel = fl
                payCard.addView(insetRow(L.t("fee"), fl) { askFee() }, lpw(top = Space.s))
            }
        } else {
            payCard.addView(accountRow(), LinearLayout.LayoutParams(MATCH, WRAP))
        }
        col.addView(payCard, lpw(top = Space.s))
        if (draftTransfer && feeLabel != null) refreshFeeLabel()

        // 维度（项目 / 商户 / 标签）：可空，不影响凭证平衡；项目/商户只挂在科目腿（转账不显示）
        col.addView(sectionHeader(L.t("dimensions")), lpw(top = Space.xl))
        val dimCard = groupCard()
        if (!draftTransfer) {
            dimCard.addView(
                dimensionRow(
                    L.t("project"), dimensionName(true),
                    onClick = { askDimension(true) },
                    onValue = { projectValueView = it }
                )
            )
            dimCard.addView(rowGap())
            dimCard.addView(
                dimensionRow(
                    L.t("merchant"), dimensionName(false),
                    onClick = { askDimension(false) },
                    onValue = { merchantValueView = it }
                )
            )
            dimCard.addView(rowGap())
        }
        dimCard.addView(
            dimensionRow(
                L.t("tags"), tagDraftLabel(),
                onClick = { askTags() },
                onValue = { tagValueView = it }
            )
        )
        col.addView(dimCard, lpw(top = Space.s))

        // ---------------- Meta：日期 · 时刻 / 折扣 · 退款 ----------------
        col.addView(sectionHeader(L.t("date") + " · " + L.t("time")), lpw(top = Space.xl))
        val whenCard = groupCard()
        val dv = rowValue(L.dayLabel(draftDate), c.onSurface)
        dateValue = dv
        whenCard.addView(insetRow(L.t("date"), dv) { pickDate() })
        whenCard.addView(rowGap())
        // 时刻：可选。没设时显示「不记时刻」，点进去默认落在当前时间（不是零点）
        val tv = rowValue(timeLabel(), if (draftTime.isEmpty()) c.onSurfaceVariant else c.onSurface)
        timeValue = tv
        whenCard.addView(insetRow(L.t("time"), tv) { pickTime() })
        col.addView(whenCard, lpw(top = Space.s))

        // 「更多」：默认单腿下的高级入口（拆分为多腿）+ 可选折扣 / 退款。默认记账不展开这些噪音。
        val hasDiscount = !draftTransfer
        val hasRefund = editId >= 0
        val hasBudgetFlag = !draftTransfer && !draftIncome
        run {
            col.addView(sectionHeader(L.t("more_title")), lpw(top = Space.xl))
            val moreCard = groupCard()
            // 多腿藏在「更多」里：日常记账仍只看金额 / 分类 / 账户。
            moreCard.addView(
                splitIntoRow { startSplit() }
            )
            if (hasBudgetFlag) {
                moreCard.addView(rowGap())
                moreCard.addView(
                    ToggleRow(
                        this, c, L.t("not_in_budget"), L.t("not_in_budget_hint"), draftNotInBudget
                    ) { v -> draftNotInBudget = v }
                )
            }
            if (hasDiscount) {
                moreCard.addView(rowGap())
                val dLabel = rowValue(
                    if (draftDiscount > 0) {
                        money(draftDiscount / 100.0) + if (draftDiscountNote.isNotEmpty()) " · " + draftDiscountNote else ""
                    } else L.t("none"),
                    if (draftDiscount > 0) c.onSurface else c.onSurfaceVariant
                )
                discountLabel = dLabel
                moreCard.addView(insetRow(L.t("discount"), dLabel) { askDiscount() })
                if (hasRefund) moreCard.addView(rowGap())
            }
            if (hasRefund) {
                if (!hasDiscount) moreCard.addView(rowGap())
                val refunded = store.refundedOf(editId)
                val rLabel = rowValue(
                    if (refunded > 0) String.format(L.t("refunded"), money(refunded / 100.0)) else L.t("none"),
                    if (refunded > 0) c.primary else c.onSurfaceVariant
                )
                moreCard.addView(insetRow(L.t("refund"), rLabel) {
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
                })
            }
            col.addView(moreCard, lpw(top = Space.s))
        }

        // ---------------- Note：M3E full-round（28dp）字段，聚焦描边走 effects spring ----------------
        col.addView(sectionHeader(L.t("note")), lpw(top = Space.xl))
        val noteBg = roundBg(c.surfaceContainerHigh, Shape.XL, c.outlineVariant)
        val note = EditText(this).apply {
            setText(draftNote)
            hint = L.t("note_hint")
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeRole.BodyLarge.size)
            typeface = Font.of(context, 400)
            setTextColor(c.onSurface)
            setHintTextColor(withAlpha(c.onSurfaceVariant, 0.7f))
            background = noteBg
            includeFontPadding = false
            maxLines = 12
            minLines = 1
            minHeight = dp(Size.textField)
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            isVerticalScrollBarEnabled = true
            setPadding(dp(Space.l), dp(Space.m), dp(Space.l), dp(Space.m))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, count: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    draftNote = s?.toString() ?: ""
                }
            })
        }
        // 备注要打中文，还是走系统输入法；此时把内置键盘让开，免得两套键盘叠在一起
        note.setOnFocusChangeListener { _, hasFocus ->
            setKeypadShown(!hasFocus)
            animateFieldStroke(note, noteBg, hasFocus)
        }
        col.addView(note, lpw(top = Space.s))

        // 点金额区把键盘调出来（按过 = 之后键盘是收起的；备注用系统输入法后也能靠这个手势回来）
        amountCard.setOnClickListener {
            note.clearFocus()
            hideKeyboard()
            setKeypadShown(true)
        }

        // 动作：都走 m3Button 工厂（LabelLarge 700 / pill / pressScale），48dp 触摸高度
        col.addView(saveButton(), LinearLayout.LayoutParams(MATCH, dp(Size.touchMin)).apply { topMargin = dp(Space.xl) })
        if (editId >= 0) {
            val del = with(Components) {
                act.m3Button(L.t("delete"), Components.ButtonStyle.TEXT, c, iconRes = R.drawable.ui_delete) {
                    dialogs.confirmDeleteById(editId)
                }
            }
            // 破坏性动作保留 text button 的层级，前景 / ripple 换 error 色
            del.background = rippleBg(0x00000000, Shape.FULL, withAlpha(c.error, StateLayer.PRESSED))
            for (i in 0 until del.childCount) {
                when (val child = del.getChildAt(i)) {
                    is ImageView -> child.setColorFilter(c.error)
                    is TextView -> child.setTextColor(c.error)
                }
            }
            col.addView(del, LinearLayout.LayoutParams(MATCH, dp(Size.touchMin)).apply { topMargin = dp(Space.xs) })
        }

        // 备注用系统输入法时内置键盘让位；点键盘顶栏可把键盘要回来
        val pad = Keypad(
            this, c, Currencies.symbol(draftCurrency()),
            { v -> edMoney(v) },
            { key -> onKeypad(key) },
            onCurrency = { explainDraftCurrency() }
        ).apply {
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
                bottomMargin = dp(Space.s)
            }
        )
        // 记下完全展开时的高度：收起动画按 0 ↔ 这个高度 插值
        pad.view.post { keypadFullHeight = pad.view.height }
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
     * 新的过渡开始前先 cancel 上一条 spring，并从「当前高度」出发，按住 / 快速反复点也不会瞬跳。
     */
    fun setKeypadShown(show: Boolean) {
        act.run {
        val pad = keypadView ?: return
        val target = if (keypadFullHeight > 0) keypadFullHeight else pad.height
        keypadAnim?.cancel()
        keypadAnim = null
        if (target <= 0) {
            pad.visibility = if (show) View.VISIBLE else View.GONE
            pad.alpha = 1f
            // 首次布局前就被聚焦备注收起时，等它量出高度后补记，后续收起仍能走 spring。
            if (show) pad.post { if (keypadFullHeight == 0) keypadFullHeight = pad.height }
            return
        }
        val current = if (pad.visibility == View.VISIBLE && pad.height > 0) pad.height else 0
        if (show && current == target && pad.alpha >= 0.999f) return
        if (!show && current == 0) {
            pad.visibility = View.GONE
            return
        }
        pad.visibility = View.VISIBLE
        // M3E：高度是 spatial 弹簧（允许极轻微过冲，clamp 到 target）；alpha 是 effects 弹簧（不过冲）。
        if (show) {
            keypadAnim = MotionSpec.runSprings(
                this,
                spatial = M3ESpring.expressiveDefaultSpatial,
                effects = M3ESpring.expressiveFastEffects,
                onEnd = {
                    keypadAnim = null
                    pad.alpha = 1f
                    pad.layoutParams = pad.layoutParams.apply { height = target }
                    pad.requestLayout()
                }
            ) { sp, ef ->
                val h = (current + (target - current) * sp).toInt().coerceIn(0, target)
                pad.layoutParams = pad.layoutParams.apply { height = h }
                pad.alpha = 0.25f + 0.75f * ef
                pad.requestLayout()
            }
        } else {
            keypadAnim = MotionSpec.runSprings(
                this,
                spatial = M3ESpring.expressiveFastSpatial,
                effects = M3ESpring.expressiveFastEffects,
                onEnd = {
                    keypadAnim = null
                    pad.visibility = View.GONE
                    pad.layoutParams = pad.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
                    pad.alpha = 1f
                    pad.requestLayout()
                }
            ) { sp, ef ->
                val h = (current * (1f - sp)).toInt().coerceIn(0, current)
                pad.layoutParams = pad.layoutParams.apply { height = h }
                pad.alpha = 1f - 0.75f * ef
                pad.requestLayout()
            }
        }
        }
    }

    /** 当前内置键盘是否真的在屏幕上（收起动画中仍算可见）。 */
    fun isKeypadShown(): Boolean = act.keypadView?.visibility == View.VISIBLE

    /**
     * 打开会弹系统输入法的对话框前，**立刻**让内置键盘让位。
     *
     * 不能只用 setKeypadShown(false) 的 420ms 弹簧：对话框与 IME 会先弹出来，两套键盘叠在一起，
     * 窗口被 IME 顶起后编辑页还会滚到「Save 贴到状态栏」的怪异状态（3.58 用户截图）。
     * 这里直接 GONE 并复位高度；对话框关闭后按需 restoreKeypadAfterDialog()。
     */
    private fun hideKeypadForDialog() {
        val pad = act.keypadView ?: return
        keypadAnim?.cancel()
        keypadAnim = null
        act.hideKeyboard()
        pad.visibility = View.GONE
        pad.layoutParams = pad.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
        pad.alpha = 1f
        pad.requestLayout()
    }

    private fun restoreKeypadAfterDialog(wasShown: Boolean) {
        val pad = act.keypadView ?: return
        if (wasShown && pad.isAttachedToWindow && pad.visibility != View.VISIBLE) setKeypadShown(true)
    }

    /**
     * 原价 / 外币参考值的行内 disclosure：显示走 effects(alpha) + spatial(translationY)，
     * 收起结束才 GONE；目标没变就不打断正在跑的 spring。
     */
    private fun reveal(view: View, show: Boolean) {
        act.run {
        val want = revealWant[view]
        if (want == show) {
            if (show) {
                if (view.visibility == View.VISIBLE) return
            } else if (view.visibility != View.VISIBLE) {
                return
            }
        }
        revealWant[view] = show
        revealAnims.remove(view)?.cancel()
        val attached = view.isAttachedToWindow
        val slide = -dp(Space.s).toFloat()
        if (show) {
            val visible = view.visibility == View.VISIBLE
            view.visibility = View.VISIBLE
            if (!attached || !Motion.enabled(this)) {
                view.alpha = 1f
                view.translationY = 0f
                return
            }
            val fromA = if (visible) view.alpha else 0f
            val fromY = if (visible) view.translationY else slide
            view.alpha = fromA
            view.translationY = fromY
            revealAnims[view] = MotionSpec.runSprings(
                this,
                spatial = M3ESpring.expressiveFastSpatial,
                effects = M3ESpring.expressiveFastEffects,
                onEnd = {
                    revealAnims.remove(view)
                    view.alpha = 1f
                    view.translationY = 0f
                }
            ) { sp, ef ->
                view.alpha = fromA + (1f - fromA) * ef
                view.translationY = fromY * (1f - sp)
            }
        } else {
            if (view.visibility != View.VISIBLE) {
                view.alpha = 0f
                view.translationY = slide
                return
            }
            if (!attached || !Motion.enabled(this)) {
                view.visibility = View.GONE
                view.alpha = 0f
                view.translationY = slide
                return
            }
            val fromA = view.alpha
            val fromY = view.translationY
            revealAnims[view] = MotionSpec.runSprings(
                this,
                spatial = M3ESpring.expressiveFastSpatial,
                effects = M3ESpring.expressiveFastEffects,
                onEnd = {
                    revealAnims.remove(view)
                    view.visibility = View.GONE
                    view.alpha = 0f
                    view.translationY = slide
                    view.requestLayout()
                }
            ) { sp, ef ->
                view.alpha = fromA * (1f - ef)
                view.translationY = fromY + slide * sp
            }
        }
        }
    }

    /** 备注字段聚焦：描边宽度 1 → 2dp、颜色 outlineVariant → primary，走 effects spring。 */
    private fun animateFieldStroke(note: EditText, bg: GradientDrawable, focused: Boolean) {
        act.run {
        val to = if (focused) 1f else 0f
        noteFocusAnim?.cancel()
        noteFocusAnim = null
        if (!Motion.enabled(this)) {
            noteFocus = to
            bg.setStroke(dp(Size.hairline * (1f + to)).coerceAtLeast(1), mix(c.outlineVariant, c.primary, to))
            note.invalidate()
            return
        }
        val from = noteFocus
        noteFocusAnim = MotionSpec.runSprings(this, effects = M3ESpring.expressiveFastEffects) { _, ef ->
            noteFocus = from + (to - from) * ef
            bg.setStroke(
                dp(Size.hairline * (1f + noteFocus)).coerceAtLeast(1),
                mix(c.outlineVariant, c.primary, noteFocus)
            )
            note.invalidate()
        }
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
            view.setTextColor(c.onPrimaryContainer)
        } else {
            view.text = moneyText(0L, Currencies.symbol(draftCurrency()))
            view.setTextColor(withAlpha(c.onPrimaryContainer, 0.45f))
        }
        // 外币：折成本位币的参考值（汇率没填就提示去填）
        baseHintView?.let { hint ->
            val cur = draftCurrency()
            val typed = v != null && Math.abs(v) >= 0.005
            if (cur == store.baseCurrency) {
                reveal(hint, false)
            } else if (draftRateMicro <= 0L) {
                // 没填汇率：常驻提示，否则用户不知道为什么会保存失败
                hint.text = L.t("rate_unset_hint")
                reveal(hint, true)
            } else if (!typed) {
                // 金额还是 0：别显示「≈ ¥0.00」，那是噪声
                reveal(hint, false)
            } else {
                val base = Ledger.baseOf(Math.round(Math.abs(v!!) * 100), draftRateMicro)
                hint.text = String.format(L.t("approx_base"), moneyText(base, store.currency))
                reveal(hint, true)
            }
        }
        if (draftTransfer) refreshFeeLabel()
        // 原价 = 实付 + 折扣（折扣只是记录，不参与分录）
        val orig = origPriceView ?: return
        if (draftDiscount > 0) {
            val paid = if (v != null) Math.abs(v) else 0.0
            orig.text = String.format(L.t("orig_price"), money(paid + draftDiscount / 100.0))
            reveal(orig, true)
        } else {
            reveal(orig, false)
        }
        }
    }

    /** 当前类型对应的 connected group 下标：0 支出 / 1 转账 / 2 收入。 */
    private fun segIndex(): Int = act.run { if (draftTransfer) 1 else if (draftIncome) 2 else 0 }

    /**
     * M3E connected button group（支出 / 转账 / 收入），放在 primaryContainer hero 里。
     * 用本地 [HeroSegGroup] 而不是工厂：hero 的底色是 primaryContainer，选中胶囊取 primary/onPrimary
     * （未选 = onPrimaryContainer 的状态层），并且选中切换**原地**做 shape + color spring，不重建视图。
     */
    fun segControl(): LinearLayout {
        act.run {
        val group = HeroSegGroup(
            this, c,
            listOf(L.t("expense"), L.t("transfer"), L.t("income"))
        ) { i ->
            if (i != segIndex()) {
                when (i) {
                    0 -> {
                        val wasTransfer = draftTransfer
                        draftIncome = false
                        draftTransfer = false
                        draftCatId = CategoryOrder.defaultCategory(store.accounts(), AccType.EXPENSE)
                        // 从转账回来要重建：转账版没有分类 / 项目 / 折扣等分组，只刷新 chip 会停在转账布局。
                        if (wasTransfer) {
                            showPage(3, PageAnim.NONE)
                        } else {
                            refreshSeg()
                            refreshCats()
                        }
                    }
                    1 -> {
                        draftTransfer = true
                        draftIncome = false
                        val accs = store.accounts().filter { it.leaf && !it.archived && it.isBalanceSide }
                        if (accs.none { it.id == draftAccountId }) draftAccountId = accs.firstOrNull()?.id ?: 0L
                        if (accs.none { it.id == draftToAccountId }) {
                            draftToAccountId = accs.firstOrNull { it.id != draftAccountId }?.id ?: 0L
                        }
                        showPage(3, PageAnim.NONE)
                    }
                    else -> {
                        val wasTransfer = draftTransfer
                        draftIncome = true
                        draftTransfer = false
                        draftCatId = CategoryOrder.defaultCategory(store.accounts(), AccType.INCOME)
                        if (wasTransfer) {
                            showPage(3, PageAnim.NONE)
                        } else {
                            refreshSeg()
                            refreshCats()
                        }
                    }
                }
            }
        }
        heroSeg = group
        segExpense = group.cells[0]
        segTransfer = group.cells[1]
        segIncome = group.cells[2]
        group.setSelected(segIndex(), animate = false)
        return group
        }
    }

    /** 只切 connected group 的选中态（原地 spring）；旧入口名保留，调用点不用动。 */
    fun refreshSeg() {
        act.run {
        heroSeg?.setSelected(segIndex())
        }
    }

    /** 转账的「转入账户」选择行；与转出行共用 accountSelector，只改 draftToAccountId。 */
    fun toAccountRow(): View = accountSelector(isTo = true)

    /** 记账页 Account chip 行：按账户分组 tab + 当前组账户 chip；只展示资产 / 负债的叶子。 */
    fun accountRow(): View = accountSelector(isTo = false)

    /** 记账页因账户 / 分组切换需要重建时，保持当前滚动位置（否则刚点完分组就跳回顶部）。 */
    private fun rebuildEditorKeepingScroll() {
        val y = editorScroll?.scrollY ?: 0
        act.showPage(3, PageAnim.NONE)
        editorScroll?.post { editorScroll?.scrollTo(0, y) }
    }

    /**
     * v3.84 账户分组：
     * - 存在多个非空组时，上面一行分组 tab（m3InputChip，选中打勾），下面一行是当前组的账户 chip；
     * - 只有一组（包括全是 Other）时保持原来的单行账户 chip，不增加高度；
     * - 切组 tab 自动选该组第一个可用账户（转账转入行排除转出账户），再点 chip 可换；
     * - 分组只影响展示 / 查找；draftAccountId、余额、分录口径完全不变。
     */
    private fun accountSelector(isTo: Boolean): View {
        act.run {
            val accs = store.accounts().filter { it.leaf && !it.archived && it.isBalanceSide }
            if (isTo) {
                if (accs.isNotEmpty() && accs.none { it.id == draftToAccountId }) {
                    draftToAccountId = accs.firstOrNull { it.id != draftAccountId }?.id ?: accs.first().id
                }
            } else {
                if (accs.isNotEmpty() && accs.none { it.id == draftAccountId }) draftAccountId = accs.first().id
            }
            val selectedId = if (isTo) draftToAccountId else draftAccountId
            val selectedGroup = accs.firstOrNull { it.id == selectedId }
                ?.let { AccountGroups.normalize(it.groupKey) } ?: AccountGroups.OTHER
            val groups = accs.map { AccountGroups.normalize(it.groupKey) }
                .distinct().sortedBy { AccountGroups.rank(it) }
            // 转账的 To 行保持原来的平铺 chips：两组分组 tab 会把 To chips 顶到数字键盘后面。
            val showGroups = !isTo && groups.size > 1
            var active = if (showGroups) {
                draftAccountGroup?.takeIf { it in groups } ?: selectedGroup
            } else {
                selectedGroup
            }
            if (!isTo) draftAccountGroup = active

            val out = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

            if (showGroups) {
                val tabRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                for (g in groups) {
                    val tab = with(Components) {
                        m3InputChip(
                            label = accountGroupLabel(g),
                            selected = g == active,
                            onBody = {
                                if (g != active) {
                                    active = g
                                    draftAccountGroup = g
                                    val inGroup = accs.filter { AccountGroups.normalize(it.groupKey) == g }
                                    val target = inGroup.firstOrNull()
                                    if (target != null && target.id != selectedId) {
                                        draftAccountId = target.id
                                    }
                                    rebuildEditorKeepingScroll()
                                }
                            },
                            onClose = null,
                            c = c
                        )
                    }
                    tabRow.addView(tab, LinearLayout.LayoutParams(WRAP, dp(Size.chip)).apply {
                        setMargins(dp(Space.xxs), dp(Space.xxs), dp(Space.xxs), dp(Space.xxs))
                    })
                }
                out.addView(
                    HorizontalScrollView(this).apply {
                        isHorizontalScrollBarEnabled = false
                        addView(tabRow, ViewGroup.LayoutParams(WRAP, WRAP))
                    },
                    LinearLayout.LayoutParams(MATCH, WRAP)
                )
            }

            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val shown = if (showGroups) {
                accs.filter { AccountGroups.normalize(it.groupKey) == active }
            } else {
                accs
            }
            for (a in shown) {
                // 账户 chip 与分类 chip 同一套 M3E 状态语言：未选 12dp outline；选中 FULL + secondaryContainer
                val chip = ChoiceChip(this, c, accountLabel(a)) {
                    val g = AccountGroups.normalize(a.groupKey)
                    if (a.id != selectedId) {
                        if (isTo) {
                            draftToAccountId = a.id
                        } else {
                            draftAccountId = a.id
                            draftAccountGroup = g
                        }
                        rebuildEditorKeepingScroll()
                    }
                }
                chip.setSelectedState(a.id == selectedId, animate = false)
                row.addView(chip, LinearLayout.LayoutParams(WRAP, dp(Size.chip)).apply {
                    setMargins(dp(Space.xxs), dp(Space.xxs), dp(Space.xxs), dp(Space.xxs))
                })
            }
            out.addView(
                HorizontalScrollView(this).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(row, ViewGroup.LayoutParams(WRAP, WRAP))
                },
                LinearLayout.LayoutParams(MATCH, WRAP)
            )
            return out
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

    // ---------------------------------------------------------------- 表单小件

    /** 28dp / surfaceContainerLow 分组卡（M3E 的 details / meta 组壳）。 */
    private fun groupCard(): LinearLayout = with(Components) {
        act.m3Card(act.c.surfaceContainerLow)
    }

    /** 区块标题：primary 4×20 竖条 + TitleLarge 500（Components.m3SectionHeader）。 */
    private fun sectionHeader(title: String): LinearLayout = with(Components) {
        act.m3SectionHeader(title, "", act.c)
    }

    /** 卡片内子标签（From / To）：TitleSmall 强调 500，弱化色。 */
    private fun subLabel(text: String): TextView = act.run {
        txt(text, TypeRole.TitleSmall.size, c.onSurfaceVariant, medium = true)
    }

    /** 行值：BodyLarge 500，右对齐；长值最多两行后省略，行高仍由 48dp 最小触摸目标保底。 */
    private fun rowValue(text: String, color: Int): TextView = act.run {
        txt(text, TypeRole.BodyLarge.size, color, medium = true).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
    }

    /** 行间 8dp 间隙（分组卡里的内嵌面板彼此留白，不再用 hairline 切）。 */
    private fun rowGap(): View = act.run {
        View(this).apply { layoutParams = LinearLayout.LayoutParams(MATCH, dp(Space.s)) }
    }

    /** 卡片内分隔（转账 From / To 之间）。 */
    private fun cardDivider(): View = act.run {
        View(this).apply { setBackgroundColor(withAlpha(c.outlineVariant, 0.6f)) }
    }

    /**
     * 16dp 圆角的行内嵌面板：surfaceContainerHigh + 左标签（BodyMedium）+ 右值（BodyLarge 500）+ chevron。
     * 48dp 最小触摸高度；值用外层传入的 TextView，方便日期 / 时刻 / 折扣 / 手续费原地刷新。
     */
    private fun insetRow(label: String, valueView: TextView, onClick: () -> Unit): LinearLayout = act.run {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.touchMin)
            setPadding(dp(Space.l), dp(Space.s), dp(Space.m), dp(Space.s))
            background = rippleBg(c.surfaceContainerHigh, Shape.L, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { onClick() }
        }
        row.addView(
            txt(label, TypeRole.BodyMedium.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(WRAP, WRAP)
        )
        row.addView(
            valueView,
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(Space.m) }
        )
        row.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.ic_chevron_right)
                setColorFilter(c.onSurfaceVariant)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(Size.icon), dp(Size.icon)).apply { leftMargin = dp(Space.xs) }
        )
        row
    }

    /**
     * 「更多」里的多腿入口：标题 + 说明两行。
     * 之前把说明放右侧值时，会被左标题挤成 "Multi-account · split ·" / "FX" 的孤字换行。
     */
    private fun splitIntoRow(onClick: () -> Unit): LinearLayout = act.run {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.touchMin)
            setPadding(dp(Space.l), dp(Space.s), dp(Space.m), dp(Space.s))
            background = rippleBg(c.surfaceContainerHigh, Shape.L, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { onClick() }
        }
        val textCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        textCol.addView(
            txt(L.t("split_into"), TypeRole.BodyLarge.size, c.onSurface, medium = true),
            LinearLayout.LayoutParams(WRAP, WRAP)
        )
        textCol.addView(
            txt(L.t("split_into_sub"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setPadding(0, dp(Space.xxs), 0, 0)
            },
            LinearLayout.LayoutParams(WRAP, WRAP)
        )
        row.addView(textCol, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.ic_chevron_right)
                setColorFilter(c.onSurfaceVariant)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(Size.icon), dp(Size.icon)).apply { leftMargin = dp(Space.xs) }
        )
        row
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
                    val returnPage = editorReturnPage
                    editorReturnPage = 0
                    editId = -1L
                    amountText = ""
                    draftNote = ""
                    draftDiscount = 0L
                    draftTagIds.clear()
                    if (returnPage != 0) {
                        showPage(returnPage, PageAnim.SLIDE_BACK)
                    } else {
                        month = YearMonth.now()
                        showPage(0, PageAnim.FADE_THROUGH)
                    }
                } else {
                    toast(L.t("invalid_amount"))
                }
            }
        }
        }
    }

    /** 维度行：左标签、右当前值 + chevron，点击开选择框；onValue 用于选中后原地刷新。 */
    fun dimensionRow(
        label: String,
        value: String,
        onValue: ((TextView) -> Unit)? = null,
        onClick: () -> Unit
    ): LinearLayout {
        act.run {
        val valueView = rowValue(value, if (value == L.t("none")) c.onSurfaceVariant else c.onSurface)
        onValue?.invoke(valueView)
        return insetRow(label, valueView, onClick)
        }
    }

    /** 维度行右侧值原地刷新（不重建编辑器，不丢滚动位置）。 */
    private fun refreshDimensionValue(isProject: Boolean) {
        act.run {
        val v = (if (isProject) projectValueView else merchantValueView) ?: return
        val text = dimensionName(isProject)
        v.text = text
        v.setTextColor(if (text == L.t("none")) c.onSurfaceVariant else c.onSurface)
        }
    }

    private fun refreshTagValue() {
        act.run {
        val v = tagValueView ?: return
        v.text = tagDraftLabel()
        v.setTextColor(if (draftTagIds.isEmpty()) c.onSurfaceVariant else c.onSurface)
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
     * 统一维度选择器入口：Project / Merchant 单选，Tags 多选。
     * 打开前让内置键盘让位（搜索要弹系统 IME）；关闭后在 onDismissed 里恢复。
     */
    fun askDimension(isProject: Boolean) {
        act.run {
            val wasPad = isKeypadShown()
            val keepScroll = editorScroll?.scrollY ?: 0
            hideKeypadForDialog()
            val opts = if (isProject) {
                store.projects().map { DimOption(it.id, it.name) }
            } else {
                store.merchants().map { DimOption(it.id, it.name) }
            }
            val cur = if (isProject) draftProjectId else draftMerchantId
            lateinit var picker: DimensionPickerDialog
            picker = DimensionPickerDialog(
                act = this,
                c = c,
                title = if (isProject) L.t("project") else L.t("merchant"),
                hint = null,
                multi = false,
                initialOptions = opts,
                initialSelected = if (cur != null) setOf(cur) else emptySet(),
                onSelectionChanged = {},
                onSingleSelected = { id ->
                    if (isProject) draftProjectId = id else draftMerchantId = id
                    refreshDimensionValue(isProject)
                },
                onAddRequested = { q -> askNewDimensionName(isProject, q, picker) },
                onDismissed = {
                    currentFocus?.clearFocus()
                    restoreKeypadAfterDialog(wasPad)
                    editorScroll?.post { editorScroll?.scrollTo(0, keepScroll) }
                    refreshDimensionValue(isProject)
                }
            )
        }
    }

    /** 标签多选：原地勾选，不重建页面 / 不重开弹窗；Done 或关闭时刷新标签行。 */
    fun askTags() {
        act.run {
            val wasPad = isKeypadShown()
            val keepScroll = editorScroll?.scrollY ?: 0
            hideKeypadForDialog()
            lateinit var picker: DimensionPickerDialog
            picker = DimensionPickerDialog(
                act = this,
                c = c,
                title = L.t("tags"),
                hint = L.t("tags_hint"),
                multi = true,
                initialOptions = store.tags().map { DimOption(it.id, it.name) },
                initialSelected = draftTagIds.toSet(),
                onSelectionChanged = { ids ->
                    draftTagIds.clear()
                    draftTagIds.addAll(ids)
                    refreshTagValue()
                },
                onSingleSelected = {},
                onAddRequested = { q -> askNewTag(q, picker) },
                onDismissed = {
                    currentFocus?.clearFocus()
                    restoreKeypadAfterDialog(wasPad)
                    editorScroll?.post { editorScroll?.scrollTo(0, keepScroll) }
                    refreshTagValue()
                }
            )
        }
    }

    /** 在维度选择器上层弹新建输入；保存成功后把新项交给 picker（多选勾上 / 单选选中并关闭）。 */
    private fun askNewDimensionName(isProject: Boolean, initial: String, picker: DimensionPickerDialog) {
        act.run {
            val input = dialogs.fieldInput(initial, numeric = false)
            MdDialog(this, c)
                .title(if (isProject) L.t("project") else L.t("merchant"))
                .content(input)
                .negative(L.t("cancel"))
                .positive(L.t("save")) {
                    val v = input.text.toString().trim()
                    if (v.isNotEmpty()) {
                        // 搜索不区分大小写，Add 也按 ignoreCase 复用同名项，避免 "google" 新建出第二个 "Google"。
                        val match: Pair<Long, String>? = if (isProject) {
                            store.projects().firstOrNull { it.name.equals(v, ignoreCase = true) }?.let { it.id to it.name }
                        } else {
                            store.merchants().firstOrNull { it.name.equals(v, ignoreCase = true) }?.let { it.id to it.name }
                        }
                        val id = match?.first ?: if (isProject) store.db.insertProject(v) else store.db.insertMerchant(v)
                        if (id > 0L) picker.addOption(DimOption(id, match?.second ?: v))
                    }
                }
                .show()
            input.post {
                input.requestFocus()
                input.setSelection(input.text.length)
            }
        }
    }

    private fun askNewTag(initial: String, picker: DimensionPickerDialog) {
        act.run {
            val input = dialogs.fieldInput(initial, numeric = false)
            MdDialog(this, c)
                .title(L.t("tag_new"))
                .content(input)
                .negative(L.t("cancel"))
                .positive(L.t("save")) {
                    val v = input.text.toString().trim()
                    if (v.isNotEmpty()) {
                        val t = store.tags().firstOrNull { it.name.equals(v, ignoreCase = true) } ?: store.tagOf(v)
                        if (t != null) picker.addOption(DimOption(t.id, t.name))
                    }
                }
                .show()
            input.post {
                input.requestFocus()
                input.setSelection(input.text.length)
            }
        }
    }

    /** 科目 chip 行：数据来自 accounts（EXPENSE / INCOME 的叶子节点）。 */
    fun refreshCats() {
        act.run {
        val grid = catGrid ?: return
        if (catChipGrid !== grid) {
            catChipGrid = grid
            catChips.clear()
            catIds = emptyList()
        }
        val subGrid = catSubGrid
        val subLabel = catSubLabel
        val type = if (draftIncome) AccType.INCOME else AccType.EXPENSE
        val accounts = store.accounts()
        // 可见 top-level 科目按自定义顺序；若正在编辑的旧凭证挂在已隐藏的科目上，把它的根保留在末尾，
        // 避免 refreshCats 把 draftCatId 悄悄改成第一项（保存时就会记错分类）。
        val selected = accounts.firstOrNull {
            it.id == draftCatId && it.leaf && it.isExpenseSide && it.type == type
        }
        val selectedParent = selected?.let { CategoryOrder.categoryParent(it, accounts) }
        val selectedRootId = selectedParent?.id ?: selected?.id
        val roots = CategoryOrder.roots(accounts, type).toMutableList()
        if (selected != null) {
            val selRoot = selectedParent ?: selected
            if (roots.none { it.id == selRoot.id }) roots.add(selRoot)
        }
        if (roots.isEmpty()) {
            grid.removeAllViews(); catChips.clear(); catIds = emptyList()
            subGrid?.removeAllViews(); catSubChips.clear(); catSubIds = emptyList(); catSubRoot = -1L
            subLabel?.visibility = View.GONE
            return
        }
        var rootId = selectedRootId ?: roots.first().id
        if (roots.none { it.id == rootId }) rootId = roots.first().id
        if (selected == null || selectedRootId != rootId) draftCatId = rootId
        val root = roots.first { it.id == rootId }
        val subs = CategoryOrder.children(accounts, rootId).toMutableList()
        if (selected != null && selected.parentId == rootId && subs.none { it.id == selected.id }) subs.add(selected)

        // 标准 / 大字体下 3 列会把 Transport / Shopping / Education 截成 "Trans…"；
        // 字体放大时退成 2 列，让每个科目名完整显示（小字体仍保持 3 列密度）。
        val cols = if (resources.configuration.fontScale > 1.05f) 2 else 3
        val rootIds = roots.map { it.id }
        if (rootIds != catIds || catChips.size != roots.size) {
            grid.removeAllViews()
            catChips.clear()
            catIds = rootIds
            for (chunk in roots.chunked(cols)) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                for (a in chunk) {
                    val key = a.legacyKey ?: "other"
                    val chip = ChoiceChip(
                        this, c, accountLabel(a),
                        iconFilled = categoryIconRes(key),
                        iconLine = categoryIconLineRes(key)
                    ) {
                        if (draftCatId != a.id) {
                            draftCatId = a.id
                            refreshCats()
                        }
                    }
                    chip.setSelectedState(a.id == rootId, animate = false)
                    catChips.add(chip)
                    row.addView(chip, LinearLayout.LayoutParams(0, dp(Size.chip), 1f).apply {
                        setMargins(dp(Space.xxs), dp(Space.xxs), dp(Space.xxs), dp(Space.xxs))
                    })
                }
                for (k in chunk.size until cols) {
                    row.addView(View(this), LinearLayout.LayoutParams(0, dp(Size.hairline), 1f))
                }
                grid.addView(row)
            }
        } else {
            for (i in roots.indices) catChips[i].setSelectedState(roots[i].id == rootId)
        }

        // 子分类行：只显示当前 top-level 科目的 children；选中子分类时父 chip 仍保持选中态。
        if (subGrid != null && subLabel != null) {
            if (subs.isEmpty()) {
                subLabel.visibility = View.GONE
                subGrid.removeAllViews()
                catSubChips.clear()
                catSubIds = emptyList()
                catSubRoot = -1L
            } else {
                subLabel.visibility = View.VISIBLE
                val subIds = subs.map { it.id }
                if (subIds != catSubIds || catSubRoot != rootId || catSubChips.size != subs.size) {
                    subGrid.removeAllViews()
                    catSubChips.clear()
                    catSubIds = subIds
                    catSubRoot = rootId
                    for (chunk in subs.chunked(cols)) {
                        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                        for (a in chunk) {
                            val key = a.legacyKey ?: "other"
                            val chip = ChoiceChip(
                                this, c, accountLabel(a),
                                iconFilled = categoryIconRes(key),
                                iconLine = categoryIconLineRes(key)
                            ) {
                                if (draftCatId != a.id) {
                                    draftCatId = a.id
                                    refreshCats()
                                }
                            }
                            chip.setSelectedState(a.id == draftCatId, animate = false)
                            catSubChips.add(chip)
                            row.addView(chip, LinearLayout.LayoutParams(0, dp(Size.chip), 1f).apply {
                                setMargins(dp(Space.xxs), dp(Space.xxs), dp(Space.xxs), dp(Space.xxs))
                            })
                        }
                        for (k in chunk.size until cols) {
                            row.addView(View(this), LinearLayout.LayoutParams(0, dp(Size.hairline), 1f))
                        }
                        subGrid.addView(row)
                    }
                } else {
                    for (i in subs.indices) catSubChips[i].setSelectedState(subs[i].id == draftCatId)
                }
            }
        }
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
        val wasPad = isKeypadShown()
        hideKeypadForDialog()
        var chosen = draftTime
        val picker = MiniTimePicker(this, c, draftTime) { v -> chosen = v }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(picker, LinearLayout.LayoutParams(MATCH, WRAP))
        val dlg = MdDialog(this, c)
            .title(L.t("time"))
            .content(box)
            .negative(L.t("cancel"))
            .positive(L.t("ok")) { applyTime(chosen) }
            .onDismiss { restoreKeypadAfterDialog(wasPad) }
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
    /**
     * 汇率 / 折算：给两个选项（M3E connected button group）——
     *  1. 填当前汇率：1 外币 = ? 本位币；下方实时预览「外币金额 → 本位币」。
     *  2. 填本位币金额：当前外币金额 = ? 本位币；自动反推折算汇率。
     *
     * 旧版只有一个「Rate: 1 $ = ? ¥」输入框、且开会话前不收起内置键盘：
     * 两套键盘 + IME 顶起窗口会让编辑页滚到 Save 贴状态栏，换算还得让用户自己心算。
     * 现在先 hideKeypadForDialog()，字段 56dp；非法输入用 positiveGuard 留在对话框内报错。
     */
    fun askRate() {
        act.run {
        val cur = draftCurrency()
        val base = store.baseCurrency
        if (cur == base) return@run
        val wasPad = isKeypadShown()
        hideKeypadForDialog()

        val symCur = Currencies.symbol(cur)
        val symBase = Currencies.symbol(base)
        val foreignMinor = Calc.eval(amountText)?.let { Math.round(Math.abs(it) * 100.0) } ?: 0L
        val foreignMajor = foreignMinor / 100.0
        val baseDecimals = Currencies.decimals(base)
        val baseScale = Math.pow(10.0, baseDecimals.toDouble())
        val initialRate = if (draftRateMicro > 0L) draftRateMicro else 0L
        val us = java.util.Locale.US

        fun rateInputText(micro: Long): String {
            if (micro <= 0L) return ""
            return String.format(us, "%.6f", micro / 1_000_000.0).trimEnd('0').trimEnd('.')
        }
        fun plainBase(minor: Long): String =
            String.format(us, "%.${baseDecimals}f", minor / baseScale)
        fun parse(tv: EditText): Double? =
            tv.text.toString().trim().let { if (it.isEmpty()) null else it.toDoubleOrNull() }

        val initialBase = if (initialRate > 0L && foreignMinor > 0L)
            plainBase(Ledger.baseOf(foreignMinor, initialRate)) else ""
        val rateField = dialogs.fieldInput(rateInputText(initialRate), numeric = true, hint = "7.1000")
        val baseField = dialogs.fieldInput(initialBase, numeric = true, hint = plainBase(0L))
        var mode = 0 // 0 = 填汇率，1 = 填本位币金额
        // 用户是否真的改过「本位币金额」：只是切到 mode 1 再切回来时，不应因 2 位小数
        // 的 base 回算而丢掉 rate 的精度（例如 6.703761 被写成 6.704167）。
        var baseTouched = false
        var seedingBase = false

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val modeWrap = FrameLayout(this)
        col.addView(modeWrap, LinearLayout.LayoutParams(MATCH, WRAP))
        val fieldLabel = txt("", TypeRole.TitleMedium.size, c.onSurface, heavy = true)
        col.addView(fieldLabel, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.l) })
        val fieldWrap = FrameLayout(this)
        fieldWrap.addView(rateField, FrameLayout.LayoutParams(MATCH, WRAP))
        fieldWrap.addView(baseField, FrameLayout.LayoutParams(MATCH, WRAP))
        col.addView(fieldWrap, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) })

        val resultPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainerHigh, Shape.L)
            setPadding(dp(Space.l), dp(Space.m), dp(Space.l), dp(Space.m))
        }
        val resultMain = txt("", TypeRole.BodyLarge.size, c.onSurface, medium = true).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        val resultSub = txt("", TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        resultPanel.addView(resultMain, LinearLayout.LayoutParams(MATCH, WRAP))
        resultPanel.addView(resultSub, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) })
        col.addView(resultPanel, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) })

        fun derivedRateMicro(): Long? {
            if (mode == 0) {
                val r = parse(rateField) ?: return null
                if (!r.isFinite() || r <= 0.0) return null
                val micro = Math.round(r * 1_000_000.0)
                return if (micro > 0L) micro else null
            }
            if (foreignMinor <= 0L) return null
            val b = parse(baseField) ?: return null
            if (!b.isFinite() || b <= 0.0) return null
            val micro = Math.round(b / foreignMajor * 1_000_000.0)
            return if (micro > 0L) micro else null
        }

        fun updateSummary(showError: Boolean = false) {
            val bad = if (showError) c.error else c.onSurfaceVariant
            val plain = c.onSurface
            when (mode) {
                0 -> {
                    val r = parse(rateField)
                    if (r == null || !r.isFinite() || r <= 0.0) {
                        if (rateField.text.toString().trim().isEmpty() && !showError) {
                            resultMain.text = "1 ${symCur} = ? ${symBase}"
                            resultMain.setTextColor(c.onSurfaceVariant)
                            resultSub.text = L.t("rate_unset_hint")
                        } else {
                            resultMain.text = L.t("rate_invalid")
                            resultMain.setTextColor(bad)
                            resultSub.text = ""
                        }
                    } else if (foreignMinor <= 0L) {
                        resultMain.text = L.t("rate_enter_amount_first")
                        resultMain.setTextColor(bad)
                        resultSub.text = ""
                    } else {
                        val micro = Math.round(r * 1_000_000.0)
                        val baseMinor = Ledger.baseOf(foreignMinor, micro)
                        resultMain.setTextColor(plain)
                        resultMain.text = Currencies.format(foreignMinor, cur, L.moneyLocale()) +
                            " → " + Currencies.format(baseMinor, base, L.moneyLocale())
                        resultSub.text = "1 ${symCur} = ${rateInputText(micro)} ${symBase}"
                    }
                }
                else -> {
                    if (foreignMinor <= 0L) {
                        resultMain.text = L.t("rate_enter_amount_first")
                        resultMain.setTextColor(bad)
                        resultSub.text = ""
                    } else {
                        val b = parse(baseField)
                        if (b == null || !b.isFinite() || b <= 0.0) {
                            if (baseField.text.toString().trim().isEmpty() && !showError) {
                                resultMain.text = Currencies.format(foreignMinor, cur, L.moneyLocale()) +
                                    " = ? " + symBase
                                resultMain.setTextColor(c.onSurfaceVariant)
                                resultSub.text = L.t("rate_unset_hint")
                            } else {
                                resultMain.text = L.t("rate_invalid")
                                resultMain.setTextColor(bad)
                                resultSub.text = ""
                            }
                        } else {
                            val micro = Math.round(b / foreignMajor * 1_000_000.0)
                            val baseMinor = Math.round(b * baseScale)
                            resultMain.setTextColor(plain)
                            resultMain.text = String.format(L.t("rate_implied"), symCur, rateInputText(micro), symBase)
                            resultSub.text = Currencies.format(foreignMinor, cur, L.moneyLocale()) +
                                " = " + Currencies.format(baseMinor, base, L.moneyLocale())
                        }
                    }
                }
            }
        }

        // 互相引用：switchMode 调 renderMode；renderMode 的按钮回调用 switchMode。
        // 局部函数不支持前向引用，所以 renderMode 先声明成 lambda 变量。
        var renderMode: () -> Unit = {}
        fun switchMode(next: Int) {
            if (next == mode) return
            if (next == 1) {
                val r = parse(rateField)
                if (r != null && r.isFinite() && r > 0.0 && foreignMinor > 0L) {
                    seedingBase = true
                    baseField.setText(plainBase(Ledger.baseOf(foreignMinor, Math.round(r * 1_000_000.0))))
                    seedingBase = false
                    baseTouched = false
                }
            } else {
                if (baseTouched) {
                    val b = parse(baseField)
                    if (b != null && b.isFinite() && b > 0.0 && foreignMinor > 0L) {
                        val micro = Math.round(b / foreignMajor * 1_000_000.0)
                        if (micro > 0L) rateField.setText(rateInputText(micro))
                    }
                }
            }
            mode = next
            renderMode()
        }

        renderMode = {
            modeWrap.removeAllViews()
            val group = with(Components) {
                m3ConnectedButtonGroup(
                    listOf(L.t("rate_mode_rate"), L.t("rate_mode_base")), mode, c
                ) { i -> switchMode(i) }
            }
            modeWrap.addView(group, FrameLayout.LayoutParams(MATCH, WRAP))
            rateField.visibility = if (mode == 0) View.VISIBLE else View.GONE
            baseField.visibility = if (mode == 1) View.VISIBLE else View.GONE
            fieldLabel.text = if (mode == 0) {
                "1 ${symCur} = ? ${symBase}"
            } else {
                Currencies.format(foreignMinor, cur, L.moneyLocale()) + " = ? " + symBase
            }
            val active = if (mode == 0) rateField else baseField
            active.post {
                if (active.isAttachedToWindow) {
                    active.requestFocus()
                    active.setSelection(active.text.length)
                }
            }
            updateSummary()
        }

        rateField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { if (mode == 0) updateSummary() }
        })
        baseField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (!seedingBase) baseTouched = true
                if (mode == 1) updateSummary()
            }
        })

        renderMode()
        val md = MdDialog(this, c)
            .title(L.t("rate_dialog_title"))
            .content(col, 244f)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                val micro = derivedRateMicro() ?: return@positive
                draftRateMicro = micro
                store.setRate(cur, micro)
                // 原地更新汇率行 / 外币参考值，不整页重建：此时对话框还在退场、IME 还没收完，
                // 这时 showPage 会把新 editor 放进被 IME 压扁的 host（3.58 用户截图里的 Save 贴顶 / 空白）。
                rateValueView?.text = rateText()
                refreshAmount()
            }
            .positiveGuard {
                val ok = derivedRateMicro() != null
                if (!ok) updateSummary(showError = true)
                ok
            }
            .onDismiss { restoreKeypadAfterDialog(wasPad) }
        val rateDialog = md.show()
        // 自动聚焦并弹系统输入法（内置键盘已收起）；窗口用 ADJUST_RESIZE，对话框会整体上移。
        rateDialog.window?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
        )
        val active = if (mode == 0) rateField else baseField
        active.post {
            if (active.isAttachedToWindow) {
                active.requestFocus()
                active.setSelection(active.text.length)
                // 用户从金额键盘点进汇率：自动弹系统输入法，内置键盘已经让位
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                    .showSoftInput(active, InputMethodManager.SHOW_IMPLICIT)
            }
        }
        active.postDelayed({
            if (active.isAttachedToWindow) {
                active.requestFocus()
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                    .showSoftInput(active, InputMethodManager.SHOW_IMPLICIT)
            }
        }, 180L)
        }
    }

    fun applyTime(v: String) {
        act.run {
        draftTime = v
        timeValue?.text = timeLabel()
        timeValue?.setTextColor(if (v.isEmpty()) c.onSurfaceVariant else c.onSurface)
        }
    }

    /** 保存：走 m3Button FILLED（LabelLarge 700 / pill / 20dp 图标 / pressScale）。高度由调用点给 48dp。 */
    fun saveButton(): LinearLayout {
        act.run {
        return with(Components) {
            act.m3Button(
                L.t("save"), Components.ButtonStyle.FILLED, c, iconRes = R.drawable.ic_check
            ) { saveEntry() }
        }
        }
    }

    /** 从单腿表单进入「拆分为多腿」：把当前金额 / 分类 / 账户 / 汇率带过去，不丢草稿。 */
    fun startSplit() {
        act.run {
            currentFocus?.clearFocus()
            hideKeyboard()
            draftLegs = SplitEditorPage.seedFromSimple(this)
            draftSplit = true
            draftSplitFromSimple = true
            showPage(3, PageAnim.NONE)
        }
    }

    /**
     * 拆分为多腿的草稿能不能无损还原成单腿表单（与 [SplitEditorPage] 的「切回单腿」同一判据）。
     * 只读，供返回键决定：能回就回单腿，不能回才关闭整张表单。
     */
    fun canRestoreSimpleDraft(): Boolean = act.run {
        val accs = store.accountMap()
        val base = store.baseCurrency
        if (!SplitLedger.check(draftLegs, accs, base).ok) return@run false
        val built = SplitLedger.buildEntry(
            draftLegs, accs, base, draftDate.toString(), draftNote.trim()
        ) ?: return@run false
        SplitLedger.simpleDraft(built, accs, base) != null
    }

    /** 把多腿草稿无损还原到单腿表单字段；返回 false 表示这份复杂凭证不能降成单腿。 */
    fun restoreSimpleDraft(): Boolean = act.run {
        val accs = store.accountMap()
        val base = store.baseCurrency
        if (!SplitLedger.check(draftLegs, accs, base).ok) return@run false
        val built = SplitLedger.buildEntry(
            draftLegs, accs, base, draftDate.toString(), draftNote.trim()
        ) ?: return@run false
        val sd = SplitLedger.simpleDraft(built, accs, base) ?: return@run false
        draftSplit = false
        draftSplitFromSimple = false
        draftLegs = emptyList()
        draftIncome = sd.income
        draftTransfer = sd.transfer
        if (sd.transfer) {
            draftAccountId = sd.accountId
            draftToAccountId = sd.toAccountId
        } else {
            draftCatId = sd.categoryId
            draftAccountId = sd.accountId
        }
        amountText = Calc.format(sd.amountMinor / 100.0)
        draftRateMicro = sd.rateMicro
        true
    }

    /** 从单腿进入拆分后按返回：撤销拆分，回到进入前保留在宿主字段里的原单腿草稿。 */
    fun returnToSimpleDraft(): Boolean = act.run {
        if (!draftSplit || !draftSplitFromSimple) return@run false
        draftSplit = false
        draftSplitFromSimple = false
        draftLegs = emptyList()
        true
    }

    fun saveEntry() {
        act.run {
        if (draftSplit) {
            SplitEditorPage(act).save()
            return
        }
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
        val payType = accMap[draftAccountId]?.ledgerType ?: AccType.ASSET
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
                    draftNote.trim(), draftProjectId, draftMerchantId, payType
                )
            } else {
                Ledger.income(
                    draftDate.toString(), minor, draftCatId, draftAccountId, draftNote.trim(),
                    draftProjectId, draftMerchantId, payType
                )
            }
            else -> if (foreign) {
                Ledger.expenseFx(
                    draftDate.toString(), minor, cur, draftRateMicro, draftCatId, draftAccountId,
                    draftNote.trim(), draftProjectId, draftMerchantId, payType
                )
            } else {
                Ledger.expense(
                    draftDate.toString(), minor, draftCatId, draftAccountId, draftNote.trim(),
                    draftProjectId, draftMerchantId, payType
                )
            }
        }
        val draftWithMeta = draft.copy(
            discountMinor = draftDiscount, discountNote = draftDiscountNote,
            notInBudget = draftNotInBudget
        )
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
        draftNotInBudget = false
        editId = -1L
        draftSplit = false
        draftSplitFromSimple = false
        draftLegs = emptyList()
        editorOpen = false
        val returnPage = editorReturnPage
        if (returnPage == ImportPage.PAGE_ID) aiImportSession?.markManualSaved()
        editorReturnPage = 0
        val wasPane = editingInPane
        if (wasPane) {
            editingInPane = false
            panes.dismissEditorPane()
        }
        month = YearMonth.from(draftDate)
        if (returnPage != 0) {
            showPage(returnPage, if (wasPane) PageAnim.NONE else PageAnim.SLIDE_BACK)
        } else {
            showPage(0, if (wasPane) PageAnim.NONE else PageAnim.FADE_THROUGH)
        }
        }
    }

    // ---------------------------------------------------------------- dialogs
}

/**
 * 编辑器 hero 里的 M3E connected button group（支出 / 转账 / 收入）。
 *
 * 与 [Components.m3ConnectedButtonGroup] 同一套形态语义：组内 2dp 缝、外端全圆、接缝 8dp、
 * 选中项变 FULL 胶囊。差别是颜色按 primaryContainer hero 的 on 色取（选中 = primary / onPrimary，
 * 未选 = onPrimaryContainer 8% 状态层），而且选中切换**原地**做 shape / color spring，
 * 不重建视图 —— 这是 M3E 的 shape morph。
 */
private class HeroSegGroup(
    ctx: Context,
    private val colors: Colors,
    labels: List<String>,
    private val onPick: (Int) -> Unit
) : LinearLayout(ctx) {

    val cells = ArrayList<TextView>()
    private val fills = ArrayList<GradientDrawable>()
    private val ripples = ArrayList<RippleDrawable>()
    private val anims = arrayOfNulls<ValueAnimator>(labels.size)
    private val spatialP = FloatArray(labels.size)
    private val effectsP = FloatArray(labels.size)
    private val targets = BooleanArray(labels.size)
    private val baseRadii: List<FloatArray>

    init {
        orientation = HORIZONTAL
        setPadding(ctx.dp(Space.xxs), ctx.dp(Space.xxs), ctx.dp(Space.xxs), ctx.dp(Space.xxs))
        val outer = Size.button / 2f
        val inner = Size.buttonGroupInner
        baseRadii = labels.indices.map { i ->
            when {
                labels.size == 1 -> floatArrayOf(outer, outer, outer, outer)
                i == 0 -> floatArrayOf(outer, inner, inner, outer)
                i == labels.lastIndex -> floatArrayOf(inner, outer, outer, inner)
                else -> floatArrayOf(inner, inner, inner, inner)
            }
        }
        for (i in labels.indices) {
            val cell = ctx.txt(labels[i], TypeRole.LabelLarge.size, heroBaseFg(), heavy = true).apply {
                gravity = Gravity.CENTER
                isClickable = true
                setOnClickListener { onPick(i) }
            }
            with(Components) { cell.pressScale(0.97f) }
            val gd = ctx.roundBgCorners(heroBaseFill(), baseRadii[i])
            val rip = RippleDrawable(
                ColorStateList.valueOf(withAlpha(colors.onPrimaryContainer, StateLayer.PRESSED)),
                gd,
                null
            )
            cell.background = rip
            cells.add(cell)
            fills.add(gd)
            ripples.add(rip)
            addView(cell, LinearLayout.LayoutParams(0, ctx.dp(Size.button), 1f).apply {
                if (i != labels.lastIndex) rightMargin = ctx.dp(Space.xxs)
            })
        }
    }

    /** 选中 [index]；spatial 动圆角（可过冲），effects 动颜色（不过冲）。 */
    fun setSelected(index: Int, animate: Boolean = true) {
        for (i in cells.indices) {
            val want = i == index
            val to = if (want) 1f else 0f
            if (targets[i] == want && (anims[i] != null || (spatialP[i] == to && effectsP[i] == to))) continue
            targets[i] = want
            anims[i]?.cancel()
            anims[i] = null
            if (!animate || !Motion.enabled(context)) {
                spatialP[i] = to
                effectsP[i] = to
                paintCell(i)
                continue
            }
            val fromS = spatialP[i]
            val fromE = effectsP[i]
            anims[i] = MotionSpec.runSprings(
                context,
                spatial = M3ESpring.expressiveFastSpatial,
                effects = M3ESpring.expressiveFastEffects,
                onEnd = {
                    anims[i] = null
                    spatialP[i] = to
                    effectsP[i] = to
                    paintCell(i)
                }
            ) { sp, ef ->
                spatialP[i] = fromS + (to - fromS) * sp
                effectsP[i] = fromE + (to - fromE) * ef
                paintCell(i)
            }
        }
    }

    private fun heroBaseFill(): Int = withAlpha(colors.onPrimaryContainer, 0.08f)
    private fun heroBaseFg(): Int = withAlpha(colors.onPrimaryContainer, 0.82f)

    private fun paintCell(i: Int) {
        val s = spatialP[i].coerceIn(-0.3f, 1.3f)
        val e = effectsP[i].coerceIn(0f, 1f)
        val base = baseRadii[i]
        val full = Size.button / 2f
        val rad = FloatArray(8) { j ->
            val k = j / 2
            context.dpf(base[k] + (full - base[k]) * s)
        }
        fills[i].setCornerRadii(rad)
        fills[i].setColor(blendArgb(heroBaseFill(), colors.primary, e))
        val fg = blendArgb(heroBaseFg(), colors.onPrimary, e)
        cells[i].setTextColor(fg)
        ripples[i].setColor(ColorStateList.valueOf(withAlpha(fg, StateLayer.PRESSED)))
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        for (i in anims.indices) {
            anims[i]?.cancel()
            anims[i] = null
        }
    }
}

/**
 * M3E 选择 chip（分类 / 账户共用；图标可选）。
 *
 * - 未选：12dp 圆角 + outlineVariant 1dp 描边 + outlined icon + onSurfaceVariant
 * - 选中：FULL 胶囊 + secondaryContainer + filled icon + onSecondaryContainer
 * - 切换：圆角 / 图标 alpha 走 spatial，颜色走 effects；同一颗 chip 原地 morph，不重建。
 */
private class ChoiceChip(
    ctx: Context,
    private val colors: Colors,
    label: String,
    iconFilled: Int? = null,
    iconLine: Int? = null,
    onClick: () -> Unit
) : LinearLayout(ctx) {

    private val labelView: TextView
    private val iconLineView: ImageView?
    private val iconFilledView: ImageView?
    private val bg: GradientDrawable
    private val ripple: RippleDrawable
    private var pSpatial = 0f
    private var pEffects = 0f
    private var target = false
    private var anim: ValueAnimator? = null

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(ctx.dp(if (iconFilled != null) Space.s else Space.m), 0, ctx.dp(Space.m), 0)
        isClickable = true
        setOnClickListener { onClick() }
        with(Components) { pressScale(0.96f) }
        bg = ctx.roundBg(0x00000000, Shape.M)
        ripple = RippleDrawable(
            ColorStateList.valueOf(withAlpha(colors.onSurface, StateLayer.PRESSED)), bg, null
        )
        background = ripple
        if (iconFilled != null && iconLine != null) {
            val box = FrameLayout(ctx)
            val line = ImageView(ctx).apply {
                setImageResource(iconLine)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val filled = ImageView(ctx).apply {
                setImageResource(iconFilled)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                alpha = 0f
            }
            box.addView(line, FrameLayout.LayoutParams(ctx.dp(Size.chipIcon), ctx.dp(Size.chipIcon), Gravity.CENTER))
            box.addView(filled, FrameLayout.LayoutParams(ctx.dp(Size.chipIcon), ctx.dp(Size.chipIcon), Gravity.CENTER))
            addView(box, LinearLayout.LayoutParams(ctx.dp(Size.chipIcon), ctx.dp(Size.chipIcon)).apply {
                rightMargin = ctx.dp(Space.s)
            })
            iconLineView = line
            iconFilledView = filled
        } else {
            iconLineView = null
            iconFilledView = null
        }
        labelView = ctx.txt(label, TypeRole.LabelLarge.size, colors.onSurfaceVariant, heavy = true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        addView(
            labelView,
            LinearLayout.LayoutParams(if (iconFilled != null) 0 else WRAP, WRAP, if (iconFilled != null) 1f else 0f)
        )
        paint()
    }

    fun setSelectedState(selected: Boolean, animate: Boolean = true) {
        val to = if (selected) 1f else 0f
        if (target == selected && (anim != null || (pSpatial == to && pEffects == to))) return
        target = selected
        anim?.cancel()
        anim = null
        if (!animate || !Motion.enabled(context)) {
            pSpatial = to
            pEffects = to
            paint()
            return
        }
        val fromS = pSpatial
        val fromE = pEffects
        anim = MotionSpec.runSprings(
            context,
            spatial = M3ESpring.expressiveFastSpatial,
            effects = M3ESpring.expressiveFastEffects,
            onEnd = {
                anim = null
                pSpatial = to
                pEffects = to
                paint()
            }
        ) { sp, ef ->
            pSpatial = fromS + (to - fromS) * sp
            pEffects = fromE + (to - fromE) * ef
            paint()
        }
    }

    private fun paint() {
        val s = pSpatial.coerceIn(-0.25f, 1.3f)
        val e = pEffects.coerceIn(0f, 1f)
        val base = Shape.M
        val full = Size.chip / 2f
        val rad = base + (full - base) * s
        bg.setCornerRadii(FloatArray(8) { context.dpf(rad) })
        bg.setColor(withAlpha(colors.secondaryContainer, e))
        bg.setStroke(context.dp(Size.hairline).coerceAtLeast(1), withAlpha(colors.outlineVariant, 1f - e))
        val fg = blendArgb(colors.onSurfaceVariant, colors.onSecondaryContainer, e)
        labelView.setTextColor(fg)
        ripple.setColor(ColorStateList.valueOf(withAlpha(fg, StateLayer.PRESSED)))
        iconLineView?.let {
            it.setColorFilter(fg)
            it.alpha = 1f - e
        }
        iconFilledView?.let {
            it.setColorFilter(fg)
            it.alpha = e
        }
        invalidate()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        anim?.cancel()
        anim = null
    }
}

/** ARGB 插值（含 alpha）：hero / chip 的填充色在 base 与 selected 之间过渡时用。 */
private fun blendArgb(a: Int, b: Int, t: Float): Int {
    val k = t.coerceIn(0f, 1f)
    val aA = android.graphics.Color.alpha(a)
    val aR = android.graphics.Color.red(a)
    val aG = android.graphics.Color.green(a)
    val aB = android.graphics.Color.blue(a)
    val bA = android.graphics.Color.alpha(b)
    val bR = android.graphics.Color.red(b)
    val bG = android.graphics.Color.green(b)
    val bB = android.graphics.Color.blue(b)
    return android.graphics.Color.argb(
        (aA + (bA - aA) * k).toInt(),
        (aR + (bR - aR) * k).toInt(),
        (aG + (bG - aG) * k).toInt(),
        (aB + (bB - aB) * k).toInt()
    )
}
