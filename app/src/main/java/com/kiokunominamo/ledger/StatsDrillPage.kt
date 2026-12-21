package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.view.View

/**
 * Stats 点击下钻的凭证列表页（3.91，页面 id 11）。
 *
 * 从 Stats 的图形元素点进来（Chrome ribbon / 分类 / 星期 / 趋势柱 → 对应凭证）。
 * 复用 VouchersPage 的日期分组列表：
 * - 列表由 [StatsDrill.entryIds] 限定（在 Stats 点击时按当前区间 + 筛选 + 仅支出算好，
 *   与图表同一口径）；
 * - 行点按用 `openEditorEntry(returnPage = 11)` 打开凭证；编辑关闭 / 保存 / 删除后回本页；
 * - 返回键 → pageOrigin（Stats）；再返回 → 原来的 tab。
 */
internal class StatsDrillPage(
    private val act: MainActivity,
    private val c: Colors,
    private val store: Store
) {
    fun build(): View {
        val drill = act.statsDrill
        if (drill == null) {
            val (sv, col) = act.pageScroll()
            col.addView(
                act.txt(L.t("stats_drill_title"), TypeRole.TitleLarge.size, c.onSurface, heavy = true)
            )
            col.addView(
                act.txt(L.t("no_match"), TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                    setPadding(0, act.dp(Space.m), 0, 0)
                }
            )
            return sv
        }
        val wanted = drill.entryIds.toHashSet()
        val list = store.entriesMatching(emptyList()).filter { it.id in wanted && it.feeOf == null }
        return VouchersPage(
            act = act,
            c = c,
            store = store,
            filters = emptyList(),
            entries = list,
            header = drill.title,
            bannerText = drill.detail,
            onOpen = { e, row ->
                act.panes.openEditorEntry(e.id, row, StatsDrillPage.PAGE_ID)
            },
            onReload = { act.showPage(StatsDrillPage.PAGE_ID) }
        ).build()
    }

    companion object {
        const val PAGE_ID = 11
    }
}
