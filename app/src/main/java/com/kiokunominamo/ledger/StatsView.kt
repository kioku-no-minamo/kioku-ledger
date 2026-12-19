package com.kiokunominamo.ledger

import android.app.Activity
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

/**
 * 统计页（3.44 起是真正的页面类——原来是挂在 MainActivity 上的扩展函数）。
 *
 * 渲染靠宿主 Activity 提供页边距 / 滚动 / 月份切换等 helper；统计口径 [MainActivity.statsPeriod]、
 * 月份、维度筛选仍由 Activity 持有（切走再回来不丢）。
 *
 * 3.57 起按 M3 Expressive 重排层级（对齐 ReportsPage）：
 * - 「支出合计」独占 primaryContainer 非对称大圆角 hero（48/48/16/48），DisplayMedium 强调数字；
 *   日期区间 / 日均 / 笔数作为 supporting info 收进 hero 的内嵌面板，不再和图表抢同级卡片；
 * - 口径切换改用 M3E connected button group：仍在页首，但比 hero 退后一档；
 * - 环形图 / 趋势 / 分类明细各自是 28dp 中性卡，标题统一 primary 竖条 + TitleLarge，
 *   图例 / 图表 / 分类行用 Shape.L 的 surfaceContainerHigh 内嵌面板；
 * - 空状态是带 Minamo Drop 水印的 28dp 卡片，不再是只有一行灰字。
 */
internal class StatsPage(private val act: MainActivity) {

    private val ctx: Activity get() = act
    private val c get() = act.c
    private val store get() = act.store
    private val month get() = act.month
    private val filters get() = act.dimFilters
    private val period get() = act.statsPeriod

    /** 入场动效队列：所有视图构建完、add 完再统一播；减少动态效果时整队跳过。 */
    private val entrances = ArrayList<Pair<View, Int>>()

    private fun rangeText(from: LocalDate, to: LocalDate): String =
        String.format(L.t("stats_range"), from.toString(), to.toString())

    fun build(): View {
        val (sv, col) = act.pageScroll()
        val wide = ctx.isExpandedWindow()
        // 宽屏下把口径控件收在图表左栏的宽度内并左对齐（原来它们就住在左栏里），
        // 不让三段选择器在 800dp 宽屏上拉成一条；hero 仍占整行，是页面唯一的主结论。
        val chartsW = if (wide) {
            minOf(
                ctx.dp(Size.statsChartsMax),
                ((ctx.contentWidthPx() - ctx.dp(Space.l)) * 0.45f).toInt()
            )
        } else {
            MATCH
        }

        // 口径切换：月 / 周 / 年。周取本周（周一至周日），年取所选月份的年份。
        // M3E connected button group：40dp 高、选中项 morph 成 FULL 胶囊、组内 2dp 缝隙。
        val seg = with(Components) {
            ctx.m3ConnectedButtonGroup(
                listOf(
                    L.t("stats_period_month"),
                    L.t("stats_period_week"),
                    L.t("stats_period_year")
                ),
                period,
                c
            ) { i ->
                act.statsPeriod = i
                act.showPage(act.page)
            }
        }
        col.addView(seg, LinearLayout.LayoutParams(chartsW, WRAP).apply { topMargin = ctx.dp(Space.l) })
        if (period == 0) {
            col.addView(
                act.monthSwitcher(),
                LinearLayout.LayoutParams(chartsW, WRAP).apply { topMargin = ctx.dp(Space.s) }
            )
        }

        val today = LocalDate.now()
        val range: Pair<LocalDate, LocalDate> = when (period) {
            1 -> today.with(DayOfWeek.MONDAY).let { it to it.plusDays(6) }
            2 -> LocalDate.of(month.year, 1, 1) to LocalDate.of(month.year, 12, 31)
            else -> month.atDay(1) to month.atEndOfMonth()
        }

        // 统计只算支出；筛选维度/标签时跟首页保持一致
        val exp = store.recordsIn(range.first, range.second, filters).filter { !it.income }
        val total = exp.sumOf { it.amount }
        if (exp.isEmpty()) {
            val empty = emptyState(range)
            entrances.add(empty to 0)
            col.addView(empty, act.lpw(top = Space.m))
            playEntrances()
            return sv
        }

        // 多腿 / 拆分类凭证的 Record.parts 按每条损益腿拆开统计；简单凭证回落到 category + amount。
        val byCat = exp.flatMap { r ->
            if (r.parts.isEmpty()) listOf(r.category to r.amount)
            else r.parts.map { it.category to it.amount }
        }.groupBy({ it.first }, { it.second })
            .map { it.key to it.value.sum() }
            .sortedByDescending { it.second }

        // 日均 / 笔数并进 hero 的 supporting info，环形图不再重复总额。
        val days = when (period) {
            1 -> 7
            2 -> range.second.dayOfYear
            else -> if (YearMonth.from(today) == month) today.dayOfMonth else month.lengthOfMonth()
        }
        val avg = total / days.coerceAtLeast(1)

        val hero = heroCard(total, avg, exp.size, range)
        col.addView(hero, act.lpw(top = Space.m))
        entrances.add(hero to 0)

        // 环形图中心不再重复总额（hero 已讲），改讲「最大分类占多少」。
        val donut = DonutView(ctx).apply {
            emptyColor = withAlpha(c.onSurfaceVariant, 0.12f)
            cTop = c.onSurface
            cSub = c.onSurfaceVariant
            val top = byCat.first()
            centerTop = "${pctOf(top.second, total)}%"
            centerSub = L.cat(top.first)
            val summary = byCat.joinToString(", ") { "${L.cat(it.first)} ${pctOf(it.second, total)}%" }
            contentDescription = String.format(L.t("stats_donut_a11y"), summary)
        }
        donut.setData(byCat.map { it.second.toFloat() to categoryColorChart(ctx, it.first, c) })
        entrances.add(donut to 1)
        val donutCard = donutCard(donut, byCat, total, range)

        val catCard = categoryCard(byCat, total)

        val trend = TrendView(ctx).apply {
            barColor = withAlpha(c.primary, 0.45f)
            barColorCurrent = c.primary
            labelColor = c.onSurfaceVariant
        }
        val (trendTitle, trendRange) = fillTrend(trend, today)
        trend.contentDescription = trendTitle
        entrances.add(trend to 2)
        val trendCard = trendCard(trend, trendRange)

        // 宽屏（≥840dp）：左栏「环形图 + 趋势」，右栏分类明细；窄屏保持单列
        // 「环形图 → 分类明细 → 趋势」，与原顺序一致。
        if (wide) {
            val chartsCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            val listCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            addSection(chartsCol, L.t("stats_by_cat"), top = 0f)
            chartsCol.addView(donutCard, LinearLayout.LayoutParams(MATCH, WRAP))
            addSection(chartsCol, trendTitle)
            chartsCol.addView(
                trendCard,
                LinearLayout.LayoutParams(MATCH, WRAP)
            )
            addSection(listCol, L.t("category"), "${byCat.size}", top = 0f)
            listCol.addView(catCard, LinearLayout.LayoutParams(MATCH, WRAP))
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(chartsCol, LinearLayout.LayoutParams(chartsW, WRAP))
            row.addView(listCol, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                leftMargin = ctx.dp(Space.l)
            })
            col.addView(row, act.lpw(top = Space.xl))
        } else {
            addSection(col, L.t("stats_by_cat"))
            col.addView(donutCard, act.lpw())
            addSection(col, L.t("category"), "${byCat.size}")
            col.addView(catCard, act.lpw())
            addSection(col, trendTitle)
            col.addView(trendCard, act.lpw())
        }

        // ---------------- 更多视角：Sankey / Chord / Heatmap / Radial Bar ----------------
        // 同一批支出凭证（Record → Entry）与同一维度筛选；四张图用连接的 tab 组切换，
        // 避免统计页拉成四屏长。选中状态存在 Activity（切页 / 换周期回来还在）。
        val accMap = store.accountMap()
        val byId = store.visibleEntries().associateBy { it.id }
        val expEntries = exp.mapNotNull { byId[it.id] }
        val graphData = buildFlowGraph(StatsCharts.expenseFlows(expEntries, accMap), accMap)
        val slices = StatsCharts.expenseSlices(expEntries, accMap)
        val heatCells = StatsCharts.expenseHeat(expEntries, accMap)
        val byDow = StatsCharts.expenseByWeekday(expEntries, accMap)

        addSection(col, L.t("stats_more_charts"))
        val tabWrap = FrameLayout(ctx)
        val tabLabels = listOf(
            L.t("stats_tab_sankey"),
            L.t("stats_tab_chord"),
            L.t("stats_tab_heat"),
            L.t("stats_tab_radial")
        )
        val chartCards = listOf(
            sankeyCard(graphData) { openChartFocus(0, graphData, heatCells, slices, byDow) },
            chordCard(graphData) { openChartFocus(1, graphData, heatCells, slices, byDow) },
            heatmapCard(heatCells, slices) { openChartFocus(2, graphData, heatCells, slices, byDow) },
            radialCard(byDow) { openChartFocus(3, graphData, heatCells, slices, byDow) }
        )
        fun applyChartMode(i: Int) {
            val m = i.coerceIn(0, 3)
            act.statsChartMode = m
            tabWrap.removeAllViews()
            tabWrap.addView(
                with(Components) {
                    ctx.m3ConnectedButtonGroup(tabLabels, m, c) { applyChartMode(it) }
                },
                FrameLayout.LayoutParams(MATCH, WRAP)
            )
            chartCards.forEachIndexed { idx, card ->
                card.visibility = if (idx == m) View.VISIBLE else View.GONE
            }
        }
        col.addView(tabWrap, act.lpw(top = Space.s))
        chartCards.forEachIndexed { i, card ->
            card.visibility = if (i == act.statsChartMode.coerceIn(0, 3)) View.VISIBLE else View.GONE
            col.addView(card, act.lpw(top = Space.m))
        }
        applyChartMode(act.statsChartMode)
        entrances.add(chartCards[act.statsChartMode.coerceIn(0, 3)] to 8)

        playEntrances()
        return sv
    }

    /**
     * 页面级区块头：primary 竖条 + TitleLarge 强调标题 + 可选 trailing（对齐 ReportsPage 的 section）。
     * 放在 28dp 卡片**外**，这样标题文字与卡内内容（卡内边距 16 + 页面 16）左沿对齐，而不是缩进在卡片里。
     */
    private fun addSection(
        parent: LinearLayout,
        title: String,
        trailing: String = "",
        top: Float = Space.xl
    ) {
        parent.addView(
            with(Components) { ctx.m3SectionHeader(title, trailing, c) },
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = ctx.dp(top)
                bottomMargin = ctx.dp(Space.m)
            }
        )
    }

    // ---------------------------------------------------------------- M3E 主结论

    /**
     * 主结论 hero：primaryContainer + 非对称大圆角（TL/TR/BL 48、BR 16），与 ReportsPage 的净资产 hero
     * 同一语言。DisplayMedium 金额按宽度自动缩字；日期区间 + 日均 / 笔数放在 Shape.L 的内嵌面板里。
     */
    private fun heroCard(
        total: Double,
        avg: Double,
        count: Int,
        range: Pair<LocalDate, LocalDate>
    ): FrameLayout {
        val hero = FrameLayout(ctx).apply {
            background = ctx.roundBgCorners(
                c.primaryContainer,
                floatArrayOf(Shape.XXL, Shape.XXL, Shape.L, Shape.XXL)
            )
            clipToOutline = true
            setPadding(ctx.dp(Space.xl), ctx.dp(Space.l), ctx.dp(Space.xl), ctx.dp(Space.xl))
        }
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        // 紧凑栈 + 右侧浮盘：标签 → 8dp → 金额；品牌圆盘不参与行高，标签 / 金额右侧留出它 + 12dp。
        body.addView(
            ctx.txt(
                L.t("group_expenses") + " · " + L.t("total"),
                TypeRole.LabelLarge.size,
                c.onPrimaryContainer,
                heavy = true
            ),
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                rightMargin = ctx.dp(Size.heroOrb + Space.m)
            }
        )
        // 品牌细节：与 Reports hero 一致，用 tertiaryContainer 圆盘装 Minamo Drop。
        val orb = FrameLayout(ctx).apply {
            background = ctx.roundBg(c.tertiaryContainer, Shape.FULL)
        }
        orb.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.brand_minamo_mark)
                setColorFilter(c.onTertiaryContainer)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            FrameLayout.LayoutParams(ctx.dp(Size.icon + Space.m), ctx.dp(Size.icon + Space.m), Gravity.CENTER)
        )
        body.addView(
            autoAmount(act.money(total), TypeRole.DisplayMedium, 28f, c.onPrimaryContainer),
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = ctx.dp(Space.s)
                rightMargin = ctx.dp(Size.heroOrb + Space.m)
            }
        )
        body.addView(
            ctx.txt(
                rangeText(range.first, range.second),
                TypeRole.BodyMedium.size,
                withAlpha(c.onPrimaryContainer, 0.78f)
            ),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.xs) }
        )

        val metrics = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            background = ctx.roundBg(withAlpha(c.onPrimaryContainer, 0.09f), Shape.L)
            setPadding(ctx.dp(Space.m), ctx.dp(Space.m), ctx.dp(Space.m), ctx.dp(Space.m))
        }
        metrics.addView(
            metricCell(L.t("stats_avg"), act.money(avg), c.onPrimaryContainer),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { rightMargin = ctx.dp(Space.m) }
        )
        metrics.addView(
            metricCell(L.t("stats_count"), count.toString(), c.onPrimaryContainer),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        body.addView(metrics, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.l) })
        hero.addView(body, FrameLayout.LayoutParams(MATCH, WRAP))
        hero.addView(
            orb,
            FrameLayout.LayoutParams(
                ctx.dp(Size.heroOrb), ctx.dp(Size.heroOrb), Gravity.TOP or Gravity.END
            )
        )
        return hero
    }

    /** hero 内嵌面板里的一格：小标签 + 可缩的强调数字（与 ReportsPage.statCell 同一做法）。 */
    private fun metricCell(label: String, value: String, color: Int): LinearLayout {
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(ctx.txt(label, TypeRole.BodySmall.size, withAlpha(color, 0.72f), medium = true))
        col.addView(
            autoAmount(value, TypeRole.TitleLarge, 15f, color),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.xs) }
        )
        return col
    }

    // ---------------------------------------------------------------- 图表卡

    /**
     * 环形图卡：28dp 中性卡 + 当前区间副标题；图例收进 surfaceContainerHigh 面板。
     * 卡片标题由页面的 [addSection] 提供（primary 竖条 + TitleLarge）。
     * 图例只列前 4 个分类（完整金额 / 占比在分类明细卡里），避免和图下那张明细卡重复一整份列表。
     */
    private fun donutCard(
        donut: DonutView,
        byCat: List<Pair<String, Double>>,
        total: Double,
        range: Pair<LocalDate, LocalDate>
    ): LinearLayout {
        val card = with(Components) { ctx.m3Card(c.surfaceContainerLow) }
        card.addView(
            ctx.txt(rangeText(range.first, range.second), TypeRole.BodyMedium.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(MATCH, WRAP)
        )
        card.addView(
            donut,
            LinearLayout.LayoutParams(MATCH, ctx.dp(Size.donutChart)).apply { topMargin = ctx.dp(Space.m) }
        )
        card.addView(
            legendPanel(byCat, total),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.s) }
        )
        return card
    }

    /** 环形图图例：所有分类（每段颜色都有文字），两列紧凑网格，色点 + 分类名 + 占比。 */
    private fun legendPanel(byCat: List<Pair<String, Double>>, total: Double): LinearLayout {
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainerHigh, Shape.L)
            setPadding(ctx.dp(Space.m), ctx.dp(Space.s), ctx.dp(Space.m), ctx.dp(Space.s))
        }
        byCat.chunked(2).forEachIndexed { rowIndex, chunk ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            chunk.forEachIndexed { colIndex, item ->
                val cell = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                cell.addView(
                    View(ctx).apply {
                        background = ctx.roundBg(categoryColorChart(ctx, item.first, c), Shape.FULL)
                    },
                    LinearLayout.LayoutParams(ctx.dp(Size.legendDot), ctx.dp(Size.legendDot))
                )
                cell.addView(
                    ctx.txt(L.cat(item.first), TypeRole.BodyMedium.size, c.onSurface).apply {
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    },
                    LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = ctx.dp(Space.s) }
                )
                cell.addView(
                    ctx.txt(
                        "${pctOf(item.second, total)}%",
                        TypeRole.LabelMedium.size,
                        c.onSurfaceVariant,
                        heavy = true
                    ),
                    LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = ctx.dp(Space.xs) }
                )
                row.addView(cell, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                    if (colIndex == 0) rightMargin = ctx.dp(Space.m)
                })
            }
            panel.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = ctx.dp(if (rowIndex == 0) 0f else Space.xs)
            })
        }
        return panel
    }

    /** 趋势卡：副标题给准确区间；标题（时间口径）由页面 [addSection] 提供；图表放进 Shape.L 内嵌面板。 */
    private fun trendCard(
        trend: TrendView,
        trendRange: Pair<LocalDate, LocalDate>
    ): LinearLayout {
        val card = with(Components) { ctx.m3Card(c.surfaceContainerLow) }
        card.addView(
            ctx.txt(rangeText(trendRange.first, trendRange.second), TypeRole.BodyMedium.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(MATCH, WRAP)
        )
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainerHigh, Shape.L)
            setPadding(ctx.dp(Space.m), ctx.dp(Space.m), ctx.dp(Space.m), ctx.dp(Space.s))
        }
        panel.addView(trend, LinearLayout.LayoutParams(MATCH, ctx.dp(Size.trendChart)))
        card.addView(panel, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.m) })
        return card
    }

    /**
     * 趋势数据 + 标题 + 覆盖区间（月看最近 6 个月 / 周看最近 8 周 / 年看最近 5 年）。
     * 取数口径与原实现一致：月分支沿用 store.expenseOf(m)，周 / 年分支带当前维度筛选。
     */
    private fun fillTrend(
        trend: TrendView,
        today: LocalDate
    ): Pair<String, Pair<LocalDate, LocalDate>> = when (period) {
        1 -> {
            val thisWeek = today.with(DayOfWeek.MONDAY)
            for (i in 0..7) {
                val from = thisWeek.minusWeeks((7 - i).toLong())
                val to = from.plusDays(6)
                trend.labels.add("${from.monthValue}/${from.dayOfMonth}")
                trend.values.add(
                    store.recordsIn(from, to, filters).filter { !it.income }
                        .sumOf { it.amount }.toFloat()
                )
            }
            L.t("stats_trend_week") to (thisWeek.minusWeeks(7) to thisWeek.plusDays(6))
        }
        2 -> {
            for (i in 0..4) {
                val y = month.year - (4 - i)
                val from = LocalDate.of(y, 1, 1)
                val to = LocalDate.of(y, 12, 31)
                trend.labels.add(y.toString())
                trend.values.add(
                    store.recordsIn(from, to, filters).filter { !it.income }
                        .sumOf { it.amount }.toFloat()
                )
            }
            val firstYear = LocalDate.of(month.year - 4, 1, 1)
            val lastYear = LocalDate.of(month.year, 12, 31)
            L.t("stats_trend_year") to (firstYear to lastYear)
        }
        else -> {
            for (i in 0..5) {
                val m = month.minusMonths((5 - i).toLong())
                trend.labels.add(L.shortMonth(m))
                trend.values.add(store.expenseOf(m).toFloat())
            }
            L.t("stats_trend") to (month.minusMonths(5).atDay(1) to month.atEndOfMonth())
        }
    }

    // ---------------------------------------------------------------- 分类明细卡

    /**
     * 分类明细：28dp 中性卡（标题 + 分类数由页面 [addSection] 提供）；每一行是 16dp 圆角的
     * surfaceContainerHigh 小卡（2dp 缝隙），背景统一，不再是一条条平铺在卡面上的灰线。
     */
    private fun categoryCard(byCat: List<Pair<String, Double>>, total: Double): LinearLayout {
        val card = with(Components) { ctx.m3Card(c.surfaceContainerLow) }
        byCat.forEachIndexed { i, item ->
            val row = catRow(item.first, item.second, total)
            entrances.add(row to (3 + i))
            card.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = ctx.dp(if (i == 0) Space.none else Space.xxs)
            })
        }
        return card
    }

    /**
     * 单个分类：分类图标圆盘 + 名称（TitleMedium）+ 强调金额（TitleMedium 700，可缩字）+
     * 占比条（分类色）+ 百分比。沿用原来的金额降序与百分比取整口径，不新增点击行为。
     */
    private fun catRow(key: String, value: Double, total: Double): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainerHigh, Shape.L)
            setPadding(ctx.dp(Space.m), ctx.dp(Space.m), ctx.dp(Space.m), ctx.dp(Space.m))
        }
        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        // 与首页记录行同一套分类徽章：分类容器色 + 分类前景色，动态色下也不脏。
        top.addView(
            ImageView(ctx).apply {
                setImageResource(categoryIconRes(key))
                setColorFilter(categoryColor(ctx, key, c))
                background = ctx.roundBg(categoryContainer(ctx, key, c), Shape.FULL)
                setPadding(ctx.dp(Space.s), ctx.dp(Space.s), ctx.dp(Space.s), ctx.dp(Space.s))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(ctx.dp(Size.avatar), ctx.dp(Size.avatar))
        )
        top.addView(
            ctx.txt(L.cat(key), TypeRole.TitleMedium.size, c.onSurface).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = ctx.dp(Space.m) }
        )
        val amount = autoAmount(act.money(value), TypeRole.TitleMedium, 11f, c.onSurface)
        // 给金额一个上限，超长数字自动缩字；避免把分类名挤没。
        amount.maxWidth = ctx.dp(Size.heroOrb * 2f)
        top.addView(amount, LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = ctx.dp(Space.s) })
        row.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))

        val bottom = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val cc = categoryColorChart(ctx, key, c)
        bottom.addView(
            BarView(ctx).apply {
                trackColor = withAlpha(c.onSurfaceVariant, 0.14f)
                fillColor = cc
                ratio = if (total > 0) (value / total).toFloat() else 0f
            },
            LinearLayout.LayoutParams(0, ctx.dp(Space.s), 1f)
        )
        bottom.addView(
            ctx.txt("${pctOf(value, total)}%", TypeRole.LabelLarge.size, c.onSurfaceVariant, heavy = true),
            LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = ctx.dp(Space.s) }
        )
        row.addView(bottom, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.s) })
        return row
    }

    // ---------------------------------------------------------------- 更多视角图表

    /** 图表标签 / 图例里的紧凑金额：¥1,070.79 → ¥1.1k，¥345.69 → ¥346，小钱保留分。 */
    private fun shortMoney(minor: Long): String {
        val sym = store.currency
        val yuan = minor / 100.0
        return when {
            yuan >= 10000.0 -> String.format(Locale.US, "%s%.0fk", sym, yuan / 1000.0)
            yuan >= 1000.0 -> String.format(Locale.US, "%s%.1fk", sym, yuan / 1000.0)
            yuan >= 100.0 -> String.format(Locale.US, "%s%.0f", sym, yuan)
            else -> moneyText(minor, sym)
        }
    }

    /**
     * 把 (付款账户 → 分类) 的原始流聚合成 Sankey / Chord 用的图：
     * 来源取前 3 + Other，目标取前 4 + Other；颜色：来源用 primary/secondary/tertiary，目标用分类色，
     * 合并项统一 outline。
     */
    private fun buildFlowGraph(
        flows: List<ChartFlow>,
        acc: Map<Long, Account>
    ): FlowGraphData? {
        if (flows.isEmpty()) return null
        val sTot = LinkedHashMap<Long, Long>()
        val tTot = LinkedHashMap<Long, Long>()
        for (f in flows) {
            sTot[f.sourceId] = (sTot[f.sourceId] ?: 0L) + f.amountMinor
            tTot[f.targetId] = (tTot[f.targetId] ?: 0L) + f.amountMinor
        }
        val sBase = sTot.entries.sortedByDescending { it.value }.take(3).map { it.key to it.value }.toMutableList()
        val tBase = tTot.entries.sortedByDescending { it.value }.take(4).map { it.key to it.value }.toMutableList()
        val sOther = sTot.filterKeys { id -> sBase.none { it.first == id } }
        val tOther = tTot.filterKeys { id -> tBase.none { it.first == id } }
        val sOtherSum = sOther.values.sum()
        val tOtherSum = tOther.values.sum()
        if (sOtherSum > 0L) sBase.add(-1L to sOtherSum)
        if (tOtherSum > 0L) tBase.add(-2L to tOtherSum)

        val srcColors = listOf(c.primary, c.secondary, c.tertiary)
        var sc = 0
        val sources = sBase.map { (id, v) ->
            val color = if (id == -1L) c.outline else srcColors[(sc++).coerceAtMost(2)]
            val label = if (id == -1L) {
                L.t("cat_other") + " +" + sOther.size
            } else {
                acc[id]?.let { accountLabel(it) } ?: "—"
            }
            ChartNode(label, v, shortMoney(v), color)
        }
        val targets = tBase.map { (id, v) ->
            val a = acc[id]
            val color = if (id == -2L) c.outline else categoryColorChart(ctx, a?.legacyKey ?: "other", c)
            val label = if (id == -2L) {
                L.t("cat_other") + " +" + tOther.size
            } else {
                a?.let { accountLabel(it) } ?: "—"
            }
            ChartNode(label, v, shortMoney(v), color)
        }
        fun sIdx(id: Long): Int =
            sBase.indexOfFirst { it.first == id }.let { if (it >= 0) it else sBase.indexOfFirst { it.first == -1L } }
        fun tIdx(id: Long): Int =
            tBase.indexOfFirst { it.first == id }.let { if (it >= 0) it else tBase.indexOfFirst { it.first == -2L } }
        val links = LinkedHashMap<Pair<Int, Int>, Long>()
        for (f in flows) {
            val s = sIdx(f.sourceId)
            val t = tIdx(f.targetId)
            if (s < 0 || t < 0) continue
            links[s to t] = (links[s to t] ?: 0L) + f.amountMinor
        }
        return FlowGraphData(sources, targets, links.map { ChartLink(it.key.first, it.key.second, it.value) })
    }

    private fun chartCardShell(
        title: String,
        desc: String,
        trailing: String? = null,
        onExpand: (() -> Unit)? = null
    ): LinearLayout {
        val card = with(Components) { ctx.m3Card(c.surfaceContainerLow) }
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(
            ctx.txt(title, TypeRole.TitleMedium.size, c.onSurface, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        if (trailing != null) {
            head.addView(
                ctx.txt(trailing, TypeRole.LabelMedium.size, c.onSecondaryContainer, heavy = true).apply {
                    gravity = Gravity.CENTER
                    setPadding(ctx.dp(Space.m), ctx.dp(Space.xs), ctx.dp(Space.m), ctx.dp(Space.xs))
                    background = ctx.roundBg(c.secondaryContainer, Shape.FULL)
                },
                LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = ctx.dp(Space.s) }
            )
        }
        card.addView(head, LinearLayout.LayoutParams(MATCH, WRAP))
        card.addView(
            ctx.txt(desc, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setLineSpacing(0f, 1.12f)
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.xs) }
        )
        if (onExpand != null) {
            // 真实的动作提示：点按不是装饰，会打开一张更大的同款图。
            val hint = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            hint.addView(
                ImageView(ctx).apply {
                    setImageResource(R.drawable.ui_expand)
                    setColorFilter(c.onSurfaceVariant)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                LinearLayout.LayoutParams(ctx.dp(Size.chipIcon), ctx.dp(Size.chipIcon)).apply {
                    rightMargin = ctx.dp(Space.xs)
                }
            )
            hint.addView(
                ctx.txt(L.t("stats_tap_enlarge"), TypeRole.LabelMedium.size, c.onSurfaceVariant, medium = true)
            )
            card.addView(hint, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.s) })
            card.background = ctx.rippleBg(c.surfaceContainerLow, Shape.XL, withAlpha(c.onSurface, StateLayer.PRESSED))
            card.isClickable = true
            card.setOnClickListener { onExpand() }
            with(Components) { card.pressScale(0.985f) }
        }
        return card
    }

    private fun chartPanel(chart: View, heightPx: Int): LinearLayout {
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainerHigh, Shape.L)
            setPadding(ctx.dp(Space.s), ctx.dp(Space.s), ctx.dp(Space.s), ctx.dp(Space.s))
        }
        panel.addView(chart, LinearLayout.LayoutParams(MATCH, heightPx))
        return panel
    }

    private fun addChartEmpty(card: LinearLayout) {
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainerHigh, Shape.L)
            setPadding(ctx.dp(Space.l), ctx.dp(Space.xl), ctx.dp(Space.l), ctx.dp(Space.xl))
        }
        panel.addView(
            ctx.txt(L.t("stats_chart_empty"), TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setLineSpacing(0f, 1.12f)
            },
            LinearLayout.LayoutParams(MATCH, WRAP)
        )
        card.addView(
            panel,
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.m) }
        )
    }

    // ---------------------------------------------------------------- chart view 工厂（卡片 / 放大面板共用同一套样式）

    private fun sankeyView(graph: FlowGraphData): SankeyView = SankeyView(ctx).apply {
        this.graph = graph
        labelColor = c.onSurface
        mutedColor = c.onSurfaceVariant
        contentDescription = L.t("stats_sankey_title")
    }

    private fun chordView(graph: FlowGraphData): ChordView = ChordView(ctx).apply {
        this.graph = graph
        contentDescription = L.t("stats_chord_title")
    }

    private fun heatmapView(cells: List<ChartHeatCell>, slices: List<ChartSlice>): HeatmapView? {
        if (slices.isEmpty()) return null
        val cellMap = HashMap<Pair<Long, Int>, Long>()
        for (cell in cells) cellMap[cell.accountId to cell.weekday] = cell.amountMinor
        val top = slices.take(4)
        val rest = slices.drop(4)
        val rows = ArrayList<HeatRow>()
        for (slice in top) {
            rows.add(
                HeatRow(
                    accName(slice.accountId),
                    LongArray(7) { d -> cellMap[slice.accountId to d] ?: 0L }
                )
            )
        }
        if (rest.isNotEmpty()) {
            val vals = LongArray(7)
            for (slice in rest) {
                for (d in 0 until 7) vals[d] += cellMap[slice.accountId to d] ?: 0L
            }
            rows.add(HeatRow(L.t("cat_other") + " +" + rest.size, vals))
        }
        return HeatmapView(ctx).apply {
            this.rows = rows
            weekdayLabels = (1..7).map { L.t("week_$it") }
            primaryColor = c.primary
            surfaceColor = c.surfaceContainerHigh
            emptyCellColor = withAlpha(c.onSurfaceVariant, 0.09f)
            labelColor = c.onSurface
            mutedColor = c.onSurfaceVariant
            onSurfaceColor = c.onSurface
            onPrimaryColor = c.onPrimary
            lessText = L.t("stats_heat_less")
            moreText = L.t("stats_heat_more")
            contentDescription = L.t("stats_heat_title")
        }
    }

    private fun radialColors(): List<Int> = List(7) { i -> mix(c.primary, c.tertiary, i / 6f) }

    private fun radialView(byDow: LongArray): RadialBarView? {
        val total = byDow.sum()
        if (total <= 0L) return null
        val maxIdx = byDow.indices.maxByOrNull { byDow[it] } ?: 0
        val pct = Math.round(byDow[maxIdx] * 100.0 / total).toInt()
        val colors = radialColors()
        return RadialBarView(ctx).apply {
            values = byDow.toList()
            this.colors = colors
            trackColor = withAlpha(c.onSurfaceVariant, 0.11f)
            centerTop = "$pct%"
            centerSub = L.t("week_${maxIdx + 1}")
            centerFoot = shortMoney(total)
            titleColor = c.onSurface
            mutedColor = c.onSurfaceVariant
            contentDescription = L.t("stats_radial_title")
        }
    }

    private fun sankeyCard(graph: FlowGraphData?, onExpand: (() -> Unit)? = null): LinearLayout {
        val card = chartCardShell(
            L.t("stats_sankey_title"), L.t("stats_sankey_desc"),
            onExpand = if (graph != null) onExpand else null
        )
        if (graph == null) {
            addChartEmpty(card)
            return card
        }
        card.addView(
            chartPanel(sankeyView(graph), ctx.dp(Size.sankeyChart)),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.m) }
        )
        return card
    }

    private fun chordCard(graph: FlowGraphData?, onExpand: (() -> Unit)? = null): LinearLayout {
        val card = chartCardShell(
            L.t("stats_chord_title"), L.t("stats_chord_desc"),
            trailing = graph?.let { L.t("total") + " " + shortMoney(it.total) },
            onExpand = if (graph != null) onExpand else null
        )
        if (graph == null) {
            addChartEmpty(card)
            return card
        }
        card.addView(
            chartPanel(chordView(graph), ctx.dp(Size.chordChart)),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.m) }
        )
        card.addView(
            flowLegend(graph),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.s) }
        )
        return card
    }

    /** Chord 下方的两栏图例：左 = 付款账户，右 = 支出分类；节点颜色与丝带目标色一致。 */
    private fun flowLegend(graph: FlowGraphData): LinearLayout {
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            background = ctx.roundBg(c.surfaceContainerHigh, Shape.L)
            setPadding(ctx.dp(Space.m), ctx.dp(Space.s), ctx.dp(Space.m), ctx.dp(Space.s))
        }
        fun column(title: String, nodes: List<ChartNode>): LinearLayout {
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            col.addView(
                ctx.txt(title, TypeRole.LabelSmall.size, c.onSurfaceVariant, heavy = true)
            )
            nodes.forEachIndexed { i, node ->
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, ctx.dp(if (i == 0) Space.xs else Space.xxs), 0, 0)
                }
                row.addView(
                    View(ctx).apply { background = ctx.roundBg(node.color, Shape.FULL) },
                    LinearLayout.LayoutParams(ctx.dp(Size.legendDot), ctx.dp(Size.legendDot))
                )
                row.addView(
                    ctx.txt(node.label, TypeRole.BodySmall.size, c.onSurface).apply {
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    },
                    LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                        leftMargin = ctx.dp(Space.xs)
                        rightMargin = ctx.dp(Space.xs)
                    }
                )
                row.addView(
                    ctx.txt(node.valueText, TypeRole.LabelSmall.size, c.onSurfaceVariant, heavy = true)
                )
                col.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
            }
            return col
        }
        panel.addView(
            column(L.t("account"), graph.sources),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { rightMargin = ctx.dp(Space.m) }
        )
        panel.addView(column(L.t("category"), graph.targets), LinearLayout.LayoutParams(0, WRAP, 1f))
        return panel
    }

    private fun heatmapCard(
        cells: List<ChartHeatCell>,
        slices: List<ChartSlice>,
        onExpand: (() -> Unit)? = null
    ): LinearLayout {
        val card = chartCardShell(
            L.t("stats_heat_title"), L.t("stats_heat_desc"),
            onExpand = if (slices.isNotEmpty()) onExpand else null
        )
        val chart = heatmapView(cells, slices)
        if (chart == null) {
            addChartEmpty(card)
            return card
        }
        card.addView(
            chartPanel(chart, ctx.dp(Size.heatChart)),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.m) }
        )
        return card
    }

    private fun accName(id: Long): String =
        store.accountMap()[id]?.let { accountLabel(it) } ?: "—"

    private fun radialCard(byDow: LongArray, onExpand: (() -> Unit)? = null): LinearLayout {
        val card = chartCardShell(
            L.t("stats_radial_title"), L.t("stats_radial_desc"),
            onExpand = if (byDow.sum() > 0L) onExpand else null
        )
        val chart = radialView(byDow)
        if (chart == null) {
            addChartEmpty(card)
            return card
        }
        card.addView(
            chartPanel(chart, ctx.dp(Size.radialChart)),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.m) }
        )
        card.addView(
            weekdayLegend(byDow, radialColors()),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.s) }
        )
        return card
    }

    /**
     * 图表放大面板：和卡片同一份数据 / 同一套 chart view 样式，只把画布拉高、去掉卡片内边距。
     * 用 BottomSheet 承载，返回键 / 关闭 / 点遮罩都能收起。
     */
    private fun openChartFocus(
        mode: Int,
        graph: FlowGraphData?,
        cells: List<ChartHeatCell>,
        slices: List<ChartSlice>,
        byDow: LongArray
    ) {
        val title: String
        val desc: String
        val chart: View?
        val chartDp: Float
        when (mode) {
            0 -> {
                title = L.t("stats_sankey_title"); desc = L.t("stats_sankey_desc")
                chart = graph?.let { sankeyView(it) }; chartDp = 360f
            }
            1 -> {
                title = L.t("stats_chord_title"); desc = L.t("stats_chord_desc")
                chart = graph?.let { chordView(it) }; chartDp = 360f
            }
            2 -> {
                title = L.t("stats_heat_title"); desc = L.t("stats_heat_desc")
                chart = heatmapView(cells, slices); chartDp = 340f
            }
            else -> {
                title = L.t("stats_radial_title"); desc = L.t("stats_radial_desc")
                chart = radialView(byDow); chartDp = 360f
            }
        }
        if (chart == null) return
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBgCorners(
                c.surfaceContainerLow, floatArrayOf(Shape.XL, Shape.XL, 0f, 0f)
            )
        }
        panel.addView(
            View(ctx).apply { background = ctx.roundBg(withAlpha(c.onSurfaceVariant, 0.4f), Shape.FULL) },
            LinearLayout.LayoutParams(ctx.dp(Size.sheetHandleW), ctx.dp(Size.sheetHandleH)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = ctx.dp(Space.m)
            }
        )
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
            setOnClickListener { BottomSheet.dismiss() }
            with(Components) { pressScale() }
        }
        header.addView(close, LinearLayout.LayoutParams(ctx.dp(Size.touchMin), ctx.dp(Size.touchMin)))
        panel.addView(header, LinearLayout.LayoutParams(MATCH, WRAP))
        panel.addView(
            ctx.txt(desc, TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                setPadding(ctx.dp(Space.l), 0, ctx.dp(Space.l), 0)
                setLineSpacing(0f, 1.12f)
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.xs) }
        )
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainerHigh, Shape.L)
            setPadding(ctx.dp(Space.s), ctx.dp(Space.s), ctx.dp(Space.s), ctx.dp(Space.s))
        }
        box.addView(chart, LinearLayout.LayoutParams(MATCH, ctx.dp(chartDp)))
        panel.addView(
            box,
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                setMargins(ctx.dp(Space.l), ctx.dp(Space.l), ctx.dp(Space.l), ctx.dp(Space.l))
            }
        )
        BottomSheet.show(act, c, panel)
    }

    /** Radial 下方 4×2 的星期图例：色点 + 周几 + 金额。 */
    private fun weekdayLegend(byDow: LongArray, colors: List<Int>): LinearLayout {
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainerHigh, Shape.L)
            setPadding(ctx.dp(Space.m), ctx.dp(Space.s), ctx.dp(Space.m), ctx.dp(Space.s))
        }
        for (start in 0 until 7 step 4) {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            val end = minOf(start + 4, 7)
            for (i in start until end) {
                val cell = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                cell.addView(
                    View(ctx).apply { background = ctx.roundBg(colors[i], Shape.FULL) },
                    LinearLayout.LayoutParams(ctx.dp(Size.legendDot), ctx.dp(Size.legendDot))
                )
                val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                col.addView(ctx.txt(L.t("week_${i + 1}"), TypeRole.LabelSmall.size, c.onSurfaceVariant))
                col.addView(
                    ctx.txt(shortMoney(byDow[i]), TypeRole.LabelMedium.size, c.onSurface, heavy = true)
                )
                cell.addView(
                    col,
                    LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = ctx.dp(Space.xs) }
                )
                row.addView(cell, LinearLayout.LayoutParams(0, WRAP, 1f))
            }
            for (i in end until start + 4) {
                row.addView(View(ctx), LinearLayout.LayoutParams(0, WRAP, 1f))
            }
            panel.addView(
                row,
                LinearLayout.LayoutParams(MATCH, WRAP).apply {
                    topMargin = ctx.dp(if (start == 0) 0f else Space.xs)
                }
            )
        }
        return panel
    }

    // ---------------------------------------------------------------- 空状态

    /**
     * 空状态：28dp 中性卡 + 大号 Minamo Drop 水印（onSurfaceVariant 低透明度）+ TitleMedium 说明
     * + 当前区间。不再是一张只有一行灰字的小卡；也不放 emoji。
     */
    private fun emptyState(range: Pair<LocalDate, LocalDate>): LinearLayout {
        val card = with(Components) { ctx.m3Card(c.surfaceContainerLow) }.apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(ctx.dp(Space.xl), ctx.dp(Space.xxl), ctx.dp(Space.xl), ctx.dp(Space.xxl))
        }
        card.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.brand_minamo_mark)
                setColorFilter(withAlpha(c.onSurfaceVariant, 0.16f))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(ctx.dp(Size.heroOrb * 2f), ctx.dp(Size.heroOrb * 2f))
        )
        card.addView(
            ctx.txt(L.t("stats_no_data"), TypeRole.TitleMedium.size, c.onSurface, heavy = true).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.m) }
        )
        card.addView(
            ctx.txt(rangeText(range.first, range.second), TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.xs) }
        )
        return card
    }

    // ---------------------------------------------------------------- 基础 helper

    private fun pctOf(value: Double, total: Double): Int =
        if (total > 0) (value / total * 100).toInt() else 0

    /**
     * 自动缩字的强调数字：单行、最大走 M3 角色字号，窄屏 / 大金额时缩到 [minSp]。
     * 用 TextView 原生 autoSize（API 26+），与 ReportsPage.autoAmount 同一做法。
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

    private fun playEntrances() {
        if (entrances.isEmpty()) return
        if (!Motion.enabled(ctx)) {
            entrances.clear()
            return
        }
        for ((view, order) in entrances) reveal(view, order)
        entrances.clear()
    }

    /**
     * 入场：位置走 spatial 弹簧，alpha 走 effects 弹簧；延迟用 fast effects 的 settle 时间做阶梯，
     * 不写裸毫秒。环形图 / 趋势额外驱动 Ui.kt 新增的 `reveal`（0..1，clamp 后不会超过一整圈 / 满柱高）。
     * 减少动态效果时 [playEntrances] 直接跳过，内容保持终态。
     */
    private fun reveal(view: View, order: Int) {
        val chart = view is RevealableChart
        val fromY = ctx.dpf(Space.s)
        val delay = (order * MotionSpec.fastEffectsMs(ctx) / 4)
            .coerceAtMost(MotionSpec.fastSpatialMs(ctx))
        view.alpha = 0f
        view.translationY = fromY
        if (view is RevealableChart) view.reveal = 0f
        val anim = MotionSpec.runSprings(
            ctx,
            spatial = if (chart) M3ESpring.expressiveDefaultSpatial else M3ESpring.expressiveFastSpatial,
            effects = M3ESpring.expressiveFastEffects,
            startDelayMs = delay
        ) { sp, ef ->
            view.alpha = ef
            view.translationY = fromY * (1f - sp)
            if (view is RevealableChart) {
                view.reveal = sp.coerceIn(0f, 1f)
                view.invalidate()
            }
        }
        // 页面重建 / 切走时取消动画：旧视图的 animator 不再继续跑，也就不抢新页的帧。
        if (anim != null) {
            view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}
                override fun onViewDetachedFromWindow(v: View) {
                    anim.cancel()
                    v.removeOnAttachStateChangeListener(this)
                }
            })
        }
    }
}
