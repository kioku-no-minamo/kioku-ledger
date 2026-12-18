package com.kiokunominamo.ledger

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.widget.FrameLayout

/**
 * Container transform 的真实载体。
 *
 * 子 View 按**最终尺寸**正常布局，绘制时被一个可动画的圆角矩形裁切。
 * 这样目标内容从第一帧就存在（只是被裁掉大半），不需要"先色块、后揭示"的障眼法，
 * 也不会像缩放方案那样把圆角压成椭圆（非等比缩放）。
 */
class MorphContainer(ctx: Context) : FrameLayout(ctx) {

    private val clip = Path()
    private val bounds = RectF()
    private var radius = 0f
    private var bgColor = 0

    init {
        setWillNotDraw(false)
    }

    /** 每帧更新：裁切矩形、圆角、容器底色。 */
    fun setMorph(rect: RectF, radiusPx: Float, bg: Int) {
        bounds.set(rect)
        radius = radiusPx.coerceAtLeast(0f)
        bgColor = bg
        invalidate()
    }

    private fun buildClip() {
        clip.reset()
        val r = radius.coerceAtMost(minOf(bounds.width(), bounds.height()) / 2f)
        clip.addRoundRect(bounds, r, r, Path.Direction.CW)
    }

    override fun onDraw(canvas: Canvas) {
        buildClip()
        val save = canvas.save()
        canvas.clipPath(clip)
        canvas.drawColor(bgColor)
        canvas.restoreToCount(save)
    }

    override fun dispatchDraw(canvas: Canvas) {
        buildClip()
        val save = canvas.save()
        canvas.clipPath(clip)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(save)
    }
}
