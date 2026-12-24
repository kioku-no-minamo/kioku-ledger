package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.app.Activity
import android.animation.ValueAnimator
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate

/**
 * 周期记账页（v1 只做「每月同一日」的补记）。
 *
 * 规则本身就是一张表：科目 + 账户 + 金额 + 每月几号 + 期数（0 = 永久）。
 * 到期补记在 App 启动时由 [Store.postDueRules] 完成，这里只负责看与增删改状态。
 */
class RecurringPage(
    private val act: Activity,
    private val c: Colors,
    private val store: Store,
    private val onReload: () -> Unit
) {
    private val ctx = act as android.content.Context

    private fun dp(v: Float): Int = ctx.dp(v)

    private fun money(minor: Long, currency: String = store.currency): String =
        moneyText(minor, currency, L.moneyLocale())

    /** 金额回填到输入框：整数不带小数点。 */
    private fun numText(v: Double): String =
        if (v == Math.floor(v)) v.toLong().toString() else v.toString()

    fun build(inPane: Boolean = false): View {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                dp(Space.page),
                if (inPane) dp(Space.m) else ctx.pageTopInsetPx(),
                dp(Space.page),
                if (inPane) dp(Size.paneBottomInset) else ctx.pageBottomInsetPx()
            )
        }
        val sv = ScrollView(ctx).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            // 键盘导航时别让整页滚动区抢焦点（默认焦点高亮会盖住内容）
            isFocusable = false
            defaultFocusHighlightEnabled = false
            addView(col, ViewGroup.LayoutParams(MATCH, WRAP))
        }

        val rules = store.rules()
        val accs = store.accountMap()
        val entrance = ArrayList<View>()

        // 页内标题：AppBar 已经写了页名，这里用 M3E editorial section header 给列表一个起点。
        val head = with(Components) { ctx.m3SectionHeader(L.t("recurring"), "${rules.size}", c) }
        col.addView(head, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.m) })

        val box = groupCard()
        if (rules.isEmpty()) {
            val empty = emptyBlock(L.t("recurring_empty"))
            box.addView(empty, LinearLayout.LayoutParams(MATCH, WRAP))
            entrance.add(empty)
        } else {
            rules.forEachIndexed { i, r ->
                val itemRow = row(r, accs)
                box.addView(itemRow, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                    if (i > 0) topMargin = dp(Space.xxs)
                })
                if (i < ENTRANCE_CAP) entrance.add(itemRow)
            }
        }
        val add = actionButton(L.t("add"), L.t("add") + " · " + L.t("recurring")) { askRule() }
        box.addView(add, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Space.m) })
        entrance.add(add)
        col.addView(box, LinearLayout.LayoutParams(MATCH, WRAP))

        col.addView(
            ctx.txt(L.t("recurring_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setPadding(dp(Space.xs), dp(Space.s), dp(Space.xs), 0)
            }
        )
        animateIn(entrance)
        return sv
    }

    private fun row(r: RecurringRule, accs: Map<Long, Account>): LinearLayout {
        val active = r.active
        val cat = accs[r.categoryId]
        val acc = accs[r.accountId]
        // v3.85：金额按**账户币种**显示（外币规则如 $15.00，不再是 ¥15.00 的数字）。
        val ruleCur = acc?.currency?.trim()?.uppercase()?.ifBlank { store.currency } ?: store.currency
        val line = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.listRowTwoLine)
            background = ctx.rippleBg(c.surfaceContainerHigh, Shape.L, withAlpha(c.onSurface, StateLayer.PRESSED))
            setPadding(dp(Space.m), dp(Space.m), dp(Space.m), dp(Space.m))
            isClickable = true
            setOnClickListener { menu(r) }
            with(Components) { pressScale(0.985f) }
        }
        line.addView(categoryOrb(cat, !active), LinearLayout.LayoutParams(dp(Size.avatar), dp(Size.avatar)))
        val mid = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        val title = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        title.addView(
            ctx.txt(r.name, TypeRole.TitleMedium.size, if (active) c.onSurface else c.onSurfaceVariant, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        if (!active) {
            title.addView(pill(L.t("pause")), LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(Space.s) })
        }
        mid.addView(title, LinearLayout.LayoutParams(MATCH, WRAP))
        val catName = cat?.let { accountLabel(it) } ?: "—"
        val when2 = scheduleText(r) + " · " + catName
        val progress = if (r.totalCount > 0) {
            "${r.doneCount}/${r.totalCount}"
        } else {
            L.t("recurring_forever")
        }
        mid.addView(
            ctx.txt(when2, TypeRole.BodyMedium.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xxs) }
        )
        mid.addView(
            ctx.txt(progress, TypeRole.BodySmall.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xxs) }
        )
        if (active && acc != null && !ruleCur.equals(store.baseCurrency, ignoreCase = true) &&
            store.rateOf(ruleCur) == null) {
            // 缺汇率时这条规则不会被记；行内直接说明，去汇率页补上后下次启动就会补记。
            mid.addView(
                ctx.txt(
                    String.format(L.t("recurring_missing_rate"), ruleCur),
                    TypeRole.BodySmall.size, c.error
                ),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xxs) }
            )
        }
        line.addView(mid, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
            leftMargin = dp(Space.m)
            rightMargin = dp(Space.s)
        })
        val right = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        right.addView(
            ctx.txt(
                money(r.amountMinor, ruleCur),
                TypeRole.TitleMedium.size,
                if (active) c.onSurface else c.onSurfaceVariant,
                heavy = true
            ).apply { gravity = Gravity.END }
        )
        if (active) {
            right.addView(
                ctx.txt(L.t("date") + " " + nextDateText(r), TypeRole.BodySmall.size, c.onSurfaceVariant)
                    .apply { gravity = Gravity.END },
                LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Space.xxs) }
            )
        }
        line.addView(right, LinearLayout.LayoutParams(WRAP, WRAP))
        return line
    }

    // ---------------------------------------------------------------- M3E 视觉

    /** 28dp 圆角分组卡（surfaceContainerLow，8dp 内衬）；内部放 16dp 圆角的内嵌行。 */
    private fun groupCard(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = ctx.roundBg(c.surfaceContainerLow, Shape.XL)
        setPadding(dp(Space.s), dp(Space.s), dp(Space.s), dp(Space.s))
    }

    private fun pill(label: String): TextView =
        with(Components) { ctx.m3StatusPill(label, c.surfaceContainerHighest, c.onSurfaceVariant) }

    /** 行首圆盘：分类有内置图标就用 categoryContainer，自建 / 找不到就用周期图标。 */
    private fun categoryOrb(cat: Account?, muted: Boolean): FrameLayout {
        val key = cat?.legacyKey
        val orb = FrameLayout(ctx).apply {
            background = ctx.roundBg(
                if (key != null) categoryContainer(ctx, key, c) else c.surfaceContainerHighest,
                Shape.FULL
            )
        }
        orb.addView(
            ImageView(ctx).apply {
                setImageResource(if (key != null) categoryIconRes(key) else R.drawable.ui_recurring)
                setColorFilter(
                    when {
                        muted -> c.onSurfaceVariant
                        key != null -> categoryColor(ctx, key, c)
                        else -> c.primary
                    }
                )
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            FrameLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall), Gravity.CENTER)
        )
        return orb
    }

    /** 下次到期日：解析失败就原样显示，不让脏数据把整页搞崩。 */
    private fun nextDateText(r: RecurringRule): String =
        try {
            L.dateShort(LocalDate.parse(r.nextDate))
        } catch (e: Exception) {
            r.nextDate
        }

    private fun actionButton(label: String, desc: String, onClick: () -> Unit): LinearLayout =
        with(Components) {
            ctx.m3Button(label, Components.ButtonStyle.TONAL, c, R.drawable.ic_add) { onClick() }
        }.apply {
            contentDescription = desc
            (getChildAt(0) as? ImageView)?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            (getChildAt(1) as? TextView)?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

    private fun emptyBlock(text: String): LinearLayout {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(Space.l), dp(Space.xl), dp(Space.l), dp(Space.xl))
        }
        box.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.brand_kioku_mark)
                setColorFilter(withAlpha(c.primary, 0.26f))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(Size.brandMark), dp(Size.brandMark))
        )
        box.addView(
            ctx.txt(text, TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                gravity = Gravity.CENTER
                setLineSpacing(ctx.dpf(Space.xs), 1f)
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
        )
        return box
    }

    private fun animateIn(views: List<View>) {
        if (!Motion.enabled(ctx) || views.isEmpty()) return
        views.forEachIndexed { i, v ->
            v.alpha = 0f
            v.translationY = ctx.dpf(Space.l)
            MotionSpec.runSprings(
                ctx,
                spatial = M3ESpring.expressiveFastSpatial,
                effects = M3ESpring.expressiveFastEffects,
                startDelayMs = (i * STAGGER_STEP_MS).coerceAtMost(STAGGER_CAP_MS)
            ) { sp, ef ->
                v.alpha = ef
                v.translationY = ctx.dpf(Space.l) * (1f - sp)
            }
        }
    }

    /** 一句话描述周期：每月 N 日 / 每周周X / 每年 M 月 D 日。 */
    private fun scheduleText(r: RecurringRule): String {
        // 西班牙语需要介词 / 冠词（Mensual · día 5），不能照搬英文的逐词拼接顺序。
        if (L.lang == "es") return when (r.freq) {
            Recurring.WEEKLY -> L.t("recurring_weekly") + " · " + weekdayName(r.weekday)
            Recurring.BIWEEKLY -> L.t("recurring_biweekly") + " · " + weekdayName(r.weekday)
            Recurring.WEEKDAY -> L.t("recurring_workday")
            Recurring.YEARLY -> L.t("recurring_yearly") + " · " + r.dayOfMonth + " de " +
                ES_MONTHS[(r.monthOfYear - 1).coerceIn(0, 11)]
            else -> L.t("recurring_monthly") + " · " + L.t("day") + " " + r.dayOfMonth
        }
        return when (r.freq) {
            Recurring.WEEKLY -> L.t("recurring_weekly") + " " + weekdayName(r.weekday)
            Recurring.BIWEEKLY -> L.t("recurring_biweekly") + " " + weekdayName(r.weekday)
            Recurring.WEEKDAY -> L.t("recurring_workday")
            Recurring.YEARLY -> L.t("recurring_yearly") + " " + r.monthOfYear + " " +
                L.t("recurring_month_unit") + " " + r.dayOfMonth + " " + L.t("day")
            else -> L.t("recurring_monthly") + " " + r.dayOfMonth + " " + L.t("day")
        }
    }

    /** 星期几：直接取文案表（zh 周一 / en Mon / ja 月 / la Lun），不再在这里拼字符串。 */
    private fun weekdayName(weekday: Int): String =
        L.t("week_" + weekday.coerceIn(1, 7))

    private fun menu(r: RecurringRule) {
        val items = listOf(
            L.t("edit"),
            if (r.active) L.t("pause") else L.t("resume"),
            L.t("delete")
        )
        MdDialog(act, c)
            .title(r.name)
            .items(items, -1) { i ->
                when (i) {
                    0 -> askRule(r)
                    1 -> {
                        store.setRuleActive(r.id, !r.active)
                        onReload()
                    }
                    else -> MdDialog(act, c)
                        .title(L.t("delete_q"))
                        .negative(L.t("cancel"))
                        .positive(L.t("delete"), c.error) {
                            store.deleteRule(r.id)
                            onReload()
                        }
                        .show()
                }
            }
            .negative(L.t("cancel"))
            .show()
    }

    // ---------------------------------------------------------------- 新增 / 编辑

    /**
     * 新增或编辑一条规则（[existing] 非空即编辑）。频率决定显示哪几个数字框：
     * 每月 / 每年看「几号」，每年还要「几月」，每周看「星期几」。
     */
    private fun askRule(existing: RecurringRule? = null) {
        val inputs = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(Space.s))
        }
        var freq = existing?.freq ?: Recurring.MONTHLY
        val all = store.accounts()
        val activeCats = CategoryOrder.active(all, AccType.EXPENSE) +
            CategoryOrder.active(all, AccType.INCOME)
        // 编辑旧规则时，即使它的科目已隐藏也要保留在选项里；新规则只看到可见科目。
        val keptCat = existing?.categoryId?.let { id ->
            if (activeCats.none { it.id == id }) {
                all.firstOrNull { it.id == id && it.leaf && it.isExpenseSide }
            } else null
        }
        val expenses = if (keptCat != null) activeCats + keptCat else activeCats
        val balances = all.filter { it.leaf && it.isBalanceSide && !it.archived }
        var catId = existing?.categoryId ?: (expenses.firstOrNull()?.id ?: 0L)
        var accId = existing?.accountId ?: (balances.firstOrNull()?.id ?: 0L)
        val name = field("", existing?.name ?: "")
        val amountLabel = ctx.txt(L.t("amount"), TypeRole.LabelLarge.size, c.onSurfaceVariant, medium = true)
        // 金额字段改成只读，点击弹内置键盘面板（和其他金额输入一致）
        val amount = field(
            "",
            existing?.let { numText(it.amountMinor / 100.0) } ?: "",
            numeric = true
        ).apply {
            isFocusable = false
            isClickable = true
            background = ctx.rippleBg(c.surfaceContainerHigh, Shape.FULL, withAlpha(c.onSurface, StateLayer.PRESSED))
            setOnClickListener {
                val cur = text.toString().trim().toDoubleOrNull()?.let { Math.round(it * 100.0) } ?: 0L
                val accCur = store.accountMap()[accId]?.currency?.trim()?.uppercase()?.ifBlank { store.currency }
                    ?: store.currency
                AmountPad.show(act, c, accCur, L.t("amount") + " · " + accCur, cur) { minor, _ ->
                    setText(numText(minor / 100.0))
                }
            }
        }
        val day = field("", (existing?.dayOfMonth ?: 1).toString(), numeric = true)
        val monthField = field("", (existing?.monthOfYear ?: 1).toString(), numeric = true)
        val weekdayField = field("", (existing?.weekday ?: 1).toString(), numeric = true)
        val count = field("", (existing?.totalCount ?: 0).toString(), numeric = true)

        val dayLabel = ctx.txt(L.t("recurring_day"), TypeRole.LabelLarge.size, c.onSurfaceVariant, medium = true)
        val dayBox = labeledWith(dayLabel, day)
        val monthBox = labeled(L.t("recurring_month_of_year"), monthField)
        val weekdayBox = labeled(L.t("recurring_weekday"), weekdayField)
        val freqLabel = ctx.txt("", TypeRole.TitleSmall.size, c.onSurface, heavy = true)
        val workdayHint = ctx.txt(L.t("recurring_workday_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
            setPadding(dp(Space.xs), dp(Space.xs), dp(Space.xs), 0)
            visibility = View.GONE
        }

        // 频率切换时，进出场的字段一次性走 spatial / effects 弹簧（尊重 Motion.enabled）。
        val fieldMotion = HashMap<View, ValueAnimator?>()
        fun setShown(v: View, shown: Boolean, animate: Boolean) {
            fieldMotion.remove(v)?.cancel()
            if (!shown) {
                v.visibility = View.GONE
                v.alpha = 1f
                v.translationY = 0f
                return
            }
            val wasShown = v.visibility == View.VISIBLE
            v.visibility = View.VISIBLE
            if (animate && !wasShown && Motion.enabled(ctx)) {
                v.alpha = 0f
                v.translationY = -ctx.dpf(Space.s)
                fieldMotion[v] = MotionSpec.runSprings(
                    ctx,
                    spatial = M3ESpring.expressiveFastSpatial,
                    effects = M3ESpring.expressiveFastEffects
                ) { sp, ef ->
                    v.alpha = ef
                    v.translationY = -ctx.dpf(Space.s) * (1f - sp)
                }
            } else {
                v.alpha = 1f
                v.translationY = 0f
            }
        }

        fun refreshFreq(animate: Boolean = false) {
            freqLabel.text = when (freq) {
                Recurring.WEEKLY -> L.t("recurring_weekly")
                Recurring.BIWEEKLY -> L.t("recurring_biweekly")
                Recurring.WEEKDAY -> L.t("recurring_workday")
                Recurring.YEARLY -> L.t("recurring_yearly")
                else -> L.t("recurring_monthly")
            }
            val needsWeekday = freq == Recurring.WEEKLY || freq == Recurring.BIWEEKLY
            setShown(monthBox, freq == Recurring.YEARLY, animate)
            setShown(weekdayBox, needsWeekday, animate)
            // 按工作日不需要填日期（每周一至周五自动排）
            setShown(dayBox, !(needsWeekday || freq == Recurring.WEEKDAY), animate)
            dayLabel.text =
                if (freq == Recurring.YEARLY) L.t("recurring_day_short") else L.t("recurring_day")
            // 按工作日会跳过法定节假日、并把调休上班日算作工作日
            setShown(workdayHint, freq == Recurring.WEEKDAY, animate)
        }

        inputs.addView(labeled(L.t("recurring_name"), name), LinearLayout.LayoutParams(MATCH, WRAP))
        inputs.addView(workdayHint, LinearLayout.LayoutParams(MATCH, WRAP))
        inputs.addView(labeledWith(amountLabel, amount), LinearLayout.LayoutParams(MATCH, WRAP))
        inputs.addView(
            pickerRow(
                L.t("recurring_freq"), freqLabel,
                listOf(
                    L.t("recurring_monthly"), L.t("recurring_weekly"),
                    L.t("recurring_biweekly"), L.t("recurring_workday"), L.t("recurring_yearly")
                )
            ) { i ->
                freq = when (i) {
                    1 -> Recurring.WEEKLY
                    2 -> Recurring.BIWEEKLY
                    3 -> Recurring.WEEKDAY
                    4 -> Recurring.YEARLY
                    else -> Recurring.MONTHLY
                }
                refreshFreq(animate = true)
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
        )
        inputs.addView(monthBox, LinearLayout.LayoutParams(MATCH, WRAP))
        inputs.addView(dayBox, LinearLayout.LayoutParams(MATCH, WRAP))
        inputs.addView(weekdayBox, LinearLayout.LayoutParams(MATCH, WRAP))
        inputs.addView(labeled(L.t("recurring_count"), count), LinearLayout.LayoutParams(MATCH, WRAP))
        refreshFreq()

        val catLabel = ctx.txt("", TypeRole.TitleSmall.size, c.onSurface, heavy = true)
        val accLabel = ctx.txt("", TypeRole.TitleSmall.size, c.onSurface, heavy = true)
        fun refresh() {
            val am = store.accountMap()
            val acc = am[accId]
            val cur = acc?.currency?.trim()?.uppercase()?.ifBlank { store.currency } ?: store.currency
            catLabel.text = am[catId]?.let { categoryPathLabel(it, all) } ?: "—"
            accLabel.text = acc?.let { accountLabel(it) + " · " + cur } ?: "—"
            amountLabel.text = L.t("amount") + " · " + cur
        }
        refresh()
        inputs.addView(
            pickerRow(L.t("category"), catLabel, expenses.map { categoryPathLabel(it, all) }) { i ->
                catId = expenses[i].id
                refresh()
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
        )
        inputs.addView(
            pickerRow(L.t("account"), accLabel, balances.map {
                accountLabel(it) + " · " + (it.currency.trim().uppercase().ifBlank { store.currency })
            }) { i ->
                accId = balances[i].id
                refresh()
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
        )

        MdDialog(act, c)
            .title(L.t("recurring"))
            .body(L.t("recurring_form_hint"))
            // 全屏：金额要弹内置键盘，而面板必须挂在对话框自己的窗口里才盖得住
            .fullscreen()
            .content(inputs)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                val minor = Math.round((amount.text.toString().trim().toDoubleOrNull() ?: 0.0) * 100.0)
                val dayOfMonth = day.text.toString().trim().toIntOrNull()?.coerceIn(1, 28) ?: 1
                val monthOfYear = monthField.text.toString().trim().toIntOrNull()?.coerceIn(1, 12) ?: 1
                val weekday = weekdayField.text.toString().trim().toIntOrNull()?.coerceIn(1, 7) ?: 1
                val total = count.text.toString().trim().toIntOrNull() ?: 0
                // 名称为空就用科目名，少一个必填项
                val title = name.text.toString().trim()
                    .ifEmpty { store.accountMap()[catId]?.let { accountLabel(it) } ?: L.t("recurring") }
                if (minor > 0L && catId != 0L && accId != 0L) {
                    // 排期没变就保留原来的下次到期日，避免编辑一次把已记的期数重置
                    val sameSchedule = existing != null && existing.freq == freq &&
                        existing.dayOfMonth == dayOfMonth && existing.monthOfYear == monthOfYear &&
                        existing.weekday == weekday
                    val next = if (sameSchedule) {
                        existing.nextDate
                    } else {
                        Recurring.firstDue(LocalDate.now(), freq, dayOfMonth, monthOfYear, weekday).toString()
                    }
                    val rule = RecurringRule(
                        id = existing?.id ?: 0L,
                        name = title,
                        categoryId = catId,
                        accountId = accId,
                        amountMinor = minor,
                        memo = title,
                        freq = freq,
                        dayOfMonth = dayOfMonth,
                        monthOfYear = monthOfYear,
                        weekday = weekday,
                        totalCount = if (total > 0) total else 0,
                        doneCount = existing?.doneCount ?: 0,
                        nextDate = next,
                        active = existing?.active ?: true
                    )
                    if (existing == null) store.addRule(rule) else store.updateRule(rule)
                    onReload()
                }
            }
            .show()
    }

    /** 一行「标签 + 当前值」，点了弹出 picker。全圆角 surfaceContainerHigh，与 filled field 同一语言。 */
    private fun pickerRow(
        label: String,
        valueView: TextView,
        options: List<String>,
        onPick: (Int) -> Unit
    ): LinearLayout {
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.textField)
            setPadding(dp(Space.l), 0, dp(Space.m), 0)
            isClickable = true
            background = ctx.rippleBg(c.surfaceContainerHigh, Shape.FULL, withAlpha(c.onSurface, StateLayer.PRESSED))
            setOnClickListener {
                MdDialog(act, c)
                    .title(label)
                    .items(options, -1) { i -> onPick(i) }
                    .negative(L.t("cancel"))
                    .show()
            }
            with(Components) { pressScale(0.985f) }
        }
        r.addView(
            ctx.txt(label, TypeRole.LabelLarge.size, c.onSurfaceVariant, medium = true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        r.addView(valueView)
        r.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.ic_chevron_right)
                setColorFilter(c.onSurfaceVariant)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall)).apply { leftMargin = dp(Space.xs) }
        )
        return r
    }

    /** 小标签 + 输入框（数字框必填默认值，光靠 hint 看不出填的是什么）。 */
    private fun labeled(label: String, fieldView: EditText): LinearLayout =
        labeledWith(ctx.txt(label, TypeRole.LabelLarge.size, c.onSurfaceVariant, medium = true), fieldView)

    /** 同上，但标签由调用方持有，频率切换时要改字。 */
    private fun labeledWith(labelView: TextView, fieldView: EditText): LinearLayout {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(Space.m), 0, 0)
        }
        box.addView(labelView.apply { setPadding(dp(Space.xs), 0, 0, dp(Space.xs)) })
        box.addView(fieldView, LinearLayout.LayoutParams(MATCH, WRAP))
        return box
    }

    /** M3E 全圆角 filled field（FULL / 28dp，surfaceContainerHigh），聚焦时换 surfaceContainerHighest + primary 描边。 */
    private fun field(hint: String, initial: String, numeric: Boolean = false): EditText =
        EditText(ctx).apply {
            setText(initial)
            this.hint = hint
            inputType = if (numeric) {
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            } else {
                InputType.TYPE_CLASS_TEXT
            }
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeRole.BodyLarge.size)
            typeface = Font.of(ctx, if (numeric) 500 else 400)
            setTextColor(c.onSurface)
            setHintTextColor(withAlpha(c.onSurfaceVariant, 0.6f))
            background = ctx.roundBg(c.surfaceContainerHigh, Shape.FULL)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Space.l), 0, dp(Space.l), 0)
            includeFontPadding = false
            setSingleLine(true)
            // setSingleLine(true) → setLines(1) 会重置 minHeight；必须在之后设回 56dp。
            minHeight = dp(Size.textField)
            defaultFocusHighlightEnabled = false
            setOnFocusChangeListener { _, focused ->
                background = if (focused) {
                    ctx.roundBg(c.surfaceContainerHighest, Shape.FULL, c.primary)
                } else {
                    ctx.roundBg(c.surfaceContainerHigh, Shape.FULL)
                }
            }
        }

    private companion object {
        const val STAGGER_STEP_MS = 24L
        const val STAGGER_CAP_MS = 180L
        const val ENTRANCE_CAP = 8
    }
}
