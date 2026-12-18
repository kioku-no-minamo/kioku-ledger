package com.kiokunominamo.ledger

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * 手搓的 Material 3 风格日历选择器。
 *
 * 不用框架的 DatePickerDialog：那个出来是方角灰底 + 大写 CANCEL/OK，
 * 跟 App 内其它组件不是一个语言。
 */
class MiniDatePicker(
    private val act: Activity,
    private val c: Colors,
    initial: LocalDate,
    private val onSelect: (LocalDate) -> Unit
) : LinearLayout(act) {

    var selected: LocalDate = initial
        private set

    private var shown: YearMonth = YearMonth.from(initial)
    private val headerRow = LinearLayout(act)
    private val gridBox = LinearLayout(act).apply { orientation = VERTICAL }

    init {
        orientation = VERTICAL
        addView(headerRow, LayoutParams(MATCH, WRAP))
        addView(gridBox, LayoutParams(MATCH, WRAP).apply { topMargin = act.dp(Space.m) })
        rebuild()
    }

    fun rebuild() {
        buildHeader()
        buildGrid()
    }

    private fun buildHeader() {
        headerRow.removeAllViews()
        headerRow.orientation = HORIZONTAL
        headerRow.gravity = Gravity.CENTER_VERTICAL

        val label = act.txt(monthTitle(), TypeRole.BodyMedium.size, c.onSurface, true).apply {
            gravity = Gravity.CENTER
        }
        headerRow.addView(nav(R.drawable.ic_chevron_left) {
            shown = shown.minusMonths(1)
            rebuild()
        }, LayoutParams(act.dp(Size.dateArrowW), act.dp(Size.dateArrowH)))
        headerRow.addView(label, LayoutParams(0, WRAP, 1f))
        headerRow.addView(nav(R.drawable.ic_chevron_right) {
            shown = shown.plusMonths(1)
            rebuild()
        }, LayoutParams(act.dp(Size.dateArrowW), act.dp(Size.dateArrowH)))
    }

    /** 月份标题：交给 `L.monthLabel`，中 / 英 / 日 / 拉丁语同一处口径。 */
    private fun monthTitle(): String = L.monthLabel(java.time.YearMonth.from(shown))

    private fun nav(res: Int, action: () -> Unit): android.widget.ImageView =
        android.widget.ImageView(act).apply {
            setImageResource(res)
            setColorFilter(c.onSurface)
            val p = act.dp(Size.dateNavPad)
            setPadding(p, p, p, p)
            background = act.rippleBg(0x00000000, Shape.FULL, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { action() }
        }

    private fun buildGrid() {
        gridBox.removeAllViews()
        val locale = Locale.getDefault()
        val firstDow: DayOfWeek = WeekFields.of(locale).firstDayOfWeek

        // 星期表头（窄名，跟随系统语言的第一天）
        val wkRow = LinearLayout(act).apply { orientation = HORIZONTAL }
        for (i in 0 until 7) {
            val d = firstDow.plus(i.toLong())
            wkRow.addView(
                // 系统 locale 里没有 la（拉丁语是应用内彩蛋），NARROW 会给出英文的 S M T W T F S；
                // 拉丁语从文案表的星期名取首字母（Lun → L、Mer → M …）
                act.txt(
                    if (L.lang == "la") L.t("week_${d.value}").take(1)
                    else d.getDisplayName(TextStyle.NARROW, locale),
                    TypeRole.BodySmall.size,
                    // 周末与工作日分开，和首页日历同一个口径
                    if (d == DayOfWeek.SUNDAY || d == DayOfWeek.SATURDAY) c.tertiary
                    else c.onSurfaceVariant
                )
                    .apply { gravity = Gravity.CENTER },
                LayoutParams(0, act.dp(Size.dateWeekHeader), 1f)
            )
        }
        gridBox.addView(wkRow, LayoutParams(MATCH, WRAP))

        val first = shown.atDay(1)
        val offset = ((first.dayOfWeek.value - firstDow.value) + 7) % 7
        val len = shown.lengthOfMonth()
        val rows = (offset + len + 6) / 7
        var day = 1

        for (r in 0 until rows) {
            val row = LinearLayout(act).apply { orientation = HORIZONTAL }
            for (col in 0 until 7) {
                val idx = r * 7 + col
                if (idx < offset || day > len) {
                    row.addView(View(act), LayoutParams(0, act.dp(Size.dateCell), 1f))
                } else {
                    row.addView(dayCell(shown.atDay(day)), LayoutParams(0, act.dp(Size.dateCell), 1f))
                    day++
                }
            }
            gridBox.addView(row, LayoutParams(MATCH, WRAP))
        }
    }

    private fun dayCell(date: LocalDate): FrameLayout {
        val isSel = date == selected
        val isToday = date == LocalDate.now()

        val cell = FrameLayout(act)
        val tv = act.txt(date.dayOfMonth.toString(), TypeRole.BodyMedium.size, if (isSel) c.onPrimary else c.onSurface, isSel)
        tv.gravity = Gravity.CENTER
        tv.background = when {
            isSel -> act.roundBg(c.primary, Shape.FULL)
            isToday -> act.roundBg(0x00000000, Shape.FULL, c.primary)
            else -> act.rippleBg(0x00000000, Shape.FULL, withAlpha(c.onSurface, StateLayer.PRESSED))
        }
        tv.isClickable = true
        tv.setOnClickListener {
            selected = date
            onSelect(date)
            rebuild()
        }
        cell.addView(tv, FrameLayout.LayoutParams(act.dp(Size.avatar), act.dp(Size.avatar), Gravity.CENTER))
        return cell
    }
}
