package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout

/**
 * 带说明的勾选行（v3.85「Not in budget」用）：整行可点，右侧 20dp 复选框；
 * 选中 primary 实心 + 白勾，未选 2dp 描边空框（与 m3CheckRow 同一套状态语言）。
 * 状态由调用方传入，点击时通过 onChange 回写草稿；本类只负责即时更新自己的视觉。
 */
internal class ToggleRow(
    private val ctx: Context,
    private val c: Colors,
    title: String,
    hint: String?,
    initial: Boolean,
    private val onChange: (Boolean) -> Unit
) : LinearLayout(ctx) {

    private var checked = initial
    private val box = FrameLayout(ctx)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = ctx.dp(Size.touchMin)
        setPadding(ctx.dp(Space.l), ctx.dp(Space.m), ctx.dp(Space.m), ctx.dp(Space.m))
        background = ctx.rippleBg(c.surfaceContainerHigh, Shape.L, withAlpha(c.onSurface, StateLayer.PRESSED))
        isClickable = true
        isFocusable = true
        val textCol = LinearLayout(ctx).apply { orientation = VERTICAL }
        textCol.addView(ctx.txt(title, TypeRole.BodyLarge.size, c.onSurface, medium = true))
        if (!hint.isNullOrBlank()) {
            textCol.addView(
                ctx.txt(hint, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                    setPadding(0, ctx.dp(Space.xxs), 0, 0)
                    setLineSpacing(ctx.dpf(Space.xs), 1f)
                }
            )
        }
        addView(textCol, LinearLayout.LayoutParams(0, WRAP, 1f))
        addView(box, LinearLayout.LayoutParams(ctx.dp(Size.checkbox), ctx.dp(Size.checkbox)).apply {
            leftMargin = ctx.dp(Space.m)
        })
        setOnClickListener {
            checked = !checked
            paint()
            onChange(checked)
        }
        paint()
    }

    private fun paint() {
        background = ctx.rippleBg(c.surfaceContainerHigh, Shape.L, withAlpha(c.onSurface, StateLayer.PRESSED))
        box.background = if (checked) {
            ctx.roundBg(c.primary, Shape.XS)
        } else {
            ctx.roundBg(0x00000000, Shape.XS, c.outline)
        }
        box.removeAllViews()
        if (checked) {
            box.addView(
                ImageView(ctx).apply {
                    setImageResource(R.drawable.ic_check)
                    setColorFilter(c.onPrimary)
                },
                FrameLayout.LayoutParams(ctx.dp(Size.chipIcon), ctx.dp(Size.chipIcon), Gravity.CENTER)
            )
        }
        isSelected = checked
        a11yState(L.t(if (checked) "a11y_selected" else "a11y_not_selected"))
    }
}
