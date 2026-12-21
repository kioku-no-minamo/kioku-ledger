package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.content.Context

/**
 * 宽屏断点与尺寸（M3 window size class 的一个子集）。
 *
 * 只认两件事：
 *  - **宽度 ≥ 600dp** 用左侧 NavigationRail 取代底栏（medium / expanded）；
 *  - **高度 < 480dp** 是「矮窗口」（手机横屏），顶栏收成 64dp、副标题不显示。
 *
 * 断点只在这里写一次，页面只问「内容列多宽 / 让多少顶部留白」，不自己判断 dp。
 * 手机竖屏（宽度 < 600dp、高度 ≥ 480dp）下所有 helper 都退回原来的值，
 * 所以手机布局可以做到像素级不变。
 */
object Adaptive {

    /** M3：medium 窗口的起点（也是 NavigationRail 的下限）。 */
    const val railMinWidthDp = 600

    /** M3：expanded 窗口的起点。到这里开始排两列。 */
    const val expandedMinWidthDp = 840

    /** 超宽窗口：再往上排三列（设置页这种行很短的列表），避免一行拉出 1600dp。 */
    const val wideMinWidthDp = 1200

    /** M3：height 的 compact 上限。手机横屏大约 400dp，落在这里。 */
    const val shortMaxHeightDp = 480

    /** 账户与科目页：内容可用宽度（扣掉页边距前）到这个值以上，科目 / 账户排两列。 */
    const val accountsTwoColMinDp = 520f

    fun useRail(widthDp: Int): Boolean = widthDp >= railMinWidthDp

    fun isExpanded(widthDp: Int): Boolean = widthDp >= expandedMinWidthDp

    fun isWide(widthDp: Int): Boolean = widthDp >= wideMinWidthDp

    fun isShort(heightDp: Int): Boolean = heightDp < shortMaxHeightDp

    /**
     * 右侧面板占掉的宽度（dp）。平板把二级页开在右栏时，底下的那页要按「减去面板」后的
     * 宽度重排（设置页 3 列 → 2 列 / 2 列 → 1 列），否则会被面板盖住或挤成一团。
     *
     * 全局状态：只有 MainActivity 在重建底页之前设置、重建之后立刻复位；
     * 面板自己的内容显式用「单列」布局，不读这个值。页面重建一律用 try/finally 复位。
     */
    var reserveWidthDp: Int = 0

    fun effectiveWidthDp(widthDp: Int): Int = (widthDp - reserveWidthDp).coerceAtLeast(0)
}

/** 侧边导航轨的宽度（px）；手机竖屏为 0。 */
fun Context.railWidthPx(): Int =
    if (Adaptive.useRail(resources.configuration.screenWidthDp)) dp(Size.railWidth) else 0

/** 是否到了「可以排两列」的宽度（M3 expanded，≥840dp）。 */
fun Context.isExpandedWindow(): Boolean =
    Adaptive.isExpanded(Adaptive.effectiveWidthDp(resources.configuration.screenWidthDp))

/** 超宽窗口（≥1200dp）：设置这类短行列表排三列。 */
fun Context.isWideWindow(): Boolean =
    Adaptive.isWide(Adaptive.effectiveWidthDp(resources.configuration.screenWidthDp))

/**
 * 内容列宽度（px）。
 *
 * **普通页铺满可用宽度**（窗口宽 − 导航轨），大屏上不留两侧空档；
 * 表单页（记账）仍然收在 [Size.formMax]，输入框不跟着拉宽。
 * 页面根的宽度由 `MainActivity.pageParams()` 统一加，二级页不要自己再包一层。
 */
fun Context.contentWidthPx(form: Boolean = false): Int {
    val avail = resources.displayMetrics.widthPixels - railWidthPx() - dp(Adaptive.reserveWidthDp.toFloat())
    return if (form) minOf(avail.coerceAtLeast(0), dp(Size.formMax)) else avail.coerceAtLeast(0)
}

/** 内容列两侧的留白（px，单侧）。铺满时是 0；只有表单列居中时才有。 */
fun Context.contentGutterPx(): Int {
    // 右侧面板开着时底页贴左，没有居中留白（AppBar 标题也因此贴左对齐页边距）
    if (Adaptive.reserveWidthDp > 0) return 0
    val avail = resources.displayMetrics.widthPixels - railWidthPx()
    return ((avail - contentWidthPx()) / 2).coerceAtLeast(0)
}

/** 页面顶部留白：矮窗口用收起态栏高；其余仍是原来的 112dp。 */
fun Context.pageTopInsetPx(): Int =
    if (Adaptive.isShort(resources.configuration.screenHeightDp)) {
        dp(Size.topBarCollapsed + Space.s)
    } else {
        dp(Size.pageTopInset)
    }

/** 页面底部留白：有导航轨时没有底栏，只躲 FAB；否则保持 140dp。 */
fun Context.pageBottomInsetPx(): Int =
    if (Adaptive.useRail(resources.configuration.screenWidthDp)) {
        dp(Size.pageBottomInsetRail)
    } else {
        dp(Size.pageBottomInset)
    }
