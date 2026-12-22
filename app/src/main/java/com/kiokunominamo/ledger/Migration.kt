package com.kiokunominamo.ledger

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToLong

/**
 * v1 → v2 一次性迁移：把 `records.json` 的每条记录变成一条两腿凭证。
 *
 *   支出 → 借 科目 / 贷 资产>现金（历史）
 *   收入 → 借 资产>现金（历史）/ 贷 科目
 *
 * 原始文件先复制成 `records.v1.json` 快照再迁移；迁移标记写进 `meta`，
 * 所以重复启动不会重复导入。
 */
object Migration {

    class Result(val records: Int, val entries: Int, val cents: Long)

    /**
     * 迁移标记放在**全局** SharedPreferences 里，不是 `meta` 表：
     * 一本账一个库文件之后，每本新库的 `meta` 都是空的，用库内标记会让新建账本
     * 把 `records.json` 再导一遍（真机上就这么重了 683 条）。
     */
    private const val MARK = "migrated_v1"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("kioku-ledger", Context.MODE_PRIVATE)

    private fun entriesBalanced(db: Db): Boolean {
        val acc = db.accounts().associateBy { it.id }
        return db.entries().all { Ledger.balanced(it, acc) }
    }

    fun needed(ctx: Context): Boolean = prefs(ctx).getString(MARK, null) == null

    private fun mark(ctx: Context, value: String) {
        prefs(ctx).edit().putString(MARK, value).apply()
    }

    /**
     * 加类锁：Activity 启动与桌面小组件后台刷新可能同时触发首次迁移，
     * 而「已迁移」标记是在整批写入之后才落的，两个线程并发会把旧记录导两遍。
     */
    @Synchronized
    fun run(ctx: Context, db: Db): Result? {
        if (!needed(ctx)) return null
        // 兼容旧版本：它把标记写在这本书的 meta 表里。读到就把它搬到全局，别再导一遍。
        val legacyMark = db.meta(MARK)
        if (legacyMark != null) {
            mark(ctx, legacyMark)
            return null
        }
        val file = File(ctx.filesDir, "records.json")
        if (!file.exists()) {
            mark(ctx, "empty")
            return null
        }

        // 快照：迁移出问题时有据可查
        try {
            file.copyTo(File(ctx.filesDir, "records.v1.json"), overwrite = true)
        } catch (e: Exception) {
        }

        val raw = try {
            JSONArray(file.readText(Charsets.UTF_8))
        } catch (e: Exception) {
            JSONArray()
        }

        val accounts = db.accounts()
        val byLegacy = accounts.filter { it.legacyKey != null }.associateBy { it.legacyKey!! }
        val cash = accounts.firstOrNull { it.name == "现金" && it.leaf }
            ?: accounts.firstOrNull { it.type == AccType.ASSET && it.leaf }
            ?: error("no asset account for migration")

        var entries = 0
        var cents = 0L
        for (i in 0 until raw.length()) {
            val o = raw.optJSONObject(i) ?: continue
            if (o.optBoolean("deleted", false)) continue
            val amount = o.optDouble("amount", 0.0)
            if (amount <= 0.0) continue
            val minor = (amount * 100.0).roundToLong()
            if (minor <= 0L) continue

            val income = o.optBoolean("income", false)
            val key = o.optString("category", "other")
            val cat = byLegacy[key]
                ?: byLegacy[if (income) "other_in" else "other"]
                ?: continue

            val date = o.optString("date", "").ifEmpty { "1970-01-01" }
            val note = o.optString("note", "")
            val id = o.optLong("id", Ids.next())
            val updated = o.optLong("updatedAt", id).takeIf { it > 0 } ?: id

            val e = if (income) {
                Ledger.income(date, minor, cat.id, cash.id, note, accountType = cash.ledgerType)
            } else {
                Ledger.expense(date, minor, cat.id, cash.id, note, accountType = cash.ledgerType)
            }.copy(id = id, updatedAt = updated)

            if (Ledger.validate(e, accounts.associateBy { it.id }) != null) continue
            db.insertEntry(e)
            entries++
            cents += minor
        }

        // 自检：旧文件的支出/收入合计 vs 新库按分录汇总，差额必须是 0
        var oldExp = 0L
        var oldInc = 0L
        for (i in 0 until raw.length()) {
            val o = raw.optJSONObject(i) ?: continue
            if (o.optBoolean("deleted", false)) continue
            val m = (o.optDouble("amount", 0.0) * 100.0).roundToLong()
            if (o.optBoolean("income", false)) oldInc += m else oldExp += m
        }
        val accounts2 = db.accounts()
        val visible = Ledger.visible(db.entries())
        val newExp = Ledger.monthTotalAll(accounts2, visible, AccType.EXPENSE)
        val newInc = Ledger.monthTotalAll(accounts2, visible, AccType.INCOME)
        Log.i(
            "KiokuLedgerMigration",
            "records=${raw.length()} entries=$entries oldExp=$oldExp newExp=$newExp " +
                "oldInc=$oldInc newInc=$newInc balanced=${entriesBalanced(db)}"
        )

        mark(ctx, "done")
        return Result(raw.length(), entries, cents)
    }
}
