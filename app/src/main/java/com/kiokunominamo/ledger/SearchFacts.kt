package com.kiokunominamo.ledger

/**
 * 搜索页的结构化条件所需事实（v3.89，纯逻辑可单测）。
 *
 * 和首页 `Record` 的区别：这里同时覆盖 PnL 凭证、转账、期初余额——
 * 「所有数据都可搜」不能只搜得出的 Record 投影。
 */
object SearchFacts {

    const val KIND_EXPENSE = "expense"
    const val KIND_INCOME = "income"
    const val KIND_TRANSFER = "transfer"
    const val KIND_OPENING = "opening"

    private fun pnlLegs(e: Entry, acc: Map<Long, Account>): List<Posting> =
        e.postings.filter { p ->
            acc[p.accountId]?.let { it.leaf && it.isExpenseSide } == true
        }

    /** 支出 / 收入 / 转账 / 期初（与 `Record` 的收支判定一致：有支出腿优先算支出）。 */
    fun entryKind(e: Entry, acc: Map<Long, Account>): String {
        val pnl = pnlLegs(e, acc)
        if (pnl.any { acc[it.accountId]?.type == AccType.EXPENSE }) return KIND_EXPENSE
        if (pnl.any { acc[it.accountId]?.type == AccType.INCOME }) return KIND_INCOME
        if (e.postings.any { p ->
                val a = acc[p.accountId]
                a != null && a.leaf && a.type == AccType.EQUITY
            }
        ) return KIND_OPENING
        return KIND_TRANSFER
    }

    /**
     * 搜索金额（本位币分）：
     * - 有损益腿：和 `Record.amount` 一致，取支出腿（没有支出则取全部损益腿）的绝对额之和；
     * - 转账 / 期初：取正常方向借方正腿的绝对额（与凭证流水 `amountOf` 一致；无借方腿时取最大绝对额）。
     */
    fun amountMinor(e: Entry, acc: Map<Long, Account>): Long {
        val pnl = pnlLegs(e, acc)
        if (pnl.isNotEmpty()) {
            val exp = pnl.filter { acc[it.accountId]?.type == AccType.EXPENSE }
            val legs = if (exp.isNotEmpty()) exp else pnl
            return legs.sumOf { kotlin.math.abs(it.amountMinor) }
        }
        fun signed(p: Posting): Long =
            (acc[p.accountId]?.type?.balanceSign ?: 1L) * p.amountMinor
        return e.postings.firstOrNull { signed(it) > 0 }
            ?.let { kotlin.math.abs(it.amountMinor) }
            ?: e.postings.maxOfOrNull { kotlin.math.abs(it.amountMinor) }
            ?: 0L
    }

    /**
     * 科目条件匹配集：损益腿的 accountId，以及它的 top-level 父科目 id。
     * 这样选父级「餐饮」也会命中子分类「Dining」的支出；选子分类只命中它自己。
     */
    fun categoryIds(e: Entry, acc: Map<Long, Account>): Set<Long> {
        val out = HashSet<Long>()
        for (p in e.postings) {
            val a = acc[p.accountId] ?: continue
            if (!a.leaf || !a.isExpenseSide) continue
            out.add(a.id)
            val parent = a.parentId?.let { acc[it] }
            if (parent != null && parent.leaf && parent.isExpenseSide && parent.type == a.type) {
                out.add(parent.id)
            }
        }
        return out
    }
}
