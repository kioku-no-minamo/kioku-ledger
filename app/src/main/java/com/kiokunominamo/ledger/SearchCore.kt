package com.kiokunominamo.ledger

import java.text.Normalizer
import java.util.Locale

/**
 * 维度名称搜索的纯 Kotlin 核心（不依赖 Android，便于纯逻辑测试）。
 *
 * 数据：per-character readings（zh: 拼音全拼；ja: 罗马字 on/kun 词干），
 * 由 tools/build_reading_tables.py 从 Kanjidic2 / pinyin-data 生成。
 * 匹配：
 *  - 原文直接包含（中文 / 假名 / 拉丁，NFKC 归一化）；
 *  - 罗马字 DP：对每个汉字在其读音集合里选一个、对假名/拉丁连续串取对应读音，
 *    求与 query 的最小编辑距离（也允许 candidate 前缀匹配），所以 学校+gakkou、
 *    食べ放題+tabehoudai 这类多字组合能命中；
 *  - 中文额外加入拼音首字母（zh/ch/sh 与首字母都收）；
 *  - typo / 无精确匹配：仍按编辑距离从小到大排，同分用常用度（rank）再排；
 *    不自动改写用户输入。
 */
data class ReadingEntry(val rank: Int, val readings: List<String>)

class ReadingTables(
    val zh: Map<Char, ReadingEntry>,
    val ja: Map<Char, ReadingEntry>
) {
    companion object {
        fun parse(zhText: String, jaText: String): ReadingTables =
            ReadingTables(parseTable(zhText), parseTable(jaText))

        fun parseTable(text: String): Map<Char, ReadingEntry> {
            val out = HashMap<Char, ReadingEntry>()
            for (line in text.lineSequence()) {
                if (line.isEmpty() || line[0] == '#') continue
                val p = line.split('\t')
                if (p.size < 3 || p[0].isEmpty()) continue
                val rank = p[1].toIntOrNull() ?: 100000
                val readings = p[2].split(',').map { it.trim() }.filter { it.isNotEmpty() }
                if (readings.isNotEmpty()) out[p[0][0]] = ReadingEntry(rank, readings)
            }
            return out
        }
    }
}

data class PreparedDimName(
    val index: Int,
    val name: String,
    val directNorm: String,
    val zhTokens: List<List<String>>,
    val jaTokens: List<List<String>>,
    val commonRank: Int
)

data class DimSearchResult(
    val index: Int,
    val score: Int,
    val distance: Int,
    val exact: Boolean,
    val good: Boolean
)

class DimSearchEngine(private val tables: ReadingTables) {

    private val zh get() = tables.zh
    private val ja get() = tables.ja

    fun prepare(names: List<String>): List<PreparedDimName> = names.mapIndexed { i, n -> prepareOne(i, n) }

    fun rank(query: String, prepared: List<PreparedDimName>): List<DimSearchResult> {
        val raw = query.trim()
        if (raw.isEmpty()) {
            return prepared.map { DimSearchResult(it.index, 0, 0, exact = false, good = true) }
        }
        val qText = normalizeText(raw)
        val qZh = normalizePinyin(raw)
        val qJa = normalizeJa(raw)
        val out = ArrayList<DimSearchResult>(prepared.size)
        for (p in prepared) {
            val tier = when {
                qText.isNotEmpty() && p.directNorm == qText -> 3
                qText.isNotEmpty() && p.directNorm.startsWith(qText) -> 2
                qText.isNotEmpty() && p.directNorm.contains(qText) -> 1
                else -> 0
            }
            val dZh = if (qZh.isNotEmpty()) editDistanceToTokens(qZh, p.zhTokens) else INF
            val dJa = if (qJa.isNotEmpty()) editDistanceToTokens(qJa, p.jaTokens) else INF
            var dist = minOf(dZh, dJa)
            if (dist >= INF / 2) dist = 999
            val directBase = when (tier) {
                3 -> 300_000
                2 -> 200_000
                1 -> 100_000
                else -> 0
            }
            out.add(
                DimSearchResult(
                    index = p.index,
                    score = directBase - dist * 100,
                    distance = dist,
                    exact = tier == 3 || dist == 0,
                    good = tier > 0 || dist <= 1
                )
            )
        }
        return out.sortedWith(
            compareByDescending<DimSearchResult> { it.score }
                .thenBy { it.distance }
                .thenBy { prepared[it.index].commonRank }
                .thenBy { it.index }
        )
    }

    fun rankNames(query: String, names: List<String>): List<DimSearchResult> = rank(query, prepare(names))

    fun prepareOne(index: Int, name: String): PreparedDimName {
        val zhTokens = ArrayList<List<String>>()
        val jaTokens = ArrayList<List<String>>()
        val ranks = ArrayList<Int>()
        var i = 0
        while (i < name.length) {
            val ch = name[i]
            when {
                isHan(ch) -> {
                    val z = zh[ch]
                    if (z != null) {
                        val opts = LinkedHashSet<String>()
                        for (r in z.readings) {
                            opts.add(r)
                            val ini = pinyinInitial(r)
                            if (ini.isNotEmpty()) opts.add(ini)
                            if (ini.length > 1) opts.add(ini.substring(0, 1)) // shan -> sh / s
                        }
                        if (opts.isNotEmpty()) zhTokens.add(opts.toList())
                        ranks.add(z.rank)
                    }
                    val j = ja[ch]
                    if (j != null) {
                        val opts = j.readings.filter { it.isNotEmpty() }
                        if (opts.isNotEmpty()) jaTokens.add(opts)
                        if (z == null) ranks.add(j.rank)
                    }
                    i++
                }
                isKana(ch) -> {
                    val sb = StringBuilder()
                    while (i < name.length && isKana(name[i])) {
                        sb.append(name[i]); i++
                    }
                    val r = normalizeJa(KanaRomaji.toRomaji(sb.toString()))
                    if (r.isNotEmpty()) jaTokens.add(listOf(r))
                }
                ch.isLetterOrDigit() -> {
                    val sb = StringBuilder()
                    while (i < name.length && name[i].isLetterOrDigit() && !isHan(name[i]) && !isKana(name[i])) {
                        sb.append(name[i]); i++
                    }
                    val t = normalizeText(sb.toString())
                    if (t.isNotEmpty()) {
                        zhTokens.add(listOf(t))
                        jaTokens.add(listOf(t))
                    }
                }
                else -> i++
            }
        }
        val commonRank = if (ranks.isEmpty()) 1_000_000 else ranks.average().toInt()
        return PreparedDimName(index, name, normalizeText(name), zhTokens, jaTokens, commonRank)
    }

    /**
     * 允许把 query 对齐到「每个 token 选一个读音」的任意拼接串（或这个串的前缀）。
     * 逐 token 把其每个候选读音当作续接的字符串做一次标准编辑距离 DP，
     * 取所有候选的最小值。O(tokens * candidates * |query| * |reading|)。
     */
    private fun editDistanceToTokens(query: String, tokens: List<List<String>>): Int {
        val n = query.length
        var prev = IntArray(n + 1) { it }
        var bestPrefix = INF
        for (opts in tokens) {
            if (opts.isEmpty()) continue
            var next = IntArray(n + 1) { INF }
            for (s in opts) {
                var prevRow = prev
                for (x in 1..s.length) {
                    val cur = IntArray(n + 1)
                    cur[0] = prev[0] + x
                    for (j in 1..n) {
                        val ins = prevRow[j] + 1
                        val del = cur[j - 1] + 1
                        val sub = prevRow[j - 1] + if (s[x - 1] != query[j - 1]) 1 else 0
                        cur[j] = minOf(ins, del, sub)
                    }
                    prevRow = cur
                }
                for (j in 0..n) if (prevRow[j] < next[j]) next[j] = prevRow[j]
            }
            prev = next
            if (prev[n] < bestPrefix) bestPrefix = prev[n]
        }
        return minOf(prev[n], bestPrefix)
    }

    companion object {
        private const val INF = 1_000_000

        fun isHan(c: Char): Boolean =
            Character.UnicodeScript.of(c.code) == Character.UnicodeScript.HAN

        fun isKana(c: Char): Boolean {
            val o = c.code
            return (o in 0x3041..0x309F) || (o in 0x30A1..0x30FF)
        }

        /** 原文直接匹配用：NFKC、小写、只留字母/数字（汉字、假名、拉丁）。 */
        fun normalizeText(s: String): String {
            val n = Normalizer.normalize(s, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
            val sb = StringBuilder()
            for (c in n) if (c.isLetterOrDigit()) sb.append(c)
            return sb.toString()
        }

        /** 拼音查询归一化：去声调、ü/v→u、去数字/标点，只留 a-z。 */
        fun normalizePinyin(s: String): String {
            var n = Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            val sb = StringBuilder()
            for (c in n) {
                if (Character.getType(c) != Character.NON_SPACING_MARK.toInt()) sb.append(c)
            }
            n = sb.toString().replace("ü", "u").replace("v", "u").replace("u:", "u")
            n = n.replace(Regex("[1-5]"), "")
            return n.filter { it in 'a'..'z' }
        }

        fun pinyinInitial(syllable: String): String = when {
            syllable.startsWith("zh") || syllable.startsWith("ch") || syllable.startsWith("sh") -> syllable.substring(0, 2)
            syllable.isNotEmpty() -> syllable.substring(0, 1)
            else -> ""
        }

        /**
         * 日语罗马字查询归一化：去长音符号；Hepburn→紧凑拼写；长音合并；
         * 清浊/半浊统一成清音（促音交给编辑距离处理，不全局折叠重复字母）。
         * 必须与 build_reading_tables.py 的 norm_ja 一致。
         */
        fun normalizeJa(s: String): String {
            var n = Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            val sb = StringBuilder()
            for (c in n) {
                if (Character.getType(c) != Character.NON_SPACING_MARK.toInt()) sb.append(c)
            }
            n = sb.toString().filter { it in 'a'..'z' }
            for ((a, b) in HEPBURN_TO_CANON) n = n.replace(a, b)
            for ((a, b) in VOICED_TO_CLEAR) n = n.replace(a, b)
            var prev: String
            do {
                prev = n
                n = LONG_VOWEL.replace(n) { it.groupValues[1][0].toString() }
            } while (n != prev)
            return n
        }

        private val HEPBURN_TO_CANON = listOf(
            "sha" to "sya", "shu" to "syu", "sho" to "syo", "shi" to "si", "she" to "se",
            "cha" to "tya", "chu" to "tyu", "cho" to "tyo", "chi" to "ti", "che" to "te",
            "tsu" to "tu", "tsa" to "ta", "tsi" to "ti", "tse" to "te", "tso" to "to",
            "fu" to "hu", "ja" to "zya", "ju" to "zyu", "jo" to "zyo", "ji" to "zi",
            "gya" to "kya", "gyu" to "kyu", "gyo" to "kyo",
            "bya" to "hya", "byu" to "hyu", "byo" to "hyo",
            "pya" to "hya", "pyu" to "hyu", "pyo" to "hyo"
        )

        private val VOICED_TO_CLEAR = listOf(
            "ga" to "ka", "gi" to "ki", "gu" to "ku", "ge" to "ke", "go" to "ko",
            "za" to "sa", "zi" to "si", "zu" to "su", "ze" to "se", "zo" to "so",
            "da" to "ta", "di" to "ti", "du" to "tu", "de" to "te", "do" to "to",
            "ba" to "ha", "bi" to "hi", "bu" to "hu", "be" to "he", "bo" to "ho",
            "pa" to "ha", "pi" to "hi", "pu" to "hu", "pe" to "he", "po" to "ho"
        )

        private val LONG_VOWEL = Regex("(aa|ii|uu|ee|oo|ou)")
    }
}

/** 假名→罗马字（Hepburn 风格）。与 build_reading_tables.py 的 kana_to_romaji 保持一致。 */
object KanaRomaji {
    private val base = mapOf(
        "あ" to "a", "い" to "i", "う" to "u", "え" to "e", "お" to "o",
        "か" to "ka", "き" to "ki", "く" to "ku", "け" to "ke", "こ" to "ko",
        "さ" to "sa", "し" to "shi", "す" to "su", "せ" to "se", "そ" to "so",
        "た" to "ta", "ち" to "chi", "つ" to "tsu", "て" to "te", "と" to "to",
        "な" to "na", "に" to "ni", "ぬ" to "nu", "ね" to "ne", "の" to "no",
        "は" to "ha", "ひ" to "hi", "ふ" to "fu", "へ" to "he", "ほ" to "ho",
        "ま" to "ma", "み" to "mi", "む" to "mu", "め" to "me", "も" to "mo",
        "や" to "ya", "ゆ" to "yu", "よ" to "yo",
        "ら" to "ra", "り" to "ri", "る" to "ru", "れ" to "re", "ろ" to "ro",
        "わ" to "wa", "ゐ" to "wi", "ゑ" to "we", "を" to "o", "ん" to "n",
        "が" to "ga", "ぎ" to "gi", "ぐ" to "gu", "げ" to "ge", "ご" to "go",
        "ざ" to "za", "じ" to "ji", "ず" to "zu", "ぜ" to "ze", "ぞ" to "zo",
        "だ" to "da", "ぢ" to "di", "づ" to "du", "で" to "de", "ど" to "do",
        "ば" to "ba", "び" to "bi", "ぶ" to "bu", "べ" to "be", "ぼ" to "bo",
        "ぱ" to "pa", "ぴ" to "pi", "ぷ" to "pu", "ぺ" to "pe", "ぽ" to "po",
        "ゔ" to "vu", "ぁ" to "a", "ぃ" to "i", "ぅ" to "u", "ぇ" to "e", "ぉ" to "o",
        "ゃ" to "ya", "ゅ" to "yu", "ょ" to "yo", "ゎ" to "wa"
    )

    private val digraph = mapOf(
        "きゃ" to "kya", "きゅ" to "kyu", "きょ" to "kyo",
        "しゃ" to "sha", "しゅ" to "shu", "しょ" to "sho",
        "ちゃ" to "cha", "ちゅ" to "chu", "ちょ" to "cho",
        "にゃ" to "nya", "にゅ" to "nyu", "にょ" to "nyo",
        "ひゃ" to "hya", "ひゅ" to "hyu", "ひょ" to "hyo",
        "みゃ" to "mya", "みゅ" to "myu", "みょ" to "myo",
        "りゃ" to "rya", "りゅ" to "ryu", "りょ" to "ryo",
        "ぎゃ" to "gya", "ぎゅ" to "gyu", "ぎょ" to "gyo",
        "じゃ" to "ja", "じゅ" to "ju", "じょ" to "jo",
        "びゃ" to "bya", "びゅ" to "byu", "びょ" to "byo",
        "ぴゃ" to "pya", "ぴゅ" to "pyu", "ぴょ" to "pyo"
    )

    fun toRomaji(text: String): String {
        val out = StringBuilder()
        var sokuon = false
        var i = 0
        val len = text.length
        while (i < len) {
            var ch = text[i]
            if (ch in 'ァ'..'ヶ') ch = (ch.code - 0x60).toChar()
            when {
                ch == 'っ' -> { sokuon = true; i++; continue }
                ch == 'ー' -> {
                    val prev = out.lastOrNull { it in "aeiou" } ?: 'a'
                    if (sokuon) { out.append(prev); sokuon = false } else out.append(prev)
                    i++; continue
                }
            }
            val two = if (i + 1 < len) "" + ch + text[i + 1] else ""
            val syl = when {
                two in digraph -> { i += 2; digraph[two]!! }
                ch == 'ヴ' -> { i++; "vu" }
                else -> { i++; base[ch.toString()] ?: "" }
            }
            if (syl.isEmpty()) continue
            if (sokuon) {
                out.append(if (syl.startsWith("ch")) "t" + syl else syl[0] + syl)
                sokuon = false
            } else out.append(syl)
        }
        return out.toString()
    }
}
