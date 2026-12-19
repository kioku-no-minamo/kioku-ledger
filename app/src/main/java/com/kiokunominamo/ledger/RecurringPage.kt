package com.kiokunominamo.ledger

import android.app.Activity
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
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

    private fun money(minor: Long): String = moneyText(minor, store.currency)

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
                if (inPane) dp(Space.xl) else ctx.pageBottomInsetPx()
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

        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainer, Shape.L)
            setPadding(dp(Space.m), dp(Space.s), dp(Space.m), dp(Space.s))
        }
        if (rules.isEmpty()) {
            box.addView(
                ctx.txt(L.t("recurring_empty"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                    setPadding(dp(Space.s), dp(Space.l), dp(Space.s), dp(Space.l))
                }
            )
        }
        for (r in rules) box.addView(row(r, accs))
        box.addView(
            ctx.txt("+ " + L.t("add"), TypeRole.BodyMedium.size, c.primary, true).apply {
                setPadding(dp(Space.s), dp(Space.l), dp(Space.s), dp(Space.l))
                isClickable = true
                setOnClickListener { askRule() }
            }, LinearLayout.LayoutParams(MATCH, WRAP)
        )
        col.addView(box, LinearLayout.LayoutParams(MATCH, WRAP))

        col.addView(
            ctx.txt(L.t("recurring_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setPadding(dp(Space.s), dp(Space.l), dp(Space.s), 0)
            }
        )
        return sv
    }

    private fun row(r: RecurringRule, accs: Map<Long, Account>): LinearLayout {
        val line = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ctx.rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
            setPadding(dp(Space.s), dp(Space.m), dp(Space.s), dp(Space.m))
            isClickable = true
            setOnClickListener { menu(r) }
        }
        val mid = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, dp(Space.s), 0)
        }
        mid.addView(ctx.txt(r.name, TypeRole.BodyMedium.size, if (r.active) c.onSurface else c.onSurfaceVariant, true))
        val cat = store.accountMap()[r.categoryId]?.let { accountLabel(it) } ?: "—"
        val when2 = scheduleText(r) + " · " + cat
        val progress = if (r.totalCount > 0) {
            " · " + r.doneCount + "/" + r.totalCount
        } else {
            " · " + L.t("recurring_forever")
        }
        mid.addView(ctx.txt(when2 + progress, TypeRole.BodySmall.size, c.onSurfaceVariant))
        line.addView(mid, LinearLayout.LayoutParams(0, WRAP, 1f))
        line.addView(ctx.txt(money(r.amountMinor), TypeRole.BodyMedium.size, c.onSurface, true))
        return line
    }

    /** 一句话描述周期：每月 N 日 / 每周周X / 每年 M 月 D 日。 */
    private fun scheduleText(r: RecurringRule): String = when (r.freq) {
        Recurring.WEEKLY -> L.t("recurring_weekly") + " " + weekdayName(r.weekday)
        Recurring.BIWEEKLY -> L.t("recurring_biweekly") + " " + weekdayName(r.weekday)
        Recurring.WEEKDAY -> L.t("recurring_workday")
        Recurring.YEARLY -> L.t("recurring_yearly") + " " + r.monthOfYear + " " +
            L.t("recurring_month_unit") + " " + r.dayOfMonth + " " + L.t("day")
        else -> L.t("recurring_monthly") + " " + r.dayOfMonth + " " + L.t("day")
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
        }
        var freq = existing?.freq ?: Recurring.MONTHLY
        val name = field(L.t("recurring_name"), existing?.name ?: "")
        // 金额字段改成只读，点击弹内置键盘面板（和其他金额输入一致）
        val amount = field(
            L.t("amount"),
            existing?.let { numText(it.amountMinor / 100.0) } ?: "",
            numeric = true
        ).apply {
            isFocusable = false
            isClickable = true
            setOnClickListener {
                val cur = text.toString().trim().toDoubleOrNull()?.let { Math.round(it * 100.0) } ?: 0L
                AmountPad.show(act, c, store.currency, L.t("amount"), cur) { minor, _ ->
                    setText(numText(minor / 100.0))
                }
            }
        }
        val day = field("", (existing?.dayOfMonth ?: 1).toString(), numeric = true)
        val monthField = field("", (existing?.monthOfYear ?: 1).toString(), numeric = true)
        val weekdayField = field("", (existing?.weekday ?: 1).toString(), numeric = true)
        val count = field("", (existing?.totalCount ?: 0).toString(), numeric = true)

        val dayLabel = ctx.txt(L.t("recurring_day"), TypeRole.BodySmall.size, c.onSurfaceVariant)
        val dayBox = labeledWith(dayLabel, day)
        val monthBox = labeled(L.t("recurring_month_of_year"), monthField)
        val weekdayBox = labeled(L.t("recurring_weekday"), weekdayField)
        val freqLabel = ctx.txt("", TypeRole.BodyMedium.size, c.onSurface)
        val workdayHint = ctx.txt(L.t("recurring_workday_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
            setPadding(dp(Space.xxs), dp(Space.xxs), dp(Space.xxs), dp(Space.xs))
            visibility = View.GONE
        }

        fun refreshFreq() {
            freqLabel.text = when (freq) {
                Recurring.WEEKLY -> L.t("recurring_weekly")
                Recurring.BIWEEKLY -> L.t("recurring_biweekly")
                Recurring.WEEKDAY -> L.t("recurring_workday")
                Recurring.YEARLY -> L.t("recurring_yearly")
                else -> L.t("recurring_monthly")
            }
            val needsWeekday = freq == Recurring.WEEKLY || freq == Recurring.BIWEEKLY
            monthBox.visibility = if (freq == Recurring.YEARLY) View.VISIBLE else View.GONE
            weekdayBox.visibility = if (needsWeekday) View.VISIBLE else View.GONE
            // 按工作日不需要填日期（每周一至周五自动排）
            dayBox.visibility = if (needsWeekday || freq == Recurring.WEEKDAY) View.GONE else View.VISIBLE
            dayLabel.text =
                if (freq == Recurring.YEARLY) L.t("recurring_day_short") else L.t("recurring_day")
            // 按工作日会跳过法定节假日、并把调休上班日算作工作日
            workdayHint.visibility = if (freq == Recurring.WEEKDAY) View.VISIBLE else View.GONE
        }

        inputs.addView(name, LinearLayout.LayoutParams(MATCH, dp(Size.fieldCompact)))
        inputs.addView(workdayHint, LinearLayout.LayoutParams(MATCH, WRAP))
        inputs.addView(amount, LinearLayout.LayoutParams(MATCH, dp(Size.fieldCompact)))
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
                refreshFreq()
            }
        )
        inputs.addView(monthBox)
        inputs.addView(dayBox)
        inputs.addView(weekdayBox)
        inputs.addView(labeled(L.t("recurring_count"), count))
        refreshFreq()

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
        val catLabel = ctx.txt("", TypeRole.BodyMedium.size, c.onSurface)
        val accLabel = ctx.txt("", TypeRole.BodyMedium.size, c.onSurface)
        fun refresh() {
            catLabel.text = store.accountMap()[catId]?.let { accountLabel(it) } ?: "—"
            accLabel.text = store.accountMap()[accId]?.let { accountLabel(it) } ?: "—"
        }
        refresh()
        inputs.addView(
            pickerRow(L.t("category"), catLabel, expenses.map { accountLabel(it) }) { i ->
                catId = expenses[i].id
                refresh()
            }
        )
        inputs.addView(
            pickerRow(L.t("account"), accLabel, balances.map { accountLabel(it) }) { i ->
                accId = balances[i].id
                refresh()
            }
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

    /** 一行「标签 + 当前值」，点了弹出 picker。 */
    private fun pickerRow(
        label: String,
        valueView: android.widget.TextView,
        options: List<String>,
        onPick: (Int) -> Unit
    ): LinearLayout {
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Space.xs), dp(Space.m), dp(Space.xs), dp(Space.m))
            isClickable = true
            background = ctx.rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
            setOnClickListener {
                MdDialog(act, c)
                    .title(label)
                    .items(options, -1) { i -> onPick(i) }
                    .negative(L.t("cancel"))
                    .show()
            }
        }
        r.addView(ctx.txt(label, TypeRole.BodyMedium.size, c.onSurfaceVariant), LinearLayout.LayoutParams(0, WRAP, 1f))
        r.addView(valueView)
        return r
    }

    /** 小标签 + 输入框（数字框必填默认值，光靠 hint 看不出填的是什么）。 */
    private fun labeled(label: String, fieldView: EditText): LinearLayout =
        labeledWith(ctx.txt(label, TypeRole.BodySmall.size, c.onSurfaceVariant), fieldView)

    /** 同上，但标签由调用方持有，频率切换时要改字。 */
    private fun labeledWith(labelView: android.widget.TextView, fieldView: EditText): LinearLayout {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(Space.s), 0, 0)
        }
        box.addView(labelView.apply { setPadding(dp(Space.xxs), 0, 0, dp(Space.xxs)) })
        box.addView(fieldView, LinearLayout.LayoutParams(MATCH, dp(Size.touchMin)))
        return box
    }

    private fun field(hint: String, initial: String, numeric: Boolean = false): EditText =
        EditText(ctx).apply {
            setText(initial)
            this.hint = hint
            inputType = if (numeric) {
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            } else {
                InputType.TYPE_CLASS_TEXT
            }
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Font.of(ctx, 400)
            setTextColor(c.onSurface)
            setHintTextColor(withAlpha(c.onSurfaceVariant, 0.6f))
            background = ctx.outlinedFieldBg(0x00000000, c.outline)
            setPadding(dp(Space.l), 0, dp(Space.l), 0)
            includeFontPadding = false
            setSingleLine(true)
        }
}
