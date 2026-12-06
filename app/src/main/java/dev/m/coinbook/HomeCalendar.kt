package dev.m.coinbook

import android.app.Activity
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

/**
 * 首页的「日历」：只读月历，每个格子显示当天的**收支净额**（收入 − 支出）。
 * 一周从**周日**开始（不是 ISO 的周一）；今天用主色 + 加粗标出，不画圈。
 *
 * 版式上几个必须守住的点（踩过）：
 * - **日号槽和金额槽都是固定高度**，没有金额的格子也占位。否则「今天没记录」的格子只有
 *   一行、垂直居中，日号会比同一行其它数字低一截，整行看着是歪的。
 * - 金额比日号弱一档（LabelSmall / 11sp），颜色只在有收支时出现，不让红字盖过日号。
 * - 今天不画圆：实心像「选中」、描边像「未选」，都不如直接给主色和字重。
 * - 格子高走 [Size.calendarRow]（日号槽 + 金额槽），行与行之间再留 4dp，别在这里写裸尺寸。
 *
 * 数据口径：每格是**当天**的净额，所以只跟随**维度**筛选（`DimFilter.isDim`）；
 * 「某一天」「只看收支」这类快速筛选不该把别的格子清零，那是下面列表的事。
 *
 * 点格子 = 把「这一天」加进筛选（再点一次取消）。选中态用整格 `secondaryContainer` 圆角底，
 * 不用圆圈套日号：今天已经用主色 + 加粗表达了，两种圆会打架。
 */
object HomeCalendar {

    fun build(
        act: Activity,
        c: Colors,
        store: Store,
        ym: YearMonth,
        filters: List<DimFilter> = emptyList(),
        /** 当前选中的日（当月日号）；null = 没选。 */
        selectedDay: Int? = null,
        /** 点某天（只回调 1..月末，空白格不响应）。 */
        onPickDay: (Int) -> Unit = {}
    ): View {
        val ctx: Context = act
        val net = store.dailyNet(ym, filters)
        val today = LocalDate.now()
        // **周起始 = 周日**（不是 ISO 的周一）：周日 = 0，周一 = 1 … 周六 = 6
        val lead = ym.atDay(1).dayOfWeek.value % 7
        val days = ym.lengthOfMonth()
        val weeks = (lead + days + 6) / 7
        val isThisMonth = ym == YearMonth.from(today)

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainer, Shape.L)
            setPadding(ctx.dp(Space.m), ctx.dp(Space.m), ctx.dp(Space.m), ctx.dp(Space.m))
        }

        card.addView(
            ctx.txt(L.t("home_calendar"), TypeRole.TitleSmall.size, c.onSurfaceVariant, true),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = ctx.dp(Space.s) }
        )
        card.addView(weekHeader(ctx, c))

        var day = 1 - lead
        for (w in 0 until weeks) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 0, 0, ctx.dp(Space.xs))
            }
            for (col in 0 until 7) {
                val cellDay = if (day in 1..days) day else 0
                row.addView(
                    dayCell(
                        ctx, c,
                        cellDay,
                        if (cellDay > 0) net[cellDay] else null,
                        cellDay > 0 && isThisMonth && cellDay == today.dayOfMonth,
                        cellDay > 0 && cellDay == selectedDay
                    ) { onPickDay(cellDay) },
                    LinearLayout.LayoutParams(0, ctx.dp(Size.calendarRow), 1f)
                )
                day++
            }
            card.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        return card
    }

    /** 星期表头：**周日开头**（Sun Mon … Sat），文案仍是 `week_7, week_1 .. week_6`。 */
    private fun weekHeader(ctx: Context, c: Colors): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, ctx.dp(Space.xs))
        }
        for (dow in intArrayOf(7, 1, 2, 3, 4, 5, 6)) {
            row.addView(
                ctx.txt(L.t("week_$dow"), TypeRole.LabelSmall.size, c.onSurfaceVariant).apply {
                    gravity = Gravity.CENTER
                },
                LinearLayout.LayoutParams(0, ctx.dp(Space.xl), 1f)
            )
        }
        return row
    }

    /**
     * 一个日期格：日号槽 + 金额槽（无金额也占位，保证同一行日号对齐）。
     */
    private fun dayCell(
        ctx: Context,
        c: Colors,
        day: Int,
        minor: Long?,
        today: Boolean,
        selected: Boolean,
        onClick: () -> Unit
    ): View {
        val cell = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        // 空白格（月初/月末补位）不参与点击，也不给 ripple
        if (day == 0) return cell
        cell.background = if (selected) {
            ctx.rippleBg(
                c.secondaryContainer,
                Shape.M,
                withAlpha(c.onSecondaryContainer, StateLayer.PRESSED)
            )
        } else {
            ctx.rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
        }
        cell.isClickable = true
        cell.setOnClickListener { onClick() }

        // 三层：今天 = 主色 + 加粗；有记录 = onSurface；空日期退到 onSurfaceVariant。
        // 今天**不画圈**——实心圆像「选中」，描边圈像「未选/禁用」，都不如直接用颜色和字重。
        val hasData = minor != null && minor != 0L
        // 选中 > 今天 > 有记录 > 空日期。选中时整格已经是容器色，日号用 on 色保证对比度。
        val numColor = when {
            selected -> c.onSecondaryContainer
            today -> c.primary
            hasData -> c.onSurface
            else -> c.onSurfaceVariant
        }
        val num = ctx.txt("$day", TypeRole.LabelMedium.size, numColor, today || hasData, today)
            .apply { gravity = Gravity.CENTER }
        cell.addView(num, LinearLayout.LayoutParams(WRAP, ctx.dp(Size.calendarDay)))

        val amount = ctx.txt(
            if (minor != null && minor != 0L) compact(minor) else "",
            TypeRole.LabelSmall.size,
            when {
                minor == null || minor == 0L -> c.onSurfaceVariant
                minor < 0 -> withAlpha(c.error, 0.9f)
                else -> withAlpha(c.primary, 0.9f)
            }
        ).apply { gravity = Gravity.CENTER }
        cell.addView(amount, LinearLayout.LayoutParams(WRAP, ctx.dp(Size.calendarAmount)))
        return cell
    }

    /**
     * 格子只有 ~1/7 屏宽，金额必须压缩：只留整数元，小于 1 元才保留一位小数。
     * 用 ASCII 的 +/−，与记账页上「支出为负」的写法一致。
     */
    private fun compact(minor: Long): String {
        val yuan = Math.abs(minor) / 100.0
        val body = if (yuan >= 1.0) {
            Math.round(yuan).toString()
        } else {
            String.format(Locale.US, "%.1f", yuan)
        }
        return (if (minor < 0) "-" else "+") + body
    }


    private const val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
    private const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT
}
