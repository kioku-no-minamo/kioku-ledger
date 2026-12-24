package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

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

/**
 * 右栏面板引擎（3.48 起是独立的类）：编辑面板 + 二级页面板。
 *
 * 面板开没开、面板里是哪一页这些状态仍由 MainActivity 持有（切页 / 旋转 / 键盘都要用）；
 * 这里只把“怎么开、开到哪、怎么收”收进一个类。方法体用 act.run 借用宿主的成员，与搬之前的扩展函数一致。
 */
internal class RightPane(private val act: MainActivity) {
    /** 二级面板切换 / 下钻 / 回退时的入场 spring（只动 alpha 与 16dp 横移，不碰布局宽度）。 */
    private var paneMotion: ValueAnimator? = null
    private var paneAnimateNext = false

    fun openEditor(
        r: Record?,
        origin: View? = act.fab,
        entryId: Long = -1L,
        returnPage: Int = 0,
        prefill: (() -> Unit)? = null,
        viaTransform: Boolean = true
    ) {
        act.run {
        // 从搜索页 / 带 IME 的页面打开时，先收系统键盘，避免 IME inset 残留把编辑页压扁。
        hideKeyboard()
        currentFocus?.clearFocus()
        resetImeInset()
        editorReturnPage = returnPage
        editorOpen = true
        val id = r?.id ?: entryId
        editId = id
        val discEntry = if (id >= 0) store.db.entry(id) else null
        val accs = store.accounts()
        val accById = accs.associateBy { it.id }
        // 搜索页可以打开转账 / 期初 / 任意凭证：没有 Record 投影时从 Entry 回填。
        draftIncome = r?.income ?: (discEntry?.let { kindOf(it, accById) == FlowKind.INCOME } ?: false)
        draftDate = r?.day() ?: discEntry?.day() ?: LocalDate.now()
        amountText = r?.let { editor.numText(it.amount) } ?: ""
        draftNote = r?.note ?: discEntry?.memo ?: ""
        // 维度不在 Record（旧口径投影）里，编辑时从凭证的分录读回
        val dims: Pair<Long?, Long?> = if (id >= 0) store.dimensionsOf(id) else (null to null)
        draftProjectId = dims.first
        draftMerchantId = dims.second
        draftTagIds.clear()
        draftDiscount = discEntry?.discountMinor ?: 0L
        draftDiscountNote = discEntry?.discountNote ?: ""
        draftNotInBudget = discEntry?.notInBudget ?: false
        draftTime = discEntry?.timeMin ?: ""
        draftTransfer = false
        draftSplit = false
        draftSplitFromSimple = false
        draftLegs = emptyList()
        draftAccountGroup = null
        // 外币：优先用凭证上的汇率快照，否则带出该币种上次手工填的值
        draftRateMicro = discEntry?.postings?.firstOrNull { it.origCurrency.isNotEmpty() }?.rateMicro
            ?: 0L
        if (id >= 0) draftTagIds.addAll(store.entryTagIds(id))

        val type = if (draftIncome) AccType.INCOME else AccType.EXPENSE
        // 从搜索页按 entryId 打开（没有 Record 投影）时，单腿表单要把转账 / 收支的
        // 完整草稿从 Entry 还原出来；否则转账会落成金额 0 的支出表单。
        // Record 路径保持原样，避免改动首页既有编辑行为。
        val simple = if (r == null && discEntry != null) {
            SplitLedger.simpleDraft(discEntry, accById, store.baseCurrency)
        } else null
        // 多腿 / 非常规凭证：直接进多腿编辑器，避免单腿表单只取第一条损益腿 + 第一条账户腿而丢腿。
        if (discEntry != null && !SplitLedger.isSimple(discEntry, accById, store.baseCurrency)) {
            draftSplit = true
            draftLegs = SplitLedger.fromEntry(discEntry, accById, store.baseCurrency)
        }
        // 外币凭证单腿表单里的 amountText 是**原币**（hero 显示 $），不能填成折算后的本位币。
        if (r != null && r.currency.isNotEmpty()) {
            amountText = editor.numText(r.origAmount)
        }
        val actualCatId = discEntry?.postings?.firstOrNull {
            val aa = accById[it.accountId]
            aa != null && aa.leaf && aa.isExpenseSide && aa.type == type
        }?.accountId
        draftCatId = actualCatId ?: CategoryOrder.defaultCategory(accs, type)
        // 编辑旧凭证时付款 / 收款账户也必须从分录读回；否则沿用草稿里的默认账户，
        // 原样点 Save 就会把一笔微信支出悄悄挪到现金（3.55 修）。
        val actualAccId = discEntry?.postings?.firstOrNull {
            val aa = accById[it.accountId]
            aa != null && aa.leaf && aa.isBalanceSide
        }?.accountId
        val cash = accs.firstOrNull { it.name == "现金" && it.leaf }
            ?: accs.firstOrNull { it.type == AccType.ASSET && it.leaf }
        draftAccountId = actualAccId ?: if (draftAccountId != 0L && accs.any { it.id == draftAccountId }) {
            draftAccountId
        } else {
            cash?.id ?: 0L
        }
        if (simple != null) {
            draftIncome = simple.income
            draftTransfer = simple.transfer
            if (simple.categoryId != 0L) draftCatId = simple.categoryId
            draftAccountId = simple.accountId
            draftToAccountId = simple.toAccountId
            amountText = editor.numText(simple.amountMinor / 100.0)
            if (simple.rateMicro > 0L) draftRateMicro = simple.rateMicro
        }
        // AI 草稿 / 已有合法字段的预填在默认值之后统一覆盖；普通编辑 / FAB 新建不传。
        prefill?.invoke()
        // 平板：编辑是贴着右边缘的面板（正好盖住首页右栏），列表继续可见/可滚。
        // 手机仍然是 FAB → 全屏的 container transform。
        if (isExpandedWindow()) {
            editingInPane = true
            showEditorPane()
            return
        }
        // 从导入预览等非 Home 页面手工补全时没有 FAB 来源，用普通滑入，不伪造容器起点。
        if (!viaTransform) {
            showPage(3, PageAnim.SLIDE_FORWARD)
            return
        }
        // 记住 Home 的滚动位置：返回 / 保存后重建 Home 时恢复；编辑行的 morph 落点
        // 也依赖同一滚动位置（否则会在顶部找那个旧屏幕坐标，看起来落在第一条上）。
        if (page == 0) homeScrollRestoreY = homeScrollY
        containerTransform(origin, closing = false) {}
        }
    }

    /**
     * 任意可见凭证按 id 打开（含转账 / 期初）；[returnPage] 指定关闭后回哪一页
     * （搜索页 10，Stats 下钻页 11）。默认保持搜索页旧行为。
     */
    fun openEditorEntry(
        entryId: Long,
        origin: View? = null,
        returnPage: Int = SearchPage.PAGE_ID
    ) {
        openEditor(null, origin, entryId = entryId, returnPage = returnPage)
    }

    /** 设置页「汇率」行右侧：`3 / 8` = 已登记币种数 / 外币总数。纯数字，不用翻译。 */
    fun ratesPage(inPane: Boolean = false): View =
        act.run { RatesPage(this, c, store) { showPage(8) }.build(inPane) }

    fun backupsPage(inPane: Boolean = false): View =
        act.run { BackupsPage(this, c, store) { showPage(9) }.build(inPane) }

    fun accountsPage(inPane: Boolean = false, paneWidthPx: Int = 0): View =
        act.run {
            val focusAccounts = accountsOpenAtAccountsSection
            accountsOpenAtAccountsSection = false
            AccountsPage(
                this, c, store,
                onReload = { showPage(4) },
                pendingFrom = pendingTransferFrom,
                onPendingFrom = { pendingTransferFrom = it },
                focusAccounts = focusAccounts
            ).build(inPane, paneWidthPx)
        }

    fun closeEditor() {
        act.run {
        // 面板是独立 overlay，收页时必须一起收掉，否则会浮在首页上
        AmountPad.dismiss()
        val returnPage = editorReturnPage
        if (returnPage == ImportPage.PAGE_ID) aiImportSession?.manualOpenKey = null
        editorReturnPage = 0
        editorOpen = false
        editId = -1L
        draftSplit = false
        draftSplitFromSimple = false
        draftLegs = emptyList()
        // 平板：把右侧面板摘掉，底下的首页原样回来（滚动位置与选中都保留）
        if (editingInPane) {
            editingInPane = false
            dismissEditorPane()
            return
        }
        if (returnPage != 0) {
            showPage(returnPage, PageAnim.SLIDE_BACK)
            return
        }
        containerTransform(fab, closing = true) { editId = -1L }
        }
    }

    /** 首页右栏宽度：详情面板与编辑面板共用，编辑面板正好盖住右栏。 */
    fun homePaneWidthPx(): Int = act.run {
        minOf(dp(Size.paneMax), maxOf(dp(Size.paneMin), (contentWidthPx() * 0.42f).toInt()))
    }

    /** 编辑表单列宽：面板里就是面板宽；手机/全屏时仍是 640dp 上限。 */
    fun editorWidthPx(): Int = act.run {
        if (editingInPane && editorPaneW > 0) editorPaneW else contentWidthPx(form = true)
    }

    /**
     * 平板：把编辑页贴到右边缘，宽度 = 右栏 + 右侧页边距，顶到 AppBar 之下。
     * 背景用左圆角的卡片，右侧贴屏幕边；底下的首页不重建，也不加遮罩。
     */
    fun showEditorPane() {
        act.run {
        dismissEditorPane()
        editorPaneW = homePaneWidthPx()
        val paneW = editorPaneW + dp(Space.l)
        val savedBuilding = buildingPage
        buildingPage = 3
        val ed = editor.editorPage()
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
    }

    fun dismissEditorPane() {
        act.run {
        val v = editorPane ?: return
        editorPane = null
        if (v.parent === host) host.removeView(v)
        fab.visibility = View.VISIBLE
        }
    }

    /**
     * 首页的「结余」tile：平板上开成右栏的报表面板（盖住首页右栏，列表留在左边）；
     * 窄窗口 / 其它情况仍去整页报表。导航轨的「报表」不受影响，仍是整页顶层目的地。
     */
    fun openReports() {
        act.run {
        if (isExpandedWindow() && page == 0 && secondaryPane == null) openSecondaryPane(5)
        else showPage(5)
        }
    }

    /**
     * 平板：把二级页开在右栏。
     *
     * - 宿主是设置(2) / 报表(5)：宿主按「窗口 − 面板」用 [Adaptive.reserveWidthDp] 重排留在左边；
     * - 宿主是首页(0)：首页本身就是 list-detail，不再减列——面板正好盖在首页右栏上（和编辑面板一样）。
     */
    fun openSecondaryPane(p: Int) {
        act.run {
        val parent = paneParentOf(p)
        secondaryPanePage = p
        secondaryPaneParent = parent
        paneTrail.clear()
        // 先按「没有面板」算面板宽，再把它整个留给底页
        val paneW = homePaneWidthPx() + dp(Space.l)
        secondaryPaneW = paneW
        paneOpening = true
        try {
            if (parent == 0) {
                Adaptive.reserveWidthDp = 0
                showPage(0, PageAnim.NONE)
            } else {
                val reserveDp = (paneW / resources.displayMetrics.density + 0.5f).toInt()
                Adaptive.reserveWidthDp = reserveDp
                try {
                    showPage(parent, PageAnim.NONE)
                } finally {
                    Adaptive.reserveWidthDp = reserveDp
                }
            }
        } finally {
            paneOpening = false
        }
        showSecondaryPane()
        }
    }

    fun showSecondaryPane() {
        act.run {
        val p = secondaryPanePage
        if (p < 0) return
        val old = secondaryPane
        val animateIn = (old != null || paneAnimateNext) && Motion.enabled(this)
        paneAnimateNext = false
        paneMotion?.cancel()
        paneMotion = null
        secondaryPane = null
        if (old != null && old.parent === host) host.removeView(old)
        val w = if (secondaryPaneW > 0) secondaryPaneW else homePaneWidthPx() + dp(Space.l)
        val saved = Adaptive.reserveWidthDp
        Adaptive.reserveWidthDp = 0
        val content = try {
            when (p) {
                4 -> accountsPage(inPane = true, paneWidthPx = w)
                5 -> ReportsPage(this, c, store, { showPage(5) }, { showPage(7) }, dimFilters).build(inPane = true)
                6 -> RecurringPage(this, c, store) { showPage(6) }.build(inPane = true)
                7 -> VouchersPage(this, c, store, dimFilters) { showPage(7) }.build(inPane = true)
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
        if (animateIn) {
            // 先设初始态再入栈：第一帧就是 alpha=0 / 右移 16dp，然后 spatial + effects 两条 spring 入场。
            card.alpha = 0f
            card.translationX = dpf(Space.l)
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Space.xs), dp(Space.s), dp(Space.xs), dp(Space.xs))
        }
        head.addView(
            // 48dp 触摸目标 + contentDescription 的返回键（从下钻页回到上一级面板）
            overlayIconButton(this, c, R.drawable.ic_back, L.t("back")) {
                closeSecondaryPane(rebuild = true)
            },
            LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin))
        )
        head.addView(
            txt(secondaryTitle(p), TypeRole.TitleLarge.size, c.onSurface, heavy = true).apply {
                setPadding(dp(Space.m), 0, 0, 0)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        head.addView(
            // 右栏单独的关闭键：清空下钻栈，直接收起整个面板（根层与返回键等价）
            overlayIconButton(this, c, R.drawable.ic_close, L.t("a11y_close")) {
                paneTrail.clear()
                closeSecondaryPane(rebuild = true)
            },
            LinearLayout.LayoutParams(dp(Size.touchMin), dp(Size.touchMin))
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
        if (animateIn) {
            val fromX = dpf(Space.l)
            paneMotion = MotionSpec.runSprings(
                this,
                spatial = M3ESpring.expressiveFastSpatial,
                effects = M3ESpring.expressiveFastEffects,
                onEnd = { paneMotion = null }
            ) { sp, ef ->
                card.alpha = ef
                card.translationX = fromX * (1f - sp)
            }
        }
        }
    }

    fun secondaryTitle(p: Int): String = act.run {
        when (p) {
            4 -> L.t("accounts")
            5 -> L.t("tab_report")
            6 -> L.t("recurring")
            7 -> L.t("vouchers")
            8 -> L.t("rate_label")
            9 -> L.t("backups")
            else -> ""
        }
    }

    fun closeSecondaryPane(rebuild: Boolean) {
        act.run {
        val v = secondaryPane
        paneMotion?.cancel()
        paneMotion = null
        paneAnimateNext = false
        val parent = secondaryPaneParent
        val w = secondaryPaneW
        secondaryPane = null
        secondaryPanePage = -1
        secondaryPaneW = 0
        if (v != null && v.parent === host) host.removeView(v)
        fab.visibility = View.VISIBLE
        if (!rebuild) {
            // 切去别的页：只摘面板，reserve 由调用方重建新页前清掉
            paneTrail.clear()
            Adaptive.reserveWidthDp = 0
            return
        }
        if (paneTrail.isNotEmpty()) {
            // 面板里下钻过：退回到上一层面板（凭证 → 报表）
            secondaryPanePage = paneTrail.removeAt(paneTrail.size - 1)
            secondaryPaneW = w
            secondaryPaneParent = parent
            if (parent != 0) {
                Adaptive.reserveWidthDp = (w / resources.displayMetrics.density + 0.5f).toInt()
            }
            paneAnimateNext = true
            showSecondaryPane()
            return
        }
        paneAnimateNext = false
        Adaptive.reserveWidthDp = 0
        secondaryPaneParent = 0
        // 首页（parent 0）是 overlay：首页本来就在，不用重建；设置 / 报表要恢复整列宽
        if (parent != 0) showPage(parent, PageAnim.NONE)
        }
    }
}
