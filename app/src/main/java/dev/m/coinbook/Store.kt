package dev.m.coinbook

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.YearMonth
import java.util.Locale

class Store(ctx: Context) {

    private val file = File(ctx.filesDir, "records.json")
    private val prefs = ctx.getSharedPreferences("coinbook", Context.MODE_PRIVATE)

    /** 含墓碑，UI 层请用 [live]。 */
    val records = ArrayList<Record>()

    var lang: String
        get() {
            val v = prefs.getString("lang", null)
            if (v != null) return v
            return if (Locale.getDefault().language.startsWith("zh")) "zh" else "en"
        }
        set(v) = prefs.edit().putString("lang", v).apply()

    var currency: String
        get() = prefs.getString("currency", "¥") ?: "¥"
        set(v) = prefs.edit().putString("currency", v).apply()

    var budget: Double
        get() = prefs.getString("budget", "0")?.toDoubleOrNull() ?: 0.0
        set(v) = prefs.edit().putString("budget", v.toString()).apply()

    // ---- WebDAV 设置 ----

    var davUrl: String
        get() = prefs.getString("dav_url", "") ?: ""
        set(v) = prefs.edit().putString("dav_url", v).apply()

    var davUser: String
        get() = prefs.getString("dav_user", "") ?: ""
        set(v) = prefs.edit().putString("dav_user", v).apply()

    var davPass: String
        get() = prefs.getString("dav_pass", "") ?: ""
        set(v) = prefs.edit().putString("dav_pass", v).apply()

    var lastSync: Long
        get() = prefs.getLong("last_sync", 0L)
        set(v) = prefs.edit().putLong("last_sync", v).apply()

    // ---- 持久化 ----

    fun load() {
        records.clear()
        if (file.exists()) {
            try {
                val arr = JSONArray(file.readText(Charsets.UTF_8))
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val r = Record.fromJson(o)
                    if (r.updatedAt == 0L) r.updatedAt = r.id // 老数据迁移：用 id 当时间
                    records.add(r)
                }
            } catch (e: Exception) {
            }
        }
        purgeTombstones()
    }

    fun save() {
        val arr = JSONArray()
        for (r in records) arr.put(r.toJson())
        try {
            file.writeText(arr.toString(), Charsets.UTF_8)
        } catch (e: Exception) {
        }
    }

    /** 界面上可见的记录（不含墓碑）。 */
    fun live(): List<Record> = records.filter { !it.deleted }

    fun upsert(r: Record) {
        r.updatedAt = System.currentTimeMillis()
        val i = records.indexOfFirst { it.id == r.id }
        if (i >= 0) records[i] = r else records.add(r)
        save()
    }

    fun delete(id: Long) {
        val i = records.indexOfFirst { it.id == id }
        if (i < 0) return
        records[i].deleted = true
        records[i].updatedAt = System.currentTimeMillis()
        save()
    }

    /** 清空 = 全部打墓碑，这样同步到其它设备时不会把数据拉回来。 */
    fun clear() {
        val now = System.currentTimeMillis()
        for (r in records) {
            if (!r.deleted) {
                r.deleted = true
                r.updatedAt = now
            }
        }
        save()
    }

    /** 墓碑保留 90 天，够覆盖离线设备重连的窗口。 */
    fun purgeTombstones() {
        val cutoff = System.currentTimeMillis() - 90L * 24 * 3600 * 1000
        val before = records.size
        records.removeAll { it.deleted && it.updatedAt < cutoff }
        if (records.size != before) save()
    }

    fun monthRecords(ym: YearMonth): List<Record> =
        live().filter {
            val d = it.day()
            YearMonth.of(d.year, d.monthValue) == ym
        }

    fun expenseOf(ym: YearMonth): Double = monthRecords(ym).filter { !it.income }.sumOf { it.amount }

    fun incomeOf(ym: YearMonth): Double = monthRecords(ym).filter { it.income }.sumOf { it.amount }

    // ---- 合并 / 同步包 ----

    /** 把远端的记录并进来，返回发生变化的条数。 */
    fun applyMerge(remote: List<Record>): Int {
        val before = HashMap<Long, Record>()
        for (r in records) before[r.id] = r

        val merged = mergeRecords(records, remote)
        var changed = 0
        for (r in merged) {
            val b = before[r.id]
            if (b == null || b.updatedAt != r.updatedAt || b.deleted != r.deleted ||
                b.amount != r.amount || b.note != r.note || b.category != r.category
            ) changed++
        }
        records.clear()
        records.addAll(merged)
        save()
        return changed
    }

    /** 同步用的整包 JSON（含墓碑）。 */
    fun bundleJson(): String = JSONObject().apply {
        put("app", "coinbook")
        put("schema", 1)
        put("exportedAt", System.currentTimeMillis())
        put("records", JSONArray().apply { for (r in records) put(r.toJson()) })
    }.toString()

    fun importBundle(text: String): Int {
        val root = JSONObject(text)
        val arr = root.optJSONArray("records") ?: return 0
        val list = ArrayList<Record>()
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { list.add(Record.fromJson(it)) }
        }
        return applyMerge(list)
    }

    /**
     * CSV 导入：按 (日期, 金额, 分类, 备注) 计数去重。
     *
     * 不能简单地「键存在就跳过」——同一天买两杯同样的奶茶是两笔真实记录，
     * 那样会把它们吃掉。所以按「第几次出现」比对：本地已有 n 条同键记录，
     * 则本次前 n 条同键行判为重复，第 n+1 条起才是新增。
     * 这样重复导入同一文件是幂等的，又不会丢真实重复。
     */
    fun importRows(rows: List<Record>): Pair<Int, Int> {
        val existing = HashMap<String, Int>()
        for (r in live()) {
            val k = keyOf(r)
            existing[k] = (existing[k] ?: 0) + 1
        }
        val seen = HashMap<String, Int>()
        var added = 0
        var dup = 0
        var seq = System.currentTimeMillis()
        for (r in rows) {
            val k = keyOf(r)
            val idx = seen[k] ?: 0
            seen[k] = idx + 1
            if (idx < (existing[k] ?: 0)) {
                dup++
                continue
            }
            r.id = seq++
            r.updatedAt = System.currentTimeMillis()
            records.add(r)
            added++
        }
        if (added > 0) save()
        return added to dup
    }

    private fun keyOf(r: Record): String =
        "${r.date}|${r.income}|${"%.2f".format(Locale.US, r.amount)}|${r.category}|${r.note}"
}
