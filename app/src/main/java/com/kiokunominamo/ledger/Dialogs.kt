package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

/**
 * M3E 全圆角输入框背景（对话框 / 筛选面板共用）。
 *
 * 基线 4dp 描边的 outlined field 已不再使用：现在是 FULL 胶囊 + surfaceContainer 填充，
 * 聚焦时描边换成 primary。用 StateListDrawable 让 EditText 自己处理焦点态，不需要额外监听。
 */
internal fun Context.overlayFieldBg(c: Colors, fill: Int = c.surfaceContainerHighest): Drawable =
    StateListDrawable().apply {
        addState(
            intArrayOf(android.R.attr.state_focused),
            roundBg(fill, Shape.FULL, c.primary)
        )
        addState(intArrayOf(), roundBg(fill, Shape.FULL, c.outlineVariant))
    }

/** M3E 48dp 图标按钮：24dp 图标 + FULL ripple + pressScale + contentDescription（面板 / 选择器共用）。 */
internal fun overlayIconButton(
    ctx: Context,
    c: Colors,
    res: Int,
    desc: String,
    tint: Int = c.onSurface,
    scale: Float = 0.94f,
    action: () -> Unit
): ImageView = ImageView(ctx).apply {
    setImageResource(res)
    setColorFilter(tint)
    contentDescription = desc
    val p = ctx.dp((Size.touchMin - Size.icon) / 2f)
    setPadding(p, p, p, p)
    background = ctx.rippleBg(0x00000000, Shape.FULL, withAlpha(tint, StateLayer.PRESSED))
    isClickable = true
    isFocusable = true
    setOnClickListener { action() }
    with(Components) { pressScale(scale) }
}

/**
 * 手搓的 Material 3 风格对话框。
 *
 * 不用框架的 AlertDialog：它跟随 Theme.Material 的 alertDialogTheme，
 * 出来是方角 + 灰色底的旧 Material 样式，跟我们运行时算出的 Colors 色板完全不搭。
 * 这里用 surfaceContainerHigh + Shape.XL 圆角 + 主色文本按钮，跟 App 内其它卡片保持一致。
 *
 * M3E 对话框语法：HeadlineSmall(500) 标题 / BodyMedium 正文 / LabelLarge(700) 动作，
 * 24dp 内边距，动作按钮 48dp 触摸目标 + FULL 胶囊 ripple；列表项是 16dp 圆角的
 * segmented rows（2dp 间隙，选中 secondaryContainer + 勾选圆徽）。
 */
class MdDialog(private val act: Activity, private val c: Colors) {

    private var titleText = ""
    private var bodyText: String? = null
    private var contentView: View? = null
    private var contentHeightDp: Float? = null
    private var positiveLabel: String? = null
    private var positiveColor: Int? = null
    private var onPositive: (() -> Unit)? = null
    /** 可选：positive 点击前校验；返回 false 时保持对话框打开（用于汇率折算等需要就地报错的表单）。 */
    private var positiveGuard: (() -> Boolean)? = null
    private var onDismissAction: (() -> Unit)? = null
    private var negativeLabel: String? = null
    private var dlg: Dialog? = null
    private var rootView: View? = null
    private var fullscreen = false
    /** 入场 / 退场 spring 的唯一持有者；新动画开始前 cancel 旧的，避免两条 spring 抢同一属性。 */
    private var motion: ValueAnimator? = null
    private var dismissing = false
    private var backInvokedCallback: OnBackInvokedCallback? = null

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

    /** 给 positive 动作加一道校验；不通过时不关闭对话框，由内容区自己显示错误。 */
    fun positiveGuard(guard: () -> Boolean): MdDialog {
        positiveGuard = guard
        return this
    }

    /** 对话框彻底关闭后的回调（例如恢复被输入法让位的内置键盘）。 */
    fun onDismiss(action: () -> Unit): MdDialog {
        onDismissAction = action
        return this
    }

    fun negative(label: String): MdDialog {
        negativeLabel = label
        return this
    }

    /** 单选列表（语言 / 货币这类），选中项尾部打勾。 */
    fun items(list: List<String>, selected: Int = -1, onPick: (Int) -> Unit): MdDialog {
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        list.forEachIndexed { i, label ->
            val on = i == selected
            val fg = if (on) c.onSecondaryContainer else c.onSurface
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = act.dp(Size.listRowMin)
                setPadding(act.dp(Space.l), act.dp(Space.m), act.dp(Space.l), act.dp(Space.m))
                // M3E segmented row：未选是 surfaceContainerHighest 的 16dp 圆角块，
                // 选中换成 secondaryContainer（形状 + 颜色一起变），行与行之间 2dp 间隙。
                background = act.rippleBg(
                    if (on) c.secondaryContainer else c.surfaceContainerHighest,
                    Shape.L,
                    withAlpha(if (on) c.onSecondaryContainer else c.onSurface, StateLayer.PRESSED)
                )
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    onPick(i)
                    dismissAnimated()
                }
            }
            with(Components) { row.pressScale(0.98f) }
            row.addView(
                act.txt(label, TypeRole.BodyLarge.size, fg, heavy = on),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            if (on) {
                // 选中行尾部：primary 圆徽里放 18dp 勾（形状也是选中态的一部分）。
                val well = FrameLayout(act).apply {
                    background = act.roundBg(c.primary, Shape.FULL)
                }
                well.addView(
                    ImageView(act).apply {
                        setImageResource(R.drawable.ic_check)
                        setColorFilter(c.onPrimary)
                    },
                    FrameLayout.LayoutParams(
                        act.dp(Size.chipIcon), act.dp(Size.chipIcon), Gravity.CENTER
                    )
                )
                row.addView(
                    well,
                    LinearLayout.LayoutParams(act.dp(Size.icon), act.dp(Size.icon)).apply {
                        leftMargin = act.dp(Space.s)
                    }
                )
            }
            col.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = if (i == 0) 0 else act.dp(Space.xxs)
            })
        }
        contentView = col
        return this
    }

    fun show(): Dialog {
        dismissing = false
        motion?.cancel()
        motion = null
        // 日期选择器只把「内容」铺到全宽，标题 / 正文 / 动作仍然保持 24dp 内边距。
        // 外边距先用普通对话框的 24dp；只有窄屏放不下 7 个 48dp 日格时，才逐步收窄到 8dp。
        val picker = contentView is MiniDatePicker && !fullscreen
        val dm = act.resources.displayMetrics
        val pickerEdgeDp = ((dm.widthPixels / dm.density - 7f * Size.touchMin) / 2f)
            .coerceIn(Space.s, Size.dialogEdge / 2f)
        val edgeDp = if (picker) pickerEdgeDp else Size.dialogEdge / 2f
        val rootSide = if (picker) 0f else Space.xl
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
                // 圆角背景同时裁切子 View：日期选择器的全宽网格在底部不会画出 28dp 圆角之外。
                clipToOutline = true
                setPadding(
                    act.dp(rootSide), act.dp(Space.xl), act.dp(rootSide),
                    act.dp(Space.m)
                )
            }
        }

        if (titleText.isNotEmpty()) {
            // M3E 对话框标题 = headline small 24sp emphasized（500，不是 700）。
            root.addView(
                act.txt(titleText, TypeRole.HeadlineSmall.size, c.onSurface, heavy = true).apply {
                    if (picker) setPadding(act.dp(Space.xl), 0, act.dp(Space.xl), 0)
                }
            )
        }

        bodyText?.let {
            root.addView(
                act.txt(it, TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                    setPadding(
                        if (picker) act.dp(Space.xl) else 0,
                        act.dp(Space.m),
                        if (picker) act.dp(Space.xl) else 0,
                        0
                    )
                    setLineSpacing(act.dpf(Space.xs), 1f)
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
                val cap = (dm.heightPixels * 0.72f).toInt()
                // 量的宽度必须是**内容**的真实宽度：窗口宽（左右各 24dp 边距、最大 400dp）
                // 再减掉对话框自己的左右内边距。原来拿 88% 屏宽去量，比实际宽了 100 多 px，
                // 提示文字按更宽的行宽折行 → 量出来偏矮 → 最后一个输入框被切掉一半
                val dialogW = minOf(dm.widthPixels - act.dp(edgeDp * 2f), act.dp(Size.dialogMax))
                val contentW = (dialogW - act.dp(if (picker) 0f else 2f * Space.xl))
                    .coerceAtLeast(act.dp(Size.dialogContentMin))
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
            setPadding(0, act.dp(Space.s), if (picker) act.dp(Space.xl) else 0, 0)
        }
        negativeLabel?.let { label ->
            actions.addView(textButton(label, c.primary) { dismissAnimated() })
        }
        positiveLabel?.let { label ->
            actions.addView(
                textButton(label, positiveColor ?: c.primary) {
                    if (positiveGuard?.invoke() == false) return@textButton
                    onPositive?.invoke()
                    dismissAnimated()
                },
                LinearLayout.LayoutParams(WRAP, WRAP).apply {
                    leftMargin = act.dp(Space.s)
                }
            )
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

        // 先把入场初始态设好再 show：第一帧就是 alpha=0 / 0.9 缩放，不会先闪一下终态。
        // 全屏对话框是一整页，不走缩放入场；减少动态效果时直接落终态。
        val animateIn = !fullscreen && Motion.enabled(act)
        if (animateIn) {
            root.alpha = 0f
            root.scaleX = 0.9f
            root.scaleY = 0.9f
        }
        d.show()
        shown.add(this)
        d.setOnDismissListener {
            shown.remove(this)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                backInvokedCallback?.let { d.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
            }
            backInvokedCallback = null
            motion?.cancel()
            motion = null
            // 面板挂在这个窗口里，窗口没了它也得一起收，否则 current 会一直挂着
            if (fullscreen) AmountPad.dismiss()
            onDismissAction?.invoke()
            // 对话框里的 EditText 关掉后，Activity 窗口可能还留着 IME 的底部 inset；
            // 强制重发一次 insets，避免重建页面时 host 仍被旧的 IME padding 压扁。
            try { act.window?.decorView?.requestApplyInsets() } catch (e: Exception) {}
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
                // Android 12 及以下：系统把 Back 当普通按键；先收嵌套金额面板，再关对话框。
                // Android 13+ 走下面的 OnBackInvokedCallback（嵌套面板在键盘事件到达前就被系统接管）。
                keyCode == android.view.KeyEvent.KEYCODE_BACK && up &&
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> {
                    if (AmountPad.isShowing()) AmountPad.dismiss() else dismissAnimated()
                    true
                }
                else -> false
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val cb = OnBackInvokedCallback {
                if (AmountPad.isShowing()) AmountPad.dismiss() else dismissAnimated()
            }
            backInvokedCallback = cb
            // OVERLAY：这个对话框窗口在 Activity 的默认返回回调之上，必须优先消费。
            d.onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_OVERLAY, cb
            )
        }

        if (fullscreen) {
            // 全屏：铺满窗口，标题栏之下就是内容
            root.layoutParams = android.widget.FrameLayout.LayoutParams(MATCH, MATCH)
            root.requestLayout()
            w?.setLayout(MATCH, MATCH)
            return d
        }

        // Material 3：左右各 24dp 边距，最大宽度 400dp
        val avail = act.resources.displayMetrics.widthPixels - act.dp(edgeDp * 2f)
        w?.setLayout(minOf(avail, act.dp(Size.dialogMax)), WRAP)

        // M3E dialog：scale 走 spatial 弹簧（轻微 overshoot），alpha 走 effects 弹簧（不过冲）。
        // 初始 alpha=0 已经在 show 前设好，这里只负责推进两条 spring。
        if (animateIn) {
            motion = MotionSpec.runSprings(
                act,
                spatial = M3ESpring.expressiveDefaultSpatial,
                effects = M3ESpring.expressiveDefaultEffects,
                onEnd = { motion = null }
            ) { sp, ef ->
                root.alpha = ef
                root.scaleX = 0.9f + 0.1f * sp
                root.scaleY = 0.9f + 0.1f * sp
            }
        }
        return d
    }

    fun dismissAnimated() {
        val d = dlg ?: return
        // 防重入：退场 spring 期间再点一次动作 / 遮罩，不能把 onPositive 调两次。
        if (dismissing || !d.isShowing) return
        val r = rootView
        if (r == null || !Motion.enabled(act)) {
            d.dismiss()
            return
        }
        dismissing = true
        motion?.cancel()
        motion = MotionSpec.runSprings(
            act,
            spatial = M3ESpring.expressiveFastSpatial,
            effects = M3ESpring.expressiveFastEffects,
            onEnd = {
                motion = null
                d.dismiss()
            }
        ) { sp, ef ->
            r.alpha = 1f - ef
            r.scaleX = 1f - 0.06f * sp
            r.scaleY = 1f - 0.06f * sp
        }
    }

    /**
     * M3E 文本动作按钮：LabelLarge(700) + FULL 胶囊 ripple + 48dp 触摸目标 + pressScale。
     * 比 m3Button 的 40dp 视觉按钮多一圈可点区域——对话框底部只有文字，48dp 不会显笨重。
     */
    private fun textButton(label: String, color: Int, action: () -> Unit): TextView =
        act.txt(label, TypeRole.LabelLarge.size, color, heavy = true).apply {
            gravity = Gravity.CENTER
            minimumHeight = act.dp(Size.touchMin)
            minimumWidth = act.dp(Size.touchMin)
            setPadding(act.dp(Space.xl), 0, act.dp(Space.xl), 0)
            background = act.rippleBg(0x00000000, Shape.FULL, withAlpha(color, StateLayer.PRESSED))
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
            with(Components) { pressScale(0.97f) }
        }

    companion object {
        /** 正在显示的对话框，后面的是更上层的。 */
        private val shown = ArrayList<MdDialog>()

        /** 新的系统分享到达时，旧对话框（错误提示 / 选择器等）不应继续压在新草稿上。 */
        fun dismissAllForIncoming() {
            shown.toList().forEach { it.dismissAnimated() }
        }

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
