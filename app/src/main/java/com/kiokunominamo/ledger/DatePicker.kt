package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.animation.ValueAnimator
import android.app.Activity
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * 手搓的 Material 3 Expressive 日历选择器。
 *
 * 不用框架的 DatePickerDialog：那个出来是方角灰底 + 大写 CANCEL/OK，
 * 跟 App 内其它组件不是一个语言。
 *
 * M3E 版式：
 * - 顶部是一整个 FULL 胶囊形的月份导航条（surfaceContainerHighest）：左右 48dp 箭头 + TitleLarge 500 月份；
 * - 星期表头 LabelMedium（500），周末用 tertiary；
 * - 日格行高 48dp（[Size.touchMin]），整格可点：选中 = primaryContainer 圆形 + heavy，
 *   今天 = primary 描边圆，普通日 = 透明圆；有记录的日期在圆内下方画一个强调小圆点；
 * - 换月：网格用 spatial（横向 16dp→0，轻微过冲）+ effects（alpha）两条弹簧入场，
 *   旧网格立刻移除，第一帧就是新月份，不会出现旧内容闪回。
 *
 * 对话框一侧（[MdDialog.show]）会识别本控件：内容贴齐对话框宽度，外侧保留页边；
 * 窄屏放不下 7 个 48dp 日格时才收窄页边。
 */
class MiniDatePicker(
    private val act: Activity,
    private val c: Colors,
    initial: LocalDate,
    /** 可选的「有记录」日期集合：在日号圆内画小圆点。默认空集，不影响既有调用。 */
    private val eventDates: Set<LocalDate> = emptySet(),
    private val onSelect: (LocalDate) -> Unit
) : LinearLayout(act) {

    var selected: LocalDate = initial
        private set

    private var shown: YearMonth = YearMonth.from(initial)
    private val headerRow = LinearLayout(act)
    private val gridBox = LinearLayout(act).apply { orientation = VERTICAL }
    private var gridMotion: ValueAnimator? = null

    init {
        orientation = VERTICAL
        headerRow.orientation = HORIZONTAL
        headerRow.gravity = Gravity.CENTER_VERTICAL
        headerRow.background = act.roundBg(c.surfaceContainerHighest, Shape.FULL)
        headerRow.setPadding(
            act.dp(Space.xs), act.dp(Space.xs), act.dp(Space.xs), act.dp(Space.xs)
        )
        // 月份胶囊左右缩进 16dp（日格网格仍是全宽，保证 7 列都 ≥48dp）。
        addView(headerRow, LayoutParams(MATCH, WRAP).apply {
            leftMargin = act.dp(Space.l)
            rightMargin = act.dp(Space.l)
        })
        addView(gridBox, LayoutParams(MATCH, WRAP).apply { topMargin = act.dp(Space.s) })
        rebuild()
    }

    fun rebuild() {
        gridMotion?.cancel()
        gridMotion = null
        gridBox.alpha = 1f
        gridBox.translationX = 0f
        buildHeader()
        buildGrid()
    }

    /** 换月：新网格用 spatial（横移）+ effects（淡入）入场。 */
    private fun shiftMonth(delta: Long, dir: Int) {
        shown = shown.plusMonths(delta)
        rebuild()
        if (!Motion.enabled(act)) return
        val from = act.dpf(Space.l) * dir
        gridBox.alpha = 0f
        gridBox.translationX = from
        gridMotion = MotionSpec.runSprings(
            act,
            spatial = M3ESpring.expressiveFastSpatial,
            effects = M3ESpring.expressiveFastEffects,
            onEnd = { gridMotion = null }
        ) { sp, ef ->
            gridBox.alpha = ef
            gridBox.translationX = from * (1f - sp)
        }
    }

    private fun buildHeader() {
        headerRow.removeAllViews()

        val label = act.txt(monthTitle(), TypeRole.TitleLarge.size, c.onSurface, heavy = true).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        headerRow.addView(
            nav(R.drawable.ic_chevron_left, L.t("a11y_prev_month")) { shiftMonth(-1, -1) },
            LayoutParams(act.dp(Size.touchMin), act.dp(Size.touchMin))
        )
        headerRow.addView(
            label,
            LayoutParams(0, WRAP, 1f).apply {
                leftMargin = act.dp(Space.xs)
                rightMargin = act.dp(Space.xs)
            }
        )
        headerRow.addView(
            nav(R.drawable.ic_chevron_right, L.t("a11y_next_month")) { shiftMonth(1, 1) },
            LayoutParams(act.dp(Size.touchMin), act.dp(Size.touchMin))
        )
    }

    /** 月份标题：交给 `L.monthLabel`，中 / 英 / 日 / 拉丁语同一处口径。 */
    private fun monthTitle(): String = L.monthLabel(YearMonth.from(shown))

    /** 48dp 触摸目标 + 24dp 图标（padding 12）+ contentDescription + FULL ripple + pressScale。 */
    private fun nav(res: Int, desc: String, action: () -> Unit): ImageView =
        ImageView(act).apply {
            setImageResource(res)
            setColorFilter(c.onSurface)
            contentDescription = desc
            val p = act.dp((Size.touchMin - Size.icon) / 2f)
            setPadding(p, p, p, p)
            background = act.rippleBg(0x00000000, Shape.FULL, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
            with(Components) { pressScale(0.94f) }
        }

    private fun buildGrid() {
        gridBox.removeAllViews()
        // 星期表头和一周起点跟随界面语言，而不是只跟系统 locale（西班牙语周一开头）。
        val locale = when (L.lang) {
            "zh" -> Locale.SIMPLIFIED_CHINESE
            "en" -> Locale.ENGLISH
            "ja" -> Locale.JAPAN
            "es" -> Locale.forLanguageTag("es-ES")
            else -> Locale.getDefault()
        }
        val firstDow: DayOfWeek = WeekFields.of(locale).firstDayOfWeek

        // 星期表头（窄名，跟随系统语言的第一天）：LabelMedium 500，周末用 tertiary
        val wkRow = LinearLayout(act).apply { orientation = HORIZONTAL }
        for (i in 0 until 7) {
            val d = firstDow.plus(i.toLong())
            wkRow.addView(
                // 系统 locale 里没有 la（拉丁语是应用内彩蛋），NARROW 会给出英文的 S M T W T F S；
                // 拉丁语从文案表的星期名取首字母（Lun → L、Mer → M …）
                act.txt(
                    when (L.lang) {
                        "la" -> L.t("week_${d.value}").take(1)
                        "es" -> ES_WEEK_NARROW[d.value - 1]
                        else -> d.getDisplayName(TextStyle.NARROW, locale)
                    },
                    TypeRole.LabelMedium.size,
                    // 周末与工作日分开，和首页日历同一个口径
                    if (d == DayOfWeek.SUNDAY || d == DayOfWeek.SATURDAY) c.tertiary
                    else c.onSurfaceVariant,
                    medium = true
                ).apply { gravity = Gravity.CENTER },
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
                    row.addView(View(act), LayoutParams(0, act.dp(Size.touchMin), 1f))
                } else {
                    row.addView(dayCell(shown.atDay(day)), LayoutParams(0, act.dp(Size.touchMin), 1f))
                    day++
                }
            }
            gridBox.addView(row, LayoutParams(MATCH, WRAP))
        }
    }

    private fun dayCell(date: LocalDate): FrameLayout {
        val isSel = date == selected
        val isToday = date == LocalDate.now()
        val hasEvent = date in eventDates

        // 整格是 48dp 高的触摸目标（列宽由对话框为日期选择器放宽后保证 ≥48dp）。
        val cell = FrameLayout(act).apply {
            isClickable = true
            isFocusable = true
            isSelected = isSel
            contentDescription = L.dayLabel(date)
            background = act.rippleBg(
                0x00000000, Shape.FULL, withAlpha(c.primary, StateLayer.PRESSED)
            )
            setOnClickListener {
                selected = date
                onSelect(date)
                rebuild()
            }
        }
        val tv = act.txt(
            date.dayOfMonth.toString(),
            TypeRole.BodyLarge.size,
            when {
                isSel -> c.onPrimaryContainer
                isToday -> c.primary
                else -> c.onSurface
            },
            medium = isToday && !isSel,
            heavy = isSel
        ).apply {
            gravity = Gravity.CENTER
            background = when {
                isSel -> act.roundBg(c.primaryContainer, Shape.FULL)
                isToday -> act.roundBg(0x00000000, Shape.FULL, c.primary)
                else -> null
            }
            // 语义由整格（cell）承担，避免 TalkBack 把日号再读一遍。
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        cell.addView(
            tv,
            FrameLayout.LayoutParams(act.dp(Size.avatar), act.dp(Size.avatar), Gravity.CENTER)
        )
        if (hasEvent) {
            // 事件点：画在日号圆内下方，不改变圆形尺寸与选中态。
            val dot = View(act).apply {
                background = act.roundBg(if (isSel) c.primary else c.tertiary, Shape.FULL)
            }
            cell.addView(
                dot,
                FrameLayout.LayoutParams(
                    act.dp(Space.xs), act.dp(Space.xs),
                    Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
                ).apply { bottomMargin = act.dp(Space.xs) }
            )
        }
        return cell
    }
}
