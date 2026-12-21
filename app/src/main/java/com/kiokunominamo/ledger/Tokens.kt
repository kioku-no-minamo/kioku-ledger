package com.kiokunominamo.ledger

/**
 * 设计 token：间距、组件尺寸。
 *
 * 为什么要有这个文件：之前全项目散着 500 多处 `dp(13f)`、`dp(7f)` 这种数字，看着「差不多」，
 * 但没有一个是可推导的——改主题、改密度、改字号时没有任何东西跟着变，于是整体像 M3 却不像
 * 一个系统。这里把「4dp 网格」和「M3 组件规范尺寸」显式命名出来，组件只允许引用这些名字。
 *
 * 间距：4dp 网格。语义名（page/listGap/cardPadding）与刻度名（xs/s/m/l）同时提供，
 * 前者用在页面骨架，后者用在组件内部，避免出现 13、17 这种不在网格上的值。
 */
object Space {
    const val none = 0f
    const val xxs = 2f
    const val xs = 4f
    const val s = 8f
    const val m = 12f
    const val l = 16f
    const val xl = 24f
    const val xxl = 32f

    /** 页面左右留白（M3 常规为 16dp）。 */
    const val page = 16f

    /** 列表项之间的间距。 */
    const val listGap = 8f

    /** 卡片内边距。 */
    const val card = 16f

    /** 卡片之间的间距。 */
    const val cardGap = 12f

    /** 分段/区块标题与内容之间。 */
    const val sectionGap = 24f
}

/**
 * 组件尺寸：全部取 M3 规范值。
 *
 * 命名带上了组件名，这样看到 `Size.navIndicatorW` 就知道它属于哪个组件，
 * 而不是一个孤立的 64。
 */
object Size {
    // ---- 触摸目标 ----
    /** M3 最小触摸目标。 */
    const val touchMin = 48f

    // ---- 日历 ----
    /** 细分隔线（日历表头下沿）。 */
    const val hairline = 1f
    /** 日号槽：今天要在这里放一个正圆，所以给固定 24dp，所有行共用同一基线。 */
const val calendarDay = 24f
    /** 金额槽：没有金额时也占位（否则有金额的格子会把日号顶上去）。 */
const val calendarAmount = 16f
    /** 日历一行的高度：日号槽 + 金额槽，正好摆满。 */
/** 48dp 触摸目标：日号 / 金额两个槽仍共 40dp，在 48dp 格内居中。 */
const val calendarRow = 48f

    // ---- 图标 ----
    const val icon = 24f
    const val iconSmall = 18f
    const val iconLarge = 32f

    // ---- 按钮 ----
    /** Filled / Tonal / Outlined / Text 按钮高度。 */
    const val button = 40f
    /** M3E 按钮前置图标：20dp（基线 M3 是 18dp）。 */
    const val buttonIcon = 20f
    /** M3E connected button group 的内侧圆角（small / 40dp）。 */
    const val buttonGroupInner = 8f
    /** 图标按钮（含 40dp 容器）。 */
    const val iconButton = 40f
    /** 外观设置的开关：48+4dp 宽轨道 / 32dp 高 / 24dp 滑块。 */
    const val switchWidth = 52f
    const val switchHeight = 32f
    const val switchKnob = 24f

    // ---- Chip ----
    const val chip = 32f
    /** 状态气泡（列表里的「退款 / 折扣」标注）：比 chip 矮一档，不抢日号与金额。 */
    const val pill = 24f
    /** 选中态的前置勾选图标。 */
    const val chipIcon = 18f

    // ---- FAB ----
    const val fab = 56f
    const val fabIcon = 24f
    /** FAB 与底栏之间的距离（M3E 64dp 柔性底栏 + 6dp 呼吸）。 */
    const val fabBottomMargin = 70f

    // ---- 日期选择器 ----
    const val dateCell = 42f
    const val dateWeekHeader = 26f
    const val dateArrowW = 36f
    const val dateArrowH = 34f

    // ---- 顶栏 ----
    /** 收起态 TopAppBar 高度。 */
    const val topBarCollapsed = 64f
    /** 大标题 TopAppBar 展开高度（含副标题）；收起 64dp，滚动 40dp 内完成收起。 */
    const val topBarExpanded = 120f

    // ---- 底栏 ----
    /** M3E flexible navigation bar：64dp 高（替代基线 80dp）。 */
    const val navBar = 64f
    /** 选中指示器：56 × 32 胶囊（M3E flexible bar）。 */
    const val navIndicatorW = 56f
    const val navIndicatorH = 32f
    /** 底栏顶部/底部内边距：8 + 32 + 4 + 16 + 4 = 64。 */
    const val navTop = 8f
    const val navBottom = 4f
    /** 指示器与文字之间。 */
    const val navLabelGap = 4f

    // ---- 文本输入 ----
    /** M3 outlined/filled text field 高度。 */
    const val textField = 56f

    // ---- Bottom sheet ----
    /** 拖拽条：32 × 4。 */
    const val sheetHandleW = 32f
    const val sheetHandleH = 4f

    // ---- 对话框 ----
    const val dialogCorner = 28f
    const val dialogPadding = 24f
    const val dialogActionsPadding = 8f

    // ---- 列表行 ----
    /** 单行（标题 + 值）列表项。 */
    const val listRowMin = 56f
    /** 双行列表项（标题 + 副标题）。 */
    const val listRowTwoLine = 72f
    const val listRowVertical = 12f
    /** 列表项前置头像/图标容器。 */
    const val avatar = 40f
    /** 键盘/面板里的按键高度（低于 48dp 触摸下限，但按键之间留白补足了距离）。 */
    const val keyHeight = 44f

    // ---- 金额 ----
    /** 首页主金额的字号不跟 TypeRole，按可用宽度自适应，这里只给基准。 */
    const val amountBase = 40f

    /** 页面内容顶部留白：让出收起态 TopAppBar（64dp）+ 呼吸空间。 */
    const val pageTopInset = 112f

    /** 页面内容底部留白：要躲开 64dp 底栏 + 56dp FAB。 */
/** FAB 顶边 = fabBottomMargin(70) + fab(56) = 126；留 10dp 余量，列表滚到底时最后一行不会被 FAB 压住。 */
const val pageBottomInset = 136f

    // ---- 宽屏（平板 / 横屏）----
    /** M3 NavigationRail 容器宽度。 */
    const val railWidth = 80f
    /**
     * 导航轨单项高度：32 指示器 + 4 间隙 + 12sp 标签 + 上下 8dp 呼吸。
     * 72 会切掉标签的下半截（CJK 的 TextView 还带 font padding），所以留到 80。
     */
    const val railItem = 80f
    /** 导航轨选中指示器 56 × 32（底栏是 64 × 32）。 */
    const val railIndicatorW = 56f
    /** 表单类内容列最大宽度：再宽输入框会拉得没法看。普通页铺满，不设上限。 */
    const val formMax = 640f
    /** 底部面板内容最大宽度（M3 大屏建议 640）。 */
    const val sheetMax = 640f
    /** 有导航轨时没有底栏，页面底部只需躲开 FAB（56 + 24 + 16）。 */
    const val pageBottomInsetRail = 96f
    /** 有导航轨时 FAB 距底部。 */
    const val fabBottomMarginRail = 24f

    // ---- 图表 ----
    /** 统计页环形图高度。 */
    const val donutChart = 210f
    /** 统计页趋势图高度。 */
    const val trendChart = 150f
    /** 统计页「更多视角」四张图的高度。 */
    const val sankeyChart = 244f
    const val chordChart = 248f
    const val heatChart = 214f
    const val radialChart = 272f
    /** 统计页左栏（图表）最大宽度。 */
    const val statsChartsMax = 480f
    /** 图例圆点。 */
    const val legendDot = 9f

    // ---- M3E 报表 / 关于 ----
    /** 报表 hero 右上角的强调圆盘（内含 24dp 图标）。 */
    const val heroOrb = 56f
    /** 报表底部两张工具卡的图标圆盘。 */
    const val actionIconOrb = 40f
    /** 报表底部工具卡的最小高度：两列并排时等高、可点。 */
    const val actionTileMin = 128f
    /** 设置 → 关于的品牌图标块。 */
    const val brandMark = 56f
    /** 报表区块标题前的竖向强调条。 */
    const val sectionMarkW = 4f
    const val sectionMarkH = 20f

    // ---- 右侧面板 ----
    /** 面板最小 / 最大宽度。 */
    const val paneMin = 380f
    const val paneMax = 560f
    /** 面板内页面的底部留白。 */
    const val paneBottomInset = 96f

    // ---- 对话框 ----
    /** 普通对话框最大宽度 / 距屏幕边的最小边距 / 内容最小宽度。 */
    const val dialogMax = 400f
    const val dialogEdge = 48f
    const val dialogContentMin = 160f

    // ---- 其它 ----
    /** 复选框方框。 */
    const val checkbox = 20f
    /** 日期选择器箭头按钮的内边距。 */
    const val dateNavPad = 7f
    /** 周期规则表单里输入框的高度。 */
    const val fieldCompact = 52f
}

/**
 * 层级：M3 不用阴影堆层级（除 FAB/对话框），主要靠 surface 容器的色调。
 * 这里把「这一层用什么容器」写成语义名，避免每处自己挑 surfaceContainerX。
 */
object Elev {
    /** 页面底色。 */
    const val page = 0
    /** 卡片 / 列表容器（low）。 */
    const val card = 1
    /** 浮起的分组（high）。 */
    const val raised = 2
    /** 对话框 / 菜单（highest）。 */
    const val overlay = 3
}
