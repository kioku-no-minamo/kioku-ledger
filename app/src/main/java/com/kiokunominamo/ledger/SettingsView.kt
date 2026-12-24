package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.app.Activity
import android.content.Intent
import android.graphics.drawable.InsetDrawable
import android.net.Uri
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout

/** 项目仓库地址（设置 → 关于 → GitHub）。 */
private const val GITHUB_URL = "https://github.com/kioku-no-minamo/kioku-ledger"

/**
 * 设置页（3.45 起是真正的页面类——原来是一组挂在 MainActivity 上的扩展函数）。
 *
 * 3.57 起按 M3E 重排列表：四个分组各有一个 primary 竖条 + TitleLarge 的分组标题，
 * 下面是 28dp `surfaceContainerLow` 分组托盘，托盘内每行是 16dp `surfaceContainerHigh`
 * 圆角分段，之间只留 2dp 间隙（没有通栏分隔线）；40dp tonal 图标井 + 标题 / 当前值 / 箭头。
 * 行按压走 fast spatial 弹簧（pressScale）和贴合圆角的 ripple。About 沿用同一套外部
 * section 标题，下方保持 28dp 品牌卡，版本胶囊作为标题行右侧的 trailing。
 *
 * 页面只负责把分组排出来；具体动作（语言 / 币种 / 预算 / 账本 / 备份 / 同步…）还是调宿主的
 * 对话框与导航入口（`act.askXxx()` / `act.showPage(...)`）。跨页状态 `month` 也仍由 Activity 持有。
 */
internal class SettingsPage(private val act: MainActivity) {

    private val ctx: Activity get() = act
    private val c get() = act.c
    private val store get() = act.store

    /** 页面内的 dp 快捷方式（同 ReportsPage）；下面组行 / 关于卡的尺寸都走它。 */
    private fun dp(v: Float): Int = ctx.dp(v)

    /**
     * 一行设置的全部内容：标题 / 右侧当前值 / 前置图标 / 是否危险操作 / 点击动作。
     * 颜色与形状不用每行重复传——由所在分组（primary / secondary / tertiary 三套 tonal 图标井）
     * 和 [settingRow] 统一决定；危险行（清空数据）单独用 error 色。
     */
    private class Setting(
        val title: String,
        val value: String,
        val iconRes: Int,
        val danger: Boolean = false,
        val enabled: Boolean = true,
        /** 读屏用的完整描述（含标题 / 值 / 状态）；null 时由行内文字自然合并。 */
        val a11y: String? = null,
        val onClick: () -> Unit
    )

    fun build(): View {
        val (sv, col) = act.pageScroll()

        // 偏好：外观 / 语言 / 本位币 / 汇率 / 预算。图标井用 primary 容器，和页面标题的 primary 竖条呼应。
        // 外观的四个选项（主题 / Dynamic Color / Color Mode / AMOLED）收在二级页 13。
        val g1 = settingsSection(
            L.t("settings_group_preferences"),
            settingsGroup(
                c.primaryContainer, c.onPrimaryContainer,
                Setting(
                    L.t("appearance_title"),
                    AppearancePage.summary(store),
                    R.drawable.ui_theme
                ) { act.showPage(AppearancePage.PAGE_ID, PageAnim.SLIDE_FORWARD) },
                Setting(
                    L.t("language"),
                    when (store.langPref) {
                        null -> L.t("lang_system")
                        "en" -> "English"
                        "ja" -> "日本語"
                        "es" -> "Español"
                        "la" -> "Latina"
                        else -> "中文"
                    },
                    R.drawable.ui_language
                ) { act.dialogs.askLanguage() },
                // 本位币：v13 起它是 meta 里的一行，不再是「换个符号」的开关。
                // 真切换要重算/折算历史（P3），这里先只读并说明
                Setting(
                    L.t("currency"),
                    "${store.baseCurrency} · ${store.currency}",
                    R.drawable.ui_currency
                ) { act.dialogs.askBaseCurrency() },
                // 汇率表：这一行只说「登记了几个币种」，真正的表在二级页里（逐币种可改可清）
                Setting(
                    L.t("rate_label"), rateCountText(), R.drawable.ui_rate,
                    a11y = rateA11yText()
                ) {
                    act.showPage(8, PageAnim.SLIDE_FORWARD)
                },
                Setting(
                    L.t("set_budget"),
                    store.budgetTotalOf(act.month).let { if (it > 0) act.money(it / 100.0) else "—" },
                    R.drawable.ui_budget
                ) { act.dialogs.askBudget() }
            )
        )

        // 账本管理：账户与科目 / 周期记账 / 账本。secondary 容器负责「管理」这一档。
        val g0 = settingsSection(
            L.t("settings_group_ledger"),
            settingsGroup(
                c.secondaryContainer, c.onSecondaryContainer,
                Setting(L.t("accounts"), "", R.drawable.ui_accounts) { act.showPage(4) },
                Setting(
                    L.t("recurring"),
                    store.rules().count { it.active }.let { if (it > 0) "$it" else "" },
                    R.drawable.ui_recurring
                ) { act.showPage(6) },
                Setting(L.t("books"), store.book.displayName(), R.drawable.ui_books) {
                    act.dialogs.askBooks()
                }
            )
        )

        // 数据：导出 / 导入 / 备份与恢复 / 清空数据。tertiary 容器是「数据」的色；最后一行转 error。
        val g2 = settingsSection(
            L.t("settings_group_data"),
            settingsGroup(
                c.tertiaryContainer, c.onTertiaryContainer,
                Setting(
                    L.t("export"), "${store.live().size} · ${L.t("scope_live_vouchers")}",
                    R.drawable.ui_export
                ) {
                    act.dialogs.exportChooser()
                },
                Setting(L.t("import_csv"), "", R.drawable.ui_import) {
            act.importSession = null
            act.aiImportSession = null
            act.showPage(ImportPage.PAGE_ID, PageAnim.SLIDE_FORWARD)
                },
                // 备份与恢复：快照只在本机，跟导出/导入不是一回事（那是搬数据，这是回滚）
                Setting(
                    L.t("backups"),
                    store.backups().size.let { if (it > 0) "$it" else "" },
                    R.drawable.ui_backups
                ) { act.showPage(9, PageAnim.SLIDE_FORWARD) },
                Setting(L.t("clear"), "", R.drawable.ui_delete_forever, danger = true) {
                    act.dialogs.confirmClear()
                }
            )
        )

        // WebDAV 同步：沿用原来的「服务器地址 / 立即同步」两行和 dav_section 标题。
        val g4 = settingsSection(
            L.t("dav_section"),
            settingsGroup(
                c.primaryContainer, c.onPrimaryContainer,
                Setting(L.t("dav_url"), act.dialogs.davLabel(), R.drawable.ui_cloud) {
                    act.dialogs.askDav()
                },
                Setting(
                    L.t("dav_sync_now"), act.dialogs.lastSyncText(), R.drawable.ui_sync,
                    enabled = store.davUrl.isNotBlank(),
                    a11y = String.format(
                        L.t(if (store.davUrl.isNotBlank()) "a11y_sync_last" else "a11y_sync_disabled"),
                        act.dialogs.lastSyncText()
                    )
                ) {
                    act.dialogs.runSync()
                }
            )
        )

        val g3 = aboutSection()

        // 宽屏（≥840dp）：设置页排两列；超宽（≥1200dp）排三列，别让一行拉出 1600dp。
        // 左列是「怎么说 / 怎么记」，中列是「管理 / 同步」，右列是「关于」。
        // 手机与窄平板上仍是单列，顺序与以前完全一致。
        when {
            ctx.isWideWindow() -> {
                val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                val col1 = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                val col2 = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                val col3 = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                col1.addView(g1, act.lpw(top = Space.m))
                col1.addView(g2, act.lpw(top = Space.xxl))
                col2.addView(g0, act.lpw(top = Space.m))
                col2.addView(g4, act.lpw(top = Space.xxl))
                col3.addView(g3, act.lpw(top = Space.m))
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
                left.addView(g1, act.lpw(top = Space.m))
                left.addView(g2, act.lpw(top = Space.xxl))
                right.addView(g0, act.lpw(top = Space.m))
                right.addView(g4, act.lpw(top = Space.xxl))
                right.addView(g3, act.lpw(top = Space.xxl))
                row.addView(left, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                    rightMargin = ctx.dp(Space.m)
                })
                row.addView(right, LinearLayout.LayoutParams(0, WRAP, 1f))
                col.addView(row)
            }
            else -> {
                col.addView(g1, act.lpw(top = Space.m))
                col.addView(g0, act.lpw(top = Space.xxl))
                col.addView(g2, act.lpw(top = Space.xxl))
                col.addView(g4, act.lpw(top = Space.xxl))
                col.addView(g3, act.lpw(top = Space.xxl))
            }
        }
        return sv
    }

    // ---------------------------------------------------------------- 分组 / 行

    /**
     * M3E editorial 分组：共享 [Components.m3SectionHeader]（primary 竖条 + TitleLarge 强调），
     * 下方 12dp 接 28dp 的列表组。组与组之间由调用方给 24–32dp（这里是 [Space.xxl]）。
     */
    private fun settingsSection(
        title: String,
        group: LinearLayout,
        trailingView: View? = null
    ): LinearLayout {
        val section = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val header = with(Components) { ctx.m3SectionHeader(title, "", c) }
        if (trailingView != null) {
            header.addView(
                trailingView,
                LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = ctx.dp(Space.s) }
            )
        }
        section.addView(
            header,
            LinearLayout.LayoutParams(MATCH, WRAP)
        )
        section.addView(group, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = ctx.dp(Space.m)
        })
        return section
    }

    /**
     * M3E 分段列表组：28dp `surfaceContainerLow` 托盘（8dp 内衬）+ 16dp `surfaceContainerHigh` 行，
     * 行间 2dp 间隙。既没有通栏底色 + divider，也不是四张各自为政的 16dp 卡。
     *
     * [wellColor] / [iconColor] 给这一组的 40dp tonal 图标井定色：偏好 primary、账本 secondary、
     * 数据 tertiary、WebDAV primary；清空数据行单独走 error（见 [settingRow]）。
     */
    private fun settingsGroup(
        wellColor: Int,
        iconColor: Int,
        vararg items: Setting
    ): LinearLayout {
        val group = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainerLow, Shape.XL)
            setPadding(ctx.dp(Space.s), ctx.dp(Space.s), ctx.dp(Space.s), ctx.dp(Space.s))
        }
        items.forEachIndexed { index, item ->
            group.addView(
                settingRow(item, wellColor, iconColor),
                LinearLayout.LayoutParams(MATCH, WRAP).apply {
                    if (index > 0) topMargin = ctx.dp(Space.xxs)
                }
            )
        }
        return group
    }

    /**
     * 一行分段设置：surfaceContainerHigh + 16dp 四角圆角；40dp 圆形 tonal 图标井；
     * 标题 BodyLarge / 500，当前值 BodyMedium onSurfaceVariant，尾部 18dp 箭头。
     * 行高 ≥56dp（图标井上下各 8dp 内衬），整行可点。
     *
     * 按压：ripple 用和行一致的 16dp 圆角（clipToOutline 裁掉方角），叠加很轻的 fast spatial
     * 弹簧收缩（0.985——在 2dp 间隙里也只晃一点点）。[Setting.danger] 行（清空数据）整行保留
     * error 强调色：errorContainer 图标井 + error 图标 / 标题 / 箭头。
     */
    private fun settingRow(item: Setting, wellColor: Int, iconColor: Int): LinearLayout {
        val fg = if (item.danger) c.error else c.onSurface
        val enabled = item.enabled
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.listRowMin)
            setPadding(dp(Space.l), dp(Space.s), dp(Space.l), dp(Space.s))
            background = if (enabled) {
                ctx.rippleBg(
                    c.surfaceContainerHigh,
                    Shape.L,
                    withAlpha(if (item.danger) c.error else c.onSurface, StateLayer.PRESSED)
                )
            } else {
                ctx.roundBg(c.surfaceContainerHigh, Shape.L)
            }
            clipToOutline = true
            isClickable = enabled
            isEnabled = enabled
            if (enabled) {
                setOnClickListener { item.onClick() }
                with(Components) { pressScale(0.985f) }
            }
            if (item.a11y != null) contentDescription = item.a11y
            alpha = if (enabled) 1f else 0.62f
        }

        val well = FrameLayout(ctx).apply {
            background = ctx.roundBg(if (item.danger) c.errorContainer else wellColor, Shape.FULL)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        well.addView(
            ImageView(ctx).apply {
                setImageResource(item.iconRes)
                setColorFilter(if (item.danger) c.error else iconColor)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            FrameLayout.LayoutParams(dp(Size.icon), dp(Size.icon), Gravity.CENTER)
        )
        row.addView(well, LinearLayout.LayoutParams(dp(Size.avatar), dp(Size.avatar)).apply {
            rightMargin = dp(Space.m)
        })

        row.addView(
            ctx.txt(item.title, TypeRole.BodyLarge.size, fg, medium = true).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )

        if (item.value.isNotEmpty()) {
            row.addView(
                ctx.txt(item.value, TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                    // 值最多占 132dp，别把标题挤成一条竖线；长 URL / 长账本名允许折成两行，
                    // 完整内容仍保留（此前 davLabel() 特意保留域名 + 文件尾）。
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    maxWidth = dp(Size.avatar * 3 + Space.m)
                    gravity = Gravity.END or Gravity.CENTER_VERTICAL
                },
                LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(Space.s) }
            )
        }

        row.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.ic_chevron_right)
                setColorFilter(if (item.danger) c.error else c.onSurfaceVariant)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall)).apply {
                leftMargin = dp(Space.xs)
            }
        )
        return row
    }

    // ---------------------------------------------------------------- 关于

    /**
     * 设置 → 关于：与其它设置区块共用外部 section 标题（primary 竖条 + TitleLarge），
     * 下方承载有意图的品牌卡。版本胶囊是标题行的 trailing，长按仍保留自检入口。
     *
     * M3E 的做法：大圆角容器（XL）承载品牌；版本号变成可长按的 tonal 胶囊（保留自检入口）；
     * Changelog / GitHub 收进同一排 tonal / outlined 按钮，不再把长 URL 当成一行设置值；
     * 下方只用一句「开源 · MIT 许可」说明 GitHub 按钮是什么。
     *
     * 3.57 的打磨：胶囊视觉高度保持 32dp（InsetDrawable 把胶囊底色上下各缩 8dp），
     * 但 View 本身是 48dp 高、直接挂长按自检——触摸目标达到 M3 下限，文本节点也还是
     * 「版本 x.y」本身（uiautomator / TalkBack 都能直接找到）。其余结构、品牌标记、
     * 署名与所有文案保持原样。
     */
    private fun aboutSection(): LinearLayout {
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainerHigh, Shape.XL)
            setPadding(ctx.dp(Space.xl), ctx.dp(Space.l), ctx.dp(Space.xl), ctx.dp(Space.l))
        }

        // 品牌行：动态色的 Kioku Drop 标记 + 应用名 + GitHub / 水面署名。
        // 不再把 launcher 位图嵌在设置卡里——品牌标记应该跟随当前动态主题色。
        val brand = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        brand.addView(brandMark(), LinearLayout.LayoutParams(ctx.dp(Size.brandMark), ctx.dp(Size.brandMark)))
        val names = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        names.addView(
            ctx.txt(L.t("app_name"), TypeRole.TitleLarge.size, c.onSurface, heavy = true)
        )
        names.addView(
            // 品牌日文署名用专门的 Mincho 子集（只含「記憶の水面」5 字）；拉丁前缀仍走 Roboto。
            // 之前中文 / 英文界面用 Noto Sans SC 子集，而它没有「記 / 憶」→ 这两个字掉到
            // ROM 系统字体，与「の水面」混出三套字形；3.90 用独立子集彻底避免 fallback。
            ctx.txt(
                styledSubstring(L.t("about_credit"), AppInfo.BRAND_JP, Font.mincho(ctx)),
                TypeRole.LabelMedium.size, c.primary, heavy = true
            ),
            LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = ctx.dp(Space.xxs) }
        )
        brand.addView(
            names,
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = ctx.dp(Space.m) }
        )
        card.addView(brand, LinearLayout.LayoutParams(MATCH, WRAP))

        card.addView(
            ctx.txt(L.t("about_text"), TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                setLineSpacing(ctx.dpf(Space.xs), 1f)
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
                "GitHub", Components.ButtonStyle.TONAL, c,
                iconRes = R.drawable.ui_open_in_new
            ) { openGithub() }
        }
        github.contentDescription = "GitHub · $GITHUB_URL"
        actions.addView(changelog, LinearLayout.LayoutParams(0, ctx.dp(Size.button), 1f).apply {
            rightMargin = ctx.dp(Space.s)
        })
        actions.addView(github, LinearLayout.LayoutParams(0, ctx.dp(Size.button), 1f))
        card.addView(actions, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.l) })

        // 底部 caption：保留「开源 · MIT 许可」语义，同时是可点的「开源许可」入口。
        // 透明 ripple 胶囊 + 48dp 目标 + 小箭头；点开 act.dialogs.showLicenses() 的 raw notices。
        val licensesLabel = L.t("licenses")
        val caption = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.touchMin)
            setPadding(dp(Space.l), 0, dp(Space.m), 0)
            background = ctx.rippleBg(0x00000000, Shape.FULL, withAlpha(c.primary, StateLayer.PRESSED))
            clipToOutline = true
            isClickable = true
            contentDescription = licensesLabel
            setOnClickListener { act.dialogs.showLicenses() }
        }
        caption.addView(
            ctx.txt(
                L.t("about_github_hint") + " · " + licensesLabel,
                TypeRole.BodySmall.size, c.onSurfaceVariant
            ),
            LinearLayout.LayoutParams(WRAP, WRAP)
        )
        caption.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.ic_chevron_right)
                setColorFilter(c.primary)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall)).apply {
                leftMargin = dp(Space.xs)
            }
        )
        card.addView(caption, LinearLayout.LayoutParams(WRAP, WRAP).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(Space.s)
        })
        return settingsSection(L.t("about"), card, aboutVersionPill())
    }

    /** About 标题行 trailing：版本胶囊；长按仍跑 22 项真机自检。 */
    private fun aboutVersionPill(): View {
        val versionText = "${L.t("version")} ${AppInfo.versionName(ctx)}"
        return ctx.txt(versionText, TypeRole.LabelMedium.size, c.onSecondaryContainer, heavy = true).apply {
            // 48dp 触摸靶 + 32dp 视觉胶囊：底色上下各 inset 8dp，文字仍在 48dp 里居中。
            background = InsetDrawable(
                ctx.roundBg(c.secondaryContainer, Shape.FULL),
                0, ctx.dp(Space.s), 0, ctx.dp(Space.s)
            )
            gravity = Gravity.CENTER
            setPadding(ctx.dp(Space.m), 0, ctx.dp(Space.m), 0)
            minimumHeight = ctx.dp(Size.touchMin)
            maxLines = 1
            isClickable = true
            contentDescription = versionText
            setOnLongClickListener {
                SelfTest.run(store)
                act.toast(L.t("saved"))
                true
            }
        }
    }

    /** 品牌标记：primaryContainer 圆 + tint 的 Kioku Drop（bead + 两圈涟漪）；跟随动态色。 */
    private fun brandMark(): FrameLayout {
        val mark = FrameLayout(ctx).apply {
            background = ctx.roundBg(c.primaryContainer, Shape.FULL)
            clipToOutline = true
        }
        mark.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.brand_kioku_mark)
                setColorFilter(c.onPrimaryContainer)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            FrameLayout.LayoutParams(ctx.dp(Size.icon + Space.m), ctx.dp(Size.icon + Space.m), Gravity.CENTER)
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

    private fun rateA11yText(): String {
        val foreign = Currencies.ALL.filter { it.iso != store.baseCurrency }
        return String.format(
            L.t("a11y_rate_count"),
            foreign.count { store.rateOf(it.iso) != null },
            foreign.size
        )
    }
}
