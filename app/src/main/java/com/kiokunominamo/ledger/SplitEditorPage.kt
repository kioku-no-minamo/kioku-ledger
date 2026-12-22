package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.YearMonth
import java.util.Locale

/**
 * 多腿 / 拆分凭证编辑器（3.62）。
 *
 * 入口藏在单腿表单的「更多 → 拆分为多腿」，默认日常记账仍是原来的两步表单，不增加复杂度。
 * 进入后：
 *  - 每条腿 = 科目 / 账户 + 金额 + 借 / 贷；外币腿（账户币种 != 本位币）额外有原币金额与汇率；
 *  - 动态加行 / 删行；借方合计与贷方合计实时计算，`借方 == 贷方` 才能保存；
 *  - 顶部 hero 显示借方合计、贷方合计与状态；行下方另有一枚状态横幅，编辑时不用滚回顶部；
 *  - 保存走 [SplitLedger.buildEntry] → `Ledger.validate`，编辑已有凭证时保留原 id。
 *
 * 不复用单腿表单的内置金额键盘：金额行点开 [AmountPad] 输入，备注 / 汇率等用系统输入法。
 */
internal class SplitEditorPage(private val act: MainActivity) {

    private var scrollView: ScrollView? = null
    private var legsCol: LinearLayout? = null
    private var heroTotal: TextView? = null
    private var heroCredit: TextView? = null
    private var statusPill: TextView? = null
    private var banner: TextView? = null
    private var saveButton: LinearLayout? = null
    private var backSingleButton: LinearLayout? = null

    private var accountsMap: Map<Long, Account> = emptyMap()
    private var balances: Map<Long, Long> = emptyMap()
    private var baseCurrency: String = BASE_DEFAULT

    fun build(): View {
        accountsMap = act.store.accountMap()
        balances = act.store.balances()
        baseCurrency = act.store.baseCurrency
        return act.run {
            val (sv, col) = pageScroll()
            scrollView = sv
            editor.attachEditorScroll(sv)

            // ---------------- 顶栏 ----------------
            val head = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val back = ImageView(this).apply {
                setImageResource(R.drawable.ic_back)
                setColorFilter(c.onSurface)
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
                txt(L.t("split_entry"), TypeRole.TitleLarge.size, c.onSurface, heavy = true)
                    .apply { setPadding(dp(Space.m), 0, 0, 0) },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            col.addView(head)

            // ---------------- Hero：借贷合计 + 实时状态 ----------------
            val hero = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundBgCorners(
                    c.primaryContainer,
                    floatArrayOf(Shape.XXL, Shape.XXL, Shape.L, Shape.XXL)
                )
                clipToOutline = true
                setPadding(dp(Space.xl), dp(Space.l), dp(Space.xl), dp(Space.l))
            }
            val heroTop = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            heroTop.addView(
                txt(L.t("split_summary"), TypeRole.LabelLarge.size, c.onPrimaryContainer, heavy = true),
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            val pill = txt("", TypeRole.LabelMedium.size, c.onPrimaryContainer, medium = true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(Space.m), dp(Space.xs), dp(Space.m), dp(Space.xs))
            }
            statusPill = pill
            heroTop.addView(pill, LinearLayout.LayoutParams(WRAP, WRAP))
            hero.addView(heroTop, LinearLayout.LayoutParams(MATCH, WRAP))
            hero.addView(
                txt(L.t("report_debit"), TypeRole.LabelMedium.size,
                    withAlpha(c.onPrimaryContainer, 0.8f), medium = true),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
            )
            val total = autoAmountTxt("", TypeRole.DisplaySmall, 22f, c.onPrimaryContainer)
            heroTotal = total
            hero.addView(
                total,
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xxs) }
            )
            val credit = txt("", TypeRole.BodyMedium.size,
                withAlpha(c.onPrimaryContainer, 0.82f), medium = true)
            heroCredit = credit
            hero.addView(
                credit,
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
            )
            col.addView(hero, lpw(top = Space.m))

            // ---------------- 分录 ----------------
            col.addView(sectionHeader(L.t("split_legs")), lpw(top = Space.xl))
            col.addView(
                txt(L.t("split_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant)
                    .apply { setLineSpacing(0f, 1.15f) },
                lpw(top = Space.xs)
            )
            legsCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(legsCol, lpw(top = Space.m))

            val add = with(Components) {
                m3Button(L.t("split_add_leg"), Components.ButtonStyle.TONAL, c, R.drawable.ic_add) { addLeg() }
            }
            col.addView(
                add,
                LinearLayout.LayoutParams(MATCH, dp(Size.touchMin)).apply { topMargin = dp(Space.m) }
            )

            // 行下方的实时校验横幅：编辑下方行时不用滚回顶部看 hero。
            val b = txt("", TypeRole.BodyMedium.size, c.onSurface, medium = true).apply {
                setPadding(dp(Space.l), dp(Space.m), dp(Space.l), dp(Space.m))
                maxLines = 3
            }
            banner = b
            col.addView(
                b,
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) }
            )

            // 能无损回填单腿表单时，才给「切回单腿」；复杂多腿凭证不提供（避免静默丢腿）。
            val backSingle = with(Components) {
                m3Button(L.t("split_back_single"), Components.ButtonStyle.TEXT, c) { backToSingle() }
            }
            backSingleButton = backSingle
            backSingle.visibility = View.GONE
            col.addView(
                backSingle,
                LinearLayout.LayoutParams(MATCH, dp(Size.touchMin)).apply { topMargin = dp(Space.xs) }
            )

            // ---------------- 日期 · 时刻 ----------------
            col.addView(sectionHeader(L.t("date") + " · " + L.t("time")), lpw(top = Space.xl))
            val whenCard = groupCard()
            val dv = rowValue(L.dayLabel(draftDate), c.onSurface)
            dateValue = dv
            whenCard.addView(insetRow(L.t("date"), dv) { editor.pickDate() })
            whenCard.addView(rowGap())
            val tv = rowValue(editor.timeLabel(), if (draftTime.isEmpty()) c.onSurfaceVariant else c.onSurface)
            timeValue = tv
            whenCard.addView(insetRow(L.t("time"), tv) { editor.pickTime() })
            col.addView(whenCard, lpw(top = Space.s))

            // ---------------- 维度（全局，挂到所有损益腿） ----------------
            col.addView(sectionHeader(L.t("dimensions")), lpw(top = Space.xl))
            val dimCard = groupCard()
            dimCard.addView(editor.dimensionRow(L.t("project"), editor.dimensionName(true)) {
                editor.askDimension(true)
            })
            dimCard.addView(rowGap())
            dimCard.addView(editor.dimensionRow(L.t("merchant"), editor.dimensionName(false)) {
                editor.askDimension(false)
            })
            dimCard.addView(rowGap())
            dimCard.addView(editor.dimensionRow(L.t("tags"), editor.tagDraftLabel()) { editor.askTags() })
            col.addView(dimCard, lpw(top = Space.s))

            // ---------------- 备注（系统输入法） ----------------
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
                    override fun afterTextChanged(s: Editable?) { draftNote = s?.toString() ?: "" }
                })
            }
            col.addView(note, lpw(top = Space.s))
            col.addView(
                ToggleRow(
                    this, c, L.t("not_in_budget"), L.t("not_in_budget_hint"), draftNotInBudget
                ) { v -> draftNotInBudget = v },
                lpw(top = Space.s)
            )

            // ---------------- 保存 / 删除 ----------------
            val save = with(Components) {
                m3Button(L.t("save"), Components.ButtonStyle.FILLED, c, R.drawable.ic_check) { save() }
            }
            saveButton = save
            col.addView(
                save,
                LinearLayout.LayoutParams(MATCH, dp(Size.touchMin)).apply { topMargin = dp(Space.xl) }
            )
            if (editId >= 0) {
                val del = with(Components) {
                    m3Button(L.t("delete"), Components.ButtonStyle.TEXT, c, R.drawable.ui_delete) {
                        dialogs.confirmDeleteById(editId)
                    }
                }
                del.background = rippleBg(0x00000000, Shape.FULL, withAlpha(c.error, StateLayer.PRESSED))
                for (i in 0 until del.childCount) {
                    when (val child = del.getChildAt(i)) {
                        is ImageView -> child.setColorFilter(c.error)
                        is TextView -> child.setTextColor(c.error)
                    }
                }
                col.addView(
                    del,
                    LinearLayout.LayoutParams(MATCH, dp(Size.touchMin)).apply { topMargin = dp(Space.xs) }
                )
            }

            refresh()
            sv
        }
    }

    // ---------------------------------------------------------------- 行渲染

    private fun renderLegs() = act.run {
        val col = legsCol ?: return@run
        col.removeAllViews()
        val legs = draftLegs
        legs.forEachIndexed { i, leg ->
            col.addView(
                legCard(i, leg),
                LinearLayout.LayoutParams(MATCH, WRAP).apply {
                    topMargin = dp(if (i == 0) 0f else Space.s)
                }
            )
        }
    }

    private fun legCard(index: Int, leg: SplitLeg): LinearLayout = act.run {
        val a = accountsMap[leg.accountId]
        val cur = SplitLedger.currencyOf(leg, a, baseCurrency)
        val card = groupCard()

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.touchMin)
        }
        head.addView(
            txt(String.format(L.t("split_leg_n"), index + 1),
                TypeRole.TitleSmall.size, c.onSurfaceVariant, medium = true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        if (draftLegs.size > 2) {
            val rm = iconButton(R.drawable.ic_close, tint = c.onSurfaceVariant) { removeLeg(index) }
            rm.contentDescription = L.t("split_remove")
            head.addView(rm, LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin)))
        }
        card.addView(head, LinearLayout.LayoutParams(MATCH, WRAP))

        // 科目 / 账户
        val accText = if (a == null) L.t("split_pick_account")
        else accountLabel(a) + " · " + typeLabel(natureOf(a))
        card.addView(
            pickerRow(L.t("split_account"), accText, if (a == null) c.onSurfaceVariant else c.onSurface) {
                pickAccount(index)
            },
            lpw(top = Space.xs)
        )

        // 金额（该腿币种）
        val amountColor = if (leg.amountMinor > 0L) c.onSurface else c.onSurfaceVariant
        card.addView(
            pickerRow(
                L.t("amount") + " · " + cur,
                Currencies.format(leg.amountMinor, cur, L.moneyLocale()),
                amountColor
            ) { pickAmount(index) },
            lpw(top = Space.s)
        )

        // 外币：本位币参考 / 缺汇率提示
        if (cur != baseCurrency && a != null) {
            val baseMinor = SplitLedger.baseMinor(leg, a, baseCurrency)
            if (leg.amountMinor > 0L) {
                val hint = if (baseMinor == null) {
                    L.t("rate_required")
                } else {
                    String.format(L.t("approx_base"), moneyText(baseMinor, store.currency))
                }
                card.addView(
                    txt(hint, TypeRole.BodySmall.size,
                        if (baseMinor == null) c.error else c.onSurfaceVariant)
                        .apply { setPadding(dp(Space.xs), dp(Space.xs), 0, 0) },
                    lpw(top = Space.xs)
                )
            }
        }

        // 借 / 贷
        val segment = with(Components) {
            m3ConnectedButtonGroup(
                listOf(L.t("split_debit"), L.t("split_credit")),
                if (leg.debit) 0 else 1,
                c
            ) { i -> updateLeg(index, leg.copy(debit = i == 0)) }
        }
        card.addView(segment, lpw(top = Space.s))

        // 外币腿的汇率（每腿各自一份，才能表达汇兑损益的账面汇率）
        if (cur != baseCurrency) {
            val symCur = Currencies.symbol(cur)
            val symBase = Currencies.symbol(baseCurrency)
            val rateText = if (leg.rateMicro > 0L) {
                String.format(L.t("rate_text"), symCur, formatRate(leg.rateMicro), symBase)
            } else {
                String.format(L.t("rate_unset"), symCur, symBase)
            }
            card.addView(
                pickerRow(L.t("rate_label"), rateText,
                    if (leg.rateMicro > 0L) c.onSurface else c.error) { pickRate(index) },
                lpw(top = Space.s)
            )
        }
        card
    }

    private fun formatRate(micro: Long): String {
        val s = String.format(Locale.US, "%.6f", micro / 1_000_000.0)
        return s.trimEnd('0').trimEnd('.')
    }

    private fun typeLabel(t: AccType): String = when (t) {
        AccType.EXPENSE -> L.t("expense")
        AccType.INCOME -> L.t("income")
        AccType.ASSET -> L.t("asset")
        AccType.LIABILITY -> L.t("liability")
        AccType.EQUITY -> L.t("equity")
    }

    /** 账户此刻在报表上的性质：信用卡欠款为负债、溢缴为资产。 */
    private fun natureOf(a: Account): AccType =
        a.statementType(balances[a.id] ?: 0L) ?: a.ledgerType

    // ---------------------------------------------------------------- 编辑动作

    private fun updateLeg(index: Int, leg: SplitLeg) {
        val list = act.draftLegs.toMutableList()
        if (index !in list.indices) return
        list[index] = leg
        act.draftLegs = list
        refresh()
    }

    private fun addLeg() {
        val list = act.draftLegs.toMutableList()
        list.add(SplitLeg())
        act.draftLegs = list
        refresh()
        legsCol?.post {
            val last = legsCol?.getChildAt((legsCol?.childCount ?: 0) - 1)
            if (last != null) {
                val sv = scrollView
                val y = (legsCol?.top ?: 0) + last.top - act.dp(Size.touchMin)
                sv?.smoothScrollTo(0, maxOf(0, y))
            }
        }
    }

    private fun removeLeg(index: Int) {
        if (act.draftLegs.size <= 2) return
        act.draftLegs = act.draftLegs.filterIndexed { i, _ -> i != index }
        refresh()
    }

    private fun pickAccount(index: Int) = act.run {
        val old = draftLegs.getOrNull(index) ?: return@run
        val order = listOf(AccType.ASSET, AccType.LIABILITY, AccType.EQUITY, AccType.INCOME, AccType.EXPENSE)
        val all = store.accounts()
            .filter { it.leaf && (!it.archived || it.id == old.accountId) }
            .sortedWith(compareBy({ order.indexOf(natureOf(it)) }, { it.sortOrder }, { it.name }))
        val labels = all.map { accountLabel(it) + " · " + typeLabel(natureOf(it)) }
        val selected = all.indexOfFirst { it.id == old.accountId }
        MdDialog(this, c)
            .title(L.t("split_choose_account"))
            .items(labels, selected) { i ->
                val a = all.getOrNull(i) ?: return@items
                val oldCur = SplitLedger.currencyOf(old, accountsMap[old.accountId], baseCurrency)
                val newCur = a.currency.trim().uppercase(Locale.ROOT)
                val rate = when {
                    newCur == baseCurrency -> MICRO
                    newCur == oldCur && old.rateMicro > 0L -> old.rateMicro
                    else -> store.rateOf(newCur) ?: 0L
                }
                updateLeg(index, old.copy(accountId = a.id, currency = newCur, rateMicro = rate))
            }
            .negative(L.t("cancel"))
            .show()
    }

    private fun pickAmount(index: Int) = act.run {
        val leg = draftLegs.getOrNull(index) ?: return@run
        val a = accountsMap[leg.accountId]
        val cur = SplitLedger.currencyOf(leg, a, baseCurrency)
        val title = String.format(L.t("split_leg_n"), index + 1) + " · " + L.t("amount")
        AmountPad.show(this, c, Currencies.symbol(cur), title, leg.amountMinor) { minor, _ ->
            updateLeg(index, leg.copy(amountMinor = minor))
        }
    }

    private fun pickRate(index: Int) = act.run {
        val leg = draftLegs.getOrNull(index) ?: return@run
        val a = accountsMap[leg.accountId]
        val cur = SplitLedger.currencyOf(leg, a, baseCurrency)
        val symCur = Currencies.symbol(cur)
        val symBase = Currencies.symbol(baseCurrency)
        val initial = if (leg.rateMicro > 0L) formatRate(leg.rateMicro) else ""
        val input = dialogs.fieldInput(initial, numeric = true, hint = "7.1000")
        fun parse(): Double? = input.text.toString().trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
        MdDialog(this, c)
            .title("1 $symCur = ? $symBase")
            .content(input)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                val v = parse() ?: return@positive
                updateLeg(index, leg.copy(rateMicro = Math.round(v * 1_000_000.0)))
            }
            .positiveGuard {
                val ok = parse() != null
                if (!ok) toast(L.t("rate_required"))
                ok
            }
            .show()
        input.post {
            input.requestFocus()
            input.setSelection(input.text.length)
        }
    }

    // ---------------------------------------------------------------- 校验 / 状态

    private fun currentCheck(): SplitCheck =
        SplitLedger.check(act.draftLegs, accountsMap, baseCurrency)

    private fun problemText(ck: SplitCheck): String = when (ck.problem) {
        SplitProblem.TOO_FEW -> L.t("split_need_two")
        SplitProblem.NO_ACCOUNT, SplitProblem.BAD_ACCOUNT -> L.t("split_need_account")
        SplitProblem.ZERO_AMOUNT -> L.t("split_need_amount")
        SplitProblem.RATE_REQUIRED -> L.t("rate_required")
        SplitProblem.UNBALANCED ->
            String.format(L.t("split_unbalanced"), moneyText(kotlin.math.abs(ck.diffMinor), act.store.currency))
        SplitProblem.OK -> L.t("split_balanced")
    }

    private fun refresh() = act.run {
        val ck = currentCheck()
        heroTotal?.text = moneyText(ck.debitMinor, store.currency)
        heroCredit?.text = L.t("report_credit") + "  " + moneyText(ck.creditMinor, store.currency)

        val pillText: String
        val pillBg: Int
        val pillFg: Int
        when (ck.problem) {
            SplitProblem.OK -> {
                pillText = L.t("split_balanced"); pillBg = c.tertiaryContainer; pillFg = c.onTertiaryContainer
            }
            SplitProblem.UNBALANCED -> {
                pillText = L.t("split_unbalanced_short"); pillBg = c.errorContainer; pillFg = c.onErrorContainer
            }
            else -> {
                pillText = L.t("split_incomplete")
                pillBg = withAlpha(c.onPrimaryContainer, 0.14f); pillFg = c.onPrimaryContainer
            }
        }
        statusPill?.apply {
            text = pillText
            setTextColor(pillFg)
            background = roundBg(pillBg, Shape.FULL)
        }

        val bannerBg: Int
        val bannerFg: Int
        when (ck.problem) {
            SplitProblem.OK -> { bannerBg = c.tertiaryContainer; bannerFg = c.onTertiaryContainer }
            SplitProblem.UNBALANCED -> { bannerBg = c.errorContainer; bannerFg = c.onErrorContainer }
            else -> { bannerBg = c.surfaceContainerHigh; bannerFg = c.onSurfaceVariant }
        }
        banner?.apply {
            text = if (ck.ok) "✓ " + L.t("split_balanced") else problemText(ck)
            setTextColor(bannerFg)
            background = roundBg(bannerBg, Shape.L)
        }

        val canSave = ck.ok
        saveButton?.apply {
            isEnabled = canSave
            isClickable = canSave
            alpha = if (canSave) 1f else 0.38f
        }
        backSingleButton?.visibility = if (canConvertToSingle(ck)) View.VISIBLE else View.GONE
        renderLegs()
    }

    private fun canConvertToSingle(ck: SplitCheck): Boolean {
        if (!ck.ok) return false
        val built = SplitLedger.buildEntry(
            act.draftLegs, accountsMap, baseCurrency, act.draftDate.toString(), act.draftNote.trim()
        ) ?: return false
        return SplitLedger.simpleDraft(built, accountsMap, baseCurrency) != null
    }

    private fun backToSingle() {
        val ck = currentCheck()
        if (!ck.ok) return
        val built = SplitLedger.buildEntry(
            act.draftLegs, accountsMap, baseCurrency, act.draftDate.toString(), act.draftNote.trim()
        ) ?: return
        val sd = SplitLedger.simpleDraft(built, accountsMap, baseCurrency) ?: return
        act.draftSplit = false
        act.draftLegs = emptyList()
        act.draftIncome = sd.income
        act.draftTransfer = sd.transfer
        if (sd.transfer) {
            act.draftAccountId = sd.accountId
            act.draftToAccountId = sd.toAccountId
        } else {
            act.draftCatId = sd.categoryId
            act.draftAccountId = sd.accountId
        }
        act.amountText = Calc.format(sd.amountMinor / 100.0)
        act.draftRateMicro = sd.rateMicro
        act.showPage(3, PageAnim.NONE)
    }

    // ---------------------------------------------------------------- 保存

    fun save() = act.run {
        val ck = currentCheck()
        if (!ck.ok) {
            toast(problemText(ck))
            return@run
        }
        val built0 = SplitLedger.buildEntry(
            act.draftLegs, accountsMap, baseCurrency,
            draftDate.toString(), draftNote.trim(),
            draftProjectId, draftMerchantId, draftTime,
            draftDiscount, draftDiscountNote
        )
        val built = built0?.copy(notInBudget = draftNotInBudget)
        if (built == null || Ledger.validate(built, accountsMap) != null) {
            toast(L.t("invalid_amount"))
            return@run
        }
        val now = System.currentTimeMillis()
        val withId = if (editId >= 0) {
            built.copy(
                id = editId,
                updatedAt = now,
                baseCurrency = store.db.entry(editId)?.baseCurrency ?: built.baseCurrency
            )
        } else {
            built.copy(updatedAt = now)
        }
        val entryId = if (editId >= 0) {
            store.db.updateEntry(withId)
            editId
        } else {
            store.addEntry(withId)
        }
        if (entryId > 0) store.setEntryTags(entryId, draftTagIds.toList())
        toast(L.t("saved"))

        amountText = ""
        draftNote = ""
        draftTime = ""
        draftProjectId = null
        draftMerchantId = null
        draftTagIds.clear()
        draftDiscount = 0L
        draftDiscountNote = ""
        draftNotInBudget = false
        draftSplit = false
        draftLegs = emptyList()
        draftTransfer = false
        editId = -1L
        editorOpen = false
        val returnPage = editorReturnPage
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

    // ---------------------------------------------------------------- 表单小件

    private fun groupCard(): LinearLayout = with(Components) { act.m3Card(act.c.surfaceContainerLow) }

    private fun sectionHeader(title: String): LinearLayout = with(Components) {
        act.m3SectionHeader(title, "", act.c)
    }

    private fun rowValue(text: String, color: Int): TextView = act.run {
        txt(text, TypeRole.BodyLarge.size, color, medium = true).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
    }

    private fun rowGap(): View = act.run {
        View(this).apply { layoutParams = LinearLayout.LayoutParams(MATCH, dp(Space.s)) }
    }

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

    private fun pickerRow(
        label: String,
        value: String,
        valueColor: Int,
        onClick: () -> Unit
    ): LinearLayout = act.run {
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
            txt(label, TypeRole.BodyMedium.size, c.onSurfaceVariant).apply { maxLines = 1 },
            LinearLayout.LayoutParams(WRAP, WRAP)
        )
        row.addView(
            txt(value, TypeRole.BodyLarge.size, valueColor, medium = true).apply {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            },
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

    companion object {
        private const val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
        private const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT

        /**
         * 从当前单腿草稿生成多腿草稿。金额为 0 / 缺汇率时仍保留账户与金额，由多腿页实时提示补全。
         * 金额按该账户币种输入（与 hero 的币种口径一致）。
         */
        fun seedFromSimple(act: MainActivity): List<SplitLeg> {
            val base = act.store.baseCurrency
            val accounts = act.store.accountMap()
            val minor = Calc.eval(act.amountText)?.let { Math.round(Math.abs(it) * 100.0) } ?: 0L
            if (act.draftTransfer) {
                val from = accounts[act.draftAccountId]
                val to = accounts[act.draftToAccountId]
                if (from == null || to == null) {
                    return listOf(SplitLeg(0, 0, true), SplitLeg(0, 0, false))
                }
                val fromCur = from.currency.trim().uppercase(Locale.ROOT)
                val toCur = to.currency.trim().uppercase(Locale.ROOT)
                val fromForeign = fromCur != base
                val toForeign = toCur != base
                val rate = when {
                    fromForeign && toForeign && fromCur != toCur -> MICRO
                    fromForeign -> if (act.draftRateMicro > 0L) act.draftRateMicro else (act.store.rateOf(fromCur) ?: MICRO)
                    toForeign -> if (act.draftRateMicro > 0L) act.draftRateMicro else (act.store.rateOf(toCur) ?: MICRO)
                    else -> MICRO
                }
                return when {
                    fromForeign && toForeign && fromCur == toCur -> listOf(
                        SplitLeg(to.id, minor, true, toCur, rate),
                        SplitLeg(from.id, minor, false, fromCur, rate)
                    )
                    fromForeign && !toForeign -> {
                        val toBase = Ledger.baseOf(minor, rate)
                        listOf(
                            SplitLeg(to.id, toBase, true, base),
                            SplitLeg(from.id, minor, false, fromCur, rate)
                        )
                    }
                    !fromForeign && toForeign -> {
                        val toOrig = Ledger.origOf(minor, rate)
                        val toBase = Ledger.baseOf(toOrig, rate)
                        listOf(
                            SplitLeg(to.id, toOrig, true, toCur, rate),
                            SplitLeg(from.id, toBase, false, base)
                        )
                    }
                    !fromForeign && !toForeign -> listOf(
                        SplitLeg(to.id, minor, true, base),
                        SplitLeg(from.id, minor, false, base)
                    )
                    else -> {
                        // 两个不同外币：单腿转账本来就只有一个汇率，只能把转出腿记原币，
                        // 转入腿按折后的本位币落（与旧路径 transferFx(origIsFrom=true) 一致）。
                        val fromBase = if (rate > 0L) Ledger.baseOf(minor, rate) else 0L
                        listOf(
                            SplitLeg(to.id, fromBase, true, base),
                            SplitLeg(from.id, minor, false, fromCur, rate)
                        )
                    }
                }
            }
            val cat = accounts[act.draftCatId]
            val acc = accounts[act.draftAccountId]
            if (cat == null || acc == null) {
                return listOf(SplitLeg(0, 0, true), SplitLeg(0, 0, false))
            }
            val income = act.draftIncome
            val accCur = acc.currency.trim().uppercase(Locale.ROOT)
            val foreign = accCur != base
            val rate = if (foreign) {
                if (act.draftRateMicro > 0L) act.draftRateMicro else (act.store.rateOf(accCur) ?: 0L)
            } else {
                MICRO
            }
            val baseAmt = if (!foreign) minor else if (rate > 0L) Ledger.baseOf(minor, rate) else 0L
            val catLeg = SplitLeg(cat.id, baseAmt, !income, base)
            val accLeg = SplitLeg(acc.id, minor, income, if (foreign) accCur else base, rate)
            return if (income) listOf(accLeg, catLeg) else listOf(catLeg, accLeg)
        }
    }
}
