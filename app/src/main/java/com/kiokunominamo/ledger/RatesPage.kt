package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.app.Activity
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * 汇率表页（设置 → 汇率）。
 *
 * 记账页那个「汇率」输入框只解决「这一笔怎么折算」，记完就变成凭证上的快照；
 * 没有任何地方能看见**现在登记的到底是几比几**——于是你永远不知道自己下次记账
 * 带出来的默认值是不是三个月前那笔留下的。这一页就是那张表本身。
 *
 * 三条口径（跟 [Ledger.convert] 一致，不要在这一页另立规则）：
 * 1. 汇率含义是「1 单位外币 = 多少本位币」，只存 micro（1e6 = 1.0）；
 * 2. 改汇率**不改历史**：每张凭证存着自己的汇率，报表按它算；
 * 3. 没有汇率的币种就是没有，不按 1.0 兜底——留空保存即删除这条汇率。
 */
class RatesPage(
    private val act: Activity,
    private val c: Colors,
    private val store: Store,
    /** 保存/清除后重建本页：行上的数字和「未设置」要当场变。 */
    private val onReload: () -> Unit
) {
    private val ctx = act as android.content.Context

    private fun dp(v: Float): Int = ctx.dp(v)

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

        val base = store.baseCurrency
        val rows = store.rateRows()
        val missing = store.missingRateEntries()
        val entrance = ArrayList<View>()

        // 缺汇率的凭证不会进报表（约定「不按 1.0 兜底」），所以在这里点名。
        // 这是这一页唯一需要立刻行动的状态：tonal tertiaryContainer，而不是红字小注。
        if (missing > 0) {
            val banner = missingBanner(missing)
            col.addView(banner, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                bottomMargin = dp(Space.m)
            })
            entrance.add(banner)
        }

        // 说明组：这一页的所有数字都靠它解释，折叠进对话框就没人看了。
        val info = infoCard(base)
        col.addView(info, LinearLayout.LayoutParams(MATCH, WRAP))
        entrance.add(info)

        val foreign = Currencies.ALL.filter { it.iso != base }
        val setCount = foreign.count { rows[it.iso] != null }
        section(col, L.t("rate_label"), "$setCount / ${foreign.size}")

        // 一张 28dp 分组装所有外币：这是同一张表，不该按币种拆成一堆卡片。
        val box = groupCard()
        for (cur in Currencies.ALL) {
            if (cur.iso == base) continue
            val row = rows[cur.iso]
            rateRow(box, cur, row?.first, row?.second)
        }
        col.addView(box, LinearLayout.LayoutParams(MATCH, WRAP))
        entrance.add(box)

        // 批量拉取：一次性按 ECB 参考汇率填满所有外币（需要联网，失败要能说清原因）
        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(Space.m), 0, 0)
        }
        var fetching = false
        val applyFetched = { rates: Map<String, Long> ->
            var n = 0
            for ((iso, micro) in rates) {
                if (iso == base) continue
                store.setRate(iso, micro, "fetch")
                n++
            }
            toast(String.format(L.t("rates_fetch_ok"), n))
            onReload()
        }
        val fetchBtn = with(Components) {
            ctx.m3Button(L.t("rates_fetch"), Components.ButtonStyle.TONAL, c, R.drawable.ui_sync) {
                if (fetching) return@m3Button
                val cached = store.cachedRates(base)
                val now = System.currentTimeMillis()
                // 6 小时内的缓存直接用，不再打网络
                if (cached != null && now - cached.first in 0 until CACHE_TTL_MS) {
                    applyFetched(cached.second)
                    toast(String.format(L.t("rates_fetch_cached"), L.dateShort(dateOf(cached.first))))
                    return@m3Button
                }
                fetching = true
                toast(L.t("rates_fetching"))
                RateFetch.fetch(base, Currencies.ALL.map { it.iso }) { res ->
                    fetching = false
                    when (res) {
                        is RateFetch.Result.Ok -> {
                            store.saveCachedRates(base, System.currentTimeMillis(), res.rates)
                            applyFetched(res.rates)
                        }
                        is RateFetch.Result.Err -> {
                            // 拉不到但有旧缓存：退回缓存，不让用户空手而归
                            if (cached != null) {
                                applyFetched(cached.second)
                                toast(String.format(L.t("rates_fetch_cached"), L.dateShort(dateOf(cached.first))))
                            } else {
                                MdDialog(act, c)
                                    .title(L.t("rates_fetch"))
                                    .body(String.format(L.t("rates_fetch_fail"), res.message))
                                    .negative(L.t("close"))
                                    .show()
                            }
                        }
                    }
                }
            }
        }
        actions.addView(fetchBtn, LinearLayout.LayoutParams(WRAP, WRAP))
        col.addView(actions, LinearLayout.LayoutParams(MATCH, WRAP))
        entrance.add(fetchBtn)
        col.addView(
            ctx.txt(L.t("rates_fetch_hint"), TypeRole.BodySmall.size, withAlpha(c.onSurfaceVariant, 0.8f))
                .apply { setPadding(dp(Space.xs), dp(Space.s), dp(Space.xs), 0) },
            LinearLayout.LayoutParams(MATCH, WRAP)
        )
        animateIn(entrance)
        return sv
    }

    // ---------------------------------------------------------------- M3E 方块

    /** 缺汇率 tonal 提醒：tertiaryContainer + 非对称大圆角 + 信息圆盘。 */
    private fun missingBanner(missing: Int): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ctx.roundBgCorners(
                c.tertiaryContainer,
                floatArrayOf(Shape.XL, Shape.XL, Shape.S, Shape.XL)
            )
            setPadding(dp(Space.l), dp(Space.m), dp(Space.l), dp(Space.m))
        }
        val orb = FrameLayout(ctx).apply {
            background = ctx.roundBg(withAlpha(c.onTertiaryContainer, 0.12f), Shape.FULL)
        }
        orb.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.ui_info_fill)
                setColorFilter(c.onTertiaryContainer)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            FrameLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall), Gravity.CENTER)
        )
        row.addView(orb, LinearLayout.LayoutParams(dp(Size.avatar), dp(Size.avatar)))
        row.addView(
            ctx.txt(
                String.format(L.t("rates_missing_entries"), missing),
                TypeRole.BodyMedium.size,
                c.onTertiaryContainer,
                medium = true
            ),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(Space.m) }
        )
        return row
    }

    /** 28dp 信息组：intro 说明（正文 14sp）+ 下沉的本位币提示条。 */
    private fun infoCard(base: String): LinearLayout {
        val card = groupCard(Space.l)
        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        val orb = FrameLayout(ctx).apply {
            background = ctx.roundBg(c.primaryContainer, Shape.FULL)
        }
        orb.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.ui_info)
                setColorFilter(c.onPrimaryContainer)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            FrameLayout.LayoutParams(dp(Size.chipIcon), dp(Size.chipIcon), Gravity.CENTER)
        )
        top.addView(orb, LinearLayout.LayoutParams(dp(Size.avatar), dp(Size.avatar)))
        top.addView(
            ctx.txt(L.t("rates_intro"), TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                setLineSpacing(ctx.dpf(Space.xs), 1f)
                setPadding(0, dp(Space.xxs), 0, 0)
            },
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(Space.m) }
        )
        card.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))

        val note = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ctx.roundBg(c.surfaceContainerHigh, Shape.L)
            setPadding(dp(Space.m), dp(Space.s), dp(Space.m), dp(Space.s))
        }
        note.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.ui_currency)
                setColorFilter(c.onSurfaceVariant)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall)).apply { rightMargin = dp(Space.s) }
        )
        note.addView(
            ctx.txt(
                String.format(L.t("rates_base_note"), base + " · " + Currencies.symbol(base)),
                TypeRole.BodySmall.size,
                c.onSurface
            ),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        card.addView(note, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) })
        return card
    }

    /**
     * 内嵌 16dp 圆角行：币种圆盘 + 「USD · $」+ 更新时间 / 未设置胶囊 + 汇率 + 清除按钮。
     * 点行 = 编辑，点垃圾桶 = 清除（带确认）。
     */
    private fun rateRow(
        parent: LinearLayout,
        cur: Currency,
        rateMicro: Long?,
        updatedAt: Long?
    ) {
        val set = rateMicro != null
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.listRowTwoLine)
            setPadding(dp(Space.m), dp(Space.xs), if (set) dp(Space.xxs) else dp(Space.m), dp(Space.xs))
            background = ctx.rippleBg(c.surfaceContainerHigh, Shape.L, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { askRate(cur) }
            with(Components) { pressScale(0.985f) }
        }
        val orb = FrameLayout(ctx).apply {
            background = ctx.roundBg(if (set) c.secondaryContainer else c.surfaceContainerHighest, Shape.FULL)
        }
        orb.addView(
            ctx.txt(
                cur.symbol,
                TypeRole.LabelLarge.size,
                if (set) c.onSecondaryContainer else c.onSurfaceVariant,
                heavy = true
            ).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                includeFontPadding = false
            },
            FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER)
        )
        row.addView(orb, LinearLayout.LayoutParams(dp(Size.avatar), dp(Size.avatar)))

        val left = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        left.addView(ctx.txt("${cur.iso} · ${cur.symbol}", TypeRole.TitleMedium.size, c.onSurface, heavy = true))
        if (set) {
            left.addView(
                ctx.txt(
                    String.format(L.t("rates_updated"), L.dateShort(dateOf(updatedAt))),
                    TypeRole.BodySmall.size,
                    c.onSurfaceVariant
                ),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xxs) }
            )
        } else {
            left.addView(
                statusPill(L.t("rates_unset")),
                LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Space.xs) }
            )
        }
        row.addView(left, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
            leftMargin = dp(Space.m)
            rightMargin = dp(Space.xs)
        })
        row.addView(
            ctx.txt(
                if (rateMicro != null) Currencies.symbol(store.baseCurrency) + rateLabel(rateMicro) else "—",
                TypeRole.TitleMedium.size,
                if (set) c.onSurface else c.onSurfaceVariant,
                heavy = set
            ).apply { gravity = Gravity.END }
        )
        if (set) {
            row.addView(
                iconButton(
                    R.drawable.ui_delete,
                    L.t("delete") + " " + cur.iso,
                    withAlpha(c.onSurfaceVariant, 0.9f)
                ) { confirmClearRate(cur) },
                LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin)).apply { leftMargin = dp(Space.xs) }
            )
        }
        parent.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xxs) })
    }

    /** 48dp 图标按钮：清除某币种汇率（带 contentDescription 与确认框）。 */
    private fun iconButton(iconRes: Int, desc: String, tint: Int, onClick: () -> Unit): ImageView =
        ImageView(ctx).apply {
            setImageResource(iconRes)
            setColorFilter(tint)
            contentDescription = desc
            isClickable = true
            isFocusable = true
            setPadding(dp(Space.m), dp(Space.m), dp(Space.m), dp(Space.m))
            background = ctx.rippleBg(0x00000000, Shape.FULL, withAlpha(tint, StateLayer.PRESSED))
            setOnClickListener { onClick() }
            with(Components) { pressScale(0.92f) }
        }

    private fun confirmClearRate(cur: Currency) {
        MdDialog(act, c)
            .title(L.t("delete") + " · " + cur.iso)
            .body(L.t("rates_clear_hint"))
            .negative(L.t("cancel"))
            .positive(L.t("delete"), c.error) {
                store.clearRate(cur.iso)
                onReload()
            }
            .show()
    }

    /** 手工填/清除一条汇率。留空保存 = 删除（不按 1.0 兜底，缺就得显式缺着）。 */
    private fun askRate(cur: Currency) {
        val base = store.baseCurrency
        val old = store.rateOf(cur.iso)
        val input = rateInput(if (old == null) "" else exactRateText(old), jpyLike = cur.decimals == 0)
        // 历史放在输入框下面：同一个币种改过几次、每次是几，一眼能看到，点一条就填回去
        val history = store.rateHistory(cur.iso, 5)
        val content = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        content.addView(input, LinearLayout.LayoutParams(MATCH, WRAP))
        if (history.isNotEmpty()) {
            content.addView(
                ctx.txt(
                    String.format(L.t("rates_history"), history.size),
                    TypeRole.LabelMedium.size,
                    c.onSurfaceVariant,
                    heavy = true
                ).apply { setPadding(dp(Space.xs), dp(Space.m), 0, dp(Space.xs)) },
                LinearLayout.LayoutParams(MATCH, WRAP)
            )
            val panel = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = ctx.roundBg(c.surfaceContainerHighest, Shape.L)
                setPadding(dp(Space.xs), dp(Space.xs), dp(Space.xs), dp(Space.xs))
            }
            history.forEachIndexed { i, pt ->
                val line = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = dp(Size.touchMin)
                    setPadding(dp(Space.m), 0, dp(Space.m), 0)
                    background = ctx.rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
                    isClickable = true
                    setOnClickListener {
                        input.setText(exactRateText(pt.rateMicro))
                        input.setSelection(input.text.length)
                    }
                }
                line.addView(
                    ctx.txt(rateLabel(pt.rateMicro), TypeRole.BodyMedium.size, c.onSurface, medium = true),
                    LinearLayout.LayoutParams(0, WRAP, 1f)
                )
                line.addView(
                    ctx.txt(L.dateShort(dateOf(pt.at)), TypeRole.BodySmall.size, c.onSurfaceVariant)
                )
                panel.addView(line, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                    if (i > 0) topMargin = dp(Space.xxs)
                })
            }
            content.addView(panel, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        MdDialog(act, c)
            .title(String.format(L.t("rate_title"), cur.symbol, Currencies.symbol(base)))
            .body(L.t("rates_clear_hint"))
            .content(content)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                val raw = input.text.toString().trim()
                if (raw.isEmpty()) {
                    store.clearRate(cur.iso)
                    onReload()
                    return@positive
                }
                val v = raw.toDoubleOrNull()
                if (v == null || v <= 0.0) {
                    toast(L.t("relabel_rate_bad"))
                    return@positive
                }
                store.setRate(cur.iso, Math.round(v * 1_000_000))
                onReload()
            }
            .show()
    }

    /**
     * 汇率输入框。占位符跟币种的量级走：JPY / KRW 这种 0 位小数的币种，
     * 1 单位只值几分钱，摆一个 `7.1000` 会让人以为「日元也是 1 $ ≈ 7 ¥」。
     */
    private fun rateInput(initial: String, jpyLike: Boolean): EditText = EditText(ctx).apply {
        setText(initial)
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        setHint(if (jpyLike) "0.0475" else "7.1000")
        setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeRole.TitleLarge.size)
        typeface = Font.of(ctx, 500)
        setTextColor(c.onSurface)
        setHintTextColor(withAlpha(c.onSurfaceVariant, 0.6f))
        background = ctx.roundBg(0x00000000, Shape.FULL, c.outline)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(Space.l), 0, dp(Space.l), 0)
        includeFontPadding = false
        setSingleLine(true)
        // 必须放在 setSingleLine 之后：setLines(1) 会把 minHeight 切回 LINES 模式。
        minHeight = dp(Size.textField)
        defaultFocusHighlightEnabled = false
        setOnFocusChangeListener { _, focused ->
            background = ctx.roundBg(0x00000000, Shape.FULL, if (focused) c.primary else c.outline)
        }
        setSelection(text.length)
    }

    // ---------------------------------------------------------------- 小组件

    private fun groupCard(pad: Float = Space.s): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = ctx.roundBg(c.surfaceContainerLow, Shape.XL)
        setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
    }

    private fun section(parent: LinearLayout, title: String, trailing: String) {
        val head = with(Components) { ctx.m3SectionHeader(title, trailing, c) }
        parent.addView(head, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = dp(if (parent.childCount == 0) 0f else Space.xxl)
            bottomMargin = dp(Space.m)
        })
    }

    private fun statusPill(label: String): TextView =
        with(Components) { ctx.m3StatusPill(label, c.surfaceContainerHighest, c.onSurfaceVariant) }

    /** 入场：位移走 spatial 弹簧，透明度走 effects 弹簧（只做 4 个区块，成本固定）。 */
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

    /**
     * micro → 人看的字符串：最多 4 位小数，末尾 0 去掉，但整数位不参与去掉
     * （`7.1000` → `7.1`，`10.0000` → `10`，`0.0049` → `0.0049`）。
     */
    /** 列表显示用：4 位小数就够读。 */
    private fun rateLabel(micro: Long): String = trimZeros(String.format(Locale.US, "%.4f", micro / 1_000_000.0))

    /**
     * 输入框 / 历史用：**6 位**，micro 的完整精度。
     *
     * 用 4 位的 `rateLabel` 填回输入框会悄悄丢精度：JPY 的 0.041406 变成 0.0414，
     * 存回去就差了 0.6‰；打开对话框什么都不改再保存也会被截断。
     */
    private fun exactRateText(micro: Long): String = trimZeros(String.format(Locale.US, "%.6f", micro / 1_000_000.0))

    private fun trimZeros(s: String): String {
        val dot = s.indexOf('.')
        if (dot < 0) return s
        val frac = s.substring(dot + 1).trimEnd('0')
        return if (frac.isEmpty()) s.substring(0, dot) else s.substring(0, dot) + "." + frac
    }

    /** updated_at 是毫秒时间戳；老库里可能是 0（迁移时补的），那就当今天看。 */
    private fun dateOf(ms: Long?): LocalDate {
        val at = ms?.takeIf { it > 0L } ?: System.currentTimeMillis()
        return Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
    }

    private fun toast(s: String) = Toast.makeText(act, s, Toast.LENGTH_SHORT).show()

    private companion object {
        /** 批量拉取缓存的保质期：6 小时内不再打网络（ECB 参考价一天只更新一次）。 */
        const val CACHE_TTL_MS = 6L * 60 * 60 * 1000
        const val STAGGER_STEP_MS = 28L
        const val STAGGER_CAP_MS = 120L
    }
}
