package com.kiokunominamo.ledger

/**
 * 科目（支出 / 收入分类）的自定义顺序、隐藏规则与 v3.85 的二级子分类。
 * **纯逻辑，不依赖 Android**。
 *
 * 数据仍只用 schema 14 已有的两列：
 * - `sortOrder`：同一 type / 同一父级内从 0 连续递增；隐藏的排在所有可见之后；
 * - `archived`：对科目 = 「隐藏」（只影响选择器；历史、预算、报表、CSV / 同步全部保留）。
 *
 * v3.85 子分类复用 `parent_id`：top-level 科目的 parent 是「支出 / 收入」组节点，
 * 子分类的 parent 是 top-level 科目（叶子）。只支持一层；子分类继承父级的图标 / 色 / legacyKey。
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

    /** 若 a 是某个 top-level 科目的子分类，返回该父级；否则 null。 */
    fun categoryParent(a: Account, accounts: List<Account>): Account? {
        if (!a.leaf || !a.isExpenseSide) return null
        val p = accounts.firstOrNull { it.id == a.parentId } ?: return null
        return if (p.leaf && p.isExpenseSide && p.type == a.type) p else null
    }

    /** top-level 科目（parent 不是同级叶子）。 */
    fun isTopLevel(a: Account, accounts: List<Account>): Boolean =
        a.leaf && a.isExpenseSide && categoryParent(a, accounts) == null

    /** 可见的 top-level 科目，按用户顺序。 */
    fun roots(accounts: List<Account>, type: AccType): List<Account> =
        accounts.filter { it.leaf && !it.archived && it.type == type && categoryParent(it, accounts) == null }
            .sortedWith { a, b -> order(a, b) }

    /** 某个 top-level 科目下可见的子分类，按用户顺序。 */
    fun children(accounts: List<Account>, parentId: Long): List<Account> {
        val parent = accounts.firstOrNull { it.id == parentId } ?: return emptyList()
        if (!parent.leaf || !parent.isExpenseSide) return emptyList()
        return accounts.filter {
            it.leaf && !it.archived && it.isExpenseSide && it.type == parent.type && it.parentId == parentId
        }.sortedWith { a, b -> order(a, b) }
    }

    /** 可见（未隐藏）叶子科目：top-level 后紧跟它的可见子分类，再下一个 top-level。 */
    fun active(accounts: List<Account>, type: AccType): List<Account> {
        val out = ArrayList<Account>()
        for (r in roots(accounts, type)) {
            out.add(r)
            out.addAll(children(accounts, r.id))
        }
        return out
    }

    /** 已隐藏的叶子科目，按隐藏前的相对顺序（不看父级隐藏态）。 */
    fun hidden(accounts: List<Account>, type: AccType): List<Account> =
        accounts.filter { it.leaf && it.archived && it.type == type }.sortedWith { a, b -> order(a, b) }

    /**
     * 管理页的显示顺序：每个 type 内先固定显示分组行（「支出」/「收入」），
     * 再按层级显示可见叶子（父后跟子），最后显示已隐藏叶子。分组行不参与自定义排序。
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
     * 把可见科目在**同级**里上移 / 下移 [delta] 位；越界或不可移动返回 null。
     * top-level 在 roots 里移动（子树跟着走）；子分类只在它的兄弟里移动。
     * 隐藏科目不在可移动列表里（显示顺序永远在可见科目之后）。
     */
    fun move(accounts: List<Account>, type: AccType, id: Long, delta: Int): Layout? {
        val act = active(accounts, type)
        val target = act.firstOrNull { it.id == id } ?: return null
        if (delta == 0) return null
        val parent = categoryParent(target, accounts)
        val siblings = if (parent != null) children(accounts, parent.id) else roots(accounts, type)
        val i = siblings.indexOfFirst { it.id == id }
        if (i < 0) return null
        val j = i + delta
        if (j !in siblings.indices) return null
        val swapped = siblings.toMutableList()
        val tmp = swapped[i]
        swapped[i] = swapped[j]
        swapped[j] = tmp

        val activeIds = ArrayList<Long>(act.size)
        if (parent != null) {
            for (r in roots(accounts, type)) {
                activeIds.add(r.id)
                activeIds.addAll(
                    if (r.id == parent.id) swapped.map { it.id } else children(accounts, r.id).map { it.id }
                )
            }
        } else {
            for (r in swapped) {
                activeIds.add(r.id)
                activeIds.addAll(children(accounts, r.id).map { it.id })
            }
        }
        return Layout(activeIds, hidden(accounts, type).map { it.id })
    }

    /**
     * 隐藏一个可见科目：top-level 会连同它的子分类一起从可见列表消失（子分类本身仍保留
     * archived=false，父级恢复后一起回来）；子分类只隐藏自己。
     * **至少保留一个可见 top-level**：若它是最后一个可见根，返回 null。
     */
    fun hide(accounts: List<Account>, type: AccType, id: Long): Layout? {
        val target = accounts.firstOrNull { it.id == id && it.leaf && it.type == type } ?: return null
        if (target.archived) return null
        val parent = categoryParent(target, accounts)
        if (parent == null && roots(accounts, type).size <= 1) return null
        val modified = accounts.map { if (it.id == id) it.copy(archived = true) else it }
        return Layout(active(modified, type).map { it.id }, hidden(modified, type).map { it.id })
    }

    /**
     * 显示一个已隐藏科目；按原 sortOrder 回到层级里（根 / 兄弟之间），保持旧行为
     * 里「重新显示的科目追加到可见列表末尾」的观感：显式把 id 放到 active 末尾。
     */
    fun show(accounts: List<Account>, type: AccType, id: Long): Layout? {
        val target = accounts.firstOrNull { it.id == id && it.leaf && it.type == type } ?: return null
        if (!target.archived) return null
        val modified = accounts.map { if (it.id == id) it.copy(archived = false) else it }
        val activeIds = active(modified, type).map { it.id }.toMutableList()
        if (id in activeIds) {
            activeIds.remove(id)
            activeIds.add(id)
        }
        return Layout(activeIds, hidden(modified, type).map { it.id })
    }

    /** 管理页 / 预算卡等要按科目自定义顺序排时用的 rank；未找到返回 Int.MAX_VALUE。 */
    fun ranks(accounts: List<Account>): Map<Long, Int> =
        display(accounts).withIndex().associate { it.value.id to it.index }

    /**
     * 同步合并时是否需要取远端账户行。除了改名 / 隐藏（归档），
     * **sortOrder / parentId / groupKey 变化也必须合并**，否则排序、子分类与分组同步不过去。
     */
    fun needsSync(local: Account, remote: Account): Boolean =
        local.name != remote.name || local.archived != remote.archived || local.sortOrder != remote.sortOrder ||
            local.parentId != remote.parentId || local.type != remote.type ||
            AccountGroups.normalize(local.groupKey) != AccountGroups.normalize(remote.groupKey)
}
