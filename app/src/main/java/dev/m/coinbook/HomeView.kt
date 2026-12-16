package dev.m.coinbook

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

    internal fun MainActivity.monthBar(): FrameLayout {
        // 换月要丢掉「某一天」——日号只对当前这个月有意义，留着会变成「下个月 6 日」的隐身筛选
        fun go(delta: Long) {
            month = month.plusMonths(delta)
            if (dimFilters.any { it.day != null }) dimFilters = dimFilters.filterNot { it.day != null }
            showPage(page)
        }
        val slot = dp(Size.iconButton)
        val bar = FrameLayout(this).apply {
            background = roundBg(0x00000000, Shape.M, c.outlineVariant)
            setPadding(dp(Space.xs), dp(Space.xs), dp(Space.xs), dp(Space.xs))
        }
        bar.addView(
            iconButton(R.drawable.ic_chevron_left) { go(-1) },
            FrameLayout.LayoutParams(slot, slot, Gravity.START or Gravity.CENTER_VERTICAL)
        )
        bar.addView(
            txt(L.monthLabel(month), TypeRole.BodyMedium.size, c.onSurface, true).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                // 两侧各让出「按钮 + 一点」，长月名也不会盖到箭头上
                setPadding(dp(Size.iconButton), 0, dp(Size.iconButton), 0)
            },
            FrameLayout.LayoutParams(MATCH, slot, Gravity.CENTER)
        )
        bar.addView(
            iconButton(R.drawable.ic_chevron_right) { go(1) },
            FrameLayout.LayoutParams(slot, slot, Gravity.END or Gravity.CENTER_VERTICAL).apply {
                marginEnd = slot
            }
        )
        bar.addView(
            iconButton(
                R.drawable.ic_filter,
                tint = if (dimFilters.isEmpty()) c.onSurfaceVariant else c.primary
            ) { openFilterSheet() }.apply {
                contentDescription = L.t(if (dimFilters.isEmpty()) "dimensions" else "filter_title")
            },
            FrameLayout.LayoutParams(slot, slot, Gravity.END or Gravity.CENTER_VERTICAL)
        )
        return bar
    }

    /** 有筛选才出现的 chip 行：入口已经在月份条上，这里只负责「看得见、点得掉」。 */
    internal fun MainActivity.filterChipsRow(): View {
        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        for (f in dimFilters) {
            val chip = with(Components) {
                m3InputChip(
                    label = f.label,
                    selected = true,
                    // 维度 chip 点主体继续进面板；日/方向这两种快速筛选点主体就是取消
                    onBody = {
                        if (f.isDim) {
                            openFilterSheet()
                        } else {
                            dimFilters = dimFilters.filterNot { it == f }
                            showPage(0)
                        }
                    },
                    onClose = {
                        dimFilters = dimFilters.filterNot { it == f }
                        showPage(0)
                    },
                    c = c
                )
            }
            chips.addView(chip, LinearLayout.LayoutParams(WRAP, WRAP).apply {
                rightMargin = dp(Space.s)
            })
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
        }
    }

    internal fun MainActivity.monthSwitcher(): LinearLayout {
        // M3 里月份切换不是一个自带底色的长胶囊：用 1dp 描边的 outlined 容器，
        // 让它在页面上"退后"，视觉焦点留给金额。
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundBg(0x00000000, Shape.M, c.outlineVariant)
            setPadding(dp(Space.xs), dp(Space.xs), dp(Space.xs), dp(Space.xs))
        }
        // 换月要丢掉「某一天」——日号只对当前这个月有意义，留着会变成「下个月 6 日」的隐身筛选
        fun go(delta: Long) {
            month = month.plusMonths(delta)
            if (dimFilters.any { it.day != null }) dimFilters = dimFilters.filterNot { it.day != null }
            showPage(page)
        }
        val prev = iconButton(R.drawable.ic_chevron_left) { go(-1) }
        val next = iconButton(R.drawable.ic_chevron_right) { go(1) }
        val label = txt(L.monthLabel(month), TypeRole.BodyMedium.size, c.onSurface, true).apply { gravity = Gravity.CENTER }
        row.addView(prev, LinearLayout.LayoutParams(dp(Size.iconButton), dp(Size.iconButton)))
        row.addView(label, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(next, LinearLayout.LayoutParams(dp(Size.iconButton), dp(Size.iconButton)))
        return row
    }

    internal fun MainActivity.iconButton(res: Int, tint: Int = c.onSurface, action: () -> Unit): ImageView =
        ImageView(this).apply {
            setImageResource(res)
            setColorFilter(tint)
            // M3 icon button：24dp 图标装在 40dp 容器里（padding = (40-24)/2 = 8）
            val p = dp((Size.iconButton - Size.icon) / 2f)
            setPadding(p, p, p, p)
            background = rippleBg(0x00000000, Shape.FULL, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { action() }
        }

    internal fun MainActivity.sectionLabel(s: String): TextView =
        txt(s, TypeRole.LabelMedium.size, c.onSurfaceVariant, true)

    internal fun MainActivity.emptyCard(msg: String): LinearLayout {
        val v = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.l), dp(Space.xxl), dp(Space.l), dp(Space.xxl))
        }
        v.addView(
            txt(msg, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(Space.m), 0, 0)
            }
        )
        return v
    }

    // ---------------------------------------------------------------- home

    internal fun MainActivity.homePage(): View {
        refundMarks = store.refundMap()
        discountMarks = store.discountMap()
        rowViews.clear()
        hoveredRows.clear()
        rowOrder.clear()
        rowRecords.clear()
        val (sv, col) = pageScroll()
        // 下滑收起右下角的「+」，上滑或回到顶部再出现，避免挡住列表
        var lastScroll = 0
        sv.setOnScrollChangeListener { _, _, y, _, _ ->
            val dy = y - lastScroll
            if (dy > dp(Space.m) && y > dp(Size.topBarCollapsed)) {
                setFabScrolled(true)
            } else if (dy < -dp(Space.m) || y <= dp(Space.s)) {
                setFabScrolled(false)
            }
            lastScroll = y
            // 这里替换了 pageScroll 里挂的监听器，大标题收起要照旧执行
            if (page == buildingPage) applyAppBarHeight(y)
        }
        // 月份条与筛选入口共用一行（省一整行）；chip 行只在真的有筛选时才出现。
        // 宽屏时它们属于**左栏的列表**；右栏是选中项的详情（没选中时显示本月概况）。
        // 窄屏两栏都指向同一个 col，顺序与以前完全一致。
        val wide = isExpandedWindow()
        val listCol = if (wide) LinearLayout(this).apply { orientation = LinearLayout.VERTICAL } else col
        val overview = if (wide) LinearLayout(this).apply { orientation = LinearLayout.VERTICAL } else col
        listCol.addView(monthBar(), lpw(top = Space.xs))
        if (dimFilters.isNotEmpty()) listCol.addView(filterChipsRow(), lpw(top = Space.s))

        val exp = store.expenseOf(month, dimWithDay)
        val inc = store.incomeOf(month, dimWithDay)

        // 预算：按科目设了就用「已设科目的额度合计 / 这些科目的已花」，没设过才回落到旧的单一总额。
        // （用「全月支出 vs 部分科目额度」比会把没设预算的科目也算成超支，看着莫名其妙。）
        val budgets = store.budgetsOf(month)
        val budgetSpend = store.subjectSpendOf(month, dimWithDay)
        val budgetTotalMinor = if (budgets.isEmpty()) {
            Math.round(store.budget * 100.0)
        } else {
            budgets.values.sum()
        }
        val budgetUsedMinor = if (budgets.isEmpty()) {
            Math.round(exp * 100.0)
        } else {
            budgets.keys.sumOf { budgetSpend[it] ?: 0L }
        }

        // Hero 卡片：XL(28dp) 圆角 + primaryContainer，数字用 700 字重压住版面。
        // 内边距 24 → 16：这块是首屏最贵的地方，收的都是白边。
        // 预算入口从 32dp 的 chip 挪到金额右侧的图标按钮——一个动作不值得占一整行。
        // 整块可点 = 「只看支出」。选中给 2dp 描边，光靠数字没法表达「我正在筛」。
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = if (chosenKind == FlowKind.EXPENSE) {
                roundBg(c.primaryContainer, Shape.XL, c.onPrimaryContainer)
            } else {
                roundBg(c.primaryContainer, Shape.XL)
            }
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
            isClickable = true
            setOnClickListener { toggleKind(FlowKind.EXPENSE) }
        }
        card.addView(txt(expenseLabel(), TypeRole.BodyMedium.size, withAlpha(c.onPrimaryContainer, 0.78f), true))
        val amountRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        amountRow.addView(
            txt(money(exp), TypeRole.DisplaySmall.size, c.onPrimaryContainer, heavy = true).apply {
                setPadding(0, dp(Space.xxs), 0, 0)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        amountRow.addView(
            iconButton(R.drawable.ui_budget, tint = c.onPrimaryContainer) { askBudget() }.apply {
                contentDescription = L.t(if (budgetTotalMinor > 0) "set_budget" else "budget_hint")
            },
            LinearLayout.LayoutParams(dp(Size.iconButton), dp(Size.iconButton)).apply {
                marginStart = dp(Space.s)
            }
        )
        card.addView(amountRow)
        // 已经设了预算才画进度条；没设的话整张卡就是「一个大数字 + 一个按钮」
        if (budgetTotalMinor > 0) {
            card.addView(budgetBlock(budgetUsedMinor / 100.0, budgetTotalMinor / 100.0))
        }
        overview.addView(card, lpw(top = Space.cardGap))

        // 收入 / 结余做成两块 tonal tile：给动态色多两个角色（secondary / tertiary），
        // 也让 hero 卡片不再塞三行信息。
        val tiles = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        tiles.addView(
            statTile(
                incomeLabel(), money(inc), c.secondaryContainer, c.onSecondaryContainer,
                selected = chosenKind == FlowKind.INCOME,
                onClick = { toggleKind(FlowKind.INCOME) }
            ),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { rightMargin = dp(Space.s) }
        )
        // 结余是「往下看」的入口，不是筛选：点它去报表页（净资产 / 账户余额），所以带箭头
        tiles.addView(
            statTile(
                balanceLabel(), money(inc - exp), c.tertiaryContainer, c.onTertiaryContainer,
                onClick = { panes.openReports() },
                chevron = true
            ),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(Space.s) }
        )
        overview.addView(tiles, lpw(top = Space.cardGap))

        budgetCard(budgets, budgetSpend)?.let { overview.addView(it, lpw(top = Space.cardGap)) }

        // 日历：默认收起成一行（今天/选中日那一周），点表头展开成整月。
        // 数字只跟维度筛选走（它自己就是按天分的）；点某天 = 把「某一天」加进筛选，再点一次取消。
        overview.addView(
            HomeCalendarCard(
                this, c, store, month, dimOnly, chosenDay,
                expanded = calendarExpanded,
                onToggleExpand = { calendarExpanded = it },
                onPickDay = { toggleDay(it) }
            ),
            lpw(top = Space.cardGap)
        )

        val recs = store.monthRecords(month, dimFilters)
        val entrance = ArrayList<View>()
        val sorted = recs.sortedWith(
            compareByDescending<Record> { it.date }.thenByDescending { it.id }
        )

        // M3 区块标题：titleSmall / onSurfaceVariant，右侧计数用 bodyMedium。
        // 宽屏时它是右栏的第一块，顶部间距跟左栏的 hero card 对齐（都用 cardGap）。
        val head = with(Components) { m3SectionHeader(L.t("recent"), "${sorted.size}", c) }
        listCol.addView(
            head,
            lpw(top = if (wide) Space.s else Space.sectionGap, bottom = Space.xxs)
        )

        if (sorted.isEmpty()) {
            // 「还没有记录」和「筛选后没剩下」是两件事，别用同一句话搪塞
            val msg = if (dimFilters.isEmpty()) L.t("no_records") else L.t("no_match")
            listCol.addView(emptyCard(msg), lpw(top = Space.s))
        } else {
            for (group in sorted.groupBy { it.date }) {
                listCol.addView(dayHeader(group.key, group.value), lpw(top = Space.xl, bottom = Space.xxs))
                for (r in group.value) {
                    val row = recordRow(r)
                    listCol.addView(row, lpw())
                    entrance.add(row)
                    rowOrder.add(r.id)
                    rowRecords[r.id] = r
                }
            }
        }
        splitMode = wide
        if (wide) {
            // 右栏：默认「本月概况」，选中一条后换成详情。宽度 380–560dp（内容的 42%）。
            val paneW = minOf(dp(Size.paneMax), maxOf(dp(Size.paneMin), (contentWidthPx() * 0.42f).toInt()))
            val host = FrameLayout(this)
            host.addView(overview, FrameLayout.LayoutParams(MATCH, WRAP))
            overviewPane = overview
            paneHost = host
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(listCol, LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(host, LinearLayout.LayoutParams(paneW, WRAP).apply {
                leftMargin = dp(Space.l)
            })
            col.addView(row)
            // 从编辑页回来时保留选中；重新取一次投影，避免详情里还是旧金额
            val rec = selectedRecord?.let { old -> store.live().firstOrNull { it.id == old.id } }
            if (rec != null) {
                selectedEntryId = rec.id
                selectedRecord = rec
                showDetailPane(rec)
            } else {
                selectedEntryId = -1L
                selectedRecord = null
            }
        } else {
            splitMode = false
            paneHost = null
            overviewPane = null
            selectedEntryId = -1L
            selectedRecord = null
        }
        if (Motion.enabled(this)) {
            entrance.forEachIndexed { i, row ->
                row.alpha = 0f
                row.translationY = dpf(12f)
                row.animate().alpha(1f).translationY(0f)
                    .setStartDelay((i * 22L).coerceAtMost(240L))
                    .setDuration(Motion.scaled(this, Motion.MEDIUM1))
                    .setInterpolator(Motion.standardDecelerate)
                    .start()
            }
        }
        return sv
    }

    /**
     * 收入 / 结余的小卡片：L(16dp) 圆角 + tonal 容器色。
     * 这块存在的意义是让动态色用上 secondary / tertiary 两个角色——
     * 之前全 App 只有 primary 与 secondary 两族颜色，层级自然拉不开。
     */
    /**
     * 首页的一块 tonal tile。
     *
     * - [selected] 用 2dp 描边表示「这条筛选正开着」（不能靠数字表达）；
     * - [onClick] 非空才可点，交给 `rippleBg` 的状态层；
     * - [chevron] 给「点进去还有下一页」的入口（结余 → 报表页）。
     */
    // ---- 宽屏首页：列表 + 详情 ----

    /** 选中一条：右栏换成详情、行高亮；再点同一条取消。编辑面板开着时不响应。 */
    internal fun MainActivity.selectEntry(r: Record) {
        if (!splitMode || editingInPane) return
        // 右栏开着报表面板时点了一条记录：先收面板回到首页，再选中这一条
        if (secondaryPane != null) panes.closeSecondaryPane(rebuild = false)
        if (selectedEntryId == r.id) {
            clearSelection()
            return
        }
        selectedEntryId = r.id
        selectedRecord = r
        refreshRowPaint()
        showDetailPane(r)
        // 让方向键从这里继续走（焦点 = 选中）
        rowViews[r.id]?.requestFocus()
    }

    /** 回到「本月概况」，并清掉选中态。 */
    internal fun MainActivity.clearSelection() {
        selectedEntryId = -1L
        selectedRecord = null
        refreshRowPaint()
        val host = paneHost ?: return
        val overview = overviewPane ?: return
        host.removeAllViews()
        host.addView(overview, FrameLayout.LayoutParams(MATCH, WRAP))
    }

    internal fun MainActivity.showDetailPane(r: Record) {
        val host = paneHost ?: return
        host.removeAllViews()
        host.addView(
            HomeDetail.build(
                this, c, store, r,
                onEdit = { panes.openEditor(r, null) },
                onDelete = { confirmDelete(r) },
                onClose = { clearSelection() }
            ),
            FrameLayout.LayoutParams(MATCH, WRAP)
        )
    }

    /** 选中态用 secondaryContainer 圆角底；未选中的行保持水波纹。 */
    internal fun MainActivity.refreshRowPaint() {
        for ((id, v) in rowViews) {
            v.background = if (id == selectedEntryId) {
                roundBg(c.secondaryContainer, Shape.M)
            } else {
                rippleBg(0x00000000, 0f, withAlpha(c.onSurface, StateLayer.PRESSED))
            }
        }
    }

    /** 鼠标悬停（WSA / 桌面）：只叠一层 6% 的 foreground，不抢选中态与按压反馈。 */
    internal fun MainActivity.setRowHover(id: Long, hovered: Boolean) {
        if (hovered) hoveredRows.add(id) else hoveredRows.remove(id)
        val v = rowViews[id] ?: return
        v.foreground = if (hovered && id != selectedEntryId) {
            roundBg(withAlpha(c.onSurface, 0.06f), Shape.M)
        } else {
            null
        }
    }

    internal fun MainActivity.statTile(
        label: String,
        value: String,
        container: Int,
        on: Int,
        selected: Boolean = false,
        onClick: (() -> Unit)? = null,
        chevron: Boolean = false
    ): LinearLayout {
        val v = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = when {
                selected -> roundBg(container, Shape.L, on)
                onClick != null -> rippleBg(container, Shape.L, withAlpha(on, StateLayer.PRESSED))
                else -> roundBg(container, Shape.L)
            }
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
            if (onClick != null) {
                isClickable = true
                setOnClickListener { onClick() }
            }
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(
            txt(label, TypeRole.BodySmall.size, withAlpha(on, 0.8f), true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        if (chevron) {
            head.addView(
                ImageView(this).apply {
                    setImageResource(R.drawable.ic_chevron_right)
                    setColorFilter(withAlpha(on, 0.8f))
                },
                LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall))
            )
        }
        v.addView(head)
        v.addView(
            txt(value, TypeRole.TitleLarge.size, on, heavy = true).apply { setPadding(0, dp(Space.xs), 0, 0) }
        )
        return v
    }

    /** 选了某一天时，三个数字的抬头换成「那一天」，免得「本月支出」下面躺着一个日数字。 */
    internal fun MainActivity.daySuffix(): String? =
        chosenDay?.let { d -> L.dateShort(month.atDay(d)) }

    internal fun MainActivity.expenseLabel(): String =
        daySuffix()?.let { String.format(L.t("expense_on"), it) } ?: L.t("expense_month")

    internal fun MainActivity.incomeLabel(): String =
        daySuffix()?.let { String.format(L.t("income_on"), it) } ?: L.t("income_month")

    internal fun MainActivity.balanceLabel(): String =
        daySuffix()?.let { String.format(L.t("balance_on"), it) } ?: L.t("balance")

    /**
     * 日历点某天：同一天再点一次取消，换一天就是替换。
     * 日号只在当前月有意义，所以换月时会清掉（见 [monthSwitcher]）。
     */
    internal fun MainActivity.toggleDay(dayOfMonth: Int) {
        val already = chosenDay == dayOfMonth
        dimFilters = dimFilters.filterNot { it.day != null } +
            if (already) {
                emptyList()
            } else {
                listOf(
                    DimFilter(
                        isProject = false,
                        id = dayOfMonth.toLong(),
                        label = L.dateShort(month.atDay(dayOfMonth)),
                        day = dayOfMonth
                    )
                )
            }
        showPage(0)
    }

    /** 点顶部「支出 / 收入」：切换方向筛选（两者互斥），再点一次取消。 */
    internal fun MainActivity.toggleKind(kind: FlowKind) {
        val already = chosenKind == kind
        dimFilters = dimFilters.filterNot { it.kind != null } +
            if (already) {
                emptyList()
            } else {
                listOf(
                    DimFilter(
                        isProject = false,
                        id = if (kind == FlowKind.EXPENSE) 1L else 2L,
                        label = L.t(if (kind == FlowKind.EXPENSE) "only_expense" else "only_income"),
                        kind = kind
                    )
                )
            }
        showPage(0)
    }

    internal fun MainActivity.budgetBlock(exp: Double, total: Double): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(Space.l), 0, 0)
            isClickable = true
            setOnClickListener { askBudget() }
        }
        val over = exp > total
        val left = total - exp

        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(
            txt("${L.t("budget")} ${money(total)}", TypeRole.BodySmall.size, withAlpha(c.onPrimaryContainer, 0.75f)),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        top.addView(
            txt(
                "${if (over) L.t("budget_over") else L.t("budget_left")} ${money(abs(left))}",
                11.5f,
                if (over) c.error else c.onPrimaryContainer,
                true
            )
        )
        wrap.addView(top)

        val bar = BarView(this).apply {
            trackColor = withAlpha(c.onPrimaryContainer, 0.22f)
            fillColor = if (over) c.error else c.onPrimaryContainer
            ratio = if (total > 0) (exp / total).toFloat() else 0f
        }
        wrap.addView(bar, LinearLayout.LayoutParams(MATCH, dp(Space.s)).apply { topMargin = dp(Space.s) })
        return wrap
    }

    /**
     * 按科目的预算进度：只有设了科目预算才出现。
     * 每行 = 科目名 + 已花/额度 + 细进度条（超支整行转 error 色）。
     */
    internal fun MainActivity.budgetCard(budgets: Map<Long, Long>, spend: Map<Long, Long>): View? {
        if (budgets.isEmpty()) return null
        val accs = store.accountMap()

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainer, Shape.L)
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
        }
        box.addView(sectionLabel(L.t("budget")).apply { setPadding(0, 0, 0, dp(Space.xs)) })
        for ((accId, limit) in budgets.entries.sortedBy { it.key }) {
            val a = accs[accId] ?: continue
            val used = spend[accId] ?: 0L
            val over = used > limit
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(Space.s), 0, dp(Space.s))
            }
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            line.addView(txt(accountLabel(a), TypeRole.BodyMedium.size, c.onSurface), LinearLayout.LayoutParams(0, WRAP, 1f))
            line.addView(
                txt(
                    money(used / 100.0) + " / " + money(limit / 100.0),
                    12.5f,
                    if (over) c.error else c.onSurfaceVariant,
                    true
                )
            )
            row.addView(line)
            row.addView(
                BarView(this).apply {
                    trackColor = withAlpha(c.outlineVariant, 0.5f)
                    fillColor = if (over) c.error else c.primary
                    ratio = if (limit > 0) (used.toFloat() / limit) else 0f
                },
                LinearLayout.LayoutParams(MATCH, dp(Space.s)).apply { topMargin = dp(Space.s) }
            )
            box.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        return box
    }

    internal fun MainActivity.dayHeader(dateKey: String, list: List<Record>): View {
        val v = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val d = try {
            LocalDate.parse(dateKey)
        } catch (e: Exception) {
            LocalDate.now()
        }
        val dayExp = list.filter { !it.income }.sumOf { it.amount }
        val dayInc = list.filter { it.income }.sumOf { it.amount }
        val txtRight = if (dayExp > 0) "-" + money(dayExp) else if (dayInc > 0) "+" + money(dayInc) else ""
        // M3 列表子标题：与区块标题同档（titleSmall / onSurfaceVariant）
        v.addView(
            txt(L.dayLabel(d), TypeRole.TitleSmall.size, c.onSurfaceVariant, true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        v.addView(txt(txtRight, TypeRole.BodyMedium.size, c.onSurfaceVariant))
        return v
    }

    internal fun MainActivity.recordRow(r: Record): LinearLayout {
        val act = this
        // M3 列表项：**不**给每行套容器，平铺在 surface 上，靠 72dp 行高和留白分隔。
        // 之前每笔账都是一个圆角卡片，整页像一堆积木叠在一起，视觉上又碎又重。
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rippleBg(0x00000000, 0f, withAlpha(c.onSurface, StateLayer.PRESSED))
            minimumHeight = dp(Size.listRowTwoLine)
            setPadding(0, dp(Size.listRowVertical), 0, dp(Size.listRowVertical))
            isClickable = true
            // 宽屏：点一行是「选中」，详情进右栏；手机上仍然直接进编辑页
            setOnClickListener { if (splitMode) selectEntry(r) else panes.openEditor(r, this) }
            setOnLongClickListener {
                confirmDelete(r)
                true
            }
            setOnHoverListener { _, ev ->
                when (ev.action) {
                    android.view.MotionEvent.ACTION_HOVER_ENTER -> setRowHover(r.id, true)
                    android.view.MotionEvent.ACTION_HOVER_EXIT -> setRowHover(r.id, false)
                }
                true
            }
            // 鼠标右键：编辑 / 删除（WSA 或接了鼠标的平板）
            setOnContextClickListener {
                showRowMenu(r)
                true
            }
            // 物理键盘：方向键在这里是「焦点移动」，拿到焦点就等于选中
            isFocusable = true
            defaultFocusHighlightEnabled = false
            setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus && splitMode && selectedEntryId != r.id && secondaryPane == null) {
                    selectedEntryId = r.id
                    selectedRecord = r
                    refreshRowPaint()
                    showDetailPane(r)
                }
            }
        }
        rowViews[r.id] = row
        if (selectedEntryId == r.id) row.background = roundBg(c.secondaryContainer, Shape.M)
        val cc = categoryColor(this, r.category, c)
        val badge = ImageView(this).apply {
            setImageResource(categoryIconRes(r.category))
            setColorFilter(cc)
            background = roundBg(categoryContainer(act, r.category, c), Shape.FULL)
            setPadding(dp(Space.s), dp(Space.s), dp(Space.s), dp(Space.s))
        }
        row.addView(badge, LinearLayout.LayoutParams(dp(Size.avatar), dp(Size.avatar)))

        val mid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(Space.m), 0, dp(Space.s), 0)
        }
        mid.addView(txt(L.cat(r.category), TypeRole.BodyLarge.size, c.onSurface, true))
        // 第二行：维度 · 标签 · 备注 · 退款标注（都可能为空，拼在一起省一行高度）
        val refunded = refundMarks[r.id] ?: 0L
        val discount = discountMarks[r.id] ?: 0L
        // 备注里的换行压成空格再拼：否则多行备注在列表里只显示第一行，看着像被截断
        val noteOneLine = r.note.replace(Regex("[\\r\\n]+"), " ").trim()
        // 有时刻就显示在副行最前面（Sprouts 导入的记录精确到分钟）
        val timeLabel = store.db.entry(r.id)?.timeMin?.takeIf { it.isNotEmpty() } ?: ""
        val second = listOf(timeLabel, r.dimLabel, store.tagLabelOf(r.id), noteOneLine)
            .filter { it.isNotEmpty() }.joinToString(" · ")
        if (second.isNotEmpty()) {
            mid.addView(
                txt(second, TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                }
            )
        }
        // 退款 / 折扣用气泡标出来：写在副行的逗号串里既看不见金额，也容易和备注糊在一起
        if (refunded > 0L || discount > 0L) {
            val pills = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(Space.xs), 0, 0)
            }
            if (discount > 0L) {
                pills.addView(
                    with(Components) {
                        m3StatusPill(
                            String.format(L.t("pill_discount"), money(discount / 100.0)),
                            c.tertiaryContainer, c.onTertiaryContainer
                        )
                    },
                    LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = dp(Space.xs) }
                )
            }
            if (refunded > 0L) {
                pills.addView(
                    with(Components) {
                        m3StatusPill(
                            String.format(L.t("pill_refund"), money(refunded / 100.0)),
                            c.secondaryContainer, c.onSecondaryContainer
                        )
                    },
                    LinearLayout.LayoutParams(WRAP, WRAP)
                )
            }
            mid.addView(pills, LinearLayout.LayoutParams(WRAP, WRAP))
        }
        row.addView(mid, LinearLayout.LayoutParams(0, WRAP, 1f))

        // 外币凭证按**原币**显示（`-$14.90`），折成本位币的 ≈ 只在详情页看
        val shown = if (r.currency.isNotEmpty()) {
            (if (r.income) "+" else "-") +
                Currencies.format(Math.round(r.origAmount * 100), r.currency, L.moneyLocale())
        } else {
            (if (r.income) "+" else "-") + money(r.amount)
        }
        row.addView(
            txt(
                shown,
                16f,
                if (r.income) c.tertiary else c.onSurface,
                medium = true,
                heavy = true
            )
        )
        return row
    }

    // ---------------------------------------------------------------- stats

    /** 统计页的区间说明：2026-11-30 至 2026-12-06（本周）。 */
