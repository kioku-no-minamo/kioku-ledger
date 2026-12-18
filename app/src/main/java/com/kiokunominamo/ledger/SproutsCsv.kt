package com.kiokunominamo.ledger

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Sprouts 记账 App 的导出格式：
 *   UTF-16LE + BOM、制表符分隔、LF 换行，19 列固定表头，金额形如 "-¥14.9"。
 *
 * 这里只做纯文本转换，不依赖 Android API，方便用 kotlinc 单独跑测试。
 */
object SproutsCsv {

    private val HEADER = arrayOf(
        "Type", "Currency", "Amount", "Currency rate (Relative standard currency)",
        "Project", "Category", "Parent Category", "Account", "Payment account",
        "Account receivable", "Merchant", "Address", "Date time", "Tags", "Author",
        "Note", "Image 1", "Image 2", "Image 3"
    )

    /**
     * Sprouts 把「折扣」导出成 Type=Transfer、Category=Discount 的一行。
     * 它不是转账，而是挂在某笔支出上的折扣金额（只记录、不进分录），所以单独收集。
     */
    data class Discount(
        val amountMinor: Long,
        val date: String,
        val merchant: String,
        val note: String
    )

    /**
     * Sprouts 把「退款」记成一笔**正数的 Expense**（正常支出是负数）。
     * 导入时要把它对接成本库的内置退款凭证，而不是当成一笔新支出。
     */
    data class Refund(
        val amountMinor: Long,
        val date: String,
        val merchant: String,
        val note: String
    )

    /**
     * Sprouts 的转账：「Payment account」（转出）→「Account receivable」（转入），
     * Account 列对转账是空的。导入时映射成本库的转账凭证。
     *
     * [currency] / [rateMicro] 是这一行的原币与汇率快照（老文件为空 / 1.0）；
     * 跨币种转账靠它们走 `Ledger.transferFx`。
     */
    data class TransferRow(
        val amountMinor: Long,
        val date: String,
        /** 转出账户名（Sprouts 原文）。 */
        val from: String,
        /** 转入账户名（Sprouts 原文）。 */
        val to: String,
        val note: String,
        val currency: String = "",
        val rateMicro: Long = MICRO
    )

    data class ParseResult(
        val rows: List<Record>,
        val transfers: List<TransferRow>,
        val total: Int,
        val discounts: List<Discount> = emptyList(),
        val refunds: List<Refund> = emptyList(),
        /** 外币行但缺可用汇率、被跳过的条数（宁可少一条，也不把 $10 记成 ¥10）。 */
        val unrated: Int = 0
    )

    private val TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    fun isoCurrency(symbol: String): String = Currencies.isoOfSymbol(symbol) ?: "CNY"

    // ---------------------------------------------------------------- 导出

    fun write(records: List<Record>, currencySymbol: String): ByteArray {
        val sb = StringBuilder()
        sb.append(HEADER.joinToString("\t")).append('\n')
        val cur = isoCurrency(currencySymbol)
        for (r in records.sortedWith(compareBy({ it.date }, { it.id }))) {
            if (r.deleted) continue
            val sign = if (r.income) "" else "-"
            val amount = sign + currencySymbol + String.format(Locale.US, "%.2f", r.amount)
            val cells = arrayOf(
                if (r.income) "Income" else "Expense",
                cur,
                amount,
                "1.0000",
                "",
                clean(L.cat(r.category)),
                "",
                "",
                "",
                "",
                "",
                "",
                timeText(r),
                "",
                "",
                clean(r.note),
                "",
                "",
                ""
            )
            sb.append(cells.joinToString("\t")).append('\n')
        }
        val body = sb.toString().toByteArray(Charsets.UTF_16LE)
        val out = ByteArray(body.size + 2)
        out[0] = 0xFF.toByte()
        out[1] = 0xFE.toByte()
        System.arraycopy(body, 0, out, 2, body.size)
        return out
    }

    /** 记录 id 是毫秒时间戳，能还原出真实时刻；导入的数据则退回日期 00:00。 */
    private fun timeText(r: Record): String {
        if (r.id > 1_600_000_000_000L) {
            return try {
                Instant.ofEpochMilli(r.id).atZone(ZoneId.systemDefault()).format(TIME_FMT)
            } catch (e: Exception) {
                r.date + " 00:00"
            }
        }
        return r.date + " 00:00"
    }

    private fun clean(s: String): String =
        s.replace("\t", " ").replace("\n", " ").replace("\r", " ").trim()

    // ---------------------------------------------------------------- 导入


    /**
     * 读第三方 Sprouts 文件。
     *
     * [baseIso] 是**当前账本**的本位币：行里的 `Currency` 与它不同时，按 `Currency rate`
     * 把金额折成本位币、并把原币金额与汇率留在 [Record] 上，导入时才会生成外币分录。
     * 老文件没有 `Currency` / `Currency rate` 列时行为完全不变（按本位币理解）。
     */
    fun read(bytes: ByteArray, baseIso: String = BASE_DEFAULT): ParseResult {
        val text = decode(bytes).let { if (it.startsWith("\uFEFF")) it.substring(1) else it }
        val firstLine = text.lineSequence().firstOrNull() ?: return ParseResult(emptyList(), emptyList(), 0)
        val sep = if (firstLine.count { it == '\t' } >= firstLine.count { it == ',' }) '\t' else ','
        val records = Vouchers.splitRecords(text, sep)
        if (records.isEmpty()) return ParseResult(emptyList(), emptyList(), 0)
        val header = records[0].map { it.trim().lowercase(Locale.ROOT) }

        fun idx(vararg names: String): Int {
            for (n in names) {
                val i = header.indexOf(n)
                if (i >= 0) return i
            }
            return -1
        }

        val iType = idx("type")
        val iAmount = idx("amount")
        val iCurrency = idx("currency")
        val iRate = idx("currency rate (relative standard currency)", "currency rate", "rate")
        val iCat = idx("category")
        val iParent = idx("parent category")
        val iDate = idx("date time", "datetime", "date")
        val iNote = idx("note")
        val iMerchant = idx("merchant")
        val iAccount = idx("account", "payment account")
        val iTags = idx("tags")
        val iPay = idx("payment account")
        val iRecv = idx("account receivable")
        val iProject = idx("project")
        if (iAmount < 0) return ParseResult(emptyList(), emptyList(), 0)

        val base = baseIso.trim().uppercase(Locale.ROOT)
        val rows = ArrayList<Record>()
        val discounts = ArrayList<Discount>()
        val refunds = ArrayList<Refund>()
        val transfers = ArrayList<TransferRow>()
        var total = 0
        var unrated = 0

        for (li in 1 until records.size) {
            val cells = records[li]
            val type = cell(cells, iType).lowercase(Locale.ROOT)
            val rawAmount = cell(cells, iAmount)
            val amount = parseAmount(rawAmount)
            if (amount <= 0.0) continue
            total++
            // 行级币种：Currency 可能是 ISO，也可能被写成符号（先认符号再按 ISO 大写）。
            // 与当前本位币不同 => 按这一行的汇率快照折算；缺汇率就整条跳过，不按 1.0 兜底。
            val curRaw = cell(cells, iCurrency)
            val cur = Currencies.isoOfSymbol(curRaw) ?: curRaw.trim().uppercase(Locale.ROOT)
            val rateMicro = rateMicroOf(cell(cells, iRate))
            val foreign = cur.isNotEmpty() && cur != base
            if (foreign && rateMicro <= 0L) {
                unrated++
                continue
            }
            val origMinor = Math.round(amount * 100.0)
            val baseMinor = if (foreign) Ledger.baseOf(origMinor, rateMicro) else origMinor
            // Sprouts 的符号约定：支出为负、收入为正；支出却是正数 => 这笔是退款
            val negative = rawAmount.contains('-')
            val catRaw = cell(cells, iCat).lowercase(Locale.ROOT)
            if (type == "transfer") {
                // Category=Discount 的「转账」其实是折扣金额，挂到对应支出上
                if (catRaw == "discount") {
                    discounts.add(
                        Discount(
                            amountMinor = baseMinor,
                            date = parseDate(cell(cells, iDate)),
                            merchant = cell(cells, iMerchant),
                            note = cell(cells, iNote)
                        )
                    )
                } else {
                    transfers.add(
                        TransferRow(
                            amountMinor = origMinor,
                            date = parseDate(cell(cells, iDate)),
                            from = cell(cells, iPay),
                            to = cell(cells, iRecv),
                            note = cell(cells, iNote),
                            currency = if (foreign) cur else "",
                            rateMicro = if (foreign) rateMicro else MICRO
                        )
                    )
                }
                continue
            }
            if (type == "expense" && !negative) {
                refunds.add(
                    Refund(
                        amountMinor = baseMinor,
                        date = parseDate(cell(cells, iDate)),
                        merchant = cell(cells, iMerchant),
                        note = cell(cells, iNote)
                    )
                )
                continue
            }
            val income = type == "income" ||
                (type.isEmpty() && rawAmount.trim().startsWith("¥") && !rawAmount.contains('-'))
            val catText = cell(cells, iCat)
            val parentText = cell(cells, iParent)
            // 备注只取 Note 列：Merchant 现在是独立维度，不再借它顶替备注
            val noteText = cell(cells, iNote)
            rows.add(
                Record(
                    id = 0L,
                    income = income,
                    // amount 恒为**本位币**（统计 / 去重只认它）；原币金额单独留在 origAmount
                    amount = baseMinor / 100.0,
                    category = mapCategory(catText + " " + parentText, income),
                    note = noteText.trim(),
                    account = cell(cells, iAccount),
                    project = cell(cells, iProject),
                    merchant = cell(cells, iMerchant),
                    tags = cell(cells, iTags),
                    date = parseDate(cell(cells, iDate)),
                    time = parseTime(cell(cells, iDate)),
                    updatedAt = System.currentTimeMillis(),
                    deleted = false,
                    origAmount = if (foreign) amount else 0.0,
                    currency = if (foreign) cur else "",
                    rateMicro = if (foreign) rateMicro else MICRO
                )
            )
        }
        return ParseResult(rows, transfers, total, discounts, refunds, unrated)
    }

    /** `Currency rate` 列 → micro；缺列 / 认不出来返回 0（调用方据此跳过外币行）。 */
    private fun rateMicroOf(raw: String): Long {
        val v = raw.trim().replace(",", "").toDoubleOrNull() ?: return 0L
        return if (v > 0.0) Math.round(v * 1_000_000.0) else 0L
    }

    private fun cell(cells: List<String>, i: Int): String =
        if (i >= 0 && i < cells.size) cells[i].trim().trim('"') else ""

    private fun decode(bytes: ByteArray): String {
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        return String(bytes, Charsets.UTF_8)
    }

    /** 实现搬到了 Vouchers（那边不依赖 Record，能在 JVM 单测里跑）。 */
    fun parseAmount(s: String): Double = Vouchers.parseAmount(s)

    fun parseDate(s: String): String = Vouchers.parseDate(s)

    /** 从 "2026-11-28 18:18" 取 HH:mm；没有时间部分返回空串。 */
    fun parseTime(s: String): String = Vouchers.parseTime(s)

    // ---------------------------------------------------------------- 分类映射

    private val RULES: List<Pair<String, List<String>>> = listOf(
        "salary" to listOf("工资", "薪水", "salary", "wage", "payroll"),
        "bonus" to listOf("奖金", "红包", "bonus", "gift"),
        "invest" to listOf("理财", "利息", "收益", "分红", "基金", "股票", "invest", "interest", "dividend"),
        "food" to listOf(
            "餐", "饭", "吃", "食", "饮料", "奶茶", "咖啡", "夜宵", "早餐", "午餐", "晚餐",
            "外卖", "零食", "水果", "菜", "food", "dining", "meal", "drink", "coffee", "lunch",
            "dinner", "breakfast", "snack", "grocery"
        ),
        "transport" to listOf(
            "交通", "地铁", "公交", "打车", "出租", "高铁", "火车", "机票", "加油", "停车", "滴滴",
            "网约车", "单车", "骑行", "共享", "过路费",
            "transport", "taxi", "bus", "metro", "subway", "train", "fuel", "parking", "flight", "bike"
        ),
        "shopping" to listOf(
            "购物", "日用", "超市", "淘宝", "京东", "拼多多", "数码", "衣服", "鞋", "化妆",
            "shopping", "shop", "store", "clothes", "digital"
        ),
        "fun" to listOf(
            "娱乐", "游戏", "电影", "唱歌", "旅游", "门票", "fun", "game", "movie", "travel", "trip"
        ),
        "home" to listOf(
            "居家", "房租", "水电", "燃气", "物业", "家居", "家具", "home", "rent", "utilities", "furniture"
        ),
        "health" to listOf(
            "健康", "药", "医院", "医疗", "体检", "健身", "health", "medical", "hospital", "pharmacy", "gym"
        ),
        "edu" to listOf(
            "学习", "书", "课程", "培训", "教育", "文具", "edu", "book", "course", "school", "tuition"
        ),
        "other_in" to listOf("其他收入", "other income")
    )

    /** 把外部 CSV 里的分类文本映射到内部 key；认不出来就归 other / other_in。 */
    fun mapCategory(text: String, income: Boolean): String {
        val t = text.lowercase(Locale.ROOT)
        val incomeKeys = setOf("salary", "bonus", "invest", "other_in")
        for ((key, words) in RULES) {
            if (income != incomeKeys.contains(key)) continue
            for (w in words) {
                if (t.contains(w.lowercase(Locale.ROOT))) return key
            }
        }
        return if (income) "other_in" else "other"
    }
}
