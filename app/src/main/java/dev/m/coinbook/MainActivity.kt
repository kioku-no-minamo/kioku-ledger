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

class MainActivity : Activity() {

    private lateinit var store: Store
    private lateinit var c: Colors

    private var page = 0
    private var buildingPage = 0
    private var statusInset = 0
    /** 系统手势条高度：编辑器里的内置键盘要留出这段，否则最下一排会被遮住 */
    private var navInset = 0
    private var lastScrollY = 0
    private var abExpanded = 112f   // 由 setAppBarTitle 按有无副标题修正
    private var month: YearMonth = YearMonth.now()

    private lateinit var host: FrameLayout
    private lateinit var nav: View
    private lateinit var fab: ImageView
    /** 宽度 ≥ 600dp：底栏换成左侧 NavigationRail。 */
    private var railMode = false
    /** 高度 < 480dp（手机横屏）：顶栏收成 64dp、不显示副标题。 */
    private var shortWindow = false
    /** 上一次布局用的窗口尺寸；只有尺寸类变了才重建（键盘/焦点变化不重建）。 */
    private var layoutKey = ""
    /** FAB 是否因为首页下滑而收起（只在首页生效）。 */
    private var fabHiddenByScroll = false
    private lateinit var appBar: FrameLayout
    private lateinit var abBig: TextView
    private lateinit var abSmall: TextView
    private lateinit var abSub: TextView

    private val navPills = ArrayList<FrameLayout>()
    private val navIcons = ArrayList<ImageView>()
    private val navLabels = ArrayList<TextView>()
    private var navSel = -1

    private var editId: Long = -1L
    /** 编辑页是否正在显示。page 是在过渡动画结束时才置 3 的，动画中途按返回会误判成首页。 */
    private var editorOpen = false
    private var migrationReport: Migration.Result? = null
    private var draftIncome = false
    private var draftCatId: Long = 0L
    private var draftAccountId: Long = 0L
    private var draftDate: LocalDate = LocalDate.now()
    /**
     * 时刻 `HH:mm`；空串 = 不记时刻。
     *
     * 单独一个字段而不是塞进 `LocalDate`：记账的日期粒度是「哪一天」，
     * 时刻是可选的第二个维度（默认不记，Sprouts 导入的那批才有）。
     */
    private var draftTime: String = ""
    private var timeValue: TextView? = null
    private var amountText = ""
    private var keypadView: View? = null
    private var amountValueView: TextView? = null
    /** 键盘完全展开时的高度（收起动画用它做 0 ↔ h 的插值）。 */
    private var keypadFullHeight = 0
    private var origPriceView: TextView? = null
    private var discountLabel: TextView? = null
    private var draftDiscount: Long = 0L
    /** 折扣备注（可选）：例如「满 100 减 10」。 */
    private var draftDiscountNote = ""
    /**
     * 外币记账时手工填的汇率快照（1 原币 = rate/1e6 本位币）。0 = 还没填。
     * 每次打开表单按「账户币种上次用过的值」带出来，可改。
     */
    private var draftRateMicro: Long = 0L
    private var baseHintView: TextView? = null
    /** 记账类型：支出 / 收入 / 转账 */
    private var draftTransfer = false
    private var draftToAccountId: Long = 0L
    /** 原凭证 → 已退金额；首页整页取一次，记录行用它做标注。 */
    private var refundMarks: Map<Long, Long> = emptyMap()
    /** 有折扣的凭证：entryId → 折扣额（分）。列表里画气泡用。 */
    private var discountMarks: Map<Long, Long> = emptyMap()
    private var keypad: Keypad? = null
    private var draftNote = ""
    private var catGrid: LinearLayout? = null
    private var segExpense: TextView? = null
    private var segIncome: TextView? = null
    private var segTransfer: TextView? = null
    /** 手续费：draftFee 为 0 表示按默认费率算；非 0 表示用户手填 */
    private var draftFee: Long = 0L
    private var feeLabel: TextView? = null
    private var dateValue: TextView? = null

    /** 编辑中的维度（项目 / 商户）：挂在科目腿上，可空。 */
    private var draftProjectId: Long? = null
    private var draftMerchantId: Long? = null
    private val draftTagIds = LinkedHashSet<Long>()

    /** 首页的维度筛选；null = 不看维度。 */
    /**
     * 筛选条件：维度（项目 / 商户 / 标签）+ 快速筛选（某一天 / 只看收支）。
     * 一个列表、语义 AND，chip 行与各页都读这一份。
     */
    private var dimFilters: List<DimFilter> = emptyList()

    /** 只含维度：日历的每日净额只认这一层（它本来就按天分格）。 */
    private val dimOnly: List<DimFilter> get() = dimFilters.filter { it.isDim }

    /** 维度 + 「某一天」：首页三个数字认这一层；方向筛选不参与，否则收入会被筛成 0。 */
    private val dimWithDay: List<DimFilter> get() = dimFilters.filter { it.kind == null }

    /** 选中的日（当月日号）；null = 没选。 */
    private val chosenDay: Int? get() = dimFilters.firstOrNull { it.day != null }?.day

    /** 选中的方向；null = 没筛。 */
    private val chosenKind: FlowKind? get() = dimFilters.firstOrNull { it.kind != null }?.kind

    /**
     * 首页日历是否展开。默认**收起**：展开的六行月历会把「最近记录」整个顶到屏幕外。
     * 存在 Activity 上而不是卡片里——筛选、换页都会重建卡片，卡片自己记不住。
     */
    private var calendarExpanded = false
    /** 统计页口径：0 = 月，1 = 周，2 = 年 */
    private var statsPeriod = 0

    // ---- 宽屏首页的「列表 + 详情」----
    /** ≥840dp 时首页是左右两栏：左列表、右详情/概况。手机上是单列，这些字段保持空。 */
    private var splitMode = false
    /** 右栏当前选中的凭证；-1 = 没选，右栏显示「本月概况」。 */
    private var selectedEntryId = -1L
    private var selectedRecord: Record? = null
    private var paneHost: FrameLayout? = null
    private var overviewPane: View? = null
    /** 列表行 → 视图，选中 / 悬停时改背景用（不重建整页，列表滚动位置不会跳）。 */
    private val rowViews = HashMap<Long, View>()
    private val hoveredRows = HashSet<Long>()
    /** 列表顺序（键盘上下移动选中）与 id → Record。 */
    private val rowOrder = ArrayList<Long>()
    private val rowRecords = HashMap<Long, Record>()
    /** 平板上的编辑是**贴右边栏**的面板（盖住首页右栏），列表在左边继续可见。 */
    private var editingInPane = false
    /** 面板里表单列的宽度（px）。 */
    private var editorPaneW = 0
    private var editorPane: View? = null
    /** 平板右栏的二级页（账户/周期/汇率/备份）；-1 = 没开。 */
    private var secondaryPanePage = -1
    private var secondaryPane: View? = null
    /** 二级页面板的宽度（px）；reserve 也按这个值算，两边必须一致 */
    private var secondaryPaneW = 0
    /** 物理键盘上能直接进金额的字符（`=` 也走 onKeypad，和点键盘一样）。 */
    private val KEY_CHARS = "0123456789+-*/().="

    /** 转账的转出账户。放在 Activity 上而不是页面里：页面每次重建都会换实例。 */
    private var pendingTransferFrom: Long? = null

    /**
     * 底部导航的显示顺序（下标 = 导航项，值 = 页面号）。
     * 页面号沿用旧编号（0 首页 / 1 统计 / 2 设置 / 3 编辑器 / 4 账户与科目），
     * 报表是 5，但导航里排在设置前面。
     */
    private val NAV_PAGES = intArrayOf(0, 1, 5, 2)

    private val REQ_CSV = 1701
    private val REQ_IMPORT = 1702

    /** 维度选择里的「新增」哨兵（id 不会为负）。 */
    private val NEW_DIM = -1L

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        store = Store(this)
        val migrated = store.migrateIfNeeded()
        migrationReport = migrated
        L.lang = store.lang
        L.langPrefProvider = { store.langPref }
        month = YearMonth.now()
        c = AppTheme.of(this, isDark())
        // 周期/分期：启动时补记到今天（凭证日期取到期日），数条数给个提示
        val posted = try { store.postDueRules() } catch (e: Exception) { 0 }
        applySystemBars()
        buildShell()
        layoutKey = layoutKeyOf(resources.configuration)
        showPage(0)
        if (posted > 0) toast(String.format(L.t("recurring_posted"), posted))
    }

    /**
     * 旋转 / 分屏 / 拖动窗口：Activity 不会被重建（manifest 声明了 configChanges），
     * 所以骨架和内容列的宽度必须在这里主动重算。页面号、月份、筛选、草稿都是 Activity
     * 字段，重建骨架后直接重画当前页即可，不会丢状态。
     *
     * 只在窗口尺寸真的变了时重建：焦点、键盘、语言等其它配置变化不触发。
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val key = layoutKeyOf(newConfig)
        if (key == layoutKey) return
        layoutKey = key
        transforming = false
        BottomSheet.dismiss()
        val wasEditor = editorOpen
        val wasSecondary = secondaryPanePage
        editorPane = null
        secondaryPane = null
        secondaryPaneW = 0
        Adaptive.reserveWidthDp = 0
        c = AppTheme.of(this, isDark())
        applySystemBars()
        lastScrollY = 0
        buildShell()
        layoutKey = layoutKeyOf(resources.configuration)
        if (wasEditor && isExpandedWindow()) {
            // 平板：先重建首页，再把编辑面板贴回右栏（草稿字段都在 Activity 上）
            editingInPane = false
            showPage(0, PageAnim.NONE)
            editingInPane = true
            editorOpen = true
            showEditorPane()
        } else if (wasEditor) {
            // 窄了：回到全屏编辑页
            editingInPane = false
            showPage(3, PageAnim.NONE)
        } else if (wasSecondary >= 0) {
            secondaryPanePage = -1
            if (isExpandedWindow()) {
                openSecondaryPane(wasSecondary)
            } else {
                // 变窄 → 整页；返回时还是回设置（面板模式没走过 showPage，pageOrigin 要补上）
                pageOrigin = 2
                showPage(wasSecondary, PageAnim.NONE)
            }
        } else if (page in SUBPAGES && pageOrigin == 2 && isExpandedWindow()) {
            // 变宽：从设置开的二级页整页 → 重新贴回右栏
            openSecondaryPane(page)
        } else {
            showPage(page, PageAnim.NONE)
        }
    }

    private fun layoutKeyOf(cfg: Configuration): String =
        "${cfg.screenWidthDp}x${cfg.screenHeightDp}@${cfg.orientation}"

    override fun onDestroy() {
        Adaptive.reserveWidthDp = 0
        // 切账本会重建 Activity：先把当前库关掉，别让旧连接挂着文件
        if (::store.isInitialized) {
            try { store.db.close() } catch (e: Exception) { }
        }
        super.onDestroy()
    }

    private fun isDark(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private fun applySystemBars() {
        window.statusBarColor = 0x00000000
        window.navigationBarColor = 0x00000000
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
        }
        var flags = window.decorView.systemUiVisibility
        flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            flags or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        } else {
            flags or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
        if (!c.dark) {
            flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                flags = flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            }
        }
        window.decorView.systemUiVisibility = flags
    }

    // ---------------------------------------------------------------- helpers

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
    private fun dpf(v: Float): Float = v * resources.displayMetrics.density

    /** 打开维度筛选面板（M3 bottom sheet，多选 AND）。 */
    private fun openFilterSheet() {
        FilterSheet.show(this, c, store, dimFilters) { picked ->
            dimFilters = picked
            showPage(0)
        }
    }

    private fun money(v: Double): String = moneyText(v, store.currency)

    /** 记账页当前用的币种：转账看转出账户，其余看账户（科目恒本位币）。 */
    private fun draftCurrency(): String =
        store.accountMap()[draftAccountId]?.currency ?: store.baseCurrency

    /**
     * 点金额栏的币种符号：解释「这一笔为什么是这个币种」。
     *
     * 币种**跟着账户走**（账户币种是唯一真相，凭证记的是账户的原币金额），所以这里不能
     * 直接给个币种下拉——那样会造出「账户是 CNY、凭证却被当成 USD」的脏数据。
     * 要记外币，就得去账户页把那个账户的币种改掉（改币种会走 P1c 的重标流程）。
     */
    private fun explainDraftCurrency() {
        val acc = store.accountMap()[draftAccountId]
        val cur = draftCurrency()
        val body = if (cur == store.baseCurrency) {
            String.format(L.t("cur_info_base"), acc?.name ?: "—")
        } else {
            String.format(
                L.t("cur_info_foreign"),
                acc?.name ?: "—",
                cur + " · " + Currencies.symbol(cur),
                Currencies.symbol(store.baseCurrency)
            )
        }
        MdDialog(this, c)
            .title(L.t("cur_info_title"))
            .body(body)
            .negative(L.t("close"))
            .show()
    }

    /** 转账时哪一侧是外币：转出优先（外币 → 本位币），否则看转入。 */
    private fun draftIsForeign(): Boolean = draftCurrency() != store.baseCurrency

    /** 记账页的金额文字：按 [draftCurrency] 的符号与小数位，**不是**本位币。 */
    private fun edMoney(v: Double): String =
        moneyText(Math.round(v * 100), Currencies.symbol(draftCurrency()))

    private fun rateText(): String {
        val cur = draftCurrency()
        val r = draftRateMicro
        return if (r <= 0L) {
            String.format(L.t("rate_unset"), Currencies.symbol(cur), Currencies.symbol(store.baseCurrency))
        } else {
            // 模板里已经有开头的「1」，这里只给符号和数字
            String.format(
                L.t("rate_text"), Currencies.symbol(cur),
                String.format(java.util.Locale.US, "%.4f", r / 1_000_000.0),
                Currencies.symbol(store.baseCurrency)
            )
        }
    }

    private fun lpw(top: Float = 0f, bottom: Float = 0f, height: Int = WRAP): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(MATCH, height).apply {
            topMargin = dp(top)
            bottomMargin = dp(bottom)
        }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val f = currentFocus ?: return
        imm.hideSoftInputFromWindow(f.windowToken, 0)
    }


    // ---------------------------------------------------------------- shell

    private fun buildShell() {
        railMode = Adaptive.useRail(resources.configuration.screenWidthDp)
        shortWindow = Adaptive.isShort(resources.configuration.screenHeightDp)
        val root = FrameLayout(this)
        root.setBackgroundColor(c.surface)

        // host 铺满全屏，顶部 AppBar 与底部导航都叠在它上面（不占布局高度）：
        // 这样收起 AppBar / 隐藏导航时不会引起内容重排，容器变换的几何也保持稳定。
        // 有导航轨时 host 左侧让出 rail 的宽度，页面在剩下的区域里居中。
        host = FrameLayout(this)
        root.addView(host, FrameLayout.LayoutParams(MATCH, MATCH))

        appBar = buildAppBar()
        root.addView(appBar, FrameLayout.LayoutParams(MATCH, dp(AB_EXPANDED), Gravity.TOP))

        // 宽屏用侧边轨道，手机竖屏仍用底栏（M3：两者互斥，不叠加）
        nav = if (railMode) buildRail() else buildNav()
        if (railMode) {
            root.addView(nav, FrameLayout.LayoutParams(dp(Size.railWidth), MATCH, Gravity.START))
        } else {
            root.addView(nav, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
        }

        fab = buildFab()
        val flp = FrameLayout.LayoutParams(dp(Size.fab), dp(Size.fab), Gravity.BOTTOM or Gravity.END)
        flp.rightMargin = dp(Space.l) + contentGutterPx()
        flp.bottomMargin = dp(if (railMode) Size.fabBottomMarginRail else Size.fabBottomMargin)
        root.addView(fab, flp)

        setContentView(root)

        root.setOnApplyWindowInsetsListener { v, insets ->
            val top = insets.systemWindowInsetTop
            val bottom = insets.systemWindowInsetBottom
            host.setPadding(railWidthPx(), top, 0, 0)
            statusInset = top
            // AppBar 横跨整屏，但标题左沿要跟内容列对齐：rail + 留白 + 页边距
            val lead = dp(Space.page) + railWidthPx() + contentGutterPx()
            appBar.setPadding(lead, top, lead, 0)
            applyAppBarHeight(lastScrollY)
            if (railMode) {
                nav.setPadding(0, top + dp(Space.s), 0, dp(Space.s) + bottom)
            } else {
                nav.setPadding(0, dp(Space.xs), 0, dp(Space.xs) + bottom)
            }
            navInset = bottom
            val fabParams = fab.layoutParams as FrameLayout.LayoutParams
            fabParams.bottomMargin =
                dp(if (railMode) Size.fabBottomMarginRail else Size.fabBottomMargin) + bottom
            fabParams.rightMargin = dp(Space.l) + contentGutterPx()
            fab.requestLayout()
            insets
        }
    }

    // ---------------------------------------------------------------- top app bar

    /** LargeTopAppBar：展开 120dp（标题 36 + 副标题），收起 64dp（标题 22）。 */
    private val AB_EXPANDED = 120f   // 带副标题（首页）
    private val AB_COMPACT = 100f    // 只有标题（统计 / 设置）
    private val AB_COLLAPSED = 64f

    /**
     * 大标题收起的滚动距离：**固定 40dp**。
     * 原来按「栏高差」算（148 - 64 = 84dp），得划半个屏幕标题才让开；
     * 手指刚动就该把位置让给内容。
     */
    private val AB_COLLAPSE_SCROLL = 40f

    private fun buildAppBar(): FrameLayout {
        val bar = FrameLayout(this)
        bar.setBackgroundColor(c.surface)

        // 展开态标题：DisplaySmall 36sp + Bold，字距收紧——这是"力量感"的来源
        abBig = txt("", TypeRole.DisplaySmall.size, c.onSurface, heavy = true).apply {
            letterSpacing = -0.5f / 36f
            includeFontPadding = false
            gravity = Gravity.BOTTOM
        }
        bar.addView(abBig, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START).apply {
            bottomMargin = dp(AB_COLLAPSED - 20f + 8f)
        })

        // 收起态标题
        abSmall = txt("", TypeRole.TitleLarge.size, c.onSurface, heavy = true).apply {
            includeFontPadding = false
            alpha = 0f
        }
        bar.addView(abSmall, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START).apply {
            bottomMargin = dp(Space.xl)
        })

        abSub = txt("", TypeRole.BodyMedium.size, c.onSurfaceVariant)
        bar.addView(abSub, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START).apply {
            bottomMargin = dp(Space.l)
        })
        return bar
    }

    private fun setAppBarTitle(title: String, sub: String?) {
        // 矮窗口（手机横屏）里 120dp 的展开态会把内容压到只剩半屏，直接在 64dp 里放小标题
        abExpanded = when {
            shortWindow -> AB_COLLAPSED
            sub.isNullOrEmpty() -> AB_COMPACT
            else -> AB_EXPANDED
        }
        (abBig.layoutParams as FrameLayout.LayoutParams).bottomMargin =
            dp(if (sub.isNullOrEmpty()) 20f else 44f)
        abBig.text = title
        abSmall.text = title
        abSub.text = sub ?: ""
        abSub.visibility = if (!shortWindow && !sub.isNullOrEmpty()) View.VISIBLE else View.GONE
        abBig.visibility = if (shortWindow) View.GONE else View.VISIBLE
        applyAppBarHeight(0)
        setAppBarVisible(true)
    }

    /** 编辑页是全屏目的地：进入时 AppBar 淡出，返回时淡入。 */
    private fun setAppBarVisible(visible: Boolean) {
        appBar.animate().cancel()
        if (!Motion.enabled(this)) {
            appBar.visibility = if (visible) View.VISIBLE else View.GONE
            appBar.alpha = 1f
            return
        }
        val ms = Motion.scaled(this, Motion.SHORT4)
        if (visible) {
            appBar.visibility = View.VISIBLE
            appBar.alpha = 1f
        } else {
            appBar.animate().alpha(0f).setDuration(ms).withEndAction {
                if (page == 3) appBar.visibility = View.GONE
            }.start()
        }
    }

    /** 滚动 0..72dp 之间把大标题栏收成 64dp 的小标题栏。 */
    private fun applyAppBarHeight(scrollY: Int) {
        lastScrollY = scrollY
        // 矮窗口：固定 64dp 收起态，用不到「滚动收起」那套插值
        if (shortWindow) {
            val lp = appBar.layoutParams
            lp.height = dp(AB_COLLAPSED) + statusInset
            appBar.layoutParams = lp
            abBig.alpha = 0f
            abSmall.alpha = 1f
            abSub.alpha = 0f
            return
        }
        // 收起过程比栏高收缩更快（40dp vs 56dp）：栏在 t=1 就到底，内容差不多同时钻进去，
        // 中间最多差 16dp，且那一段是同样的 surface 底色，看不出来
        val range = dpf(AB_COLLAPSE_SCROLL)
        val t = if (range <= 0f) 1f else (scrollY / range).coerceIn(0f, 1f)
        val lp = appBar.layoutParams
        // 栏高 = 内容高度 + 状态栏 inset：否则收起后 64dp 里只剩 16dp，标题会被裁掉
        lp.height = dp(abExpanded - (abExpanded - AB_COLLAPSED) * t) + statusInset
        appBar.layoutParams = lp
        // 大标题向上退场、小标题淡入；副标题在前 40% 先淡出
        abBig.alpha = 1f - (t * 1.6f).coerceIn(0f, 1f)
        abBig.translationY = -dpf(8f) * t
        abSmall.alpha = ((t - 0.35f) / 0.65f).coerceIn(0f, 1f)
        abSub.alpha = 1f - (t / 0.4f).coerceIn(0f, 1f)
    }

    /**
     * 导航显隐：编辑页是全屏目的地，M3 的导航只属于顶层目的地。
     * 底栏从下方落下，导航轨从左侧滑入；两者都是叠在内容上的浮层，不会引起内容重排。
     */
    private fun setNavVisible(visible: Boolean) {
        nav.animate().cancel()
        if (!Motion.enabled(this)) {
            nav.visibility = if (visible) View.VISIBLE else View.GONE
            nav.alpha = 1f
            nav.translationY = 0f
            nav.translationX = 0f
            return
        }
        val ms = Motion.scaled(this, Motion.MEDIUM2)
        val off = if (railMode) dpf(Size.railWidth) else (if (nav.height > 0) nav.height.toFloat() else dpf(72f))
        if (visible) {
            // 已经在位就不要重复播入场动画（每次 showPage 都会调到这里）
            if (nav.visibility == View.VISIBLE && nav.translationY == 0f && nav.translationX == 0f) return
            nav.visibility = View.VISIBLE
            nav.alpha = 0f
            if (railMode) {
                nav.translationX = -off
                nav.animate().alpha(1f).translationX(0f).setDuration(ms)
                    .setInterpolator(Motion.emphasizedDecelerate).start()
            } else {
                nav.translationY = off
                nav.animate().alpha(1f).translationY(0f).setDuration(ms)
                    .setInterpolator(Motion.emphasizedDecelerate).start()
            }
        } else {
            if (railMode) {
                nav.animate().alpha(0f).translationX(-off).setDuration(ms)
                    .setInterpolator(Motion.emphasizedAccelerate)
                    .withEndAction { nav.visibility = View.GONE }
                    .start()
            } else {
                nav.animate().alpha(0f).translationY(off).setDuration(ms)
                    .setInterpolator(Motion.emphasizedAccelerate)
                    .withEndAction { nav.visibility = View.GONE }
                    .start()
            }
        }
    }

    /** 四个顶层目的地：图标与文案（导航条 / 导航轨共用）。 */
    private val NAV_ICONS = intArrayOf(
        R.drawable.ic_home, R.drawable.ic_stats, R.drawable.ui_balance, R.drawable.ic_settings
    )
    private val NAV_KEYS = arrayOf("tab_home", "tab_stats", "tab_report", "tab_settings")

    /**
     * 一个导航项：选中指示器（胶囊）+ 图标 + label。
     *
     * 底栏与导航轨只有尺寸/排布不同（指示器 64→56、内边距、单项高度），
     * 状态、点击、动画都走同一份代码，避免两套导航各写一遍后行为漂移。
     */
    private fun navItem(i: Int, rail: Boolean): View {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            if (rail) {
                setPadding(0, dp(Space.s), 0, dp(Space.s))
            } else {
                setPadding(0, dp(Size.navTop), 0, dp(Size.navBottom))
            }
            isClickable = true
            setOnClickListener {
                // 已经在这一页：不重建、不播页面过渡，但按钮本身要有按一下的反馈
                if (page == NAV_PAGES[i]) {
                    val pill = navPills.getOrNull(i)
                    if (pill != null && Motion.enabled(this@MainActivity)) {
                        pill.animate().cancel()
                        pill.scaleX = 0.88f
                        pill.scaleY = 0.88f
                        pill.animate().scaleX(1f).scaleY(1f)
                            .setDuration(Motion.scaled(this@MainActivity, Motion.SHORT4))
                            .setInterpolator(Motion.emphasizedDecelerate)
                            .start()
                    }
                    return@setOnClickListener
                }
                showPage(NAV_PAGES[i], PageAnim.FADE_THROUGH)
            }
        }
        val pill = FrameLayout(this)
        val icon = ImageView(this).apply {
            setImageResource(NAV_ICONS[i])
            setColorFilter(c.onSurfaceVariant)
        }
        pill.addView(
            icon,
            FrameLayout.LayoutParams(dp(Size.icon), dp(Size.icon), Gravity.CENTER)
        )
        val indicatorW = if (rail) Size.railIndicatorW else Size.navIndicatorW
        item.addView(
            pill,
            LinearLayout.LayoutParams(dp(indicatorW), dp(Size.navIndicatorH))
        )

        // labelMedium：12sp / 500。以前用 400，看着比 M3 弱一档
        val label = txt(L.t(NAV_KEYS[i]), TypeRole.LabelMedium.size, c.onSurfaceVariant, true)
        label.gravity = Gravity.CENTER
        item.addView(
            label,
            LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Size.navLabelGap) }
        )

        navPills.add(pill)
        navIcons.add(icon)
        navLabels.add(label)
        return item
    }

    /** M3 NavigationBar：容器 80dp 高（不含手势区），选中指示器 64×32 胶囊，图标 24dp，label 12sp/500。 */
    private fun buildNav(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(c.surfaceContainer)
            minimumHeight = dp(Size.navBar)
        }
        // 重建骨架时数组要清空，否则旧的 View 还挂在里面，updateNav 会去改已经脱离屏幕的视图
        navPills.clear()
        navIcons.clear()
        navLabels.clear()
        navSel = -1
        for (i in NAV_ICONS.indices) {
            row.addView(navItem(i, false), LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        return row
    }

    /** M3 NavigationRail：80dp 宽，选中指示器 56×32，label 在下；只在 ≥600dp 出现。 */
    private fun buildRail(): LinearLayout {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(c.surface)
        }
        navPills.clear()
        navIcons.clear()
        navLabels.clear()
        navSel = -1
        for (i in NAV_ICONS.indices) {
            col.addView(navItem(i, true), LinearLayout.LayoutParams(MATCH, dp(Size.railItem)))
        }
        return col
    }

    /** 首页下滑收起 FAB、上滑或回到顶部再放出。 */
    private fun setFabScrolled(hidden: Boolean) {
        if (fabHiddenByScroll == hidden) return
        fabHiddenByScroll = hidden
        if (fab.visibility != View.VISIBLE) return
        val dy = fab.height.toFloat() + dp(24f)
        fab.animate().cancel()
        fab.animate()
            .translationY(if (hidden) dy else 0f)
            .alpha(if (hidden) 0f else 1f)
            .setDuration(if (hidden) MotionSpec.stateMs(this) else MotionSpec.pageInMs(this))
            .setInterpolator(if (hidden) MotionSpec.exit else MotionSpec.enter)
            .withEndAction { fab.isClickable = !fabHiddenByScroll }
            .start()
    }

    /** 复位到「可见」状态（切页或重建时用）。 */
    private fun resetFabScroll() {
        // container transform 播放期间由它自己控制 FAB 的透明与位置，这里不要插手，
        // 否则返回动画里 FAB 会「啪」地整块出现，看起来像闪一下。
        if (transforming) return
        fabHiddenByScroll = false
        fab.animate().cancel()
        fab.translationY = 0f
        fab.alpha = 1f
        fab.isClickable = true
    }

    private fun buildFab(): ImageView = ImageView(this).apply {
        setImageResource(R.drawable.ic_add)
        setColorFilter(c.onPrimaryContainer)
        val p = dp(16f)
        setPadding(p, p, p, p)
        background = rippleBg(c.primaryContainer, Shape.L, withAlpha(c.onPrimaryContainer, StateLayer.PRESSED))
        elevation = dpf(3f)
        isClickable = true
        setOnClickListener { openEditor(null) }
        // 长按 → 「更多」面板：转账 / 往来 / 报销 / 期初。
        // 不占底栏（保持 4 个 tab），也不改交易类型，只是把非常规记录收进一个入口。
        setOnLongClickListener {
            MoreSheet.show(this@MainActivity, c, store) { showPage(page) }
            true
        }
        // 按下反馈统一走 pressScale，别在页面里另写一套时长/曲线
        with(Components) { pressScale() }
    }

    private fun updateNav() {
        // 账户与科目是从设置进的二级页面，导航上仍然高亮「设置」
        // 二级页没有自己的 tab：高亮「来的时候点的那一个」（设置→账户 就还亮点在设置上）
        val hi = when {
            page == 3 -> NAV_PAGES.indexOf(0)
            page in SECONDARY_PAGES -> NAV_PAGES.indexOf(pageOrigin)
            else -> NAV_PAGES.indexOf(page)
        }.coerceAtLeast(0)
        for (i in navPills.indices) {
            val sel = i == hi
            navPills[i].background =
                if (sel) roundBg(c.secondaryContainer, Shape.FULL) else null
            navIcons[i].setColorFilter(if (sel) c.onSecondaryContainer else c.onSurfaceVariant)
            if (sel && navSel != hi && Motion.enabled(this)) {
                navPills[i].scaleX = 0.6f
                navPills[i].scaleY = 0.6f
                navPills[i].alpha = 0.4f
                navPills[i].animate().scaleX(1f).scaleY(1f).alpha(1f)
                    .setDuration(MotionSpec.stateMs(this))
                    .setInterpolator(MotionSpec.enter).start()
            }
            navLabels[i].setTextColor(if (sel) c.onSurface else c.onSurfaceVariant)
        }
        navSel = hi
    }

    /** 页面过渡类型：Tab 切换走 fade through，前后导航走 shared axis X。 */
    private enum class PageAnim { NONE, FADE_THROUGH, SLIDE_FORWARD, SLIDE_BACK }

    /** 构建页面时顺带把 AppBar 的标题切过来（标题只在 AppBar 里出现，页面内不再重复）。 */
    private fun buildPage(p: Int): View {
        buildingPage = p
        when (p) {
            0 -> setAppBarTitle(L.t("app_name"), L.t("subtitle"))
            1 -> setAppBarTitle(L.t("tab_stats"), null)
            2 -> setAppBarTitle(L.t("tab_settings"), null)
            4 -> setAppBarTitle(L.t("accounts"), null)
            5 -> setAppBarTitle(L.t("tab_report"), null)
            6 -> setAppBarTitle(L.t("recurring"), null)
            7 -> setAppBarTitle(L.t("vouchers"), null)
            8 -> setAppBarTitle(L.t("rate_label"), null)
            9 -> setAppBarTitle(L.t("backups"), null)
            else -> setAppBarVisible(false)
        }
        return when (p) {
            0 -> homePage()
            1 -> statsPage()
            2 -> settingsPage()
            4 -> accountsPage()
            5 -> ReportsPage(this, c, store, { showPage(5) }, { showPage(7) }, dimFilters).build()
            6 -> RecurringPage(this, c, store) { showPage(6) }.build()
            7 -> VouchersPage(this, c, store, dimFilters) { showPage(7) }.build()
            8 -> ratesPage()
            9 -> backupsPage()
            else -> editorPage()
        }
    }

    /**
     * 二级页面（账户 / 定期 / 凭证 / 汇率）是**从某一页点进来的**，返回时该回到那一页：
     * 从设置进的回设置，从报表进的回报表。以前一律 showPage(0)，等于把来的路丢了。
     *
     * 只记一层：二级页之间不互相跳，够用，也不会像完整栈那样跟底部 tab 打架。
     */
    private val SECONDARY_PAGES = intArrayOf(4, 6, 7, 8, 9)
    private var pageOrigin = 0

    /**
     * 页面根视图的布局：普通页**铺满可用宽度**（大屏不留两侧空档），手机上也是铺满；
     * 表单列的宽度在 [pageScroll] 里单独收窄。
     *
     * 编辑页保持全屏——它的入场/退场是 container transform，按「整页 vs FAB」算的缩放，
     * 页面本身变窄会把落点算歪；表单宽度由 [pageScroll] 在里面收窄。
     */
    private fun pageParams(p: Int): FrameLayout.LayoutParams =
        FrameLayout.LayoutParams(
            if (p == 3) MATCH else contentWidthPx(),
            MATCH,
            // 右侧二级页面板开着时，底页必须贴左（内容宽 = 窗口 − 面板）；
            // 居中会左边留空、右边压到面板底下
            if (secondaryPanePage >= 0 && p != 3) Gravity.START else Gravity.CENTER_HORIZONTAL
        )

    /** 二级页（账户/周期/汇率/备份）在平板上可以从设置页开成右栏面板。 */
    private val SUBPAGES = intArrayOf(4, 6, 8, 9)

    private fun showPage(p: Int, anim: PageAnim = PageAnim.NONE) {
        // 平板右栏编辑：表单里改账户/类型会重建编辑页 → 只重建右栏面板，首页不动
        if (p == 3 && editingInPane) {
            showEditorPane()
            return
        }
        // 面板开着的时候切到别的页：先收面板（等同返回），别把旧面板留在新页上
        if (editingInPane) {
            editingInPane = false
            editorOpen = false
            editId = -1L
            dismissEditorPane()
        }
        // 平板：设置 → 账户/周期/汇率/备份 开在右栏，设置留在左边
        if (p in SUBPAGES) {
            if (secondaryPanePage == p) {
                showSecondaryPane()
                return
            }
            if (isExpandedWindow() && page == 2 && secondaryPane == null) {
                openSecondaryPane(p)
                return
            }
        }
        // 右栏二级页面板开着时去别的页：先收面板
        if (secondaryPane != null) closeSecondaryPane(rebuild = false)
        val old = if (host.childCount > 0) host.getChildAt(0) else null
        // 只记「顶层 → 二级」这一次跃迁；二级页内部重建（保存后 showPage(4)）不改来源
        if (p in SECONDARY_PAGES && page !in SECONDARY_PAGES) pageOrigin = page
        page = p
        // 转账的两步点击只在管理页内成立，离开就作废，避免下次进来还挂着半截状态
        if (p != 4) pendingTransferFrom = null
        hideKeyboard()
        val v = buildPage(p)
        fab.visibility = if (p == 3) View.INVISIBLE else View.VISIBLE
        // 每次重建都复位：新页面滚动位置在顶部，FAB 该出现
        resetFabScroll()
        if (p == 3) setNavVisible(false) else setNavVisible(true)
        updateNav()

        if (!Motion.enabled(this) || anim == PageAnim.NONE || old == null) {
            host.removeAllViews()
            host.addView(v, pageParams(p))
            return
        }

        // 顶栏（标题/副标题）在 buildPage 里已经换成新页的文案。
        // 如果让它立刻显示，就会出现「标题瞬间切换、内容 90ms 后才淡入」的两截感，
        // 所以这里把顶栏一起纳入过渡：先透明，再随新页淡入。
        appBar.alpha = 0f
        fun fadeAppBarIn(delayMs: Long) {
            appBar.animate().alpha(1f)
                .setStartDelay(delayMs)
                .setDuration(Motion.scaled(this, Motion.MEDIUM2))
                .setInterpolator(Motion.standardDecelerate).start()
        }

        when (anim) {
            // 淡出 90ms → 新页淡入并从 92% 放大（M3 fade through）
            PageAnim.FADE_THROUGH -> {
                val outMs = MotionSpec.pageOutMs(this)
                fadeAppBarIn(outMs)
                old.animate().alpha(0f).setDuration(outMs)
                    .setInterpolator(MotionSpec.pageOut).start()
                v.alpha = 0f
                v.scaleX = 0.92f
                v.scaleY = 0.92f
                host.addView(v, pageParams(p))
                v.animate().alpha(1f).scaleX(1f).scaleY(1f)
                    .setStartDelay(outMs)
                    .setDuration(MotionSpec.pageInMs(this))
                    .setInterpolator(MotionSpec.pageIn).start()
                host.postDelayed({
                    if (old.parent === host) host.removeView(old)
                }, outMs + Motion.scaled(this, 40))
            }

            // 新页从右侧 24dp 进入，旧页向左退 16dp（M3 shared axis X）
            PageAnim.SLIDE_FORWARD, PageAnim.SLIDE_BACK -> {
                fadeAppBarIn(0L)
                val dir = if (anim == PageAnim.SLIDE_FORWARD) 1f else -1f
                old.animate()
                    .alpha(0f)
                    .translationX(-dir * dpf(16f))
                    .setDuration(Motion.scaled(this, Motion.MEDIUM1))
                    .setInterpolator(Motion.emphasizedAccelerate).start()
                v.alpha = 0f
                v.translationX = dir * dpf(24f)
                host.addView(v, pageParams(p))
                v.animate()
                    .alpha(1f)
                    .translationX(0f)
                    .setDuration(Motion.scaled(this, Motion.MEDIUM2))
                    .setInterpolator(Motion.emphasizedDecelerate).start()
                host.postDelayed({
                    if (old.parent === host) host.removeView(old)
                }, Motion.scaled(this, Motion.MEDIUM1) + Motion.scaled(this, 40))
            }

            PageAnim.NONE -> Unit
        }
    }

    private var transforming = false

    /**
     * Container transform：目标内容按**最终尺寸**布局，被一个可动画的圆角矩形裁切着露出来。
     *
     * 前进：FAB / 记录行 → 编辑页（内容淡入，源元素淡出）
     * 返回：编辑页 → FAB 位置（内容淡出，FAB 淡入）
     *
     * 与"缩放一个色块"的做法相比：没有非等比缩放导致的圆角变形，内容从第一帧就参与裁切。
     */
    /**
     * 编辑页 ↔ 首页的过渡。
     *
     * 之前用自绘 MorphContainer + 手算矩形做「收进按钮」，需要把 FAB 的窗口坐标换算到
     * host 坐标系，实测落点会偏出一个 bottomMargin，改了几轮都没收敛。现在改成直接用
     * View 自己的变换：以 FAB 中心为 pivot，把整页缩放成按钮大小再淡出/淡入，
     * 坐标全部交给框架，不再有手算矩形的空间。
     */
    private fun containerTransform(origin: View?, closing: Boolean, prepare: () -> Unit) {
        if (transforming) return
        val destPage = if (closing) 0 else 3
        val hostW = host.width.toFloat()
        val hostH = host.height.toFloat()
        if (!Motion.enabled(this) || hostW <= 0f || hostH <= 0f) {
            prepare()
            showPage(destPage, if (closing) PageAnim.SLIDE_BACK else PageAnim.SLIDE_FORWARD)
            return
        }

        // 目标：FAB 的中心与它相对整屏的缩放比例
        val fl = IntArray(2)
        fab.getLocationInWindow(fl)
        val hl = IntArray(2)
        host.getLocationInWindow(hl)
        val cx = fl[0] - hl[0] + fab.width / 2f
        val cy = fl[1] - hl[1] + fab.height / 2f
        val sX = fab.width / hostW
        val sY = fab.height / hostH

        prepare()
        if (!closing) setNavVisible(false)
        transforming = true
        val params = FrameLayout.LayoutParams(MATCH, MATCH)

        if (closing) {
            val editor = if (host.childCount > 0) host.getChildAt(0) else null
            if (editor == null) {
                transforming = false
                showPage(0, PageAnim.SLIDE_BACK)
                return
            }
            host.removeAllViews()
            host.addView(buildPage(0), pageParams(0))
            editor.setBackgroundColor(c.surface)
            host.addView(editor, params)
            editor.pivotX = cx
            editor.pivotY = cy
            fab.visibility = View.VISIBLE
            fab.alpha = 0f

            val anim = ValueAnimator.ofFloat(0f, 1f)
            anim.duration = MotionSpec.containerMs(this)
            anim.interpolator = MotionSpec.enter
            anim.addUpdateListener {
                val t = it.animatedValue as Float
                // 85% 时已经缩到按钮大小，之后停住等按钮淡入
                val pt = (t / 0.85f).coerceIn(0f, 1f)
                editor.scaleX = 1f + (sX - 1f) * pt
                editor.scaleY = 1f + (sY - 1f) * pt
                editor.alpha = 1f - ((t - 0.55f) / 0.45f).coerceIn(0f, 1f)
                fab.alpha = ((t - 0.8f) / 0.2f).coerceIn(0f, 1f)
            }
            anim.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    host.removeView(editor)
                    editor.scaleX = 1f
                    editor.scaleY = 1f
                    editor.alpha = 1f
                    fab.alpha = 1f
                    setNavVisible(true)
                    page = destPage
                    fab.visibility = View.VISIBLE
                    updateNav()
                    transforming = false
                    // 收尾必须复位 FAB 的滚动位移：关闭编辑页这条分支**不走 showPage**，
                    // 进来前首页如果被滚动过（FAB 已下滑收起，translationY = 高度+24），
                    // 返回后 FAB 会停在底栏上、正好盖住第 4 个 tab（设置）。
                    resetFabScroll()
                }
            })
            anim.start()
        } else {
            setNavVisible(false)
            val editor = buildPage(3)
            // 编辑页这次是叠在首页之上做缩放，页面本身没有底色，必须补一个不透明背景，
            // 否则过渡结束后首页会从下面透出来。
            editor.setBackgroundColor(c.surface)
            host.addView(editor, params)
            editor.pivotX = cx
            editor.pivotY = cy
            editor.scaleX = sX
            editor.scaleY = sY
            editor.alpha = 0f
            fab.alpha = 1f

            val anim = ValueAnimator.ofFloat(0f, 1f)
            anim.duration = MotionSpec.containerMs(this)
            anim.interpolator = MotionSpec.enter
            anim.addUpdateListener {
                val t = it.animatedValue as Float
                val pt = ((t - 0.1f) / 0.9f).coerceIn(0f, 1f)
                editor.scaleX = sX + (1f - sX) * pt
                editor.scaleY = sY + (1f - sY) * pt
                editor.alpha = (pt * 1.15f).coerceIn(0f, 1f)
                fab.alpha = 1f - (t / 0.25f).coerceIn(0f, 1f)
            }
            anim.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    editor.scaleX = 1f
                    editor.scaleY = 1f
                    editor.alpha = 1f
                    // 动画期间首页还垫在下面，收尾时摘掉，避免残留 + 透底
                    host.removeAllViews()
                    host.addView(editor, params)
                    page = destPage
                    fab.visibility = View.INVISIBLE
                    updateNav()
                    transforming = false
                }
            })
            anim.start()
        }
    }
    override fun onBackPressed() {
        // 底部面板（金额 / 维度筛选 / 更多）是叠在内容之上的 View，不属于页面栈：
        // 返回键必须先收面板，否则会直接退出页面、面板却还留在屏幕上。
        // 三个面板共用 BottomSheet，这里一次判掉（以前只判了 AmountPad，筛选面板漏了）。
        if (BottomSheet.isShowing()) {
            BottomSheet.dismiss()
            return
        }
        // 过渡动画进行中不响应返回：否则编辑页正在展开时按返回会把 App 关掉
        if (transforming) return
        if (editorOpen || page == 3) {
            closeEditor()
            return
        }
        // 平板右栏的二级页：返回先收它，再回到设置
        if (secondaryPane != null) {
            closeSecondaryPane(rebuild = true)
            return
        }
        // 宽屏首页：返回先取消选中、回到概况，再按才退出 App
        if (page == 0 && selectedEntryId != -1L) {
            clearSelection()
            return
        }
        if (page != 0) {
            showPage(if (page in SECONDARY_PAGES) pageOrigin else 0, PageAnim.SLIDE_BACK)
            return
        }
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    /**
     * 物理键盘（平板 / WSA / 接了键盘的设备）：
     *
     * - **Esc**：和返回键同一条路（先收面板 / 取消选中 / 关 modal）
     * - 编辑页里：数字与 `+ - * / ( ) . =` 直接进金额，退格删字符，回车 = 键盘上的 `=`
     * - 首页（宽屏）：↑ / ↓ 移动选中，回车打开选中项的编辑
     *
     * 正在编辑备注（EditText 有焦点）时不抢按键，让输入法/文本框自己处理。
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_ESCAPE && event.action == KeyEvent.ACTION_UP) {
            onBackPressed()
            return true
        }
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        val typing = currentFocus is EditText
        if (editorOpen && !typing) {
            val ch = keyChar(event)
            if (ch != null) {
                onKeypad(ch)
                setKeypadShown(true)
                return true
            }
            when (event.keyCode) {
                KeyEvent.KEYCODE_DEL -> {
                    onKeypad(Keypad.BACKSPACE)
                    return true
                }
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    onKeypad(Keypad.EQUALS)
                    return true
                }
            }
        }
        if (!editorOpen && page == 0 && splitMode && !BottomSheet.isShowing()) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    moveSelection(1)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    moveSelection(-1)
                    return true
                }
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    val rec = rowRecords[selectedEntryId]
                    if (rec != null) {
                        openEditor(rec, null)
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    /**
     * 按键 → 金额键盘上的字符。
     *
     * 先看 unicodeChar（带 Shift 的 `+ ( )` 靠它），再按 keyCode 兜底——
     * `input keyevent 8` 这类注入事件有时拿不到 unicodeChar，只认 keyCode。
     */
    private fun keyChar(e: KeyEvent): String? {
        val c = e.unicodeChar.toChar()
        if (c in KEY_CHARS) return c.toString()
        val k = e.keyCode
        if (k in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) {
            return ('0' + (k - KeyEvent.KEYCODE_0)).toString()
        }
        if (k in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9) {
            return ('0' + (k - KeyEvent.KEYCODE_NUMPAD_0)).toString()
        }
        return when (k) {
            KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_NUMPAD_ADD -> "+"
            KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> "-"
            KeyEvent.KEYCODE_STAR, KeyEvent.KEYCODE_NUMPAD_MULTIPLY -> "*"
            KeyEvent.KEYCODE_SLASH, KeyEvent.KEYCODE_NUMPAD_DIVIDE -> "/"
            KeyEvent.KEYCODE_PERIOD, KeyEvent.KEYCODE_COMMA, KeyEvent.KEYCODE_NUMPAD_DOT -> "."
            KeyEvent.KEYCODE_NUMPAD_LEFT_PAREN -> "("
            KeyEvent.KEYCODE_NUMPAD_RIGHT_PAREN -> ")"
            KeyEvent.KEYCODE_EQUALS -> "="
            else -> null
        }
    }

    /** 键盘 ↑ / ↓：在首页列表里移动选中，并把那一行滚进可视区。 */
    private fun moveSelection(delta: Int) {
        if (rowOrder.isEmpty()) return
        val cur = rowOrder.indexOf(selectedEntryId)
        val next = if (cur < 0) 0 else (cur + delta).coerceIn(0, rowOrder.size - 1)
        if (next == cur) return
        val rec = rowRecords[rowOrder[next]] ?: return
        selectedEntryId = rec.id
        selectedRecord = rec
        refreshRowPaint()
        showDetailPane(rec)
        rowViews[rec.id]?.let { v ->
            v.requestRectangleOnScreen(android.graphics.Rect(0, 0, v.width, v.height), true)
        }
    }

    /** 鼠标右键菜单：编辑 / 删除。 */
    private fun showRowMenu(r: Record) {
        MdDialog(this, c)
            .title(L.cat(r.category))
            .items(listOf(L.t("edit"), L.t("delete")), -1) { i ->
                if (i == 0) openEditor(r, null) else confirmDelete(r)
            }
            .negative(L.t("close"))
            .show()
    }

    // ---------------------------------------------------------------- common bits

    private fun pageScroll(): Pair<ScrollView, LinearLayout> {
        // 内容从 AppBar 展开高度之下开始；内边距在滚动区内，所以向上滚时会被 AppBar 吃掉，
        // 这正是 LargeTopAppBar "收起" 的视觉效果。
        val topPad = if (buildingPage == 3) Space.l else abExpanded
        // 平板面板 / 手机全屏：编辑表单都在容器内，不需要再让出底栏/FAB 的 96dp
        val bottomPad = if (buildingPage == 3 && isExpandedWindow()) dp(Space.xl) else pageBottomInsetPx()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(Space.page), dp(topPad), dp(Space.page), bottomPad)
        }
        // 编辑页的页面根视图保持全屏（container transform 按整页算缩放），
        // 真正收窄的是里面的表单列：平板面板内 = 面板宽，手机 = 640dp 上限。
        val body: View = if (buildingPage == 3) {
            FrameLayout(this).apply {
                addView(
                    col,
                    FrameLayout.LayoutParams(
                        editorWidthPx(), WRAP, Gravity.CENTER_HORIZONTAL
                    )
                )
            }
        } else {
            col
        }
        val sv = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            // 键盘导航时不要把「整页滚动区」当成焦点目标：默认焦点高亮会盖住半个首页
            isFocusable = false
            defaultFocusHighlightEnabled = false
            addView(body, ViewGroup.LayoutParams(MATCH, WRAP))
        }
        sv.setOnScrollChangeListener { _, _, y, _, _ ->
            if (page == buildingPage) applyAppBarHeight(y)
        }
        return sv to col
    }

    /**
     * 月份条 + 筛选入口，**一行**解决：`‹   Dec 2026   ›  ▣`。
     *
     * 用 FrameLayout 而不是 LinearLayout：月份要落在这一行的**正中**，
     * 而右侧要塞下「›」和「漏斗」两个按钮——用权重拼的话月份会被挤偏一格。
     * 原来这行 + 下面那行「Dimensions」chip 占掉 72dp，现在 48dp。
     */
    private fun monthBar(): FrameLayout {
        // 换月要丢掉「某一天」——日号只对当前这个月有意义，留着会变成「下个月 6 日」的隐身筛选
        fun go(delta: Long) {
            month = month.plusMonths(delta)
            if (dimFilters.any { it.day != null }) dimFilters = dimFilters.filterNot { it.day != null }
            showPage(page)
        }
        val slot = dp(Size.iconButton)
        val bar = FrameLayout(this).apply {
            background = roundBg(0x00000000, Shape.M, c.outlineVariant)
            setPadding(dp(Space.xs), dp(Space.xs), dp(Space.xs), dp(Space.xs))
        }
        bar.addView(
            iconButton(R.drawable.ic_chevron_left) { go(-1) },
            FrameLayout.LayoutParams(slot, slot, Gravity.START or Gravity.CENTER_VERTICAL)
        )
        bar.addView(
            txt(L.monthLabel(month), TypeRole.BodyMedium.size, c.onSurface, true).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                // 两侧各让出「按钮 + 一点」，长月名也不会盖到箭头上
                setPadding(dp(Size.iconButton), 0, dp(Size.iconButton), 0)
            },
            FrameLayout.LayoutParams(MATCH, slot, Gravity.CENTER)
        )
        bar.addView(
            iconButton(R.drawable.ic_chevron_right) { go(1) },
            FrameLayout.LayoutParams(slot, slot, Gravity.END or Gravity.CENTER_VERTICAL).apply {
                marginEnd = slot
            }
        )
        bar.addView(
            iconButton(
                R.drawable.ic_filter,
                tint = if (dimFilters.isEmpty()) c.onSurfaceVariant else c.primary
            ) { openFilterSheet() }.apply {
                contentDescription = L.t(if (dimFilters.isEmpty()) "dimensions" else "filter_title")
            },
            FrameLayout.LayoutParams(slot, slot, Gravity.END or Gravity.CENTER_VERTICAL)
        )
        return bar
    }

    /** 有筛选才出现的 chip 行：入口已经在月份条上，这里只负责「看得见、点得掉」。 */
    private fun filterChipsRow(): View {
        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        for (f in dimFilters) {
            val chip = with(Components) {
                m3InputChip(
                    label = f.label,
                    selected = true,
                    // 维度 chip 点主体继续进面板；日/方向这两种快速筛选点主体就是取消
                    onBody = {
                        if (f.isDim) {
                            openFilterSheet()
                        } else {
                            dimFilters = dimFilters.filterNot { it == f }
                            showPage(0)
                        }
                    },
                    onClose = {
                        dimFilters = dimFilters.filterNot { it == f }
                        showPage(0)
                    },
                    c = c
                )
            }
            chips.addView(chip, LinearLayout.LayoutParams(WRAP, WRAP).apply {
                rightMargin = dp(Space.s)
            })
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
        }
    }

    private fun monthSwitcher(): LinearLayout {
        // M3 里月份切换不是一个自带底色的长胶囊：用 1dp 描边的 outlined 容器，
        // 让它在页面上"退后"，视觉焦点留给金额。
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundBg(0x00000000, Shape.M, c.outlineVariant)
            setPadding(dp(Space.xs), dp(Space.xs), dp(Space.xs), dp(Space.xs))
        }
        // 换月要丢掉「某一天」——日号只对当前这个月有意义，留着会变成「下个月 6 日」的隐身筛选
        fun go(delta: Long) {
            month = month.plusMonths(delta)
            if (dimFilters.any { it.day != null }) dimFilters = dimFilters.filterNot { it.day != null }
            showPage(page)
        }
        val prev = iconButton(R.drawable.ic_chevron_left) { go(-1) }
        val next = iconButton(R.drawable.ic_chevron_right) { go(1) }
        val label = txt(L.monthLabel(month), TypeRole.BodyMedium.size, c.onSurface, true).apply { gravity = Gravity.CENTER }
        row.addView(prev, LinearLayout.LayoutParams(dp(40f), dp(40f)))
        row.addView(label, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(next, LinearLayout.LayoutParams(dp(40f), dp(40f)))
        return row
    }

    private fun iconButton(res: Int, tint: Int = c.onSurface, action: () -> Unit): ImageView =
        ImageView(this).apply {
            setImageResource(res)
            setColorFilter(tint)
            // M3 icon button：24dp 图标装在 40dp 容器里（padding = (40-24)/2 = 8）
            val p = dp((Size.iconButton - Size.icon) / 2f)
            setPadding(p, p, p, p)
            background = rippleBg(0x00000000, Shape.FULL, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { action() }
        }

    private fun sectionLabel(s: String): TextView =
        txt(s, TypeRole.LabelMedium.size, c.onSurfaceVariant, true)

    private fun emptyCard(msg: String): LinearLayout {
        val v = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.l), dp(Space.xxl), dp(Space.l), dp(Space.xxl))
        }
        v.addView(
            txt(msg, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(Space.m), 0, 0)
            }
        )
        return v
    }

    // ---------------------------------------------------------------- home

    private fun homePage(): View {
        refundMarks = store.refundMap()
        discountMarks = store.discountMap()
        rowViews.clear()
        hoveredRows.clear()
        rowOrder.clear()
        rowRecords.clear()
        val (sv, col) = pageScroll()
        // 下滑收起右下角的「+」，上滑或回到顶部再出现，避免挡住列表
        var lastScroll = 0
        sv.setOnScrollChangeListener { _, _, y, _, _ ->
            val dy = y - lastScroll
            if (dy > dp(12f) && y > dp(64f)) {
                setFabScrolled(true)
            } else if (dy < -dp(12f) || y <= dp(8f)) {
                setFabScrolled(false)
            }
            lastScroll = y
            // 这里替换了 pageScroll 里挂的监听器，大标题收起要照旧执行
            if (page == buildingPage) applyAppBarHeight(y)
        }
        // 月份条与筛选入口共用一行（省一整行）；chip 行只在真的有筛选时才出现。
        // 宽屏时它们属于**左栏的列表**；右栏是选中项的详情（没选中时显示本月概况）。
        // 窄屏两栏都指向同一个 col，顺序与以前完全一致。
        val wide = isExpandedWindow()
        val listCol = if (wide) LinearLayout(this).apply { orientation = LinearLayout.VERTICAL } else col
        val overview = if (wide) LinearLayout(this).apply { orientation = LinearLayout.VERTICAL } else col
        listCol.addView(monthBar(), lpw(top = Space.xs))
        if (dimFilters.isNotEmpty()) listCol.addView(filterChipsRow(), lpw(top = Space.s))

        val exp = store.expenseOf(month, dimWithDay)
        val inc = store.incomeOf(month, dimWithDay)

        // 预算：按科目设了就用「已设科目的额度合计 / 这些科目的已花」，没设过才回落到旧的单一总额。
        // （用「全月支出 vs 部分科目额度」比会把没设预算的科目也算成超支，看着莫名其妙。）
        val budgets = store.budgetsOf(month)
        val budgetSpend = store.subjectSpendOf(month, dimWithDay)
        val budgetTotalMinor = if (budgets.isEmpty()) {
            Math.round(store.budget * 100.0)
        } else {
            budgets.values.sum()
        }
        val budgetUsedMinor = if (budgets.isEmpty()) {
            Math.round(exp * 100.0)
        } else {
            budgets.keys.sumOf { budgetSpend[it] ?: 0L }
        }

        // Hero 卡片：XL(28dp) 圆角 + primaryContainer，数字用 700 字重压住版面。
        // 内边距 24 → 16：这块是首屏最贵的地方，收的都是白边。
        // 预算入口从 32dp 的 chip 挪到金额右侧的图标按钮——一个动作不值得占一整行。
        // 整块可点 = 「只看支出」。选中给 2dp 描边，光靠数字没法表达「我正在筛」。
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = if (chosenKind == FlowKind.EXPENSE) {
                roundBg(c.primaryContainer, Shape.XL, c.onPrimaryContainer)
            } else {
                roundBg(c.primaryContainer, Shape.XL)
            }
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
            isClickable = true
            setOnClickListener { toggleKind(FlowKind.EXPENSE) }
        }
        card.addView(txt(expenseLabel(), TypeRole.BodyMedium.size, withAlpha(c.onPrimaryContainer, 0.78f), true))
        val amountRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        amountRow.addView(
            txt(money(exp), TypeRole.DisplaySmall.size, c.onPrimaryContainer, heavy = true).apply {
                setPadding(0, dp(Space.xxs), 0, 0)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        amountRow.addView(
            iconButton(R.drawable.ui_budget, tint = c.onPrimaryContainer) { askBudget() }.apply {
                contentDescription = L.t(if (budgetTotalMinor > 0) "set_budget" else "budget_hint")
            },
            LinearLayout.LayoutParams(dp(Size.iconButton), dp(Size.iconButton)).apply {
                marginStart = dp(Space.s)
            }
        )
        card.addView(amountRow)
        // 已经设了预算才画进度条；没设的话整张卡就是「一个大数字 + 一个按钮」
        if (budgetTotalMinor > 0) {
            card.addView(budgetBlock(budgetUsedMinor / 100.0, budgetTotalMinor / 100.0))
        }
        overview.addView(card, lpw(top = Space.cardGap))

        // 收入 / 结余做成两块 tonal tile：给动态色多两个角色（secondary / tertiary），
        // 也让 hero 卡片不再塞三行信息。
        val tiles = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        tiles.addView(
            statTile(
                incomeLabel(), money(inc), c.secondaryContainer, c.onSecondaryContainer,
                selected = chosenKind == FlowKind.INCOME,
                onClick = { toggleKind(FlowKind.INCOME) }
            ),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { rightMargin = dp(Space.s) }
        )
        // 结余是「往下看」的入口，不是筛选：点它去报表页（净资产 / 账户余额），所以带箭头
        tiles.addView(
            statTile(
                balanceLabel(), money(inc - exp), c.tertiaryContainer, c.onTertiaryContainer,
                onClick = { showPage(5) },
                chevron = true
            ),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(Space.s) }
        )
        overview.addView(tiles, lpw(top = Space.cardGap))

        budgetCard(budgets, budgetSpend)?.let { overview.addView(it, lpw(top = Space.cardGap)) }

        // 日历：默认收起成一行（今天/选中日那一周），点表头展开成整月。
        // 数字只跟维度筛选走（它自己就是按天分的）；点某天 = 把「某一天」加进筛选，再点一次取消。
        overview.addView(
            HomeCalendarCard(
                this, c, store, month, dimOnly, chosenDay,
                expanded = calendarExpanded,
                onToggleExpand = { calendarExpanded = it },
                onPickDay = { toggleDay(it) }
            ),
            lpw(top = Space.cardGap)
        )

        val recs = store.monthRecords(month, dimFilters)
        val entrance = ArrayList<View>()
        val sorted = recs.sortedWith(
            compareByDescending<Record> { it.date }.thenByDescending { it.id }
        )

        // M3 区块标题：titleSmall / onSurfaceVariant，右侧计数用 bodyMedium。
        // 宽屏时它是右栏的第一块，顶部间距跟左栏的 hero card 对齐（都用 cardGap）。
        val head = with(Components) { m3SectionHeader(L.t("recent"), "${sorted.size}", c) }
        listCol.addView(
            head,
            lpw(top = if (wide) Space.s else Space.sectionGap, bottom = Space.xxs)
        )

        if (sorted.isEmpty()) {
            // 「还没有记录」和「筛选后没剩下」是两件事，别用同一句话搪塞
            val msg = if (dimFilters.isEmpty()) L.t("no_records") else L.t("no_match")
            listCol.addView(emptyCard(msg), lpw(top = Space.s))
        } else {
            for (group in sorted.groupBy { it.date }) {
                listCol.addView(dayHeader(group.key, group.value), lpw(top = Space.xl, bottom = Space.xxs))
                for (r in group.value) {
                    val row = recordRow(r)
                    listCol.addView(row, lpw())
                    entrance.add(row)
                    rowOrder.add(r.id)
                    rowRecords[r.id] = r
                }
            }
        }
        splitMode = wide
        if (wide) {
            // 右栏：默认「本月概况」，选中一条后换成详情。宽度 380–560dp（内容的 42%）。
            val paneW = minOf(dp(560f), maxOf(dp(380f), (contentWidthPx() * 0.42f).toInt()))
            val host = FrameLayout(this)
            host.addView(overview, FrameLayout.LayoutParams(MATCH, WRAP))
            overviewPane = overview
            paneHost = host
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(listCol, LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(host, LinearLayout.LayoutParams(paneW, WRAP).apply {
                leftMargin = dp(Space.l)
            })
            col.addView(row)
            // 从编辑页回来时保留选中；重新取一次投影，避免详情里还是旧金额
            val rec = selectedRecord?.let { old -> store.live().firstOrNull { it.id == old.id } }
            if (rec != null) {
                selectedEntryId = rec.id
                selectedRecord = rec
                showDetailPane(rec)
            } else {
                selectedEntryId = -1L
                selectedRecord = null
            }
        } else {
            splitMode = false
            paneHost = null
            overviewPane = null
            selectedEntryId = -1L
            selectedRecord = null
        }
        if (Motion.enabled(this)) {
            entrance.forEachIndexed { i, row ->
                row.alpha = 0f
                row.translationY = dpf(12f)
                row.animate().alpha(1f).translationY(0f)
                    .setStartDelay((i * 22L).coerceAtMost(240L))
                    .setDuration(Motion.scaled(this, Motion.MEDIUM1))
                    .setInterpolator(Motion.standardDecelerate)
                    .start()
            }
        }
        return sv
    }

    /**
     * 收入 / 结余的小卡片：L(16dp) 圆角 + tonal 容器色。
     * 这块存在的意义是让动态色用上 secondary / tertiary 两个角色——
     * 之前全 App 只有 primary 与 secondary 两族颜色，层级自然拉不开。
     */
    /**
     * 首页的一块 tonal tile。
     *
     * - [selected] 用 2dp 描边表示「这条筛选正开着」（不能靠数字表达）；
     * - [onClick] 非空才可点，交给 `rippleBg` 的状态层；
     * - [chevron] 给「点进去还有下一页」的入口（结余 → 报表页）。
     */
    // ---- 宽屏首页：列表 + 详情 ----

    /** 选中一条：右栏换成详情、行高亮；再点同一条取消。编辑面板开着时不响应。 */
    private fun selectEntry(r: Record) {
        if (!splitMode || editingInPane) return
        if (selectedEntryId == r.id) {
            clearSelection()
            return
        }
        selectedEntryId = r.id
        selectedRecord = r
        refreshRowPaint()
        showDetailPane(r)
        // 让方向键从这里继续走（焦点 = 选中）
        rowViews[r.id]?.requestFocus()
    }

    /** 回到「本月概况」，并清掉选中态。 */
    private fun clearSelection() {
        selectedEntryId = -1L
        selectedRecord = null
        refreshRowPaint()
        val host = paneHost ?: return
        val overview = overviewPane ?: return
        host.removeAllViews()
        host.addView(overview, FrameLayout.LayoutParams(MATCH, WRAP))
    }

    private fun showDetailPane(r: Record) {
        val host = paneHost ?: return
        host.removeAllViews()
        host.addView(
            HomeDetail.build(
                this, c, store, r,
                onEdit = { openEditor(r, null) },
                onDelete = { confirmDelete(r) },
                onClose = { clearSelection() }
            ),
            FrameLayout.LayoutParams(MATCH, WRAP)
        )
    }

    /** 选中态用 secondaryContainer 圆角底；未选中的行保持水波纹。 */
    private fun refreshRowPaint() {
        for ((id, v) in rowViews) {
            v.background = if (id == selectedEntryId) {
                roundBg(c.secondaryContainer, Shape.M)
            } else {
                rippleBg(0x00000000, 0f, withAlpha(c.onSurface, StateLayer.PRESSED))
            }
        }
    }

    /** 鼠标悬停（WSA / 桌面）：只叠一层 6% 的 foreground，不抢选中态与按压反馈。 */
    private fun setRowHover(id: Long, hovered: Boolean) {
        if (hovered) hoveredRows.add(id) else hoveredRows.remove(id)
        val v = rowViews[id] ?: return
        v.foreground = if (hovered && id != selectedEntryId) {
            roundBg(withAlpha(c.onSurface, 0.06f), Shape.M)
        } else {
            null
        }
    }

    private fun statTile(
        label: String,
        value: String,
        container: Int,
        on: Int,
        selected: Boolean = false,
        onClick: (() -> Unit)? = null,
        chevron: Boolean = false
    ): LinearLayout {
        val v = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = when {
                selected -> roundBg(container, Shape.L, on)
                onClick != null -> rippleBg(container, Shape.L, withAlpha(on, StateLayer.PRESSED))
                else -> roundBg(container, Shape.L)
            }
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
            if (onClick != null) {
                isClickable = true
                setOnClickListener { onClick() }
            }
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(
            txt(label, TypeRole.BodySmall.size, withAlpha(on, 0.8f), true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        if (chevron) {
            head.addView(
                ImageView(this).apply {
                    setImageResource(R.drawable.ic_chevron_right)
                    setColorFilter(withAlpha(on, 0.8f))
                },
                LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall))
            )
        }
        v.addView(head)
        v.addView(
            txt(value, TypeRole.TitleLarge.size, on, heavy = true).apply { setPadding(0, dp(Space.xs), 0, 0) }
        )
        return v
    }

    /** 选了某一天时，三个数字的抬头换成「那一天」，免得「本月支出」下面躺着一个日数字。 */
    private fun daySuffix(): String? =
        chosenDay?.let { d -> L.dateShort(month.atDay(d)) }

    private fun expenseLabel(): String =
        daySuffix()?.let { String.format(L.t("expense_on"), it) } ?: L.t("expense_month")

    private fun incomeLabel(): String =
        daySuffix()?.let { String.format(L.t("income_on"), it) } ?: L.t("income_month")

    private fun balanceLabel(): String =
        daySuffix()?.let { String.format(L.t("balance_on"), it) } ?: L.t("balance")

    /**
     * 日历点某天：同一天再点一次取消，换一天就是替换。
     * 日号只在当前月有意义，所以换月时会清掉（见 [monthSwitcher]）。
     */
    private fun toggleDay(dayOfMonth: Int) {
        val already = chosenDay == dayOfMonth
        dimFilters = dimFilters.filterNot { it.day != null } +
            if (already) {
                emptyList()
            } else {
                listOf(
                    DimFilter(
                        isProject = false,
                        id = dayOfMonth.toLong(),
                        label = L.dateShort(month.atDay(dayOfMonth)),
                        day = dayOfMonth
                    )
                )
            }
        showPage(0)
    }

    /** 点顶部「支出 / 收入」：切换方向筛选（两者互斥），再点一次取消。 */
    private fun toggleKind(kind: FlowKind) {
        val already = chosenKind == kind
        dimFilters = dimFilters.filterNot { it.kind != null } +
            if (already) {
                emptyList()
            } else {
                listOf(
                    DimFilter(
                        isProject = false,
                        id = if (kind == FlowKind.EXPENSE) 1L else 2L,
                        label = L.t(if (kind == FlowKind.EXPENSE) "only_expense" else "only_income"),
                        kind = kind
                    )
                )
            }
        showPage(0)
    }

    private fun budgetBlock(exp: Double, total: Double): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(Space.l), 0, 0)
            isClickable = true
            setOnClickListener { askBudget() }
        }
        val over = exp > total
        val left = total - exp

        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(
            txt("${L.t("budget")} ${money(total)}", TypeRole.BodySmall.size, withAlpha(c.onPrimaryContainer, 0.75f)),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        top.addView(
            txt(
                "${if (over) L.t("budget_over") else L.t("budget_left")} ${money(abs(left))}",
                11.5f,
                if (over) c.error else c.onPrimaryContainer,
                true
            )
        )
        wrap.addView(top)

        val bar = BarView(this).apply {
            trackColor = withAlpha(c.onPrimaryContainer, 0.22f)
            fillColor = if (over) c.error else c.onPrimaryContainer
            ratio = if (total > 0) (exp / total).toFloat() else 0f
        }
        wrap.addView(bar, LinearLayout.LayoutParams(MATCH, dp(Space.s)).apply { topMargin = dp(Space.s) })
        return wrap
    }

    /**
     * 按科目的预算进度：只有设了科目预算才出现。
     * 每行 = 科目名 + 已花/额度 + 细进度条（超支整行转 error 色）。
     */
    private fun budgetCard(budgets: Map<Long, Long>, spend: Map<Long, Long>): View? {
        if (budgets.isEmpty()) return null
        val accs = store.accountMap()

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainer, Shape.L)
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
        }
        box.addView(sectionLabel(L.t("budget")).apply { setPadding(0, 0, 0, dp(Space.xs)) })
        for ((accId, limit) in budgets.entries.sortedBy { it.key }) {
            val a = accs[accId] ?: continue
            val used = spend[accId] ?: 0L
            val over = used > limit
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(Space.s), 0, dp(Space.s))
            }
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            line.addView(txt(accountLabel(a), TypeRole.BodyMedium.size, c.onSurface), LinearLayout.LayoutParams(0, WRAP, 1f))
            line.addView(
                txt(
                    money(used / 100.0) + " / " + money(limit / 100.0),
                    12.5f,
                    if (over) c.error else c.onSurfaceVariant,
                    true
                )
            )
            row.addView(line)
            row.addView(
                BarView(this).apply {
                    trackColor = withAlpha(c.outlineVariant, 0.5f)
                    fillColor = if (over) c.error else c.primary
                    ratio = if (limit > 0) (used.toFloat() / limit) else 0f
                },
                LinearLayout.LayoutParams(MATCH, dp(Space.s)).apply { topMargin = dp(Space.s) }
            )
            box.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        return box
    }

    private fun dayHeader(dateKey: String, list: List<Record>): View {
        val v = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val d = try {
            LocalDate.parse(dateKey)
        } catch (e: Exception) {
            LocalDate.now()
        }
        val dayExp = list.filter { !it.income }.sumOf { it.amount }
        val dayInc = list.filter { it.income }.sumOf { it.amount }
        val txtRight = if (dayExp > 0) "-" + money(dayExp) else if (dayInc > 0) "+" + money(dayInc) else ""
        // M3 列表子标题：与区块标题同档（titleSmall / onSurfaceVariant）
        v.addView(
            txt(L.dayLabel(d), TypeRole.TitleSmall.size, c.onSurfaceVariant, true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        v.addView(txt(txtRight, TypeRole.BodyMedium.size, c.onSurfaceVariant))
        return v
    }

    private fun recordRow(r: Record): LinearLayout {
        // M3 列表项：**不**给每行套容器，平铺在 surface 上，靠 72dp 行高和留白分隔。
        // 之前每笔账都是一个圆角卡片，整页像一堆积木叠在一起，视觉上又碎又重。
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rippleBg(0x00000000, 0f, withAlpha(c.onSurface, StateLayer.PRESSED))
            minimumHeight = dp(Size.listRowTwoLine)
            setPadding(0, dp(Size.listRowVertical), 0, dp(Size.listRowVertical))
            isClickable = true
            // 宽屏：点一行是「选中」，详情进右栏；手机上仍然直接进编辑页
            setOnClickListener { if (splitMode) selectEntry(r) else openEditor(r, this) }
            setOnLongClickListener {
                confirmDelete(r)
                true
            }
            setOnHoverListener { _, ev ->
                when (ev.action) {
                    android.view.MotionEvent.ACTION_HOVER_ENTER -> setRowHover(r.id, true)
                    android.view.MotionEvent.ACTION_HOVER_EXIT -> setRowHover(r.id, false)
                }
                true
            }
            // 鼠标右键：编辑 / 删除（WSA 或接了鼠标的平板）
            setOnContextClickListener {
                showRowMenu(r)
                true
            }
            // 物理键盘：方向键在这里是「焦点移动」，拿到焦点就等于选中
            isFocusable = true
            defaultFocusHighlightEnabled = false
            setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus && splitMode && selectedEntryId != r.id) {
                    selectedEntryId = r.id
                    selectedRecord = r
                    refreshRowPaint()
                    showDetailPane(r)
                }
            }
        }
        rowViews[r.id] = row
        if (selectedEntryId == r.id) row.background = roundBg(c.secondaryContainer, Shape.M)
        val cc = categoryColor(this, r.category, c)
        val badge = ImageView(this).apply {
            setImageResource(categoryIconRes(r.category))
            setColorFilter(cc)
            background = roundBg(categoryContainer(this@MainActivity, r.category, c), Shape.FULL)
            setPadding(dp(Space.s), dp(Space.s), dp(Space.s), dp(Space.s))
        }
        row.addView(badge, LinearLayout.LayoutParams(dp(Size.avatar), dp(Size.avatar)))

        val mid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(Space.m), 0, dp(Space.s), 0)
        }
        mid.addView(txt(L.cat(r.category), TypeRole.BodyLarge.size, c.onSurface, true))
        // 第二行：维度 · 标签 · 备注 · 退款标注（都可能为空，拼在一起省一行高度）
        val refunded = refundMarks[r.id] ?: 0L
        val discount = discountMarks[r.id] ?: 0L
        // 备注里的换行压成空格再拼：否则多行备注在列表里只显示第一行，看着像被截断
        val noteOneLine = r.note.replace(Regex("[\\r\\n]+"), " ").trim()
        // 有时刻就显示在副行最前面（Sprouts 导入的记录精确到分钟）
        val timeLabel = store.db.entry(r.id)?.timeMin?.takeIf { it.isNotEmpty() } ?: ""
        val second = listOf(timeLabel, r.dimLabel, store.tagLabelOf(r.id), noteOneLine)
            .filter { it.isNotEmpty() }.joinToString(" · ")
        if (second.isNotEmpty()) {
            mid.addView(
                txt(second, TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                }
            )
        }
        // 退款 / 折扣用气泡标出来：写在副行的逗号串里既看不见金额，也容易和备注糊在一起
        if (refunded > 0L || discount > 0L) {
            val pills = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(Space.xs), 0, 0)
            }
            if (discount > 0L) {
                pills.addView(
                    with(Components) {
                        m3StatusPill(
                            String.format(L.t("pill_discount"), money(discount / 100.0)),
                            c.tertiaryContainer, c.onTertiaryContainer
                        )
                    },
                    LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = dp(Space.xs) }
                )
            }
            if (refunded > 0L) {
                pills.addView(
                    with(Components) {
                        m3StatusPill(
                            String.format(L.t("pill_refund"), money(refunded / 100.0)),
                            c.secondaryContainer, c.onSecondaryContainer
                        )
                    },
                    LinearLayout.LayoutParams(WRAP, WRAP)
                )
            }
            mid.addView(pills, LinearLayout.LayoutParams(WRAP, WRAP))
        }
        row.addView(mid, LinearLayout.LayoutParams(0, WRAP, 1f))

        // 外币凭证按**原币**显示（`-$14.90`），折成本位币的 ≈ 只在详情页看
        val shown = if (r.currency.isNotEmpty()) {
            (if (r.income) "+" else "-") +
                Currencies.format(Math.round(r.origAmount * 100), r.currency, L.moneyLocale())
        } else {
            (if (r.income) "+" else "-") + money(r.amount)
        }
        row.addView(
            txt(
                shown,
                16f,
                if (r.income) c.tertiary else c.onSurface,
                medium = true,
                heavy = true
            )
        )
        return row
    }

    // ---------------------------------------------------------------- stats

    /** 统计页的区间说明：2026-11-30 至 2026-12-06（本周）。 */
    private fun rangeText(from: LocalDate, to: LocalDate): String =
        String.format(L.t("stats_range"), from.toString(), to.toString())

    private fun statsPage(): View {
        val (sv, col) = pageScroll()
        // 宽屏（≥840dp）：左栏是「口径 + 环形图 + 趋势」，右栏是分类明细。
        // 左栏限宽（≤480dp），环形图不会躺在一张 800dp 的空卡里；窄屏两栏都指向 col。
        val wide = isExpandedWindow()
        val charts = if (wide) LinearLayout(this).apply { orientation = LinearLayout.VERTICAL } else col
        val list = if (wide) LinearLayout(this).apply { orientation = LinearLayout.VERTICAL } else col

        // 口径切换：月 / 周 / 年。周取本周（周一至周日），年取所选月份的年份。
        // M3 segmented button：40dp 高、FULL 圆角、选中段带勾选图标
        val seg = with(Components) {
            m3SegmentedButton(
                listOf(
                    L.t("stats_period_month"),
                    L.t("stats_period_week"),
                    L.t("stats_period_year")
                ),
                statsPeriod,
                c
            ) { i ->
                statsPeriod = i
                showPage(page)
            }
        }
        charts.addView(seg, lpw(top = Space.l))
        if (statsPeriod == 0) charts.addView(monthSwitcher(), lpw(top = 10f))

        val today = LocalDate.now()
        val range: Pair<java.time.LocalDate, java.time.LocalDate> = when (statsPeriod) {
            1 -> today.with(java.time.DayOfWeek.MONDAY).let { it to it.plusDays(6) }
            2 -> LocalDate.of(month.year, 1, 1) to LocalDate.of(month.year, 12, 31)
            else -> month.atDay(1) to month.atEndOfMonth()
        }
        charts.addView(
            txt(rangeText(range.first, range.second), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setPadding(dp(Space.xs), dp(Space.s), 0, 0)
            },
            lpw()
        )

        // 统计只算支出；筛选维度/标签时跟首页保持一致
        val exp = store.recordsIn(range.first, range.second, dimFilters).filter { !it.income }
        val total = exp.sumOf { it.amount }
        if (exp.isEmpty()) {
            col.addView(emptyCard(L.t("stats_no_data")), lpw(top = 16f))
            return sv
        }

        val byCat = exp.groupBy { it.category }
            .map { it.key to it.value.sumOf { r -> r.amount } }
            .sortedByDescending { it.second }

        val donutCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
        }
        val donut = DonutView(this).apply {
            emptyColor = withAlpha(c.onSurfaceVariant, 0.12f)
            cTop = c.onSurface
            cSub = c.onSurfaceVariant
            centerTop = money(total)
            centerSub = L.t("total")
        }
        donut.setData(byCat.map { it.second.toFloat() to categoryColorChart(this, it.first, c) })
        donutCard.addView(donut, LinearLayout.LayoutParams(MATCH, dp(210f)))

        val avgRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(Space.m), 0, 0)
        }
        val days = when (statsPeriod) {
            1 -> 7
            2 -> range.second.dayOfYear
            else -> LocalDate.now().let { now ->
                if (YearMonth.from(now) == month) now.dayOfMonth else month.lengthOfMonth()
            }
        }
        avgRow.addView(statLine(L.t("stats_avg"), money(total / days.coerceAtLeast(1))), LinearLayout.LayoutParams(0, WRAP, 1f))
        avgRow.addView(statLine(L.t("stats_count"), "${exp.size}"), LinearLayout.LayoutParams(0, WRAP, 1f))
        donutCard.addView(avgRow)

        val listCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
        }
        listCard.addView(sectionLabel(L.t("stats_by_cat")))
        for (item in byCat) {
            listCard.addView(catRow(item.first, item.second, total))
        }

        // 宽屏（≥840dp）：左栏「口径 + 环形图 + 趋势」，右栏分类明细；两栏顶部对齐。
        // 窄屏保持原来的单列顺序（环形图 → 明细 → 趋势）。
        charts.addView(donutCard, lpw(top = 14f))
        list.addView(listCard, lpw(top = if (wide) Space.l else 12f))

        val trendCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.m))
        }
        trendCard.addView(
            sectionLabel(
                when (statsPeriod) {
                    1 -> L.t("stats_trend_week")
                    2 -> L.t("stats_trend_year")
                    else -> L.t("stats_trend")
                }
            )
        )
        val trend = TrendView(this).apply {
            barColor = withAlpha(c.primary, 0.45f)
            barColorCurrent = c.primary
            labelColor = c.onSurfaceVariant
        }
        // 趋势图跟随口径：月看最近 6 个月，周看最近 8 周，年看最近 5 年
        when (statsPeriod) {
            1 -> {
                val thisWeek = today.with(java.time.DayOfWeek.MONDAY)
                for (i in 0..7) {
                    val from = thisWeek.minusWeeks((7 - i).toLong())
                    val to = from.plusDays(6)
                    trend.labels.add("${from.monthValue}/${from.dayOfMonth}")
                    trend.values.add(store.recordsIn(from, to, dimFilters).filter { !it.income }.sumOf { it.amount }.toFloat())
                }
            }
            2 -> {
                for (i in 0..4) {
                    val y = month.year - (4 - i)
                    val from = LocalDate.of(y, 1, 1)
                    val to = LocalDate.of(y, 12, 31)
                    trend.labels.add(y.toString())
                    trend.values.add(store.recordsIn(from, to, dimFilters).filter { !it.income }.sumOf { it.amount }.toFloat())
                }
            }
            else -> for (i in 0..5) {
                val m = month.minusMonths((5 - i).toLong())
                trend.labels.add(L.shortMonth(m))
                trend.values.add(store.expenseOf(m).toFloat())
            }
        }
        trendCard.addView(trend, LinearLayout.LayoutParams(MATCH, dp(150f)).apply { topMargin = dp(Space.m) })
        charts.addView(trendCard, lpw(top = 12f))
        if (wide) {
            // 左栏限宽：环形图与趋势都是 210/150dp 高的自绘图，给 800dp 宽只会中间一个小圆。
            val chartsW = minOf(dp(480f), ((contentWidthPx() - dp(Space.l)) * 0.45f).toInt())
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(charts, LinearLayout.LayoutParams(chartsW, WRAP))
            row.addView(list, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                leftMargin = dp(Space.l)
            })
            col.addView(row)
        }
        return sv
    }

    private fun statLine(label: String, value: String): LinearLayout {
        val v = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        v.addView(txt(label, TypeRole.BodySmall.size, c.onSurfaceVariant))
        v.addView(txt(value, TypeRole.BodyMedium.size, c.onSurface, true).apply { setPadding(0, dp(Space.xs), 0, 0) })
        return v
    }

    private fun catRow(key: String, value: Double, total: Double): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(Space.m), 0, 0)
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val cc = categoryColorChart(this, key, c)
        val dot = View(this).apply { background = roundBg(cc, Shape.FULL) }
        top.addView(dot, LinearLayout.LayoutParams(dp(9f), dp(9f)))
        top.addView(
            txt(L.cat(key), TypeRole.BodyMedium.size, c.onSurface).apply { setPadding(dp(Space.s), 0, 0, 0) },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        top.addView(txt(money(value), TypeRole.BodyMedium.size, c.onSurface, true))
        val pct = if (total > 0) (value / total * 100).toInt() else 0
        top.addView(txt("  $pct%", TypeRole.BodySmall.size, c.onSurfaceVariant))
        wrap.addView(top)

        val bar = BarView(this).apply {
            trackColor = withAlpha(c.onSurfaceVariant, 0.14f)
            fillColor = cc
            ratio = if (total > 0) (value / total).toFloat() else 0f
        }
        wrap.addView(bar, LinearLayout.LayoutParams(MATCH, dp(Space.s)).apply { topMargin = dp(Space.s) })
        return wrap
    }

    // ---------------------------------------------------------------- settings

    private fun settingsPage(): View {
        val (sv, col) = pageScroll()

        val g1 = cardBox()
        g1.addView(
            settingRow(
                L.t("language"),
                when (store.langPref) {
                    null -> L.t("lang_system")
                    "en" -> "English"
                    "ja" -> "日本語"
                    "la" -> "Latina"
                    else -> "中文"
                },
                iconRes = R.drawable.ui_language
            ) { askLanguage() }
        )
        g1.addView(divider(56f))
        // 本位币：v13 起它是 meta 里的一行，不再是「换个符号」的开关。
        // 真切换要重算/折算历史（P3），这里先只读并说明
        g1.addView(
            settingRow(
                L.t("currency"),
                "${store.baseCurrency} · ${store.currency}",
                iconRes = R.drawable.ui_currency
            ) { askBaseCurrency() }
        )
        g1.addView(divider(56f))
        // 汇率表：这一行只说「登记了几个币种」，真正的表在二级页里（逐币种可改可清）
        g1.addView(
            settingRow(L.t("rate_label"), rateCountText(), iconRes = R.drawable.ui_rate) {
                showPage(8, PageAnim.SLIDE_FORWARD)
            }
        )
        g1.addView(divider(56f))
        g1.addView(
            settingRow(
                L.t("set_budget"),
                store.budgetTotalOf(month).let { if (it > 0) money(it / 100.0) else "—" },
                iconRes = R.drawable.ui_budget
            ) { askBudget() }
        )

        val g0 = cardBox()
        g0.addView(settingRow(L.t("accounts"), "", iconRes = R.drawable.ui_budget) { showPage(4) })
        g0.addView(divider(56f))
        g0.addView(
            settingRow(
                L.t("recurring"),
                store.rules().count { it.active }.let { if (it > 0) "$it" else "" },
                iconRes = R.drawable.ui_sync
            ) { showPage(6) }
        )
        g0.addView(divider(56f))
        g0.addView(settingRow(L.t("books"), store.book.displayName(), iconRes = R.drawable.ui_info) { askBooks() })

        val g2 = cardBox()
        g2.addView(settingRow(L.t("export"), "${store.live().size}", iconRes = R.drawable.ui_export) { exportCsv() })
        g2.addView(divider(56f))
        g2.addView(settingRow(L.t("import_csv"), "", iconRes = R.drawable.ui_import) { importCsv() })
        g2.addView(divider(56f))
        // 备份与恢复：快照只在本机，跟导出/导入不是一回事（那是搬数据，这是回滚）
        g2.addView(
            settingRow(L.t("backups"), store.backups().size.let { if (it > 0) "$it" else "" },
                iconRes = R.drawable.ui_history) { showPage(9, PageAnim.SLIDE_FORWARD) }
        )
        g2.addView(divider(56f))
        g2.addView(settingRow(L.t("clear"), "", c.error, iconRes = R.drawable.ui_delete) { confirmClear() })

        val g4 = cardBox()
        g4.addView(cardHeader(L.t("dav_section")))
        g4.addView(settingRow(L.t("dav_url"), davLabel(), iconRes = R.drawable.ui_cloud) { askDav() })
        g4.addView(divider(56f))
        g4.addView(settingRow(L.t("dav_sync_now"), lastSyncText(), iconRes = R.drawable.ui_sync) { runSync() })

        val g3 = cardBox()
        // 版本号挪到标题行右侧：原来卡在卡片底部，孤零零一行、跟谁都不成组。
        // 长按它跑真机自检（adb logcat -s CoinbookSelfTest），位置换了，手势不变。
        g3.addView(
            cardHeader(
                L.t("about"),
                trailing = "${L.t("version")} ${AppInfo.versionName(this)}",
                onTrailingLongClick = {
                    SelfTest.run(store)
                    toast(L.t("saved"))
                }
            )
        )
        g3.addView(
            txt(L.t("about_text"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                // 左沿与标题、行图标对齐（卡内边距之外再让 16dp），整张卡只有一条左沿；
                // 下沿不留白，交给下面那行的 topMargin——两段之间的呼吸要跟 WebDAV 卡的「标题→行」一致
                setPadding(dp(Space.l), 0, dp(Space.l), 0)
                setLineSpacing(dpf(4f), 1f)
            }
        )
        // 段落与下面这行之间不再画线：这里的线是「区块分隔」，而上下的行长着行间分隔线，
        // 同一张卡里两种线并存才显得杂。靠留白分组。
        g3.addView(
            settingRow(L.t("changelog"), "", iconRes = R.drawable.ui_history) { showChangelog() },
            lpw(top = Space.s)
        )

        // 宽屏（≥840dp）：设置页排两列；超宽（≥1200dp）排三列，别让一行拉出 1600dp。
        // 左列是「怎么说 / 怎么记」，中列是「管理 / 同步」，右列是「关于」。
        // 手机与窄平板上仍是单列，顺序与以前完全一致。
        when {
            isWideWindow() -> {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                val col1 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                val col2 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                val col3 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                col1.addView(g1, lpw(top = 14f))
                col1.addView(g2, lpw(top = 12f))
                col2.addView(g0, lpw(top = 14f))
                col2.addView(g4, lpw(top = 12f))
                col3.addView(g3, lpw(top = 14f))
                row.addView(col1, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                    rightMargin = dp(Space.m)
                })
                row.addView(col2, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                    rightMargin = dp(Space.m)
                })
                row.addView(col3, LinearLayout.LayoutParams(0, WRAP, 1f))
                col.addView(row)
            }
            isExpandedWindow() -> {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                val right = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                left.addView(g1, lpw(top = 14f))
                left.addView(g2, lpw(top = 12f))
                right.addView(g0, lpw(top = 14f))
                right.addView(g4, lpw(top = 12f))
                right.addView(g3, lpw(top = 12f))
                row.addView(left, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                    rightMargin = dp(Space.m)
                })
                row.addView(right, LinearLayout.LayoutParams(0, WRAP, 1f))
                col.addView(row)
            }
            else -> {
                col.addView(g1, lpw(top = 14f))
                col.addView(g0, lpw(top = 12f))
                col.addView(g2, lpw(top = 12f))
                col.addView(g4, lpw(top = 12f))
                col.addView(g3, lpw(top = 12f))
            }
        }
        return sv
    }

    private fun cardBox(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundBg(c.surfaceContainer, Shape.L)
        setPadding(dp(Space.l), dp(Space.m), dp(Space.l), dp(Space.m))
    }

    /**
     * 卡片内的标题行：左沿与**行图标**对齐（卡内边距 16 + 行内边距 16），
     * 字号用 `TitleSmall`、颜色 `onSurfaceVariant`——跟首页「最近记录」那类区块标题一个口径。
     *
     * 之前设置页两种写法并存：WebDAV 用 LabelMedium(12sp) 灰、About 用 BodyMedium(14sp) 白，
     * 明明是同一种东西，看起来像两级不同的标题。
     *
     * [trailing] 放右侧的次要信息（例如版本号）；[onTrailingLongClick] 挂长按手势。
     */
    private fun cardHeader(
        title: String,
        trailing: String = "",
        onTrailingLongClick: (() -> Unit)? = null
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Space.l), 0, dp(Space.l), dp(Space.s))
        }
        row.addView(
            txt(title, TypeRole.TitleSmall.size, c.onSurfaceVariant, true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        if (trailing.isNotEmpty()) {
            val v = txt(trailing, TypeRole.BodySmall.size, c.onSurfaceVariant)
            if (onTrailingLongClick != null) {
                v.isClickable = true
                v.setOnLongClickListener {
                    onTrailingLongClick()
                    true
                }
            }
            row.addView(v)
        }
        return row
    }

    /**
     * 分隔线。`insetDp` 传 56 时线正好从**文字列**开始（行内边距 16 + 图标 24 + 间距 16）——
     * 之前传的是 36，线头扎在图标中间，看着像没对齐。
     */
    private fun divider(insetDp: Float = 0f): View = View(this).apply {
        setBackgroundColor(withAlpha(c.outlineVariant, 0.6f))
    }.also {
        it.layoutParams = LinearLayout.LayoutParams(MATCH, dp(1f)).apply {
            topMargin = dp(Space.xxs)
            bottomMargin = dp(Space.xxs)
            marginStart = dp(insetDp)
        }
    }

    /** M3 列表项：标题 / 值 / 箭头，见 Components.m3ListItem。 */
    private fun settingRow(
        title: String,
        value: String = "",
        titleColor: Int? = null,
        iconRes: Int = 0,
        onClick: () -> Unit
    ): LinearLayout = with(Components) {
        m3ListItem(
            title = title,
            supporting = value,
            titleColor = titleColor ?: c.onSurface,
            supportingColor = c.onSurfaceVariant,
            c = c,
            leadingIcon = iconRes,
            trailingIcon = R.drawable.ic_chevron_right,
            supportAsValue = true,
            onClick = onClick
        )
    }
    // ---------------------------------------------------------------- editor

    private fun openEditor(r: Record?, origin: View? = fab) {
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
    private fun rateCountText(): String {
        val foreign = Currencies.ALL.filter { it.iso != store.baseCurrency }
        return "${foreign.count { store.rateOf(it.iso) != null }} / ${foreign.size}"
    }

    private fun ratesPage(inPane: Boolean = false): View =
        RatesPage(this, c, store) { showPage(8) }.build(inPane)

    private fun backupsPage(inPane: Boolean = false): View =
        BackupsPage(this, c, store) { showPage(9) }.build(inPane)

    private fun accountsPage(inPane: Boolean = false): View = AccountsPage(
        this, c, store,
        onReload = { showPage(4) },
        pendingFrom = pendingTransferFrom,
        onPendingFrom = { pendingTransferFrom = it }
    ).build(inPane)

    private fun closeEditor() {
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
    private fun homePaneWidthPx(): Int =
        minOf(dp(560f), maxOf(dp(380f), (contentWidthPx() * 0.42f).toInt()))

    /** 编辑表单列宽：面板里就是面板宽；手机/全屏时仍是 640dp 上限。 */
    private fun editorWidthPx(): Int =
        if (editingInPane && editorPaneW > 0) editorPaneW else contentWidthPx(form = true)

    /**
     * 平板：把编辑页贴到右边缘，宽度 = 右栏 + 右侧页边距，顶到 AppBar 之下。
     * 背景用左圆角的卡片，右侧贴屏幕边；底下的首页不重建，也不加遮罩。
     */
    private fun showEditorPane() {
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

    private fun dismissEditorPane() {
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
    private fun openSecondaryPane(p: Int) {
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

    private fun showSecondaryPane() {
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
                4 -> accountsPage(inPane = true)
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

    private fun secondaryTitle(p: Int): String = when (p) {
        4 -> L.t("accounts")
        6 -> L.t("recurring")
        8 -> L.t("rate_label")
        9 -> L.t("backups")
        else -> ""
    }

    private fun closeSecondaryPane(rebuild: Boolean) {
        val v = secondaryPane
        secondaryPane = null
        secondaryPanePage = -1
        secondaryPaneW = 0
        Adaptive.reserveWidthDp = 0
        if (v != null && v.parent === host) host.removeView(v)
        fab.visibility = View.VISIBLE
        if (rebuild) showPage(2, PageAnim.NONE)
    }

    private fun numText(v: Double): String {
        val i = v.toLong()
        return if (v == i.toDouble()) i.toString() else v.toString()
    }

    private fun editorPage(): View {
        // 换账户会重建页面但不走 openEditor：这里按当前币种补一次「上次用过的汇率」
        if (draftRateMicro <= 0L && draftIsForeign()) {
            draftRateMicro = store.rateOf(draftCurrency()) ?: 0L
        }
        val (sv, col) = pageScroll()

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = ImageView(this).apply {
            setImageResource(R.drawable.ic_back)
            setColorFilter(c.onSurface)
            // M3 icon button：24dp 图标 + 40dp 容器（padding = (40-24)/2）
            val p = dp((Size.iconButton - Size.icon) / 2f)
            setPadding(p, p, p, p)
            background = rippleBg(c.surfaceContainer, Shape.FULL, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { closeEditor() }
            with(Components) { pressScale() }
        }
        head.addView(back, LinearLayout.LayoutParams(dp(Size.iconButton), dp(Size.iconButton)))
        head.addView(
            // M3 top app bar 标题 = titleLarge(22sp)
            txt(
                if (editId >= 0) L.t("edit_entry") else L.t("new_entry"),
                TypeRole.TitleLarge.size,
                c.onSurface
            ).apply { setPadding(dp(Space.m), 0, 0, 0) }
        )
        col.addView(head)

        // 金额区：只显示结果（算式在底部键盘的顶栏里）。点它可把键盘调出来
        val amountCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.l), dp(Space.m), dp(Space.l), dp(Space.m))
        }
        amountCard.addView(txt(L.t("amount"), TypeRole.BodySmall.size, c.onSurfaceVariant))
        // 实付靠左，右侧跟一行小字「Orig price: ¥原价」（原价 = 实付 + 折扣）
        val amountLine = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(0, dp(Space.xs), 0, 0)
        }
        val amountValue = txt("", TypeRole.HeadlineLarge.size, c.onSurface, true).apply {
            gravity = Gravity.START
            maxLines = 1
        }
        amountValueView = amountValue
        amountLine.addView(amountValue, LinearLayout.LayoutParams(WRAP, WRAP))
        val origPrice = txt("", TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
            setPadding(dp(Space.s), 0, 0, dp(Space.xs))
            visibility = View.GONE
        }
        origPriceView = origPrice
        amountLine.addView(origPrice, LinearLayout.LayoutParams(WRAP, WRAP))
        amountCard.addView(amountLine, LinearLayout.LayoutParams(MATCH, WRAP))
        // 外币凭证：金额区下面补一行折成本位币的参考值（列表里不显示 ≈，只在这看）
        val baseHint = txt("", TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
            setPadding(0, dp(Space.xs), 0, 0)
            visibility = View.GONE
        }
        baseHintView = baseHint
        amountCard.addView(baseHint, LinearLayout.LayoutParams(MATCH, WRAP))
        col.addView(amountCard, lpw(top = 14f))

        // 汇率行：只在账户币种 != 本位币时出现。手工填、记住上次
        if (draftIsForeign()) {
            col.addView(
                dimensionRow(L.t("rate_label"), rateText()) { askRate() },
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
            )
        }

        // 折扣：只记录、不参与分录；金额栏用它显示原价
        val discountCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.m), dp(Space.xs), dp(Space.m), dp(Space.xs))
        }
        val dLabel = txt("", TypeRole.BodyMedium.size, c.onSurface)
        discountLabel = dLabel
        discountCard.addView(pickRow(L.t("discount"), dLabel) { askDiscount() })
        if (!draftTransfer) col.addView(discountCard, lpw(top = 12f))

        // 退款：单独一张凭证，关联回这条记录（只有编辑已有记录时才有）
        if (editId >= 0) {
            val refundCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundBg(c.surfaceContainer, Shape.M)
                setPadding(dp(Space.m), dp(Space.xs), dp(Space.m), dp(Space.xs))
            }
            val rLabel = txt("", TypeRole.BodyMedium.size, c.onSurface)
            val refunded = store.refundedOf(editId)
            rLabel.text = if (refunded > 0) String.format(L.t("refunded"), money(refunded / 100.0)) else L.t("none")
            rLabel.setTextColor(if (refunded > 0) c.primary else c.onSurfaceVariant)
            refundCard.addView(
                pickRow(L.t("refund"), rLabel) {
                    if (refunded > 0) {
                        MdDialog(this, c)
                            .title(L.t("refund"))
                            .items(listOf(L.t("refund_add"), L.t("refund_delete")), -1) { i ->
                                if (i == 0) {
                                    askRefund()
                                } else {
                                    val n = store.deleteRefundsOf(editId)
                                    toast(String.format(L.t("refund_deleted"), n))
                                    showPage(3, PageAnim.NONE)
                                }
                            }
                            .negative(L.t("cancel"))
                            .show()
                    } else {
                        askRefund()
                    }
                }
            )
            col.addView(refundCard, lpw(top = 12f))
        }
        dLabel.text = if (draftDiscount > 0) {
            money(draftDiscount / 100.0) + if (draftDiscountNote.isNotEmpty()) " · " + draftDiscountNote else ""
        } else L.t("none")
        dLabel.setTextColor(if (draftDiscount > 0) c.onSurface else c.onSurfaceVariant)

        // 类型
        col.addView(segControl(), lpw(top = Space.m, height = dp(Size.button)))

        // 分类
        val catCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.m), dp(Space.m), dp(Space.m), dp(Space.s))
        }
        catCard.addView(txt(L.t("category"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply { setPadding(dp(Space.s), 0, 0, 0) })
        catGrid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(Space.s), 0, 0) }
        catCard.addView(catGrid, LinearLayout.LayoutParams(MATCH, WRAP))
        refreshCats()
        if (!draftTransfer) col.addView(catCard, lpw(top = 12f))

        // 账户（复式的贷方落点）：支出从哪个账户扣、收入进哪个账户
        val payCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.m), dp(Space.m), dp(Space.m), dp(Space.s))
        }
        payCard.addView(
            txt(if (draftTransfer) L.t("transfer_from_short") else L.t("account"), TypeRole.BodySmall.size, c.onSurfaceVariant)
                .apply { setPadding(dp(Space.s), 0, 0, 0) }
        )
        payCard.addView(accountRow(), lpw(top = 8f))
        if (draftTransfer) {
            payCard.addView(
                View(this).apply { setBackgroundColor(withAlpha(c.outlineVariant, 0.5f)) },
                LinearLayout.LayoutParams(MATCH, dp(1f)).apply { topMargin = dp(Space.s) }
            )
            payCard.addView(
                txt(L.t("transfer_to_short"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                    setPadding(dp(Space.s), dp(Space.s), 0, 0)
                }
            )
            payCard.addView(toAccountRow(), lpw(top = 8f))
        }
        col.addView(payCard, lpw(top = 12f))

        // 提现手续费：只在「微信/支付宝 → 银行卡」时出现；不填就按 0.1%（微信最低 ¥0.01、支付宝最低 ¥0.10）
        if (draftTransfer) {
            val fromAcc = store.accountMap()[draftAccountId]
            val toAcc = store.accountMap()[draftToAccountId]
            val hasFee = fromAcc != null && toAcc != null &&
                Ledger.withdrawalFee(fromAcc, toAcc, feeBase()) > 0L
            if (hasFee) {
                val feeCard = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = roundBg(c.surfaceContainer, Shape.M)
                    setPadding(dp(Space.m), dp(Space.xs), dp(Space.m), dp(Space.xs))
                }
                val fl = txt("", TypeRole.BodyMedium.size, c.onSurface)
                feeLabel = fl
                feeCard.addView(pickRow(L.t("fee"), fl) { askFee() })
                col.addView(feeCard, lpw(top = 12f))
                refreshFeeLabel()
            } else {
                feeLabel = null
            }
        }

        // 维度（项目 / 商户）：可空，不影响凭证平衡；只在科目那条腿上
        val dimCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.m), dp(Space.xs), dp(Space.m), dp(Space.xs))
        }
        // 项目/商户挂在**科目腿**上；转账没有科目，选了也会被丢掉，所以转账模式下不显示
        if (!draftTransfer) {
            dimCard.addView(dimensionRow(L.t("project"), dimensionName(true)) { askDimension(true) })
            dimCard.addView(
                View(this).apply { setBackgroundColor(withAlpha(c.outlineVariant, 0.5f)) },
                LinearLayout.LayoutParams(MATCH, dp(1f))
            )
            dimCard.addView(dimensionRow(L.t("merchant"), dimensionName(false)) { askDimension(false) })
            dimCard.addView(
                View(this).apply { setBackgroundColor(withAlpha(c.outlineVariant, 0.5f)) },
                LinearLayout.LayoutParams(MATCH, dp(1f))
            )
        }
        dimCard.addView(dimensionRow(L.t("tags"), tagDraftLabel()) { askTags() })
        col.addView(dimCard, lpw(top = 12f))

        // 日期 + 备注
        val metaCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(c.surfaceContainer, Shape.M)
            setPadding(dp(Space.l), dp(Space.s), dp(Space.l), dp(Space.m))
        }
        val dateRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Space.xs), dp(Space.m), dp(Space.xs), dp(Space.m))
            isClickable = true
            setOnClickListener { pickDate() }
        }
        dateRow.addView(txt(L.t("date"), TypeRole.BodyMedium.size, c.onSurfaceVariant), LinearLayout.LayoutParams(0, WRAP, 1f))
        dateValue = txt(L.dayLabel(draftDate), TypeRole.BodyMedium.size, c.onSurface)
        dateRow.addView(dateValue)
        metaCard.addView(dateRow)
        metaCard.addView(View(this).apply { setBackgroundColor(withAlpha(c.outlineVariant, 0.5f)) },
            LinearLayout.LayoutParams(MATCH, dp(1f)))

        // 时刻：可选。没设时显示「不记时刻」，点进去默认落在当前时间（不是零点）
        val timeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Space.xs), dp(Space.m), dp(Space.xs), dp(Space.m))
            background = rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { pickTime() }
        }
        timeRow.addView(txt(L.t("time"), TypeRole.BodyMedium.size, c.onSurfaceVariant), LinearLayout.LayoutParams(0, WRAP, 1f))
        timeValue = txt(timeLabel(), TypeRole.BodyMedium.size, if (draftTime.isEmpty()) c.onSurfaceVariant else c.onSurface)
        timeRow.addView(timeValue)
        timeRow.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.ic_chevron_right)
                setColorFilter(c.onSurfaceVariant)
            },
            LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Space.l)).apply { leftMargin = dp(Space.s) }
        )
        metaCard.addView(timeRow)
        metaCard.addView(View(this).apply { setBackgroundColor(withAlpha(c.outlineVariant, 0.5f)) },
            LinearLayout.LayoutParams(MATCH, dp(1f)))

        val note = EditText(this).apply {
            setText(draftNote)
            hint = L.t("note_hint")
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Font.of(context, 400)
            setTextColor(c.onSurface)
            setHintTextColor(withAlpha(c.onSurfaceVariant, 0.6f))
            background = null
            includeFontPadding = false
            maxLines = 12
            minLines = 1
            isVerticalScrollBarEnabled = true
            setPadding(dp(Space.xs), dp(Space.m), dp(Space.xs), dp(Space.m))
            // 备注要打中文，还是走系统输入法；此时把内置键盘让开，免得两套键盘叠在一起
            setOnFocusChangeListener { _, hasFocus -> setKeypadShown(!hasFocus) }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, count: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    draftNote = s?.toString() ?: ""
                }
            })
        }
        metaCard.addView(note, LinearLayout.LayoutParams(MATCH, WRAP))
        col.addView(metaCard, lpw(top = 12f))

        // 点金额区把键盘调出来（按过 = 之后键盘是收起的；备注用系统输入法后也能靠这个手势回来）
        amountCard.isClickable = true
        amountCard.setOnClickListener {
            note.clearFocus()
            hideKeyboard()
            setKeypadShown(true)
        }

        // 保存
        col.addView(saveButton(), LinearLayout.LayoutParams(MATCH, dp(Size.button)).apply { topMargin = dp(Space.xl) })

        if (editId >= 0) {
            col.addView(
                txt(L.t("delete"), TypeRole.BodyMedium.size, c.error, true).apply {
                    gravity = Gravity.CENTER
                    isClickable = true
                    setPadding(0, dp(Space.l), 0, dp(Space.s))
                    setOnClickListener { confirmDeleteById(editId) }
                }
            )
        }

        // 备注用系统输入法时内置键盘让位；点键盘顶栏可把键盘要回来
        val pad = Keypad(this, c, Currencies.symbol(draftCurrency()), { v -> edMoney(v) }, { key -> onKeypad(key) }) {
            explainDraftCurrency()
        }.apply {
            // 手势导航下 systemWindowInsetBottom 常报 0，所以再补一段固定留白，别让最后一排压在手势条上
            view.setPadding(dp(Space.s), dp(Space.xs), dp(Space.s), dp(Space.l) + navInset)
            view.isClickable = true
            view.setOnClickListener {
                note.clearFocus()
                hideKeyboard()
                setKeypadShown(true)
            }
        }
        keypad = pad
        keypadView = pad.view

        // 内置键盘固定在底部：滚动区留在上面，记账时不用来回切输入法。
        // 宽屏上键盘跟表单同宽居中（垂直 LinearLayout 里 child gravity 管横向位置），
        // 直接挂在 root 上而不是再包一层，收起动画改的是它自己的 height，不受影响。
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(sv, LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(
            pad.view,
            LinearLayout.LayoutParams(editorWidthPx(), WRAP).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
        )
        // 记下完全展开时的高度：收起动画按 0 ↔ 这个高度 插值
        pad.view.post { if (keypadFullHeight == 0) keypadFullHeight = pad.view.height }
        refreshAmount()
        // 平板上面板由 showEditorPane() 包一层卡片；这里始终返回表单本体
        return root
    }

    /**
     * 键盘按键：数字/运算符追加，C 清空，⌫ 退格，= 把表达式折成结果并收起键盘
     * （收起来之后点金额区可以再调出来）。
     */
    private fun onKeypad(key: String) {
        when (key) {
            Keypad.CLEAR -> amountText = ""
            Keypad.BACKSPACE -> if (amountText.isNotEmpty()) {
                amountText = amountText.dropLast(1)
            }
            Keypad.EQUALS -> {
                val v = Calc.eval(amountText)
                if (v != null) {
                    amountText = Calc.format(Math.abs(v))
                    setKeypadShown(false)
                }
            }
            else -> amountText = appendKey(amountText, key)
        }
        syncTypeFromSign()
        refreshAmount()
    }

    /**
     * 算式开头的符号决定收支：`+` = 收入、`-` = 支出、数字开头默认支出。
     * 换了类型就把分类重置成新类型的第一项（与点分段控件的行为一致）。
     */
    private fun syncTypeFromSign() {
        val first = amountText.firstOrNull()
        val income = first == '+'
        if (income == draftIncome) return
        draftIncome = income
        val type = if (income) AccType.INCOME else AccType.EXPENSE
        draftCatId = store.accounts().firstOrNull { it.leaf && it.type == type }?.id ?: 0L
        refreshSeg()
        refreshCats()
    }

    /**
     * 往表达式里接一个键，顺手挡掉明显不合法的组合：
     * 连续运算符（第二个替换第一个）、同一段里两个小数点、小数点开头、
     * 括号前后的隐式乘法（`2(` 与 `)3` 都不接，宁可少一个字符也不要算出怪值）。
     */
    private fun appendKey(current: String, key: String): String {
        val last = current.lastOrNull()
        val lastIsOp = last != null && last in "+-*/"
        val lastIsOpen = last == '('
        val lastEndsValue = last != null && (last.isDigit() || last == ')')

        if (key.length == 1 && key in "+-*/") {
            return when {
                current.isEmpty() -> if (key == "-" || key == "+") key else current
                lastIsOp -> current.dropLast(1) + key
                last == '(' -> if (key == "-") current + key else current
                last == '.' -> current.dropLast(1) + key
                else -> current + key
            }
        }
        if (key == Keypad.PAREN) {
            val closing = Calc.openParens(current) > 0
            return when {
                closing && lastEndsValue -> current + ")"
                !closing && (last == null || lastIsOp || lastIsOpen) -> current + "("
                else -> current
            }
        }
        if (key == ".") {
            return when {
                current.isEmpty() -> "0."
                lastIsOp || lastIsOpen -> current + "0."
                segmentHasDot(current) -> current
                else -> current + key
            }
        }
        // 数字：右括号后面不接（没有隐式乘法）
        return if (last == ')') current else current + key
    }

    /** 当前这一段（最后一个运算符或左括号之后）是否已经有小数点。 */
    private fun segmentHasDot(current: String): Boolean {
        val idx = current.indexOfLast { it in "+-*/(" }
        val seg = if (idx >= 0) current.substring(idx + 1) else current
        return seg.contains('.')
    }

    /**
     * 收起/展开内置键盘，带高度动画。
     *
     * 之前直接 `visibility = GONE`：整个页面会「跳」一下（滚动区瞬间变高）。
     * 这里按高度做 0 ↔ h 的插值，同时淡出/淡入，收起结束才真正 GONE。
     */
    private fun setKeypadShown(show: Boolean) {
        val pad = keypadView ?: return
        val target = if (keypadFullHeight > 0) keypadFullHeight else pad.height
        if (target <= 0) {
            pad.visibility = if (show) View.VISIBLE else View.GONE
            return
        }
        val current = if (pad.visibility == View.VISIBLE && pad.height > 0) pad.height else 0
        if (show && current == target) return
        if (!show && current == 0) {
            pad.visibility = View.GONE
            return
        }
        pad.visibility = View.VISIBLE
        val dur = Motion.scaled(this, if (show) Motion.MEDIUM2 else Motion.SHORT4)
        val anim = android.animation.ValueAnimator.ofInt(current, if (show) target else 0)
        anim.duration = dur
        anim.interpolator = if (show) Motion.emphasizedDecelerate else Motion.emphasizedAccelerate
        anim.addUpdateListener { a ->
            val h = a.animatedValue as Int
            pad.layoutParams = pad.layoutParams.apply { height = h }
            // 高度在变的同时淡入/淡出：展开 0.25→1，收起 1→0.25
            pad.alpha = 0.25f + 0.75f * (h.toFloat() / target)
            pad.requestLayout()
        }
        anim.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                if (!show) {
                    pad.visibility = View.GONE
                    pad.layoutParams = pad.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
                    pad.alpha = 1f
                    pad.requestLayout()
                } else {
                    pad.alpha = 1f
                }
            }
        })
        anim.start()
    }

    /** 刷新键盘顶栏的算式、金额区里的结果。 */
    private fun refreshAmount() {
        keypad?.refresh(amountText)
        val view = amountValueView ?: return
        val v = Calc.eval(amountText)
        if (v != null && Math.abs(v) > 0) {
            view.text = edMoney(Math.abs(v))
            view.setTextColor(c.onSurface)
        } else {
            view.text = moneyText(0L, Currencies.symbol(draftCurrency()))
            view.setTextColor(withAlpha(c.onSurfaceVariant, 0.45f))
        }
        // 外币：折成本位币的参考值（汇率没填就提示去填）
        baseHintView?.let { hint ->
            val cur = draftCurrency()
            val typed = v != null && Math.abs(v) >= 0.005
            if (cur == store.baseCurrency) {
                hint.visibility = View.GONE
            } else if (draftRateMicro <= 0L) {
                // 没填汇率：常驻提示，否则用户不知道为什么会保存失败
                hint.visibility = View.VISIBLE
                hint.text = L.t("rate_unset_hint")
            } else if (!typed) {
                // 金额还是 0：别显示「≈ ¥0.00」，那是噪声
                hint.visibility = View.GONE
            } else {
                val base = Ledger.baseOf(Math.round(Math.abs(v!!) * 100), draftRateMicro)
                hint.visibility = View.VISIBLE
                hint.text = String.format(L.t("approx_base"), moneyText(base, store.currency))
            }
        }
        if (draftTransfer) refreshFeeLabel()
        // 原价 = 实付 + 折扣（折扣只是记录，不参与分录）
        val orig = origPriceView ?: return
        if (draftDiscount > 0) {
            val paid = if (v != null) Math.abs(v) else 0.0
            orig.text = String.format(L.t("orig_price"), money(paid + draftDiscount / 100.0))
            orig.visibility = View.VISIBLE
        } else {
            orig.visibility = View.GONE
        }
    }

    private fun segControl(): FrameLayout {
        // M3 segmented button，两处细节决定了它"像不像"：
        // 1) 选中段的填充必须和描边**贴齐**（不能内缩 1dp）。内缩会让外框的圆弧和
        //    填充的圆弧变成两道同心弧，中间夹一条白缝——之前就是这里看着怪。
        // 2) 描边要画在填充**之上**，所以填充贴到边也仍然有清晰的外框。
        // 段的分界靠"选中段外侧圆角、靠中线一侧直角"来实现，不额外画分隔线。
        val frame = FrameLayout(this)

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val e = txt(L.t("expense"), TypeRole.BodyMedium.size, c.onSurface, true).apply {
            gravity = Gravity.CENTER
            isClickable = true
            setOnClickListener {
                draftIncome = false
                draftTransfer = false
                draftCatId = store.accounts().firstOrNull { it.leaf && it.type == AccType.EXPENSE }?.id ?: 0L
                refreshSeg()
                refreshCats()
            }
        }
        val i = txt(L.t("income"), TypeRole.BodyMedium.size, c.onSurface, true).apply {
            gravity = Gravity.CENTER
            isClickable = true
            setOnClickListener {
                draftIncome = true
                draftTransfer = false
                draftCatId = store.accounts().firstOrNull { it.leaf && it.type == AccType.INCOME }?.id ?: 0L
                refreshSeg()
                refreshCats()
            }
        }
        val tr = txt(L.t("transfer"), TypeRole.BodyMedium.size, c.onSurface, true).apply {
            gravity = Gravity.CENTER
            isClickable = true
            setOnClickListener {
                draftTransfer = true
                draftIncome = false
                val accs = store.accounts().filter { it.leaf && !it.archived && it.isBalanceSide }
                if (accs.none { it.id == draftAccountId }) draftAccountId = accs.firstOrNull()?.id ?: 0L
                if (accs.none { it.id == draftToAccountId }) {
                    draftToAccountId = accs.firstOrNull { it.id != draftAccountId }?.id ?: 0L
                }
                showPage(3, PageAnim.NONE)
            }
        }
        segExpense = e
        segIncome = i
        segTransfer = tr
        row.addView(e, LinearLayout.LayoutParams(0, MATCH, 1f))
        row.addView(tr, LinearLayout.LayoutParams(0, MATCH, 1f))
        row.addView(i, LinearLayout.LayoutParams(0, MATCH, 1f))
        frame.addView(row, FrameLayout.LayoutParams(MATCH, MATCH))

        val stroke = View(this).apply {
            background = roundBg(0x00000000, 20f, c.outline)
            isClickable = false
        }
        frame.addView(stroke, FrameLayout.LayoutParams(MATCH, MATCH))

        refreshSeg()
        return frame
    }

    private fun refreshSeg() {
        // 圆角与容器同值(20dp)：填充的圆弧和描边的圆弧是同一条线，只差 1dp 描边宽度
        val left = floatArrayOf(20f, 0f, 0f, 20f)    // TL,TR,BR,BL：靠中线一侧直角
        val right = floatArrayOf(0f, 20f, 20f, 0f)
        val plain = floatArrayOf(0f, 0f, 0f, 0f)
        segExpense?.let {
            val on = !draftIncome && !draftTransfer
            it.background = if (on) roundBgCorners(c.secondaryContainer, left) else null
            it.setTextColor(if (on) c.onSecondaryContainer else c.onSurface)
        }
        segTransfer?.let {
            val on = draftTransfer
            it.background = if (on) roundBgCorners(c.secondaryContainer, plain) else null
            it.setTextColor(if (on) c.onSecondaryContainer else c.onSurface)
        }
        segIncome?.let {
            val on = draftIncome && !draftTransfer
            it.background = if (on) roundBgCorners(c.secondaryContainer, right) else null
            it.setTextColor(if (on) c.onSecondaryContainer else c.onSurface)
        }
    }

    /** 账户 chip 行：资产 / 负债的叶子节点，横向可滚动。 */
    /** 转账的「转入账户」选择行：与转出行同款 chip，只改 draftToAccountId。 */
    private fun toAccountRow(): HorizontalScrollView {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val accs = store.accounts().filter { it.leaf && !it.archived && it.isBalanceSide }
        if (accs.isNotEmpty() && accs.none { it.id == draftToAccountId }) {
            draftToAccountId = accs.firstOrNull { it.id != draftAccountId }?.id ?: accs.first().id
        }
        for (a in accs) {
            val on = a.id == draftToAccountId
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(Space.m), 0, dp(Space.m), 0)
                background = if (on) roundBg(c.primaryContainer, Shape.S)
                else roundBg(0x00000000, Shape.S, c.outlineVariant)
                isClickable = true
                setOnClickListener {
                    draftToAccountId = a.id
                    showPage(3, PageAnim.NONE)
                }
            }
            val tint = if (on) c.onPrimaryContainer else c.onSurfaceVariant
            chip.addView(txt(accountLabel(a), TypeRole.BodyMedium.size, tint, on), LinearLayout.LayoutParams(WRAP, WRAP))
            row.addView(chip, LinearLayout.LayoutParams(WRAP, dp(Size.chip)).apply {
                setMargins(dp(Space.xxs), dp(Space.xxs), dp(Space.xxs), dp(Space.xxs))
            })
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row, ViewGroup.LayoutParams(WRAP, WRAP))
        }
    }

    private fun accountRow(): HorizontalScrollView {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val accs = store.accounts().filter { it.leaf && !it.archived && it.isBalanceSide }
        if (accs.isNotEmpty() && accs.none { it.id == draftAccountId }) draftAccountId = accs.first().id
        for (a in accs) {
            val on = a.id == draftAccountId
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(Space.m), 0, dp(Space.m), 0)
                background = if (on) roundBg(c.primaryContainer, Shape.S)
                else roundBg(0x00000000, Shape.S, c.outlineVariant)
                isClickable = true
                setOnClickListener {
                    draftAccountId = a.id
                    showPage(3, PageAnim.NONE)
                }
            }
            val tint = if (on) c.onPrimaryContainer else c.onSurfaceVariant
            chip.addView(txt(accountLabel(a), TypeRole.BodyMedium.size, tint, on), LinearLayout.LayoutParams(WRAP, WRAP))
            row.addView(chip, LinearLayout.LayoutParams(WRAP, dp(Size.chip)).apply {
                setMargins(dp(Space.xxs), dp(Space.xxs), dp(Space.xxs), dp(Space.xxs))
            })
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row, ViewGroup.LayoutParams(WRAP, WRAP))
        }
    }

    /** 维度行的当前显示值；维度被删或归档时也回落到「无」。 */
    private fun dimensionName(isProject: Boolean): String {
        if (isProject) {
            val id = draftProjectId ?: return L.t("none")
            return store.projects().firstOrNull { it.id == id }?.name ?: L.t("none")
        }
        val id = draftMerchantId ?: return L.t("none")
        return store.merchants().firstOrNull { it.id == id }?.name ?: L.t("none")
    }

    /** 一行「标签 + 当前值」，点击开对话框（折扣这类单值行用）。 */
    private fun pickRow(label: String, valueView: TextView, onClick: () -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Space.xs), dp(Space.m), dp(Space.xs), dp(Space.m))
            background = rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { onClick() }
        }
        row.addView(txt(label, TypeRole.BodyMedium.size, c.onSurfaceVariant), LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(valueView)
        return row
    }

    /** 折扣：只记录、不参与分录；填 0 清除。金额输入走内置键盘。 */
    private fun askDiscount() {
        AmountPad.show(
            this, c, Currencies.symbol(draftCurrency()), L.t("discount"), draftDiscount,
            hint = L.t("discount_hint"), allowNote = true, noteHint = L.t("discount_note_hint")
        ) { minor, note ->
            draftDiscount = minor
            draftDiscountNote = note
            discountLabel?.text = if (minor > 0) money(minor / 100.0) else L.t("none")
            discountLabel?.setTextColor(if (minor > 0) c.onSurface else c.onSurfaceVariant)
            refreshAmount()
        }
    }

    /** 转账金额（分），用于算手续费默认值。 */
    private fun feeBase(amountMinor: Long? = null): Long =
        amountMinor ?: Calc.eval(amountText)?.let { Math.round(Math.abs(it) * 100.0) } ?: 0L

    /** 这笔转账该收多少手续费：手填优先，否则按转出账户的默认费率。 */
    private fun feeFor(amountMinor: Long): Long {
        if (draftFee > 0L) return draftFee
        val acc = store.accountMap()
        val from = acc[draftAccountId] ?: return 0L
        val to = acc[draftToAccountId] ?: return 0L
        return Ledger.withdrawalFee(from, to, amountMinor)
    }

    private fun refreshFeeLabel() {
        val l = feeLabel ?: return
        val fee = feeFor(feeBase())
        l.text = if (fee > 0L) money(fee / 100.0) else L.t("none")
        l.setTextColor(if (fee > 0L) c.onSurface else c.onSurfaceVariant)
    }

    private fun askFee() {
        AmountPad.show(
            this, c, Currencies.symbol(draftCurrency()), L.t("fee"), feeFor(feeBase()),
            hint = L.t("fee_hint"), allowZero = true
        ) { minor, _ ->
            draftFee = minor
            refreshFeeLabel()
        }
    }

    /** 记录退款：生成一张独立凭证（原路冲回）并指回原凭证；可带备注。 */
    private fun askRefund() {
        if (editId < 0) return
        AmountPad.show(
            this, c, store.currency, L.t("refund"), 0L,
            hint = L.t("refund_q"), allowNote = true, noteHint = L.t("refund_note_hint")
        ) { minor, note ->
            val original = store.db.entry(editId)
            if (minor > 0 && original != null) {
                val id = store.addRefund(original, minor, draftIncome, LocalDate.now().toString(), note)
                if (id > 0) {
                    toast(L.t("saved"))
                    editId = -1L
                    amountText = ""
                    draftNote = ""
                    draftDiscount = 0L
                    draftTagIds.clear()
                    month = YearMonth.now()
                    showPage(0, PageAnim.FADE_THROUGH)
                } else {
                    toast(L.t("invalid_amount"))
                }
            }
        }
    }

    /** 维度行：左标签、右当前值 + chevron，点击开选择框。 */
    private fun dimensionRow(label: String, value: String, onClick: () -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Space.xs), dp(Space.m), dp(Space.xs), dp(Space.m))
            background = rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { onClick() }
        }
        row.addView(txt(label, TypeRole.BodyMedium.size, c.onSurfaceVariant), LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(txt(value, TypeRole.BodyMedium.size, if (value == L.t("none")) c.onSurfaceVariant else c.onSurface))
        row.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.ic_chevron_right)
                setColorFilter(c.onSurfaceVariant)
            },
            LinearLayout.LayoutParams(dp(18f), dp(Space.l)).apply { leftMargin = dp(Space.s) }
        )
        return row
    }

    /** 选维度：无 / 已有项 / 新增。 */
    private fun askDimension(isProject: Boolean) {
        val items = arrayListOf(L.t("none"))
        val ids = arrayListOf<Long?>(null)
        if (isProject) {
            for (p in store.projects()) { items.add(p.name); ids.add(p.id) }
        } else {
            for (m in store.merchants()) { items.add(m.name); ids.add(m.id) }
        }
        items.add(L.t("add"))
        ids.add(NEW_DIM)
        MdDialog(this, c)
            .title(if (isProject) L.t("project") else L.t("merchant"))
            .items(items, -1) { i ->
                val id = ids[i]
                if (id == NEW_DIM) {
                    askDimensionName(isProject)
                } else {
                    if (isProject) draftProjectId = id else draftMerchantId = id
                    showPage(3, PageAnim.NONE)
                }
            }
            .negative(L.t("cancel"))
            .show()
    }

    /** 编辑器里标签行的显示值。 */
    private fun tagDraftLabel(): String {
        if (draftTagIds.isEmpty()) return L.t("none")
        val byId = store.tags().associateBy { it.id }
        return draftTagIds.mapNotNull { byId[it]?.name }.joinToString(" ") { "#$it" }
    }

    /**
     * 标签多选：每点一次立即改草稿并重开对话框（[MdDialog.items] 是单选语义），
     * 末尾挂「新建标签」。
     */
    private fun askTags() {
        fun open() {
            val tags = store.tags()
            val labels = tags.map { (if (it.id in draftTagIds) "☑ " else "☐ ") + it.name }.toMutableList()
            labels.add("+ " + L.t("tag_new"))
            MdDialog(this, c)
                .title(L.t("tags"))
                .body(L.t("tags_hint"))
                .items(labels, -1) { i ->
                    if (i < tags.size) {
                        val id = tags[i].id
                        if (!draftTagIds.add(id)) draftTagIds.remove(id)
                        showPage(3, PageAnim.NONE)
                        open()
                    } else {
                        val input = fieldInput("", numeric = false)
                        MdDialog(this, c)
                            .title(L.t("tag_new"))
                            .content(input)
                            .negative(L.t("cancel"))
                            .positive(L.t("save")) {
                                val t = store.tagOf(input.text.toString())
                                if (t != null) {
                                    draftTagIds.add(t.id)
                                    showPage(3, PageAnim.NONE)
                                }
                                open()
                            }
                            .show()
                    }
                }
                .negative(L.t("done"))
                .show()
        }
        open()
    }

    private fun askDimensionName(isProject: Boolean) {
        val input = fieldInput("", numeric = false)
        MdDialog(this, c)
            .title(if (isProject) L.t("project") else L.t("merchant"))
            .content(input)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                val v = input.text.toString().trim()
                if (v.isNotEmpty()) {
                    val id = if (isProject) store.db.insertProject(v) else store.db.insertMerchant(v)
                    if (id > 0L) {
                        if (isProject) draftProjectId = id else draftMerchantId = id
                        showPage(3, PageAnim.NONE)
                    }
                }
            }
            .show()
        input.post { input.requestFocus() }
    }

    /** 科目 chip 行：数据来自 accounts（EXPENSE / INCOME 的叶子节点）。 */
    private fun refreshCats() {
        val grid = catGrid ?: return
        grid.removeAllViews()
        val type = if (draftIncome) AccType.INCOME else AccType.EXPENSE
        val cats = store.accounts().filter { it.leaf && !it.archived && it.type == type }
        if (cats.isNotEmpty() && cats.none { it.id == draftCatId }) draftCatId = cats.first().id
        for (chunk in cats.chunked(3)) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (a in chunk) {
                row.addView(
                    catChip(a),
                    LinearLayout.LayoutParams(0, dp(32f), 1f).apply {
                        setMargins(dp(Space.xxs), dp(Space.xxs), dp(Space.xxs), dp(Space.xxs))
                    }
                )
            }
            for (k in chunk.size until 3) {
                row.addView(View(this), LinearLayout.LayoutParams(0, dp(1f), 1f))
            }
            grid.addView(row)
        }
    }

    private fun catChip(a: Account): LinearLayout {
        // M3 filter chip：32dp 高、8dp 圆角、1dp outline，选中改用 secondaryContainer
        // 且去掉描边；标签是 LabelLarge(14/500)，图标 18dp。
        val on = a.id == draftCatId
        val key = a.legacyKey ?: "other"
        val v = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(Space.s), 0, dp(Space.m), 0)
            background = if (on) roundBg(c.secondaryContainer, Shape.S)
            else roundBg(0x00000000, Shape.S, c.outlineVariant)
            isClickable = true
            setOnClickListener {
                draftCatId = a.id
                refreshCats()
            }
            if (on && Motion.enabled(this@MainActivity)) {
                scaleX = 0.94f
                scaleY = 0.94f
                animate().scaleX(1f).scaleY(1f)
                    .setDuration(Motion.scaled(this@MainActivity, Motion.SHORT3))
                    .setInterpolator(Motion.standardDecelerate).start()
            }
        }
        val tint = if (on) c.onSecondaryContainer else c.onSurfaceVariant
        val ic = ImageView(this).apply {
            setImageResource(categoryIconRes(key))
            setColorFilter(tint)
        }
        v.addView(ic, LinearLayout.LayoutParams(dp(18f), dp(18f)))
        v.addView(
            txt(accountLabel(a), TypeRole.BodyMedium.size, tint, on).apply {
                setPadding(dp(Space.s), 0, 0, 0)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        return v
    }

    private fun pickDate() {
        var chosen = draftDate
        val picker = MiniDatePicker(this, c, draftDate) { d -> chosen = d }
        MdDialog(this, c)
            .title(L.t("date"))
            .content(picker)
            .negative(L.t("cancel"))
            .positive(L.t("ok")) {
                draftDate = chosen
                dateValue?.text = L.dayLabel(draftDate)
            }
            .show()
    }

    /** 表单上显示的当前时刻值；空 = 不记时刻（用弱化色，跟「无」「未选」一个口径）。 */
    private fun timeLabel(): String = if (draftTime.isEmpty()) L.t("time_none") else draftTime

    /**
     * 选时刻。对话框里给两列滚轮 + 「不记时刻」：时刻是可选的，
     * 清除必须一步做到，不能逼用户退出去再重新进来。
     */
    private fun pickTime() {
        var chosen = draftTime
        val picker = MiniTimePicker(this, c, draftTime) { v -> chosen = v }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(picker, LinearLayout.LayoutParams(MATCH, WRAP))
        val dlg = MdDialog(this, c)
            .title(L.t("time"))
            .content(box)
            .negative(L.t("cancel"))
            .positive(L.t("ok")) { applyTime(chosen) }
        if (draftTime.isNotEmpty()) {
            // 已经有值时才给「不记时刻」：新记一笔本来就没值，多一个按钮只会让人犹豫
            box.addView(
                txt(L.t("time_none"), TypeRole.BodyMedium.size, c.primary, true).apply {
                    gravity = Gravity.CENTER
                    isClickable = true
                    setPadding(0, dp(Space.m), 0, dp(Space.xs))
                    background = rippleBg(0x00000000, Shape.FULL, withAlpha(c.primary, StateLayer.PRESSED))
                    setOnClickListener {
                        applyTime("")
                        dlg.dismissAnimated()
                    }
                },
                LinearLayout.LayoutParams(MATCH, WRAP)
            )
        }
        dlg.show()
    }

    /** 把选中的时刻落到表单上（空串 = 不记时刻，用弱化色跟「无」一个口径）。 */
    /** 汇率：手工填，记住上次；填完重新构建表单让参考值/键盘符号跟上。 */
    private fun askRate() {
        val cur = draftCurrency()
        if (cur == store.baseCurrency) return
        val initial = if (draftRateMicro > 0L) {
            String.format(java.util.Locale.US, "%.4f", draftRateMicro / 1_000_000.0)
        } else {
            ""
        }
        val input = fieldInput(initial, numeric = false, hint = "7.1000")
        input.inputType = android.text.InputType.TYPE_CLASS_NUMBER or
            android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
        MdDialog(this, c)
            .title(
                String.format(
                    L.t("rate_title"),
                    Currencies.symbol(cur), Currencies.symbol(store.baseCurrency)
                )
            )
            .content(input)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                val v = input.text.toString().trim().toDoubleOrNull()
                if (v != null && v > 0) {
                    draftRateMicro = Math.round(v * 1_000_000)
                    store.setRate(cur, draftRateMicro)
                    showPage(3, PageAnim.NONE)
                }
            }
            .show()
    }

    private fun applyTime(v: String) {
        draftTime = v
        timeValue?.text = timeLabel()
        timeValue?.setTextColor(if (v.isEmpty()) c.onSurfaceVariant else c.onSurface)
    }

    private fun saveButton(): TextView {
        val b = txt(L.t("save"), TypeRole.BodyLarge.size, c.onPrimary, true).apply {
            gravity = Gravity.CENTER
            background = rippleBg(c.primary, Shape.FULL, withAlpha(c.onPrimary, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { saveEntry() }
        }
        return b
    }

    private fun saveEntry() {
        // 输入的是表达式：这里求值一次，落库的永远是结果（`12.5*2` → 25.00）。
        // 开头的 + / - 只表示收支方向，金额取绝对值。
        val signed = Calc.eval(amountText)
        val amt = signed?.let { Math.abs(it) }
        if (amt == null || amt <= 0.0) {
            toast(L.t("invalid_amount"))
            return
        }
        // 以算式首位为准（分段控件可能被上一次输入改过）
        draftIncome = amountText.firstOrNull() == '+'
        val minor = Math.round(amt * 100.0)
        if (draftCatId == 0L || draftAccountId == 0L) {
            toast(L.t("invalid_amount"))
            return
        }
        // 编辑 = 整条凭证原地替换（保证仍然平衡）；新增 = 两腿凭证
        val accMap = store.accountMap()
        // 外币：必须先有汇率。缺汇率宁可不记，也不按 1:1 把美元当人民币记进去
        if (draftIsForeign() && draftRateMicro <= 0L) {
            toast(L.t("rate_required"))
            return
        }
        val foreign = draftIsForeign()
        val cur = draftCurrency()
        val draft = when {
            draftTransfer -> {
                val from = accMap[draftAccountId]
                val to = accMap[draftToAccountId]
                if (from == null || to == null || from.id == to.id) {
                    toast(L.t("invalid_amount"))
                    return
                }
                // 转出是外币就按原币记；只有转入是外币时，输入的是本位币
                val fromForeign = from.currency != store.baseCurrency
                if (fromForeign || to.currency != store.baseCurrency) {
                    Ledger.transferFx(
                        draftDate.toString(), minor, if (fromForeign) from.currency else to.currency,
                        draftRateMicro, from, to, draftNote.trim(), origIsFrom = fromForeign
                    )
                } else {
                    Ledger.transfer(draftDate.toString(), minor, from, to, draftNote.trim())
                }
            }
            draftIncome -> if (foreign) {
                Ledger.incomeFx(
                    draftDate.toString(), minor, cur, draftRateMicro, draftCatId, draftAccountId,
                    draftNote.trim(), draftProjectId, draftMerchantId
                )
            } else {
                Ledger.income(
                    draftDate.toString(), minor, draftCatId, draftAccountId, draftNote.trim(),
                    draftProjectId, draftMerchantId
                )
            }
            else -> if (foreign) {
                Ledger.expenseFx(
                    draftDate.toString(), minor, cur, draftRateMicro, draftCatId, draftAccountId,
                    draftNote.trim(), draftProjectId, draftMerchantId
                )
            } else {
                Ledger.expense(
                    draftDate.toString(), minor, draftCatId, draftAccountId, draftNote.trim(),
                    draftProjectId, draftMerchantId
                )
            }
        }
        val draftWithMeta = draft.copy(discountMinor = draftDiscount, discountNote = draftDiscountNote)
        val err = Ledger.validate(draftWithMeta, store.accountMap())
        if (err != null) {
            toast(L.t("invalid_amount"))
            return
        }
        // 时刻由表单决定（空 = 不记时刻）。编辑时表单已经回填了原值，
        // 所以改金额/备注不会顺手把导入带进来的分钟抹掉。
        val withTime = draftWithMeta.copy(timeMin = draftTime)
        val entryId = if (editId >= 0) {
            store.db.updateEntry(withTime.copy(id = editId, updatedAt = System.currentTimeMillis()))
            editId
        } else {
            store.addEntry(withTime)
        }
        // 标签挂在凭证上，得等 entry id 出来再写
        if (entryId > 0) store.setEntryTags(entryId, draftTagIds.toList())
        // 转账手续费：独立凭证，指回这笔转账；从转出账户扣
        if (draftTransfer && entryId > 0) {
            val fee = feeFor(minor)
            val t = store.db.entry(entryId)
            if (fee > 0L && t != null) store.addFee(t, fee, draftAccountId, draftDate.toString())
        }
        toast(L.t("saved"))
        amountText = ""
        draftNote = ""
        draftTime = ""
        if (foreign) store.setRate(cur, draftRateMicro)
        draftProjectId = null
        draftMerchantId = null
        draftTagIds.clear()
        draftDiscount = 0L
        editId = -1L
        editorOpen = false
        val wasPane = editingInPane
        if (wasPane) {
            editingInPane = false
            dismissEditorPane()
        }
        month = YearMonth.from(draftDate)
        showPage(0, if (wasPane) PageAnim.NONE else PageAnim.FADE_THROUGH)
    }

    // ---------------------------------------------------------------- dialogs

    private fun askLanguage() {
        MdDialog(this, c)
            .title(L.t("language"))
            .items(
                listOf(L.t("lang_system"), "中文", "English", "日本語", "Latina"),
                when (store.langPref) { null -> 0; "zh" -> 1; "en" -> 2; "ja" -> 3; else -> 4 }
            ) { i ->
                store.langPref = when (i) { 0 -> null; 1 -> "zh"; 2 -> "en"; 3 -> "ja"; else -> "la" }
                L.lang = store.lang
        L.langPrefProvider = { store.langPref }
                recreate()
            }
            .negative(L.t("cancel"))
            .show()
    }

    /**
     * 本位币：选一个 → 预演（要折算多少条 / 缺哪些汇率 / 净资产怎么变）→ red 确认 → 切换。
     *
     * 切换**不改历史金额**：每张凭证都记着记账那一刻的本位币，报表按 `rates` 两级折算。
     */
    private fun askBaseCurrency() {
        val cur = store.baseCurrency
        val items = Currencies.ALL.map { "${it.iso}  ${it.symbol}" }
        val selected = Currencies.ALL.indexOfFirst { it.iso == cur }
        MdDialog(this, c)
            .title(L.t("base_switch_title"))
            .items(items, selected) { i ->
                val to = Currencies.ALL[i].iso
                if (to != cur) confirmBaseSwitch(to)
            }
            .negative(L.t("cancel"))
            .show()
    }

    private fun confirmBaseSwitch(to: String) {
        val p = store.planBaseSwitch(to)
        val body = StringBuilder()
        body.append(String.format(L.t("base_switch_what"), Currencies.symbol(p.from), Currencies.symbol(p.to)))
        body.append("\n\n")
        body.append(
            String.format(
                L.t("base_switch_plan"),
                p.entriesConverted,
                moneyText(p.netNow, store.currency),
                moneyText(p.netAfter, Currencies.symbol(to))
            )
        )
        if (p.missingCurrencies.isEmpty()) {
            body.append('\n')
            body.append(L.t("base_switch_rates_ok"))
        } else {
            body.append('\n')
            body.append(
                String.format(
                    L.t("base_switch_missing"),
                    p.missingCurrencies.joinToString("、") { it + " · " + Currencies.symbol(it) }
                )
            )
            if (p.entriesDropped > 0) {
                body.append('\n')
                body.append(String.format(L.t("base_switch_dropped"), p.entriesDropped))
            }
        }
        body.append("\n\n")
        body.append(L.t("base_switch_safe"))

        MdDialog(this, c)
            .title(String.format(L.t("base_switch_confirm"), to))
            .body(body.toString())
            .negative(L.t("cancel"))
            .positive(L.t("base_switch_do"), c.error) {
                val ok = store.switchBase(to)
                toast(if (ok) L.t("base_switch_done") else L.t("backup_failed"))
                if (ok) showPage(2)
            }
            .show()
    }

    /** 对话框里的输入框：填充式（filled）圆角，不要系统那条下划线。 */
    private fun fieldInput(
        initial: String,
        numeric: Boolean = true,
        password: Boolean = false,
        hint: String = ""
    ): EditText = EditText(this).apply {
        setText(initial)
        inputType = when {
            password -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            numeric -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            else -> InputType.TYPE_CLASS_TEXT
        }
        setHint(hint)
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f)
        typeface = Font.of(context, 400)
        setTextColor(c.onSurface)
        setHintTextColor(withAlpha(c.onSurfaceVariant, 0.6f))
        background = outlinedFieldBg(0x00000000, c.outline)
        // M3 outlined text field：56dp 高、16dp 内边距
        minHeight = dp(56f)
        setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
        includeFontPadding = false
        setSingleLine(true)
        setSelection(text.length)
    }

    /**
     * 预算设置：先选科目，再填当月额度。
     * 列表里带上当前额度（没设为「—」），合计放在标题下；填 0 即清掉该科目的预算。
     */
    private fun askBudget() {
        val budgets = store.budgetsOf(month)
        val subjects = store.accounts().filter { it.leaf && it.type == AccType.EXPENSE }
        if (subjects.isEmpty()) return
        val labels = subjects.map { a ->
            val v = budgets[a.id]
            accountLabel(a) + "  " + (if (v != null) money(v / 100.0) else "—")
        }.toMutableList()
        labels.add(L.t("budget_carry"))
        MdDialog(this, c)
            .title(L.t("set_budget"))
            .body(L.t("budget_by_subject"))
            .items(labels, -1) { i ->
                if (i < subjects.size) {
                    askSubjectBudget(subjects[i])
                } else {
                    val n = store.carryBudgets(month.minusMonths(1), month)
                    toast(
                        if (n > 0) String.format(L.t("budget_carried"), n)
                        else L.t("budget_carry_none")
                    )
                    showPage(page)
                }
            }
            .negative(L.t("cancel"))
            .show()
    }

    /**
     * 账本：列表里点一本就切过去（当前的打勾），末尾挂「新建 / 重命名 / 删除」三个动作。
     * 切账本等于换库文件，所以动作之后都 [recreate]，让 Store 重新指向新库。
     */
    private fun askBooks() {
        val books = Books.load(this)
        val currentId = Books.currentId(this)
        val labels = books.map { if (it.id == currentId) "✓ " else "   " }.zip(books) { mark, b ->
            mark + b.displayName()
        }.toMutableList() + listOf(
            L.t("book_new"), L.t("book_rename"), L.t("book_delete")
        )
        val n = books.size
        MdDialog(this, c)
            .title(L.t("books"))
            .items(labels, -1) { i ->
                when {
                    i < n -> {
                        val target = books[i]
                        if (target.id == currentId) return@items
                        Books.switchTo(this, target.id)
                        recreate()
                    }
                    i == n -> askBookName("", create = true)
                    i == n + 1 -> askBookName(store.book.displayName(), create = false)
                    else -> MdDialog(this, c)
                        .title(L.t("book_delete_q"))
                        .negative(L.t("cancel"))
                        .positive(L.t("delete"), c.error) {
                            Books.delete(this, currentId)
                            recreate()
                        }
                        .show()
                }
            }
            .negative(L.t("cancel"))
            .show()
    }

    private fun askBookName(initial: String, create: Boolean) {
        val input = fieldInput(initial, numeric = false)
        MdDialog(this, c)
            .title(if (create) L.t("book_new") else L.t("book_rename"))
            .content(input)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                val v = input.text.toString().trim()
                if (v.isNotEmpty()) {
                    if (create) Books.create(this, v) else Books.rename(this, store.book.id, v)
                    recreate()
                }
            }
            .show()
        input.post {
            input.requestFocus()
            input.setSelection(input.text.length)
        }
    }

    private fun askSubjectBudget(a: Account) {
        val current = store.budgetsOf(month)[a.id] ?: 0L
        // 预算用内置键盘；0 = 清除该科目的额度，所以允许 0
        AmountPad.show(
            this, c, store.currency, accountLabel(a), current,
            hint = L.t("budget_zero_tip"), allowZero = true
        ) { minor, _ ->
            store.setBudget(month, a.id, minor)
            showPage(page)
        }
    }

    private fun confirmDelete(r: Record) {
        MdDialog(this, c)
            .title(L.t("delete_q"))
            .negative(L.t("cancel"))
            .positive(L.t("delete"), c.error) {
                store.deleteEntry(r.id)
                toast(L.t("deleted"))
                showPage(page)
            }
            .show()
    }

    private fun confirmDeleteById(id: Long) {
        MdDialog(this, c)
            .title(L.t("delete_q"))
            .negative(L.t("cancel"))
            .positive(L.t("delete"), c.error) {
                store.deleteEntry(id)
                toast(L.t("deleted"))
                editId = -1L
                showPage(0)
            }
            .show()
    }

    private fun confirmClear() {
        MdDialog(this, c)
            .title(L.t("clear"))
            .body(L.t("clear_q"))
            .negative(L.t("cancel"))
            .positive(L.t("clear"), c.error) {
                store.clear()
                toast(L.t("clear_done"))
                showPage(page)
            }
            .show()
    }

    private fun showChangelog() {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, dp(Space.s), 0)
        }
        Changelog.entries.forEachIndexed { idx, e ->
            if (idx > 0) col.addView(View(this), LinearLayout.LayoutParams(MATCH, dp(16f)))
            val head = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(txt("v" + e.version, TypeRole.BodyMedium.size, c.onSurface, true))
            head.addView(txt("   " + e.date, TypeRole.BodySmall.size, c.onSurfaceVariant))
            if (idx == 0) {
                head.addView(
                    txt("NEW", TypeRole.LabelSmall.size, c.onPrimary, true).apply {
                        setPadding(dp(Space.s), dp(2f), dp(Space.s), dp(2f))
                        background = roundBg(c.primary, 9f)
                    },
                    LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(Space.s) }
                )
            }
            col.addView(head)
            for (item in e.items) {
                // 悬挂缩进：圆点单独占一列，折行后与文字左缘对齐
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(Space.xs), 0, 0)
                }
                row.addView(
                    txt("·", TypeRole.BodySmall.size, c.onSurfaceVariant).apply { gravity = Gravity.TOP },
                    LinearLayout.LayoutParams(dp(12f), WRAP)
                )
                row.addView(
                    txt(item.text(), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                        setLineSpacing(dpf(3f), 1f)
                    },
                    LinearLayout.LayoutParams(0, WRAP, 1f)
                )
                col.addView(row)
            }
        }
        val scroller = ScrollView(this).apply {
            addView(col, ViewGroup.LayoutParams(MATCH, WRAP))
        }
        MdDialog(this, c)
            .title(L.t("changelog"))
            .content(scroller, 330f)
            .positive(L.t("close")) { }
            .show()
    }

    // ---------------------------------------------------------------- csv

    // ---------------------------------------------------------------- webdav

    private fun askDav() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val urlField = fieldInput(store.davUrl, numeric = false, hint = "https://host/dav/coinbook.json")
        val userField = fieldInput(store.davUser, numeric = false, hint = L.t("dav_user"))
        val passField = fieldInput(store.davPass, numeric = false, password = true, hint = L.t("dav_pass"))
        box.addView(urlField, lpw(bottom = 4f))
        // 地址要填到「文件」而不是目录：同步就是把整个 bundle 上传到这个 URL
        box.addView(
            txt(L.t("dav_url_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setPadding(dp(Space.s), 0, dp(Space.s), dp(Space.s))
            },
            lpw()
        )
        box.addView(userField, lpw(bottom = 8f))
        box.addView(passField)
        MdDialog(this, c)
            .title(L.t("dav_section"))
            .content(box)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                store.davUrl = urlField.text.toString().trim()
                store.davUser = userField.text.toString().trim()
                store.davPass = passField.text.toString()
                showPage(page)
            }
            .show()
    }

    private fun runSync() {
        if (store.davUrl.isBlank()) {
            toast(L.t("no_url"))
            askDav()
            return
        }
        toast(L.t("syncing"))
        Thread {
            val r = SyncEngine.sync(store)
            runOnUiThread {
                if (r.ok) {
                    toast(String.format(L.t("sync_ok"), r.pulled))
                    // 两边都改过同一条记录：合并时按修改时间取新，但要让用户知道发生了覆盖
                    if (store.lastConflicts > 0) {
                        MdDialog(this, c)
                            .title(L.t("sync_conflict"))
                            .body(
                                String.format(
                                    L.t("sync_conflict_body"),
                                    store.lastConflicts,
                                    store.lastConflictRemoteWins,
                                    store.lastConflicts - store.lastConflictRemoteWins
                                )
                            )
                            .positive(L.t("ok")) { }
                            .show()
                    }
                } else {
                    toast(L.t("sync_fail") + "  (" + r.message + ")")
                }
                showPage(page)
            }
        }.start()
    }

    private fun lastSyncText(): String =
        if (store.lastSync == 0L) L.t("never") else fmtDateTime(store.lastSync)

    private fun fmtDateTime(ms: Long): String = try {
        Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
    } catch (e: Exception) {
        "—"
    }

    private fun davLabel(): String {
        val u = store.davUrl
        if (u.isBlank()) return L.t("not_set")
        val trimmed = u.substringAfter("://").removeSuffix("/")
        return if (trimmed.length > 26) "…" + trimmed.takeLast(25) else trimmed
    }


    private fun exportCsv() {
        val name = "Coinbook_" + LocalDate.now().toString() + ".csv"
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/csv"
            putExtra(Intent.EXTRA_TITLE, name)
        }
        try {
            startActivityForResult(i, REQ_CSV)
        } catch (e: Exception) {
            toast(L.t("export_fail"))
        }
    }

    private fun importCsv() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        try {
            startActivityForResult(i, REQ_IMPORT)
        } catch (e: Exception) {
            toast(L.t("import_fail"))
        }
    }

    private fun writeCsv(uri: Uri) {
        try {
            // 按凭证导出：带 Entry ID，转账/期初也在里面，重复导入幂等
            val rows = store.exportVouchers()
            val bytes = Vouchers.write(rows, store.currency, SproutsCsv.isoCurrency(store.currency))
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
                out.flush()
            }
            toast(L.t("export_done"))
        } catch (e: Exception) {
            toast(L.t("export_fail"))
        }
    }

    private fun readCsv(uri: Uri) {
        try {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes == null) {
                toast(L.t("import_fail"))
                return
            }
            // 带 Entry ID 的包走「按凭证合并」，否则回落到 Sprouts / 旧格式
            val vouchers = Vouchers.read(bytes)
            if (vouchers != null) {
                if (vouchers.isEmpty()) {
                    toast(L.t("import_none"))
                    return
                }
                // 先预览再确认：把「会新增几条、会更新几条、重复导入无变化几条」摆出来
                val plan = store.previewVouchers(vouchers)
                MdDialog(this, c)
                    .title(L.t("import_preview"))
                    .body(
                        String.format(
                            L.t("import_preview_body"), plan.added, plan.updated, plan.same, plan.invalid
                        )
                    )
                    .negative(L.t("cancel"))
                    .positive(L.t("import_confirm")) {
                        val (added, updated) = store.importVouchers(vouchers)
                        toast(String.format(L.t("import_vouchers"), added, updated))
                        month = YearMonth.now()
                        showPage(page)
                    }
                    .show()
                return
            }
            val parsed = SproutsCsv.read(bytes, store.baseCurrency)
            if (parsed.rows.isEmpty()) {
                toast(L.t("import_none"))
                return
            }
            val counts = store.importRows(
                parsed.rows, parsed.discounts, parsed.refunds, parsed.transfers
            )
            // 导入结果是多行汇总：Toast 在多数 ROM 上只显示 2 行，
            // 改成 M3 对话框把「导入数 / 重复数 / 折扣 / 退款 / 未映射账户 / 跳过转账」一次列清。
            val lines = ArrayList<String>()
            lines.add(String.format(L.t("import_ok"), counts.added, counts.dup))
            // 外币行缺汇率：read() 已跳过，单独说清，不然用户只会发现「少了几条」
            if (parsed.unrated > 0) {
                lines.add(String.format(L.t("import_unrated"), parsed.unrated))
            }
            if (counts.discountsApplied > 0 || counts.discountsUnmatched > 0) {
                lines.add(
                    String.format(
                        L.t("import_discounts"),
                        counts.discountsApplied, counts.discountsUnmatched
                    )
                )
            }
            if (counts.refundsApplied > 0 || counts.refundsUnmatched > 0) {
                lines.add(
                    String.format(
                        L.t("import_refunds"),
                        counts.refundsApplied, counts.refundsUnmatched
                    )
                )
            }
            if (counts.unmapped.isNotEmpty()) {
                lines.add(String.format(L.t("import_unmapped"), counts.unmapped.joinToString("、")))
            }
            if (counts.transfersApplied > 0 || counts.transfersUnmatched > 0) {
                lines.add(
                    String.format(
                        L.t("import_transfers"),
                        counts.transfersApplied, counts.transfersUnmatched
                    )
                )
            }
            month = YearMonth.now()
            showPage(page)
            MdDialog(this, c)
                .title(L.t("import_done"))
                .body(lines.joinToString("\n"))
                .positive(L.t("ok")) { }
                .show()
            month = YearMonth.now()
            showPage(page)
        } catch (e: Exception) {
            toast(L.t("import_fail"))
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQ_CSV -> writeCsv(uri)
            REQ_IMPORT -> readCsv(uri)
        }
    }
}
