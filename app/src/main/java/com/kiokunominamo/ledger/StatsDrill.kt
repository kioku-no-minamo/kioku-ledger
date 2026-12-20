package com.kiokunominamo.ledger

import java.time.LocalDate

/**
 * Stats 点击下钻的载荷（3.91）：图表上某一项 → 对应凭证列表。
 *
 * [entryIds] 在点击时按**当前图表同一批支出凭证 + 当前时间范围 + 当前维度筛选**算好；
 * 凭证列表页只按 id 取出这些 Entry，因此列表与图表的统计口径一致，不会把其它月份 /
 * 收入 / 转账混进来。 [title] / [detail] 是下钻页的标题与条件说明（已本地化）。
 */
data class StatsDrill(
    val title: String,
    val detail: String,
    val entryIds: List<Long>
)

/**
 * Stats 下钻匹配（纯逻辑，JVM 可测）。
 *
 * 入参 [entries] 必须已经是当前 Stats 区间 / 维度筛选 / 仅支出 后的 Entry 集合；
 * 这里只负责在点击的图形元素维度上再切一刀：
 * - 分类占比（Donut / 分类明细）= 费用腿的 legacyKey（custom / 子分类按 Store.project 的
 *   `legacyKey ?: "other"` 归并，与 byCat 完全一致）；
 * - Sankey / Chord 丝带 = StatsCharts.expenseFlows 的 (付款账户 → 分类科目) 精确配对；
 * - Heatmap / Radial = 费用腿科目 / 星期；
 * - Trend 柱 = 该柱自己的日期区间。
 */
object StatsDrillMatch {

    /** 全部（当前区间 + 筛选下的支出凭证）。 */
    fun all(entries: List<Entry>): List<Long> = entries.map { it.id }

    /** 某个 legacyKey 分类（含拆分类的某条费用腿）命中的凭证。 */
    fun byCategoryKey(entries: List<Entry>, accounts: Map<Long, Account>, key: String): List<Long> =
        entries.filter { e ->
            e.postings.any { p ->
                val a = accounts[p.accountId]
                a != null && a.leaf && a.isExpenseSide && (a.legacyKey ?: "other") == key
            }
        }.map { it.id }

    /** 费用腿科目属于 [accountIds] 的凭证（Heatmap 行 / 单格；Other 行传聚合的多科目）。 */
    fun byExpenseAccounts(
        entries: List<Entry>,
        accounts: Map<Long, Account>,
        accountIds: Set<Long>
    ): List<Long> = entries.filter { e ->
        e.postings.any { p ->
            val a = accounts[p.accountId]
            a != null && a.leaf && a.type == AccType.EXPENSE && p.amountMinor > 0L &&
                a.id in accountIds
        }
    }.map { it.id }

    /** 星期 0 = 周一 … 6 = 周日（与 StatsCharts.expenseHeat / expenseByWeekday 一致）。 */
    fun byWeekday(entries: List<Entry>, weekday: Int): List<Long> =
        entries.filter { it.day().dayOfWeek.value - 1 == weekday }.map { it.id }

    /**
     * 命中 (sourceIds → targetIds) 流的凭证：对每条凭证单独跑
     * `StatsCharts.expenseFlows`，沿用与整张图相同的贪心配对；因此拆分类 /
     * 多来源凭证只出现在它实际配到的丝带下，和 Chord / Sankey 的金额口径一致。
     * 传入空集合表示该侧不限（节点下钻：只看来源账户或只看分类）。
     */
    fun byFlow(
        entries: List<Entry>,
        accounts: Map<Long, Account>,
        sourceIds: Set<Long>,
        targetIds: Set<Long>
    ): List<Long> = entries.filter { e ->
        StatsCharts.expenseFlows(listOf(e), accounts).any { f ->
            (sourceIds.isEmpty() || f.sourceId in sourceIds) &&
                (targetIds.isEmpty() || f.targetId in targetIds)
        }
    }.map { it.id }

    /** Trend 柱：该桶自己的 [from]..[to]（含端点）。 */
    fun inDateRange(entries: List<Entry>, from: LocalDate, to: LocalDate): List<Long> =
        entries.filter { e ->
            val d = e.day()
            !d.isBefore(from) && !d.isAfter(to)
        }.map { it.id }

    /** 按当前筛选快照去重 id；用于拼条件组合时避免重复。 */
    fun distinct(ids: List<Long>): List<Long> = ids.distinct()
}
