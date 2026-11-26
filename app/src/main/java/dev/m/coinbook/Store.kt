package dev.m.coinbook

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

data class Record(
    var id: Long = 0L,
    var income: Boolean = false,
    var amount: Double = 0.0,
    var category: String = "other",
    var note: String = "",
    var date: String = ""
) {
    fun day(): LocalDate = try {
        LocalDate.parse(date)
    } catch (e: Exception) {
        LocalDate.now()
    }
}

class Store(ctx: Context) {

    private val file = File(ctx.filesDir, "records.json")
    private val prefs = ctx.getSharedPreferences("coinbook", Context.MODE_PRIVATE)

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

    fun load() {
        records.clear()
        if (!file.exists()) return
        try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                records.add(
                    Record(
                        id = o.optLong("id", 0L),
                        income = o.optBoolean("income", false),
                        amount = o.optDouble("amount", 0.0),
                        category = o.optString("category", "other"),
                        note = o.optString("note", ""),
                        date = o.optString("date", "")
                    )
                )
            }
        } catch (e: Exception) {
        }
    }

    fun save() {
        val arr = JSONArray()
        for (r in records) {
            val o = JSONObject()
            o.put("id", r.id)
            o.put("income", r.income)
            o.put("amount", r.amount)
            o.put("category", r.category)
            o.put("note", r.note)
            o.put("date", r.date)
            arr.put(o)
        }
        try {
            file.writeText(arr.toString(), Charsets.UTF_8)
        } catch (e: Exception) {
        }
    }

    fun upsert(r: Record) {
        val i = records.indexOfFirst { it.id == r.id }
        if (i >= 0) records[i] = r else records.add(r)
        save()
    }

    fun delete(id: Long) {
        records.removeAll { it.id == id }
        save()
    }

    fun clear() {
        records.clear()
        save()
    }

    fun monthRecords(ym: YearMonth): List<Record> =
        records.filter {
            val d = it.day()
            YearMonth.of(d.year, d.monthValue) == ym
        }

    fun expenseOf(ym: YearMonth): Double = monthRecords(ym).filter { !it.income }.sumOf { it.amount }

    fun incomeOf(ym: YearMonth): Double = monthRecords(ym).filter { it.income }.sumOf { it.amount }
}
