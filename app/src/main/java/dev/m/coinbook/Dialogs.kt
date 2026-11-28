package dev.m.coinbook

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
            background = act.roundBg(c.surfaceContainerHigh, Shape.XL)
            setPadding(
                act.dp(Space.xl), act.dp(Space.xl), act.dp(Space.xl),
                act.dp(Space.m)
            )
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
            root.addView(
                scroller,
                LinearLayout.LayoutParams(MATCH, contentHeightDp?.let { h -> act.dp(h) } ?: WRAP)
                    .apply { topMargin = act.dp(Space.l) }
            )
            if (contentHeightDp == null) {
                // 先量再定高：之前用 post 在弹窗显示后才改高度，会导致弹窗「落定后又缩一下」，
                // 看起来像整块往下移动。这里在 addView 之前就把高度算好。
                val dm = act.resources.displayMetrics
                val cap = (dm.heightPixels * 0.62f).toInt()
                val wSpec = View.MeasureSpec.makeMeasureSpec(
                    (dm.widthPixels * 0.88f).toInt(), View.MeasureSpec.AT_MOST
                )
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
        d.setCanceledOnTouchOutside(true)

        val w = d.window
        if (w != null) {
            w.setBackgroundDrawable(ColorDrawable(0x00000000))
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.setDimAmount(0.42f)
            w.setGravity(Gravity.CENTER)
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }

        dlg = d
        rootView = root
        d.show()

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
        val avail = act.resources.displayMetrics.widthPixels - act.dp(48f)
        w?.setLayout(minOf(avail, act.dp(400f)), WRAP)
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
}
