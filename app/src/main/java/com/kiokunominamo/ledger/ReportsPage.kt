package com.kiokunominamo.ledger

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView

/**
 * 报表页：净资产 / 试算平衡 / 会计等式 / 账户余额。
 *
 * 只读——所有数字都来自 [Ledger] 的聚合，这一页同时也是「账本体检」：
 * 试算平衡（借方合计 = 贷方合计）与会计等式（资产 − 负债 = 权益 + 收支结余）
 * 任意一条不成立，就说明库里的数据坏了，不是显示问题。
 *
 * 金额一律按「自身正常方向为正」读：负债为正 = 欠钱，权益为正 = 期初投入。
 */
class ReportsPage(
    private val act: Activity,
    private val c: Colors,
    private val store: Store,
    private val onReload: () -> Unit = {},
    private val onVouchers: () -> Unit = {},
    /** 首页设的维度/标签筛选；报表里「账户余额」与「凭证流水」跟随它，全账口径的项目会标注。 */
    private val filters: List<DimFilter> = emptyList()
) {
    private val ctx = act as android.content.Context

    private fun dp(v: Float): Int = ctx.dp(v)

    private fun money(minor: Long): String = moneyText(minor, store.currency)

    fun build(inPane: Boolean = false): View {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            // 与账户页一致：顶部让出 112dp 的 AppBar，底部让出 FAB 与导航；
            // 在右栏面板里时不用让 AppBar，用面板自己的标题栏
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

        val accs = store.accounts()
        if (filters.isNotEmpty()) {
            col.addView(
                ctx.txt(String.format(L.t("filter_banner"), filters.joinToString(" + ") { it.label }), 12.5f, c.onSurfaceVariant)
                    .apply {
                        background = ctx.roundBg(withAlpha(c.secondaryContainer, 0.5f), Shape.S)
                        setPadding(dp(Space.l), dp(Space.m), dp(Space.l), dp(Space.m))
                    },
                LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.m) }
            )
        }
        val entries = store.visibleEntries()
        // 净资产 / 试算平衡 / 会计等式都是**全账口径（本位币）**，不跟随维度筛选。
        // 账户明细行改看**原币**：外币账户的余额本来就是"多少美元"，不是折算后的数。
        val bal = store.balances()
        val balOrig = store.balancesOrig()

        val assets = Ledger.typeTotal(accs, bal, AccType.ASSET)
        val liabilities = Ledger.typeTotal(accs, bal, AccType.LIABILITY)
        val equity = Ledger.typeTotal(accs, bal, AccType.EQUITY)
        val income = Ledger.typeTotal(accs, bal, AccType.INCOME)
        val expense = Ledger.typeTotal(accs, bal, AccType.EXPENSE)
        val net = assets - liabilities
        val surplus = income - expense
        val (debit, credit) = Ledger.trialBalance(accs, entries)

        // Hero：净资产。这一版没有资产负债表，净资产就是整本的结论。
        val hero = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.primaryContainer, Shape.XL)
            setPadding(dp(Space.xl), dp(Space.xl), dp(Space.xl), dp(Space.xl))
        }
        hero.addView(ctx.txt(L.t("net_assets"), TypeRole.BodyMedium.size, withAlpha(c.onPrimaryContainer, 0.78f), true))
        hero.addView(
            ctx.txt(money(net), TypeRole.DisplaySmall.size, c.onPrimaryContainer, heavy = true)
                .apply { setPadding(0, dp(Space.s), 0, 0) }
        )
        hero.addView(
            ctx.txt(L.t("report_formula"), TypeRole.BodySmall.size, withAlpha(c.onPrimaryContainer, 0.7f))
                .apply { setPadding(0, dp(Space.s), 0, 0) }
        )
        col.addView(hero, LinearLayout.LayoutParams(MATCH, WRAP))

        // 试算平衡：核对「每一笔都借贷相等」这条不变式
        // 宽屏（≥840dp）时和会计等式并排成两列：这两张卡都是「全账体检」，放一起对照更方便。
        val trialCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        section(trialCol, L.t("report_trial"))
        val trial = card(trialCol)
        row(trial, L.t("report_debit"), money(debit))
        row(trial, L.t("report_credit"), money(credit))
        row(trial, L.t("report_diff"), money(debit - credit), strong = true)
        divider(trial)
        status(trial, L.t(if (debit == credit) "report_balanced" else "report_unbalanced"), debit == credit)

        // 会计等式：资产 − 负债 = 权益 + 收支结余
        val eqCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        section(eqCol, L.t("report_equation"))
        val eq = card(eqCol)
        row(eq, L.t("report_assets"), money(assets))
        row(eq, L.t("report_liabilities"), money(liabilities))
        divider(eq)
        row(eq, L.t("report_income"), money(income))
        row(eq, L.t("report_expense"), money(expense))
        row(eq, L.t("report_surplus"), money(surplus), strong = true)
        divider(eq)
        row(eq, L.t("report_equity"), money(equity))
        row(eq, L.t("net_assets"), money(net), strong = true)
        status(eq, L.t(if (net == equity + surplus) "report_ok" else "report_bad"), net == equity + surplus)

        if (!inPane && ctx.isExpandedWindow()) {
            val pair = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            pair.addView(trialCol, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                rightMargin = dp(Space.m)
            })
            pair.addView(eqCol, LinearLayout.LayoutParams(0, WRAP, 1f))
            col.addView(pair, LinearLayout.LayoutParams(MATCH, WRAP))
        } else {
            col.addView(trialCol, LinearLayout.LayoutParams(MATCH, WRAP))
            col.addView(eqCol, LinearLayout.LayoutParams(MATCH, WRAP))
        }

        // 账户余额：按类型分组，组头带小计（含权益——账户页不显示它）
        // 账户余额：**每个类型单独一张卡**，卡头是小计（titleMedium），明细行缩进 + 细分隔线。
        // 之前所有类型挤在一张卡里、组头和明细同一档字重，整块看起来是平的，没有层级。
        section(col, L.t("report_accounts"))
        for (type in listOf(AccType.ASSET, AccType.LIABILITY, AccType.EQUITY)) {
            val leaves = accs.filter { it.leaf && it.type == type }
            if (leaves.isEmpty()) continue
            val box = card(col)
            if (col.indexOfChild(box) > 1) {
                (box.layoutParams as LinearLayout.LayoutParams).topMargin = dp(Space.cardGap)
            }
            val subtotal = Ledger.typeTotal(accs, bal, type)
            // 这一组里只要有一个外币账户，小计就必须标明「本位币折算」——
            // 否则「资产小计」和下面明细行的原币数字对不上，看起来像算错了
            val mixed = leaves.any { it.currency != store.baseCurrency }
            groupHeader(
                box, typeName(type),
                money(subtotal) + if (mixed) " · " + L.t("base_converted") else ""
            )
            divider(box, strong = true)
            leaves.forEachIndexed { i, a ->
                if (i > 0) divider(box)
                accountRow(box, accountLabel(a), accountAmount(a, balOrig))
            }
        }

        // 按币种汇总：跨币种的余额**不能相加**，所以按币种列出来（只有一种币种时不显示）
        val perCur = LinkedHashMap<String, Long>()
        for (a in accs.filter { it.leaf && (it.type == AccType.ASSET || it.type == AccType.LIABILITY) }) {
            perCur[a.currency] = (perCur[a.currency] ?: 0L) + (balOrig[a.id] ?: 0L)
        }
        if (perCur.size > 1) {
            section(col, L.t("report_by_currency"))
            val curCard = card(col)
            (curCard.layoutParams as LinearLayout.LayoutParams).topMargin = dp(Space.cardGap)
            var firstCur = true
            for ((cur, v) in perCur.entries.sortedBy { it.key }) {
                if (!firstCur) divider(curCard)
                firstCur = false
                accountRow(
                    curCard,
                    cur + " · " + Currencies.symbol(cur),
                    Currencies.format(v, cur, L.moneyLocale())
                )
            }
        }

        section(col, L.t("vouchers"))
        val vCard = card(col)
        actionRow(
            vCard,
            L.t("vouchers_list"),
            String.format(L.t("vouchers_count"), store.entriesMatching(filters).size)
        ) { onVouchers() }

        // 回收站：删除是红字冲销，原件还在库里，可以撤回来
        val bin = store.deletedRecords()
        section(col, L.t("recycle"))
        val binCard = card(col)

        if (bin.isEmpty()) {
            hint(binCard, L.t("recycle_empty"))
        } else {
            actionRow(
                binCard,
                L.t("recycle_list"),
                String.format(L.t("recycle_count"), bin.size)
            ) { askRestore(bin) }
        }
        return sv
    }

    /** 回收站列表：点一条把红字凭证撤掉，原件重新出现。 */
    private fun askRestore(items: List<Store.Reversed>) {
        val labels = items.map { r ->
            val rec = r.record
            val head = rec.date + " · " + L.cat(rec.category) + " · " + money(Math.round(rec.amount * 100))
            if (rec.note.isEmpty()) head else head + " · " + rec.note
        }
        MdDialog(act, c)
            .title(L.t("recycle"))
            .items(labels, -1) { i ->
                store.restoreReversed(items[i].reversalId)
                onReload()
            }
            .negative(L.t("cancel"))
            .show()
    }

    // ---------------------------------------------------------------- 组件

    private fun section(parent: LinearLayout, title: String) {
        parent.addView(
            ctx.txt(title, TypeRole.BodyLarge.size, c.onSurface, true),
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = dp(Space.xl)
                bottomMargin = dp(Space.s)
            }
        )
    }

    private fun card(parent: LinearLayout): LinearLayout {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainer, Shape.L)
            setPadding(dp(Space.l), dp(Space.s), dp(Space.l), dp(Space.s))
        }
        parent.addView(box, LinearLayout.LayoutParams(MATCH, WRAP))
        return box
    }

    /** 账户明细行的金额：外币账户按原币显示，本币账户照旧。 */
    private fun accountAmount(a: Account, balOrig: Map<Long, Long>): String {
        val v = balOrig[a.id] ?: 0L
        return if (a.currency != store.baseCurrency) {
            Currencies.format(v, a.currency, L.moneyLocale())
        } else {
            money(v)
        }
    }

    /** M3 区块标题：titleSmall / onSurfaceVariant，右侧汇总同档。 */
    private fun header(parent: LinearLayout, label: String, value: String) {
        val r = with(Components) { ctx.m3SectionHeader(label, value, c) }
        parent.addView(r, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) })
    }

    /**
     * 分组头（资产 / 负债 / 权益）：标签 titleSmall 次级色、小计 titleMedium 主色，行高 48dp。
     * 比明细行高一档字重 + 下面一条实线，用来区分「汇总」和「明细」。
     */
    private fun groupHeader(parent: LinearLayout, label: String, total: String) {
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.touchMin)
        }
        r.addView(
            ctx.txt(label, TypeRole.TitleSmall.size, c.onSurfaceVariant, true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        r.addView(
            ctx.txt(total, TypeRole.TitleMedium.size, c.onSurface, true),
            LinearLayout.LayoutParams(WRAP, WRAP)
        )
        parent.addView(r, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    /** 明细账户行：左缩进 16dp、bodyMedium 标签 / 次级色金额，行高 48dp。 */
    private fun accountRow(parent: LinearLayout, label: String, value: String) {
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.touchMin)
            setPadding(dp(Space.l), 0, 0, 0)
        }
        r.addView(
            ctx.txt(label, TypeRole.BodyMedium.size, c.onSurface),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        r.addView(
            ctx.txt(value, TypeRole.BodyMedium.size, c.onSurfaceVariant, true),
            LinearLayout.LayoutParams(WRAP, WRAP)
        )
        parent.addView(r, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    private fun row(parent: LinearLayout, label: String, value: String, strong: Boolean = false) {
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(Space.m), 0, dp(Space.m))
        }
        r.addView(
            ctx.txt(
                label,
                if (strong) TypeRole.TitleSmall.size else TypeRole.BodyMedium.size,
                if (strong) c.onSurface else c.onSurfaceVariant,
                strong
            ),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        r.addView(
            ctx.txt(
                value,
                if (strong) TypeRole.TitleMedium.size else TypeRole.BodyMedium.size,
                c.onSurface,
                true
            ),
            LinearLayout.LayoutParams(WRAP, WRAP)
        )
        parent.addView(r, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    private fun divider(parent: LinearLayout, strong: Boolean = false) {
        parent.addView(
            View(ctx).apply {
                setBackgroundColor(withAlpha(c.outlineVariant, if (strong) 1f else 0.45f))
            },
            LinearLayout.LayoutParams(MATCH, dp(Size.hairline)).apply {
                topMargin = dp(if (strong) Space.xs else Space.none)
                bottomMargin = dp(if (strong) Space.xs else Space.none)
            }
        )
    }

    /** 一行说明文字（空状态用）。 */
    private fun hint(parent: LinearLayout, text: String) {
        parent.addView(
            ctx.txt(text, TypeRole.BodySmall.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m); bottomMargin = dp(Space.m) }
        )
    }

    /** 可点的行：左标签、右当前值 + chevron。 */
    private fun actionRow(parent: LinearLayout, label: String, value: String, onClick: () -> Unit) {
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(Space.l), 0, dp(Space.l))
            background = ctx.rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { onClick() }
        }
        r.addView(ctx.txt(label, TypeRole.BodyMedium.size, c.onSurface), LinearLayout.LayoutParams(0, WRAP, 1f))
        r.addView(ctx.txt(value, TypeRole.BodyMedium.size, c.onSurfaceVariant, true))
        r.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.ic_chevron_right)
                setColorFilter(c.onSurfaceVariant)
            },
            LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Space.l)).apply { leftMargin = dp(Space.s) }
        )
        parent.addView(r, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    /** 校验结果：M3 tonal 胶囊（chip 形态）+ 18dp 图标 + labelLarge，失败用 errorContainer。 */
    private fun status(parent: LinearLayout, text: String, ok: Boolean) {
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            // 胶囊上方留 12dp、下方 8dp：既离分隔线够远，又不让卡片底部显得空
            setPadding(0, dp(Space.m), 0, dp(Space.s))
        }
        val pill = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.chip)
            setPadding(dp(Space.m), 0, dp(Space.m), 0)
            background = ctx.roundBg(
                if (ok) c.secondaryContainer else c.errorContainer, Shape.S
            )
        }
        pill.addView(
            ImageView(ctx).apply {
                setImageResource(if (ok) R.drawable.ic_check else R.drawable.ui_error)
                setColorFilter(if (ok) c.onSecondaryContainer else c.onErrorContainer)
            },
            LinearLayout.LayoutParams(dp(Size.chipIcon), dp(Size.chipIcon)).apply {
                rightMargin = dp(Space.s)
            }
        )
        pill.addView(
            ctx.txt(
                text,
                TypeRole.LabelLarge.size,
                if (ok) c.onSecondaryContainer else c.onErrorContainer,
                true
            )
        )
        r.addView(pill, LinearLayout.LayoutParams(WRAP, WRAP))
        parent.addView(r, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    /** 分组标题用复数（列表里的一组账户），不是单个账户的类型名。 */
    private fun typeName(t: AccType): String = when (t) {
        AccType.EXPENSE -> L.t("group_expenses")
        AccType.INCOME -> L.t("group_incomes")
        AccType.ASSET -> L.t("group_assets")
        AccType.LIABILITY -> L.t("group_liabilities")
        AccType.EQUITY -> L.t("group_equity")
    }
}
