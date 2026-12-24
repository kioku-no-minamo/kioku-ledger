package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.Canvas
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
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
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

/** 页面过渡类型：Tab 切换走 fade through，前后导航走 shared axis X。 */
internal enum class PageAnim { NONE, FADE_THROUGH, SLIDE_FORWARD, SLIDE_BACK }

class MainActivity : Activity() {

    internal lateinit var store: Store
    internal lateinit var c: Colors

    internal var page = 0
    internal var buildingPage = 0
    internal var statusInset = 0
    /** 系统手势条高度：编辑器里的内置键盘要留出这段，否则最下一排会被遮住 */
    internal var navInset = 0
    internal var lastScrollY = 0
    /** 上一次的 IME 高度：用来识别「输入法刚弹出」这一下（只在那一刻自动把编辑页滚到底）。 */
    private var lastImeBottom = 0
    internal var abExpanded = 112f   // 由 setAppBarTitle 按有无副标题修正
    internal var month: YearMonth = YearMonth.now()

    internal lateinit var host: FrameLayout
    internal lateinit var nav: View
    internal lateinit var fab: ImageView
    /** 宽度 ≥ 600dp：底栏换成左侧 NavigationRail。 */
    internal var railMode = false
    /** 高度 < 480dp（手机横屏）：顶栏收成 64dp、不显示副标题。 */
    internal var shortWindow = false
    /** 上一次布局用的窗口尺寸；只有尺寸类变了才重建（键盘/焦点变化不重建）。 */
    internal var layoutKey = ""
    /** FAB 是否因为首页下滑而收起（只在首页生效）。 */
    internal var fabHiddenByScroll = false
    internal lateinit var appBar: FrameLayout
    internal lateinit var abBig: TextView
    internal lateinit var abSmall: TextView
    internal lateinit var abSub: TextView

    internal val navPills = ArrayList<FrameLayout>()
    internal val navIcons = ArrayList<ImageView>()
    internal val navLabels = ArrayList<TextView>()
    internal var navSel = -1
    /** M3E 弹簧动画持有者：新的过渡开始前 cancel 掉旧的，避免两条 spring 抢同一属性。 */
    private var navMotion: ValueAnimator? = null
    private var fabMotion: ValueAnimator? = null
    /** FAB 滚动收起/放出的真正速度弹簧（B：可中断、retarget 保留速度）。 */
    private val fabTySpring = SpringValue(0f)
    private val fabAlphaSpring = SpringValue(1f)
    private var pillMotion: ValueAnimator? = null
    private var pillAlphaMotion: ValueAnimator? = null
    /**
     * 页面过渡协调：`pageView` 永远指向**当前展示的那一页**（不是 host.childAt(0)）。
     * 快速连点导航时，host 里可能还留着上一轮的旧页；靠 childAt(0) 会删错页，
     * 让真正的当前页永远垫在下面（3.57 的 Reports→Settings 叠加 bug）。
     */
    private var pageView: View? = null
    private var pageMotion: ValueAnimator? = null
    private var pageExitMotion: ValueAnimator? = null
    /** 页面过渡里 extra 的两条 alpha 弹簧（新页淡入 / 顶栏淡入），取消时要一起收。 */
    private var pageFadeMotion: ValueAnimator? = null
    private var pageAppBarMotion: ValueAnimator? = null
    private var appBarHideMotion: ValueAnimator? = null
    private var backInvokedCallback: OnBackInvokedCallback? = null

    internal var editId: Long = -1L
    /** 编辑页是否正在显示。page 是在过渡动画结束时才置 3 的，动画中途按返回会误判成首页。 */
    internal var editorOpen = false
    internal var migrationReport: Migration.Result? = null
    internal var draftIncome = false
    internal var draftCatId: Long = 0L
    internal var draftAccountId: Long = 0L
    /** 记账页 Account chip 的分组 tab（null = 跟随当前选中账户的组）。 */
    internal var draftAccountGroup: String? = null
    internal var draftDate: LocalDate = LocalDate.now()
    /**
     * 时刻 `HH:mm`；空串 = 不记时刻。
     *
     * 单独一个字段而不是塞进 `LocalDate`：记账的日期粒度是「哪一天」，
     * 时刻是可选的第二个维度（默认不记，Sprouts 导入的那批才有）。
     */
    internal var draftTime: String = ""
    internal var timeValue: TextView? = null
    internal var amountText = ""
    internal var keypadView: View? = null
    internal var amountValueView: TextView? = null
    /** 键盘完全展开时的高度（收起动画用它做 0 ↔ h 的插值）。 */
    internal var keypadFullHeight = 0
    internal var origPriceView: TextView? = null
    internal var discountLabel: TextView? = null
    internal var draftDiscount: Long = 0L
    /** 折扣备注（可选）：例如「满 100 减 10」。 */
    internal var draftDiscountNote = ""
    /** 可选属性「Not in budget」：不计入预算进度（仍进收支 / 报表 / 统计）。 */
    internal var draftNotInBudget = false
    /**
     * 外币记账时手工填的汇率快照（1 原币 = rate/1e6 本位币）。0 = 还没填。
     * 每次打开表单按「账户币种上次用过的值」带出来，可改。
     */
    internal var draftRateMicro: Long = 0L
    internal var baseHintView: TextView? = null
    /** 记账类型：支出 / 收入 / 转账 */
    internal var draftTransfer = false
    internal var draftToAccountId: Long = 0L
    /** 多腿分录（高级 / 拆分）草稿。默认 false = 现有单腿表单，不让日常记账变复杂。 */
    internal var draftSplit = false
    /** 本次多腿是从单腿表单点「拆分」进入的：返回键应撤销拆分回到原单腿草稿。 */
    internal var draftSplitFromSimple = false
    internal var draftLegs: List<SplitLeg> = emptyList()
    /** 原凭证 → 已退金额；首页整页取一次，记录行用它做标注。 */
    internal var refundMarks: Map<Long, Long> = emptyMap()
    /** 有折扣的凭证：entryId → 折扣额（分）。列表里画气泡用。 */
    internal var discountMarks: Map<Long, Long> = emptyMap()
    internal var keypad: Keypad? = null
    internal var draftNote = ""
    internal var catGrid: LinearLayout? = null
    internal var segExpense: TextView? = null
    internal var segIncome: TextView? = null
    internal var segTransfer: TextView? = null
    /** 手续费：draftFee 为 0 表示按默认费率算；非 0 表示用户手填 */
    internal var draftFee: Long = 0L
    internal var feeLabel: TextView? = null
    internal var dateValue: TextView? = null

    /** 编辑中的维度（项目 / 商户）：挂在科目腿上，可空。 */
    internal var draftProjectId: Long? = null
    internal var draftMerchantId: Long? = null
    internal val draftTagIds = LinkedHashSet<Long>()

    /** 首页的维度筛选；null = 不看维度。 */
    /**
     * 筛选条件：维度（项目 / 商户 / 标签）+ 快速筛选（某一天 / 只看收支）。
     * 一个列表、语义 AND，chip 行与各页都读这一份。
     */
    internal var dimFilters: List<DimFilter> = emptyList()

    /** 只含维度：日历的每日净额只认这一层（它本来就按天分格）。 */
    internal val dimOnly: List<DimFilter> get() = dimFilters.filter { it.isDim }

    /** 维度 + 「某一天」：首页三个数字认这一层；方向筛选不参与，否则收入会被筛成 0。 */
    internal val dimWithDay: List<DimFilter> get() = dimFilters.filter { it.kind == null }

    /** 选中的日（当月日号）；null = 没选。 */
    internal val chosenDay: Int? get() = dimFilters.firstOrNull { it.day != null }?.day

    /** 选中的方向；null = 没筛。 */
    internal val chosenKind: FlowKind? get() = dimFilters.firstOrNull { it.kind != null }?.kind

    /**
     * 首页日历是否展开。默认**收起**：展开的六行月历会把「最近记录」整个顶到屏幕外。
     * 存在 Activity 上而不是卡片里——筛选、换页都会重建卡片，卡片自己记不住。
     */
    internal var calendarExpanded = false
    /** 统计页口径：0 = 月，1 = 周，2 = 年，3 = 自定义日期范围（3.91） */
    internal var statsPeriod = 0
    /** 周 / 年 / 自定义范围使用的绝对日期（ISO YYYY-MM-DD）；月口径仍由 month 派生。 */
    internal var statsFrom = ""
    internal var statsTo = ""
    /** 最近一次从 Stats 图表点进的下钻载荷（StatsDrillPage 读取）。 */
    internal var statsDrill: StatsDrill? = null
    /** 统计页「更多视角」：0 = Sankey，1 = Chord，2 = Heatmap，3 = Radial Bar */
    internal var statsChartMode = 0

    // ---- 宽屏首页的「列表 + 详情」----
    /** ≥840dp 时首页是左右两栏：左列表、右详情/概况。手机上是单列，这些字段保持空。 */
    internal var splitMode = false
    /** 右栏当前选中的凭证；-1 = 没选，右栏显示「本月概况」。 */
    internal var selectedEntryId = -1L
    internal var selectedRecord: Record? = null
    internal var paneHost: FrameLayout? = null
    internal var overviewPane: View? = null
    /** 列表行 → 视图，选中 / 悬停时改背景用（不重建整页，列表滚动位置不会跳）。 */
    internal val rowViews = HashMap<Long, View>()
    internal val hoveredRows = HashSet<Long>()
    /** 列表顺序（键盘上下移动选中）与 id → Record。 */
    internal val rowOrder = ArrayList<Long>()
    internal val rowRecords = HashMap<Long, Record>()
    /** 从搜索页打开凭证时，关闭 / 保存 / 删除后回搜索页（0 = 原 Home 流程）。 */
    internal var editorReturnPage = 0
    /** 平板上的编辑是**贴右边栏**的面板（盖住首页右栏），列表在左边继续可见。 */
    internal var editingInPane = false
    /** 面板里表单列的宽度（px）。 */
    internal var editorPaneW = 0
    internal var editorPane: View? = null
    /** 平板右栏的二级页（设置下的 4/6/8/9、首页的报表 5、报表里的凭证 7）；-1 = 没开。 */
    internal var secondaryPanePage = -1
    internal var secondaryPane: View? = null
    /** 二级页面板的宽度（px）；reserve 也按这个值算，两边必须一致 */
    internal var secondaryPaneW = 0
    /** 右侧面板左边的「宿主页」：设置 2 / 首页 0 / 报表 5。首页是 overlay（不改列），其余靠 reserve 减列。 */
    internal var secondaryPaneParent = 0
    /** 面板内的下钻来路（报表 → 凭证）；返回时先弹这个栈。 */
    internal val paneTrail = ArrayList<Int>()

    /** 右栏面板引擎：编辑面板 + 二级页面板（3.48 起收成独立的类；状态仍在上面这些字段里）。 */
    internal val panes: RightPane by lazy { RightPane(this) }

    /** 首页（3.49 起是独立的页面类 HomePage）。 */
    internal val home: HomePage by lazy { HomePage(this) }

    /** 记账表单（3.50 起是独立的页面类 EditorPage）。 */
    internal val editor: EditorPage by lazy { EditorPage(this) }

    /** 对话框与小流程（3.51 起是独立的类 MainDialogs）。 */
    internal val dialogs: MainDialogs by lazy { MainDialogs(this) }
    /** 物理键盘上能直接进金额的字符（`=` 也走 onKeypad，和点键盘一样）。 */
    internal val KEY_CHARS = "0123456789+-*/().="

    /** 转账的转出账户。放在 Activity 上而不是页面里：页面每次重建都会换实例。 */
    internal var pendingTransferFrom: Long? = null

    /**
     * 底部导航的显示顺序（下标 = 导航项，值 = 页面号）。
     * 页面号沿用旧编号（0 首页 / 1 统计 / 2 设置 / 3 编辑器 / 4 账户与科目），
     * 报表是 5，但导航里排在设置前面。
     */
    internal val NAV_PAGES = intArrayOf(0, 1, 5, 2)

    internal val REQ_CSV = 1701
    internal val REQ_IMPORT = 1702
    /** 导出目的地：kioku = 无损 ZIP 包；sprouts = 纯 Sprouts 19 列 CSV。 */
    internal var exportKind: String = "kioku"
    /** 导入文件选择时用户点的来源：kioku / sprouts / alipay / wechat。 */
    internal var importPick: String = ""
    /** 导入预览会话（Activity 持有，切页 / 旋转不丢草稿与选择）。 */
    internal var importSession: ImportSession? = null
    /** 实验性 AI 账单导入会话（与旧 ImportSession 分开；页 id 12 的 AI 分支）。 */
    internal var aiImportSession: AiImportSession? = null

    /** 维度选择里的「新增」哨兵（id 不会为负）。 */
    internal val NEW_DIM = -1L

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        registerSystemBack()
        // 只在新启动且尚未恢复状态时消费分享；recreate（换语言 / 主题）不重复导入。
        val sharedText = if (b == null) consumeSharedText(intent) else null
        store = Store(this)
        val migrated = store.migrateIfNeeded()
        migrationReport = migrated
        L.lang = store.lang
        L.langPrefProvider = { store.langPref }
        month = YearMonth.now()
        c = themeColors()
        // 周期/分期：启动时补记到今天（凭证日期取到期日），数条数给个提示
        val posted = try { store.postDueRules() } catch (e: Exception) { 0 }
        applySystemBars()
        buildShell()
        layoutKey = layoutKeyOf(resources.configuration)
        if (AppearancePage.reopenAfterRecreate) {
            AppearancePage.reopenAfterRecreate = false
            showPage(AppearancePage.PAGE_ID, PageAnim.NONE)
            pageOrigin = 2
        } else {
            showPage(0)
        }
        if (sharedText != null) AiImportPage.startFromText(this, sharedText, "share")
        if (posted > 0) toast(String.format(L.t("recurring_posted"), posted))
    }

    /** 系统分享的 text/plain 只作为 AI 草稿输入；消费后清掉 action，避免复用同一 Intent。 */
    private fun consumeSharedText(i: Intent?): String? {
        if (i?.action != Intent.ACTION_SEND) return null
        if (i.type?.startsWith("text/") != true) return null
        val text = i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
        i.action = null
        i.removeExtra(Intent.EXTRA_TEXT)
        return text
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
        c = themeColors()
        applySystemBars()
        lastScrollY = 0
        buildShell()
        layoutKey = layoutKeyOf(resources.configuration)
        if (wasEditor && isExpandedWindow()) {
            // 平板：先重建首页，再把编辑面板贴回右栏（草稿字段都在 Activity 上）
            editingInPane = false
            // 从搜索页打开的编辑，变宽后底页要保持搜索页；关闭面板仍回搜索页。
            showPage(if (editorReturnPage != 0) editorReturnPage else 0, PageAnim.NONE)
            editingInPane = true
            editorOpen = true
            panes.showEditorPane()
        } else if (wasEditor) {
            // 窄了：回到全屏编辑页
            editingInPane = false
            showPage(3, PageAnim.NONE)
        } else if (wasSecondary >= 0) {
            secondaryPanePage = -1
            if (isExpandedWindow()) {
                panes.openSecondaryPane(wasSecondary)
            } else {
                // 变窄 → 整页；返回时回到它的宿主页（设置 / 首页 / 报表）
                pageOrigin = paneParentOf(wasSecondary)
                showPage(wasSecondary, PageAnim.NONE)
            }
        } else if (page in SUBPAGES && page != 5 && pageOrigin == paneParentOf(page) && isExpandedWindow()) {
            // 变宽：从宿主页开的二级页整页 → 重新贴回右栏（报表整页是顶层目的地，不自动面板化）
            panes.openSecondaryPane(page)
        } else {
            showPage(page, PageAnim.NONE)
        }
    }

    internal fun layoutKeyOf(cfg: Configuration): String =
        "${cfg.screenWidthDp}x${cfg.screenHeightDp}@${cfg.orientation}"

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            backInvokedCallback?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        }
        backInvokedCallback = null
        Adaptive.reserveWidthDp = 0
        // 切账本会重建 Activity：先把当前库关掉，别让旧连接挂着文件
        if (::store.isInitialized) {
            try { store.db.close() } catch (e: Exception) { }
        }
        super.onDestroy()
    }

    /** singleTop：App 已在前台 / 后台任务里时收到系统分享，不叠加第二个 MainActivity。 */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val shared = consumeSharedText(intent) ?: return
        MdDialog.dismissAllForIncoming()
        BottomSheet.dismiss()
        if (editorOpen || page == 3) {
            editorOpen = false
            editingInPane = false
            editId = -1L
            panes.dismissEditorPane()
        }
        showPage(0, PageAnim.NONE)
        AiImportPage.startFromText(this, shared, "share")
    }

    /**
     * 退出到桌面时顺手刷新桌面小组件（记账 / 改预算 / 切语言都发生在这之前）。
     * 小组件刷新失败只记日志，不能影响主流程。
     */
    override fun onStop() {
        super.onStop()
        try { LedgerWidgetProvider.requestRefresh(applicationContext) } catch (_: Throwable) { }
    }

    /**
     * Android 13+ 的系统返回（按键与手势）走 OnBackInvokedDispatcher。
     * 只覆写已废弃的 onBackPressed() 在 Android 16/17 上不会再被系统调用，结果就是
     * 任意页面按返回都直接 finish；这里显式把新回调接到同一份 handleBack()。
     */
    private fun registerSystemBack() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val callback = OnBackInvokedCallback {
            if (!handleBack()) finishAfterTransition()
        }
        backInvokedCallback = callback
        onBackInvokedDispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback
        )
    }

    /** 回到前台时也刷一次：跨月 / 改过系统日期后，不必等到下一次 30 分钟周期。 */
    override fun onResume() {
        super.onResume()
        try { LedgerWidgetProvider.requestRefresh(applicationContext) } catch (_: Throwable) { }
    }

    private fun themeColors(): Colors =
        AppTheme.of(this, isDark(), store.themePreset, store.dynamicColor, store.amoledDark)

    /** 生效的深浅色：Color Mode 跟随系统时读系统配置，否则由用户偏好强制。 */
    internal fun isDark(): Boolean = store.resolvedDark(
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    )

    internal fun applySystemBars() {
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

    internal fun dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
    internal fun dpf(v: Float): Float = v * resources.displayMetrics.density

    /**
     * 打开搜索页（v3.89 从底部面板重构为独立整页）。入口仍是 Home 月份条右侧的搜索 / 筛选按钮，
     * 以及 Home 的筛选 chip 主体。日历的「某一天」是当月相对筛选；进搜索页时先换算成绝对日期 range。
     */
    internal fun openSearchPage() {
        val day = dimFilters.firstOrNull { it.day != null }?.day
        if (day != null) {
            val d = month.atDay(day.coerceIn(1, month.lengthOfMonth()))
            dimFilters = dimFilters.filterNot { it.day != null } +
                DimFilter(
                    false, 0L, searchDateLabel(d.toString(), d.toString()),
                    fromDate = d.toString(), toDate = d.toString()
                )
        }
        hideKeyboard()
        showPage(SearchPage.PAGE_ID, PageAnim.SLIDE_FORWARD)
    }

    internal fun money(v: Double): String = moneyText(v, store.currency)

    /** 记账页当前用的币种：转账看转出账户，其余看账户（科目恒本位币）。 */
    internal fun draftCurrency(): String =
        store.accountMap()[draftAccountId]?.currency ?: store.baseCurrency

    /**
     * 点金额栏的币种符号：解释「这一笔为什么是这个币种」。
     *
     * 币种**跟着账户走**（账户币种是唯一真相，凭证记的是账户的原币金额），所以这里不能
     * 直接给个币种下拉——那样会造出「账户是 CNY、凭证却被当成 USD」的脏数据。
     * 要记外币，就得去账户页把那个账户的币种改掉（改币种会走 P1c 的重标流程）。
     */
    internal fun explainDraftCurrency() {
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
    internal fun draftIsForeign(): Boolean = draftCurrency() != store.baseCurrency

    /** 记账页的金额文字：按 [draftCurrency] 的符号与小数位，**不是**本位币。 */
    internal fun edMoney(v: Double): String =
        moneyText(Math.round(v * 100), Currencies.symbol(draftCurrency()))

    internal fun rateText(): String {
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

    internal fun lpw(top: Float = 0f, bottom: Float = 0f, height: Int = WRAP): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(MATCH, height).apply {
            topMargin = dp(top)
            bottomMargin = dp(bottom)
        }

    internal fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    internal fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val f = currentFocus ?: return
        imm.hideSoftInputFromWindow(f.windowToken, 0)
    }

    /**
     * 立刻清掉 host 上可能残留的 IME 底部 inset（hideKeyboard 是异步的）。
     * 从搜索框带着系统键盘进编辑页 / 切页时，旧的 padding 会把新页压扁。
     */
    internal fun resetImeInset() {
        lastImeBottom = 0
        host.setPadding(railWidthPx(), statusInset, 0, 0)
        applyAppBarHeight(lastScrollY)
    }


    // ---------------------------------------------------------------- shell

    internal fun buildShell() {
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
            // Android 15+ 强制 edge-to-edge：adjustResize 不再缩窗口，IME 只以 insets 的形式通知。
            // 之前只把 bottom 用到 nav / FAB 的内边距上，host 的底部内边距一直是 0 —— 所以点
            // 「Optional note」弹出输入法后，备注和 Save 都在键盘底下。把 IME 的高度让给 host，
            // 页面的 ScrollView 才会真的变矮，被挡的内容就能滚出来。
            val imeBottom = if (Build.VERSION.SDK_INT >= 35) {
                insets.getInsets(android.view.WindowInsets.Type.ime()).bottom
            } else {
                0
            }
            val imeJustShown = imeBottom > 0 && lastImeBottom == 0
            lastImeBottom = imeBottom
            host.setPadding(railWidthPx(), top, 0, imeBottom)
            // 输入法刚弹出来：编辑页滚到底，让备注和它下面的 Save 一起露出来
            if (imeJustShown && (page == 3 || editingInPane)) editor.scrollToBottom()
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
    internal val AB_EXPANDED = 120f   // 带副标题（首页）
    internal val AB_COMPACT = 100f    // 只有标题（统计 / 设置）
    internal val AB_COLLAPSED = 64f

    /**
     * 大标题收起的滚动距离：**固定 40dp**。
     * 原来按「栏高差」算（148 - 64 = 84dp），得划半个屏幕标题才让开；
     * 手指刚动就该把位置让给内容。
     */
    internal val AB_COLLAPSE_SCROLL = 40f

    internal fun buildAppBar(): FrameLayout {
        val bar = FrameLayout(this)
        bar.setBackgroundColor(c.surface)

        // 展开态标题：DisplaySmall 36sp；M3E emphasized 字重 500，字距收紧。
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

        abSub = txt("", TypeRole.TitleMedium.size, c.onSurfaceVariant, medium = true)
        bar.addView(abSub, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START).apply {
            bottomMargin = dp(Space.l)
        })
        return bar
    }

    internal fun setAppBarTitle(title: String, sub: String?) {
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
    internal fun setAppBarVisible(visible: Boolean) {
        appBar.animate().cancel()
        appBarHideMotion?.cancel()
        appBarHideMotion = null
        if (!Motion.enabled(this)) {
            appBar.visibility = if (visible) View.VISIBLE else View.GONE
            appBar.alpha = 1f
            return
        }
        if (visible) {
            appBar.visibility = View.VISIBLE
            appBar.alpha = 1f
        } else {
            appBarHideMotion = SpringValue(appBar.alpha).animateTo(
                this, M3ESpring.expressiveFastEffects, 0f,
                onUpdate = { appBar.alpha = it },
                onEnd = {
                    appBarHideMotion = null
                    if (page == 3) appBar.visibility = View.GONE
                }
            )
        }
    }

    /** 滚动 0..72dp 之间把大标题栏收成 64dp 的小标题栏。 */
    internal fun applyAppBarHeight(scrollY: Int) {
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
        // M3E scrolled top app bar：滚动后容器从 surface 过渡到 surfaceContainer。
        appBar.setBackgroundColor(mix(c.surface, c.surfaceContainer, t))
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
    internal fun setNavVisible(visible: Boolean) {
        nav.animate().cancel()
        navMotion?.cancel()
        navMotion = null
        if (!Motion.enabled(this)) {
            nav.visibility = if (visible) View.VISIBLE else View.GONE
            nav.alpha = 1f
            nav.translationY = 0f
            nav.translationX = 0f
            return
        }
        val off = if (railMode) dpf(Size.railWidth) else (if (nav.height > 0) nav.height.toFloat() else dpf(72f))
        if (visible) {
            // 已经在位就不要重复播入场动画（每次 showPage 都会调到这里）
            if (nav.visibility == View.VISIBLE && nav.translationY == 0f && nav.translationX == 0f) return
            nav.visibility = View.VISIBLE
            nav.alpha = 0f
            if (railMode) nav.translationX = -off else nav.translationY = off
            navMotion = MotionSpec.runSprings(
                this,
                spatial = M3ESpring.expressiveDefaultSpatial,
                effects = M3ESpring.expressiveDefaultEffects,
                onEnd = { navMotion = null }
            ) { sp, ef ->
                if (railMode) nav.translationX = -off * (1f - sp) else nav.translationY = off * (1f - sp)
                nav.alpha = ef
            }
        } else {
            val fromX = nav.translationX
            val fromY = nav.translationY
            val fromAlpha = nav.alpha
            val target = if (railMode) -off else off
            navMotion = MotionSpec.runSprings(
                this,
                spatial = M3ESpring.expressiveFastSpatial,
                effects = M3ESpring.expressiveFastEffects,
                onEnd = {
                    navMotion = null
                    if (!visible) nav.visibility = View.GONE
                }
            ) { sp, ef ->
                if (railMode) nav.translationX = fromX + (target - fromX) * sp
                else nav.translationY = fromY + (target - fromY) * sp
                nav.alpha = fromAlpha * (1f - ef)
            }
        }
    }

    /** 四个顶层目的地：图标与文案（导航条 / 导航轨共用）。 */
    internal val NAV_ICONS = intArrayOf(
        R.drawable.ic_home, R.drawable.ic_stats, R.drawable.ic_reports, R.drawable.ic_settings
    )
    /** M3E：选中态用 Material Symbols Rounded 的 filled 变体，不靠换色硬撑。 */
    internal val NAV_ICONS_FILLED = intArrayOf(
        R.drawable.ic_home_fill, R.drawable.ic_stats_fill, R.drawable.ic_reports_fill, R.drawable.ic_settings_fill
    )
    internal val NAV_KEYS = arrayOf("tab_home", "tab_stats", "tab_report", "tab_settings")

    /**
     * 一个导航项：选中指示器（胶囊）+ 图标 + label。
     *
     * 底栏与导航轨只有尺寸/排布不同（指示器 64→56、内边距、单项高度），
     * 状态、点击、动画都走同一份代码，避免两套导航各写一遍后行为漂移。
     */
    internal fun navItem(i: Int, rail: Boolean): View {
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
                        pillMotion?.cancel()
                        pill.scaleX = 0.88f
                        pill.scaleY = 0.88f
                        pillMotion = MotionSpec.spatial(
                            this@MainActivity,
                            M3ESpring.expressiveFastSpatial,
                            onEnd = { pillMotion = null }
                        ) { sp ->
                            pill.scaleX = 0.88f + 0.12f * sp
                            pill.scaleY = 0.88f + 0.12f * sp
                        }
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
    internal fun buildNav(): LinearLayout {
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
    internal fun buildRail(): LinearLayout {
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
    internal fun setFabScrolled(hidden: Boolean) {
        if (fabHiddenByScroll == hidden) return
        fabHiddenByScroll = hidden
        if (fab.visibility != View.VISIBLE) return
        val dy = fab.height.toFloat() + dp(Space.xl)
        fab.animate().cancel()
        fabMotion?.cancel()
        // 中间反转滚动方向时：SpringValue 用当前 translation / alpha 的 value+velocity
        // 直接重定向（velocity-aware），而不是像旧的 runSprings 那样从零速度重开。
        val ss = if (hidden) M3ESpring.expressiveFastSpatial else M3ESpring.expressiveDefaultSpatial
        val es = if (hidden) M3ESpring.expressiveFastEffects else M3ESpring.expressiveDefaultEffects
        val targetY = if (hidden) dy else 0f
        val targetAlpha = if (hidden) 0f else 1f
        fabMotion = fabTySpring.animateTo(this, ss, targetY, onUpdate = { fab.translationY = it }, onEnd = {
            fabMotion = null
            fab.isClickable = !fabHiddenByScroll
        })
        fabAlphaSpring.animateTo(this, es, targetAlpha, onUpdate = { fab.alpha = it })
    }

    /** 复位到「可见」状态（切页或重建时用）。 */
    internal fun resetFabScroll() {
        // container transform 播放期间由它自己控制 FAB 的透明与位置，这里不要插手，
        // 否则返回动画里 FAB 会「啪」地整块出现，看起来像闪一下。
        if (transforming) return
        fabHiddenByScroll = false
        fab.animate().cancel()
        fabMotion?.cancel()
        fabMotion = null
        fabTySpring.snap(0f)
        fabAlphaSpring.snap(1f)
        fab.translationY = 0f
        fab.alpha = 1f
        fab.isClickable = true
    }

    /**
     * 直接把 FAB 置为「已随滚动收起」的终态（不再播位移动画）。
     * 用于恢复滚动位置后：FAB 不能停在顶部可见态，也不该在 container 收尾时弹出来再滑走。
     */
    internal fun hideFabImmediately() {
        fab.animate().cancel()
        fabMotion?.cancel()
        fabMotion = null
        fabHiddenByScroll = true
        fabTySpring.snap(fab.height.toFloat() + dp(Space.xl))
        fabAlphaSpring.snap(0f)
        fab.translationY = fab.height.toFloat() + dp(Space.xl)
        fab.alpha = 0f
        fab.isClickable = false
    }

    internal fun buildFab(): ImageView = ImageView(this).apply {
        setImageResource(R.drawable.ic_add)
        setColorFilter(c.onPrimaryContainer)
        val p = dp(Space.l)
        setPadding(p, p, p, p)
        background = rippleBg(c.primaryContainer, Shape.L, withAlpha(c.onPrimaryContainer, StateLayer.PRESSED))
        elevation = dpf(3f)
        isClickable = true
        contentDescription = L.t("new_entry")
        setOnClickListener { panes.openEditor(null) }
        // 长按 → 「更多」面板：转账 / 往来 / 报销 / 期初。
        // 不占底栏（保持 4 个 tab），也不改交易类型，只是把非常规记录收进一个入口。
        setOnLongClickListener {
            MoreSheet.show(this@MainActivity, c, store) { showPage(page) }
            true
        }
        // M3E 按压：scale + corner-radius morph（16 → 20dp），fast spatial 弹簧
        with(Components) { pressMorph(dpf(Shape.L), dpf(Shape.LPlus)) }
    }

    internal fun updateNav() {
        // 账户与科目是从设置进的二级页面，导航上仍然高亮「设置」
        // 二级页没有自己的 tab：高亮「来的时候点的那一个」（设置→账户 就还亮点在设置上）
        val hi = when {
            page == 3 -> NAV_PAGES.indexOf(0)
            page in SECONDARY_PAGES -> NAV_PAGES.indexOf(pageOrigin)
            else -> NAV_PAGES.indexOf(page)
        }.coerceAtLeast(0)
        // 切换 tab 时把旧 pill 复位（旧的弹簧中途被取消后可能停在 0.6 / 0.4）。
        if (navSel != hi && navSel in navPills.indices) {
            navPills[navSel].scaleX = 1f
            navPills[navSel].scaleY = 1f
            navPills[navSel].alpha = 1f
        }
        for (i in navPills.indices) {
            val sel = i == hi
            navPills[i].background =
                if (sel) roundBg(c.secondaryContainer, Shape.FULL) else null
            navIcons[i].setImageResource(if (sel) NAV_ICONS_FILLED[i] else NAV_ICONS[i])
            navIcons[i].setColorFilter(if (sel) c.onSecondaryContainer else c.onSurfaceVariant)
            if (sel && navSel != hi && Motion.enabled(this)) {
                pillMotion?.cancel()
                pillAlphaMotion?.cancel()
                val pill = navPills[i]
                pill.scaleX = 0.6f
                pill.scaleY = 0.6f
                pill.alpha = 0.4f
                pillMotion = SpringValue(0.6f).animateTo(
                    this, M3ESpring.expressiveFastSpatial, 1f,
                    onUpdate = { s ->
                        pill.scaleX = s
                        pill.scaleY = s
                    },
                    onEnd = { pillMotion = null }
                )
                pillAlphaMotion = SpringValue(0.4f).animateTo(
                    this, M3ESpring.expressiveFastEffects, 1f,
                    onUpdate = { pill.alpha = it }
                )
            } else if (sel && navSel != hi) {
                navPills[i].scaleX = 1f
                navPills[i].scaleY = 1f
                navPills[i].alpha = 1f
            }
            // M3E navigation bar：active label 改用 secondary（基线 M3 是 onSurface）。
            navLabels[i].setTextColor(if (sel) c.secondary else c.onSurfaceVariant)
        }
        navSel = hi
    }

    /** 构建页面时顺带把 AppBar 的标题切过来（标题只在 AppBar 里出现，页面内不再重复）。 */
    internal fun buildPage(p: Int): View {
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
            SearchPage.PAGE_ID -> setAppBarTitle(L.t("filter_title"), null)
            StatsDrillPage.PAGE_ID -> setAppBarTitle(L.t("stats_drill_title"), null)
            ImportPage.PAGE_ID -> setAppBarTitle(L.t("import_title"), null)
            AppearancePage.PAGE_ID -> setAppBarTitle(L.t("appearance_title"), null)
            else -> setAppBarVisible(false)
        }
        return when (p) {
            0 -> home.homePage()
            1 -> StatsPage(this).build()
            2 -> SettingsPage(this).build()
            4 -> panes.accountsPage()
            5 -> ReportsPage(
                this, c, store, { showPage(5) }, { showPage(7) }, dimFilters,
                onAccounts = {
                    accountsOpenAtAccountsSection = true
                    showPage(4)
                }, onRates = { showPage(8) }
            ).build()
            6 -> RecurringPage(this, c, store) { showPage(6) }.build()
            7 -> VouchersPage(this, c, store, dimFilters) { showPage(7) }.build()
            8 -> panes.ratesPage()
            9 -> panes.backupsPage()
            SearchPage.PAGE_ID -> SearchPage(this, c, store).build()
            StatsDrillPage.PAGE_ID -> StatsDrillPage(this, c, store).build()
            ImportPage.PAGE_ID -> ImportPage(this, c, store).build()
            AppearancePage.PAGE_ID -> AppearancePage(this, c, store).build()
            else -> editor.editorPage()
        }
    }

    /**
     * 二级页面（账户 / 定期 / 凭证 / 汇率）是**从某一页点进来的**，返回时该回到那一页：
     * 从设置进的回设置，从报表进的回报表。以前一律 showPage(0)，等于把来的路丢了。
     *
     * 只记一层：二级页之间不互相跳，够用，也不会像完整栈那样跟底部 tab 打架。
     */
    internal val SECONDARY_PAGES = intArrayOf(4, 6, 7, 8, 9, SearchPage.PAGE_ID, StatsDrillPage.PAGE_ID, ImportPage.PAGE_ID, AppearancePage.PAGE_ID)
    internal var pageOrigin = 0
    /** 从 Reports 的账户分组卡进入 Accounts 页时，直接滚到「账户」区而不是停在科目区。 */
    internal var accountsOpenAtAccountsSection = false

    /**
     * 页面根视图的布局：普通页**铺满可用宽度**（大屏不留两侧空档），手机上也是铺满；
     * 表单列的宽度在 [pageScroll] 里单独收窄。
     *
     * 编辑页保持全屏——它的入场/退场是 container transform，按「整页 vs FAB」算的缩放，
     * 页面本身变窄会把落点算歪；表单宽度由 [pageScroll] 在里面收窄。
     */
    internal fun pageParams(p: Int): FrameLayout.LayoutParams =
        FrameLayout.LayoutParams(
            if (p == 3) MATCH else contentWidthPx(),
            MATCH,
            // 右侧二级页面板开着时，底页必须贴左（内容宽 = 窗口 − 面板）；
            // 居中会左边留空、右边压到面板底下
            if (secondaryPanePage >= 0 && p != 3) Gravity.START else Gravity.CENTER_HORIZONTAL
        )

    /** 能住进右栏的页：设置下的 4/6/8/9、首页的报表 5、报表里的凭证 7。 */
    internal val SUBPAGES = intArrayOf(4, 5, 6, 7, 8, 9)

    /** 这个二级页的宿主页：设置 2 ↔ 4/6/8/9；首页 0 ↔ 报表 5；报表 5 ↔ 凭证 7。 */
    internal fun paneParentOf(p: Int): Int = when (p) {
        5 -> 0
        7 -> 5
        else -> 2
    }

    /** 正在内部重建底页（openSecondaryPane 里调 showPage(parent)）：此时不要再次按「开面板」处理。 */
    internal var paneOpening = false

    /**
     * 中止并清理进行中的页面过渡：保留 [pageView]（当前展示页），移除 host 里其它旧页残留，
     * 复位保留页的 alpha / scale / translation。
     *
     * 3.57 的 Reports→Settings 叠加 bug：过渡期间旧页会延迟移除（最长 ~660ms），
     * 如果这时再切页，`host.getChildAt(0)` 取到的是更早的旧页，真正的当前页反而永远不会被移除。
     * 之后所有过渡都以 [pageView] 为准，不再靠 child index。
     */
    private fun cancelPageTransition() {
        pageMotion?.cancel()
        pageMotion = null
        pageExitMotion?.cancel()
        pageExitMotion = null
        pageFadeMotion?.cancel()
        pageFadeMotion = null
        pageAppBarMotion?.cancel()
        pageAppBarMotion = null
        appBarHideMotion?.cancel()
        appBarHideMotion = null
        appBar.animate().cancel()
        val keep = pageView
        if (keep != null) {
            keep.animate().cancel()
            keep.alpha = 1f
            keep.scaleX = 1f
            keep.scaleY = 1f
            keep.translationX = 0f
            keep.translationY = 0f
        }
        for (i in host.childCount - 1 downTo 0) {
            val ch = host.getChildAt(i)
            if (ch !== keep) {
                ch.animate().cancel()
                host.removeViewAt(i)
            }
        }
    }

    internal fun showPage(p: Int, anim: PageAnim = PageAnim.NONE) {
        // 平板右栏编辑：表单里改账户/类型会重建编辑页 → 只重建右栏面板，首页不动
        if (p == 3 && editingInPane) {
            panes.showEditorPane()
            return
        }
        // 面板开着的时候切到别的页：先收面板（等同返回），别把旧面板留在新页上
        if (editingInPane) {
            editingInPane = false
            editorOpen = false
            editId = -1L
            panes.dismissEditorPane()
        }
        // 平板右栏：设置 → 账户/周期/汇率/备份；首页 → 报表；报表 → 凭证
        if (p in SUBPAGES && !paneOpening) {
            if (secondaryPanePage == p) {
                panes.showSecondaryPane()
                return
            }
            // 已经在面板里：继续下钻（报表面板 → 凭证面板）
            if (secondaryPane != null && secondaryPanePage == paneParentOf(p)) {
                paneTrail.add(secondaryPanePage)
                secondaryPanePage = p
                panes.showSecondaryPane()
                return
            }
            // 从整页打开二级页；报表(5) 只能从首页的结余 tile 走 openReports() 开成面板，
            // 导航轨上的「报表」仍然是整页顶层目的地，所以这里排除 5
            if (p != 5 && secondaryPane == null && isExpandedWindow() && page == paneParentOf(p)) {
                panes.openSecondaryPane(p)
                return
            }
        }
        // 右栏二级页面板开着时去别的页：先收面板
        if (secondaryPane != null) panes.closeSecondaryPane(rebuild = false)
        // 任何新跳转先收掉上一轮过渡残留，再以真正当前的 pageView 作为 old；
        // 这样快速连点 Reports → Settings 时，被淡出的永远是 Reports，而不是更早的 Home。
        cancelPageTransition()
        val old = pageView ?: if (host.childCount > 0) host.getChildAt(0) else null
        // 只记「顶层 → 二级」这一次跃迁；二级页内部重建（保存后 showPage(4)）不改来源
        // editor(3) 返回搜索页时不要把来源记成编辑页（否则搜索页再返回会回到编辑页）。
        if (p in SECONDARY_PAGES && page !in SECONDARY_PAGES && page != 3) pageOrigin = page
        // 搜索页设置了绝对日期 range 后回 Home：把 Home 的月份带到 range 开始（或仅有结束）的月份，
        // 否则 Home 仍停在原来的当月，会出现「明明搜到了、回来却空空如也」的错觉。
        if (p == 0 && page == SearchPage.PAGE_ID) {
            val iso = dimFilters.firstOrNull { it.fromDate != null }?.fromDate
                ?: dimFilters.firstOrNull { it.toDate != null }?.toDate
            if (iso != null) {
                try {
                    month = YearMonth.from(LocalDate.parse(iso))
                } catch (e: Exception) {
                    // 非法 ISO 不应存在（日期选择器只会写合法值）；保持当前月即可。
                }
            }
        }
        page = p
        // 转账的两步点击只在管理页内成立，离开就作废，避免下次进来还挂着半截状态
        if (p != 4) pendingTransferFrom = null
        hideKeyboard()
        // IME 收起是异步的：立刻建新页时 host 可能还留着旧的底部 IME padding，
        // 会把编辑页 / 搜索页压扁。先把旧 padding 复位，后续 insets 回调会再校正。
        resetImeInset()
        val v = buildPage(p)
        // FAB 是 Home 记录流的页面级主操作（记一笔），不是全局悬浮入口：
        // 只在 Home 显示；Stats / Reports 是阅读分析页，Settings 及其二级页没有创建凭证的上下文
        // （Accounts / Recurring 等有自己的 Add，避免重复和遮挡列表）。编辑页由 container transform 隐藏。
        fab.visibility = if (p == 0) View.VISIBLE else View.INVISIBLE
        // 每次重建都复位：新页面滚动位置在顶部，FAB 该出现
        resetFabScroll()
        if (p == 3) setNavVisible(false) else setNavVisible(true)
        updateNav()

        if (!Motion.enabled(this) || anim == PageAnim.NONE || old == null) {
            pageMotion = null
            pageExitMotion = null
            host.removeAllViews()
            host.addView(v, pageParams(p))
            pageView = v
            return
        }

        // 顶栏（标题/副标题）在 buildPage 里已经换成新页的文案。
        // 如果让它立刻显示，就会出现「标题瞬间切换、内容 90ms 后才淡入」的两截感，
        // 所以这里把顶栏一起纳入过渡：先透明，再随新页淡入。
        appBar.alpha = 0f
        fun fadeAppBarIn(delayMs: Long) {
            pageAppBarMotion?.cancel()
            appBarHideMotion?.cancel()
            appBarHideMotion = null
            appBar.alpha = 0f
            pageAppBarMotion = SpringValue(0f).animateTo(
                this, M3ESpring.expressiveDefaultEffects, 1f, startDelayMs = delayMs,
                onUpdate = { appBar.alpha = it }
            )
        }

        when (anim) {
            // M3E fade-through：旧页 alpha 走 fast effects；新页 alpha 走 default effects，
            // scale 走 default spatial（轻微过冲）。不再共用一条曲线、不再写死 90/40ms。
            PageAnim.FADE_THROUGH -> {
                val outMs = MotionSpec.fastEffectsMs(this)
                fadeAppBarIn(outMs)
                pageExitMotion = SpringValue(1f).animateTo(
                    this, M3ESpring.expressiveFastEffects, 0f,
                    onUpdate = { old.alpha = it }
                )
                // 新页也必须有**不透明底**：淡入期间 / 连点切页时，旧页绝不能透出来叠字。
                v.setBackgroundColor(c.surface)
                v.alpha = 0f
                v.scaleX = 0.92f
                v.scaleY = 0.92f
                host.addView(v, pageParams(p))
                pageView = v
                pageFadeMotion = SpringValue(0f).animateTo(
                    this, M3ESpring.expressiveDefaultEffects, 1f,
                    startDelayMs = outMs,
                    onUpdate = { v.alpha = it }
                )
                pageMotion = SpringValue(0.92f).animateTo(
                    this, M3ESpring.expressiveDefaultSpatial, 1f,
                    startDelayMs = outMs,
                    onUpdate = { s ->
                        v.scaleX = s
                        v.scaleY = s
                    },
                    onEnd = {
                        pageMotion = null
                        if (old !== pageView && old.parent === host) host.removeView(old)
                    }
                )
            }

            // M3E shared-axis X：旧页退 16dp（fast spatial）+ alpha 淡出（fast effects），
            // 新页从 24dp 进（default spatial，带轻微回弹）；新页要有不透明底盖住旧页。
            PageAnim.SLIDE_FORWARD, PageAnim.SLIDE_BACK -> {
                fadeAppBarIn(0L)
                val dir = if (anim == PageAnim.SLIDE_FORWARD) 1f else -1f
                val exitDx = dir * dpf(16f)
                pageExitMotion = SpringValue(0f).animateTo(
                    this, M3ESpring.expressiveFastSpatial, -exitDx,
                    onUpdate = { old.translationX = it }
                )
                pageFadeMotion = SpringValue(1f).animateTo(
                    this, M3ESpring.expressiveFastEffects, 0f,
                    onUpdate = { old.alpha = it }
                )
                v.setBackgroundColor(c.surface)
                val enterDx = dir * dpf(24f)
                v.translationX = enterDx
                host.addView(v, pageParams(p))
                pageView = v
                pageMotion = SpringValue(enterDx).animateTo(
                    this, M3ESpring.expressiveDefaultSpatial, 0f,
                    onUpdate = { v.translationX = it },
                    onEnd = {
                        pageMotion = null
                        if (old !== pageView && old.parent === host) host.removeView(old)
                    }
                )
            }

            PageAnim.NONE -> Unit
        }
    }

    internal var transforming = false
    /** 上次 container transform 的起点矩形（host 坐标）；关闭时回到同一个记录行 / FAB。 */
    private var lastMorphRect: RectF? = null
    private var lastMorphRadius = 0f
    /** 上次是从 FAB 打开（而不是某条记录行）：关闭时应落到 **当前** FAB，而不是保存的旧矩形。 */
    private var lastMorphFromFab = false
    /** 打开一条记录行时抓下的行快照；返回容器收拢末段用它作为「容器里的 incoming 内容」。 */
    private var lastRowSnapshot: Bitmap? = null
    /** Home 当前滚动位置（px）；打开编辑页时记下，返回 / 保存重建 Home 后恢复。 */
    internal var homeScrollY = 0
    /** 一次性 Home 滚动恢复值；-1 = 不恢复（普通重建从顶部开始）。 */
    internal var homeScrollRestoreY = -1

    /**
     * Container transform：目标内容按**最终尺寸**布局，被一个可动画的圆角矩形裁切着露出来。
     *
     * 前进：FAB / 记录行 → 编辑页（内容淡入，源元素淡出）
     * 返回：编辑页 → FAB 位置（内容淡出，FAB 淡入）
     *
     * 与"缩放一个色块"的做法相比：没有非等比缩放导致的圆角变形，内容从第一帧就参与裁切。
     */
    /**
     * 编辑页 ↔ 首页的 **M3E container transform**（3.57 起接回 [MorphContainer]）。
     *
     * 目标页按最终尺寸布局，被 `MorphContainer` 的圆角裁剪矩形从来源（FAB 或记录行）展开到全屏；
     * 关闭时反向收回到保存的起点。矩形 / 圆角走 default spatial 弹簧（轻微过冲），
     * 内容与 FAB 的 alpha 走 effects 弹簧（不过冲）。
     *
     * 首帧的 `setMorph` 必须在 `addView` 之前设置，避免整页闪一帧；来源坐标用
     * `getLocationInWindow` 转 host 坐标，并 clamp 到 host 内。
     */
    /** 把一行记录画进 Bitmap：返回容器末段作为 incoming 内容，容器里不再只剩空底色。 */
    private fun snapshotRow(v: View?): Bitmap? {
        if (v == null || v.width <= 0 || v.height <= 0) return null
        return try {
            val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(bmp))
            bmp
        } catch (e: Exception) {
            null
        }
    }

    internal fun containerTransform(origin: View?, closing: Boolean, prepare: () -> Unit) {
        if (transforming) return
        val destPage = if (closing) 0 else 3
        val hostW = host.width.toFloat()
        val hostH = host.height.toFloat()
        if (!Motion.enabled(this) || hostW <= 0f || hostH <= 0f) {
            prepare()
            showPage(destPage, if (closing) PageAnim.SLIDE_BACK else PageAnim.SLIDE_FORWARD)
            return
        }
        // 先把任何尚未收尾的页面过渡收干净（保留当前页；旧页残留全部移除），再做 morph。
        cancelPageTransition()

        val hl = IntArray(2)
        host.getLocationInWindow(hl)
        fun rectInHost(v: View?): RectF? {
            if (v == null || v.width <= 0 || v.height <= 0) return null
            val loc = IntArray(2)
            v.getLocationInWindow(loc)
            val r = RectF(
                (loc[0] - hl[0]).toFloat(),
                (loc[1] - hl[1]).toFloat(),
                (loc[0] - hl[0] + v.width).toFloat(),
                (loc[1] - hl[1] + v.height).toFloat()
            )
            r.left = r.left.coerceIn(0f, hostW)
            r.top = r.top.coerceIn(0f, hostH)
            r.right = r.right.coerceIn(0f, hostW)
            r.bottom = r.bottom.coerceIn(0f, hostH)
            return if (r.width() > 1f && r.height() > 1f) r else null
        }
        val fabRect = rectInHost(fab) ?: RectF(hostW - dpf(Size.fab + Space.l), hostH - dpf(Size.fabBottomMargin + Size.fab), hostW - dpf(Space.l), hostH - dpf(Size.fabBottomMargin))
        // host 有 padding（顶 = 状态栏 inset；轨道模式左侧 = rail；IME = 底部）。MorphContainer
        // 是 host 的子视图，它的 (0,0) 在 host **内容区**左上角，而 rectInHost() 得到的是
        // 相对 host 窗口左上角的坐标。所以喂给 setMorph 的矩形必须先减去 paddingLeft/Top，
        // 否则整体向下偏移一个状态栏高度（1216×2640 上 ~135px）—— 返回动画就会收在 FAB 下方，
        // 黑块底边正好比 FAB 低一个 status inset；前进的起点同样偏下。
        val padL = host.paddingLeft.toFloat()
        val padT = host.paddingTop.toFloat()
        val fullRect = RectF(-padL, -padT, hostW - padL, hostH - padT)

        prepare()
        if (closing) {
            // 返回前先把 FAB 的滚动收起位移复位。**必须在 transforming = true 之前**：
            // resetFabScroll() 在 transforming 期间会早退（留给动画收尾），而这里要的是
            // 「当前真实 FAB 位置」作为落点。否则 Home 下滑过 / FAB 还在下滑时打开 New Record，
            // 返回会朝旧位移（偏下）收拢，落点停在 FAB 下面。
            resetFabScroll()
        }
        if (!closing) setNavVisible(false)
        transforming = true
        val params = FrameLayout.LayoutParams(MATCH, MATCH)
        val morph = MorphContainer(this)
        val editor: View

        if (closing) {
            val current = pageView ?: if (host.childCount > 0) host.getChildAt(0) else null
            if (current == null) {
                lastRowSnapshot?.recycle()
                lastRowSnapshot = null
                transforming = false
                showPage(0, PageAnim.SLIDE_BACK)
                return
            }
            editor = current
            // 从 FAB 打开的：终点用当前真实 FAB 矩形（刚复位过滚动位移），不用打开时保存的
            // lastMorphRect —— 它可能包含当时 FAB 的下滑位移 / 旧 inset，是 stale 的。
            val liveFab = rectInHost(fab) ?: fabRect
            val home = buildPage(0)
            // HomeView 恢复过滚动位置后，如果列表仍处于「滚动过」的状态，返回结束时 FAB
            // 应保持收起（旧代码无条件 resetFabScroll 会把它放出来，停在列表上）。编辑行来源
            // 的 morph 终点是记录行，FAB 在这一路本来就不该淡入。
            val hideFabAtEnd = homeScrollY > dp(Size.topBarCollapsed)
            val rowSnapshot = if (!lastMorphFromFab) lastRowSnapshot else null
            val hasIncoming = rowSnapshot != null
            val targetHost = if (lastMorphFromFab) {
                RectF(liveFab)
            } else {
                lastMorphRect?.let { RectF(it) } ?: RectF(liveFab)
            }
            val target = RectF(targetHost).apply { offset(-padL, -padT) }
            val targetRadius = if (lastMorphRect != null) lastMorphRadius else dpf(Shape.L)
            host.removeAllViews()
            host.addView(home, pageParams(0))
            // 顶栏在 host 之外：buildPage(0) 会立刻把它切成 Home 的「Kioku Ledger」，
            // 盖住仍在收拢的编辑页标题（New record）。先藏起来，等裁剪矩形越过顶栏后再淡入。
            appBar.alpha = 0f
            editor.setBackgroundColor(c.surface)
            // 容器里装 incoming：目标行的快照贴在目标矩形上，在编辑页下面。收拢末段编辑页淡出后
            // 露出的是那行记录本身，而不是 MorphContainer 的空 c.surface 底（黑/白矩形）。
            if (rowSnapshot != null) {
                val incoming = ImageView(this).apply {
                    setImageBitmap(rowSnapshot)
                    scaleType = ImageView.ScaleType.FIT_XY
                    isClickable = false
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                morph.addView(
                    incoming,
                    FrameLayout.LayoutParams(
                        target.width().toInt().coerceAtLeast(1),
                        target.height().toInt().coerceAtLeast(1)
                    ).apply {
                        leftMargin = target.left.toInt()
                        topMargin = target.top.toInt()
                    }
                )
            }
            morph.addView(editor, params)
            morph.setMorph(fullRect, 0f, c.surface)
            host.addView(morph, params)
            fab.visibility = View.VISIBLE
            fab.alpha = 0f
            fabAlphaSpring.snap(0f)

            fun applyCloseFrame(sp: Float) {
                val r = RectF(
                    fullRect.left + (target.left - fullRect.left) * sp,
                    fullRect.top + (target.top - fullRect.top) * sp,
                    fullRect.right + (target.right - fullRect.right) * sp,
                    fullRect.bottom + (target.bottom - fullRect.bottom) * sp
                )
                val rad = (targetRadius * sp).coerceAtLeast(0f)
                morph.setMorph(r, rad, c.surface)
                // 有 incoming 行快照时：编辑页留到 0.78 再淡出，露出的就是目标行；容器底始终被
                // incoming 盖住，不会出现空板。没有 incoming（FAB / 关闭动画的兜底）时：整块
                // morph 在最后淡出，交回背后的 FAB，也不留空板。
                val editorFade = if (hasIncoming) {
                    ((sp - 0.78f) / 0.22f).coerceIn(0f, 1f)
                } else {
                    ((sp - 0.60f) / 0.40f).coerceIn(0f, 1f)
                }
                val fabIn = ((sp - 0.80f) / 0.20f).coerceIn(0f, 1f)
                val barIn = ((sp - 0.25f) / 0.35f).coerceIn(0f, 1f)
                editor.alpha = 1f - editorFade
                morph.alpha = if (hasIncoming) 1f else 1f - ((sp - 0.92f) / 0.08f).coerceIn(0f, 1f)
                fab.alpha = if (hideFabAtEnd) 0f else fabIn
                appBar.alpha = barIn
            }
            SpringValue(0f).animateTo(
                this, M3ESpring.expressiveDefaultSpatial, 1f,
                onUpdate = { sp -> applyCloseFrame(sp) },
                onEnd = {
                    morph.removeAllViews()
                    host.removeView(morph)
                    lastRowSnapshot?.recycle()
                    lastRowSnapshot = null
                    editor.alpha = 1f
                    morph.alpha = 1f
                    fab.alpha = 1f
                    appBar.alpha = 1f
                    setNavVisible(true)
                    page = destPage
                    fab.visibility = View.VISIBLE
                    updateNav()
                    transforming = false
                    lastMorphRect = null
                    lastMorphFromFab = false
                    pageView = home
                    // 收尾必须复位 FAB 的滚动位移：关闭编辑页这条分支**不走 showPage**，
                    // 进来前首页如果被滚动过（FAB 已下滑收起，translationY = 高度+24），
                    // 返回后 FAB 会停在底栏上、正好盖住第 4 个 tab（设置）。
                    // 但 Home 已恢复到滚动位置时，FAB 应保持「已收起」的隐藏态，而不是重新露出。
                    if (hideFabAtEnd) hideFabImmediately() else resetFabScroll()
                }
            )
        } else {
            setNavVisible(false)
            editor = buildPage(3)
            editor.setBackgroundColor(c.surface)
            val originRect = rectInHost(origin)
            val fromFab = originRect == null || origin === fab
            val startHost = originRect ?: fabRect
            lastMorphRect = RectF(startHost)
            lastMorphRadius = dpf(Shape.L)
            lastMorphFromFab = fromFab
            lastRowSnapshot?.recycle()
            lastRowSnapshot = if (fromFab) null else snapshotRow(origin)
            val start = RectF(startHost).apply { offset(-padL, -padT) }
            morph.addView(editor, params)
            morph.setMorph(RectF(start), lastMorphRadius, c.surface)
            host.addView(morph, params)
            editor.alpha = 0f
            fab.alpha = 1f
            fabAlphaSpring.snap(1f)

            val spState = SpringValue(0f)
            val efState = SpringValue(0f)
            var efAnim: ValueAnimator? = null
            fun applyOpenFrame(sp: Float, ef: Float) {
                val r = RectF(
                    start.left + (fullRect.left - start.left) * sp,
                    start.top + (fullRect.top - start.top) * sp,
                    start.right + (fullRect.right - start.right) * sp,
                    start.bottom + (fullRect.bottom - start.bottom) * sp
                )
                val rad = (lastMorphRadius * (1f - sp)).coerceAtLeast(0f)
                morph.setMorph(r, rad, c.surface)
                editor.alpha = ef
                fab.alpha = 1f - ef
            }
            spState.animateTo(
                this, M3ESpring.expressiveDefaultSpatial, 1f,
                onUpdate = { sp -> applyOpenFrame(sp, efState.value) },
                onEnd = {
                    efAnim?.cancel()
                    efAnim = null
                    editor.alpha = 1f
                    // 动画期间首页还垫在下面；收尾把 editor 从 morph 里摘出来，清宿主后直接挂最终页。
                    morph.removeAllViews()
                    host.removeAllViews()
                    host.addView(editor, params)
                    pageView = editor
                    page = destPage
                    fab.visibility = View.INVISIBLE
                    fabAlphaSpring.snap(fab.alpha)
                    updateNav()
                    transforming = false
                }
            )
            efAnim = efState.animateTo(
                this, M3ESpring.expressiveFastEffects, 1f,
                onUpdate = { ef -> applyOpenFrame(spState.value, ef) }
            )
        }
    }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Android 12 及以下走这里；13+ 的系统返回由 registerSystemBack() 的 OnBackInvokedCallback 驱动。
        if (!handleBack()) {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    /**
     * 系统返回 / 手势返回 / Esc 的唯一入口。返回 true 表示已消费。
     *
     * 优先级由纯逻辑 [BackPolicy] 决定：底部面板 → 过渡动画 → 编辑页（拆分回单腿 /
     * 收起内置键盘 / 关闭）→ 右栏二级页 → 宽屏首页选中 → 页面来路 → 退出。
     */
    internal fun handleBack(): Boolean {
        val editing = editorOpen || page == 3
        val splitFromSimple = editing && draftSplit && draftSplitFromSimple
        val action = BackPolicy.decide(
            sheetActive = BottomSheet.isShowing(),
            transforming = transforming,
            editorOpen = editorOpen,
            page = page,
            draftSplit = draftSplit,
            splitFromSimple = splitFromSimple,
            keypadShown = editing && !draftSplit && editor.isKeypadShown(),
            secondaryPaneOpen = secondaryPane != null,
            homeHasSelection = page == 0 && selectedEntryId != -1L
        )
        when (action) {
            BackAction.DISMISS_SHEET -> BottomSheet.dismiss()
            BackAction.WAIT_TRANSITION -> Unit
            BackAction.EDITOR_TO_SINGLE -> {
                if (editor.returnToSimpleDraft()) showPage(3, PageAnim.NONE)
            }
            BackAction.HIDE_KEYPAD -> editor.setKeypadShown(false)
            BackAction.CLOSE_EDITOR -> panes.closeEditor()
            BackAction.CLOSE_SECONDARY_PANE -> panes.closeSecondaryPane(rebuild = true)
            BackAction.CLEAR_HOME_SELECTION -> home.clearSelection()
            BackAction.NAVIGATE_BACK -> {
                val dest = BackPolicy.backDestination(page, pageOrigin, SECONDARY_PAGES.toSet())
                showPage(dest, PageAnim.SLIDE_BACK)
            }
            BackAction.FINISH -> return false
        }
        return true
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
            if (!handleBack()) finishAfterTransition()
            return true
        }
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        val typing = currentFocus is EditText
        if (editorOpen && !typing) {
            val ch = keyChar(event)
            if (ch != null) {
                editor.onKeypad(ch)
                editor.setKeypadShown(true)
                return true
            }
            when (event.keyCode) {
                KeyEvent.KEYCODE_DEL -> {
                    editor.onKeypad(Keypad.BACKSPACE)
                    return true
                }
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    editor.onKeypad(Keypad.EQUALS)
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
                        panes.openEditor(rec, null)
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
    internal fun keyChar(e: KeyEvent): String? {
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
    internal fun moveSelection(delta: Int) {
        if (rowOrder.isEmpty()) return
        val cur = rowOrder.indexOf(selectedEntryId)
        val next = if (cur < 0) 0 else (cur + delta).coerceIn(0, rowOrder.size - 1)
        if (next == cur) return
        val rec = rowRecords[rowOrder[next]] ?: return
        selectedEntryId = rec.id
        selectedRecord = rec
        home.refreshRowPaint()
        home.showDetailPane(rec)
        rowViews[rec.id]?.let { v ->
            v.requestRectangleOnScreen(android.graphics.Rect(0, 0, v.width, v.height), true)
        }
    }

    /** 鼠标右键菜单：编辑 / 删除。 */
    internal fun showRowMenu(r: Record) {
        MdDialog(this, c)
            .title(recordTitle(r))
            .items(listOf(L.t("edit"), L.t("delete")), -1) { i ->
                if (i == 0) panes.openEditor(r, null) else dialogs.confirmDelete(r)
            }
            .negative(L.t("close"))
            .show()
    }

    // ---------------------------------------------------------------- common bits

    internal fun pageScroll(): Pair<ScrollView, LinearLayout> {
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
                        panes.editorWidthPx(), WRAP, Gravity.CENTER_HORIZONTAL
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

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQ_CSV -> dialogs.writeExport(uri)
            REQ_IMPORT -> ImportPage.onFilePicked(this, uri)
        }
    }
}
