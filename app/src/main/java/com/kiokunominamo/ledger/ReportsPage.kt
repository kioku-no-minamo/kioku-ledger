package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.app.Activity
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * 报表页：净资产 / 试算平衡 / 会计等式 / 账户余额。
 *
 * 只读——所有数字都来自 [Ledger] 的聚合，这一页同时也是「账本体检」：
 * 试算平衡（借方合计 = 贷方合计）与会计等式（资产 − 负债 = 权益 + 收支结余）
 * 任意一条不成立，就说明库里的数据坏了，不是显示问题。
 *
 * 3.56 起按 M3 Expressive 重排信息层级：
 * - 主结论（净资产）占一张非对称大圆角 primaryContainer hero，金额用 DisplayMedium 强调字重；
 * - 「体检」改成 self-titled 的 tonal 卡（secondary / tertiary container），先给状态与等式对比，再给明细，
 *   不再是一串同级 section 标题 + 同款白卡；
 * - 账户余额用「分组头（小计大）+ 下沉明细面板」的 containment；页尾把凭证 / 回收站合成两张 tonal 工具卡。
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
    private val filters: List<DimFilter> = emptyList(),
    /** 账户分组卡 → Accounts 页；币种卡 → Rates 页（真实可达，所以给按压缩放）。 */
    private val onAccounts: () -> Unit = {},
    private val onRates: () -> Unit = {}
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
            col.addView(filterBanner(), LinearLayout.LayoutParams(MATCH, WRAP).apply {
                bottomMargin = dp(Space.l)
            })
        }
        val entries = store.visibleEntries()
        // 净资产 / 试算平衡 / 会计等式都是**全账口径（本位币）**，不跟随维度筛选。
        // 账户明细行改看**原币**：外币账户的余额本来就是"多少美元"，不是折算后的数。
        val bal = store.balances()
        val balOrig = store.balancesOrig()

        // 信用卡的"欠款 / 溢缴款"由余额方向派生：欠款计入负债，溢缴款计入资产。
        // ASSET / LIABILITY 的合计走 Ledger.typeTotal 的报表口径，不能用原始 type 直加。
        val assets = Ledger.typeTotal(accs, bal, AccType.ASSET)
        val liabilities = Ledger.typeTotal(accs, bal, AccType.LIABILITY)
        val equity = Ledger.typeTotal(accs, bal, AccType.EQUITY)
        val income = Ledger.typeTotal(accs, bal, AccType.INCOME)
        val expense = Ledger.typeTotal(accs, bal, AccType.EXPENSE)
        val net = assets - liabilities
        val surplus = income - expense
        val (debit, credit) = Ledger.trialBalance(accs, entries)
        val checksOk = debit == credit && net == equity + surplus

        // Hero：整本的结论（净资产）——M3E 的非对称大圆角 + 强调字重 + 三级色圆盘。
        col.addView(hero(net, checksOk), LinearLayout.LayoutParams(MATCH, WRAP))

        val trial = trialCard(debit, credit)
        val equation = equationCard(assets, liabilities, equity, income, expense, surplus, net)
        if (!inPane && ctx.isExpandedWindow()) {
            // 宽屏（≥840dp）时两张体检卡并排；自带的 tonal 容器 + 标题已经承担层级，不再套 section 标题。
            val pair = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            val left = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            val right = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            left.addView(trial, LinearLayout.LayoutParams(MATCH, WRAP))
            right.addView(equation, LinearLayout.LayoutParams(MATCH, WRAP))
            pair.addView(left, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                rightMargin = dp(Space.m)
            })
            pair.addView(right, LinearLayout.LayoutParams(0, WRAP, 1f))
            col.addView(pair, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xl) })
        } else {
            col.addView(trial, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xl) })
            col.addView(equation, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.cardGap) })
        }

        // 账户余额：按类型分组，组头大号小计 + 下沉明细面板（surfaceContainerHigh）。
        fun inReportGroup(a: Account, type: AccType): Boolean = when (type) {
            AccType.ASSET, AccType.LIABILITY -> a.statementType(bal[a.id] ?: 0L) == type
            else -> a.type == type
        }
        val groups = listOf(AccType.ASSET, AccType.LIABILITY, AccType.EQUITY)
            .map { type -> type to accs.filter { it.leaf && inReportGroup(it, type) } }
            .filter { it.second.isNotEmpty() }
        if (groups.isNotEmpty()) {
            section(col, L.t("report_accounts"))
            var first = true
            for ((type, leaves) in groups) {
                val subtotal = Ledger.typeTotal(accs, bal, type)
                val mixed = leaves.any { it.currency != store.baseCurrency }
                col.addView(
                    accountGroupCard(type, leaves, subtotal, mixed, balOrig, onClick = { onAccounts() }),
                    LinearLayout.LayoutParams(MATCH, WRAP).apply {
                        topMargin = dp(if (first) 0f else Space.cardGap)
                    }
                )
                first = false
            }
        }

        // 按币种汇总：跨币种的余额**不能相加**，所以按币种列出来（只有一种币种时不显示）
        val perCur = LinkedHashMap<String, Long>()
        for (a in accs.filter { it.leaf && (it.type == AccType.ASSET || it.type == AccType.LIABILITY) }) {
            // 按币种的净贡献：资产为正、负债为负；信用卡溢缴（信用方向为负）自然加回。
            val contribution = (balOrig[a.id] ?: 0L) * a.balanceSign
            perCur[a.currency] = (perCur[a.currency] ?: 0L) + contribution
        }
        if (perCur.size > 1) {
            section(col, L.t("report_by_currency"))
            col.addView(currencyCard(perCur, onClick = { onRates() }), LinearLayout.LayoutParams(MATCH, WRAP))
        }

        // 页尾工具区：不再是两段「标题 + 白卡 + 可点行」，而是两张并排的 tonal 行动卡。
        // 凭证流水永远可进；回收站为空时只是展示状态、不可点。
        val bin = store.deletedRecords()
        val voucherCount = store.entriesMatching(filters).size
        section(col, L.t("report_tools"))
        val tools = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val vouchersTile = actionTile(
            L.t("vouchers"),
            String.format(L.t("vouchers_count"), voucherCount),
            R.drawable.ui_vouchers,
            c.secondaryContainer,
            c.onSecondaryContainer
        ) { onVouchers() }
        val onBin: (() -> Unit)? = if (bin.isEmpty()) null else { { askRestore(bin) } }
        val binSupport = if (bin.isEmpty()) {
            L.t("recycle_empty")
        } else {
            String.format(L.t("recycle_count"), bin.size)
        }
        val binTile = actionTile(
            L.t("recycle"), binSupport, R.drawable.ui_delete,
            c.tertiaryContainer, c.onTertiaryContainer, onBin
        )
        tools.addView(vouchersTile, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
            rightMargin = dp(Space.m)
        })
        tools.addView(binTile, LinearLayout.LayoutParams(0, WRAP, 1f))
        col.addView(tools, LinearLayout.LayoutParams(MATCH, WRAP))
        return sv
    }

    // ---------------------------------------------------------------- M3E 方块

    /** 筛选提示：tertiaryContainer 的 tonal banner，不再是一行裸文字 + 50% 透明底。 */
    private fun filterBanner(): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ctx.roundBgCorners(
                c.tertiaryContainer,
                floatArrayOf(Shape.XL, Shape.XL, Shape.S, Shape.XL)
            )
            setPadding(dp(Space.l), dp(Space.m), dp(Space.l), dp(Space.m))
        }
        row.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.ic_filter)
                setColorFilter(c.onTertiaryContainer)
            },
            LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall)).apply {
                rightMargin = dp(Space.s)
            }
        )
        row.addView(
            ctx.txt(
                String.format(L.t("filter_banner"), filters.joinToString(" + ") { it.label }),
                TypeRole.BodySmall.size, c.onTertiaryContainer, medium = true
            ),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        return row
    }

    /**
     * 主结论 hero：primaryContainer + 非对称大圆角（TL/TR/BL 48、BR 16）。
     * 大金额跟右侧 tertiaryContainer 的强调圆盘形成 M3E 的色彩对比；状态 chip 放底部与公式同一行。
     */
    private fun hero(net: Long, checksOk: Boolean): FrameLayout {
        val hero = FrameLayout(ctx).apply {
            background = ctx.roundBgCorners(
                c.primaryContainer,
                floatArrayOf(Shape.XXL, Shape.XXL, Shape.L, Shape.XXL)
            )
            clipToOutline = true
            setPadding(dp(Space.xl), dp(Space.l), dp(Space.xl), dp(Space.xl))
        }
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        // 紧凑栈 + 右侧浮盘：标签 → 8dp → 金额；品牌圆盘浮在右上角，不撑起标签行。
        body.addView(
            ctx.txt(L.t("net_assets"), TypeRole.LabelLarge.size, c.onPrimaryContainer, heavy = true),
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                rightMargin = dp(Size.heroOrb + Space.m)
            }
        )
        val orb = FrameLayout(ctx).apply {
            background = ctx.roundBg(c.tertiaryContainer, Shape.FULL)
        }
        orb.addView(
            ImageView(ctx).apply {
                // 品牌细节：报表 hero 用 Kioku Drop（bead + 双涟漪），不用通用天平。
                setImageResource(R.drawable.brand_kioku_mark)
                setColorFilter(c.onTertiaryContainer)
            },
            FrameLayout.LayoutParams(dp(Size.icon + Space.m), dp(Size.icon + Space.m), Gravity.CENTER)
        )
        body.addView(
            autoAmount(money(net), TypeRole.DisplayMedium, 28f, c.onPrimaryContainer),
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = dp(Space.s)
                rightMargin = dp(Size.heroOrb + Space.m)
            }
        )
        // 360dp 小屏 + 大字体时「Assets − liabilities」会被右侧状态挤成两行；此时改为上下两行。
        val stackBottom = ctx.resources.configuration.fontScale > 1.05f &&
            (ctx.resources.configuration.screenWidthDp < 390 ||
                ctx.resources.configuration.fontScale > 1.35f)
        val bottom = LinearLayout(ctx).apply {
            orientation = if (stackBottom) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = if (stackBottom) Gravity.START else Gravity.CENTER_VERTICAL
        }
        bottom.addView(
            ctx.txt(L.t("report_formula"), TypeRole.BodyMedium.size, withAlpha(c.onPrimaryContainer, 0.78f)),
            if (stackBottom) LinearLayout.LayoutParams(MATCH, WRAP)
            else LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        bottom.addView(
            statusInline(
                L.t(if (checksOk) "report_all_ok" else "report_check_failed"),
                checksOk, c.onPrimaryContainer
            ),
            if (stackBottom) LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Space.xs) }
            else LinearLayout.LayoutParams(WRAP, WRAP)
        )
        body.addView(bottom, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) })
        hero.addView(body, FrameLayout.LayoutParams(MATCH, WRAP))
        hero.addView(
            orb,
            FrameLayout.LayoutParams(
                dp(Size.heroOrb), dp(Size.heroOrb), Gravity.TOP or Gravity.END
            )
        )
        return hero
    }

    /** 试算平衡：secondaryContainer 的 self-titled 体检卡；先给借贷两列，再给差额。 */
    private fun trialCard(debit: Long, credit: Long): LinearLayout {
        val ok = debit == credit
        val shell = checkCard(
            c.secondaryContainer, c.onSecondaryContainer, L.t("report_trial"),
            L.t(if (ok) "report_balanced" else "report_unbalanced"), ok
        )
        val card = shell.card
        val figures = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        figures.addView(
            statCell(L.t("report_debit"), money(debit), c.onSecondaryContainer),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { rightMargin = dp(Space.m) }
        )
        figures.addView(
            statCell(L.t("report_credit"), money(credit), c.onSecondaryContainer),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        card.addView(figures, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.l) })

        val diff = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ctx.roundBg(withAlpha(c.onSecondaryContainer, 0.09f), Shape.LPlus)
            setPadding(dp(Space.m), dp(Space.s), dp(Space.m), dp(Space.s))
        }
        diff.addView(
            ctx.txt(
                L.t("report_diff"), TypeRole.BodySmall.size,
                c.onSecondaryContainer, medium = true
            ),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        diff.addView(autoAmount(money(debit - credit), TypeRole.TitleSmall, 12f, c.onSecondaryContainer))
        card.addView(diff, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) })
        addExpandableDetail(card, shell.chevron, L.t("report_trial_hint"), c.onSecondaryContainer)
        return card
    }

    /** 会计等式：tertiaryContainer 的体检卡；等式两边并排对照，明细压成 2 列小网格。 */
    private fun equationCard(
        assets: Long, liabilities: Long, equity: Long,
        income: Long, expense: Long, surplus: Long, net: Long
    ): LinearLayout {
        val ok = net == equity + surplus
        val shell = checkCard(
            c.tertiaryContainer, c.onTertiaryContainer, L.t("report_equation"),
            L.t(if (ok) "report_ok" else "report_bad"), ok
        )
        val card = shell.card
        val compare = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ctx.roundBg(withAlpha(c.onTertiaryContainer, 0.08f), Shape.LPlus)
            setPadding(dp(Space.m), dp(Space.m), dp(Space.m), dp(Space.m))
        }
        compare.addView(
            compareCell(L.t("report_formula"), money(net)),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        compare.addView(
            ctx.txt("=", TypeRole.TitleLarge.size, withAlpha(c.onTertiaryContainer, 0.55f), heavy = true),
            LinearLayout.LayoutParams(WRAP, WRAP).apply {
                leftMargin = dp(Space.s)
                rightMargin = dp(Space.s)
            }
        )
        compare.addView(
            compareCell(L.t("report_rhs"), money(equity + surplus)),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        card.addView(compare, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.l) })

        val grid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val cells = listOf(
            L.t("report_assets") to money(assets),
            L.t("report_liabilities") to money(liabilities),
            L.t("report_equity") to money(equity),
            L.t("report_income") to money(income),
            L.t("report_expense") to money(expense),
            L.t("report_surplus") to money(surplus)
        )
        for (chunk in cells.chunked(2)) {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            for ((i, cell) in chunk.withIndex()) {
                row.addView(
                    gridCell(cell.first, cell.second),
                    LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                        if (i == 0) rightMargin = dp(Space.m)
                    }
                )
            }
            grid.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        addExpandableDetail(
            card, shell.chevron, L.t("report_equation_hint"), c.onTertiaryContainer, extra = grid
        )
        return card
    }

    private class CheckShell(val card: LinearLayout, val chevron: ImageView)

    /** tonal 体检卡的外壳：32dp 圆角 + 16dp 内边距，标题用强调 TitleMedium、状态用内联 tonal 胶囊。 */
    private fun checkCard(
        container: Int, on: Int, title: String, status: String, ok: Boolean
    ): CheckShell {
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.rippleBg(container, Shape.XLPlus, withAlpha(on, StateLayer.PRESSED))
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
            isClickable = true
            with(Components) { pressScale(0.985f) }
        }
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(
            ctx.txt(title, TypeRole.TitleMedium.size, on, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        // 标准 / 大字体时，标题 + 状态 + 48dp 箭头挤在一行会把「Accounting equation」拆成两行；
        // 此时把状态移到标题下方（仍是独立 TalkBack 节点），标题保持单行。
        // 窄屏（<390dp，常见 360dp 小屏）即使 fontScale=1.0 也放不下「标题 + 状态 + 48dp 箭头」一行；
        // 与标准 / 大字体一样退成两行，避免 Accounting equation 被挤成两行。
        val stackStatus = ctx.resources.configuration.fontScale > 1.05f ||
            ctx.resources.configuration.screenWidthDp < 390
        val statusView = statusInline(status, ok, on)
        if (!stackStatus) {
            head.addView(
                statusView,
                LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(Space.xs) }
            )
        }
        val chevron = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_chevron_right)
            setColorFilter(on)
            // 48dp 独立 TalkBack / 触摸节点：和整卡点击（展开/收起）语义分开。
            val p = dp(Space.m)
            setPadding(p, p, p, p)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = ctx.rippleBg(0x00000000, Shape.FULL, withAlpha(on, StateLayer.PRESSED))
            isClickable = true
            isFocusable = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            if (Build.VERSION.SDK_INT >= 28) isScreenReaderFocusable = true
            contentDescription = L.t("expand_details")
            rotation = 90f
        }
        head.addView(
            chevron,
            LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin)).apply {
                leftMargin = dp(Space.xxs)
            }
        )
        card.addView(head, LinearLayout.LayoutParams(MATCH, WRAP))
        if (stackStatus) {
            card.addView(
                statusView,
                LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Space.xs) }
            )
        }
        return CheckShell(card, chevron)
    }

    /**
     * 体检卡的展开明细：点按卡片不是空反馈——下方真实展开一段解释（再次点按收起）。
     * 展开 / 收起用 SpringValue：alpha 走 effects、位移与箭头旋转走 spatial。
     */
    private fun addExpandableDetail(
        card: LinearLayout,
        chevron: ImageView,
        detailText: String,
        onColor: Int,
        extra: View? = null
    ) {
        val details = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(withAlpha(onColor, 0.09f), Shape.LPlus)
            setPadding(dp(Space.m), dp(Space.m), dp(Space.m), dp(Space.m))
            visibility = View.GONE
            alpha = 0f
            translationY = -dp(Space.xs).toFloat()
        }
        if (extra != null) {
            details.addView(extra, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        details.addView(
            ctx.txt(detailText, TypeRole.BodySmall.size, withAlpha(onColor, 0.88f)).apply {
                setLineSpacing(0f, 1.15f)
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = if (extra != null) dp(Space.m) else 0
            }
        )
        card.addView(details, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) })

        var expanded = false
        val alphaState = SpringValue(0f)
        val shiftState = SpringValue(-dp(Space.xs).toFloat())
        val rotState = SpringValue(90f)
        fun toggle() {
            expanded = !expanded
            chevron.contentDescription = L.t(if (expanded) "collapse_details" else "expand_details")
            if (expanded) details.visibility = View.VISIBLE
            alphaState.animateTo(
                act, M3ESpring.expressiveFastEffects, if (expanded) 1f else 0f,
                onUpdate = { details.alpha = it },
                onEnd = { if (!expanded) details.visibility = View.GONE }
            )
            shiftState.animateTo(
                act, M3ESpring.expressiveFastSpatial, if (expanded) 0f else -dp(Space.xs).toFloat(),
                onUpdate = { details.translationY = it }
            )
            rotState.animateTo(
                act, M3ESpring.expressiveFastSpatial, if (expanded) -90f else 90f,
                onUpdate = { chevron.rotation = it }
            )
        }
        card.setOnClickListener { toggle() }
        chevron.setOnClickListener { toggle() }
    }

    /** 体检状态：不再是胶囊；图标 + 文字作为一个独立的 TalkBack 节点，和卡片展开动作分开。 */
    private fun statusInline(text: String, ok: Boolean, fg: Int): LinearLayout {
        val color = if (ok) fg else c.error
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            if (Build.VERSION.SDK_INT >= 28) isScreenReaderFocusable = true
            contentDescription = text
        }
        row.addView(
            ImageView(ctx).apply {
                setImageResource(if (ok) R.drawable.ui_check_circle_fill else R.drawable.ui_error_fill)
                setColorFilter(color)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(Size.chipIcon), dp(Size.chipIcon)).apply {
                rightMargin = dp(Space.xs)
            }
        )
        row.addView(
            ctx.txt(text, TypeRole.LabelLarge.size, color, heavy = true).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        )
        return row
    }

    /** 体检卡里的两列指标：小标签 + 可缩的大数字。 */
    private fun statCell(label: String, value: String, color: Int): LinearLayout {
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(
            ctx.txt(label, TypeRole.BodySmall.size, color, medium = true)
        )
        col.addView(
            autoAmount(value, TypeRole.TitleLarge, 15f, color),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
        )
        return col
    }

    /** 会计等式左侧 / 右侧的对比单元。 */
    private fun compareCell(label: String, value: String): LinearLayout {
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(
            ctx.txt(
                label, TypeRole.BodySmall.size,
                c.onTertiaryContainer, medium = true
            )
        )
        col.addView(
            autoAmount(value, TypeRole.TitleMedium, 12f, c.onTertiaryContainer),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
        )
        return col
    }

    private fun gridCell(label: String, value: String): LinearLayout {
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(
            ctx.txt(
                label, TypeRole.BodySmall.size,
                c.onTertiaryContainer, medium = true
            )
        )
        col.addView(
            autoAmount(value, TypeRole.BodyMedium, 12f, c.onTertiaryContainer),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xxs) }
        )
        return col
    }

    /**
     * 账户分组卡：surfaceContainerLow 外层 + 下沉的 surfaceContainerHigh 明细面板。
     * 组头：type 色点 + 名称（TitleMedium heavy）+ 小计（HeadlineSmall heavy）；下面只有一枚小号 account count 说明。
     */
    private fun accountGroupCard(
        type: AccType, leaves: List<Account>, subtotal: Long, mixed: Boolean,
        balOrig: Map<Long, Long>, onClick: (() -> Unit)? = null
    ): LinearLayout {
        val outer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = if (onClick != null) {
                ctx.rippleBg(c.surfaceContainerLow, Shape.XL, withAlpha(c.onSurface, StateLayer.PRESSED))
            } else {
                ctx.roundBg(c.surfaceContainerLow, Shape.XL)
            }
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
            if (onClick != null) {
                isClickable = true
                setOnClickListener { onClick() }
                with(Components) { pressScale(0.985f) }
            }
        }
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(
            View(ctx).apply { background = ctx.roundBg(typeAccent(type), Shape.FULL) },
            LinearLayout.LayoutParams(dp(Size.legendDot), dp(Size.legendDot))
        )
        head.addView(
            ctx.txt(typeName(type), TypeRole.TitleMedium.size, c.onSurface, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(Space.s) }
        )
        head.addView(autoAmount(money(subtotal), TypeRole.HeadlineSmall, 16f, c.onSurface))
        if (onClick != null) {
            head.addView(
                ImageView(ctx).apply {
                    setImageResource(R.drawable.ic_chevron_right)
                    setColorFilter(withAlpha(c.onSurfaceVariant, 0.86f))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall)).apply {
                    leftMargin = dp(Space.xs)
                }
            )
        }
        outer.addView(head, LinearLayout.LayoutParams(MATCH, WRAP))

        val countText = if (leaves.size == 1) L.t("report_account_one")
        else String.format(L.t("report_account_count"), leaves.size)
        val meta = countText +
            if (mixed) " · " + L.t("base_converted") else ""
        outer.addView(
            ctx.txt(meta, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setPadding(dp(Size.legendDot + Space.s), 0, 0, 0)
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
        )

        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainerHigh, Shape.L)
            setPadding(dp(Space.s), dp(Space.xs), dp(Space.s), dp(Space.xs))
        }
        leaves.forEachIndexed { i, a ->
            if (i > 0) divider(panel)
            accountRow(panel, accountLabel(a), accountAmount(a, balOrig))
        }
        outer.addView(panel, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) })
        return outer
    }

    /** 多币种时的「按币种」卡：与账户明细同一种下沉面板，不再是一张孤零零的白卡。 */
    private fun currencyCard(perCur: Map<String, Long>, onClick: (() -> Unit)? = null): LinearLayout {
        val outer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = if (onClick != null) {
                ctx.rippleBg(c.surfaceContainerLow, Shape.XL, withAlpha(c.onSurface, StateLayer.PRESSED))
            } else {
                ctx.roundBg(c.surfaceContainerLow, Shape.XL)
            }
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
            if (onClick != null) {
                isClickable = true
                setOnClickListener { onClick() }
                with(Components) { pressScale(0.985f) }
            }
        }
        if (onClick != null) {
            val link = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, dp(Space.s))
            }
            link.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
            link.addView(
                ctx.txt(L.t("rate_label"), TypeRole.LabelMedium.size, c.onSurfaceVariant, heavy = true)
            )
            link.addView(
                ImageView(ctx).apply {
                    setImageResource(R.drawable.ic_chevron_right)
                    setColorFilter(withAlpha(c.onSurfaceVariant, 0.86f))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall)).apply {
                    leftMargin = dp(Space.xxs)
                }
            )
            outer.addView(link, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainerHigh, Shape.L)
            setPadding(dp(Space.s), dp(Space.xs), dp(Space.s), dp(Space.xs))
        }
        var first = true
        for ((cur, v) in perCur.entries.sortedBy { it.key }) {
            if (!first) divider(panel)
            first = false
            accountRow(
                panel,
                cur + " · " + Currencies.symbol(cur),
                Currencies.format(v, cur, L.moneyLocale())
            )
        }
        outer.addView(panel, LinearLayout.LayoutParams(MATCH, WRAP))
        return outer
    }

    /**
     * M3E 的页尾行动卡：32dp 圆角、tonal 容器、圆形图标 + 两行标题。
     * [onClick] 为 null 时只是状态展示（例如回收站为空），不显示 chevron，也不吃点击。
     */
    private fun actionTile(
        title: String, supporting: String, iconRes: Int, container: Int, on: Int,
        onClick: (() -> Unit)? = null
    ): LinearLayout {
        val clickable = onClick != null
        val tile = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = dp(Size.actionTileMin)
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
            background = if (clickable) {
                ctx.rippleBg(container, Shape.XLPlus, withAlpha(on, StateLayer.PRESSED))
            } else {
                ctx.roundBg(container, Shape.XLPlus)
            }
            isClickable = clickable
            if (clickable) {
                setOnClickListener { onClick?.invoke() }
                with(Components) { pressScale(0.97f) }
            }
        }
        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val orb = FrameLayout(ctx).apply {
            background = ctx.roundBg(withAlpha(on, 0.12f), Shape.FULL)
        }
        orb.addView(
            ImageView(ctx).apply {
                setImageResource(iconRes)
                setColorFilter(on)
            },
            FrameLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall), Gravity.CENTER)
        )
        top.addView(orb, LinearLayout.LayoutParams(dp(Size.actionIconOrb), dp(Size.actionIconOrb)))
        top.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        if (clickable) {
            top.addView(
                ImageView(ctx).apply {
                    setImageResource(R.drawable.ic_chevron_right)
                    setColorFilter(withAlpha(on, 0.78f))
                },
                LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall))
            )
        }
        tile.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))
        tile.addView(
            ctx.txt(title, TypeRole.TitleMedium.size, on, heavy = true),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) }
        )
        tile.addView(
            ctx.txt(supporting, TypeRole.BodySmall.size, withAlpha(on, 0.78f)),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xxs) }
        )
        return tile
    }

    // ---------------------------------------------------------------- 基础行 / 文本

    /** 区块标题：primary 竖条 + TitleLarge 强调字重；M3E 的 editorial hierarchy。 */
    private fun section(parent: LinearLayout, title: String) {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(
            View(ctx).apply { background = ctx.roundBg(c.primary, Shape.FULL) },
            LinearLayout.LayoutParams(dp(Size.sectionMarkW), dp(Size.sectionMarkH))
        )
        row.addView(
            ctx.txt(title, TypeRole.TitleLarge.size, c.onSurface, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(Space.m) }
        )
        parent.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = dp(Space.xxl)
            bottomMargin = dp(Space.m)
        })
    }

    private fun divider(parent: LinearLayout) {
        parent.addView(
            View(ctx).apply { setBackgroundColor(withAlpha(c.outlineVariant, 0.55f)) },
            LinearLayout.LayoutParams(MATCH, dp(Size.hairline))
        )
    }

    private fun typeAccent(t: AccType): Int = when (t) {
        AccType.ASSET -> c.primary
        AccType.LIABILITY -> c.tertiary
        AccType.EQUITY -> c.secondary
        else -> c.primary
    }

    /** 账户明细行的金额：外币账户按原币显示，本币账户照旧。 */
    private fun accountAmount(a: Account, balOrig: Map<Long, Long>): String {
        // 溢缴信用卡在资产组里显示正数金额（信用方向原始余额为负）。
        val v = a.statementAmount(balOrig[a.id] ?: 0L)
        return if (a.currency != store.baseCurrency) {
            Currencies.format(v, a.currency, L.moneyLocale())
        } else {
            money(v)
        }
    }

    /** 单行账户明细：高度 48dp，标签 onSurface，金额 onSurface / 500（比旧版更清楚）。 */
    private fun accountRow(parent: LinearLayout, label: String, value: String) {
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.touchMin)
            setPadding(dp(Space.m), 0, dp(Space.m), 0)
        }
        r.addView(
            ctx.txt(label, TypeRole.BodyMedium.size, c.onSurface),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        r.addView(
            ctx.txt(value, TypeRole.BodyMedium.size, c.onSurface, medium = true),
            LinearLayout.LayoutParams(WRAP, WRAP)
        )
        parent.addView(r, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    /**
     * 自动缩字的强调数字：单行、最大走 M3 角色字号，窄屏 / 大金额时缩到 [minSp]。
     * 用 TextView 原生 autoSize（API 26+），不在页面里手算 px。
     */
    private fun autoAmount(text: String, role: TypeRole, minSp: Float, color: Int): TextView {
        val tv = ctx.txt(text, role.size, color, heavy = true)
        tv.maxLines = 1
        tv.ellipsize = TextUtils.TruncateAt.END
        val lo = minSp.toInt().coerceAtLeast(1)
        val hi = role.size.toInt().coerceAtLeast(lo)
        tv.setAutoSizeTextTypeUniformWithPresetSizes((lo..hi).toList().toIntArray(), TypedValue.COMPLEX_UNIT_SP)
        return tv
    }

    /** 回收站列表：点一条把红字凭证撤掉，原件重新出现。 */
    private fun askRestore(items: List<Store.Reversed>) {
        val labels = items.map { r ->
            val rec = r.record
            val head = rec.date + " · " + recordTitle(rec) + " · " + money(Math.round(rec.amount * 100))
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

    /** 分组标题用复数（列表里的一组账户），不是单个账户的类型名。 */
    private fun typeName(t: AccType): String = when (t) {
        AccType.EXPENSE -> L.t("group_expenses")
        AccType.INCOME -> L.t("group_incomes")
        AccType.ASSET -> L.t("group_assets")
        AccType.LIABILITY -> L.t("group_liabilities")
        AccType.EQUITY -> L.t("group_equity")
    }
}
