package com.kiokunominamo.ledger

/**
 * Stats 页四张新图（Sankey / Chord / Heatmap / Radial Bar）的纯数据层。
 *
 * 数据全部来自当前统计区间 / 维度筛选下的**支出凭证**（调用方用 `recordsIn(...).filter { !it.income }`
 * 拿到 Record，再映射回 Entry 传入），不另造口径：
 *
 * - [expenseFlows]：只收「纯支出凭证」——借方全是叶子费用科目、贷方全是叶子资产/负债/权益账户。
 *   多腿拆分类（贷 现金 → 借 餐饮 + 借 交通）按双腿逐一分配；FX 换汇带损失这种同时借资产账户的凭证
 *   不进入账户→分类图（它仍进入 heatmap / radial 的费用行）；工资、转账、货基申购无费用腿也不进入。
 *   一张凭证有多个来源 / 多个目标时按凭证腿顺序贪心配对，保证每个来源和每个目标的总数精确守恒。
 * - [expenseSlices]：按叶子费用科目汇总（含 FX 损失这类非纯支出凭证里的费用腿）。
 * - [expenseHeat]：叶子费用科目 × 星期（0 = 周一 … 6 = 周日）。
 * - [expenseByWeekday]：周一..周日的支出合计。
 */

data class ChartFlow(
    val sourceId: Long,
    val targetId: Long,
    val amountMinor: Long
)

data class ChartSlice(
    val accountId: Long,
    val amountMinor: Long
)

/** 费用科目 × 星期；[weekday] 0 = 周一 … 6 = 周日。 */
data class ChartHeatCell(
    val accountId: Long,
    val weekday: Int,
    val amountMinor: Long
)

object StatsCharts {

    /**
     * 纯支出凭证的「付款账户 → 支出分类」流。
     * 返回按 (sourceId, targetId) 聚合后的列表；金额为本位币分。
     */
    fun expenseFlows(
        entries: List<Entry>,
        accounts: Map<Long, Account>
    ): List<ChartFlow> {
        val out = LinkedHashMap<Pair<Long, Long>, Long>()
        for (e in entries) {
            if (e.refundOf != null || e.feeOf != null || e.postings.isEmpty()) continue
            val src = ArrayList<Pair<Long, Long>>() // 账户 id → 金额（正）
            val dst = ArrayList<Pair<Long, Long>>()
            var bad = false
            for (p in e.postings) {
                val a = accounts[p.accountId]
                if (a == null || a.isGroup || p.amountMinor == 0L) {
                    bad = true
                    break
                }
                val signed = p.amountMinor * a.type.balanceSign
                if (signed > 0L) {
                    // 借方：纯支出凭证里只能是费用科目。
                    if (a.type != AccType.EXPENSE) {
                        bad = true
                        break
                    }
                    dst.add(a.id to signed)
                } else {
                    // 贷方：付款来源，只能是资产 / 负债 / 权益（收入/费用之间的互转不算付款账户）。
                    if (a.type == AccType.ASSET || a.type == AccType.LIABILITY || a.type == AccType.EQUITY) {
                        src.add(a.id to -signed)
                    } else {
                        bad = true
                        break
                    }
                }
            }
            if (bad || src.isEmpty() || dst.isEmpty()) continue
            if (src.sumOf { it.second } != dst.sumOf { it.second }) continue

            val sRem = LongArray(src.size) { src[it].second }
            val dRem = LongArray(dst.size) { dst[it].second }
            var si = 0
            var di = 0
            while (si < src.size && di < dst.size) {
                val v = minOf(sRem[si], dRem[di])
                if (v > 0L) {
                    val key = src[si].first to dst[di].first
                    out[key] = (out[key] ?: 0L) + v
                }
                sRem[si] -= v
                dRem[di] -= v
                if (sRem[si] == 0L) si++
                if (dRem[di] == 0L) di++
            }
        }
        return out.map { ChartFlow(it.key.first, it.key.second, it.value) }
    }

    /** 按叶子费用科目汇总（只计正数发生额，避免把冲销腿当负支出画进色块）。 */
    fun expenseSlices(
        entries: List<Entry>,
        accounts: Map<Long, Account>
    ): List<ChartSlice> {
        val out = HashMap<Long, Long>()
        for (e in entries) {
            for (p in e.postings) {
                val a = accounts[p.accountId] ?: continue
                if (!a.leaf || a.type != AccType.EXPENSE || p.amountMinor <= 0L) continue
                out[a.id] = (out[a.id] ?: 0L) + p.amountMinor
            }
        }
        return out.map { ChartSlice(it.key, it.value) }.sortedByDescending { it.amountMinor }
    }

    /** 叶子费用科目 × 星期（0=周一..6=周日）。 */
    fun expenseHeat(
        entries: List<Entry>,
        accounts: Map<Long, Account>
    ): List<ChartHeatCell> {
        val out = LinkedHashMap<Pair<Long, Int>, Long>()
        for (e in entries) {
            val dow = e.day().dayOfWeek.value - 1 // Monday = 0
            for (p in e.postings) {
                val a = accounts[p.accountId] ?: continue
                if (!a.leaf || a.type != AccType.EXPENSE || p.amountMinor <= 0L) continue
                val key = a.id to dow
                out[key] = (out[key] ?: 0L) + p.amountMinor
            }
        }
        return out.map { ChartHeatCell(it.key.first, it.key.second, it.value) }
    }

    /** 周一..周日的支出合计（长度 7；金额为本位币分）。 */
    fun expenseByWeekday(
        entries: List<Entry>,
        accounts: Map<Long, Account>
    ): LongArray {
        val out = LongArray(7)
        for (e in entries) {
            val dow = e.day().dayOfWeek.value - 1
            for (p in e.postings) {
                val a = accounts[p.accountId] ?: continue
                if (!a.leaf || a.type != AccType.EXPENSE || p.amountMinor <= 0L) continue
                out[dow] += p.amountMinor
            }
        }
        return out
    }
}
