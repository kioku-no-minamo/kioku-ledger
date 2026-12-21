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
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

/**
 * 首页的「日历」卡片：只读月历，每个格子显示当天的**收支净额**（收入 − 支出）。
 *
 * 两种形态：
 * - **收起**（默认）：只有表头 + **星期表头 + 一行**（今天所在的那一周，选了某天就跟着那一天走）。
 *   首页本来就要能直接看到最近几笔账，展开的六行月历会把它们全顶到屏幕外。
 * - 表头右侧给**本周净额**（收起态看到的就是这一周，与屏幕上的行对得上）；只在锚点周
 *   正好是今天那一周时显示。**不重复本月净额**——那是上面 Balance tile 的活。
 * - **展开**：完整月历 + 星期表头。
 *
 * 点表头切换形态；切换只重建卡片内部，**不走 `showPage`**——否则整页重建会把列表滚回顶部，
 * 展开一下就被弹回上面很难受。展开状态存在 Activity 上（[MainActivity.calendarExpanded]），
 * 筛选、换页导致的重建都不会把它重置。
 *
 * 3.57 的 M3E 容器：外卡 surfaceContainerLow / 28dp；表头是 TitleMedium emphasized，
 * 右侧本周净额收成一枚 tonal 胶囊，展开 / 收起箭头放在 40dp 圆形状态容器里。
 * 日期格放进 surfaceContainerHigh 的 16dp 内嵌面板；点某天仍是 secondaryContainer +
 * FULL 胶囊（未选为 12dp 圆角），今天仍只给主色 + 强调字重，不叠圆形。
 *
 * 3.60 起收起态也带**星期表头**（Sun…Sat / 周日…周六），不再是一排没有上下文的 13…19 数字；
 * 收起行是「锚点周」，有金额的格子照常显示净额。
 *
 * 3.61 收起态垂直留白对齐：旧收起面板 80dp 里，上边界→星期表头只有 4dp，日期→下边界却有
 * 24dp（空着的 16dp 金额槽 + 行底 4dp + 面板底 4dp），上轻下重。现在没有金额的锚点周走
 * compact 周条：只在 40dp 触达高度里居中画日号（不占金额槽），内容上下各留 8dp，使
 * 「上边界→表头」「表头→日期」「日期→下边界」都是 12dp；有金额的周仍保留金额槽，内容上下
 * 各 8dp。两种形态面板总高都是 84dp，月份 / 筛选切换时高度不变。
 *
 * 动效：箭头旋转走 fast spatial 弹簧；展开时高度走 default spatial 弹簧，内容被裁切 +
 * 轻微下滑 + effects 淡入。
 *
 * **收起动画（3.60 修）**：旧做法是保留展开内容把 body 高度从整月缩到一行，结束时才把内容
 * 换成锚点周；缩到一半时看到的是表头/第一周，最后突然跳到锚点周（比如 13–19），所以看着
 * 像「先卷帘、再闪一下」。现在改为在 panel 上叠一层**收起态快照**（星期表头 + 锚点周）并
 * 淡入，同时把下方展开内容的高度用 spatial 弹簧卷起；结束时 body 换成与 overlay 完全相同的
 * 收起态再移除 overlay，同帧替换，不再跳变。所有动效走 MotionSpec / M3ESpring，并尊重减少
 * 动态效果。
 *
 * 版式上几个必须守住的点（踩过）：
 * - **日号槽和金额槽都是固定高度**，没有金额的格子也占位。否则「今天没记录」的格子只有
 *   一行、垂直居中，日号会比同一行其它数字低一截，整行看着是歪的。
 * - 金额比日号弱一档（LabelSmall / 11sp），颜色只在有收支时出现，不让红字盖过日号。
 * - 展开 / 有金额的收起行：格子高走 [Size.calendarRow]（日号槽 + 金额槽），行与行之间再留
 *   4dp；**没有金额的收起周条**不画金额槽，日号在 40dp 格内垂直居中（触达高度不缩水）。
 *
 * 数据口径：每格是**当天**的净额，所以只跟随**维度**筛选（`DimFilter.isDim`）；
 * 「某一天」「只看收支」这类快速筛选不该把别的格子清零，那是下面列表的事。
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

    private val body = LinearLayout(act).apply {
        orientation = VERTICAL
        // 展开 / 收起时用高度裁切内容：收缩过程是卷帘，而不是内容溢出卡片。
        clipChildren = true
    }
    private val chevron = ImageView(act).apply {
        setImageResource(R.drawable.ic_chevron_right)
        setColorFilter(c.onSurfaceVariant)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val chevronOrb = FrameLayout(act).apply {
        addView(chevron, FrameLayout.LayoutParams(act.dp(Size.icon), act.dp(Size.icon), Gravity.CENTER))
    }
    private val panel = FrameLayout(act).apply {
        background = act.roundBg(c.surfaceContainerHigh, Shape.L)
        // 左右不留内衬，让 7 列日期格有足够宽度达到 48dp 触摸目标（上下仍留 xs）。
        setPadding(0, act.dp(Space.xs), 0, act.dp(Space.xs))
        addView(body, FrameLayout.LayoutParams(MATCH, WRAP))
    }

    private var expanded: Boolean = expanded
    private var chevronAnim: ValueAnimator? = null
    private var chevronState: SpringValue? = null
    private var bodyAnim: ValueAnimator? = null
    private var bodyFadeAnim: ValueAnimator? = null
    /** 收起动画期间盖在展开内容上的「收起态快照」；动画结束 / 被取消时移除。 */
    private var collapseOverlay: View? = null

    init {
        orientation = VERTICAL
        background = act.roundBg(c.surfaceContainerLow, Shape.XL)
        setPadding(act.dp(Space.m), act.dp(Space.m), act.dp(Space.m), act.dp(Space.m))

        addView(header(), LayoutParams(MATCH, WRAP))
        addView(panel, LayoutParams(MATCH, WRAP).apply { topMargin = act.dp(Space.s) })
        chevron.rotation = if (expanded) -90f else 90f
        updateChevronTone()
        renderBody(animate = false)
    }

    /** 表头：标题 + 本周净额（tonal 胶囊）+ 展开圆钮；整行都可点。 */
    private fun header(): View {
        val row = LinearLayout(act).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = act.dp(Size.touchMin)
            setPadding(act.dp(Space.xs), 0, act.dp(Space.xs), 0)
            background = act.rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { setExpanded(!expanded) }
        }
        row.addView(
            act.txt(L.t("home_calendar"), TypeRole.TitleMedium.size, c.onSurface, heavy = true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            LayoutParams(0, WRAP, 1f)
        )
        // 表头给的是**本周**净额：收起态显示的就是这一周，跟屏幕上的行对得上；
        // 而「本月净额」上面 Balance tile 已经有了，摆两遍只会让人怀疑哪个准。
        // 只有锚点周正好是今天那一周才显示——别的月份/别的周挂「本周」这个词就是错的。
        if (showsThisWeekNet()) {
            val wn = weekNet()
            val fg = when {
                wn < 0 -> c.error
                wn > 0 -> c.primary
                else -> c.onSurfaceVariant
            }
            val bg = when {
                wn < 0 -> withAlpha(c.error, 0.10f)
                wn > 0 -> withAlpha(c.primary, 0.10f)
                else -> c.surfaceContainerHigh
            }
            val pill = LinearLayout(act).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = act.dp(Size.pill)
                setPadding(act.dp(Space.s), 0, act.dp(Space.s), 0)
                background = act.roundBg(bg, Shape.FULL)
            }
            pill.addView(
                act.txt(L.t("this_week"), TypeRole.LabelMedium.size, c.onSurfaceVariant)
            )
            pill.addView(
                act.txt(signedMoney(wn), TypeRole.LabelMedium.size, fg, heavy = true).apply {
                    setPadding(act.dp(Space.xs), 0, 0, 0)
                }
            )
            row.addView(pill, LayoutParams(WRAP, WRAP).apply { rightMargin = act.dp(Space.s) })
        }
        row.addView(chevronOrb, LayoutParams(act.dp(Size.actionIconOrb), act.dp(Size.actionIconOrb)))
        return row
    }

    fun setExpanded(value: Boolean) {
        if (expanded == value) return
        expanded = value
        animateChevron()
        renderBody(animate = true)
        onToggleExpand(value)
    }

    /** 箭头旋转走 fast spatial；展开时圆钮 / 图标换成 secondaryContainer 的选中态。 */
    private fun animateChevron() {
        val target = if (expanded) -90f else 90f
        chevronAnim?.cancel()
        chevronAnim = null
        updateChevronTone()
        // 连续点「展开/收起」时用同一个 SpringValue：rotation 的当前位置和角速度会被带进下一次旋转。
        val state = chevronState ?: SpringValue(chevron.rotation).also { chevronState = it }
        chevronAnim = state.animateTo(
            act, M3ESpring.expressiveFastSpatial, target,
            onUpdate = { chevron.rotation = it },
            onEnd = { chevronAnim = null }
        )
    }

    private fun updateChevronTone() {
        chevronOrb.background = act.roundBg(
            if (expanded) c.secondaryContainer else c.surfaceContainerHigh,
            Shape.FULL
        )
        chevron.setColorFilter(if (expanded) c.onSecondaryContainer else c.onSurfaceVariant)
    }

    /**
     * 重建 body 并处理展开 / 收起的高度过渡。
     * - 展开：先量完整月历高度，再从当前高度长开；内容被 body 裁切，同时淡入 + 8dp 下滑。
     * - 收起：把收起态（星期表头 + 锚点周）做成 overlay 淡入盖住顶部，同时把展开 body 的高度
     *   卷到 overlay 的高度；结束时同帧替换 body 内容，避免「先看到第一周再闪到锚点周」。
     */
    private fun renderBody(animate: Boolean) {
        bodyAnim?.cancel()
        bodyAnim = null
        bodyFadeAnim?.cancel()
        bodyFadeAnim = null
        collapseOverlay?.let { if (it.parent === panel) panel.removeView(it) }
        collapseOverlay = null
        val w = body.width
        val fromHeight = body.height
        if (!animate || !Motion.enabled(act) || fromHeight <= 0 || w <= 0) {
            buildBody(expanded)
            resetBodyHeight()
            return
        }
        if (expanded) {
            buildBody(true)
            body.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            val target = body.measuredHeight
            if (target <= 0) {
                resetBodyHeight()
                return
            }
            val slide = act.dpf(Space.s)
            body.alpha = 0f
            body.translationY = -slide
            setBodyHeight(fromHeight)
            val heightState = SpringValue(fromHeight.toFloat())
            val alphaState = SpringValue(0f)
            bodyAnim = heightState.animateTo(
                act, M3ESpring.expressiveDefaultSpatial, target.toFloat(),
                onUpdate = { h ->
                    val p = ((h - fromHeight) / (target - fromHeight).toFloat()).coerceIn(0f, 1f)
                    setBodyHeight(fromHeight + ((target - fromHeight) * p).toInt())
                    body.translationY = -slide * (1f - p)
                },
                onEnd = {
                    body.alpha = 1f
                    body.translationY = 0f
                    resetBodyHeight()
                    bodyAnim = null
                }
            )
            bodyFadeAnim = alphaState.animateTo(
                act, M3ESpring.expressiveFastEffects, 1f,
                onUpdate = { body.alpha = it }
            )
        } else {
            // 先量一枚与最终收起态完全一致的 overlay（星期表头 + 锚点周）。
            // overlay 外层是**不透明**的 surfaceContainerHigh 色板，只有里面的内容做 effects 淡入；
            // 不能整个 overlay 做 alpha 淡入——那会让下面「1–5 / 6–12」的日期和金额透上来（重影）。
            val overlayInner = collapsedContent()
            overlayInner.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            val target = overlayInner.measuredHeight
            if (target <= 0) {
                buildBody(false)
                resetBodyHeight()
                return
            }
            val slide = act.dpf(Space.xs).toFloat()
            overlayInner.alpha = 0f
            overlayInner.translationY = slide
            val plate = FrameLayout(act).apply {
                setBackgroundColor(c.surfaceContainerHigh)
                // 动画期间盖住展开的行：吞掉日期点击，避免收起到一半误选到即将消失的日期。
                isClickable = true
                setOnClickListener { }
                addView(overlayInner, FrameLayout.LayoutParams(MATCH, WRAP))
            }
            panel.addView(plate, FrameLayout.LayoutParams(MATCH, WRAP))
            collapseOverlay = plate
            body.alpha = 1f
            body.translationY = 0f
            setBodyHeight(fromHeight)
            val heightState = SpringValue(fromHeight.toFloat())
            val alphaState = SpringValue(0f)
            bodyAnim = heightState.animateTo(
                act, M3ESpring.expressiveDefaultSpatial, target.toFloat(),
                onUpdate = { h ->
                    val p = ((h - fromHeight) / (target - fromHeight).toFloat()).coerceIn(0f, 1f)
                    setBodyHeight(fromHeight + ((target - fromHeight) * p).toInt())
                    overlayInner.translationY = slide * (1f - p)
                },
                onEnd = {
                    buildBody(false)
                    resetBodyHeight()
                    collapseOverlay?.let { if (it.parent === panel) panel.removeView(it) }
                    collapseOverlay = null
                    bodyAnim = null
                }
            )
            bodyFadeAnim = alphaState.animateTo(
                act, M3ESpring.expressiveDefaultEffects, 1f,
                onUpdate = { overlayInner.alpha = it }
            )
        }
    }

    private fun buildBody(expanded: Boolean) {
        body.removeAllViews()
        if (expanded) {
            body.addView(weekHeader(), LayoutParams(MATCH, WRAP))
            for (i in 0 until weeks) body.addView(rowAt(i), LayoutParams(MATCH, WRAP))
        } else {
            // 收起也保留星期表头：单独一排 13…19 看着像失去上下文的数字。
            body.addView(collapsedContent(), LayoutParams(MATCH, WRAP))
        }
    }

    /** 收起态内容：星期表头 + 锚点周（今天 / 选中日所在那一周）。 */
    private fun collapsedContent(): LinearLayout {
        val week = collapsedRow()
        val hasAmounts = collapsedHasAmounts(week)
        // 两种形态总高都是 84dp：
        // - 有金额：内容上下各 4dp + 表头 28dp + 日号/金额槽 40dp = 76dp（+ panel 8dp）。
        //   上边界→表头 8dp，金额槽下沿→下边界 8dp。
        // - 无金额：内容上 8dp、下 0dp + 表头 28dp + 40dp 格内居中的日号 = 76dp。
        //   上边界→表头 12dp，表头→日号 12dp，日号→下边界 12dp。
        // 不要靠只减底部 padding 掩盖：留着空金额槽、只把 panel 底收紧，日期仍会显得靠上。
        val topPad = act.dp(if (hasAmounts) Space.xs else Space.s)
        val bottomPad = act.dp(if (hasAmounts) Space.xs else 0f)
        return LinearLayout(act).apply {
            orientation = VERTICAL
            // 不要在这里铺方形底色：panel 自己有 16dp 圆角背景；收起动画期间盖住旧内容的是
            // renderBody 里的不透明 plate。铺在这里会在 panel 左右内衬为 0 后盖掉圆角。
            setPadding(0, topPad, 0, bottomPad)
            addView(weekHeader(), LayoutParams(MATCH, WRAP))
            addView(
                rowAt(week, showAmounts = hasAmounts, bottomPad = false),
                LayoutParams(MATCH, WRAP)
            )
        }
    }

    /** 锚点周里有没有任何一天会显示净额；没有就不占 16dp 金额槽，走紧凑周条。 */
    private fun collapsedHasAmounts(week: Int): Boolean {
        val first = week * 7 - lead + 1
        for (i in 0 until 7) {
            val d = first + i
            if (d in 1..days) {
                val v = net[d]
                if (v != null && v != 0L) return true
            }
        }
        return false
    }

    private fun setBodyHeight(h: Int) {
        val lp = body.layoutParams ?: return
        if (lp.height == h) return
        lp.height = h
        body.layoutParams = lp
        body.requestLayout()
    }

    private fun resetBodyHeight() {
        body.alpha = 1f
        body.translationY = 0f
        val lp = body.layoutParams ?: return
        if (lp.height != WRAP) {
            lp.height = WRAP
            body.layoutParams = lp
        }
        body.requestLayout()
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

    private fun rowAt(
        week: Int,
        showAmounts: Boolean = true,
        bottomPad: Boolean = true
    ): View {
        val row = LinearLayout(act).apply {
            orientation = HORIZONTAL
            if (bottomPad) setPadding(0, 0, 0, act.dp(Space.xs))
        }
        var day = week * 7 - lead + 1
        for (col in 0 until 7) {
            val cellDay = if (day in 1..days) day else 0
            row.addView(
                dayCell(
                    cellDay,
                    if (cellDay > 0) net[cellDay] else null,
                    cellDay > 0 && isThisMonth && cellDay == today.dayOfMonth,
                    cellDay > 0 && cellDay == selectedDay,
                    showAmounts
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
        showAmount: Boolean = true,
        onClick: () -> Unit
    ): View {
        val cell = LinearLayout(act).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
        }
        // 空白格（月初/月末补位）不参与点击，也不给 ripple
        if (day == 0) return cell
        // 选中态：secondaryContainer + FULL 胶囊（形状也是状态的一部分）；未选是 12dp 圆角 ripple。
        cell.background = if (selected) {
            act.rippleBg(
                c.secondaryContainer,
                Shape.FULL,
                withAlpha(c.onSecondaryContainer, StateLayer.PRESSED)
            )
        } else {
            act.rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
        }
        cell.isClickable = true
        cell.setOnClickListener { onClick() }
        cell.isSelected = selected
        cell.a11yState(L.t(if (selected) "a11y_selected" else "a11y_not_selected"))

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

        if (showAmount) {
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
        }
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
