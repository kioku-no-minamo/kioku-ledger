package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.animation.ValueAnimator
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import java.time.LocalDate
import kotlin.math.abs

/**
 * 首页（3.49 起是真正的页面类；3.57 按 M3E 重排层级与动效）。
 *
 * 月份 / 筛选 / 选中 / 悬停这些状态仍由 MainActivity 持有（键盘、右栏、切页都要用）；
 * 方法体用 act.run 借用宿主成员，与搬之前的扩展函数一致。
 * 共用的小 helper（monthSwitcher / iconButton / emptyCard / autoAmountTxt）留在 HomeHelpers.kt。
 *
 * M3E 层级：primaryContainer + 48/48/16/48 的 hero 是首屏唯一最强卡片；收入 / 结余是混入
 * surfaceContainerHigh 的轻 tonal 支撑块；其余（预算 / 日历 / 最近记录）走 surfaceContainerLow 的
 * 28dp 分组卡，最近记录内部再按日期分组、16dp 圆角逐行 + 2dp 间隙。
 */
internal class HomePage(private val act: MainActivity) {

    /** 宽屏选中行尾部的勾选标记（非颜色线索）；刷新选中态时由 [refreshRowPaint] 切换。 */
    private val rowChecks = HashMap<Long, View>()
    private var lastCheckSelection = -1L
    private var checkAnim: ValueAnimator? = null
    private var paneAnim: ValueAnimator? = null

    /** 有筛选才出现的 chip 行：入口已经在月份条上，这里只负责「看得见、点得掉」。 */
    fun filterChipsRow(): View {
        act.run {
        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        for (f in dimFilters) {
            val chip = with(Components) {
                m3InputChip(
                    label = f.label,
                    selected = true,
                    // 所有条件 chip 点主体都进搜索页继续编辑（v3.89：日 / 方向快速筛选也是
                    // 搜索页里的 Date / Type 条件；进页时 day 会换算成绝对日期 range）。
                    // 只想移除时点 chip 右侧的 ×。
                    onBody = { openSearchPage() },
                    onClose = {
                        dimFilters = dimFilters.filterNot { it == f }
                        showPage(0)
                    },
                    c = c
                )
            }
            chips.addView(chip, LinearLayout.LayoutParams(WRAP, WRAP).apply {
                rightMargin = dp(Space.s)
            })
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
        }
        }
    }


    // ---------------------------------------------------------------- home

    fun homePage(): View {
        act.run {
        // 从编辑页返回（container transform 关闭 / 保存后的 showPage(0)）：恢复打开前的滚动位置。
        // 普通重建（切 tab、换月份、筛选）没有 pending 值 → 照旧从顶部开始。
        val restoreRaw = homeScrollRestoreY
        homeScrollRestoreY = -1
        val fromEditorReturn = restoreRaw >= 0
        val restoreScroll = restoreRaw.coerceAtLeast(0)
        homeScrollY = restoreScroll
        refundMarks = store.refundMap()
        discountMarks = store.discountMap()
        rowViews.clear()
        hoveredRows.clear()
        rowOrder.clear()
        rowRecords.clear()
        rowChecks.clear()
        checkAnim?.cancel()
        checkAnim = null
        paneAnim?.cancel()
        paneAnim = null
        val (sv, col) = pageScroll()
        // 下滑收起右下角的「+」，上滑或回到顶部再出现，避免挡住列表
        var lastScroll = restoreScroll
        sv.setOnScrollChangeListener { _, _, y, _, _ ->
            val dy = y - lastScroll
            // container 收拢期间 FAB 由 transition 控制（隐藏 / 晚淡入）；这里别抢。
            if (!transforming) {
                if (dy > dp(Space.m) && y > dp(Size.topBarCollapsed)) {
                    setFabScrolled(true)
                } else if (dy < -dp(Space.m) || y <= dp(Space.s)) {
                    setFabScrolled(false)
                }
            }
            lastScroll = y
            homeScrollY = y
            // 这里替换了 pageScroll 里挂的监听器，大标题收起要照旧执行
            if (page == buildingPage) applyAppBarHeight(y)
        }
        // 宽屏：左栏 = 月份条 + 最近记录；右栏 = 本月概况（hero / tiles / 预算 / 日历）。
        // 窄屏两栏都指向同一个 col，顺序与以前完全一致。
        val wide = isExpandedWindow()
        splitMode = wide
        val listCol = if (wide) LinearLayout(this).apply { orientation = LinearLayout.VERTICAL } else col
        val overview = if (wide) LinearLayout(this).apply { orientation = LinearLayout.VERTICAL } else col

        // M3E tonal 月份条（Home 右侧带 56dp 筛选圆钮）；chip 行只在真的有筛选时才出现。
        listCol.addView(monthSwitcher(showFilter = true), lpw(top = Space.s))
        if (dimFilters.isNotEmpty()) listCol.addView(filterChipsRow(), lpw(top = Space.s))

        val exp = store.expenseOf(month, dimWithDay)
        val inc = store.incomeOf(month, dimWithDay)

        // 预算：按科目设了就用「已设科目的额度合计 / 这些科目的已花」，没设过才回落到旧的单一总额。
        // 口径与桌面小组件共用 budgetMeter，免得两处各算一套后悄悄漂移。
        val budgets = store.budgetsOf(month)
        val budgetSpend = store.subjectSpendOf(month, dimWithDay, includeNotInBudget = false)
        val budgetExpenseMinor = store.budgetExpenseOf(month, dimWithDay)
        val meter = budgetMeter(
            Math.round(exp * 100.0), budgets, budgetSpend, Math.round(store.budget * 100.0), budgetExpenseMinor
        )
        val budgetTotalMinor = meter.limitMinor
        val budgetUsedMinor = meter.usedMinor

        // ---- Hero：本月支出独占 primaryContainer + 非对称 48/48/16/48 大圆角（对仗 Reports hero）----
        // DisplayMedium 自动缩字金额；预算入口收成 tertiaryContainer 的 56dp 圆钮，既有颜色对比也有 48dp+ 目标。
        // 整块可点 =「只看支出」；选中时 2dp onPrimaryContainer 描边 + 勾，不能只靠数字表达「正在筛」。
        val heroSelected = chosenKind == FlowKind.EXPENSE
        // 紧凑栈：标签 + 金额紧挨在左列（16 → 标签 → 8 → 金额 → 24），56dp 圆钮浮在右上角、
        // 不再撑起整行高度；标签 / 金额右侧留出圆钮 + 12dp，避免大金额撞到圆钮。
        val card = FrameLayout(this).apply {
            background = heroBackground(heroSelected)
            clipToOutline = true
            setPadding(dp(Space.xl), dp(Space.l), dp(Space.xl), dp(Space.xl))
            isClickable = true
            isSelected = heroSelected
            a11yState(L.t(if (heroSelected) "a11y_selected" else "a11y_not_selected"))
            setOnClickListener { toggleKind(FlowKind.EXPENSE) }
            with(Components) { pressScale(0.985f) }
        }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val heroTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (heroSelected) {
            heroTop.addView(
                ImageView(this).apply {
                    setImageResource(R.drawable.ic_check)
                    setColorFilter(c.onPrimaryContainer)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                LinearLayout.LayoutParams(dp(Size.chipIcon), dp(Size.chipIcon)).apply {
                    rightMargin = dp(Space.xs)
                }
            )
        }
        heroTop.addView(
            txt(expenseLabel(), TypeRole.TitleMedium.size, c.onPrimaryContainer, heavy = true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        body.addView(
            heroTop,
            LinearLayout.LayoutParams(MATCH, WRAP).apply { rightMargin = dp(Size.heroOrb + Space.m) }
        )
        body.addView(
            autoAmountTxt(money(exp), TypeRole.DisplayMedium, 28f, c.onPrimaryContainer),
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = dp(Space.s)
                rightMargin = dp(Size.heroOrb + Space.m)
            }
        )
        // 已经设了预算才画进度条；没设的话整张卡就是「一个大数字 + 一个预算按钮」
        if (budgetTotalMinor > 0) {
            body.addView(budgetBlock(budgetUsedMinor / 100.0, budgetTotalMinor / 100.0), MATCH, WRAP)
        }
        card.addView(body, FrameLayout.LayoutParams(MATCH, WRAP))
        card.addView(
            iconButton(R.drawable.ui_budget, tint = c.onTertiaryContainer) { dialogs.askBudget() }.apply {
                background = rippleBg(
                    c.tertiaryContainer, Shape.FULL, withAlpha(c.onTertiaryContainer, StateLayer.PRESSED)
                )
                val p = dp((Size.heroOrb - Size.icon) / 2f)
                setPadding(p, p, p, p)
                contentDescription = L.t(if (budgetTotalMinor > 0) "set_budget" else "budget_hint")
            },
            FrameLayout.LayoutParams(dp(Size.heroOrb), dp(Size.heroOrb), Gravity.TOP or Gravity.END)
        )
        overview.addView(card, lpw(top = Space.cardGap))

        // 收入 / 结余：supporting tonal tile（28dp 圆角）。容器色向 surfaceContainerHigh 收 55%，
        // 让它们明显轻于 hero，同时保留 secondary / tertiary 两族色相。
        val tiles = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tiles.addView(
            statTile(
                incomeLabel(), money(inc), c.secondaryContainer, c.onSecondaryContainer,
                selected = chosenKind == FlowKind.INCOME,
                filterToggle = true,
                onClick = { toggleKind(FlowKind.INCOME) }
            ),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { rightMargin = dp(Space.s) }
        )
        // 结余是「往下看」的入口，不是筛选：点它去报表页（净资产 / 账户余额），所以带箭头
        tiles.addView(
            statTile(
                balanceLabel(), money(inc - exp), c.tertiaryContainer, c.onTertiaryContainer,
                onClick = { panes.openReports() },
                chevron = true
            ),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        overview.addView(tiles, lpw(top = Space.cardGap))

        budgetCard(budgets, budgetSpend)?.let { overview.addView(it, lpw(top = Space.cardGap)) }

        // 日历：默认收起成一行（今天/选中日那一周），点表头展开成整月。
        // 数字只跟维度筛选走（它自己就是按天分的）；点某天 = 把「某一天」加进筛选，再点一次取消。
        overview.addView(
            HomeCalendarCard(
                this, c, store, month, dimOnly, chosenDay,
                expanded = calendarExpanded,
                onToggleExpand = { calendarExpanded = it },
                onPickDay = { toggleDay(it) }
            ),
            lpw(top = Space.cardGap)
        )

        val recs = store.monthRecords(month, dimFilters)
        val entrance = ArrayList<View>()
        val sorted = recs.sortedWith(
            compareByDescending<Record> { it.date }.thenByDescending { it.id }
        )

        // M3E 区块标题：primary 竖条 + TitleLarge 强调。计数口径放在标题下一行左侧：
        // 右下角 FAB 在标准 / 大字体或窄屏时会压到标题右侧，这里不再和 FAB 抢位置。
        val head = with(Components) { m3SectionHeader(L.t("recent"), "", c) }
        listCol.addView(
            head,
            lpw(top = if (wide) Space.s else Space.sectionGap)
        )
        listCol.addView(
            txt("${sorted.size} · ${L.t("scope_home_month")}", TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                setPadding(dp(Size.sectionMarkW + Space.m), 0, 0, 0)
            },
            lpw(top = Space.xxs, bottom = Space.xs)
        )

        if (sorted.isEmpty()) {
            // 「还没有记录」和「筛选后没剩下」是两件事，别用同一句话搪塞
            val msg = if (dimFilters.isEmpty()) L.t("no_records") else L.t("no_match")
            listCol.addView(emptyCard(msg), lpw(top = Space.m))
        } else {
            var firstGroup = true
            for (group in sorted.groupBy { it.date }) {
                // 日期子标题：24dp 与上一组拉开，8dp 贴住自己的行；第一组只留 12dp（接区块标题）。
                listCol.addView(
                    dayHeader(group.key, group.value),
                    lpw(top = if (firstGroup) Space.m else Space.xl, bottom = Space.s)
                )
                firstGroup = false
                group.value.forEachIndexed { i, r ->
                    val row = recordRow(r)
                    // 行与行之间留 2dp：16dp 圆角逐行 + 2dp 间隙，不再是一整片平铺白行。
                    listCol.addView(row, lpw(top = if (i > 0) Space.xxs else 0f))
                    entrance.add(row)
                    rowOrder.add(r.id)
                    rowRecords[r.id] = r
                }
            }
        }
        if (wide) {
            // 右栏：默认「本月概况」，选中一条后换成详情。宽度 380–560dp（内容的 42%）。
            val paneW = minOf(dp(Size.paneMax), maxOf(dp(Size.paneMin), (contentWidthPx() * 0.42f).toInt()))
            val host = FrameLayout(this)
            host.addView(overview, FrameLayout.LayoutParams(MATCH, WRAP))
            overviewPane = overview
            paneHost = host
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(listCol, LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(host, LinearLayout.LayoutParams(paneW, WRAP).apply {
                leftMargin = dp(Space.l)
            })
            col.addView(row)
            // 从编辑页回来时保留选中；重新取一次投影，避免详情里还是旧金额
            val rec = selectedRecord?.let { old -> store.live().firstOrNull { it.id == old.id } }
            if (rec != null) {
                selectedEntryId = rec.id
                selectedRecord = rec
                showDetailPane(rec)
            } else {
                selectedEntryId = -1L
                selectedRecord = null
            }
        } else {
            paneHost = null
            overviewPane = null
            selectedEntryId = -1L
            selectedRecord = null
        }
        // 选中态（含重建后恢复的选中）统一刷一遍：背景 / 悬停 / 勾选。先记下当前态，首帧不做勾选弹入。
        this@HomePage.lastCheckSelection = selectedEntryId
        refreshRowPaint()

        // 恢复滚动：等 ScrollView 完成第一次 layout 后再 scrollTo（否则内容高度还是 0，会被 clamp 掉）。
        // 直接在这里 applyAppBarHeight，因为 container 收拢期间 page 还是 3，scroll 监听里不会代劳。
        if (restoreScroll > 0) {
            sv.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
                override fun onLayoutChange(
                    v: View, left: Int, top: Int, right: Int, bottom: Int,
                    oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int
                ) {
                    if (sv.height == 0) return
                    sv.removeOnLayoutChangeListener(this)
                    lastScroll = restoreScroll
                    sv.scrollTo(0, restoreScroll)
                    val actualY = sv.scrollY
                    lastScroll = actualY
                    homeScrollY = actualY
                    applyAppBarHeight(actualY)
                    // 保存后的 showPage(0) 不经过 container 收尾：直接按恢复后的位置把 FAB 收好。
                    if (!transforming && actualY > dp(Size.topBarCollapsed)) hideFabImmediately()
                }
            })
        }

        // 从编辑页 container transform 收回来时，Home 是在动画底下新建的：
        // 这里的行 stagger 会与收拢动画叠在一起、结束后又「重新入场」一次。
        // 保存后的 showPage(0) 也会恢复滚动（fromEditorReturn），同样不该再播一遍入场。
        if (Motion.enabled(this) && !transforming && !fromEditorReturn) {
            val rise = dpf(Space.m)
            entrance.forEachIndexed { i, row ->
                row.alpha = 0f
                row.translationY = rise
                // 进入列表：位移走 fast spatial（可轻微 overshoot），透明度走 fast effects。
                MotionSpec.runSprings(
                    this,
                    spatial = M3ESpring.expressiveFastSpatial,
                    effects = M3ESpring.expressiveFastEffects,
                    startDelayMs = (i * 22L).coerceAtMost(240L)
                ) { sp, ef ->
                    row.alpha = ef
                    row.translationY = rise * (1f - sp)
                }
            }
        }
        return sv
        }
    }

    // ---- 宽屏首页：列表 + 详情 ----

    /**
     * Hero 背景：primaryContainer + 非对称 48/48/16/48 圆角；选中时 2dp onPrimaryContainer 描边。
     * 用 GradientDrawable（不用 RippleDrawable）保证 clipToOutline 拿到圆角轮廓；按压反馈走 pressScale。
     */
    private fun heroBackground(selected: Boolean): Drawable {
        val radii = floatArrayOf(Shape.XXL, Shape.XXL, Shape.L, Shape.XXL)
        val fill = act.roundBgCorners(
            act.c.primaryContainer, radii,
            if (selected) act.c.onPrimaryContainer else null
        )
        if (selected) fill.setStroke(act.dp(Size.hairline * 2), act.c.onPrimaryContainer)
        return fill
    }

    /** 选中一条：右栏换成详情、行高亮；再点同一条取消。编辑面板开着时不响应。 */
    fun selectEntry(r: Record) {
        act.run {
        if (!splitMode || editingInPane) return
        // 右栏开着报表面板时点了一条记录：先收面板回到首页，再选中这一条
        if (secondaryPane != null) panes.closeSecondaryPane(rebuild = false)
        if (selectedEntryId == r.id) {
            clearSelection()
            return
        }
        selectedEntryId = r.id
        selectedRecord = r
        refreshRowPaint()
        showDetailPane(r)
        // 让方向键从这里继续走（焦点 = 选中）
        rowViews[r.id]?.requestFocus()
        }
    }

    /** 回到「本月概况」，并清掉选中态。 */
    fun clearSelection() {
        act.run {
        selectedEntryId = -1L
        selectedRecord = null
        refreshRowPaint()
        val host = paneHost ?: return
        val overview = overviewPane ?: return
        host.removeAllViews()
        host.addView(overview, FrameLayout.LayoutParams(MATCH, WRAP))
        animatePaneIn(overview)
        }
    }

    fun showDetailPane(r: Record) {
        act.run {
        val host = paneHost ?: return
        host.removeAllViews()
        val detail = HomeDetail.build(
            this, c, store, r,
            onEdit = { panes.openEditor(r, null) },
            onDelete = { dialogs.confirmDelete(r) },
            onClose = { clearSelection() }
        )
        host.addView(detail, FrameLayout.LayoutParams(MATCH, WRAP))
        animatePaneIn(detail)
        }
    }

    /** 右栏内容切换：轻微上移 + 淡入（spatial 快弹簧 / effects 快弹簧，alpha 不过冲）。 */
    private fun animatePaneIn(v: View) {
        paneAnim?.cancel()
        paneAnim = null
        if (!Motion.enabled(act)) {
            v.alpha = 1f
            v.translationY = 0f
            return
        }
        val rise = act.dpf(Space.s)
        v.alpha = 0f
        v.translationY = rise
        paneAnim = MotionSpec.runSprings(
            act,
            spatial = M3ESpring.expressiveFastSpatial,
            effects = M3ESpring.expressiveFastEffects,
            onEnd = {
                v.alpha = 1f
                v.translationY = 0f
                paneAnim = null
            }
        ) { sp, ef ->
            v.alpha = ef
            v.translationY = rise * (1f - sp)
        }
    }

    /**
     * 选中态：secondaryContainer + 16dp 圆角底 + 行尾勾选（非颜色线索）；未选中的行是
     * surfaceContainer 的 16dp 行，保留 ripple 状态层。悬停前景与勾选都在这里统一刷新。
     */
    fun refreshRowPaint() {
        act.run {
        val sel = selectedEntryId
        if (sel != this@HomePage.lastCheckSelection) {
            checkAnim?.cancel()
            checkAnim = null
        }
        for ((id, v) in rowViews) {
            val selected = id == sel
            v.background = if (selected) {
                rippleBg(
                    c.secondaryContainer, Shape.L,
                    withAlpha(c.onSecondaryContainer, StateLayer.PRESSED)
                )
            } else {
                rippleBg(c.surfaceContainer, Shape.L, withAlpha(c.onSurface, StateLayer.PRESSED))
            }
            v.foreground = if (id in hoveredRows && !selected) {
                roundBg(withAlpha(c.onSurface, 0.06f), Shape.L)
            } else {
                null
            }
            val check = rowChecks[id] ?: continue
            check.visibility = if (selected) View.VISIBLE else View.INVISIBLE
            if (selected && this@HomePage.lastCheckSelection != id) {
                animateRowCheck(check)
            }
        }
        this@HomePage.lastCheckSelection = sel
        }
    }

    /** 勾选标记弹入：缩放走 fast spatial（可轻微回弹），alpha 走 fast effects。 */
    private fun animateRowCheck(check: View) {
        checkAnim?.cancel()
        checkAnim = null
        if (!Motion.enabled(act)) {
            check.scaleX = 1f
            check.scaleY = 1f
            check.alpha = 1f
            return
        }
        check.scaleX = 0.6f
        check.scaleY = 0.6f
        check.alpha = 0f
        checkAnim = MotionSpec.runSprings(
            act,
            spatial = M3ESpring.expressiveFastSpatial,
            effects = M3ESpring.expressiveFastEffects,
            onEnd = { checkAnim = null }
        ) { sp, ef ->
            val s = 0.6f + 0.4f * sp
            check.scaleX = s
            check.scaleY = s
            check.alpha = ef
        }
    }

    /** 鼠标悬停（WSA / 桌面）：只叠一层 6% 的 foreground，不抢选中态与按压反馈。 */
    fun setRowHover(id: Long, hovered: Boolean) {
        act.run {
        if (hovered) hoveredRows.add(id) else hoveredRows.remove(id)
        val v = rowViews[id] ?: return
        v.foreground = if (hovered && id != selectedEntryId) {
            roundBg(withAlpha(c.onSurface, 0.06f), Shape.L)
        } else {
            null
        }
        }
    }

    /**
     * 收入 / 结余的支撑 tonal tile：28dp 圆角；容器色向 surfaceContainerHigh 混 55%（比 hero 轻一档），
     * 金额用 TitleLarge 自动缩字。
     * - [selected]：income 的「只看收入」筛选开启时，90% 容器 + 2dp 描边（非颜色线索靠上方 chip 行 + 勾）；
     * - [onClick] 非空才可点，交给 ripple + pressScale 的 M3E 弹簧反馈；
     * - [chevron] 给「点进去还有下一页」的入口（结余 → 报表页）。
     */
    fun statTile(
        label: String,
        value: String,
        container: Int,
        on: Int,
        selected: Boolean = false,
        onClick: (() -> Unit)? = null,
        chevron: Boolean = false,
        filterToggle: Boolean = false
    ): LinearLayout {
        act.run {
        val fill = mix(c.surfaceContainerHigh, container, 0.55f)
        val v = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = when {
                selected -> roundBg(mix(c.surfaceContainerHigh, container, 0.80f), Shape.XL).apply {
                    setStroke(dp(Size.hairline * 2), on)
                }
                onClick != null -> rippleBg(fill, Shape.XL, withAlpha(on, StateLayer.PRESSED))
                else -> roundBg(fill, Shape.XL)
            }
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
            if (onClick != null) {
                isClickable = true
                setOnClickListener { onClick() }
                with(Components) { pressScale(0.97f) }
            }
            if (filterToggle) {
                isSelected = selected
                a11yState(L.t(if (selected) "a11y_selected" else "a11y_not_selected"))
            }
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            // 固定与 chevron 同高：否则带箭头的 Balance 卡 head 会被 18dp 图标撑高 10px，
            // Income / Balance 两卡高度不等、金额基线也跟着错开（3.86）。
            minimumHeight = dp(Size.iconSmall)
        }
        head.addView(
            txt(label, TypeRole.LabelLarge.size, withAlpha(on, 0.92f), heavy = true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        if (chevron) {
            head.addView(
                ImageView(this).apply {
                    setImageResource(R.drawable.ic_chevron_right)
                    setColorFilter(withAlpha(on, 0.92f))
                },
                LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall)).apply {
                    leftMargin = dp(Space.xs)
                }
            )
        }
        v.addView(head, LinearLayout.LayoutParams(MATCH, WRAP))
        v.addView(
            autoAmountTxt(value, TypeRole.TitleLarge, 16f, on),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) }
        )
        return v
        }
    }

    /** 选了某一天时，三个数字的抬头换成「那一天」，免得「本月支出」下面躺着一个日数字。 */
    fun daySuffix(): String? = act.run {
        chosenDay?.let { d -> L.dateShort(month.atDay(d)) }
    }

    fun expenseLabel(): String = act.run {
        daySuffix()?.let { String.format(L.t("expense_on"), it) } ?: L.t("expense_month")
    }

    fun incomeLabel(): String = act.run {
        daySuffix()?.let { String.format(L.t("income_on"), it) } ?: L.t("income")
    }

    fun balanceLabel(): String = act.run {
        daySuffix()?.let { String.format(L.t("balance_on"), it) } ?: L.t("balance")
    }

    /**
     * 日历点某天：同一天再点一次取消，换一天就是替换。
     * 日号只在当前月有意义，所以换月时会清掉（见 [monthSwitcher]）。
     */
    fun toggleDay(dayOfMonth: Int) {
        act.run {
        val already = chosenDay == dayOfMonth
        // 选某一天 = 替换掉旧的日期 range / day；两者都表达「日期范围」。
        dimFilters = dimFilters.filterNot { it.day != null || it.fromDate != null || it.toDate != null } +
            if (already) {
                emptyList()
            } else {
                listOf(
                    DimFilter(
                        isProject = false,
                        id = dayOfMonth.toLong(),
                        label = L.dateShort(month.atDay(dayOfMonth)),
                        day = dayOfMonth
                    )
                )
            }
        showPage(0)
        }
    }

    /** 点顶部「支出 / 收入」：切换方向筛选（两者互斥），再点一次取消。 */
    fun toggleKind(kind: FlowKind) {
        act.run {
        val already = chosenKind == kind
        // 点收支 tile = 替换掉旧的 Type 条件（kind 或 transfer / opening）。
        dimFilters = dimFilters.filterNot { it.kind != null || it.entryKind != null } +
            if (already) {
                emptyList()
            } else {
                listOf(
                    DimFilter(
                        isProject = false,
                        id = if (kind == FlowKind.EXPENSE) 1L else 2L,
                        label = L.t(if (kind == FlowKind.EXPENSE) "only_expense" else "only_income"),
                        kind = kind
                    )
                )
            }
        showPage(0)
        }
    }

    /** Hero 里的预算进度：预算总额 / 剩余或超支 + 8dp 进度条；整块可点进预算对话框。 */
    fun budgetBlock(exp: Double, total: Double): View {
        act.run {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(Space.l), 0, 0)
            isClickable = true
            setOnClickListener { dialogs.askBudget() }
        }
        val over = exp > total
        val left = total - exp

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(
            txt(
                "${L.t("budget")} ${money(total)}",
                TypeRole.LabelMedium.size,
                withAlpha(c.onPrimaryContainer, 0.82f),
                heavy = true
            ),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        top.addView(
            txt(
                "${if (over) L.t("budget_over") else L.t("budget_left")} ${money(abs(left))}",
                TypeRole.LabelMedium.size,
                if (over) c.error else c.onPrimaryContainer,
                heavy = true
            )
        )
        wrap.addView(top)

        val bar = BarView(this).apply {
            trackColor = withAlpha(c.onPrimaryContainer, 0.22f)
            fillColor = if (over) c.error else c.onPrimaryContainer
            ratio = if (total > 0) (exp / total).toFloat() else 0f
        }
        wrap.addView(bar, LinearLayout.LayoutParams(MATCH, dp(Space.s)).apply { topMargin = dp(Space.s) })
        return wrap
        }
    }

    /**
     * 按科目的预算进度：只有设了科目预算才出现。
     * 28dp surfaceContainerLow 外卡 + 16dp surfaceContainerHigh 内嵌面板；
     * 每行 = 科目名 + 已花/额度 + 细进度条（超支整行金额转 error 色）。
     */
    fun budgetCard(budgets: Map<Long, Long>, spend: Map<Long, Long>): View? {
        act.run {
        if (budgets.isEmpty()) return null
        val accs = store.accountMap()
        val allAccounts = store.accounts()
        val order = CategoryOrder.ranks(allAccounts)

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainerLow, Shape.XL)
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
        }
        box.addView(txt(L.t("budget"), TypeRole.TitleMedium.size, c.onSurface, heavy = true))

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainerHigh, Shape.L)
            setPadding(dp(Space.m), dp(Space.xs), dp(Space.m), dp(Space.xs))
        }
        for ((accId, limit) in budgets.entries.sortedBy { order[it.key] ?: Int.MAX_VALUE }) {
            val a = accs[accId] ?: continue
            val used = spend[accId] ?: 0L
            val over = used > limit
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(Space.m), 0, dp(Space.m))
            }
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            line.addView(
                txt(categoryPathLabel(a, allAccounts), TypeRole.BodyMedium.size, c.onSurface),
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            line.addView(
                txt(
                    money(used / 100.0) + " / " + money(limit / 100.0),
                    TypeRole.LabelMedium.size,
                    if (over) c.error else c.onSurfaceVariant,
                    heavy = true
                )
            )
            row.addView(line)
            row.addView(
                BarView(this).apply {
                    trackColor = withAlpha(c.outlineVariant, 0.5f)
                    fillColor = if (over) c.error else c.primary
                    ratio = if (limit > 0) (used.toFloat() / limit) else 0f
                },
                LinearLayout.LayoutParams(MATCH, dp(Space.s)).apply { topMargin = dp(Space.s) }
            )
            panel.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        box.addView(panel, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) })
        return box
        }
    }

    fun dayHeader(dateKey: String, list: List<Record>): View {
        act.run {
        // 大字体时日期子标题行正好落在 FAB 高度：给右侧留出 FAB 安全区，当天净额不被压住。
        val fabGuard = if (resources.configuration.fontScale > 1.2f) dp(Size.fab + Space.l) else 0
        val v = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            if (fabGuard > 0) setPadding(0, 0, fabGuard, 0)
        }
        val d = try {
            LocalDate.parse(dateKey)
        } catch (e: Exception) {
            LocalDate.now()
        }
        val dayExp = list.filter { !it.income }.sumOf { it.amount }
        val dayInc = list.filter { it.income }.sumOf { it.amount }
        val txtRight = if (dayExp > 0) "-" + money(dayExp) else if (dayInc > 0) "+" + money(dayInc) else ""
        // 日期子标题：TitleSmall emphasized；当天净额弱一档（BodyMedium medium）。
        v.addView(
            txt(L.dayLabel(d), TypeRole.TitleSmall.size, c.onSurfaceVariant, heavy = true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        v.addView(
            txt(txtRight, TypeRole.BodyMedium.size, c.onSurfaceVariant, medium = true).apply {
                maxLines = 1
            }
        )
        return v
        }
    }

    /**
     * 记录行：surfaceContainer 的 16dp 圆角行，高 ≥72dp；行间 2dp 间隙由调用方加。
     * 选中（宽屏）→ secondaryContainer + 尾部勾选（非颜色线索，refreshRowPaint 切换）。
     * 分类徽章仍是 40dp 圆 + filled Rounded 图标；退款 / 折扣用 24dp 状态气泡。
     */
    fun recordRow(r: Record): LinearLayout {
        act.run {
        val act = this
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rippleBg(c.surfaceContainer, Shape.L, withAlpha(c.onSurface, StateLayer.PRESSED))
            minimumHeight = dp(Size.listRowTwoLine)
            setPadding(dp(Space.m), dp(Size.listRowVertical), dp(Space.m), dp(Size.listRowVertical))
            isClickable = true
            // 宽屏：点一行是「选中」，详情进右栏；手机上仍然直接进编辑页
            setOnClickListener { if (splitMode) selectEntry(r) else panes.openEditor(r, this) }
            setOnLongClickListener {
                dialogs.confirmDelete(r)
                true
            }
            setOnHoverListener { _, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_HOVER_ENTER -> setRowHover(r.id, true)
                    MotionEvent.ACTION_HOVER_EXIT -> setRowHover(r.id, false)
                }
                true
            }
            // 鼠标右键：编辑 / 删除（WSA 或接了鼠标的平板）
            setOnContextClickListener {
                showRowMenu(r)
                true
            }
            // 物理键盘：方向键在这里是「焦点移动」，拿到焦点就等于选中
            isFocusable = true
            defaultFocusHighlightEnabled = false
            setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus && splitMode && selectedEntryId != r.id && secondaryPane == null) {
                    selectedEntryId = r.id
                    selectedRecord = r
                    refreshRowPaint()
                    showDetailPane(r)
                }
            }
        }
        rowViews[r.id] = row
        val cc = categoryColor(this, r.category, c)
        val badge = ImageView(this).apply {
            setImageResource(categoryIconRes(r.category))
            setColorFilter(cc)
            background = roundBg(categoryContainer(act, r.category, c), Shape.FULL)
            setPadding(dp(Space.s), dp(Space.s), dp(Space.s), dp(Space.s))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        row.addView(badge, LinearLayout.LayoutParams(dp(Size.avatar), dp(Size.avatar)))

        val mid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(Space.m), 0, dp(Space.s), 0)
        }
        // Body 的 M3E emphasized 是 500（medium = true）；heavy 只用于 <22sp 的 label / title 角色。
        val title = recordTitle(r)
        mid.addView(txt(title, TypeRole.BodyLarge.size, c.onSurface, medium = true))
        // 第二行：维度 · 标签 · 备注 · 退款标注（都可能为空，拼在一起省一行高度）
        val refunded = refundMarks[r.id] ?: 0L
        val discount = discountMarks[r.id] ?: 0L
        // 备注里的换行压成空格再拼：否则多行备注在列表里只显示第一行，看着像被截断
        val noteOneLine = r.note.replace(Regex("[\\r\\n]+"), " ").trim()
        // 有时刻就显示在副行最前面（Sprouts 导入的记录精确到分钟）
        val timeLabel = store.db.entry(r.id)?.timeMin?.takeIf { it.isNotEmpty() } ?: ""
        val splitNames = if (r.parts.size > 1) {
            r.parts.joinToString(" + ") { it.name.ifEmpty { L.cat(it.category) } }
        } else ""
        val second = listOf(timeLabel, splitNames, r.dimLabel, store.tagLabelOf(r.id), noteOneLine)
            .filter { it.isNotEmpty() }.joinToString(" · ")
        if (second.isNotEmpty()) {
            mid.addView(
                txt(second, TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                }
            )
        }
        // 退款 / 折扣用气泡标出来：写在副行的逗号串里既看不见金额，也容易和备注糊在一起
        if (refunded > 0L || discount > 0L || r.notInBudget) {
            val pills = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(Space.xs), 0, 0)
            }
            if (r.notInBudget) {
                pills.addView(
                    with(Components) {
                        m3StatusPill(
                            L.t("not_in_budget"),
                            c.surfaceContainerHighest, c.onSurfaceVariant
                        )
                    },
                    LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = dp(Space.xs) }
                )
            }
            if (discount > 0L) {
                pills.addView(
                    with(Components) {
                        m3StatusPill(
                            String.format(L.t("pill_discount"), money(discount / 100.0)),
                            c.tertiaryContainer, c.onTertiaryContainer
                        )
                    },
                    LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = dp(Space.xs) }
                )
            }
            if (refunded > 0L) {
                pills.addView(
                    with(Components) {
                        m3StatusPill(
                            String.format(L.t("pill_refund"), money(refunded / 100.0)),
                            c.secondaryContainer, c.onSecondaryContainer
                        )
                    },
                    LinearLayout.LayoutParams(WRAP, WRAP)
                )
            }
            mid.addView(pills, LinearLayout.LayoutParams(WRAP, WRAP))
        }
        row.addView(mid, LinearLayout.LayoutParams(0, WRAP, 1f))

        // 外币凭证按**原币**显示（`-$14.90`），折成本位币的 ≈ 只在详情页看
        val shown = if (r.currency.isNotEmpty()) {
            (if (r.income) "+" else "-") +
                Currencies.format(Math.round(r.origAmount * 100), r.currency, L.moneyLocale())
        } else {
            (if (r.income) "+" else "-") + money(r.amount)
        }
        // 金额用 TitleMedium emphasized（700）自动缩字：窄屏 / 长金额不换行。
        row.addView(
            autoAmountTxt(
                shown,
                TypeRole.TitleMedium,
                12f,
                if (r.income) c.tertiary else c.onSurface
            )
        )
        if (splitMode) {
            // 选中行尾部的勾：非颜色线索；未选中时 INVISIBLE 占位，避免选中时整行横向跳动。
            val check = ImageView(this).apply {
                setImageResource(R.drawable.ic_check)
                setColorFilter(c.onSecondaryContainer)
                visibility = View.INVISIBLE
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            rowChecks[r.id] = check
            row.addView(check, LinearLayout.LayoutParams(dp(Size.chipIcon), dp(Size.chipIcon)).apply {
                leftMargin = dp(Space.s)
            })
        }
        return row
        }
    }

    // ---------------------------------------------------------------- stats

    /** 统计页的区间说明：2026-11-30 至 2026-12-06（本周）。 */
}
