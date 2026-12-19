package com.kiokunominamo.ledger

import org.json.JSONObject
import java.time.LocalDate
import java.util.Locale

/** 拆分凭证里的一条损益腿（展示用）：category 仍是统计口径的 legacy key。 */
data class RecordPart(
    val category: String,
    val amount: Double,
    val name: String = ""
)

data class Record(
    var id: Long = 0L,
    var income: Boolean = false,
    var amount: Double = 0.0,
    var category: String = "other",
    var note: String = "",
    var date: String = "",
    /** 最后一次修改时间（毫秒）。合并时用它判定谁更新。 */
    var updatedAt: Long = 0L,
    /** 墓碑标记：删除不物理摘除，否则同步会把别的设备上的旧记录"复活"。 */
    var deleted: Boolean = false,
    /** Sprouts 的 Merchant 列（商户名），导入时按名字找/建商户维度。 */
    /** 时刻 HH:mm（Sprouts 的 Date time 列）；仅用于显示与回写。 */
    var time: String = "",
    /** Sprouts 的 Project 列（项目名），导入时按名字找/建项目维度。 */
    var project: String = "",
    var merchant: String = "",
    /** Sprouts 的 Tags 列原文（多个标签用空格/逗号/分号分隔）。 */
    var tags: String = "",
    /** Sprouts 导出里的 Account 列原文（付款账户名），导入时按映射表落地。 */
    var account: String = "",
    /** 维度展示文本（项目 / 商户，已解析成名字）；只用于列表，不进 JSON。 */
    var dimLabel: String = "",
    /** 外币凭证的**原币**金额；[amount] 仍是本位币（统计/合计只认它）。 */
    var origAmount: Double = 0.0,
    /** 原币 ISO；空 = 本位币凭证（列表直接用 [amount]）。 */
    var currency: String = "",
    /**
     * 导入外币行时的汇率快照（1 原币 = rateMicro/1e6 本位币）；
     * 0 = 文件里没给可用汇率（外贸行会被跳过）。[amount] 始终是**本位币**金额。
     */
    var rateMicro: Long = MICRO,
    /** 多腿凭证的损益腿拆解（按科目）：amount = 各腿之和；简单凭证默认空。 */
    val parts: List<RecordPart> = emptyList(),
    /** 可选属性 Not in budget：仍计入收支 / 报表 / 统计，但不计入预算进度。 */
    var notInBudget: Boolean = false
) {
    fun day(): LocalDate = try {
        LocalDate.parse(date)
    } catch (e: Exception) {
        LocalDate.now()
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("income", income)
        put("amount", amount)
        put("category", category)
        put("note", note)
        put("date", date)
        put("updatedAt", updatedAt)
        put("deleted", deleted)
    }

    companion object {
        fun fromJson(o: JSONObject): Record = Record(
            id = o.optLong("id", 0L),
            income = o.optBoolean("income", false),
            amount = o.optDouble("amount", 0.0),
            category = o.optString("category", "other"),
            note = o.optString("note", ""),
            date = o.optString("date", ""),
            updatedAt = o.optLong("updatedAt", 0L),
            deleted = o.optBoolean("deleted", false)
        )
    }
}

/**
 * 双向合并（纯函数，可直接单测）：
 * 同一 id 取 updatedAt 更新的那份；时间相同则墓碑优先（删除不会被旧数据翻盘）。
 */
fun mergeRecords(local: List<Record>, remote: List<Record>): List<Record> {
    val byId = LinkedHashMap<Long, Record>()
    for (r in local) byId[r.id] = r
    for (r in remote) {
        val cur = byId[r.id]
        if (cur == null) {
            byId[r.id] = r
            continue
        }
        if (r.updatedAt > cur.updatedAt) {
            byId[r.id] = r
        } else if (r.updatedAt == cur.updatedAt && r.deleted && !cur.deleted) {
            byId[r.id] = r
        }
    }
    return byId.values.toList()
}
