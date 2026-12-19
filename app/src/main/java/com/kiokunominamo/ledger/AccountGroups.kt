package com.kiokunominamo.ledger

/**
 * 账户分组（v3.84 / schema 15）：只给资产 / 负债账户用，纯展示与查找辅助，
 * 不影响账户类型、余额、分录或报表口径。固定 6 个常用分组 + Other。
 *
 * DB 里存的是这些 key（accounts.group_key）；空串 / 未知值按 Other 处理，
 * 老库迁移不用改任何数据就能工作。用户手动在账户菜单里选择。
 */
object AccountGroups {
    const val CASH = "cash"
    const val DEBIT = "debit"
    const val CREDIT = "credit"
    const val ONLINE = "online"
    const val RECEIVABLE = "receivable"
    const val PAYABLE = "payable"
    const val OTHER = "other"

    /** 显示 / 选择器顺序，也是分组 tab 的顺序。 */
    val ordered: List<String> = listOf(CASH, DEBIT, CREDIT, ONLINE, RECEIVABLE, PAYABLE, OTHER)

    fun normalize(key: String?): String = if (key in ordered) key!! else OTHER

    fun rank(key: String?): Int = ordered.indexOf(normalize(key))
}
