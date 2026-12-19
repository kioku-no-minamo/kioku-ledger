package com.kiokunominamo.ledger

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout

/** 项目仓库地址（设置 → 关于 → GitHub）。 */
private const val GITHUB_URL = "https://github.com/kioku-no-minamo/minamo-ledger"

/**
 * 设置页（3.45 起是真正的页面类——原来是一组挂在 MainActivity 上的扩展函数）。
 *
 * 页面只负责把卡片排出来；具体动作（语言 / 币种 / 预算 / 账本 / 备份 / 同步…）还是调宿主的
 * 对话框与导航入口（`act.askXxx()` / `act.showPage(...)`）。跨页状态 `month` 也仍由 Activity 持有。
 */
internal class SettingsPage(private val act: MainActivity) {

    private val ctx: Activity get() = act
    private val c get() = act.c
    private val store get() = act.store

    fun build(): View {
        val (sv, col) = act.pageScroll()

        val g1 = cardBox()
        g1.addView(
            settingRow(
                L.t("language"),
                when (store.langPref) {
                    null -> L.t("lang_system")
                    "en" -> "English"
                    "ja" -> "日本語"
                    "la" -> "Latina"
                    else -> "中文"
                },
                iconRes = R.drawable.ui_language
            ) { act.dialogs.askLanguage() }
        )
        g1.addView(divider(56f))
        // 本位币：v13 起它是 meta 里的一行，不再是「换个符号」的开关。
        // 真切换要重算/折算历史（P3），这里先只读并说明
        g1.addView(
            settingRow(
                L.t("currency"),
                "${store.baseCurrency} · ${store.currency}",
                iconRes = R.drawable.ui_currency
            ) { act.dialogs.askBaseCurrency() }
        )
        g1.addView(divider(56f))
        // 汇率表：这一行只说「登记了几个币种」，真正的表在二级页里（逐币种可改可清）
        g1.addView(
            settingRow(L.t("rate_label"), rateCountText(), iconRes = R.drawable.ui_rate) {
                act.showPage(8, PageAnim.SLIDE_FORWARD)
            }
        )
        g1.addView(divider(56f))
        g1.addView(
            settingRow(
                L.t("set_budget"),
                store.budgetTotalOf(act.month).let { if (it > 0) act.money(it / 100.0) else "—" },
                iconRes = R.drawable.ui_budget
            ) { act.dialogs.askBudget() }
        )

        val g0 = cardBox()
        g0.addView(settingRow(L.t("accounts"), "", iconRes = R.drawable.ui_budget) { act.showPage(4) })
        g0.addView(divider(56f))
        g0.addView(
            settingRow(
                L.t("recurring"),
                store.rules().count { it.active }.let { if (it > 0) "$it" else "" },
                iconRes = R.drawable.ui_sync
            ) { act.showPage(6) }
        )
        g0.addView(divider(56f))
        g0.addView(settingRow(L.t("books"), store.book.displayName(), iconRes = R.drawable.ui_info) { act.dialogs.askBooks() })

        val g2 = cardBox()
        g2.addView(settingRow(L.t("export"), "${store.live().size}", iconRes = R.drawable.ui_export) { act.dialogs.exportCsv() })
        g2.addView(divider(56f))
        g2.addView(settingRow(L.t("import_csv"), "", iconRes = R.drawable.ui_import) { act.dialogs.importCsv() })
        g2.addView(divider(56f))
        // 备份与恢复：快照只在本机，跟导出/导入不是一回事（那是搬数据，这是回滚）
        g2.addView(
            settingRow(L.t("backups"), store.backups().size.let { if (it > 0) "$it" else "" },
                iconRes = R.drawable.ui_history) { act.showPage(9, PageAnim.SLIDE_FORWARD) }
        )
        g2.addView(divider(56f))
        g2.addView(settingRow(L.t("clear"), "", c.error, iconRes = R.drawable.ui_delete) { act.dialogs.confirmClear() })

        val g4 = cardBox()
        g4.addView(cardHeader(L.t("dav_section")))
        g4.addView(settingRow(L.t("dav_url"), act.dialogs.davLabel(), iconRes = R.drawable.ui_cloud) { act.dialogs.askDav() })
        g4.addView(divider(56f))
        g4.addView(settingRow(L.t("dav_sync_now"), act.dialogs.lastSyncText(), iconRes = R.drawable.ui_sync) { act.dialogs.runSync() })

        val g3 = aboutCard()

        // 宽屏（≥840dp）：设置页排两列；超宽（≥1200dp）排三列，别让一行拉出 1600dp。
        // 左列是「怎么说 / 怎么记」，中列是「管理 / 同步」，右列是「关于」。
        // 手机与窄平板上仍是单列，顺序与以前完全一致。
        when {
            ctx.isWideWindow() -> {
                val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                val col1 = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                val col2 = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                val col3 = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                col1.addView(g1, act.lpw(top = 14f))
                col1.addView(g2, act.lpw(top = 12f))
                col2.addView(g0, act.lpw(top = 14f))
                col2.addView(g4, act.lpw(top = 12f))
                col3.addView(g3, act.lpw(top = 14f))
                row.addView(col1, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                    rightMargin = ctx.dp(Space.m)
                })
                row.addView(col2, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                    rightMargin = ctx.dp(Space.m)
                })
                row.addView(col3, LinearLayout.LayoutParams(0, WRAP, 1f))
                col.addView(row)
            }
            ctx.isExpandedWindow() -> {
                val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                val left = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                val right = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                left.addView(g1, act.lpw(top = 14f))
                left.addView(g2, act.lpw(top = 12f))
                right.addView(g0, act.lpw(top = 14f))
                right.addView(g4, act.lpw(top = 12f))
                right.addView(g3, act.lpw(top = 12f))
                row.addView(left, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                    rightMargin = ctx.dp(Space.m)
                })
                row.addView(right, LinearLayout.LayoutParams(0, WRAP, 1f))
                col.addView(row)
            }
            else -> {
                col.addView(g1, act.lpw(top = 14f))
                col.addView(g0, act.lpw(top = 12f))
                col.addView(g2, act.lpw(top = 12f))
                col.addView(g4, act.lpw(top = 12f))
                col.addView(g3, act.lpw(top = 12f))
            }
        }
        return sv
    }

    /**
     * 设置 → 关于：从「一张普通设置卡 + 两行列表项」改成有意图的品牌卡。
     *
     * M3E 的做法：大圆角容器（XL）承载品牌；版本号变成可长按的 tonal 胶囊（保留自检入口）；
     * Changelog / GitHub 收进同一排 tonal / outlined 按钮，不再把长 URL 当成一行设置值；
     * 下方只用一句「开源仓库 · 源码与版本发布」说明 GitHub 按钮是什么。
     */
    private fun aboutCard(): LinearLayout {
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainerHigh, Shape.XL)
            setPadding(ctx.dp(Space.xl), ctx.dp(Space.l), ctx.dp(Space.xl), ctx.dp(Space.l))
        }

        // 顶部：About 小标题 + 版本胶囊（长按版本仍跑 22 项真机自检）
        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(
            ctx.txt(L.t("about"), TypeRole.LabelMedium.size, c.primary, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        val versionText = "${L.t("version")} ${AppInfo.versionName(ctx)}"
        val versionPill = ctx.txt(versionText, TypeRole.LabelMedium.size, c.onSecondaryContainer, heavy = true).apply {
            background = ctx.roundBg(c.secondaryContainer, Shape.FULL)
            gravity = Gravity.CENTER
            setPadding(ctx.dp(Space.m), 0, ctx.dp(Space.m), 0)
            isClickable = true
            contentDescription = versionText
            setOnLongClickListener {
                SelfTest.run(store)
                act.toast(L.t("saved"))
                true
            }
        }
        top.addView(versionPill, LinearLayout.LayoutParams(WRAP, ctx.dp(Size.chip)))
        card.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))

        // 品牌行：真实 launcher 图标 + 应用名。不是又一个设置行，而是这张卡的视觉锚点。
        val brand = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        brand.addView(brandMark(), LinearLayout.LayoutParams(ctx.dp(Size.brandMark), ctx.dp(Size.brandMark)))
        brand.addView(
            ctx.txt(L.t("app_name"), TypeRole.TitleLarge.size, c.onSurface, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = ctx.dp(Space.m) }
        )
        card.addView(brand, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.m) })

        card.addView(
            ctx.txt(L.t("about_text"), TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                setLineSpacing(ctx.dpf(4f), 1f)
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.m) }
        )

        // 两个动作放在同一排 tonal / outlined 按钮里：同一层级、同一节奏；不再是一条裸 URL 行。
        val actions = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val changelog = with(Components) {
            ctx.m3Button(
                L.t("changelog"), Components.ButtonStyle.TONAL, c,
                iconRes = R.drawable.ui_history
            ) { act.dialogs.showChangelog() }
        }
        val github = with(Components) {
            ctx.m3Button(
                "GitHub", Components.ButtonStyle.OUTLINED, c,
                iconRes = R.drawable.ui_link
            ) { openGithub() }
        }
        github.contentDescription = "GitHub · $GITHUB_URL"
        actions.addView(changelog, LinearLayout.LayoutParams(0, ctx.dp(Size.button), 1f).apply {
            rightMargin = ctx.dp(Space.s)
        })
        actions.addView(github, LinearLayout.LayoutParams(0, ctx.dp(Size.button), 1f))
        card.addView(actions, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.l) })

        card.addView(
            ctx.txt(L.t("about_github_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.s) }
        )
        return card
    }

    /** 品牌图标块：复用 launcher 自适应图标，裁成大圆角方块（M3E 的 containment）。 */
    private fun brandMark(): FrameLayout {
        val mark = FrameLayout(ctx).apply {
            background = ctx.roundBg(c.primaryContainer, Shape.L)
            clipToOutline = true
        }
        mark.addView(
            ImageView(ctx).apply {
                setImageResource(R.mipmap.ic_launcher)
                scaleType = ImageView.ScaleType.CENTER_CROP
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            FrameLayout.LayoutParams(MATCH, MATCH)
        )
        return mark
    }

    /** GitHub 走系统浏览器；没有浏览器 / 启动失败时回落到 toast 完整地址，不崩。 */
    private fun openGithub() {
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_URL)))
        } catch (e: Exception) {
            act.toast(GITHUB_URL)
        }
    }

    /** 设置页「汇率」行右侧：`3 / 8` = 已登记币种数 / 外币总数。纯数字，不用翻译。 */
    private fun rateCountText(): String {
        val foreign = Currencies.ALL.filter { it.iso != store.baseCurrency }
        return "${foreign.count { store.rateOf(it.iso) != null }} / ${foreign.size}"
    }

    private fun cardBox(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = ctx.roundBg(c.surfaceContainer, Shape.L)
        setPadding(ctx.dp(Space.l), ctx.dp(Space.m), ctx.dp(Space.l), ctx.dp(Space.m))
    }

    /**
     * 卡片内的标题行：左沿与**行图标**对齐（卡内边距 16 + 行内边距 16），
     * 字号用 `TitleSmall`、颜色 `onSurfaceVariant`——跟首页「最近记录」那类区块标题一个口径。
     *
     * [trailing] 放右侧的次要信息（例如版本号）；[onTrailingLongClick] 挂长按手势。
     */
    private fun cardHeader(
        title: String,
        trailing: String = "",
        onTrailingLongClick: (() -> Unit)? = null
    ): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ctx.dp(Space.l), 0, ctx.dp(Space.l), ctx.dp(Space.s))
        }
        row.addView(
            ctx.txt(title, TypeRole.TitleSmall.size, c.onSurfaceVariant, true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        if (trailing.isNotEmpty()) {
            val v = ctx.txt(trailing, TypeRole.BodySmall.size, c.onSurfaceVariant)
            if (onTrailingLongClick != null) {
                v.isClickable = true
                v.setOnLongClickListener {
                    onTrailingLongClick()
                    true
                }
            }
            row.addView(v)
        }
        return row
    }

    /**
     * 分隔线。`insetDp` 传 56 时线正好从**文字列**开始（行内边距 16 + 图标 24 + 间距 16）。
     */
    private fun divider(insetDp: Float = 0f): View = View(ctx).apply {
        setBackgroundColor(withAlpha(c.outlineVariant, 0.6f))
    }.also {
        it.layoutParams = LinearLayout.LayoutParams(MATCH, ctx.dp(Size.hairline)).apply {
            topMargin = ctx.dp(Space.xxs)
            bottomMargin = ctx.dp(Space.xxs)
            marginStart = ctx.dp(insetDp)
        }
    }

    /** M3 列表项：标题 / 值 / 箭头，见 Components.m3ListItem。 */
    private fun settingRow(
        title: String,
        value: String = "",
        titleColor: Int? = null,
        iconRes: Int = 0,
        onClick: () -> Unit
    ): LinearLayout = with(Components) {
        ctx.m3ListItem(
            title = title,
            supporting = value,
            titleColor = titleColor ?: c.onSurface,
            supportingColor = c.onSurfaceVariant,
            c = c,
            leadingIcon = iconRes,
            trailingIcon = R.drawable.ic_chevron_right,
            supportAsValue = true,
            onClick = onClick
        )
    }
}
