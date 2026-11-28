package dev.m.coinbook

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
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
            setPadding(dp(12f), 0, dp(if (onClose != null) 8f else 16f), 0)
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
                txt("✕", 16f, tint, true).apply {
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
            setPadding(dp(12f), 0, dp(16f), 0)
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
