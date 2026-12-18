package com.kiokunominamo.ledger

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

/**
 * 首页的「日历」卡片：只读月历，每个格子显示当天的**收支净额**（收入 − 支出）。
 *
 * 两种形态：
 * - **收起**（默认）：只有表头 + **一行**（今天所在的那一周，选了某天就跟着那一天走）。
 *   首页本来就要能直接看到最近几笔账，展开的六行月历会把它们全顶到屏幕外。
 * - 表头右侧给**本周净额**（收起态看到的就是这一周，与屏幕上的行对得上）；只在锚点周
 *   正好是今天那一周时显示。**不重复本月净额**——那是上面 Balance tile 的活。
 * - **展开**：完整月历 + 星期表头。
 *
 * 点表头切换形态；切换只重建卡片内部，**不走 `showPage`**——否则整页重建会把列表滚回顶部，
 * 展开一下就被弹回上面很难受。展开状态存在 Activity 上（[MainActivity.calendarExpanded]），
 * 筛选、换页导致的重建都不会把它重置。
 *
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
class HomeCalendarCard(
    private val act: Activity,
    private val c: Colors,
    store: Store,
    private val ym: YearMonth,
    filters: List<DimFilter> = emptyList(),
    /** 当前选中的日（当月日号）；null = 没选。 */
    private val selectedDay: Int? = null,
    expanded: Boolean = false,
    /** 形态变了就回调一次，调用方把它存在 Activity 上，页面重建后才知道该展开还是收起。 */
    private val onToggleExpand: (Boolean) -> Unit = {},
    /** 点某天（只回调 1..月末，空白格不响应）。 */
    private val onPickDay: (Int) -> Unit = {}
) : LinearLayout(act) {

    private val net: Map<Int, Long> = store.dailyNet(ym, filters)
    private val currency: String = store.currency
    private val today: LocalDate = LocalDate.now()
    /** 周起始 = 周日：周日 = 0，周一 = 1 … 周六 = 6。 */
    private val lead: Int = ym.atDay(1).dayOfWeek.value % 7
    private val days: Int = ym.lengthOfMonth()
    private val weeks: Int = (lead + days + 6) / 7
    private val isThisMonth: Boolean = ym == YearMonth.from(today)

    private val body = LinearLayout(act).apply { orientation = VERTICAL }
    private val chevron = ImageView(act).apply {
        setImageResource(R.drawable.ic_chevron_right)
        setColorFilter(c.onSurfaceVariant)
    }

    private var expanded: Boolean = expanded

    init {
        orientation = VERTICAL
        background = act.roundBg(c.surfaceContainer, Shape.L)
        setPadding(act.dp(Space.m), act.dp(Space.m), act.dp(Space.m), act.dp(Space.m))

        addView(header(), LayoutParams(MATCH, WRAP))
        addView(body, LayoutParams(MATCH, WRAP).apply { topMargin = act.dp(Space.s) })
        renderBody()
    }

    /** 表头：标题 + 当月净额 + 展开箭头；整行都可点。 */
    private fun header(): View {
        val row = LinearLayout(act).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = act.rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { setExpanded(!expanded) }
            // 表头是「切换形态」的按钮，不是列表项，左右各收一点内边距
            setPadding(act.dp(Space.xs), 0, act.dp(Space.xs), 0)
        }
        row.addView(
            act.txt(L.t("home_calendar"), TypeRole.TitleSmall.size, c.onSurfaceVariant, true),
            LayoutParams(0, WRAP, 1f)
        )
        // 表头给的是**本周**净额：收起态显示的就是这一周，跟屏幕上的行对得上；
        // 而「本月净额」上面 Balance tile 已经有了，摆两遍只会让人怀疑哪个准。
        // 只有锚点周正好是今天那一周才显示——别的月份/别的周挂「本周」这个词就是错的。
        if (showsThisWeekNet()) {
            val wn = weekNet()
            row.addView(
                act.txt(L.t("this_week"), TypeRole.BodySmall.size, c.onSurfaceVariant),
                LayoutParams(WRAP, WRAP).apply { marginEnd = act.dp(Space.s) }
            )
            row.addView(
                act.txt(
                    signedMoney(wn),
                    TypeRole.BodySmall.size,
                    when {
                        wn < 0 -> c.error
                        wn > 0 -> c.primary
                        else -> c.onSurfaceVariant
                    },
                    medium = true
                )
            )
        }
        row.addView(
            chevron,
            LayoutParams(act.dp(Size.iconSmall), act.dp(Size.iconSmall)).apply {
                marginStart = act.dp(Space.s)
            }
        )
        return row
    }

    fun setExpanded(value: Boolean) {
        if (expanded == value) return
        expanded = value
        renderBody()
        onToggleExpand(value)
    }

    private fun renderBody() {
        // 收起 → 箭头朝下（点开）；展开 → 朝上（收起）
        chevron.animate()
            .rotation(if (expanded) -90f else 90f)
            .setDuration(MotionSpec.stateMs(act))
            .setInterpolator(MotionSpec.enter)
            .start()
        body.removeAllViews()
        if (expanded) {
            // 星期表头只在展开时有意义；收起时一行格子省下 28dp，够多显示半条记录
            body.addView(weekHeader(), LayoutParams(MATCH, WRAP))
            for (w in 0 until weeks) body.addView(rowAt(w), LayoutParams(MATCH, WRAP))
        } else {
            body.addView(rowAt(collapsedRow()), LayoutParams(MATCH, WRAP))
        }
    }

    /**
     * 收起时显示哪一行：跟着选中日走，其次今天（当月），再其次第一行。
     * 选了某天却看不到它，收起形态就成了误导。
     */
    private fun collapsedRow(): Int = (((anchorDay() - 1) + lead) / 7).coerceIn(0, weeks - 1)

    /** 收起态的「锚点日」：选中日优先，其次今天，最后当月 1 号。 */
    private fun anchorDay(): Int = selectedDay ?: if (isThisMonth) today.dayOfMonth else 1

    /** 某日所在那一周的起始日号（周日开头）。可能 ≤0 或 >月末，表示这一周跨月。 */
    private fun weekStart(day: Int): Int = day - ((lead + day - 1) % 7)

    /** 锚点日那一周的净额；只累加落在**本月**的天（跨月那几天日历上没有格子）。 */
    private fun weekNet(): Long {
        val start = weekStart(anchorDay())
        var sum = 0L
        for (d in start until start + 7) if (d in 1..days) sum += net[d] ?: 0L
        return sum
    }

    /** 只有锚点周 == 今天所在周时，表头才配叫「本周」。 */
    private fun showsThisWeekNet(): Boolean =
        isThisMonth && weekStart(anchorDay()) == weekStart(today.dayOfMonth)

    /** 金额：正数补 `+`，负数交给货币格式化器带 `-`。 */
    private fun signedMoney(minor: Long): String = when {
        minor > 0 -> "+" + moneyText(minor, currency)
        else -> moneyText(minor, currency)
    }

    private fun rowAt(week: Int): View {
        val row = LinearLayout(act).apply {
            orientation = HORIZONTAL
            setPadding(0, 0, 0, act.dp(Space.xs))
        }
        var day = week * 7 - lead + 1
        for (col in 0 until 7) {
            val cellDay = if (day in 1..days) day else 0
            row.addView(
                dayCell(
                    cellDay,
                    if (cellDay > 0) net[cellDay] else null,
                    cellDay > 0 && isThisMonth && cellDay == today.dayOfMonth,
                    cellDay > 0 && cellDay == selectedDay
                ) { onPickDay(cellDay) },
                LayoutParams(0, act.dp(Size.calendarRow), 1f)
            )
            day++
        }
        return row
    }

    /** 星期表头：**周日开头**（Sun Mon … Sat），文案仍是 `week_7, week_1 .. week_6`。 */
    private fun weekHeader(): View {
        val row = LinearLayout(act).apply {
            orientation = HORIZONTAL
            setPadding(0, 0, 0, act.dp(Space.xs))
        }
        for (dow in intArrayOf(7, 1, 2, 3, 4, 5, 6)) {
            row.addView(
                act.txt(L.t("week_$dow"), TypeRole.LabelSmall.size, headerColor(dow)).apply {
                    gravity = Gravity.CENTER
                },
                LayoutParams(0, act.dp(Space.xl), 1f)
            )
        }
        return row
    }

    /**
     * 星期表头的颜色：**周末（周日 / 周六）用 tertiary**，和工作日（onSurfaceVariant）分开。
     *
     * 只给表头着色、不动日期格：格子里的颜色已经在表达「今天 / 选中 / 有记录 / 空」，
     * 再叠一层周末色会跟这四种状态打架。要用传统日历那种周末红，把这里换成 `c.error` 即可。
     */
    private fun headerColor(dow: Int): Int =
        if (dow == 7 || dow == 6) c.tertiary else c.onSurfaceVariant

    /** 一个日期格：日号槽 + 金额槽（无金额也占位，保证同一行日号对齐）。 */
    private fun dayCell(
        day: Int,
        minor: Long?,
        today: Boolean,
        selected: Boolean,
        onClick: () -> Unit
    ): View {
        val cell = LinearLayout(act).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
        }
        // 空白格（月初/月末补位）不参与点击，也不给 ripple
        if (day == 0) return cell
        cell.background = if (selected) {
            act.rippleBg(
                c.secondaryContainer,
                Shape.M,
                withAlpha(c.onSecondaryContainer, StateLayer.PRESSED)
            )
        } else {
            act.rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
        }
        cell.isClickable = true
        cell.setOnClickListener { onClick() }

        val hasData = minor != null && minor != 0L
        // 选中 > 今天 > 有记录 > 空日期。选中时整格已经是容器色，日号用 on 色保证对比度。
        val numColor = when {
            selected -> c.onSecondaryContainer
            today -> c.primary
            hasData -> c.onSurface
            else -> c.onSurfaceVariant
        }
        val num = act.txt("$day", TypeRole.LabelMedium.size, numColor, today || hasData, today)
            .apply { gravity = Gravity.CENTER }
        cell.addView(num, LayoutParams(WRAP, act.dp(Size.calendarDay)))

        val amount = act.txt(
            if (hasData) compact(minor ?: 0L) else "",
            TypeRole.LabelSmall.size,
            when {
                !hasData -> c.onSurfaceVariant
                (minor ?: 0L) < 0 -> withAlpha(c.error, 0.9f)
                else -> withAlpha(c.primary, 0.9f)
            }
        ).apply { gravity = Gravity.CENTER }
        cell.addView(amount, LayoutParams(WRAP, act.dp(Size.calendarAmount)))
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

    private companion object {
        const val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
        const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT
        const val HORIZONTAL = LinearLayout.HORIZONTAL
        const val VERTICAL = LinearLayout.VERTICAL
    }
}
