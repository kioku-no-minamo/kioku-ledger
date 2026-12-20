package com.kiokunominamo.ledger

/**
 * 凭证备注搜索（v3.87）。**纯逻辑，不依赖 Android**。
 *
 * 搜索范围（一条可见凭证的全部备注字段）：
 * - `entries.memo`：普通备注（含拆分类 / 外币凭证的备注）；
 * - `entries.discount_note`：折扣备注；
 * - 关联退款凭证的 `memo`（`refund_of = 原凭证.id`）：退款备注。
 *
 * 规则：
 * - 大小写不敏感，全角 ASCII / 全角空格按半角归一（逐字符折叠，长度不变，匹配区间可映射回原文）；
 * - 空白分词，**所有词都要命中**；词可以分散在不同字段里（跨字段 AND）；
 * - 双引号 `"..."` 或 “...” 包住的内容作为一个短语（内部空格不拆词）；
 * - 每个词必须在字段原文里连续出现，不做拼音 / 模糊匹配（备注是自由文本，避免误命中）。
 */
object NoteSearch {

    enum class Field { NOTE, DISCOUNT, REFUND }

    data class Match(val field: Field, val text: String, val ranges: List<IntRange>)

    /** 结果行里展示的截断片段 + 需要高亮的区间（下标基于 [text]）。 */
    data class Snippet(val text: String, val ranges: List<IntRange>)

    /** 逐字符折叠，长度不变：全角 ASCII → 半角，全角空格 → 空格，小写。 */
    fun fold(s: String): String {
        if (s.isEmpty()) return s
        val sb = StringBuilder(s.length)
        for (ch in s) {
            val c = when {
                ch == '\u3000' -> ' '
                ch in '\uFF01'..'\uFF5E' -> (ch.code - 0xFEE0).toChar()
                else -> ch
            }
            sb.append(c.lowercaseChar())
        }
        return sb.toString()
    }

    /**
     * 查询 → 归一化词列表。空白分隔；双引号 / 弯引号里的空格不拆词；去重、忽略空词。
     * 未闭合的引号按普通词处理（保持宽松，不报错）。
     */
    fun parse(raw: String): List<String> {
        val out = ArrayList<String>()
        val seen = HashSet<String>()
        val sb = StringBuilder()
        var quote: Char? = null
        fun flush() {
            if (sb.isEmpty()) return
            val t = fold(sb.toString()).trim()
            sb.setLength(0)
            if (t.isNotEmpty() && seen.add(t)) out.add(t)
        }
        for (ch in raw) {
            if (quote != null) {
                if (ch == quote) {
                    quote = null
                    flush()
                } else {
                    sb.append(ch)
                }
            } else {
                when {
                    ch == '"' -> { flush(); quote = '"' }
                    ch == '“' -> { flush(); quote = '”' }
                    ch == '”' -> flush()
                    ch.isWhitespace() -> flush()
                    else -> sb.append(ch)
                }
            }
        }
        flush()
        return out
    }

    /** 一条凭证的全部可搜备注字段（已去重）：主备注、折扣备注、各条退款备注。 */
    fun fields(entry: Entry, refundNotes: List<String> = emptyList()): List<Pair<Field, String>> {
        val out = ArrayList<Pair<Field, String>>()
        if (entry.memo.isNotBlank()) out.add(Field.NOTE to entry.memo)
        if (entry.discountNote.isNotBlank()) out.add(Field.DISCOUNT to entry.discountNote)
        val seen = HashSet<String>()
        seen.add(entry.memo)
        seen.add(entry.discountNote)
        for (n in refundNotes) {
            if (n.isBlank() || !seen.add(n)) continue
            out.add(Field.REFUND to n)
        }
        return out
    }

    /** 字段里所有词的出现区间（原文下标，已合并重叠 / 相邻）。 */
    fun ranges(text: String, terms: List<String>): List<IntRange> {
        if (text.isEmpty() || terms.isEmpty()) return emptyList()
        val folded = fold(text)
        val raw = ArrayList<IntRange>()
        for (t in terms) {
            if (t.isEmpty()) continue
            var i = folded.indexOf(t)
            while (i >= 0) {
                raw.add(i until (i + t.length))
                i = folded.indexOf(t, i + t.length.coerceAtLeast(i + 1))
            }
        }
        if (raw.isEmpty()) return emptyList()
        raw.sortBy { it.first }
        val merged = ArrayList<IntRange>()
        for (r in raw) {
            val last = merged.lastOrNull()
            if (last != null && r.first <= last.last + 1) {
                if (r.last > last.last) merged[merged.size - 1] = last.first..r.last
            } else {
                merged.add(r)
            }
        }
        return merged
    }

    /** 所有词是否都出现在 fields 的并集里（可跨字段）。 */
    fun matchesTerms(fields: List<String>, terms: List<String>): Boolean {
        if (terms.isEmpty()) return false
        val all = fold(fields.joinToString("\u0000"))
        return terms.all { t -> t.isNotEmpty() && all.contains(t) }
    }

    fun matches(fields: List<String>, rawQuery: String): Boolean =
        matchesTerms(fields, parse(rawQuery))

    /**
     * 匹配一条凭证：返回命中的字段（只保留含任意词的字段）；未全部命中返回 null。
     * 返回的 ranges 是原文下标，可直接用于高亮。
     */
    fun find(entry: Entry, refundNotes: List<String> = emptyList(), rawQuery: String): List<Match>? {
        val terms = parse(rawQuery)
        if (terms.isEmpty()) return null
        val fs = fields(entry, refundNotes)
        if (!matchesTerms(fs.map { it.second }, terms)) return null
        val out = ArrayList<Match>()
        for ((field, text) in fs) {
            val rs = ranges(text, terms)
            if (rs.isNotEmpty()) out.add(Match(field, text, rs))
        }
        return out
    }

    /**
     * 截一段围绕首个命中的摘要：首尾加省略号，maxLen 控制正文长度；
     * [Snippet.ranges] 已映射到截断后的 [Snippet.text] 上。
     */
    fun snippet(text: String, terms: List<String>, maxLen: Int = 72): Snippet {
        val lim = maxLen.coerceAtLeast(16)
        if (text.length <= lim) {
            return Snippet(text, ranges(text, terms))
        }
        val rs = ranges(text, terms)
        val first = rs.firstOrNull()?.first ?: 0
        var start = (first - 12).coerceAtLeast(0)
        var end = (start + lim).coerceAtMost(text.length)
        if (end - start < lim && start > 0) start = (text.length - lim).coerceAtLeast(0)
        // 别把 emoji 等代理对切成两半
        if (start > 0 && Character.isLowSurrogate(text[start])) start--
        if (end < text.length && end > start && Character.isLowSurrogate(text[end])) end--
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < text.length) "…" else ""
        val body = text.substring(start, end)
        val out = ArrayList<IntRange>()
        for (r in rs) {
            val a = maxOf(r.first, start)
            val b = minOf(r.last, end - 1)
            if (a <= b) {
                out.add((a - start + prefix.length)..(b - start + prefix.length))
            }
        }
        return Snippet(prefix + body + suffix, out)
    }
}
