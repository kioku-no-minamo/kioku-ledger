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

    internal fun MainActivity.rangeText(from: LocalDate, to: LocalDate): String =
        String.format(L.t("stats_range"), from.toString(), to.toString())

    internal fun MainActivity.statsPage(): View {
        val (sv, col) = pageScroll()
        // 宽屏（≥840dp）：左栏是「口径 + 环形图 + 趋势」，右栏是分类明细。
        // 左栏限宽（≤480dp），环形图不会躺在一张 800dp 的空卡里；窄屏两栏都指向 col。
        val wide = isExpandedWindow()
        val charts = if (wide) LinearLayout(this).apply { orientation = LinearLayout.VERTICAL } else col
        val list = if (wide) LinearLayout(this).apply { orientation = LinearLayout.VERTICAL } else col

        // 口径切换：月 / 周 / 年。周取本周（周一至周日），年取所选月份的年份。
        // M3 segmented button：40dp 高、FULL 圆角、选中段带勾选图标
        val seg = with(Components) {
            m3SegmentedButton(
                listOf(
                    L.t("stats_period_month"),
                    L.t("stats_period_week"),
                    L.t("stats_period_year")
                ),
                statsPeriod,
                c
            ) { i ->
                statsPeriod = i
                showPage(page)
            }
        }
        charts.addView(seg, lpw(top = Space.l))
        if (statsPeriod == 0) charts.addView(monthSwitcher(), lpw(top = 10f))

        val today = LocalDate.now()
        val range: Pair<java.time.LocalDate, java.time.LocalDate> = when (statsPeriod) {
            1 -> today.with(java.time.DayOfWeek.MONDAY).let { it to it.plusDays(6) }
            2 -> LocalDate.of(month.year, 1, 1) to LocalDate.of(month.year, 12, 31)
            else -> month.atDay(1) to month.atEndOfMonth()
        }
        charts.addView(
            txt(rangeText(range.first, range.second), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setPadding(dp(Space.xs), dp(Space.s), 0, 0)
            },
            lpw()
        )

        // 统计只算支出；筛选维度/标签时跟首页保持一致
        val exp = store.recordsIn(range.first, range.second, dimFilters).filter { !it.income }
        val total = exp.sumOf { it.amount }
        if (exp.isEmpty()) {
            col.addView(emptyCard(L.t("stats_no_data")), lpw(top = 16f))
            return sv
        }

        val byCat = exp.groupBy { it.category }
            .map { it.key to it.value.sumOf { r -> r.amount } }
            .sortedByDescending { it.second }

        val donutCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
        }
        val donut = DonutView(this).apply {
            emptyColor = withAlpha(c.onSurfaceVariant, 0.12f)
            cTop = c.onSurface
            cSub = c.onSurfaceVariant
            centerTop = money(total)
            centerSub = L.t("total")
        }
        donut.setData(byCat.map { it.second.toFloat() to categoryColorChart(this, it.first, c) })
        donutCard.addView(donut, LinearLayout.LayoutParams(MATCH, dp(210f)))

        val avgRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(Space.m), 0, 0)
        }
        val days = when (statsPeriod) {
            1 -> 7
            2 -> range.second.dayOfYear
            else -> LocalDate.now().let { now ->
                if (YearMonth.from(now) == month) now.dayOfMonth else month.lengthOfMonth()
            }
        }
        avgRow.addView(statLine(L.t("stats_avg"), money(total / days.coerceAtLeast(1))), LinearLayout.LayoutParams(0, WRAP, 1f))
        avgRow.addView(statLine(L.t("stats_count"), "${exp.size}"), LinearLayout.LayoutParams(0, WRAP, 1f))
        donutCard.addView(avgRow)

        val listCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
        }
        listCard.addView(sectionLabel(L.t("stats_by_cat")))
        for (item in byCat) {
            listCard.addView(catRow(item.first, item.second, total))
        }

        // 宽屏（≥840dp）：左栏「口径 + 环形图 + 趋势」，右栏分类明细；两栏顶部对齐。
        // 窄屏保持原来的单列顺序（环形图 → 明细 → 趋势）。
        charts.addView(donutCard, lpw(top = 14f))
        list.addView(listCard, lpw(top = if (wide) Space.l else 12f))

        val trendCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.m))
        }
        trendCard.addView(
            sectionLabel(
                when (statsPeriod) {
                    1 -> L.t("stats_trend_week")
                    2 -> L.t("stats_trend_year")
                    else -> L.t("stats_trend")
                }
            )
        )
        val trend = TrendView(this).apply {
            barColor = withAlpha(c.primary, 0.45f)
            barColorCurrent = c.primary
            labelColor = c.onSurfaceVariant
        }
        // 趋势图跟随口径：月看最近 6 个月，周看最近 8 周，年看最近 5 年
        when (statsPeriod) {
            1 -> {
                val thisWeek = today.with(java.time.DayOfWeek.MONDAY)
                for (i in 0..7) {
                    val from = thisWeek.minusWeeks((7 - i).toLong())
                    val to = from.plusDays(6)
                    trend.labels.add("${from.monthValue}/${from.dayOfMonth}")
                    trend.values.add(store.recordsIn(from, to, dimFilters).filter { !it.income }.sumOf { it.amount }.toFloat())
                }
            }
            2 -> {
                for (i in 0..4) {
                    val y = month.year - (4 - i)
                    val from = LocalDate.of(y, 1, 1)
                    val to = LocalDate.of(y, 12, 31)
                    trend.labels.add(y.toString())
                    trend.values.add(store.recordsIn(from, to, dimFilters).filter { !it.income }.sumOf { it.amount }.toFloat())
                }
            }
            else -> for (i in 0..5) {
                val m = month.minusMonths((5 - i).toLong())
                trend.labels.add(L.shortMonth(m))
                trend.values.add(store.expenseOf(m).toFloat())
            }
        }
        trendCard.addView(trend, LinearLayout.LayoutParams(MATCH, dp(150f)).apply { topMargin = dp(Space.m) })
        charts.addView(trendCard, lpw(top = 12f))
        if (wide) {
            // 左栏限宽：环形图与趋势都是 210/150dp 高的自绘图，给 800dp 宽只会中间一个小圆。
            val chartsW = minOf(dp(480f), ((contentWidthPx() - dp(Space.l)) * 0.45f).toInt())
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(charts, LinearLayout.LayoutParams(chartsW, WRAP))
            row.addView(list, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                leftMargin = dp(Space.l)
            })
            col.addView(row)
        }
        return sv
    }

    internal fun MainActivity.statLine(label: String, value: String): LinearLayout {
        val v = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        v.addView(txt(label, TypeRole.BodySmall.size, c.onSurfaceVariant))
        v.addView(txt(value, TypeRole.BodyMedium.size, c.onSurface, true).apply { setPadding(0, dp(Space.xs), 0, 0) })
        return v
    }

    internal fun MainActivity.catRow(key: String, value: Double, total: Double): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(Space.m), 0, 0)
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val cc = categoryColorChart(this, key, c)
        val dot = View(this).apply { background = roundBg(cc, Shape.FULL) }
        top.addView(dot, LinearLayout.LayoutParams(dp(9f), dp(9f)))
        top.addView(
            txt(L.cat(key), TypeRole.BodyMedium.size, c.onSurface).apply { setPadding(dp(Space.s), 0, 0, 0) },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        top.addView(txt(money(value), TypeRole.BodyMedium.size, c.onSurface, true))
        val pct = if (total > 0) (value / total * 100).toInt() else 0
        top.addView(txt("  $pct%", TypeRole.BodySmall.size, c.onSurfaceVariant))
        wrap.addView(top)

        val bar = BarView(this).apply {
            trackColor = withAlpha(c.onSurfaceVariant, 0.14f)
            fillColor = cc
            ratio = if (total > 0) (value / total).toFloat() else 0f
        }
        wrap.addView(bar, LinearLayout.LayoutParams(MATCH, dp(Space.s)).apply { topMargin = dp(Space.s) })
        return wrap
    }

    // ---------------------------------------------------------------- settings
