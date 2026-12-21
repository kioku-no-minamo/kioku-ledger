package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** 本地化的 TalkBack 状态（API 30+）；低版本仍由 isSelected / isEnabled 提供语义。 */
fun View.a11yState(text: String) {
    if (Build.VERSION.SDK_INT >= 30) stateDescription = text
}

/**
 * M3 组件工厂。
 *
 * 为什么不直接在页面里拼：组件在 M3 里是**有明确形态的**（尺寸、圆角、内边距、状态、
 * 图标位），散在页面代码里拼就会出现「这次 14dp、下次 12dp、这个页面没有勾选图标」的情况，
 * 整体看着像 M3 却不成体系。所有组件从这里出，改一处即全局一致。
 */
object Components {

    /**
     * M3E Filter chip / Input chip：高 32dp；**未选 12dp 圆角、选中全圆**（shape 也是状态的一部分）。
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
                    Shape.FULL,
                    withAlpha(c.onSecondaryContainer, StateLayer.PRESSED)
                )
            } else {
                rippleOutlineBg(
                    Shape.M,
                    withAlpha(c.onSurface, StateLayer.PRESSED),
                    c.outlineVariant
                )
            }
            isClickable = true
            isSelected = selected
            a11yState(L.t(if (selected) "a11y_selected" else "a11y_not_selected"))
            setOnClickListener { onBody() }
            pressScale(0.97f)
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
            txt(label, TypeRole.LabelLarge.size, tint, heavy = true),
            LinearLayout.LayoutParams(WRAP, WRAP)
        )
        if (onClose != null) {
            // M3E Rounded close icon（不再用文字 ✕ 冒充图标）。
            chip.addView(
                ImageView(this).apply {
                    setImageResource(R.drawable.ic_close)
                    setColorFilter(tint)
                    isClickable = true
                    contentDescription = L.t("a11y_close")
                    val p = dp(Space.xs)
                    setPadding(p, p, p, p)
                    setOnClickListener { onClose() }
                },
                LinearLayout.LayoutParams(dp(Size.chipIcon + Space.s), dp(Size.chipIcon + Space.s)).apply {
                    leftMargin = dp(Space.xs)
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
                Shape.M,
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
        chip.addView(txt(label, TypeRole.LabelLarge.size, contentColor, heavy = true))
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
        // B：真正的 value+velocity 弹簧。按住/松手/再次按下都从当前 scale & velocity 重定向。
        val scaleState = SpringValue(1f)
        fun run(target: Float) {
            scaleState.animateTo(context, M3ESpring.expressiveFastSpatial, target, onUpdate = { s ->
                scaleX = s
                scaleY = s
            })
        }
        setOnTouchListener { view, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> run(pressed)
                android.view.MotionEvent.ACTION_UP,
                android.view.MotionEvent.ACTION_CANCEL -> run(1f)
            }
            false
        }
    }

    /**
     * M3E 按压：**scale + 真实圆角 morph** 一起走 fast spatial 弹簧。
     * 仅适用于背景是 [RippleDrawable] 包着 [GradientDrawable] 的容器（FAB / 图标按钮）。
     * 按下时 L(16) → LPlus(20)，松开回弹；比单纯缩放更像 M3E 的「材质被挤压」。
     */
    fun View.pressMorph(
        radiusFromPx: Float,
        radiusToPx: Float,
        pressed: Float = 0.94f
    ) {
        val layer = (background as? RippleDrawable)?.getDrawable(0) as? GradientDrawable
        if (layer == null) {
            pressScale(pressed)
            return
        }
        val scaleState = SpringValue(1f)
        val radiusState = SpringValue(layer.cornerRadius)
        fun run(targetScale: Float, targetRadius: Float) {
            scaleState.animateTo(context, M3ESpring.expressiveFastSpatial, targetScale, onUpdate = { s ->
                scaleX = s
                scaleY = s
            })
            radiusState.animateTo(context, M3ESpring.expressiveFastSpatial, targetRadius, onUpdate = { r ->
                layer.cornerRadius = r
            })
        }
        setOnTouchListener { view, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> run(pressed, radiusToPx)
                android.view.MotionEvent.ACTION_UP,
                android.view.MotionEvent.ACTION_CANCEL -> run(1f, radiusFromPx)
            }
            false
        }
    }

    /**
     * M3E editorial section header：primary 竖条（4×20）+ TitleLarge 22sp emphasized（500）
     * + 右侧可选计数；不再用 14sp 的灰色小标题。页面自己在外面控制上下留白。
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
            View(this).apply { background = roundBg(c.primary, Shape.FULL) },
            LinearLayout.LayoutParams(dp(Size.sectionMarkW), dp(Size.sectionMarkH))
        )
        row.addView(
            txt(title, TypeRole.TitleLarge.size, c.onSurface, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(Space.m) }
        )
        if (trailing.isNotEmpty()) {
            row.addView(
                txt(trailing, TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                    setPadding(dp(Space.s), 0, 0, 0)
                }
            )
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
        txt(label, TypeRole.LabelSmall.size, on, heavy = true).apply {
            gravity = Gravity.CENTER
            background = roundBg(container, Shape.FULL)
            setPadding(dp(Space.s), 0, dp(Space.s), 0)
            minHeight = dp(Size.pill)
            includeFontPadding = false
        }

    /**
     * M3E **connected button group**（取代基线的 segmented button）：
     * - 组内 2dp 间隙；外侧两端全圆，接缝处 8dp 内圆角；
     * - 选中项从「一端圆 / 一端 8dp」morph 成 FULL 胶囊（shape 也是选中状态）；
     * - 选中 secondaryContainer，未选 surfaceContainerHigh；pressScale 用 fast spatial。
     *
     * 用于统计口径、编辑器收支 / 类型切换等「互斥选择」；一次性动作不要用它。
     */
    fun Context.m3ConnectedButtonGroup(
        labels: List<String>,
        selected: Int,
        c: Colors,
        onPick: (Int) -> Unit
    ): LinearLayout {
        val r = Size.button / 2f
        val seg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(Space.xxs), dp(Space.xxs), dp(Space.xxs), dp(Space.xxs))
        }
        for (i in labels.indices) {
            val on = i == selected
            val first = i == 0
            val last = i == labels.lastIndex
            val inner = Size.buttonGroupInner
            val radii = if (on) {
                floatArrayOf(r, r, r, r)
            } else {
                floatArrayOf(
                    if (first) r else inner,
                    if (last) r else inner,
                    if (last) r else inner,
                    if (first) r else inner
                )
            }
            val fill = if (on) c.secondaryContainer else c.surfaceContainerHigh
            val fg = if (on) c.onSecondaryContainer else c.onSurfaceVariant
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                background = rippleBgCorners(fill, radii, withAlpha(fg, StateLayer.PRESSED))
                isClickable = true
                isSelected = on
                a11yState(L.t(if (on) "a11y_selected" else "a11y_not_selected"))
                setOnClickListener { onPick(i) }
                pressScale(0.97f)
            }
            cell.addView(
                txt(
                    labels[i],
                    TypeRole.LabelLarge.size,
                    fg,
                    true
                )
            )
            seg.addView(cell, LinearLayout.LayoutParams(0, dp(Size.button), 1f).apply {
                if (!last) rightMargin = dp(Space.xxs)
            })
        }
        return seg
    }

    /** 兼容旧调用点；新代码一律用 [m3ConnectedButtonGroup]。 */
    @Deprecated("Use m3ConnectedButtonGroup — M3E replaces the baseline segmented button")
    fun Context.m3SegmentedButton(
        labels: List<String>,
        selected: Int,
        c: Colors,
        onPick: (Int) -> Unit
    ): LinearLayout = m3ConnectedButtonGroup(labels, selected, c, onPick)

    /** 按钮样式：M3 的五种变体里本项目用得上的四种。 */
    enum class ButtonStyle { FILLED, TONAL, OUTLINED, TEXT }

    /**
     * M3E 按钮：高 40dp、圆角 FULL、labelLarge 700、前置图标 20dp、间距 8dp。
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
                LinearLayout.LayoutParams(dp(Size.buttonIcon), dp(Size.buttonIcon)).apply {
                    rightMargin = dp(Space.s)
                }
            )
        }
        btn.addView(txt(label, TypeRole.LabelLarge.size, fg, heavy = true))
        return btn
    }

    /**
     * M3E 卡片：28dp 圆角 + 16dp 内边距（外层分组卡；内嵌面板用 Shape.L）。12dp 不再是卡片默认值。
     * `fill` 由调用方按层级选 surfaceContainerX（层级见 [Elev]），不再自己调圆角。
     */
    fun Context.m3Card(fill: Int): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundBg(fill, Shape.XL)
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
