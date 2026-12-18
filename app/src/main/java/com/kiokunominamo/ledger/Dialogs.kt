package com.kiokunominamo.ledger

import android.app.Activity
import android.app.Dialog
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 手搓的 Material 3 风格对话框。
 *
 * 不用框架的 AlertDialog：它跟随 Theme.Material 的 alertDialogTheme，
 * 出来是方角 + 灰色底的旧 Material 样式，跟我们运行时算出的 Colors 色板完全不搭。
 * 这里用 surfaceHigh + 28dp 圆角 + 主色文本按钮，跟 App 内其它卡片保持一致。
 */
class MdDialog(private val act: Activity, private val c: Colors) {

    private var titleText = ""
    private var bodyText: String? = null
    private var contentView: View? = null
    private var contentHeightDp: Float? = null
    private var positiveLabel: String? = null
    private var positiveColor: Int? = null
    private var onPositive: (() -> Unit)? = null
    private var negativeLabel: String? = null
    private var dlg: Dialog? = null
    private var rootView: View? = null
    private var fullscreen = false

    /**
     * 全屏对话框（M3 的 full-screen dialog）：给「字段多 + 要弹金额面板」的表单用。
     *
     * 必须全屏才装得下金额面板：[AmountPad] 把面板挂到 Activity 的 content 上，
     * 而对话框是**另一个窗口**，普通尺寸的对话框会把面板整块盖在下面（点不到「保存」）。
     * 全屏时 [hostFor] 会把面板挂进对话框自己的窗口，层级才对。
     */
    fun fullscreen(): MdDialog {
        fullscreen = true
        return this
    }

    fun title(s: String): MdDialog {
        titleText = s
        return this
    }

    fun body(s: String): MdDialog {
        bodyText = s
        return this
    }

    fun content(v: View, heightDp: Float? = null): MdDialog {
        contentView = v
        contentHeightDp = heightDp
        return this
    }

    fun positive(label: String, color: Int? = null, action: () -> Unit): MdDialog {
        positiveLabel = label
        positiveColor = color
        onPositive = action
        return this
    }

    fun negative(label: String): MdDialog {
        negativeLabel = label
        return this
    }

    /** 单选列表（语言 / 货币这类），选中项前面打勾。 */
    fun items(list: List<String>, selected: Int = -1, onPick: (Int) -> Unit): MdDialog {
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        list.forEachIndexed { i, label ->
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = act.dp(Size.touchMin)
                setPadding(act.dp(Space.l), act.dp(Space.m), act.dp(Space.l), act.dp(Space.m))
                background = act.rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
                isClickable = true
                setOnClickListener {
                    onPick(i)
                    dismissAnimated()
                }
            }
            row.addView(
                act.txt(label, TypeRole.BodyLarge.size, c.onSurface, i == selected),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            if (i == selected) {
                val chk = android.widget.ImageView(act).apply {
                    setImageResource(R.drawable.ic_check)
                    setColorFilter(c.primary)
                }
                row.addView(
                    chk,
                    LinearLayout.LayoutParams(act.dp(Size.chipIcon), act.dp(Size.chipIcon)).apply {
                        marginStart = act.dp(Space.xs)
                    }
                )
            }
            col.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = act.dp(Space.xxs)
            })
        }
        contentView = col
        return this
    }

    fun show(): Dialog {
        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            if (fullscreen) {
                // 全屏就是一块整页表面：不留圆角，四边按页面内边距
                background = ColorDrawable(c.surface)
                setPadding(
                    act.dp(Space.page), act.dp(Space.xl),
                    act.dp(Space.page), act.dp(Space.m)
                )
            } else {
                background = act.roundBg(c.surfaceContainerHigh, Shape.XL)
                setPadding(
                    act.dp(Space.xl), act.dp(Space.xl), act.dp(Space.xl),
                    act.dp(Space.m)
                )
            }
        }

        if (titleText.isNotEmpty()) {
            // M3 dialog 标题 = headline small（24sp）
            root.addView(act.txt(titleText, TypeRole.HeadlineSmall.size, c.onSurface, true))
        }

        bodyText?.let {
            root.addView(
                act.txt(it, TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                    setPadding(0, act.dp(Space.m), act.dp(Space.s), 0)
                    setLineSpacing(act.dpf(4f), 1f)
                }
            )
        }

        contentView?.let {
            // 长列表（如维度筛选的几十个商户）必须能滚，否则超出屏幕的部分被裁掉还滑不动。
            // 内容不高时保持自然高度，超过上限才把高度卡住。
            val scroller = android.widget.ScrollView(act).apply {
                isFillViewport = false
                overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                addView(it, android.widget.FrameLayout.LayoutParams(MATCH, WRAP))
            }
            val lp = if (fullscreen) {
                // 全屏表单：内容吃掉剩余高度，长表单自己滚
                LinearLayout.LayoutParams(MATCH, 0, 1f)
            } else {
                LinearLayout.LayoutParams(MATCH, contentHeightDp?.let { h -> act.dp(h) } ?: WRAP)
            }
            root.addView(scroller, lp.apply { topMargin = act.dp(Space.l) })
            if (contentHeightDp == null && !fullscreen) {
                // 先量再定高：之前用 post 在弹窗显示后才改高度，会导致弹窗「落定后又缩一下」，
                // 看起来像整块往下移动。这里在 addView 之前就把高度算好。
                val dm = act.resources.displayMetrics
                val cap = (dm.heightPixels * 0.72f).toInt()
                // 量的宽度必须是**内容**的真实宽度：窗口宽（左右各 24dp 边距、最大 400dp）
                // 再减掉对话框自己的左右内边距。原来拿 88% 屏宽去量，比实际宽了 100 多 px，
                // 提示文字按更宽的行宽折行 → 量出来偏矮 → 最后一个输入框被切掉一半
                val dialogW = minOf(dm.widthPixels - act.dp(Size.dialogEdge), act.dp(Size.dialogMax))
                val contentW = (dialogW - act.dp(2 * Space.xl)).coerceAtLeast(act.dp(Size.dialogContentMin))
                val wSpec = View.MeasureSpec.makeMeasureSpec(contentW, View.MeasureSpec.EXACTLY)
                val hSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                it.measure(wSpec, hSpec)
                val h = it.measuredHeight.coerceAtMost(cap)
                scroller.layoutParams = scroller.layoutParams.apply { height = h }
            }
        }

        val actions = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, act.dp(Space.s), 0, 0)
        }
        negativeLabel?.let { label ->
            actions.addView(textButton(label, c.primary) { dismissAnimated() })
        }
        positiveLabel?.let { label ->
            actions.addView(textButton(label, positiveColor ?: c.primary) {
                onPositive?.invoke()
                dismissAnimated()
            })
        }
        if (actions.childCount > 0) root.addView(actions)

        val d = Dialog(act)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        d.setContentView(root)
        d.setCanceledOnTouchOutside(!fullscreen)

        val w = d.window
        if (w != null) {
            w.setBackgroundDrawable(ColorDrawable(if (fullscreen) c.surface else 0x00000000))
            if (fullscreen) {
                w.setGravity(Gravity.FILL)
            } else {
                w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                w.setDimAmount(0.42f)
                w.setGravity(Gravity.CENTER)
            }
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }

        dlg = d
        rootView = root
        d.show()
        shown.add(this)
        d.setOnDismissListener {
            shown.remove(this)
            // 面板挂在这个窗口里，窗口没了它也得一起收，否则 current 会一直挂着
            if (fullscreen) AmountPad.dismiss()
        }
        // 面板在对话框窗口里，返回键先被对话框吃掉；照「先收面板」的规矩拦一道，
        // 否则按返回会把整个表单连同已填内容一起关掉。
        // Esc 走同一条路（物理键盘 / WSA）：先收面板，再关对话框。
        d.setOnKeyListener { _, keyCode, ev ->
            val up = ev.action == android.view.KeyEvent.ACTION_UP
            when {
                keyCode == android.view.KeyEvent.KEYCODE_ESCAPE && up -> {
                    if (AmountPad.isShowing()) AmountPad.dismiss() else dismissAnimated()
                    true
                }
                keyCode == android.view.KeyEvent.KEYCODE_BACK && up && AmountPad.isShowing() -> {
                    AmountPad.dismiss()
                    true
                }
                else -> false
            }
        }

        if (fullscreen) {
            // 全屏：铺满窗口，标题栏之下就是内容
            root.layoutParams = android.widget.FrameLayout.LayoutParams(MATCH, MATCH)
            root.requestLayout()
            w?.setLayout(MATCH, MATCH)
            return d
        }

        // M3 dialog：淡入 + 90%→100% 放大，退出更快
        if (Motion.enabled(act)) {
            root.alpha = 0f
            root.scaleX = 0.9f
            root.scaleY = 0.9f
            root.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(Motion.scaled(act, Motion.MEDIUM2))
                .setInterpolator(Motion.emphasizedDecelerate)
                .start()
        }

        // Material 3：左右各 24dp 边距，最大宽度 400dp
        val avail = act.resources.displayMetrics.widthPixels - act.dp(Size.dialogEdge)
        w?.setLayout(minOf(avail, act.dp(Size.dialogMax)), WRAP)
        return d
    }

    fun dismissAnimated() {
        val d = dlg ?: return
        val r = rootView
        if (r == null || !Motion.enabled(act)) {
            d.dismiss()
            return
        }
        r.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f)
            .setDuration(Motion.scaled(act, Motion.SHORT3))
            .setInterpolator(Motion.emphasizedAccelerate)
            .withEndAction { d.dismiss() }
            .start()
    }

    private fun textButton(label: String, color: Int, action: () -> Unit): TextView =
        act.txt(label, TypeRole.BodyMedium.size, color, true).apply {
            gravity = Gravity.CENTER
            minimumHeight = act.dp(Size.button)
            setPadding(act.dp(Space.m), 0, act.dp(Space.m), 0)
            background = act.rippleBg(0x00000000, Shape.FULL, withAlpha(color, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { action() }
        }

    companion object {
        /** 正在显示的对话框，后面的是更上层的。 */
        private val shown = ArrayList<MdDialog>()

        /**
         * [AmountPad] 该挂到哪个 ViewGroup：全屏对话框是一个独立的全屏窗口，
         * 面板挂在 Activity 的 content 上会被它整块盖住，所以挂进它的 decorView。
         * 普通对话框不接管（面板本来就要盖在它上面，而它只遮中间一块）。
         */
        fun hostFor(act: Activity): ViewGroup? {
            val top = shown.lastOrNull() ?: return null
            if (!top.fullscreen) return null
            return top.dlg?.window?.decorView as? ViewGroup
        }
    }
}
