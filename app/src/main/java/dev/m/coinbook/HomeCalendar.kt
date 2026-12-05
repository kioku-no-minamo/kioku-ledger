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
 * 首页的「日历」：只读月历，每个格子显示当天的**收支净额**（收入 − 支出），今天描一圈。
 *
 * 口径与首页的大数字一致：同样跟随维度筛选（[Store.dailyNet]）。
 * 只显示不响应点击——点某天跳到那天的记录还没做，别让人以为能点。
 */
object HomeCalendar {

    fun build(
        act: Activity,
        c: Colors,
        store: Store,
        ym: YearMonth,
        filters: List<DimFilter> = emptyList()
    ): View {
        val ctx: Context = act
        val net = store.dailyNet(ym, filters)
        val today = LocalDate.now()
        val lead = (ym.atDay(1).dayOfWeek.value + 6) % 7   // 周一 = 0（与本库 ISO 周一致）
        val days = ym.lengthOfMonth()
        val weeks = (lead + days + 6) / 7
        val isThisMonth = ym == YearMonth.from(today)

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainer, Shape.L)
            setPadding(ctx.dp(Space.m), ctx.dp(Space.s), ctx.dp(Space.m), ctx.dp(Space.m))
        }

        // 区块标题 + 当月净额（与下面每格加起来对得上，方便对账）
        with(Components) {
            card.addView(
                ctx.m3SectionHeader(
                    L.t("home_calendar"),
                    moneyText(net.values.sum(), store.currency),
                    c
                ),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = ctx.dp(Space.s) }
            )
        }

        card.addView(weekHeader(ctx, c))

        var day = 1 - lead
        for (w in 0 until weeks) {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            for (col in 0 until 7) {
                val cellDay = if (day in 1..days) day else 0
                row.addView(
                    dayCell(
                        ctx, c,
                        cellDay,
                        if (cellDay > 0) net[cellDay] else null,
                        cellDay > 0 && isThisMonth && cellDay == today.dayOfMonth
                    ),
                    LinearLayout.LayoutParams(0, ctx.dp(Size.touchMin), 1f)
                )
                day++
            }
            card.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        return card
    }

    /** 星期表头：周一…周日（`week_1..7`，四语都有）。 */
    private fun weekHeader(ctx: Context, c: Colors): View {
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in 1..7) {
            row.addView(
                ctx.txt(L.t("week_$i"), TypeRole.LabelSmall.size, c.onSurfaceVariant).apply {
                    gravity = Gravity.CENTER
                },
                LinearLayout.LayoutParams(0, ctx.dp(Space.xl), 1f)
            )
        }
        return row
    }

    /**
     * 一个日期格：上面是日号，下面是当天净额。今天用 primaryContainer 圆底把日号圈出来，
     * 这样「今天」在深色底上也一眼能看到。
     */
    private fun dayCell(ctx: Context, c: Colors, day: Int, minor: Long?, today: Boolean): View {
        val cell = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        if (day == 0) return cell

        val num = ctx.txt(
            "$day",
            TypeRole.LabelMedium.size,
            if (today) c.onPrimaryContainer else c.onSurface,
            today
        )
        if (today) {
            num.background = ctx.roundBg(c.primaryContainer, Shape.FULL)
            num.setPadding(ctx.dp(Space.xs), ctx.dp(Space.xxs), ctx.dp(Space.xs), ctx.dp(Space.xxs))
        }
        // 显式 WRAP：不加 LayoutParams 时会被撑成整格宽，圆底会变成一条长条
        cell.addView(num, LinearLayout.LayoutParams(WRAP, WRAP))

        if (minor != null && minor != 0L) {
            cell.addView(
                ctx.txt(compact(minor), TypeRole.LabelSmall.size, if (minor < 0) c.error else c.primary)
                    .apply { setPadding(0, ctx.dp(Space.xxs), 0, 0) }
            )
        }
        return cell
    }

    /**
     * 格子只有 ~50dp 宽，金额必须压缩：只留整数元，小于 1 元才保留一位小数。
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
