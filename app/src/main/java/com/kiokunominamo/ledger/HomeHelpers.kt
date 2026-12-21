package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.content.Context
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 首页 / 统计页共用的小件。
 *
 * - [monthSwitcher]：M3E tonal 月份条（Home 带筛选圆钮，Stats 只换月）；
 * - [iconButton]：图标按钮（尺寸由调用方的 LayoutParams 决定，Home 用 48dp）；
 * - [emptyCard]：带 Kioku Drop 水印的空状态卡；
 * - [autoAmountTxt]：首页 hero / 详情 / 行金额共用的自动缩字金额。
 */

/**
 * M3E 月份条：56dp 高、FULL 胶囊、surfaceContainerHigh 的 tonal field。
 * 左右箭头各占 48dp 触控目标；月份标题用 TitleMedium emphasized 居中。
 * [showFilter] 时右侧再给一个 56dp 的筛选圆钮（有筛选时 secondaryContainer + onSecondaryContainer），
 * 与月份条同一行但各自有独立的 48dp+ 触控目标。
 *
 * 换月要丢掉「某一天」——日号只对当前这个月有意义，留着会变成「下个月 6 日」的隐身筛选。
 */
internal fun MainActivity.monthSwitcher(showFilter: Boolean = false): LinearLayout {
    fun go(delta: Long) {
        month = month.plusMonths(delta)
        if (dimFilters.any { it.day != null }) dimFilters = dimFilters.filterNot { it.day != null }
        showPage(page)
    }

    val slot = dp(Size.touchMin)
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val bar = FrameLayout(this).apply {
        background = roundBg(c.surfaceContainerHigh, Shape.FULL)
        setPadding(dp(Space.xs), dp(Space.xs), dp(Space.xs), dp(Space.xs))
        minimumHeight = dp(Size.textField)
    }
    // 文本区左右各让出「箭头 48dp + 容器内边距 4dp」，长月名也不会压到箭头上。
    val labelInset = dp(Size.touchMin + Space.xs)
    val label = txt(L.monthLabel(month), TypeRole.TitleMedium.size, c.onSurface, heavy = true).apply {
        gravity = Gravity.CENTER
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setPadding(labelInset, 0, labelInset, 0)
    }
    bar.addView(
        iconButton(R.drawable.ic_chevron_left) { go(-1) }.apply {
            // 没有 prev/next 的 i18n key：用目标月份做 contentDescription（四语都本地化），读屏能听懂去哪个月。
            contentDescription = L.monthLabel(month.minusMonths(1))
        },
        FrameLayout.LayoutParams(slot, slot, Gravity.START or Gravity.CENTER_VERTICAL)
    )
    bar.addView(label, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER))
    bar.addView(
        iconButton(R.drawable.ic_chevron_right) { go(1) }.apply {
            contentDescription = L.monthLabel(month.plusMonths(1))
        },
        FrameLayout.LayoutParams(slot, slot, Gravity.END or Gravity.CENTER_VERTICAL)
    )
    row.addView(bar, LinearLayout.LayoutParams(0, WRAP, 1f))

    if (showFilter) {
        val active = dimFilters.isNotEmpty()
        val fg = if (active) c.onSecondaryContainer else c.onSurfaceVariant
        val fill = if (active) c.secondaryContainer else c.surfaceContainerHigh
        row.addView(
            iconButton(R.drawable.ic_filter, tint = fg) { openSearchPage() }.apply {
                background = rippleBg(fill, Shape.FULL, withAlpha(fg, StateLayer.PRESSED))
                contentDescription = L.t("filter_title")
            },
            LinearLayout.LayoutParams(dp(Size.heroOrb), dp(Size.heroOrb)).apply {
                leftMargin = dp(Space.s)
            }
        )
    }
    return row
}

/**
 * 图标按钮：24dp 图标 + 40dp 最小容器（padding 8）。调用方给 48dp LayoutParams 时，
 * 图标仍居中、ripple 撑满触控区；按压回弹走 fast spatial 弹簧。
 */
internal fun MainActivity.iconButton(res: Int, tint: Int = c.onSurface, action: () -> Unit): ImageView =
    ImageView(this).apply {
        setImageResource(res)
        setColorFilter(tint)
        val p = dp((Size.iconButton - Size.icon) / 2f)
        setPadding(p, p, p, p)
        background = rippleBg(0x00000000, Shape.FULL, withAlpha(c.onSurface, StateLayer.PRESSED))
        isClickable = true
        setOnClickListener { action() }
        with(Components) { pressScale(0.94f) }
    }

/** 卡片 / 统计内的小号分组标签（StatsView 仍在用；Home 的区块标题走 m3SectionHeader）。 */
internal fun MainActivity.sectionLabel(s: String): TextView =
    txt(s, TypeRole.LabelMedium.size, c.onSurfaceVariant, true)

/**
 * 空状态卡：surfaceContainerLow + 28dp 圆角 + Kioku Drop 水印（onSurfaceVariant、低透明度）。
 * 文案按换行拆成 TitleMedium 标题 + BodyMedium 说明；只有一行时也按标题呈现。
 */
internal fun MainActivity.emptyCard(msg: String): LinearLayout {
    val v = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = roundBg(c.surfaceContainerLow, Shape.XL)
        setPadding(dp(Space.l), dp(Space.xl), dp(Space.l), dp(Space.xl))
    }
    v.addView(
        ImageView(this).apply {
            setImageResource(R.drawable.brand_kioku_mark)
            setColorFilter(withAlpha(c.onSurfaceVariant, 0.30f))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        },
        LinearLayout.LayoutParams(dp(Size.brandMark), dp(Size.brandMark)).apply {
            bottomMargin = dp(Space.m)
        }
    )
    val lines = msg.split("\n", limit = 2)
    v.addView(
        txt(lines.first(), TypeRole.TitleMedium.size, c.onSurface, heavy = true).apply {
            gravity = Gravity.CENTER
        }
    )
    val support = lines.getOrNull(1)?.takeIf { it.isNotBlank() }
    if (support != null) {
        v.addView(
            txt(support, TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(Space.xs), 0, 0)
            }
        )
    }
    return v
}

/**
 * 自动缩字的强调金额：单行、上限走 M3 typography role，窄屏 / 大金额时缩到 [minSp]。
 * 与 ReportsPage.autoAmount 同一做法（API 26 原生 autoSize），但做成 Context 扩展供
 * 首页 hero、列表行与详情共用。`heavy = true` 表示 emphasized 字重。
 */
internal fun Context.autoAmountTxt(
    text: String,
    role: TypeRole,
    minSp: Float,
    color: Int
): TextView {
    val tv = txt(text, role.size, color, heavy = true)
    tv.maxLines = 1
    tv.ellipsize = TextUtils.TruncateAt.END
    val lo = minSp.toInt().coerceAtLeast(1)
    val hi = role.size.toInt().coerceAtLeast(lo)
    tv.setAutoSizeTextTypeUniformWithPresetSizes((lo..hi).toList().toIntArray(), TypedValue.COMPLEX_UNIT_SP)
    return tv
}
