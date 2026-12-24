package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.app.Activity
import android.content.Context
import android.animation.ValueAnimator
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout

/**
 * M3 modal bottom sheet 的公共骨架：**遮罩 + 面板 + 滑入滑出 + 下拉关闭**。
 *
 * 底部面板（金额 [AmountPad] / 更多 [MoreSheet] 等）都走这里，
 * 各自只负责拼「面板内容」（背景、圆角、内边距、控件），公共部分统一在下面几条：
 *
 * - 叠在 Activity content 上；全屏对话框在显示时挂到对话框自己的窗口里（[MdDialog.hostFor]）
 * - **先测量、先放到屏幕下方再入栈**：第一帧就在屏幕外，不会「先闪在最终位置、再跳下去重滑」
 * - **跟手下拉**：竖向滑动超过 touchSlop 才接管（单击仍交给面板里的子项），
 *   拖到 30% 以上松手就收，否则弹回；遮罩随位移变淡
 * - 返回键先收面板：调用方查 [isShowing] / [dismiss] 即可
 *
 * 同一时刻只会有一个面板：再次 [show] 会先收起上一个。
 */
object BottomSheet {

    private var current: View? = null
    /** 退场弹簧还没结束：期间仍算「返回被面板消费」，连按返回不能继续关页面 / 退 App。 */
    private var hiding = false
    private var motion: ValueAnimator? = null
    /** B：sheet 的位移 / scrim 用带速度的实时弹簧；拖拽释放时把 vy 作为初速度交给它。 */
    private val ySpring = SpringValue(0f)
    private val scrimSpring = SpringValue(0f)

    fun isShowing(): Boolean = current != null || hiding

    /** 收起并移除（幂等）。从当前位移滑出，所以拖到一半时也不会「跳回原位再滑走」。 */
    fun dismiss(fromVelocity: Float? = null) {
        val v = current ?: return
        current = null
        hiding = true
        val parent = v.parent as? ViewGroup ?: run {
            hiding = false
            return
        }
        val holder = (v as ViewGroup).getChildAt(1)
        val scrim = (v as ViewGroup).getChildAt(0)
        if (holder == null) {
            parent.removeView(v)
            hiding = false
            return
        }
        val h = if (holder.height > 0) holder.height else holder.measuredHeight
        // SpringValue 保存着当前位置与速度（拖拽/回弹途中也一样）；dismiss 从当前状态继续。
        var handle: ValueAnimator? = null
        handle = ySpring.animateTo(
            holder.context, M3ESpring.expressiveFastSpatial, h.toFloat(),
            initialVelocity = fromVelocity ?: ySpring.velocity,
            onUpdate = { holder.translationY = it },
            onEnd = {
                if (motion === handle) motion = null
                parent.removeView(v)
                if (current == null) hiding = false
            }
        )
        motion = handle
        scrimSpring.animateTo(
            holder.context, M3ESpring.expressiveFastEffects, 0f,
            initialVelocity = fromVelocity?.let { 0f } ?: scrimSpring.velocity,
            onUpdate = { scrim.alpha = it }
        )
    }

    /**
     * 显示面板。[panel] 是内容视图（背景与圆角自理）。
     *
     * 面板高度按内容测量；宽度在手机上铺满，宽屏上最多 [Size.sheetMax] 并居中
     * （M3 大屏的 modal sheet 是 640dp 的居中容器，不是横贯整屏）。
     */
    fun show(act: Activity, c: Colors, panel: View) {
        dismiss()
        val ctx: Context = act

        val overlay = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(MATCH, MATCH)
            // Android 15+ edge-to-edge：adjustResize 不再缩窗口，IME 只通过 insets 通知。
            // 底部面板（AmountPad 备注等）必须让出 IME 高度，否则输入控件、
            // Clear / Apply 会落在键盘底下。给 overlay 底部加 padding，scrim 仍铺键盘上方，
            // holder 自然贴到键盘顶；overlay 高度仍是 MATCH，不影响面板滑动 / 拖拽测量。
            if (Build.VERSION.SDK_INT >= 35) {
                setOnApplyWindowInsetsListener { v, insets ->
                    val ime = insets.getInsets(WindowInsets.Type.ime()).bottom
                    if (v.paddingBottom != ime) {
                        v.setPadding(0, 0, 0, ime)
                        v.requestLayout()
                    }
                    insets
                }
            }
        }
        val scrim = View(ctx).apply {
            setBackgroundColor(SCRIM)
            isClickable = true
            setOnClickListener { dismiss() }
        }
        overlay.addView(scrim, LinearLayout.LayoutParams(MATCH, 0, 1f))

        val panelW = minOf(act.resources.displayMetrics.widthPixels, act.dp(Size.sheetMax))
        val holder = DragHolder(ctx).apply {
            addView(panel, FrameLayout.LayoutParams(MATCH, WRAP))
        }
        overlay.addView(
            holder,
            LinearLayout.LayoutParams(panelW, WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL }
        )

        // 先量一遍：入栈前把面板挪到屏幕下方，第一帧就在屏幕外
        holder.measure(
            View.MeasureSpec.makeMeasureSpec(panelW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val h = holder.measuredHeight.coerceAtLeast(1)
        holder.translationY = h.toFloat()
        scrim.alpha = 0f

        holder.onDrag = { dy ->
            scrim.alpha = (1f - dy / h).coerceIn(0f, 1f)
            // 跟手拖动期间把实时弹簧同步到手指位置（速度由 release 的 vy 显式传入）。
            ySpring.snap(dy)
            scrimSpring.snap(scrim.alpha)
        }
        holder.onRelease = { dy, vy ->
            // 距离过 25% 或者甩得够快（>1000px/s）都收；半屏高的面板单靠比例很难拖到
            if (dy > h * 0.25f || vy > 1000f) {
                dismiss(vy)
            } else {
                motion?.cancel()
                // 回弹保留拖拽速度：vy > 0 是继续向下，会先过冲再弹回 0。
                var handle: ValueAnimator? = null
                handle = ySpring.animateTo(
                    act, M3ESpring.expressiveFastSpatial, 0f, initialVelocity = vy,
                    onUpdate = { holder.translationY = it },
                    onEnd = { if (motion === handle) motion = null }
                )
                motion = handle
                scrimSpring.animateTo(
                    act, M3ESpring.expressiveFastEffects, 1f,
                    onUpdate = { scrim.alpha = it }
                )
            }
        }

        val root = MdDialog.hostFor(act) ?: act.findViewById<ViewGroup>(android.R.id.content)
        root.addView(overlay)
        if (Build.VERSION.SDK_INT >= 35) overlay.requestApplyInsets()
        current = overlay
        hiding = false

        ySpring.snap(h.toFloat())
        scrimSpring.snap(0f)
        var handle: ValueAnimator? = null
        handle = ySpring.animateTo(
            act, M3ESpring.expressiveDefaultSpatial, 0f,
            onUpdate = { holder.translationY = it },
            onEnd = { if (motion === handle) motion = null }
        )
        motion = handle
        scrimSpring.animateTo(
            act, M3ESpring.expressiveDefaultEffects, 1f,
            onUpdate = { scrim.alpha = it }
        )
    }

    /**
     * 包一层以接管竖向手势。**只在超过 touchSlop 时拦截**：
     * 单击仍然落到面板里的行/按钮上，不会因为加了拖拽就点不动。
     */
    private class DragHolder(ctx: Context) : FrameLayout(ctx) {

        var onDrag: ((Float) -> Unit)? = null
        /** (位移, 竖向速度 px/s) */
        var onRelease: ((Float, Float) -> Unit)? = null

        private var downY = 0f
        private var downX = 0f
        private var dragging = false
        /** 手势起点在可向上滚动的列表里：本次手势交给子 ScrollView，不要拖动面板（3.88）。 */
        private var scrollGesture = false
        private var tracker: VelocityTracker? = null
        private val slop = ViewConfiguration.get(ctx).scaledTouchSlop

        /**
         * 屏幕坐标下最深的、可垂直滚动的子 View。
         * 面板里是 ScrollView（例如 AmountPad 的长内容），它不在 DragHolder 里自己处理下拉：
         * 只要列表还没滚到顶，向下滑动必须优先还给列表；只有列表到顶后的下拉才拖 sheet。
         */
        private fun scrollableAt(rawX: Float, rawY: Float): View? {
            val loc = IntArray(2)
            fun inside(v: View): Boolean {
                if (v.width <= 0 || v.height <= 0 || v.visibility != View.VISIBLE) return false
                v.getLocationOnScreen(loc)
                return rawX >= loc[0] && rawX < loc[0] + v.width &&
                    rawY >= loc[1] && rawY < loc[1] + v.height
            }
            fun find(v: View): View? {
                if (!inside(v)) return null
                if (v is ViewGroup) {
                    for (i in v.childCount - 1 downTo 0) {
                        find(v.getChildAt(i))?.let { return it }
                    }
                }
                return if (v.canScrollVertically(-1) || v.canScrollVertically(1)) v else null
            }
            return find(this)
        }

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = ev.rawY
                    downX = ev.rawX
                    dragging = false
                    val scrollable = scrollableAt(ev.rawX, ev.rawY)
                    // 手势起点处列表还能向上滚（不是顶部）→ 这次下拉只滚列表。
                    scrollGesture = scrollable != null && scrollable.canScrollVertically(-1)
                    tracker?.recycle()
                    tracker = VelocityTracker.obtain().apply { addMovement(ev) }
                }
                MotionEvent.ACTION_MOVE -> {
                    tracker?.addMovement(ev)
                    val dy = ev.rawY - downY
                    val dx = ev.rawX - downX
                    if (!dragging && !scrollGesture && dy > slop && kotlin.math.abs(dy) > kotlin.math.abs(dx)) {
                        dragging = true
                    }
                }
            }
            return dragging
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            tracker?.addMovement(ev)
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    BottomSheet.motion?.cancel()
                    BottomSheet.motion = null
                    val dy = (ev.rawY - downY).coerceAtLeast(0f)
                    translationY = dy
                    onDrag?.invoke(dy)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    tracker?.computeCurrentVelocity(1000)
                    val vy = tracker?.yVelocity ?: 0f
                    tracker?.recycle()
                    tracker = null
                    onRelease?.invoke(translationY, vy)
                }
            }
            return true
        }
    }

    /** 遮罩：M3 的 scrim 40% 黑。 */
    private const val SCRIM = 0x66000000
    private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
}
