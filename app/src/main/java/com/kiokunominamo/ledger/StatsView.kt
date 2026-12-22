package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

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
import java.time.temporal.ChronoUnit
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
 * - 空状态是带 Kioku Drop 水印的 28dp 卡片，不再是只有一行灰字。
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

    // 当前构建快照：点击下钻时延后回调要用的数据（每次 build 刷新；旧页面实例的 callback 不再触发）。
    private var currentRange: Pair<LocalDate, LocalDate> =
        YearMonth.now().let { it.atDay(1) to it.atEndOfMonth() }
    private var currentExpEntries: List<Entry> = emptyList()
    private var currentAcc: Map<Long, Account> = emptyMap()
    private var currentGraph: FlowGraphData? = null
    private var currentFilters: List<DimFilter> = emptyList()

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

        // 口径切换：月 / 周 / 年 / 自定义范围（3.91）。范围条对四种口径都显示，点按中间可
        // 直接选自定义开始 / 结束日期；左右箭头按当前口径平移。周 / 年 / 自定义使用绝对日期，
        // 月份仍由 month 派生（保留 Home 的月份上下文）。
        val seg = with(Components) {
            ctx.m3ConnectedButtonGroup(
                listOf(
                    L.t("stats_period_month"),
                    L.t("stats_period_week"),
                    L.t("stats_period_year"),
                    L.t("stats_period_range")
                ),
                period,
                c
            ) { i ->
                selectPeriod(i)
            }
        }
        col.addView(seg, LinearLayout.LayoutParams(chartsW, WRAP).apply { topMargin = ctx.dp(Space.l) })
        val range = ensureRange()
        col.addView(
            statsRangeBar(range),
            LinearLayout.LayoutParams(chartsW, WRAP).apply { topMargin = ctx.dp(Space.s) }
        )

        val today = LocalDate.now()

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

        // 同一批支出凭证（Record → Entry）与账户表：向下钻 / 趋势 / 四张新图共用。
        val accMap = store.accountMap()
        val byId = store.visibleEntries().associateBy { it.id }
        val expEntries = exp.mapNotNull { byId[it.id] }
        currentRange = range
        currentExpEntries = expEntries
        currentAcc = accMap
        currentFilters = filters

        col.addView(
            ctx.txt(L.t("stats_tap_drill"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setPadding(ctx.dp(Space.xs), ctx.dp(Space.xs), ctx.dp(Space.xs), 0)
            },
            LinearLayout.LayoutParams(MATCH, WRAP)
        )

        // 日均 / 笔数并进 hero 的 supporting info，环形图不再重复总额。
        val days = when (period) {
            1 -> 7
            2 -> range.second.dayOfYear
            3 -> (ChronoUnit.DAYS.between(range.first, range.second) + 1).toInt()
            else -> if (YearMonth.from(today) == month) today.dayOfMonth else month.lengthOfMonth()
        }
        val avg = total / days.coerceAtLeast(1)

        val hero = heroCard(total, avg, exp.size, range) { drillAll() }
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
        donut.onSliceTap = { i -> byCat.getOrNull(i)?.let { drillCategory(it.first) } }
        donut.onCenterTap = { byCat.firstOrNull()?.let { drillCategory(it.first) } }
        entrances.add(donut to 1)
        val donutCard = donutCard(donut, byCat, total, range) { key -> drillCategory(key) }

        val catCard = categoryCard(byCat, total) { key -> drillCategory(key) }

        val trend = TrendView(ctx).apply {
            barColor = withAlpha(c.primary, 0.45f)
            barColorCurrent = c.primary
            labelColor = c.onSurfaceVariant
        }
        val trendData = buildTrend(range, exp)
        trend.labels.addAll(trendData.buckets.map { it.label })
        trend.values.addAll(trendData.buckets.map { it.valueMinor / 100f })
        trend.contentDescription = trendData.title
        trend.onBarTap = { i ->
            trendData.buckets.getOrNull(i)?.let { b ->
                openDrill(
                    b.label,
                    StatsDrillMatch.inDateRange(expEntries, b.from, b.to),
                    b.from to b.to
                )
            }
        }
        entrances.add(trend to 2)
        val trendCard = trendCard(trend, range)

        // 宽屏（≥840dp）：左栏「环形图 + 趋势」，右栏分类明细；窄屏保持单列
        // 「环形图 → 分类明细 → 趋势」，与原顺序一致。
        if (wide) {
            val chartsCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            val listCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            addSection(chartsCol, L.t("stats_by_cat"), top = 0f)
            chartsCol.addView(donutCard, LinearLayout.LayoutParams(MATCH, WRAP))
            addSection(chartsCol, trendData.title)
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
            addSection(col, trendData.title)
            col.addView(trendCard, act.lpw())
        }

        // ---------------- 更多视角：Sankey / Chord / Heatmap / Radial Bar ----------------
        // 同一批支出凭证（Record → Entry）与同一维度筛选；四张图用连接的 tab 组切换，
        // 避免统计页拉成四屏长。选中状态存在 Activity（切页 / 换周期回来还在）。
        val graphData = buildFlowGraph(StatsCharts.expenseFlows(expEntries, accMap), accMap)
        currentGraph = graphData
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
            sankeyCard(
                graphData,
                onExpand = { openChartFocus(0, graphData, heatCells, slices, byDow) },
                onNodeTap = { source, i -> drillFlowNode(source, i) },
                onLinkTap = { i -> drillFlowLink(i) }
            ),
            chordCard(
                graphData,
                onExpand = { openChartFocus(1, graphData, heatCells, slices, byDow) },
                onNodeTap = { source, i -> drillFlowNode(source, i) },
                onLinkTap = { i -> drillFlowLink(i) }
            ),
            heatmapCard(
                heatCells, slices,
                onExpand = { openChartFocus(2, graphData, heatCells, slices, byDow) },
                onCellTap = { row, d -> drillHeatCell(row, d) },
                onRowTap = { row -> drillHeatRow(row) },
                onWeekdayTap = { d -> drillWeekday(d) }
            ),
            radialCard(
                byDow,
                onExpand = { openChartFocus(3, graphData, heatCells, slices, byDow) },
                onWeekdayTap = { d -> drillWeekday(d) }
            )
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

    // ---------------------------------------------------------------- 时间范围（3.91）

    private fun weekOf(d: LocalDate): Pair<LocalDate, LocalDate> {
        val mon = d.with(DayOfWeek.MONDAY)
        return mon to mon.plusDays(6)
    }

    private fun isoRange(from: String, to: String): Pair<LocalDate, LocalDate>? = try {
        if (from.isEmpty() || to.isEmpty()) null
        else LocalDate.parse(from).let { f -> LocalDate.parse(to).let { t -> if (f.isAfter(t)) null else f to t } }
    } catch (e: Exception) {
        null
    }

    private fun setStatsRange(r: Pair<LocalDate, LocalDate>) {
        act.statsFrom = r.first.toString()
        act.statsTo = r.second.toString()
    }

    /** 解析当前口径的绝对日期；缺省 / 非法时落回合理锚点（月由 month 派生，周锚当前月，年锚 month.year）。 */
    private fun ensureRange(): Pair<LocalDate, LocalDate> {
        val today = LocalDate.now()
        when (act.statsPeriod) {
            1 -> {
                val stored = isoRange(act.statsFrom, act.statsTo)
                if (stored != null && ChronoUnit.DAYS.between(stored.first, stored.second) == 6L) return stored
                val anchor = if (YearMonth.from(today) == month) today else month.atDay(1)
                val w = weekOf(anchor)
                setStatsRange(w)
                return w
            }
            2 -> {
                val stored = isoRange(act.statsFrom, act.statsTo)
                if (stored != null && stored.first.year == stored.second.year &&
                    stored.first.monthValue == 1 && stored.first.dayOfMonth == 1 &&
                    stored.second.monthValue == 12 && stored.second.dayOfMonth == 31
                ) return stored
                val r = LocalDate.of(month.year, 1, 1) to LocalDate.of(month.year, 12, 31)
                setStatsRange(r)
                return r
            }
            3 -> {
                val stored = isoRange(act.statsFrom, act.statsTo)
                if (stored != null) return stored
                val r = month.atDay(1) to month.atEndOfMonth()
                setStatsRange(r)
                return r
            }
            else -> return month.atDay(1) to month.atEndOfMonth()
        }
    }

    private fun selectPeriod(i: Int) {
        // Range 标签直接打开日期范围选择；取消则保留原口径，Apply 后 statsPeriod=3。
        if (i == 3) {
            pickStatsRange(ensureRange())
            return
        }
        val prev = act.statsPeriod
        val today = LocalDate.now()
        if (i == 1 && prev != 1) {
            val anchor = if (YearMonth.from(today) == month) today else month.atDay(1)
            setStatsRange(weekOf(anchor))
        } else if (i == 2 && prev != 2) {
            setStatsRange(LocalDate.of(month.year, 1, 1) to LocalDate.of(month.year, 12, 31))
        }
        act.statsPeriod = i
        act.showPage(1)
    }

    private fun shiftRange(dir: Int) {
        when (act.statsPeriod) {
            0 -> {
                act.month = month.plusMonths(dir.toLong())
                if (act.dimFilters.any { it.day != null }) {
                    act.dimFilters = act.dimFilters.filterNot { it.day != null }
                }
                act.showPage(1)
            }
            1 -> {
                val r = ensureRange()
                setStatsRange(r.first.plusDays(7L * dir) to r.second.plusDays(7L * dir))
                act.showPage(1)
            }
            2 -> {
                val r = ensureRange()
                setStatsRange(r.first.plusYears(dir.toLong()) to r.second.plusYears(dir.toLong()))
                act.showPage(1)
            }
            else -> {
                val r = ensureRange()
                val len = ChronoUnit.DAYS.between(r.first, r.second) + 1
                setStatsRange(r.first.plusDays(len * dir) to r.second.plusDays(len * dir))
                act.showPage(1)
            }
        }
    }

    private fun statsRangeLabel(range: Pair<LocalDate, LocalDate>): String = when (act.statsPeriod) {
        0 -> L.monthLabel(month)
        2 -> range.first.year.toString()
        else -> rangeText(range.first, range.second)
    }

    /** 统一时间范围条：‹ [标签 / 点按选范围] › + 搜索筛选图标。月 / 周 / 年 / 自定义共用。 */
    private fun statsRangeBar(range: Pair<LocalDate, LocalDate>): View {
        val slot = ctx.dp(Size.touchMin)
        val label = statsRangeLabel(range)
        val bar = FrameLayout(ctx).apply {
            background = ctx.rippleBg(
                c.surfaceContainerHigh, Shape.FULL, withAlpha(c.onSurface, StateLayer.PRESSED)
            )
            setPadding(ctx.dp(Space.xs), ctx.dp(Space.xs), ctx.dp(Space.xs), ctx.dp(Space.xs))
            minimumHeight = ctx.dp(Size.textField)
            clipToOutline = true
            isClickable = true
            contentDescription = label + " · " + L.t("stats_range_pick")
            setOnClickListener { pickStatsRange(range) }
            with(Components) { pressScale(0.985f) }
        }
        val inset = ctx.dp(Size.touchMin + Space.xs)
        bar.addView(
            ctx.txt(label, TypeRole.TitleMedium.size, c.onSurface, heavy = true).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(inset, 0, inset, 0)
            },
            // 与 Home 的 monthSwitcher 一致：文字按自身高度测量，在 56dp 胶囊内垂直居中。
            FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER)
        )
        val prev = with(act) {
            iconButton(R.drawable.ic_chevron_left, tint = c.onSurface) { shiftRange(-1) }
        }.apply { contentDescription = L.t("stats_range_prev") }
        val next = with(act) {
            iconButton(R.drawable.ic_chevron_right, tint = c.onSurface) { shiftRange(1) }
        }.apply { contentDescription = L.t("stats_range_next") }
        bar.addView(prev, FrameLayout.LayoutParams(slot, slot, Gravity.START or Gravity.CENTER_VERTICAL))
        bar.addView(next, FrameLayout.LayoutParams(slot, slot, Gravity.END or Gravity.CENTER_VERTICAL))

        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(bar, LinearLayout.LayoutParams(0, WRAP, 1f))
        val filter = with(act) {
            iconButton(R.drawable.ic_filter, tint = c.onSurfaceVariant) { act.openSearchPage() }
        }.apply { contentDescription = L.t("filter_title") }
        row.addView(filter, LinearLayout.LayoutParams(slot, slot).apply { leftMargin = ctx.dp(Space.xs) })
        return row
    }

    /** 自定义日期范围：先选开始、再选结束；两轮 MiniDatePicker（同 SearchPage 的交互）。 */
    private fun pickStatsRange(base: Pair<LocalDate, LocalDate>) {
        act.hideKeyboard()
        act.currentFocus?.clearFocus()
        var start = base.first
        var end = base.second
        val startPicker = MiniDatePicker(ctx, c, start) { d -> start = d }
        MdDialog(ctx, c)
            .title(L.t("date") + " · " + L.t("search_date_from"))
            .content(startPicker)
            .negative(L.t("cancel"))
            .positive(L.t("next")) {
                if (end.isBefore(start)) end = start
                val endPicker = MiniDatePicker(ctx, c, end) { d -> end = d }
                MdDialog(ctx, c)
                    .title(L.t("date") + " · " + L.t("search_date_to"))
                    .content(endPicker)
                    .negative(L.t("cancel"))
                    .positiveGuard {
                        if (end.isBefore(start)) {
                            act.toast(L.t("search_date_invalid"))
                            false
                        } else true
                    }
                    .positive(L.t("filter_apply")) {
                        act.statsPeriod = 3
                        setStatsRange(start to end)
                        act.showPage(1)
                    }
                    .show()
            }
            .show()
    }

    // ---------------------------------------------------------------- 点击下钻（3.91）

    private fun drillDetail(r: Pair<LocalDate, LocalDate>, extra: String? = null): String {
        val parts = ArrayList<String>()
        parts.add(rangeText(r.first, r.second))
        parts.add(L.t("stats_drill_expenses_only"))
        if (!extra.isNullOrEmpty()) parts.add(extra)
        if (currentFilters.isNotEmpty()) {
            parts.add(currentFilters.joinToString(" + ") { it.label })
        }
        return parts.joinToString(" · ")
    }

    /**
     * 打开下钻凭证列表：ids 必须来自当前图表同一批 expEntries（当前范围 + 筛选 + 仅支出）。
     * 在放大面板里点图形元素时先收起 BottomSheet，再进页；返回时 pageOrigin 回 Stats。
     */
    private fun openDrill(
        title: String,
        ids: List<Long>,
        range: Pair<LocalDate, LocalDate>? = null,
        extra: String? = null
    ) {
        val distinct = StatsDrillMatch.distinct(ids)
        if (distinct.isEmpty()) {
            act.toast(L.t("no_match"))
            return
        }
        val r = range ?: currentRange
        act.statsDrill = StatsDrill(title, drillDetail(r, extra), distinct)
        if (BottomSheet.isShowing()) BottomSheet.dismiss()
        act.showPage(StatsDrillPage.PAGE_ID, PageAnim.SLIDE_FORWARD)
    }

    private fun drillAll() {
        openDrill(L.t("group_expenses"), currentExpEntries.map { it.id })
    }

    private fun drillCategory(key: String) {
        openDrill(
            L.cat(key),
            StatsDrillMatch.byCategoryKey(currentExpEntries, currentAcc, key),
            extra = L.t("category")
        )
    }

    private fun drillFlowLink(index: Int) {
        val g = currentGraph ?: return
        val link = g.links.getOrNull(index) ?: return
        val s = g.sources.getOrNull(link.source) ?: return
        val t = g.targets.getOrNull(link.target) ?: return
        openDrill(
            s.label + " → " + t.label,
            StatsDrillMatch.byFlow(currentExpEntries, currentAcc, s.accountIds, t.accountIds),
            extra = L.t("account") + " → " + L.t("category")
        )
    }

    private fun drillFlowNode(source: Boolean, index: Int) {
        val g = currentGraph ?: return
        val node = (if (source) g.sources else g.targets).getOrNull(index) ?: return
        val ids = if (source) {
            StatsDrillMatch.byFlow(currentExpEntries, currentAcc, node.accountIds, emptySet())
        } else {
            StatsDrillMatch.byFlow(currentExpEntries, currentAcc, emptySet(), node.accountIds)
        }
        openDrill(node.label, ids, extra = L.t(if (source) "account" else "category"))
    }

    private fun drillHeatCell(row: HeatRow, weekday: Int) {
        val wd = StatsDrillMatch.byWeekday(currentExpEntries, weekday).toSet()
        val ids = StatsDrillMatch.byExpenseAccounts(currentExpEntries, currentAcc, row.accountIds)
            .filter { it in wd }
        openDrill(row.label, ids, extra = L.t("week_${weekday + 1}"))
    }

    private fun drillHeatRow(row: HeatRow) {
        openDrill(
            row.label,
            StatsDrillMatch.byExpenseAccounts(currentExpEntries, currentAcc, row.accountIds),
            extra = L.t("category")
        )
    }

    private fun drillWeekday(weekday: Int) {
        openDrill(
            L.t("week_${weekday + 1}"),
            StatsDrillMatch.byWeekday(currentExpEntries, weekday)
        )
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
        range: Pair<LocalDate, LocalDate>,
        onTap: (() -> Unit)? = null
    ): FrameLayout {
        val heroRadii = floatArrayOf(Shape.XXL, Shape.XXL, Shape.L, Shape.XXL)
        val hero = FrameLayout(ctx).apply {
            background = ctx.rippleBgCorners(
                c.primaryContainer,
                heroRadii,
                withAlpha(c.onPrimaryContainer, StateLayer.PRESSED)
            )
            clipToOutline = true
            setPadding(ctx.dp(Space.xl), ctx.dp(Space.l), ctx.dp(Space.xl), ctx.dp(Space.xl))
            if (onTap != null) {
                isClickable = true
                setOnClickListener { onTap() }
                with(Components) { pressScale(0.985f) }
            }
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
        // 品牌细节：与 Reports hero 一致，用 tertiaryContainer 圆盘装 Kioku Drop。
        val orb = FrameLayout(ctx).apply {
            background = ctx.roundBg(c.tertiaryContainer, Shape.FULL)
        }
        orb.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.brand_kioku_mark)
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
        if (onTap != null) {
            val hint = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            hint.addView(
                ImageView(ctx).apply {
                    setImageResource(R.drawable.ic_chevron_right)
                    setColorFilter(withAlpha(c.onPrimaryContainer, 0.78f))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                LinearLayout.LayoutParams(ctx.dp(Size.chipIcon), ctx.dp(Size.chipIcon))
            )
            hint.addView(
                ctx.txt(
                    L.t("stats_drill_all_hint"),
                    TypeRole.LabelMedium.size,
                    withAlpha(c.onPrimaryContainer, 0.78f),
                    medium = true
                )
            )
            body.addView(hint, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.s) })
        }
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
        range: Pair<LocalDate, LocalDate>,
        onCategoryTap: ((String) -> Unit)? = null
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
            legendPanel(byCat, total, onCategoryTap),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.s) }
        )
        return card
    }

    /** 环形图图例：所有分类（每段颜色都有文字），两列紧凑网格，色点 + 分类名 + 占比。 */
    private fun legendPanel(
        byCat: List<Pair<String, Double>>,
        total: Double,
        onCategoryTap: ((String) -> Unit)? = null
    ): LinearLayout {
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
                    if (onCategoryTap != null) {
                        background = ctx.rippleBg(
                            0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED)
                        )
                        isClickable = true
                        setOnClickListener { onCategoryTap(item.first) }
                        contentDescription = L.cat(item.first) + " " + pctOf(item.second, total) + "%"
                        with(Components) { pressScale(0.97f) }
                    }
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

    private data class TrendBucket(
        val label: String,
        val from: LocalDate,
        val to: LocalDate,
        val valueMinor: Long
    )

    private data class TrendData(val title: String, val buckets: List<TrendBucket>)

    /**
     * 区间联动趋势（3.91）：不再固定「近 6 个月 / 8 周 / 5 年」，而是把**当前选中范围**
     * 按跨度分桶，所有柱子合计 = hero 的支出总额（同范围、同筛选、仅支出）。
     * 点击某一柱 → 该桶自己的日期范围 + 当前筛选去下钻。
     * - ≤14 天：按日；≤62 天：每 7 天；≤400 天：按自然月；更长：按自然年。
     */
    private fun buildTrend(range: Pair<LocalDate, LocalDate>, exp: List<Record>): TrendData {
        val from = range.first
        val to = range.second
        val spanDays = ChronoUnit.DAYS.between(from, to) + 1
        val raw = ArrayList<Triple<LocalDate, LocalDate, String>>()
        val title: String
        when {
            spanDays <= 14 -> {
                title = L.t("stats_trend_daily")
                var d = from
                while (!d.isAfter(to)) {
                    raw.add(Triple(d, d, "${d.monthValue}/${d.dayOfMonth}"))
                    d = d.plusDays(1)
                }
            }
            spanDays <= 62 -> {
                title = L.t("stats_trend_weekly")
                var d = from
                while (!d.isAfter(to)) {
                    val e = minOf(d.plusDays(6), to)
                    raw.add(Triple(d, e, "${d.monthValue}/${d.dayOfMonth}"))
                    d = e.plusDays(1)
                }
            }
            spanDays <= 400 -> {
                title = L.t("stats_trend_monthly")
                var ym = YearMonth.from(from)
                val lastYm = YearMonth.from(to)
                while (!ym.isAfter(lastYm)) {
                    val f = maxOf(from, ym.atDay(1))
                    val t = minOf(to, ym.atEndOfMonth())
                    raw.add(Triple(f, t, L.shortMonth(ym)))
                    ym = ym.plusMonths(1)
                }
            }
            else -> {
                title = L.t("stats_trend_yearly")
                var y = from.year
                while (y <= to.year) {
                    val f = maxOf(from, LocalDate.of(y, 1, 1))
                    val t = minOf(to, LocalDate.of(y, 12, 31))
                    raw.add(Triple(f, t, y.toString()))
                    y++
                }
            }
        }
        // 柱子过多时（超长自定义范围）只稀疏画标签，点击仍按列命中。
        val labelStep = if (raw.size > 12) Math.ceil(raw.size / 8.0).toInt() else 1
        val buckets = raw.mapIndexed { i, (f, t, label) ->
            val sum = exp.filter { r ->
                val d = r.day()
                !d.isBefore(f) && !d.isAfter(t)
            }.sumOf { it.amount }
            TrendBucket(
                label = if (i % labelStep == 0 || i == raw.lastIndex) label else "",
                from = f,
                to = t,
                valueMinor = Math.round(sum * 100.0)
            )
        }
        return TrendData(title, buckets)
    }

    // ---------------------------------------------------------------- 分类明细卡

    /**
     * 分类明细：28dp 中性卡（标题 + 分类数由页面 [addSection] 提供）；每一行是 16dp 圆角的
     * surfaceContainerHigh 小卡（2dp 缝隙），背景统一，不再是一条条平铺在卡面上的灰线。
     */
    private fun categoryCard(
        byCat: List<Pair<String, Double>>,
        total: Double,
        onCategoryTap: ((String) -> Unit)? = null
    ): LinearLayout {
        val card = with(Components) { ctx.m3Card(c.surfaceContainerLow) }
        byCat.forEachIndexed { i, item ->
            val row = catRow(item.first, item.second, total, onCategoryTap)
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
    private fun catRow(
        key: String,
        value: Double,
        total: Double,
        onTap: ((String) -> Unit)? = null
    ): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = if (onTap != null) {
                ctx.rippleBg(
                    c.surfaceContainerHigh, Shape.L, withAlpha(c.onSurface, StateLayer.PRESSED)
                )
            } else ctx.roundBg(c.surfaceContainerHigh, Shape.L)
            setPadding(ctx.dp(Space.m), ctx.dp(Space.m), ctx.dp(Space.m), ctx.dp(Space.m))
            if (onTap != null) {
                isClickable = true
                setOnClickListener { onTap(key) }
                contentDescription = L.cat(key) + " " + act.money(value)
                with(Components) { pressScale(0.985f) }
            }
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
        if (onTap != null) {
            top.addView(
                ImageView(ctx).apply {
                    setImageResource(R.drawable.ic_chevron_right)
                    setColorFilter(c.onSurfaceVariant)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                LinearLayout.LayoutParams(ctx.dp(Size.iconSmall), ctx.dp(Size.iconSmall)).apply {
                    leftMargin = ctx.dp(Space.xs)
                }
            )
        }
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

    private fun sankeyView(
        graph: FlowGraphData,
        onNodeTap: ((Boolean, Int) -> Unit)? = null,
        onLinkTap: ((Int) -> Unit)? = null,
        onMissTap: (() -> Unit)? = null
    ): SankeyView = SankeyView(ctx).apply {
        this.graph = graph
        labelColor = c.onSurface
        mutedColor = c.onSurfaceVariant
        contentDescription = L.t("stats_sankey_title") + " · " + L.t("stats_tap_drill")
        this.onNodeTap = onNodeTap
        this.onLinkTap = onLinkTap
        this.onMissTap = onMissTap
    }

    private fun chordView(
        graph: FlowGraphData,
        onNodeTap: ((Boolean, Int) -> Unit)? = null,
        onLinkTap: ((Int) -> Unit)? = null,
        onMissTap: (() -> Unit)? = null
    ): ChordView = ChordView(ctx).apply {
        this.graph = graph
        contentDescription = L.t("stats_chord_title") + " · " + L.t("stats_tap_drill")
        this.onNodeTap = onNodeTap
        this.onLinkTap = onLinkTap
        this.onMissTap = onMissTap
    }

    private fun heatmapView(
        cells: List<ChartHeatCell>,
        slices: List<ChartSlice>,
        onCellTap: ((HeatRow, Int) -> Unit)? = null,
        onRowTap: ((HeatRow) -> Unit)? = null,
        onWeekdayTap: ((Int) -> Unit)? = null,
        onMissTap: (() -> Unit)? = null
    ): HeatmapView? {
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
                    LongArray(7) { d -> cellMap[slice.accountId to d] ?: 0L },
                    setOf(slice.accountId)
                )
            )
        }
        if (rest.isNotEmpty()) {
            val vals = LongArray(7)
            for (slice in rest) {
                for (d in 0 until 7) vals[d] += cellMap[slice.accountId to d] ?: 0L
            }
            rows.add(
                HeatRow(
                    L.t("cat_other") + " +" + rest.size,
                    vals,
                    rest.map { it.accountId }.toSet()
                )
            )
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
            contentDescription = L.t("stats_heat_title") + " · " + L.t("stats_tap_drill")
            this.onCellTap = onCellTap
            this.onRowTap = onRowTap
            this.onWeekdayTap = onWeekdayTap
            this.onMissTap = onMissTap
        }
    }

    private fun radialColors(): List<Int> = List(7) { i -> mix(c.primary, c.tertiary, i / 6f) }

    private fun radialView(
        byDow: LongArray,
        onWeekdayTap: ((Int) -> Unit)? = null,
        onMissTap: (() -> Unit)? = null
    ): RadialBarView? {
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
            contentDescription = L.t("stats_radial_title") + " · " + L.t("stats_tap_drill")
            this.onWeekdayTap = onWeekdayTap
            this.onMissTap = onMissTap
        }
    }

    private fun sankeyCard(
        graph: FlowGraphData?,
        onExpand: (() -> Unit)? = null,
        onNodeTap: ((Boolean, Int) -> Unit)? = null,
        onLinkTap: ((Int) -> Unit)? = null
    ): LinearLayout {
        val card = chartCardShell(
            L.t("stats_sankey_title"), L.t("stats_sankey_desc"),
            onExpand = if (graph != null) onExpand else null
        )
        if (graph == null) {
            addChartEmpty(card)
            return card
        }
        card.addView(
            chartPanel(sankeyView(graph, onNodeTap, onLinkTap, onExpand), ctx.dp(Size.sankeyChart)),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.m) }
        )
        return card
    }

    private fun chordCard(
        graph: FlowGraphData?,
        onExpand: (() -> Unit)? = null,
        onNodeTap: ((Boolean, Int) -> Unit)? = null,
        onLinkTap: ((Int) -> Unit)? = null
    ): LinearLayout {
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
            chartPanel(chordView(graph, onNodeTap, onLinkTap, onExpand), ctx.dp(Size.chordChart)),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.m) }
        )
        card.addView(
            flowLegend(
                graph,
                onSourceTap = { i -> onNodeTap?.invoke(true, i) },
                onTargetTap = { i -> onNodeTap?.invoke(false, i) }
            ),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.s) }
        )
        return card
    }

    /** Chord 下方的两栏图例：左 = 付款账户，右 = 支出分类；节点颜色与丝带目标色一致。可点下钻。 */
    private fun flowLegend(
        graph: FlowGraphData,
        onSourceTap: ((Int) -> Unit)? = null,
        onTargetTap: ((Int) -> Unit)? = null
    ): LinearLayout {
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            background = ctx.roundBg(c.surfaceContainerHigh, Shape.L)
            setPadding(ctx.dp(Space.m), ctx.dp(Space.s), ctx.dp(Space.m), ctx.dp(Space.s))
        }
        fun column(title: String, nodes: List<ChartNode>, onTap: ((Int) -> Unit)?): LinearLayout {
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            col.addView(
                ctx.txt(title, TypeRole.LabelSmall.size, c.onSurfaceVariant, heavy = true)
            )
            nodes.forEachIndexed { i, node ->
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, ctx.dp(if (i == 0) Space.xs else Space.xxs), 0, 0)
                    if (onTap != null) {
                        isClickable = true
                        background = ctx.rippleBg(
                            0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED)
                        )
                        contentDescription = node.label + " " + node.valueText
                        setOnClickListener { onTap(i) }
                        with(Components) { pressScale(0.97f) }
                    }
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
            column(L.t("account"), graph.sources, onSourceTap),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { rightMargin = ctx.dp(Space.m) }
        )
        panel.addView(
            column(L.t("category"), graph.targets, onTargetTap),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        return panel
    }

    private fun heatmapCard(
        cells: List<ChartHeatCell>,
        slices: List<ChartSlice>,
        onExpand: (() -> Unit)? = null,
        onCellTap: ((HeatRow, Int) -> Unit)? = null,
        onRowTap: ((HeatRow) -> Unit)? = null,
        onWeekdayTap: ((Int) -> Unit)? = null
    ): LinearLayout {
        val card = chartCardShell(
            L.t("stats_heat_title"), L.t("stats_heat_desc"),
            onExpand = if (slices.isNotEmpty()) onExpand else null
        )
        val chart = heatmapView(cells, slices, onCellTap, onRowTap, onWeekdayTap, onExpand)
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

    private fun radialCard(
        byDow: LongArray,
        onExpand: (() -> Unit)? = null,
        onWeekdayTap: ((Int) -> Unit)? = null
    ): LinearLayout {
        val card = chartCardShell(
            L.t("stats_radial_title"), L.t("stats_radial_desc"),
            onExpand = if (byDow.sum() > 0L) onExpand else null
        )
        val chart = radialView(byDow, onWeekdayTap, onExpand)
        if (chart == null) {
            addChartEmpty(card)
            return card
        }
        card.addView(
            chartPanel(chart, ctx.dp(Size.radialChart)),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.m) }
        )
        card.addView(
            weekdayLegend(byDow, radialColors(), onWeekdayTap),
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
                chart = graph?.let {
                    sankeyView(it, { source, i -> drillFlowNode(source, i) }, { i -> drillFlowLink(i) }, null)
                }; chartDp = 360f
            }
            1 -> {
                title = L.t("stats_chord_title"); desc = L.t("stats_chord_desc")
                chart = graph?.let {
                    chordView(it, { source, i -> drillFlowNode(source, i) }, { i -> drillFlowLink(i) }, null)
                }; chartDp = 360f
            }
            2 -> {
                title = L.t("stats_heat_title"); desc = L.t("stats_heat_desc")
                chart = heatmapView(
                    cells, slices,
                    onCellTap = { row, d -> drillHeatCell(row, d) },
                    onRowTap = { row -> drillHeatRow(row) },
                    onWeekdayTap = { d -> drillWeekday(d) },
                    onMissTap = null
                ); chartDp = 340f
            }
            else -> {
                title = L.t("stats_radial_title"); desc = L.t("stats_radial_desc")
                chart = radialView(byDow, { d -> drillWeekday(d) }, null); chartDp = 360f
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
    private fun weekdayLegend(
        byDow: LongArray,
        colors: List<Int>,
        onWeekdayTap: ((Int) -> Unit)? = null
    ): LinearLayout {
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
                    if (onWeekdayTap != null) {
                        isClickable = true
                        background = ctx.rippleBg(
                            0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED)
                        )
                        contentDescription = L.t("week_${i + 1}") + " " + shortMoney(byDow[i])
                        setOnClickListener { onWeekdayTap(i) }
                        with(Components) { pressScale(0.97f) }
                    }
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
     * 空状态：28dp 中性卡 + 大号 Kioku Drop 水印（onSurfaceVariant 低透明度）+ TitleMedium 说明
     * + 当前区间。不再是一张只有一行灰字的小卡；也不放 emoji。
     */
    private fun emptyState(range: Pair<LocalDate, LocalDate>): LinearLayout {
        val card = with(Components) { ctx.m3Card(c.surfaceContainerLow) }.apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(ctx.dp(Space.xl), ctx.dp(Space.xxl), ctx.dp(Space.xl), ctx.dp(Space.xxl))
        }
        card.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.brand_kioku_mark)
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
