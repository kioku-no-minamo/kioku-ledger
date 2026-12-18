package com.kiokunominamo.ledger

import android.app.Activity
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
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
                if (inPane) dp(Space.xl) else ctx.pageBottomInsetPx()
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

        // 说明放在最上面一张「无底色」的卡片里：这一页的所有数字都靠它解释，
        // 折叠进对话框就没人看了
        val intro = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainer, Shape.L)
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
        }
        intro.addView(
            ctx.txt(L.t("rates_intro"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setLineSpacing(ctx.dpf(3f), 1f)
            }
        )
        intro.addView(
            ctx.txt(
                String.format(L.t("rates_base_note"), base + " · " + Currencies.symbol(base)),
                TypeRole.BodySmall.size,
                withAlpha(c.onSurfaceVariant, 0.75f)
            ).apply { setPadding(0, dp(Space.s), 0, 0) }
        )
        // 缺汇率的凭证不会进报表（约定「不按 1.0 兜底」），所以在这里点名。
        val missing = store.missingRateEntries()
        if (missing > 0) {
            intro.addView(
                ctx.txt(
                    String.format(L.t("rates_missing_entries"), missing),
                    TypeRole.BodySmall.size,
                    c.error
                ).apply { setPadding(0, dp(Space.s), 0, 0) }
            )
        }
        col.addView(intro, LinearLayout.LayoutParams(MATCH, WRAP))

        // 一张卡装所有外币：这是同一张表，不该按币种拆成一堆卡片
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainer, Shape.L)
            setPadding(dp(Space.l), dp(Space.s), dp(Space.l), dp(Space.s))
        }
        var first = true
        for (cur in Currencies.ALL) {
            if (cur.iso == base) continue
            if (!first) addDivider(box)
            first = false
            val row = rows[cur.iso]
            rateRow(box, cur, row?.first, row?.second)
        }
        col.addView(
            box,
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.cardGap) }
        )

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
            ctx.m3Button(L.t("rates_fetch"), Components.ButtonStyle.TONAL, c) {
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
        col.addView(
            ctx.txt(L.t("rates_fetch_hint"), TypeRole.BodySmall.size, withAlpha(c.onSurfaceVariant, 0.8f))
                .apply { setPadding(dp(Space.l), dp(Space.s), dp(Space.l), 0) },
            LinearLayout.LayoutParams(MATCH, WRAP)
        )
        return sv
    }

    /**
     * 一行：左边「USD · $」+ 上次更新时间，右边是当前汇率。
     * 没用 Components.m3ListItem：那个要么把次要文字放右边（跟汇率撞车），
     * 要么干脆不给右边的值，两行 + 右侧数值的组合它表达不了。
     */
    private fun rateRow(
        parent: LinearLayout,
        cur: Currency,
        rateMicro: Long?,
        updatedAt: Long?
    ) {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.listRowTwoLine)
            setPadding(dp(Space.l), dp(Size.listRowVertical), dp(Space.l), dp(Size.listRowVertical))
            background = ctx.rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { askRate(cur) }
        }
        val left = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        left.addView(ctx.txt("${cur.iso} · ${cur.symbol}", TypeRole.BodyLarge.size, c.onSurface))
        val sub = if (rateMicro == null) {
            L.t("rates_unset")
        } else {
            String.format(L.t("rates_updated"), L.dateShort(dateOf(updatedAt)))
        }
        left.addView(
            ctx.txt(sub, TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                setPadding(0, dp(Space.xxs), 0, 0)
            }
        )
        row.addView(left, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(
            ctx.txt(
                if (rateMicro == null) "—" else Currencies.symbol(store.baseCurrency) + rateLabel(rateMicro),
                TypeRole.BodyLarge.size,
                if (rateMicro == null) c.onSurfaceVariant else c.onSurface,
                rateMicro != null
            ).apply { setPadding(dp(Space.s), 0, 0, 0) }
        )
        parent.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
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
                    c.onSurfaceVariant
                ).apply { setPadding(0, dp(Space.m), 0, dp(Space.xxs)) },
                LinearLayout.LayoutParams(MATCH, WRAP)
            )
            for (pt in history) {
                val line = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(Space.xs), 0, dp(Space.xs))
                    background = ctx.rippleBg(0x00000000, Shape.S, withAlpha(c.onSurface, StateLayer.PRESSED))
                    isClickable = true
                    setOnClickListener { input.setText(exactRateText(pt.rateMicro)) }
                }
                line.addView(
                    ctx.txt(rateLabel(pt.rateMicro), TypeRole.BodyMedium.size, c.onSurface),
                    LinearLayout.LayoutParams(0, WRAP, 1f)
                )
                line.addView(
                    ctx.txt(L.dateShort(dateOf(pt.at)), TypeRole.BodySmall.size, c.onSurfaceVariant)
                )
                content.addView(line, LinearLayout.LayoutParams(MATCH, WRAP))
            }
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
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f)
        typeface = Font.of(ctx, 400)
        setTextColor(c.onSurface)
        setHintTextColor(withAlpha(c.onSurfaceVariant, 0.6f))
        background = ctx.outlinedFieldBg(0x00000000, c.outline)
        minHeight = dp(Size.textField)
        setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
        includeFontPadding = false
        setSingleLine(true)
        setSelection(text.length)
    }

    /**
     * 行间分隔线缩进到**文字左沿**：这一页的行没有前置图标，所以缩进是 16dp
     * （行内边距），而不是设置页那边的 56dp（图标 24 + 间隔 16 + 内边距 16）。
     */
    private fun addDivider(parent: LinearLayout) {
        parent.addView(
            View(ctx).apply {
                background = android.graphics.drawable.ColorDrawable(withAlpha(c.outlineVariant, 0.6f))
            },
            LinearLayout.LayoutParams(MATCH, dp(Size.hairline)).apply { marginStart = dp(Space.l) }
        )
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
    }
}
