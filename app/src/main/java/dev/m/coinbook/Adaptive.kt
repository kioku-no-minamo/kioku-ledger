package dev.m.coinbook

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

    /** M3：expanded 窗口的起点。设置了内容列上限的页面到这里开始可以排两列。 */
    const val expandedMinWidthDp = 840

    /** M3：height 的 compact 上限。手机横屏大约 400dp，落在这里。 */
    const val shortMaxHeightDp = 480

    fun useRail(widthDp: Int): Boolean = widthDp >= railMinWidthDp

    fun isExpanded(widthDp: Int): Boolean = widthDp >= expandedMinWidthDp

    fun isShort(heightDp: Int): Boolean = heightDp < shortMaxHeightDp
}

/** 侧边导航轨的宽度（px）；手机竖屏为 0。 */
fun Context.railWidthPx(): Int =
    if (Adaptive.useRail(resources.configuration.screenWidthDp)) dp(Size.railWidth) else 0

/** 是否到了「可以排两列」的宽度（M3 expanded，≥840dp）。 */
fun Context.isExpandedWindow(): Boolean =
    Adaptive.isExpanded(resources.configuration.screenWidthDp)

/**
 * 内容列的最大宽度（px）：普通页 [Size.contentMax]，表单页 [Size.formMax]。
 * 不会超过「窗口宽 − 导航轨」。
 */
fun Context.contentWidthPx(form: Boolean = false): Int {
    val avail = resources.displayMetrics.widthPixels - railWidthPx()
    return minOf(avail, dp(if (form) Size.formMax else Size.contentMax))
}

/** 内容列两侧剩下多少留白（px，单侧）。导航轨在左，但居中是在剩余区域里做的。 */
fun Context.contentGutterPx(): Int {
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
