package dev.m.coinbook

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.YearMonth
import kotlin.math.abs

    internal fun MainActivity.settingsPage(): View {
        val (sv, col) = pageScroll()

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
            ) { askLanguage() }
        )
        g1.addView(divider(56f))
        // 本位币：v13 起它是 meta 里的一行，不再是「换个符号」的开关。
        // 真切换要重算/折算历史（P3），这里先只读并说明
        g1.addView(
            settingRow(
                L.t("currency"),
                "${store.baseCurrency} · ${store.currency}",
                iconRes = R.drawable.ui_currency
            ) { askBaseCurrency() }
        )
        g1.addView(divider(56f))
        // 汇率表：这一行只说「登记了几个币种」，真正的表在二级页里（逐币种可改可清）
        g1.addView(
            settingRow(L.t("rate_label"), rateCountText(), iconRes = R.drawable.ui_rate) {
                showPage(8, PageAnim.SLIDE_FORWARD)
            }
        )
        g1.addView(divider(56f))
        g1.addView(
            settingRow(
                L.t("set_budget"),
                store.budgetTotalOf(month).let { if (it > 0) money(it / 100.0) else "—" },
                iconRes = R.drawable.ui_budget
            ) { askBudget() }
        )

        val g0 = cardBox()
        g0.addView(settingRow(L.t("accounts"), "", iconRes = R.drawable.ui_budget) { showPage(4) })
        g0.addView(divider(56f))
        g0.addView(
            settingRow(
                L.t("recurring"),
                store.rules().count { it.active }.let { if (it > 0) "$it" else "" },
                iconRes = R.drawable.ui_sync
            ) { showPage(6) }
        )
        g0.addView(divider(56f))
        g0.addView(settingRow(L.t("books"), store.book.displayName(), iconRes = R.drawable.ui_info) { askBooks() })

        val g2 = cardBox()
        g2.addView(settingRow(L.t("export"), "${store.live().size}", iconRes = R.drawable.ui_export) { exportCsv() })
        g2.addView(divider(56f))
        g2.addView(settingRow(L.t("import_csv"), "", iconRes = R.drawable.ui_import) { importCsv() })
        g2.addView(divider(56f))
        // 备份与恢复：快照只在本机，跟导出/导入不是一回事（那是搬数据，这是回滚）
        g2.addView(
            settingRow(L.t("backups"), store.backups().size.let { if (it > 0) "$it" else "" },
                iconRes = R.drawable.ui_history) { showPage(9, PageAnim.SLIDE_FORWARD) }
        )
        g2.addView(divider(56f))
        g2.addView(settingRow(L.t("clear"), "", c.error, iconRes = R.drawable.ui_delete) { confirmClear() })

        val g4 = cardBox()
        g4.addView(cardHeader(L.t("dav_section")))
        g4.addView(settingRow(L.t("dav_url"), davLabel(), iconRes = R.drawable.ui_cloud) { askDav() })
        g4.addView(divider(56f))
        g4.addView(settingRow(L.t("dav_sync_now"), lastSyncText(), iconRes = R.drawable.ui_sync) { runSync() })

        val g3 = cardBox()
        // 版本号挪到标题行右侧：原来卡在卡片底部，孤零零一行、跟谁都不成组。
        // 长按它跑真机自检（adb logcat -s CoinbookSelfTest），位置换了，手势不变。
        g3.addView(
            cardHeader(
                L.t("about"),
                trailing = "${L.t("version")} ${AppInfo.versionName(this)}",
                onTrailingLongClick = {
                    SelfTest.run(store)
                    toast(L.t("saved"))
                }
            )
        )
        g3.addView(
            txt(L.t("about_text"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                // 左沿与标题、行图标对齐（卡内边距之外再让 16dp），整张卡只有一条左沿；
                // 下沿不留白，交给下面那行的 topMargin——两段之间的呼吸要跟 WebDAV 卡的「标题→行」一致
                setPadding(dp(Space.l), 0, dp(Space.l), 0)
                setLineSpacing(dpf(4f), 1f)
            }
        )
        // 段落与下面这行之间不再画线：这里的线是「区块分隔」，而上下的行长着行间分隔线，
        // 同一张卡里两种线并存才显得杂。靠留白分组。
        g3.addView(
            settingRow(L.t("changelog"), "", iconRes = R.drawable.ui_history) { showChangelog() },
            lpw(top = Space.s)
        )

        // 宽屏（≥840dp）：设置页排两列；超宽（≥1200dp）排三列，别让一行拉出 1600dp。
        // 左列是「怎么说 / 怎么记」，中列是「管理 / 同步」，右列是「关于」。
        // 手机与窄平板上仍是单列，顺序与以前完全一致。
        when {
            isWideWindow() -> {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                val col1 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                val col2 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                val col3 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                col1.addView(g1, lpw(top = 14f))
                col1.addView(g2, lpw(top = 12f))
                col2.addView(g0, lpw(top = 14f))
                col2.addView(g4, lpw(top = 12f))
                col3.addView(g3, lpw(top = 14f))
                row.addView(col1, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                    rightMargin = dp(Space.m)
                })
                row.addView(col2, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                    rightMargin = dp(Space.m)
                })
                row.addView(col3, LinearLayout.LayoutParams(0, WRAP, 1f))
                col.addView(row)
            }
            isExpandedWindow() -> {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                val right = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                left.addView(g1, lpw(top = 14f))
                left.addView(g2, lpw(top = 12f))
                right.addView(g0, lpw(top = 14f))
                right.addView(g4, lpw(top = 12f))
                right.addView(g3, lpw(top = 12f))
                row.addView(left, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                    rightMargin = dp(Space.m)
                })
                row.addView(right, LinearLayout.LayoutParams(0, WRAP, 1f))
                col.addView(row)
            }
            else -> {
                col.addView(g1, lpw(top = 14f))
                col.addView(g0, lpw(top = 12f))
                col.addView(g2, lpw(top = 12f))
                col.addView(g4, lpw(top = 12f))
                col.addView(g3, lpw(top = 12f))
            }
        }
        return sv
    }

    internal fun MainActivity.cardBox(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundBg(c.surfaceContainer, Shape.L)
        setPadding(dp(Space.l), dp(Space.m), dp(Space.l), dp(Space.m))
    }

    /**
     * 卡片内的标题行：左沿与**行图标**对齐（卡内边距 16 + 行内边距 16），
     * 字号用 `TitleSmall`、颜色 `onSurfaceVariant`——跟首页「最近记录」那类区块标题一个口径。
     *
     * 之前设置页两种写法并存：WebDAV 用 LabelMedium(12sp) 灰、About 用 BodyMedium(14sp) 白，
     * 明明是同一种东西，看起来像两级不同的标题。
     *
     * [trailing] 放右侧的次要信息（例如版本号）；[onTrailingLongClick] 挂长按手势。
     */
    internal fun MainActivity.cardHeader(
        title: String,
        trailing: String = "",
        onTrailingLongClick: (() -> Unit)? = null
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Space.l), 0, dp(Space.l), dp(Space.s))
        }
        row.addView(
            txt(title, TypeRole.TitleSmall.size, c.onSurfaceVariant, true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        if (trailing.isNotEmpty()) {
            val v = txt(trailing, TypeRole.BodySmall.size, c.onSurfaceVariant)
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
     * 分隔线。`insetDp` 传 56 时线正好从**文字列**开始（行内边距 16 + 图标 24 + 间距 16）——
     * 之前传的是 36，线头扎在图标中间，看着像没对齐。
     */
    internal fun MainActivity.divider(insetDp: Float = 0f): View = View(this).apply {
        setBackgroundColor(withAlpha(c.outlineVariant, 0.6f))
    }.also {
        it.layoutParams = LinearLayout.LayoutParams(MATCH, dp(1f)).apply {
            topMargin = dp(Space.xxs)
            bottomMargin = dp(Space.xxs)
            marginStart = dp(insetDp)
        }
    }

    /** M3 列表项：标题 / 值 / 箭头，见 Components.m3ListItem。 */
    internal fun MainActivity.settingRow(
        title: String,
        value: String = "",
        titleColor: Int? = null,
        iconRes: Int = 0,
        onClick: () -> Unit
    ): LinearLayout = with(Components) {
        m3ListItem(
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
    // ---------------------------------------------------------------- editor
