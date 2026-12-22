package com.kiokunominamo.ledger

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 按**凭证**口径的 CSV（在 Sprouts 19 列之后追加 `Entry ID`）：
 * 两腿凭证 1 行、多腿凭证 N−1 行，同一张凭证的行共用一个 Entry ID；
 * 回导按 Entry ID 合并，重复导入幂等。
 *
 * **导出侧按 Sprouts 的约定写**，这样文件能直接被 Sprouts 读回：
 * - 转账：`Type=Transfer`，`Payment account` 转出、`Account receivable` 转入，`Account` 留空
 * - 折扣：额外一行 `Type=Transfer` + `Category=Discount`（金额 = 折扣额），不参与分录
 * - 退款：`Type=Expense` 且金额为**正数**（正常支出为负）
 *
 * 纯字符串/纯逻辑，不依赖 Android——`tools/LedgerTest.kt` 直接跑断言。
 * 账户与科目的**显示名**由调用方给（`label`），所以这里也不依赖 `L`。
 */
data class VoucherRow(
    /** expense / income / transfer */
    val type: String,
    /**
     * 这一行的金额（分，带符号）：支出行为负、收入行为正、transfer 为转入金额正。
     *
     * **口径跟 `Currency` 走**：外币行这里是原币，本币行这里是本位币。
     * 折成本位币的数在 [baseMinor] 里（导出时两个都写，回导就不必反算）。
     */
    val amountMinor: Long,
    /** 科目显示名（transfer 为空；折扣行为 `Discount`）。 */
    val category: String,
    /** 这条腿的账户显示名（转账行为空，见 [receivable]）。 */
    val account: String,
    /** transfer 的转出账户显示名。 */
    val payAccount: String,
    val date: String,
    val note: String,
    val entryId: Long,
    /** 项目显示名（来自科目腿；转账/期初为空）。 */
    val project: String = "",
    /** 商户显示名（同上）。 */
    val merchant: String = "",
    /** 标签名列表（挂在整张凭证上）。 */
    val tags: List<String> = emptyList(),
    /** transfer 的**转入**账户（Sprouts 的 `Account receivable` 列）。 */
    val receivable: String = "",
    /** 这一行是折扣标记（`Type=Transfer` + `Category=Discount`），不是转账凭证。 */
    val discount: Boolean = false,
    /**
     * 时刻 HH:mm（凭证级，各腿共用）。
     * 空 = 文件里没带时刻：老导出（3.10 及以前）一律写 `00:00`，回读时按「没有时刻」处理。
     */
    val time: String = "",
    /**
     * 这一行的币种（ISO 大写）。**空串 = 本位币**（3.27 及以前的文件没有这一列）。
     *
     * 外币行有三个数要一起才说得清：`Amount` 是原币、`Currency rate` 是原币对本位币、
     * `Currency` 是哪个币。少了任何两个，回导之后就只能当人民币记。
     */
    val currency: String = "",
    /** 1 单位 [currency] = rate/1e6 单位本位币（记账那一刻的快照）。 */
    val rateMicro: Long = MICRO,
    /**
     * 文件 `Base amount` 列：这一行折成**本位币**的金额（分，带符号）。0 = 文件里没有这一列。
     *
     * 有这个数时回导直接用它，不再 `orig × rate` 反算——两者会差一分（见 [BASE_AMOUNT_HEADER]）。
     */
    val baseMinor: Long = 0L,
    /**
     * 文件**导出时**的本位币（ISO）。空串 = 老文件，没有这一列（按当前本位币理解）。
     *
     * 切过本位币之后，同一个 `Base amount` 可能来自 USD 账也可能来自 CNY 账：
     * 不看这一列就会把 −$5,212 当成 −¥5,212 记进来。
     */
    val baseCurrency: String = ""
)

object Vouchers {

    const val ENTRY_ID_HEADER = "Entry ID"

    /**
     * 追加的最后一列：这一行的**本位币**金额（分，带符号）。
     *
     * 为什么不能只靠 `Amount × rate` 反算：重标历史时残差会补到某条腿上，
     * 那一条的 `amount` 与 `baseOf(orig, rate)` 会差 1 分；只写原币三项的话，
     * 回导时反算出来的数跟库里差一分，一次导出导入就把账改了。
     * Sprouts 读文件按列名取列，多一列在末尾它不认也不碍事（`Entry ID` 同理）。
     */
    const val BASE_AMOUNT_HEADER = "Base amount"

    /**
     * 最后一列：这份文件用的是哪个本位币（ISO）。
     *
     * `Base amount` 是**文件本位币**的金额，切过本位币之后必须知道它属于哪个账；
     * 老文件没有这一列 → 按当前本位币理解（和以前一样）。
     */
    const val BASE_CURRENCY_HEADER = "Base currency"

    /** Sprouts 表达折扣的方式：`Type=Transfer` 且 `Category=Discount`。 */
    const val DISCOUNT_CATEGORY = "Discount"

    /** 标签列的分隔符：既不会出现在标签名里，也不和制表符/逗号打架。 */
    const val TAG_SEP = ";"

    private val HEADER = arrayOf(
        "Type", "Currency", "Amount", "Currency rate (Relative standard currency)",
        "Project", "Category", "Parent Category", "Account", "Payment account",
        "Account receivable", "Merchant", "Address", "Date time", "Tags", "Author",
        "Note", "Image 1", "Image 2", "Image 3", ENTRY_ID_HEADER, BASE_AMOUNT_HEADER,
        BASE_CURRENCY_HEADER
    )

    private val TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    // ---------------------------------------------------------------- 导出

    /**
     * 一条腿的外币信息（币种 / 原币分 / 汇率快照）；本币腿返回 null。
     *
     * `postings.origCurrency` 空着就是「跟凭证本位币一样」，这种腿的 orig 与 amount 恒等，
     * 写进 CSV 只是噪音。
     */
    private fun fxOf(p: Posting, base: String): Triple<String, Long, Long>? {
        val cur = p.origCurrency.trim().uppercase(Locale.ROOT)
        if (cur.isEmpty()) return null
        if (base.isNotEmpty() && cur == base.trim().uppercase(Locale.ROOT)) return null
        return Triple(cur, p.origMinor, p.rateMicro)
    }

    /** 一条凭证 → N−1 行。转账/期初（没有费用/收入腿）走 transfer 分支。 */
    fun rowsOf(
        e: Entry,
        accounts: Map<Long, Account>,
        label: (Account) -> String,
        projects: Map<Long, String> = emptyMap(),
        merchants: Map<Long, String> = emptyMap(),
        tags: List<String> = emptyList(),
        /** 当前本位币（ISO）。给了才会把外币腿的币种/汇率写进文件；空 = 一律按本位币写。 */
        base: String = ""
    ): List<VoucherRow> {
        val subject = e.postings.firstOrNull { accounts[it.accountId]?.isExpenseSide == true }
        if (subject != null) {
            val cat = accounts[subject.accountId] ?: return emptyList()
            val income = cat.type == AccType.INCOME
            val note = e.memo
            val rows = e.postings.filter { it !== subject }.mapNotNull { leg ->
                val acc = accounts[leg.accountId] ?: return@mapNotNull null
                val fx = fxOf(leg, base)
                // CSV 的 Amount 是付款 / 收款账户视角：支出为负、收入为正。
                // 信用卡是信用方向记账（刷卡增加欠款），所以要乘账户 balanceSign 换成经济方向。
                val economicSign = acc.balanceSign
                VoucherRow(
                    type = if (income) "income" else "expense",
                    amountMinor = (fx?.second ?: leg.amountMinor) * economicSign,
                    baseMinor = leg.amountMinor * economicSign,
                    category = label(cat),
                    account = label(acc),
                    payAccount = "",
                    date = e.date,
                    note = note,
                    entryId = e.id,
                    project = subject.projectId?.let { projects[it] } ?: "",
                    merchant = subject.merchantId?.let { merchants[it] } ?: "",
                    tags = tags,
                    time = e.timeMin,
                    currency = fx?.first ?: "",
                    rateMicro = fx?.third ?: MICRO
                )
            }
            // 折扣：Sprouts 用一行「Type=Transfer + Category=Discount」表达，不是转账。
            // 金额与商户/日期都带上，Sprouts 才能把它挂回那笔支出。
            if (e.discountMinor > 0L && rows.isNotEmpty()) {
                return rows + VoucherRow(
                    type = "transfer",
                    amountMinor = e.discountMinor,
                    category = DISCOUNT_CATEGORY,
                    account = "",
                    payAccount = rows.first().account,
                    date = e.date,
                    note = e.discountNote,
                    entryId = e.id,
                    merchant = rows.first().merchant,
                    discount = true,
                    time = e.timeMin
                )
            }
            return rows
        }
        // 转账 / 期初：Sprouts 对转账不填 Account，把转入账户放 Account receivable
        if (e.postings.size < 2) return emptyList()
        // 原始 posting 是各账户正常方向；先换成统一的经济方向（入账为正、出账为负），
        // 否则「资产 → 负债信用卡」两条原始金额都为负，会误判成没有转入账户。
        fun economicMinor(p: Posting): Long =
            p.amountMinor * (accounts[p.accountId]?.balanceSign ?: 1L)
        val from = e.postings.firstOrNull { economicMinor(it) < 0L } ?: return emptyList()
        val to = e.postings.firstOrNull { economicMinor(it) > 0L } ?: return emptyList()
        val fromAcc = accounts[from.accountId] ?: return emptyList()
        val toAcc = accounts[to.accountId] ?: return emptyList()
        // 跨币种转账只有一条腿带原币（`Ledger.transferFx` 把原币记在币种不同的那一侧），
        // 单行也只能表达一个币种，所以取「带原币的那条腿」。
        val fx = listOf(from, to).firstNotNullOfOrNull { fxOf(it, base) }
        return listOf(
            VoucherRow(
                type = "transfer",
                amountMinor = fx?.second?.let { Math.abs(it) } ?: economicMinor(to),
                baseMinor = economicMinor(to),
                category = "",
                account = "",
                payAccount = label(fromAcc),
                receivable = label(toAcc),
                date = e.date,
                note = e.memo,
                entryId = e.id,
                time = e.timeMin,
                currency = fx?.first ?: "",
                rateMicro = fx?.third ?: MICRO
            )
        )
    }

    /**
     * CSV 单元格转义：含制表符/换行/引号时用双引号包起来，内部引号翻倍。
     * 不转义的话，多行备注一导出就会把后续列顶歪。
     */
    internal fun esc(v: String): String =
        if (v.any { it == '\t' || it == '\n' || it == '\r' || it == '"' }) {
            "\"" + v.replace("\"", "\"\"") + "\""
        } else {
            v
        }
    /**
     * `Date time` 列：凭证带了时刻（`entries.time_min`）就写分钟，没带的老数据仍写 `00:00`。
     * 这一列是 Sprouts 唯一能表达时刻的地方，写死 `00:00` 会让「导入时保留的分钟」在导出时丢掉。
     */
    private fun dateTimeText(r: VoucherRow): String =
        r.date + " " + r.time.ifEmpty { "00:00" }

    /**
     * 文件里的时刻 → `entries.time_min`。`00:00` 当作「没带时刻」：
     * 3.10 及以前的导出把这一列写死成 `00:00`，那是占位符而不是真实的午夜。
     */
    private fun timeOf(r: VoucherRow): String = if (r.time == "00:00") "" else r.time

    fun write(rows: List<VoucherRow>, currencySymbol: String, currencyCode: String): ByteArray {
        val sb = StringBuilder()
        sb.append(HEADER.joinToString("\t")).append('\n')
        for (r in rows.sortedWith(compareBy({ it.date }, { it.entryId }))) {
            // 外币行：Amount 写**原币**、Currency 写那个币、Currency rate 写这一笔的汇率快照。
            // 只写本位币金额的话，导出的文件再导回来，一笔 10 美元的账就变成一笔人民币账。
            val foreign = r.currency.isNotEmpty() &&
                !r.currency.equals(currencyCode, ignoreCase = true)
            val code = if (foreign) r.currency else currencyCode
            val sign = if (r.amountMinor < 0) "-" else ""
            val amount = sign + (if (foreign) Currencies.symbol(code) else currencySymbol) +
                String.format(Locale.US, "%.2f", Math.abs(r.amountMinor) / 100.0)
            val cells = arrayOf(
                r.type.replaceFirstChar { it.uppercase() },
                code,
                amount,
                if (foreign) rateText(r.rateMicro) else "1.0000",
                clean(r.project),
                clean(r.category),
                "",
                clean(r.account),
                clean(r.payAccount),
                clean(r.receivable),   // Sprouts 的转账把转入账户放这一列
                clean(r.merchant),
                "",
                dateTimeText(r),
                clean(r.tags.joinToString(TAG_SEP)),
                "",
                esc(r.note),   // 备注保留换行（含换行时 esc 会加引号）
                "",
                "",
                "",
                r.entryId.toString(),
                baseText(if (r.baseMinor != 0L) r.baseMinor else r.amountMinor),
                currencyCode
            )
            sb.append(cells.joinToString("\t") { esc(it) }).append('\n')
        }
        return encodeUtf16Le(sb.toString())
    }

    // ---------------------------------------------------------------- 导入

    /**
     * 读一行一条的 VoucherRow；文件里没有 `Entry ID` 列时返回 null（交给旧格式解析）。
     *
     * 必须用 [splitRecords] 切记录：多行备注是带引号的，按 `\n` 硬切会把一条记录拆成
     * 好几行、后面的列全部错位（真实账本里就有「AstrillVPN…」这种三行备注）。
     */
    fun read(bytes: ByteArray): List<VoucherRow>? {
        val text = decode(bytes).replace("\r\n", "\n").replace('\r', '\n')
        val firstLine = text.lineSequence().firstOrNull() ?: return null
        val sep = if (firstLine.count { it == '\t' } >= firstLine.count { it == ',' }) '\t' else ','
        val records = splitRecords(text, sep)
        if (records.size < 2) return null
        val header = records[0].map { it.trim().lowercase(Locale.ROOT) }
        fun idx(vararg names: String): Int {
            for (n in names) {
                val i = header.indexOf(n)
                if (i >= 0) return i
            }
            return -1
        }
        val iId = idx(ENTRY_ID_HEADER.lowercase(Locale.ROOT))
        if (iId < 0) return null
        val iType = idx("type")
        val iAmount = idx("amount")
        val iCat = idx("category")
        val iAcc = idx("account")
        val iPay = idx("payment account")
        val iRecv = idx("account receivable")
        val iDate = idx("date time", "datetime", "date")
        val iNote = idx("note")
        val iProject = idx("project")
        val iMerchant = idx("merchant")
        val iTags = idx("tags")
        // 汇率列的标题是 Sprouts 的长名字，前缀匹配就够（"Currency rate (Relative standard currency)"）
        val iCur = idx("currency")
        val iBase = idx(BASE_AMOUNT_HEADER.lowercase(Locale.ROOT))
        val iBaseCur = idx(BASE_CURRENCY_HEADER.lowercase(Locale.ROOT))
        val iRate = header.indexOfFirst { it.startsWith("currency rate") }
            .let { if (it >= 0) it else idx("rate") }
        val out = ArrayList<VoucherRow>()
        for (li in 1 until records.size) {
            val cells = records[li]
            fun cell(i: Int): String = if (i >= 0 && i < cells.size) cells[i].trim().trim('"') else ""
            val id = cell(iId).toLongOrNull() ?: continue
            if (id == 0L) continue
            val type = cell(iType).lowercase(Locale.ROOT).ifEmpty { "expense" }
            val raw = cell(iAmount)
            val value = parseAmount(raw)
            if (value <= 0.0) continue
            val minor = Math.round(value * 100.0)
            val signed = if (raw.contains('-')) -minor else minor
            val category = cell(iCat)
            out.add(
                VoucherRow(
                    type = type,
                    amountMinor = if (type == "transfer") minor else signed,
                    category = category,
                    account = cell(iAcc),
                    payAccount = cell(iPay),
                    receivable = cell(iRecv),
                    date = parseDate(cell(iDate)),
                    time = parseTime(cell(iDate)),
                    note = cell(iNote),
                    entryId = id,
                    project = cell(iProject),
                    merchant = cell(iMerchant),
                    tags = cell(iTags).split(TAG_SEP, ",")
                        .map { it.trim().trimStart('#') }
                        .filter { it.isNotEmpty() },
                    currency = cell(iCur).uppercase(Locale.ROOT),
                    rateMicro = parseRate(cell(iRate)),
                    baseMinor = parseSignedMinor(cell(iBase)),
                    baseCurrency = cell(iBaseCur).uppercase(Locale.ROOT),
                    // Sprouts 的折扣标记：Type=Transfer + Category=Discount
                    discount = type == "transfer" &&
                        category.equals(DISCOUNT_CATEGORY, ignoreCase = true)
                )
            )
        }
        return out
    }

    /**
     * 显示名 → 候选账户。**一个显示名可能对应多个账户**：本库里就有两个「其他」——
     * 一个是支出科目（`legacy_key=other`），一个是收入科目（`other_in`）。
     * 回读时按凭证的 `Type` 挑类型对的那个，不能只存一个。
     */
    fun accountIndex(
        accounts: Collection<Account>,
        label: (Account) -> String = { it.name }
    ): Map<String, List<Account>> {
        val out = HashMap<String, MutableList<Account>>()
        fun add(key: String, a: Account) {
            if (key.isEmpty()) return
            val list = out.getOrPut(key) { ArrayList() }
            if (list.none { it.id == a.id }) list.add(a)
        }
        for (a in accounts) {
            add(a.name, a)
            add(label(a), a)
        }
        return out
    }

    /** 按名字取账户；给了 [type] 就优先取该类型的（同名歧义时靠它定夺）。 */
    private fun pick(
        index: Map<String, List<Account>>,
        name: String,
        type: AccType?
    ): Account? {
        val list = index[name] ?: return null
        if (type == null) return list.firstOrNull()
        return list.firstOrNull { it.type == type } ?: list.firstOrNull()
    }

    /**
     * 同一 Entry ID 的若干行 → 一条凭证。账户名解析不了就返回 null（跳过该凭证）。
     * [index] 是 [accountIndex] 建出来的「显示名 → 候选账户」，调用方负责把当前语言的名字都放进去。
     *
     * 折扣行与金额行共用一个 Entry ID：折扣行不参与分录，只在凭证上还原
     * `discountMinor` / `discountNote`。
     */
    fun entryOf(
        rows: List<VoucherRow>,
        index: Map<String, List<Account>>,
        projectIds: Map<String, Long> = emptyMap(),
        merchantIds: Map<String, Long> = emptyMap(),
        /** 当前本位币：文件里的 `Currency` 等于它就是本币行，否则按这一行的汇率折回来。 */
        base: String = BASE_DEFAULT,
        /**
         * 当前汇率表（`rates`）。只在「文件本位币 ≠ 当前本位币」时用到：
         * 文件里的 `Base amount` 属于**文件**本位币，要用它折成当前本位币。
         */
        rates: Map<String, Long> = emptyMap()
    ): Entry? {
        if (rows.isEmpty()) return null
        // 文件本位币与当前本位币不同：先把每行的「文件本位币金额」折成当前本位币。
        // 缺汇率就整条跳过（不按 1.0 兜底，否则会把 −$5,212 记成 −¥5,212）。
        val rebased = ArrayList<VoucherRow>(rows.size)
        for (r in rows) {
            val fb = r.baseCurrency
            if (fb.isEmpty() || fb.equals(base, ignoreCase = true)) {
                rebased.add(r)
                continue
            }
            val fileBaseAmount = when {
                r.baseMinor != 0L -> r.baseMinor
                currencyOf(r, base).isNotEmpty() -> Ledger.baseOf(r.amountMinor, rateOf(r))
                else -> r.amountMinor
            }
            val converted = Ledger.convert(fileBaseAmount, fb, base, rates) ?: return null
            // 行本身就是「文件本位币」的（Currency 为空）：金额也要换成本位币，
            // 否则 baseOfRow 会先取 amountMinor，把这次折算整个跳过
            val foreignRow = currencyOf(r, base).isNotEmpty()
            val effRate = if (foreignRow && r.amountMinor != 0L) {
                Math.round(Math.abs(converted).toDouble() * MICRO / Math.abs(r.amountMinor).toDouble())
            } else {
                MICRO
            }
            rebased.add(
                r.copy(
                    baseMinor = converted,
                    amountMinor = if (foreignRow) r.amountMinor else converted,
                    rateMicro = effRate,
                    baseCurrency = base
                )
            )
        }
        val discountRow = rebased.firstOrNull { it.discount }
        val legs = if (discountRow == null) rebased else rebased.filterNot { it.discount }
        if (legs.isEmpty()) return null
        val first = legs.first()
        val date = first.date
        val note = first.note
        if (first.type == "transfer") {
            // 老文件把转入账户写在 Account；新文件（Sprouts 口径）写在 Account receivable
            val to = pick(index, first.receivable.ifEmpty { first.account }, null) ?: return null
            val from = pick(index, first.payAccount, null) ?: return null
            val baseMinor = baseOfRow(first, base)
            var toLeg = Posting(to.id, baseMinor * to.balanceSign)
            var fromLeg = Posting(from.id, -baseMinor * from.balanceSign)
            // 跨币种转账：原币记在币种不同的那一侧（与 Ledger.transferFx 的口径一致）
            val cur = currencyOf(first, base)
            if (cur.isNotEmpty()) {
                val orig = Math.abs(first.amountMinor)
                val rate = rateOf(first)
                if (from.currency.equals(cur, ignoreCase = true)) {
                    fromLeg = fromLeg.copy(
                        origMinor = -orig * from.balanceSign,
                        origCurrency = cur, rateMicro = rate
                    )
                } else if (to.currency.equals(cur, ignoreCase = true)) {
                    toLeg = toLeg.copy(
                        origMinor = orig * to.balanceSign,
                        origCurrency = cur, rateMicro = rate
                    )
                }
            }
            return Entry(
                id = first.entryId, date = date, memo = note,
                baseCurrency = base, timeMin = timeOf(first),
                postings = listOf(toLeg, fromLeg)
            )
        }
        val income = first.type == "income"
        // 科目名可能与另一类的科目重名（支出「其他」vs 收入「其他」），按 Type 定类型
        val cat = pick(index, first.category, if (income) AccType.INCOME else AccType.EXPENSE)
            ?: return null
        // 支出：科目腿 = −Σ(Payer)；收入：科目腿 = Σ(收款腿)
        // 外币行的 Amount 是原币，先按这一行自己的汇率折成本位币，再求和
        val resolved = ArrayList<Pair<VoucherRow, Account>>()
        for (r in legs) {
            val a = pick(index, r.account, null) ?: return null
            resolved.add(r to a)
        }
        val sum = resolved.sumOf { (r, _) -> baseOfRow(r, base) }
        val subjectAmount = if (income) sum else -sum
        if (subjectAmount == 0L) return null
        val postings = ArrayList<Posting>()
        // 维度挂在科目腿上（与 Ledger.expense/income 的口径一致）
        postings.add(
            Posting(
                cat.id, subjectAmount,
                projectId = projectIds[first.project]?.takeIf { it != 0L },
                merchantId = merchantIds[first.merchant]?.takeIf { it != 0L }
            )
        )
        for ((r, a) in resolved) postings.add(postingOf(r, a, base))
        return Entry(
            id = first.entryId, date = date, memo = note,
            discountMinor = discountRow?.amountMinor ?: 0L,
            discountNote = discountRow?.note ?: "",
            baseCurrency = base,
            timeMin = timeOf(first),
            postings = postings
        )
    }

    /** 行的币种（大写 ISO）；空串 = 本位币行。 */
    private fun currencyOf(r: VoucherRow, base: String): String {
        val cur = r.currency.trim().uppercase(Locale.ROOT)
        if (cur.isEmpty()) return ""
        return if (cur == base.trim().uppercase(Locale.ROOT)) "" else cur
    }

    private fun rateOf(r: VoucherRow): Long = if (r.rateMicro > 0L) r.rateMicro else MICRO

    /** 这一行的金额换成本位币（分）。本币行原样返回。 */
    private fun baseOfRow(r: VoucherRow, base: String): Long {
        if (currencyOf(r, base).isEmpty()) return r.amountMinor
        // 文件里直接写了本位币金额（3.29 起的导出），用它：orig × rate 会差一分
        if (r.baseMinor != 0L) return r.baseMinor
        return Ledger.baseOf(r.amountMinor, rateOf(r))
    }

    /** CSV 行 → 分录。外币行把原币金额与汇率快照一起留在分录上，导出时才能写回去。 */
    private fun postingOf(r: VoucherRow, a: Account, base: String): Posting {
        val cur = currencyOf(r, base)
        val raw = r.amountMinor * a.balanceSign
        return if (cur.isEmpty()) {
            Posting(a.id, raw)
        } else {
            Posting(
                a.id, baseOfRow(r, base) * a.balanceSign,
                origMinor = raw, origCurrency = cur, rateMicro = rateOf(r)
            )
        }
    }

    /** 按 Entry ID 分组，保持行序。 */
    fun groupByEntry(rows: List<VoucherRow>): List<List<VoucherRow>> =
        rows.groupBy { it.entryId }.values.toList()

    // ---------------------------------------------------------------- 文本

    private fun clean(s: String): String =
        s.replace("\t", " ").replace("\n", " ").replace("\r", " ").trim()

    /**
     * 汇率写盘：最多 6 位小数、末尾 0 去掉（`6.6805` / `0.04755` / `1`）。
     *
     * 不用固定的 `%.4f`：汇率内部是 micro（6 位），手工填 0.04755 写成 0.0476
     * 回导后本位币金额就会差几分，凭证也就不平了。6 位能覆盖 micro 的全部精度。
     */
    internal fun rateText(micro: Long): String {
        val v = if (micro <= 0L) 1.0 else micro / 1_000_000.0
        val s = String.format(Locale.US, "%.6f", v)
        val dot = s.indexOf('.')
        if (dot < 0) return s
        val frac = s.substring(dot + 1).trimEnd('0')
        return if (frac.isEmpty()) s.substring(0, dot) else s.substring(0, dot) + "." + frac
    }

    /** `Base amount` 列：带符号的两位小数，纯数字（不带币种符号，回导只按数值用）。 */
    internal fun baseText(minor: Long): String =
        String.format(Locale.US, "%.2f", minor / 100.0)

    /** `Base amount` 列 → 分。缺列 / 认不出来返回 0（表示「文件里没有」）。 */
    internal fun parseSignedMinor(raw: String): Long {
        val t = raw.trim()
        if (t.isEmpty()) return 0L
        val negative = t.startsWith("-")
        val digits = t.filter { it.isDigit() || it == '.' }
        val v = digits.toDoubleOrNull() ?: return 0L
        val minor = Math.round(v * 100.0)
        return if (negative) -minor else minor
    }

    /** 汇率列 → micro。缺列 / 认不出来按 1.0（老文件本来就没有这一列）。 */
    internal fun parseRate(raw: String): Long {
        val v = raw.trim().replace(",", "").toDoubleOrNull() ?: return MICRO
        return if (v > 0.0) Math.round(v * 1_000_000.0) else MICRO
    }

    private fun encodeUtf16Le(text: String): ByteArray {
        val body = text.toByteArray(Charsets.UTF_16LE)
        val out = ByteArray(body.size + 2)
        out[0] = 0xFF.toByte()
        out[1] = 0xFE.toByte()
        System.arraycopy(body, 0, out, 2, body.size)
        return out
    }

    private fun decode(bytes: ByteArray): String {
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        return String(bytes, Charsets.UTF_8)
    }

    /** 供导出文件名使用（yyyy-MM-dd）。 */
    fun today(): String = LocalDate.now().toString()

    // ---------------------------------------------------------------- 小工具
    // 放在这里而不是 SproutsCsv：SproutsCsv 依赖 Record（org.json），
    // 这两个纯函数要能在 JVM 单测里直接跑。

    /** "-¥14.9" / "¥24" / "1,234.50" → 绝对值 */

    /**
     * 按分隔符切记录，**引号内的换行与分隔符不算边界**（RFC4180 的简化版）。
     *
     * 之前是整段按 `\n` 切成行、再按分隔符切单元格，于是多行备注（Sprouts 会把含换行的
     * 字段用引号包起来）会被拆成好几条假记录，后面的列全部错位。
     */
    /** RFC4180 简化版：引号内的换行与分隔符不算边界。 */
    fun splitRecords(text: String, sep: Char): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var cells = ArrayList<String>()
        val cur = StringBuilder()
        var quoted = false
        var i = 0
        fun flushCell() {
            cells.add(cur.toString())
            cur.setLength(0)
        }
        fun flushRow() {
            flushCell()
            rows.add(cells)
            cells = ArrayList()
        }
        while (i < text.length) {
            val ch = text[i]
            when {
                // 引号："" 转义成 "，收尾时退出引号态
                ch == '"' -> {
                    if (quoted && i + 1 < text.length && text[i + 1] == '"') {
                        cur.append('"')
                        i++
                    } else {
                        quoted = !quoted
                    }
                }
                quoted -> cur.append(ch)
                ch == sep -> flushCell()
                ch == '\r' -> {
                    // \r\n 与单独的 \r 都当换行；吃掉后面的 \n 之后**仍要收行**
                    if (i + 1 < text.length && text[i + 1] == '\n') i++
                    flushRow()
                }
                ch == '\n' -> flushRow()
                else -> cur.append(ch)
            }
            i++
        }
        if (cur.isNotEmpty() || cells.isNotEmpty()) flushRow()
        return rows.filter { row -> row.any { it.isNotBlank() } }
    }

    /** Sprouts 的 Tags 列 → 标签名列表：空格、逗号、分号、竖线都算分隔符，去空去重。 */
    fun splitTags(raw: String): List<String> =
        raw.split(' ', ',', ';', '|', '\t', '，', '；')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    /**
     * Sprouts 的账户名 → 记账本里的账户名；认不出来返回 null（由调用方决定兜底）。
     *
     * Sprouts 里是英文/拼音写法（Cash、WeChat、Yu 'E Bao、ICBC…），我们库里是中文名。
     */
    /**
     * Sprouts 的账户名 → 本库账户名。
     *
     * 钱包类合并到内置账户（现金 / 微信 / 支付宝）；
     * **银行卡保留原始卡名**（ICBC、CCB、ICBC Visa Renminbi…），每张卡一个独立资产账户，
     * 这样转账才能表达「从哪张卡转到哪张卡」。导入时账户不存在会自动创建。
     *
     * `Home`（放在家里的现金）与 `Lend`（借出去的钱）同样保留原名、各建一个资产账户：
     * 以前这两个认不出来，Home 的支出会静默回落到「现金」、Lend 的转账被跳过。
     */
    fun mapSproutsAccount(raw: String): String? {
        val s = raw.trim().lowercase(java.util.Locale.ROOT).replace("'", "").replace(" ", "")
        if (s.isEmpty()) return null
        return when {
            s == "cash" || s.contains("现金") -> "现金"
            s.contains("wechat") || s.contains("微信") -> "微信"
            s.contains("alipay") || s.contains("支付宝") || s.contains("yuebao") || s.contains("余额宝") -> "支付宝"
            s.contains("icbc") || s.contains("ccb") || s.contains("boc") ||
                s.contains("abc") || s.contains("cmb") -> raw.trim()
            s.contains("bank") || s.contains("银行卡") -> "银行卡"
            // Sprouts 自带的两个非银行卡账户：家里的现金 / 借出去的钱。都当资产账户，保留原名
            s == "home" || s.contains("家里") -> raw.trim()
            s == "lend" || s.startsWith("lent") || s.contains("借出") -> raw.trim()
            else -> null
        }
    }

    fun parseAmount(s: String): Double {
        val sb = StringBuilder()
        var dot = false
        for (ch in s) {
            when {
                ch.isDigit() -> sb.append(ch)
                ch == '.' && !dot -> {
                    sb.append(ch)
                    dot = true
                }
            }
        }
        return sb.toString().toDoubleOrNull() ?: 0.0
    }

    /** 从 "2026-11-28 18:18"（或 ISO 的 T 分隔）取 HH:mm；没有时间部分返回空串。 */
    fun parseTime(s: String): String {
        val t = s.trim()
        val m = Regex("(?:^|[ T])(\\d{1,2}):(\\d{2})").find(t) ?: return ""
        val h = m.groupValues[1].toIntOrNull() ?: return ""
        val mi = m.groupValues[2].toIntOrNull() ?: return ""
        if (h !in 0..23 || mi !in 0..59) return ""
        return String.format(java.util.Locale.US, "%02d:%02d", h, mi)
    }

    fun parseDate(s: String): String {
        val t = s.trim()
        if (t.length >= 10) {
            val head = t.substring(0, 10).replace('/', '-')
            try {
                return LocalDate.parse(head).toString()
            } catch (e: Exception) {
            }
        }
        return LocalDate.now().toString()
    }
}
