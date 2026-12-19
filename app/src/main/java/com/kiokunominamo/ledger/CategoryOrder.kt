package com.kiokunominamo.ledger

/**
 * 科目（支出 / 收入分类）的自定义顺序与隐藏规则。**纯逻辑，不依赖 Android**。
 *
 * 数据仍只用 schema 14 已有的两列：
 * - `sortOrder`：同一 type 内从 0 连续递增；隐藏的排在所有可见之后；
 * - `archived`：对科目 = 「隐藏」（只影响选择器；历史、预算、报表、CSV / 同步全部保留）。
 *
 * 账户（资产 / 负债）继续沿用原来的归档语义，不走这里。
 */
object CategoryOrder {

    data class Layout(val active: List<Long>, val hidden: List<Long>)

    private fun order(a: Account, b: Account): Int =
        when {
            a.sortOrder != b.sortOrder -> a.sortOrder.compareTo(b.sortOrder)
            else -> a.id.compareTo(b.id)
        }

    /** 可见（未隐藏）叶子科目，按用户顺序。 */
    fun active(accounts: List<Account>, type: AccType): List<Account> =
        accounts.filter { it.leaf && !it.archived && it.type == type }.sortedWith { a, b -> order(a, b) }

    /** 已隐藏的叶子科目，按隐藏前的相对顺序。 */
    fun hidden(accounts: List<Account>, type: AccType): List<Account> =
        accounts.filter { it.leaf && it.archived && it.type == type }.sortedWith { a, b -> order(a, b) }

    /**
     * 管理页的显示顺序：每个 type 内先固定显示分组行（「支出」/「收入」），
     * 再显示可见叶子，最后显示已隐藏叶子。分组行不参与自定义排序。
     */
    fun display(accounts: List<Account>): List<Account> {
        val out = ArrayList<Account>()
        for (type in listOf(AccType.EXPENSE, AccType.INCOME)) {
            out.addAll(accounts.filter { it.isGroup && it.type == type }.sortedWith { a, b -> order(a, b) })
            out.addAll(active(accounts, type))
            out.addAll(hidden(accounts, type))
        }
        return out
    }

    /** 当前可见科目 + 正在编辑的那条隐藏科目（编辑旧凭证时不能把它悄悄换掉）。 */
    fun pickerChoices(accounts: List<Account>, type: AccType, selectedId: Long): List<Account> {
        val visible = active(accounts, type)
        if (selectedId > 0L && visible.none { it.id == selectedId }) {
            val selected = accounts.firstOrNull {
                it.id == selectedId && it.leaf && it.type == type
            }
            if (selected != null) return visible + selected
        }
        return visible
    }

    /** 新记账 / 切换类型时的默认科目：第一个可见科目，而不是已隐藏的。 */
    fun defaultCategory(accounts: List<Account>, type: AccType): Long =
        active(accounts, type).firstOrNull()?.id ?: 0L

    /**
     * 把可见科目 [id] 在列表里上移 / 下移 [delta] 位；越界或不可移动返回 null。
     * 隐藏科目不在可移动列表里（显示顺序永远在可见科目之后）。
     */
    fun move(accounts: List<Account>, type: AccType, id: Long, delta: Int): Layout? {
        val active = active(accounts, type).map { it.id }.toMutableList()
        val hidden = hidden(accounts, type).map { it.id }
        val i = active.indexOf(id)
        if (i < 0 || delta == 0) return null
        val j = i + delta
        if (j !in active.indices) return null
        val tmp = active[i]
        active[i] = active[j]
        active[j] = tmp
        return Layout(active, hidden)
    }

    /**
     * 隐藏一个可见科目；它会被排到隐藏列表末尾。
     * **至少保留一个可见科目**：若它是该 type 最后一个可见项，返回 null。
     */
    fun hide(accounts: List<Account>, type: AccType, id: Long): Layout? {
        val active = active(accounts, type).map { it.id }.toMutableList()
        val hidden = hidden(accounts, type).map { it.id }.toMutableList()
        if (id !in active) return null
        active.remove(id)
        if (active.isEmpty()) return null
        hidden.add(id)
        return Layout(active, hidden)
    }

    /** 显示一个已隐藏科目；重新显示时追加到可见列表末尾。 */
    fun show(accounts: List<Account>, type: AccType, id: Long): Layout? {
        val active = active(accounts, type).map { it.id }.toMutableList()
        val hidden = hidden(accounts, type).map { it.id }.toMutableList()
        if (id !in hidden) return null
        hidden.remove(id)
        active.add(id)
        return Layout(active, hidden)
    }

    /** 管理页 / 预算卡等要按科目自定义顺序排时用的 rank；未找到返回 Int.MAX_VALUE。 */
    fun ranks(accounts: List<Account>): Map<Long, Int> =
        display(accounts).withIndex().associate { it.value.id to it.index }

    /**
     * 同步合并时是否需要取远端账户行。除了改名 / 隐藏（归档），
     * **sortOrder 变化也必须合并**，否则另一台设备拖动排序永远同步不过去。
     */
    fun needsSync(local: Account, remote: Account): Boolean =
        local.name != remote.name || local.archived != remote.archived || local.sortOrder != remote.sortOrder ||
            AccountGroups.normalize(local.groupKey) != AccountGroups.normalize(remote.groupKey)
}
