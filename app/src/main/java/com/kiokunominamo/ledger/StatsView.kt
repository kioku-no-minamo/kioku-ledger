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
            contentDescription = L.t("stats_by_cat")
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
            setPadding(ctx.dp(Space.xl), ctx.dp(Space.xl), ctx.dp(Space.xl), ctx.dp(Space.xl))
        }
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(
            ctx.txt(
                L.t("group_expenses") + " · " + L.t("total"),
                TypeRole.LabelLarge.size,
                c.onPrimaryContainer,
                heavy = true
            ),
            LinearLayout.LayoutParams(0, WRAP, 1f)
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
        top.addView(orb, LinearLayout.LayoutParams(ctx.dp(Size.heroOrb), ctx.dp(Size.heroOrb)))
        body.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))

        body.addView(
            autoAmount(act.money(total), TypeRole.DisplayMedium, 28f, c.onPrimaryContainer),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.s) }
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

    /** 环形图图例：两列紧凑网格，色点 + 分类名 + 占比（不重复金额）。 */
    private fun legendPanel(byCat: List<Pair<String, Double>>, total: Double): LinearLayout {
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainerHigh, Shape.L)
            setPadding(ctx.dp(Space.m), ctx.dp(Space.s), ctx.dp(Space.m), ctx.dp(Space.s))
        }
        byCat.take(4).chunked(2).forEachIndexed { rowIndex, chunk ->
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
        val chart = view is DonutView || view is TrendView
        val fromY = ctx.dpf(Space.s)
        val delay = (order * MotionSpec.fastEffectsMs(ctx) / 4)
            .coerceAtMost(MotionSpec.fastSpatialMs(ctx))
        view.alpha = 0f
        view.translationY = fromY
        when (view) {
            is DonutView -> view.reveal = 0f
            is TrendView -> view.reveal = 0f
            else -> {}
        }
        val anim = MotionSpec.runSprings(
            ctx,
            spatial = if (chart) M3ESpring.expressiveDefaultSpatial else M3ESpring.expressiveFastSpatial,
            effects = M3ESpring.expressiveFastEffects,
            startDelayMs = delay
        ) { sp, ef ->
            view.alpha = ef
            view.translationY = fromY * (1f - sp)
            when (view) {
                is DonutView -> {
                    view.reveal = sp.coerceIn(0f, 1f)
                    view.invalidate()
                }
                is TrendView -> {
                    view.reveal = sp.coerceIn(0f, 1f)
                    view.invalidate()
                }
                else -> {}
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
