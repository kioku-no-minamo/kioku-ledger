package com.kiokunominamo.ledger

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * M3 组件工厂。
 *
 * 为什么不直接在页面里拼：组件在 M3 里是**有明确形态的**（尺寸、圆角、内边距、状态、
 * 图标位），散在页面代码里拼就会出现「这次 14dp、下次 12dp、这个页面没有勾选图标」的情况，
 * 整体看着像 M3 却不成体系。所有组件从这里出，改一处即全局一致。
 */
object Components {

    /**
     * M3 Filter chip / Input chip：高 32dp、圆角 8dp、内边距 8/16、labelLarge。
     *
     * - `selected = true`：底色 secondaryContainer、无描边、label 用 onSecondaryContainer
     * - `selected = false`：透明底 + 1dp outline 描边
     * - 未选中时可显示前置勾选图标（18dp），选中时显示关闭图标（18dp）
     */
    fun Context.m3InputChip(
        label: String,
        selected: Boolean,
        onBody: () -> Unit,
        onClose: (() -> Unit)? = null,
        c: Colors
    ): LinearLayout {
        val chip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.chip)
            setPadding(dp(Space.m), 0, dp(if (onClose != null) 8f else 16f), 0)
            background = if (selected) {
                rippleBg(
                    c.secondaryContainer,
                    Shape.S,
                    withAlpha(c.onSecondaryContainer, StateLayer.PRESSED)
                )
            } else {
                rippleOutlineBg(
                    Shape.S,
                    withAlpha(c.onSurface, StateLayer.PRESSED),
                    c.outlineVariant
                )
            }
            isClickable = true
            setOnClickListener { onBody() }
        }
        val tint = if (selected) c.onSecondaryContainer else c.onSurfaceVariant

        // 选中态：M3 的 filter chip 会在前置位显示一个勾
        if (selected) {
            chip.addView(
                ImageView(this).apply {
                    setImageResource(R.drawable.ic_check)
                    setColorFilter(tint)
                },
                LinearLayout.LayoutParams(dp(Size.chipIcon), dp(Size.chipIcon)).apply {
                    rightMargin = dp(Space.s)
                }
            )
        }
        chip.addView(
            txt(label, TypeRole.LabelLarge.size, tint, true),
            LinearLayout.LayoutParams(WRAP, WRAP)
        )
        if (onClose != null) {
            // M3 用 18dp 的关闭图标；项目里没有 ic_close，用文字 ✕ 但按图标尺寸摆放
            chip.addView(
                txt("✕", TypeRole.BodyLarge.size, tint, true).apply {
                    gravity = Gravity.CENTER
                    isClickable = true
                    setPadding(dp(Space.s), 0, dp(Space.xs), 0)
                    setOnClickListener { onClose() }
                }
            )
        }
        return chip
    }

    /**
     * M3 Assist chip：高 32dp、圆角 8dp、1dp 描边、前置 18dp 图标、labelLarge。
     * 用在卡片里的次要动作（如「设置月度预算」）。
     */
    fun Context.m3AssistChip(
        label: String,
        iconRes: Int?,
        c: Colors,
        contentColor: Int,
        onClick: () -> Unit
    ): LinearLayout {
        val chip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.chip)
            setPadding(dp(Space.m), 0, dp(Space.l), 0)
            background = rippleOutlineBg(
                Shape.S,
                withAlpha(contentColor, StateLayer.PRESSED),
                withAlpha(contentColor, 0.35f)
            )
            isClickable = true
            setOnClickListener { onClick() }
        }
        if (iconRes != null) {
            chip.addView(
                ImageView(this).apply {
                    setImageResource(iconRes)
                    setColorFilter(contentColor)
                },
                LinearLayout.LayoutParams(dp(Size.chipIcon), dp(Size.chipIcon)).apply {
                    rightMargin = dp(Space.s)
                }
            )
        }
        chip.addView(txt(label, TypeRole.LabelLarge.size, contentColor, true))
        return chip
    }

    /**
     * M3 列表项（list item）：最小高 56dp、水平内边距 16dp、前置图标 24dp 且与文字间隔 16dp，
     * 标题 bodyLarge(16)、支持文字 bodyMedium(14)、尾部图标/箭头 24dp。
     *
     * 设置页、账户页这类「标题 + 值 + 箭头」的行全部走这里，避免每处自己调 22dp/14dp 这类数字。
     */
    fun Context.m3ListItem(
        title: String,
        supporting: String = "",
        titleColor: Int,
        supportingColor: Int,
        c: Colors,
        leadingIcon: Int = 0,
        trailingIcon: Int = 0,
        supportAsValue: Boolean = false,
        onClick: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.listRowMin)
            setPadding(dp(Space.l), dp(Size.listRowVertical), dp(Space.l), dp(Size.listRowVertical))
            background = rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { onClick() }
        }
        if (leadingIcon != 0) {
            row.addView(
                ImageView(this).apply {
                    setImageResource(leadingIcon)
                    setColorFilter(c.onSurfaceVariant)
                },
                LinearLayout.LayoutParams(dp(Size.icon), dp(Size.icon)).apply {
                    rightMargin = dp(Space.l)
                }
            )
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        titleCol.addView(txt(title, TypeRole.BodyLarge.size, titleColor))
        if (supporting.isNotEmpty() && !supportAsValue) {
            titleCol.addView(
                txt(supporting, TypeRole.BodyMedium.size, supportingColor).apply {
                    setPadding(0, dp(Space.xxs), 0, 0)
                }
            )
        }
        row.addView(titleCol, LinearLayout.LayoutParams(0, WRAP, 1f))
        if (supportAsValue && supporting.isNotEmpty()) {
            row.addView(
                txt(supporting, TypeRole.BodyMedium.size, supportingColor).apply {
                    setPadding(dp(Space.s), 0, dp(Space.xs), 0)
                }
            )
        }
        if (trailingIcon != 0) {
            row.addView(
                ImageView(this).apply {
                    setImageResource(trailingIcon)
                    setColorFilter(c.onSurfaceVariant)
                },
                LinearLayout.LayoutParams(dp(Size.icon), dp(Size.icon)).apply {
                    leftMargin = dp(Space.xs)
                }
            )
        }
        return row
    }

    /**
     * 统一的按下反馈：M3 里 ripple 是默认状态层，而 FAB / 图标按钮这类自绘容器
     * 还需要一点点缩放才有「按下去了」的感觉。参数走 MotionSpec，别在页面里另写一套。
     */
    fun View.pressScale(pressed: Float = 0.94f) {
        setOnTouchListener { view, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN ->
                    view.animate().scaleX(pressed).scaleY(pressed)
                        .setDuration(android.view.ViewConfiguration.getTapTimeout() / 2L)
                        .setInterpolator(Motion.standardAccelerate).start()

                android.view.MotionEvent.ACTION_UP,
                android.view.MotionEvent.ACTION_CANCEL ->
                    view.animate().scaleX(1f).scaleY(1f)
                        .setDuration(MotionSpec.expressiveMs(view.context))
                        .setInterpolator(MotionSpec.expressive).start()
            }
            false
        }
    }

    /**
     * M3 区块标题（section header）：titleSmall 14sp/500 + onSurfaceVariant，
     * 右侧可带计数/汇总（bodyMedium）。页面里的「最近记录 227」「昨天 -¥136.22」都用它。
     */
    fun Context.m3SectionHeader(
        title: String,
        trailing: String,
        c: Colors,
        leadingAction: (() -> Unit)? = null
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(
            txt(title, TypeRole.TitleSmall.size, c.onSurfaceVariant, true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        if (trailing.isNotEmpty()) {
            row.addView(txt(trailing, TypeRole.BodyMedium.size, c.onSurfaceVariant))
        }
        if (leadingAction != null) {
            row.isClickable = true
            row.setOnClickListener { leadingAction() }
        }
        return row
    }

    /**
     * 状态气泡：列表行里标注凭证级属性（退款 / 折扣）。
     *
     * 24dp 高、FULL 圆角、LabelSmall、容器色 + 对应 on 色；**不可点**，所以不给
     * ripple / 状态层——它是标注，不是按钮。
     */
    fun Context.m3StatusPill(label: String, container: Int, on: Int): TextView =
        txt(label, TypeRole.LabelSmall.size, on, medium = true).apply {
            gravity = Gravity.CENTER
            background = roundBg(container, Shape.FULL)
            setPadding(dp(Space.s), 0, dp(Space.s), 0)
            minHeight = dp(Size.pill)
            includeFontPadding = false
        }

    /**
     * M3 Segmented button：容器高 40dp、FULL 圆角、1dp outline 描边；
     * 选中段填 secondaryContainer，并在文字前显示 18dp 勾选图标。
     * 段之间不画分隔线——靠「选中段圆角收在外侧、其余为直角」表达分界（与编辑器里的三段控件一致）。
     */
    fun Context.m3SegmentedButton(
        labels: List<String>,
        selected: Int,
        c: Colors,
        onPick: (Int) -> Unit
    ): LinearLayout {
        val r = (Size.button / 2f)
        val seg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rippleOutlineBg(
                Shape.FULL,
                withAlpha(c.onSurface, StateLayer.PRESSED),
                c.outlineVariant
            )
        }
        for (i in labels.indices) {
            val on = i == selected
            val radii = floatArrayOf(
                if (i == 0) r else 0f,
                if (i == labels.lastIndex) r else 0f,
                if (i == labels.lastIndex) r else 0f,
                if (i == 0) r else 0f
            )
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                background = if (on) roundBgCorners(c.secondaryContainer, radii) else null
                isClickable = true
                setOnClickListener { onPick(i) }
            }
            if (on) {
                cell.addView(
                    ImageView(this).apply {
                        setImageResource(R.drawable.ic_check)
                        setColorFilter(c.onSecondaryContainer)
                    },
                    LinearLayout.LayoutParams(dp(Size.chipIcon), dp(Size.chipIcon)).apply {
                        rightMargin = dp(Space.s)
                    }
                )
            }
            cell.addView(
                txt(
                    labels[i],
                    TypeRole.LabelLarge.size,
                    if (on) c.onSecondaryContainer else c.onSurface,
                    true
                )
            )
            seg.addView(cell, LinearLayout.LayoutParams(0, dp(Size.button), 1f))
        }
        return seg
    }

    /** 按钮样式：M3 的五种变体里本项目用得上的四种。 */
    enum class ButtonStyle { FILLED, TONAL, OUTLINED, TEXT }

    /**
     * M3 按钮：高 40dp、圆角 FULL、labelLarge、图标 18dp 且与文字间距 8dp。
     * 水平内边距：有图标 16dp，纯文字 24dp。
     */
    fun Context.m3Button(
        label: String,
        style: ButtonStyle,
        c: Colors,
        iconRes: Int? = null,
        onPrimary: Boolean = false,
        onClick: () -> Unit
    ): LinearLayout {
        val (bg, fg) = when (style) {
            ButtonStyle.FILLED -> c.primary to c.onPrimary
            ButtonStyle.TONAL -> c.secondaryContainer to c.onSecondaryContainer
            ButtonStyle.OUTLINED -> Color.TRANSPARENT to (if (onPrimary) c.onPrimary else c.primary)
            ButtonStyle.TEXT -> Color.TRANSPARENT to (if (onPrimary) c.onPrimary else c.primary)
        }
        val btn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            minimumHeight = dp(Size.button)
            setPadding(
                dp(if (iconRes != null) Space.l else Space.xl), 0,
                dp(if (iconRes != null) Space.l else Space.xl), 0
            )
            background = when (style) {
                ButtonStyle.OUTLINED -> rippleOutlineBg(
                    Shape.FULL, withAlpha(fg, StateLayer.PRESSED), withAlpha(fg, 0.5f)
                )
                else -> rippleBg(bg, Shape.FULL, withAlpha(fg, StateLayer.PRESSED))
            }
            isClickable = true
            setOnClickListener { onClick() }
            pressScale(0.97f)
        }
        if (iconRes != null) {
            btn.addView(
                ImageView(this).apply {
                    setImageResource(iconRes)
                    setColorFilter(fg)
                },
                LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall)).apply {
                    rightMargin = dp(Space.s)
                }
            )
        }
        btn.addView(txt(label, TypeRole.LabelLarge.size, fg, true))
        return btn
    }

    /**
     * M3 卡片：统一 12dp 圆角 + 16dp 内边距。
     * `fill` 由调用方按层级选 surfaceContainerX（层级见 [Elev]），不再自己调圆角。
     */
    fun Context.m3Card(fill: Int): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundBg(fill, Shape.M)
        setPadding(dp(Space.card), dp(Space.card), dp(Space.card), dp(Space.card))
    }
}

/**
 * 带复选框的筛选行（M3 list item + trailing checkbox）。
 * 选中：主色填充 + 白色勾；未选中：2dp 描边空框。
 */
fun Context.m3CheckRow(
    label: String,
    checked: Boolean,
    c: Colors,
    onClick: () -> Unit
): LinearLayout {
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(Size.touchMin)
        isClickable = true
        setOnClickListener { onClick() }
        background = rippleBg(0x00000000, Shape.S, withAlpha(c.onSurface, StateLayer.PRESSED))
    }
    row.addView(
        txt(label, TypeRole.BodyLarge.size, c.onSurface),
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    val box = FrameLayout(this).apply {
        background = if (checked) {
            roundBg(c.primary, Shape.XS)
        } else {
            roundBg(0x00000000, Shape.XS, c.outline)
        }
    }
    if (checked) {
        box.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.ic_check)
                setColorFilter(c.onPrimary)
            },
            FrameLayout.LayoutParams(dp(Size.chipIcon), dp(Size.chipIcon), Gravity.CENTER)
        )
    }
    row.addView(box, LinearLayout.LayoutParams(dp(Size.checkbox), dp(Size.checkbox)).apply {
        leftMargin = dp(Space.m)
    })
    return row
}
