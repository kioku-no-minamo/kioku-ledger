package com.kiokunominamo.ledger

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDate
import java.time.YearMonth

/**
 * 统计页（3.44 起是真正的页面类——原来是挂在 MainActivity 上的扩展函数）。
 *
 * 渲染靠宿主 Activity 提供页边距 / 滚动 / 月份切换等 helper；统计口径 [MainActivity.statsPeriod]、
 * 月份、维度筛选仍由 Activity 持有（切走再回来不丢）。
 */
internal class StatsPage(private val act: MainActivity) {

    private val ctx: Activity get() = act
    private val c get() = act.c
    private val store get() = act.store
    private val month get() = act.month
    private val filters get() = act.dimFilters
    private val period get() = act.statsPeriod

    private fun rangeText(from: LocalDate, to: LocalDate): String =
        String.format(L.t("stats_range"), from.toString(), to.toString())

    fun build(): View {
        val (sv, col) = act.pageScroll()
        // 宽屏（≥840dp）：左栏是「口径 + 环形图 + 趋势」，右栏是分类明细。
        // 左栏限宽（≤480dp），环形图不会躺在一张 800dp 的空卡里；窄屏两栏都指向 col。
        val wide = ctx.isExpandedWindow()
        val charts = if (wide) LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL } else col
        val list = if (wide) LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL } else col

        // 口径切换：月 / 周 / 年。周取本周（周一至周日），年取所选月份的年份。
        // M3 segmented button：40dp 高、FULL 圆角、选中段带勾选图标
        val seg = with(Components) {
            ctx.m3SegmentedButton(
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
        charts.addView(seg, act.lpw(top = Space.l))
        if (period == 0) charts.addView(act.monthSwitcher(), act.lpw(top = 10f))

        val today = LocalDate.now()
        val range: Pair<LocalDate, LocalDate> = when (period) {
            1 -> today.with(java.time.DayOfWeek.MONDAY).let { it to it.plusDays(6) }
            2 -> LocalDate.of(month.year, 1, 1) to LocalDate.of(month.year, 12, 31)
            else -> month.atDay(1) to month.atEndOfMonth()
        }
        charts.addView(
            ctx.txt(rangeText(range.first, range.second), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setPadding(ctx.dp(Space.xs), ctx.dp(Space.s), 0, 0)
            },
            act.lpw()
        )

        // 统计只算支出；筛选维度/标签时跟首页保持一致
        val exp = store.recordsIn(range.first, range.second, filters).filter { !it.income }
        val total = exp.sumOf { it.amount }
        if (exp.isEmpty()) {
            col.addView(act.emptyCard(L.t("stats_no_data")), act.lpw(top = 16f))
            return sv
        }

        val byCat = exp.groupBy { it.category }
            .map { it.key to it.value.sumOf { r -> r.amount } }
            .sortedByDescending { it.second }

        val donutCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainer, Shape.M)
            setPadding(ctx.dp(Space.l), ctx.dp(Space.l), ctx.dp(Space.l), ctx.dp(Space.l))
        }
        val donut = DonutView(ctx).apply {
            emptyColor = withAlpha(c.onSurfaceVariant, 0.12f)
            cTop = c.onSurface
            cSub = c.onSurfaceVariant
            centerTop = act.money(total)
            centerSub = L.t("total")
        }
        donut.setData(byCat.map { it.second.toFloat() to categoryColorChart(ctx, it.first, c) })
        donutCard.addView(donut, LinearLayout.LayoutParams(MATCH, ctx.dp(Size.donutChart)))

        val avgRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, ctx.dp(Space.m), 0, 0)
        }
        val days = when (period) {
            1 -> 7
            2 -> range.second.dayOfYear
            else -> LocalDate.now().let { now ->
                if (YearMonth.from(now) == month) now.dayOfMonth else month.lengthOfMonth()
            }
        }
        avgRow.addView(
            statLine(L.t("stats_avg"), act.money(total / days.coerceAtLeast(1))),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        avgRow.addView(statLine(L.t("stats_count"), "${exp.size}"), LinearLayout.LayoutParams(0, WRAP, 1f))
        donutCard.addView(avgRow)

        val listCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainer, Shape.M)
            setPadding(ctx.dp(Space.l), ctx.dp(Space.l), ctx.dp(Space.l), ctx.dp(Space.l))
        }
        listCard.addView(act.sectionLabel(L.t("stats_by_cat")))
        for (item in byCat) {
            listCard.addView(catRow(item.first, item.second, total))
        }

        // 宽屏（≥840dp）：左栏「口径 + 环形图 + 趋势」，右栏分类明细；两栏顶部对齐。
        // 窄屏保持原来的单列顺序（环形图 → 明细 → 趋势）。
        charts.addView(donutCard, act.lpw(top = 14f))
        list.addView(listCard, act.lpw(top = if (wide) Space.l else 12f))

        val trendCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainer, Shape.M)
            setPadding(ctx.dp(Space.l), ctx.dp(Space.l), ctx.dp(Space.l), ctx.dp(Space.m))
        }
        trendCard.addView(
            act.sectionLabel(
                when (period) {
                    1 -> L.t("stats_trend_week")
                    2 -> L.t("stats_trend_year")
                    else -> L.t("stats_trend")
                }
            )
        )
        val trend = TrendView(ctx).apply {
            barColor = withAlpha(c.primary, 0.45f)
            barColorCurrent = c.primary
            labelColor = c.onSurfaceVariant
        }
        // 趋势图跟随口径：月看最近 6 个月，周看最近 8 周，年看最近 5 年
        when (period) {
            1 -> {
                val thisWeek = today.with(java.time.DayOfWeek.MONDAY)
                for (i in 0..7) {
                    val from = thisWeek.minusWeeks((7 - i).toLong())
                    val to = from.plusDays(6)
                    trend.labels.add("${from.monthValue}/${from.dayOfMonth}")
                    trend.values.add(store.recordsIn(from, to, filters).filter { !it.income }.sumOf { it.amount }.toFloat())
                }
            }
            2 -> {
                for (i in 0..4) {
                    val y = month.year - (4 - i)
                    val from = LocalDate.of(y, 1, 1)
                    val to = LocalDate.of(y, 12, 31)
                    trend.labels.add(y.toString())
                    trend.values.add(store.recordsIn(from, to, filters).filter { !it.income }.sumOf { it.amount }.toFloat())
                }
            }
            else -> for (i in 0..5) {
                val m = month.minusMonths((5 - i).toLong())
                trend.labels.add(L.shortMonth(m))
                trend.values.add(store.expenseOf(m).toFloat())
            }
        }
        trendCard.addView(trend, LinearLayout.LayoutParams(MATCH, ctx.dp(Size.trendChart)).apply { topMargin = ctx.dp(Space.m) })
        charts.addView(trendCard, act.lpw(top = 12f))
        if (wide) {
            // 左栏限宽：环形图与趋势都是 210/150dp 高的自绘图，给 800dp 宽只会中间一个小圆。
            val chartsW = minOf(ctx.dp(Size.statsChartsMax), ((ctx.contentWidthPx() - ctx.dp(Space.l)) * 0.45f).toInt())
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(charts, LinearLayout.LayoutParams(chartsW, WRAP))
            row.addView(list, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                leftMargin = ctx.dp(Space.l)
            })
            col.addView(row)
        }
        return sv
    }

    private fun statLine(label: String, value: String): LinearLayout {
        val v = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        v.addView(ctx.txt(label, TypeRole.BodySmall.size, c.onSurfaceVariant))
        v.addView(ctx.txt(value, TypeRole.BodyMedium.size, c.onSurface, true).apply { setPadding(0, ctx.dp(Space.xs), 0, 0) })
        return v
    }

    private fun catRow(key: String, value: Double, total: Double): View {
        val wrap = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, ctx.dp(Space.m), 0, 0)
        }
        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val cc = categoryColorChart(ctx, key, c)
        val dot = View(ctx).apply { background = ctx.roundBg(cc, Shape.FULL) }
        top.addView(dot, LinearLayout.LayoutParams(ctx.dp(Size.legendDot), ctx.dp(Size.legendDot)))
        top.addView(
            ctx.txt(L.cat(key), TypeRole.BodyMedium.size, c.onSurface).apply { setPadding(ctx.dp(Space.s), 0, 0, 0) },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        top.addView(ctx.txt(act.money(value), TypeRole.BodyMedium.size, c.onSurface, true))
        val pct = if (total > 0) (value / total * 100).toInt() else 0
        top.addView(ctx.txt("  $pct%", TypeRole.BodySmall.size, c.onSurfaceVariant))
        wrap.addView(top)

        val bar = BarView(ctx).apply {
            trackColor = withAlpha(c.onSurfaceVariant, 0.14f)
            fillColor = cc
            ratio = if (total > 0) (value / total).toFloat() else 0f
        }
        wrap.addView(bar, LinearLayout.LayoutParams(MATCH, ctx.dp(Space.s)).apply { topMargin = ctx.dp(Space.s) })
        return wrap
    }
}
