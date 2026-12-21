package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import java.time.LocalDate

/**
 * 凭证流水页：把**所有**凭证按日期倒序列出来。
 *
 * 首页的记录列表是「按旧口径投影的记录」，只看得到有费用/收入腿的凭证；
 * 转账、期初、周期补记出来的凭证在那儿看不见——这一页补上这个缺口，
 * 也是「账本里到底有哪些凭证」最直接的答案。
 */
class VouchersPage(
    private val act: Activity,
    private val c: Colors,
    private val store: Store,
    private val filters: List<DimFilter> = emptyList(),
    /** Stats 下钻：直接给定凭证（已按图表口径预筛）；null = 走 filters 的常规流水。 */
    private val entries: List<Entry>? = null,
    /** Stats 下钻页的自定义标题 / 条件说明（普通流水为 null → 「全部凭证」+ filters banner）。 */
    private val header: String? = null,
    private val bannerText: String? = null,
    /** Stats 下钻行点按 → 打开凭证；普通流水保持无点击（仅长按删除）。 */
    private val onOpen: ((Entry, View) -> Unit)? = null,
    private val onReload: () -> Unit
) {
    private val ctx = act as android.content.Context

    private fun dp(v: Float): Int = ctx.dp(v)

    private fun money(minor: Long): String = moneyText(minor, store.currency)

    fun build(inPane: Boolean = false): View {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                dp(Space.page),
                if (inPane) dp(Space.m) else ctx.pageTopInsetPx(),
                dp(Space.page),
                if (inPane) dp(Size.paneBottomInset) else ctx.pageBottomInsetPx()
            )
        }
        val sv = ScrollView(ctx).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            // 键盘导航时别让整页滚动区抢焦点（默认焦点高亮会盖住内容）
            isFocusable = false
            defaultFocusHighlightEnabled = false
            addView(col, ViewGroup.LayoutParams(MATCH, WRAP))
        }

        val accs = store.accountMap()
        val list = (entries ?: store.entriesMatching(filters, LIMIT))
            .filter { it.feeOf == null }
            .take(LIMIT)
        val fees = store.feeMap()

        val head = with(Components) {
            ctx.m3SectionHeader(
                header ?: L.t("vouchers_list"),
                String.format(L.t("vouchers_count"), list.size),
                c
            )
        }
        col.addView(head, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.m) })

        if (bannerText != null) {
            col.addView(
                filterBanner(bannerText),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.m) }
            )
        } else if (filters.isNotEmpty()) {
            col.addView(
                filterBanner(L.t("filter_title") + " · " + filters.joinToString(" + ") { it.label }),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.m) }
            )
        }

        val entrance = ArrayList<View>()
        if (list.isEmpty()) {
            val empty = groupCard()
            empty.addView(emptyBlock(L.t("vouchers_empty")), LinearLayout.LayoutParams(MATCH, WRAP))
            col.addView(empty, LinearLayout.LayoutParams(MATCH, WRAP))
        } else {
            // 按日期分组：日期头用相对日期（今天 / 昨天 / 12月19日 周五），行按 2dp 间隔排。
            val box = groupCard()
            var firstDate = true
            for ((date, items) in list.groupBy { it.date }) {
                box.addView(
                    dateHead(date, items.size),
                    LinearLayout.LayoutParams(MATCH, WRAP).apply {
                        topMargin = dp(if (firstDate) 0f else Space.m)
                        bottomMargin = dp(Space.xs)
                    }
                )
                firstDate = false
                items.forEachIndexed { i, e ->
                    val itemRow = row(e, accs, fees)
                    box.addView(itemRow, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                        if (i > 0) topMargin = dp(Space.xxs)
                    })
                    if (entrance.size < ENTRANCE_CAP) entrance.add(itemRow)
                }
            }
            col.addView(box, LinearLayout.LayoutParams(MATCH, WRAP))
        }

        col.addView(
            ctx.txt(
                String.format(L.t("vouchers_hint"), list.size),
                TypeRole.BodySmall.size, c.onSurfaceVariant
            ).apply { setPadding(dp(Space.xs), dp(Space.m), dp(Space.xs), 0) }
        )
        animateIn(entrance)
        return sv
    }

    private fun row(e: Entry, accs: Map<Long, Account>, fees: Map<Long, Long> = emptyMap()): LinearLayout {
        val line = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.listRowTwoLine)
            setPadding(dp(Space.m), dp(Space.m), dp(Space.m), dp(Space.m))
            background = ctx.rippleBg(c.surfaceContainerHigh, Shape.L, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            if (onOpen != null) {
                setOnClickListener { onOpen(e, this) }
            }
            // 长按删除：转账这类不进记录列表的凭证，只能从这里删（红字冲销，连带删手续费/退款）
            setOnLongClickListener {
                MdDialog(act, c)
                    .title(L.t("delete_q"))
                    .negative(L.t("cancel"))
                    .positive(L.t("delete"), c.error) {
                        store.deleteVoucher(e.id)
                        onReload()
                    }
                    .show()
                true
            }
            with(Components) { pressScale(0.985f) }
        }
        line.addView(voucherOrb(e, accs), LinearLayout.LayoutParams(dp(Size.avatar), dp(Size.avatar)))
        val mid = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        mid.addView(ctx.txt(summary(e, accs), TypeRole.BodyLarge.size, c.onSurface, medium = true))
        val fee = fees[e.id] ?: 0L
        val sub = second(e, accs) + if (fee > 0L) " · " + String.format(L.t("fee_note"), money(fee)) else ""
        mid.addView(
            ctx.txt(sub, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setLineSpacing(ctx.dpf(Space.xxs), 1f)
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xxs) }
        )
        line.addView(
            mid,
            LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                leftMargin = dp(Space.m)
                rightMargin = dp(Space.s)
            }
        )
        val amount = amountOf(e, accs)
        if (amount != null) {
            line.addView(
                ctx.txt(money(amount), TypeRole.TitleMedium.size, c.onSurface, heavy = true)
                    .apply { gravity = Gravity.END }
            )
        }
        return line
    }

    // ---------------------------------------------------------------- M3E 方块

    /** 28dp 圆角分组卡（surfaceContainerLow，8dp 内衬）；日期头 + 16dp 圆角内嵌行。 */
    private fun groupCard(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = ctx.roundBg(c.surfaceContainerLow, Shape.XL)
        setPadding(dp(Space.s), dp(Space.s), dp(Space.s), dp(Space.s))
    }

    /** 日期分组头：primary 竖条 + TitleMedium 强调 + 当日条数；今天 / 昨天用相对日期。 */
    private fun dateHead(date: String, count: Int): LinearLayout {
        val d = try {
            LocalDate.parse(date)
        } catch (e: Exception) {
            null
        }
        val label = if (d != null) L.dayLabel(d) else date
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Space.xs), 0, dp(Space.xs), 0)
        }
        row.addView(
            View(ctx).apply { background = ctx.roundBg(c.primary, Shape.FULL) },
            LinearLayout.LayoutParams(dp(Size.sectionMarkW), dp(Size.sectionMarkH))
        )
        row.addView(
            ctx.txt(label, TypeRole.TitleMedium.size, c.onSurface, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(Space.m) }
        )
        row.addView(
            ctx.txt(String.format(L.t("vouchers_count"), count), TypeRole.BodySmall.size, c.onSurfaceVariant)
        )
        return row
    }

    /** 行首圆盘：科目腿优先用分类图标，转账 / 期初 / 退款用对应的语义图标。 */
    private fun voucherOrb(e: Entry, accs: Map<Long, Account>): FrameLayout {
        val subject = e.postings.firstOrNull { accs[it.accountId]?.isExpenseSide == true }
        val subjectAcc = subject?.let { accs[it.accountId] }
        val key = subjectAcc?.legacyKey
        val (bg, fg, icon) = when {
            key != null -> Triple(
                categoryContainer(ctx, key, c),
                categoryColor(ctx, key, c),
                categoryIconRes(key)
            )
            subjectAcc != null -> Triple(c.primaryContainer, c.onPrimaryContainer, R.drawable.cat_other)
            e.refundOf != null -> Triple(c.tertiaryContainer, c.onTertiaryContainer, R.drawable.ui_vouchers)
            e.postings.any { accs[it.accountId]?.type == AccType.EQUITY } -> Triple(
                c.secondaryContainer, c.onSecondaryContainer, R.drawable.ui_balance
            )
            else -> Triple(c.secondaryContainer, c.onSecondaryContainer, R.drawable.ui_accounts)
        }
        val orb = FrameLayout(ctx).apply {
            background = ctx.roundBg(bg, Shape.FULL)
        }
        orb.addView(
            ImageView(ctx).apply {
                setImageResource(icon)
                setColorFilter(fg)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            FrameLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall), Gravity.CENTER)
        )
        return orb
    }

    /** 维度筛选提示：tertiaryContainer tonal banner（只陈述筛选，不抢列表层级）。 */
    private fun filterBanner(text: String): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ctx.roundBgCorners(
                c.tertiaryContainer,
                floatArrayOf(Shape.XL, Shape.XL, Shape.S, Shape.XL)
            )
            setPadding(dp(Space.l), dp(Space.m), dp(Space.l), dp(Space.m))
        }
        row.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.ic_filter)
                setColorFilter(c.onTertiaryContainer)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall)).apply { rightMargin = dp(Space.s) }
        )
        row.addView(
            ctx.txt(
                text,
                TypeRole.BodySmall.size,
                c.onTertiaryContainer,
                medium = true
            ),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        return row
    }

    /** 28dp 空态 + 品牌水印（低透明度 primary 着色）。 */
    private fun emptyBlock(text: String): LinearLayout {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(Space.l), dp(Space.xl), dp(Space.l), dp(Space.xl))
        }
        box.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.brand_kioku_mark)
                setColorFilter(withAlpha(c.primary, 0.26f))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(Size.brandMark), dp(Size.brandMark))
        )
        box.addView(
            ctx.txt(text, TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                gravity = Gravity.CENTER
                setLineSpacing(ctx.dpf(Space.xs), 1f)
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
        )
        return box
    }

    /** 入场错峰：只做前 [ENTRANCE_CAP] 条（位移 spatial / 透明度 effects）。 */
    private fun animateIn(views: List<View>) {
        if (!Motion.enabled(ctx) || views.isEmpty()) return
        views.forEachIndexed { i, v ->
            v.alpha = 0f
            v.translationY = ctx.dpf(Space.l)
            MotionSpec.runSprings(
                ctx,
                spatial = M3ESpring.expressiveFastSpatial,
                effects = M3ESpring.expressiveFastEffects,
                startDelayMs = (i * STAGGER_STEP_MS).coerceAtMost(STAGGER_CAP_MS)
            ) { sp, ef ->
                v.alpha = ef
                v.translationY = ctx.dpf(Space.l) * (1f - sp)
            }
        }
    }

    /** 主行：科目名（支出/收入）或「转账 / 期初」。 */
    private fun summary(e: Entry, accs: Map<Long, Account>): String {
        val subject = e.postings.firstOrNull { accs[it.accountId]?.isExpenseSide == true }
        if (subject != null) {
            val a = accs[subject.accountId]
            val kind = if (a?.type == AccType.INCOME) L.t("income") else L.t("expense")
            return (a?.let { accountLabel(it) } ?: "—") + " · " + kind
        }
        val type = kindOf(e, accs)
        return type
    }

    /** 副行：`转账方向 · 备注 · 凭证 #id`（日期已经由上面的日期分组头承担，不再重复）。 */
    private fun second(e: Entry, accs: Map<Long, Account>): String {
        val parts = ArrayList<String>()
        if (e.postings.none { accs[it.accountId]?.isExpenseSide == true }) {
            parts.add(route(e, accs))
        }
        if (e.memo.isNotEmpty()) parts.add(e.memo)
        parts.add(L.t("voucher_no") + " #" + e.id)
        return parts.filter { it.isNotEmpty() }.joinToString(" · ")
    }

    private fun kindOf(e: Entry, accs: Map<Long, Account>): String {
        if (e.refundOf != null) return L.t("refund")
        val hasEquity = e.postings.any { accs[it.accountId]?.type == AccType.EQUITY }
        return if (hasEquity) L.t("voucher_opening") else L.t("voucher_transfer")
    }

    /**
     * 转账/期初：贷方（钱从哪出）→ 借方（钱到哪去）。
     * 用「类型符号」判方向，而不是金额正负——期初是两腿同为正（借资产 / 贷权益）。
     */
    private fun route(e: Entry, accs: Map<Long, Account>): String {
        fun signed(p: Posting): Long = (accs[p.accountId]?.type?.balanceSign ?: 1L) * p.amountMinor
        val debit = e.postings.firstOrNull { signed(it) > 0 }?.accountId?.let { accs[it] }
        val credit = e.postings.firstOrNull { signed(it) < 0 }?.accountId?.let { accs[it] }
        val from = credit?.let { accountLabel(it) } ?: "—"
        val to = debit?.let { accountLabel(it) } ?: "—"
        return "$from → $to"
    }

    private fun amountOf(e: Entry, accs: Map<Long, Account>): Long? {
        val subject = e.postings.firstOrNull { accs[it.accountId]?.isExpenseSide == true }
        if (subject != null) return subject.amountMinor
        // 转账/期初：取借方那条腿的绝对值（期初两腿同号，取 max 也行，但借方更准）
        fun signed(p: Posting): Long = (accs[p.accountId]?.type?.balanceSign ?: 1L) * p.amountMinor
        return e.postings.firstOrNull { signed(it) > 0 }?.let { Math.abs(it.amountMinor) }
            ?: e.postings.maxOfOrNull { Math.abs(it.amountMinor) }
    }

    companion object {
        /** 一屏页里最多列这么多条，够看清最近账目又不至于太慢。 */
        const val LIMIT = 400

        /** 入场错峰只做前几条，避免长列表同时起几十个动画。 */
        private const val ENTRANCE_CAP = 10
        private const val STAGGER_STEP_MS = 22L
        private const val STAGGER_CAP_MS = 200L
    }
}
