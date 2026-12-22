package com.kiokunominamo.ledger

/**
 * 账户分组（v3.84 / schema 15）：给资产 / 负债账户标注支付工具或账户类别。
 * 固定 6 个常用分组 + Other。
 *
 * 一般分组只影响记账页的账户 chip 分组；**Credit card 例外**：它是账户工具语义，
 * 固定使用信用卡记账方向（信用方向为正），余额由报表按正负派生为负债或资产。
 * Credit card 组的所有叶子账户，落库的 `type` 统一为 LIABILITY（正常方向），
 * 不表示它当前一定是负债；溢缴时它是资产。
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

    /**
     * 分组语义对正常记账方向的约束。只有 Credit card 是强制规则：
     * 信用卡无论欠款还是溢缴，记账方向都固定为信用方向（LIABILITY）。
     * 其他分组允许资产型或负债型账户，不据分组改写 type。
     */
    fun canonicalType(type: AccType, groupKey: String?): AccType =
        if (normalize(groupKey) == CREDIT && (type == AccType.ASSET || type == AccType.LIABILITY)) {
            AccType.LIABILITY
        } else {
            type
        }
}
