package dev.m.coinbook

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.YearMonth
import kotlin.math.abs

    internal fun MainActivity.openEditor(r: Record?, origin: View? = fab) {
        editorOpen = true
        editId = r?.id ?: -1L
        draftIncome = r?.income ?: false
        draftDate = r?.day() ?: LocalDate.now()
        amountText = r?.let { numText(it.amount) } ?: ""
        draftNote = r?.note ?: ""
        // 维度不在 Record（旧口径投影）里，编辑时从凭证的分录读回
        val dims: Pair<Long?, Long?> = if (r != null) store.dimensionsOf(r.id) else (null to null)
        draftProjectId = dims.first
        draftMerchantId = dims.second
        draftTagIds.clear()
        val discEntry = if (r != null) store.db.entry(r.id) else null
        draftDiscount = discEntry?.discountMinor ?: 0L
        draftDiscountNote = discEntry?.discountNote ?: ""
        draftTime = discEntry?.timeMin ?: ""
        draftTransfer = false
        // 外币：优先用凭证上的汇率快照，否则带出该币种上次手工填的值
        draftRateMicro = discEntry?.postings?.firstOrNull { it.origCurrency.isNotEmpty() }?.rateMicro
            ?: 0L
        if (r != null) draftTagIds.addAll(store.entryTagIds(r.id))

        val accs = store.accounts()
        val type = if (draftIncome) AccType.INCOME else AccType.EXPENSE
        draftCatId = accs.firstOrNull { it.legacyKey == r?.category && it.type == type }?.id
            ?: accs.firstOrNull { it.leaf && it.type == type }?.id ?: 0L
        val cash = accs.firstOrNull { it.name == "现金" && it.leaf }
            ?: accs.firstOrNull { it.type == AccType.ASSET && it.leaf }
        draftAccountId = if (draftAccountId != 0L && accs.any { it.id == draftAccountId }) draftAccountId
        else cash?.id ?: 0L
        // 平板：编辑是贴着右边缘的面板（正好盖住首页右栏），列表继续可见/可滚。
        // 手机仍然是 FAB → 全屏的 container transform。
        if (isExpandedWindow()) {
            editingInPane = true
            showEditorPane()
            return
        }
        containerTransform(origin, closing = false) {}
    }

    /** 设置页「汇率」行右侧：`3 / 8` = 已登记币种数 / 外币总数。纯数字，不用翻译。 */
    internal fun MainActivity.rateCountText(): String {
        val foreign = Currencies.ALL.filter { it.iso != store.baseCurrency }
        return "${foreign.count { store.rateOf(it.iso) != null }} / ${foreign.size}"
    }

    internal fun MainActivity.ratesPage(inPane: Boolean = false): View =
        RatesPage(this, c, store) { showPage(8) }.build(inPane)

    internal fun MainActivity.backupsPage(inPane: Boolean = false): View =
        BackupsPage(this, c, store) { showPage(9) }.build(inPane)

    internal fun MainActivity.accountsPage(inPane: Boolean = false, paneWidthPx: Int = 0): View = AccountsPage(
        this, c, store,
        onReload = { showPage(4) },
        pendingFrom = pendingTransferFrom,
        onPendingFrom = { pendingTransferFrom = it }
    ).build(inPane, paneWidthPx)

    internal fun MainActivity.closeEditor() {
        // 面板是独立 overlay，收页时必须一起收掉，否则会浮在首页上
        AmountPad.dismiss()
        editorOpen = false
        editId = -1L
        // 平板：把右侧面板摘掉，底下的首页原样回来（滚动位置与选中都保留）
        if (editingInPane) {
            editingInPane = false
            dismissEditorPane()
            return
        }
        containerTransform(fab, closing = true) { editId = -1L }
    }

    /** 首页右栏宽度：详情面板与编辑面板共用，编辑面板正好盖住右栏。 */
    internal fun MainActivity.homePaneWidthPx(): Int =
        minOf(dp(560f), maxOf(dp(380f), (contentWidthPx() * 0.42f).toInt()))

    /** 编辑表单列宽：面板里就是面板宽；手机/全屏时仍是 640dp 上限。 */
    internal fun MainActivity.editorWidthPx(): Int =
        if (editingInPane && editorPaneW > 0) editorPaneW else contentWidthPx(form = true)

    /**
     * 平板：把编辑页贴到右边缘，宽度 = 右栏 + 右侧页边距，顶到 AppBar 之下。
     * 背景用左圆角的卡片，右侧贴屏幕边；底下的首页不重建，也不加遮罩。
     */
    internal fun MainActivity.showEditorPane() {
        dismissEditorPane()
        editorPaneW = homePaneWidthPx()
        val paneW = editorPaneW + dp(Space.l)
        val savedBuilding = buildingPage
        buildingPage = 3
        val ed = editorPage()
        buildingPage = savedBuilding
        val card = FrameLayout(this).apply {
            background = roundBgCorners(
                c.surfaceContainerHigh,
                floatArrayOf(Shape.XL, 0f, 0f, Shape.XL)
            )
            elevation = dpf(3f)
            addView(ed, FrameLayout.LayoutParams(MATCH, MATCH))
        }
        host.addView(
            card,
            FrameLayout.LayoutParams(paneW, MATCH, Gravity.END).apply {
                topMargin = dp(abExpanded)
            }
        )
        editorPane = card
        fab.visibility = View.INVISIBLE
    }

    internal fun MainActivity.dismissEditorPane() {
        val v = editorPane ?: return
        editorPane = null
        if (v.parent === host) host.removeView(v)
        fab.visibility = View.VISIBLE
    }

    /**
     * 平板：从设置页打开二级页（账户 / 周期 / 汇率 / 备份）时，不整页替换——
     * 设置页按「窗口 − 右栏」重排留在左边，二级页贴在右栏的面板里。
     * 缩窄底页靠 [Adaptive.reserveWidthDp]，重建完立刻复位；面板自己的内容按单列建。
     */
    internal fun MainActivity.openSecondaryPane(p: Int) {
        secondaryPanePage = p
        // 先按「没有面板」算面板宽，再把它整个留给底页
        val paneW = homePaneWidthPx() + dp(Space.l)
        secondaryPaneW = paneW
        val reserveDp = (paneW / resources.displayMetrics.density + 0.5f).toInt()
        Adaptive.reserveWidthDp = reserveDp
        try {
            showPage(2, PageAnim.NONE)
        } finally {
            Adaptive.reserveWidthDp = reserveDp
        }
        showSecondaryPane()
    }

    internal fun MainActivity.showSecondaryPane() {
        val p = secondaryPanePage
        if (p < 0) return
        val old = secondaryPane
        secondaryPane = null
        if (old != null && old.parent === host) host.removeView(old)
        val w = if (secondaryPaneW > 0) secondaryPaneW else homePaneWidthPx() + dp(Space.l)
        val saved = Adaptive.reserveWidthDp
        Adaptive.reserveWidthDp = 0
        val content = try {
            when (p) {
                4 -> accountsPage(inPane = true, paneWidthPx = w)
                6 -> RecurringPage(this, c, store) { showPage(6) }.build(inPane = true)
                8 -> ratesPage(inPane = true)
                9 -> backupsPage(inPane = true)
                else -> View(this)
            }
        } finally {
            Adaptive.reserveWidthDp = saved
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBgCorners(
                c.surfaceContainerHigh,
                floatArrayOf(Shape.XL, 0f, 0f, Shape.XL)
            )
            elevation = dpf(3f)
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Space.l), dp(Space.m), dp(Space.l), dp(Space.s))
        }
        head.addView(
            iconButton(R.drawable.ic_back) { closeSecondaryPane(rebuild = true) },
            LinearLayout.LayoutParams(dp(Size.iconButton), dp(Size.iconButton))
        )
        head.addView(
            txt(secondaryTitle(p), TypeRole.TitleLarge.size, c.onSurface).apply {
                setPadding(dp(Space.m), 0, 0, 0)
            }
        )
        card.addView(head, LinearLayout.LayoutParams(MATCH, WRAP))
        card.addView(content, LinearLayout.LayoutParams(MATCH, 0, 1f))
        host.addView(
            card,
            FrameLayout.LayoutParams(w, MATCH, Gravity.END).apply {
                topMargin = dp(abExpanded)
            }
        )
        secondaryPane = card
        fab.visibility = View.INVISIBLE
    }

    internal fun MainActivity.secondaryTitle(p: Int): String = when (p) {
        4 -> L.t("accounts")
        6 -> L.t("recurring")
        8 -> L.t("rate_label")
        9 -> L.t("backups")
        else -> ""
    }

    internal fun MainActivity.closeSecondaryPane(rebuild: Boolean) {
        val v = secondaryPane
        secondaryPane = null
        secondaryPanePage = -1
        secondaryPaneW = 0
        Adaptive.reserveWidthDp = 0
        if (v != null && v.parent === host) host.removeView(v)
        fab.visibility = View.VISIBLE
        if (rebuild) showPage(2, PageAnim.NONE)
    }
