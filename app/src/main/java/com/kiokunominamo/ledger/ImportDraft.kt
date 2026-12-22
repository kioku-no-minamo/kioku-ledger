package com.kiokunominamo.ledger

import java.security.MessageDigest
import java.util.Locale

/** 外部来源（Kioku 自己的 ZIP 包走 KiokuBundle / KiokuImport，不走这里）。 */
enum class ImportSource { SPROUTS, ALIPAY, WECHAT }

enum class ImportKind { EXPENSE, INCOME, TRANSFER, REFUND }

/** 账户选项：`id:<账户id>` 是已有账户；`new:<n>` 是本次导入新建（映射页可改类型 / 币种 / 分组）。 */
data class ImportAccountOption(
    val key: String,
    val label: String,
    val existingId: Long? = null,
    val type: AccType = AccType.ASSET,
    val groupKey: String = "",
    val currency: String = BASE_DEFAULT,
    val channel: String = "",
    val rateMicro: Long = MICRO,
    val archived: Boolean = false,
    val source: Boolean = false,
    val raw: String = "",
    val count: Int = 0
)

/** 来源账户原文 → 当前目标账户（可被映射页 / 批量修改改掉）。 */
data class ImportAccountBinding(
    val raw: String,
    val targetKey: String,
    val count: Int
)

data class ImportCategoryOption(
    val key: String,
    val label: String,
    val existingId: Long? = null,
    val income: Boolean = false,
    val isGroup: Boolean = false
)

/**
 * 预览里的一行交易（一条外部流水 → 最多一张两腿凭证 / 转账 / 退款）。
 * amountMinor 是**原币 / 账户币种的正数金额**；本位币金额 = amountMinor × rateMicro / 1e6。
 * 全部字段都是不可变 data class；UI 用 copy 更新，原始值另存一份用于"恢复原值"。
 */
data class ImportRow(
    val key: String,
    val sourceIndex: Int,
    val date: String,
    val time: String,
    val kind: ImportKind,
    val amountMinor: Long,
    val currency: String = BASE_DEFAULT,
    val rateMicro: Long = MICRO,
    val accountKey: String = "",
    val toAccountKey: String = "",
    val sourceAccount: String = "",
    val sourceToAccount: String = "",
    val categoryKey: String = "",
    val merchant: String = "",
    val project: String = "",
    val tags: List<String> = emptyList(),
    val note: String = "",
    val include: Boolean = true,
    val lockInclude: Boolean = false,
    val transferCandidate: Boolean = false,
    val refundOfKey: String = "",
    val refundOfEntryUid: String = "",
    val duplicateEntryUid: String = "",
    val externalId: String = "",
    val sourceType: String = "",
    val statusRaw: String = "",
    val warnings: List<String> = emptyList(),
    val discountMinor: Long = 0L,
    val discountNote: String = "",
    val raw: List<String> = emptyList()
)

data class ImportDraft(
    val source: ImportSource,
    val fileName: String,
    val fileHash: String,
    val baseCurrency: String,
    val statementCurrency: String,
    val rows: List<ImportRow>,
    val accounts: List<ImportAccountOption>,
    val categories: List<ImportCategoryOption>,
    val bindings: List<ImportAccountBinding>,
    val existingMerchants: List<String> = emptyList(),
    val existingProjects: List<String> = emptyList(),
    val existingTags: List<String> = emptyList(),
    val totalSourceRows: Int = rows.size,
    val skippedClosed: Int = 0,
    val skippedNeutral: Int = 0,
    val skippedUnsupported: Int = 0,
    val includeTransfersDefault: Boolean = false,
    val canToggleTransfers: Boolean = true,
    val previousImports: Int = 0,
    val notes: List<String> = emptyList()
) {
    fun row(key: String): ImportRow? = rows.firstOrNull { it.key == key }
    fun account(key: String): ImportAccountOption? = accounts.firstOrNull { it.key == key }
    fun category(key: String): ImportCategoryOption? = categories.firstOrNull { it.key == key }
    val includedCount: Int get() = rows.count { it.include }
    val duplicateCount: Int get() = rows.count { it.duplicateEntryUid.isNotEmpty() }
}

object ImportDraftBuilder {

    /** 生成整个预览草稿：解析策略、账户 / 科目映射、退款配对、重复标记都在这里完成。 */
    fun build(
        source: ImportSource,
        table: ImportTable,
        fileName: String,
        fileHash: String,
        baseCurrency: String,
        existingAccounts: List<Account>,
        existingCategories: List<Account>,
        existingProjects: List<Project> = emptyList(),
        existingMerchants: List<Merchant> = emptyList(),
        existingTags: List<Tag> = emptyList(),
        knownRefs: Map<String, String> = emptyMap(),
        legacyMatches: Map<String, String> = emptyMap(),
        previousImports: Int = 0
    ): ImportDraft {
        val base = baseCurrency.uppercase(Locale.ROOT)
        val b = BuildContext(
            source, table, fileName, fileHash, base,
            existingAccounts.filter { it.leaf && it.isBalanceSide },
            existingCategories.filter { it.leaf && it.isExpenseSide },
            existingProjects.map { it.name }, existingMerchants.map { it.name }, existingTags.map { it.name },
            knownRefs, legacyMatches
        )
        return when (source) {
            ImportSource.SPROUTS -> b.buildSprouts()
            ImportSource.ALIPAY -> b.buildAlipay()
            ImportSource.WECHAT -> b.buildWechat()
        }.copy(previousImports = previousImports)
    }

    /** 显式开关：把转账候选行一起纳入或跳过（默认按来源策略）。 */
    fun setTransfersEnabled(draft: ImportDraft, enabled: Boolean): ImportDraft = draft.copy(
        includeTransfersDefault = enabled,
        rows = draft.rows.map { r ->
            if (!r.transferCandidate || r.lockInclude || r.duplicateEntryUid.isNotEmpty()) r
            else {
                val baseWarnings = r.warnings.filterNot { it == L.t("imp_warn_transfer_disabled") }
                val blocking = baseWarnings.any {
                    it == L.t("imp_warn_transfer_accounts") || it == L.t("imp_warn_missing_rate") ||
                        it == L.t("imp_warn_zero_amount")
                }
                r.copy(include = enabled && !blocking, warnings = baseWarnings)
            }
        }
    )

    /**
     * 改了某来源账户目标（或新建账户的币种 / 汇率）后，同步还没被逐笔改过的行。
     * 只影响 sourceAccount == raw 且当前仍指向旧 target 的行；逐笔改过的行保持。
     */
    fun remapAccount(draft: ImportDraft, raw: String, oldTarget: String, newTarget: String): ImportDraft {
        val newAcc = draft.account(newTarget) ?: return draft
        val oldAcc = draft.account(oldTarget)
        return draft.copy(
            bindings = draft.bindings.map { if (it.raw == raw) it.copy(targetKey = newTarget) else it },
            rows = draft.rows.map { r ->
                var x = r
                var touched = false
                if (r.sourceAccount == raw && r.accountKey == oldTarget) { x = x.copy(accountKey = newTarget); touched = true }
                if (r.sourceToAccount == raw && r.toAccountKey == oldTarget) { x = x.copy(toAccountKey = newTarget); touched = true }
                // WeChat/Alipay 默认人民币；手动改账户币种时，把原本跟随旧币种的行一起带过去并补汇率。
                if (touched && draft.source != ImportSource.SPROUTS && x.kind != ImportKind.TRANSFER) {
                    val followedOld = x.currency == (oldAcc?.currency ?: x.currency) || x.currency == draft.statementCurrency
                    if (followedOld) x = x.copy(currency = newAcc.currency, rateMicro = newAcc.rateMicro)
                }
                x
            }
        )
    }

    /** 修改某个账户选项（名称 / 类型 / 币种 / 分组 / 汇率）。 */
    fun editAccount(draft: ImportDraft, key: String, label: String, type: AccType, groupKey: String, currency: String, rateMicro: Long): ImportDraft {
        val old = draft.account(key) ?: return draft
        val actualType = AccountGroups.canonicalType(type, groupKey)
        var d = draft.copy(accounts = draft.accounts.map {
            if (it.key == key) it.copy(label = label, type = actualType, groupKey = groupKey, currency = currency, rateMicro = rateMicro) else it
        })
        if (d.source != ImportSource.SPROUTS && (currency != old.currency || rateMicro != old.rateMicro)) {
            d = d.copy(rows = d.rows.map { r ->
                var x = r
                if (r.accountKey == key && (r.currency == old.currency || r.currency == d.statementCurrency)) {
                    x = x.copy(currency = currency, rateMicro = rateMicro)
                }
                if (r.toAccountKey == key && r.currency == old.currency && r.kind == ImportKind.TRANSFER) {
                    x = x.copy(currency = currency, rateMicro = rateMicro)
                }
                x
            })
        }
        return d
    }

    /** 把某账户（新建 / 已有选项）的所有来源行都改成新目标，并重新计数绑定。 */
    fun rebindAll(draft: ImportDraft, targetKey: String): ImportDraft = draft.copy(
        bindings = draft.bindings.map { it.copy(targetKey = targetKey) },
        rows = draft.rows.map { r ->
            var x = r
            if (r.sourceAccount.isNotEmpty()) x = x.copy(accountKey = targetKey)
            if (r.sourceToAccount.isNotEmpty()) x = x.copy(toAccountKey = targetKey)
            x
        }
    )

    /** 校验当前草稿：返回 `rowKey -> 警告文案列表`（含映射 / 币种 / 金额 / 类别 / 转账两侧等）。 */
    fun validate(draft: ImportDraft): Map<String, List<String>> {
        val out = LinkedHashMap<String, List<String>>()
        val kinds = draft.rows.associate { it.key to it.kind }
        for (r in draft.rows) {
            if (!r.include && r.duplicateEntryUid.isEmpty() && r.warnings.isNotEmpty()) {
                // 仍给跳过行留提示（例如未配对退款）
            }
            val w = ArrayList<String>()
            if (r.duplicateEntryUid.isNotEmpty()) w.add(WARN_ALREADY)
            if (r.date.isEmpty()) w.add(L.t("imp_warn_bad_date"))
            if (r.amountMinor <= 0L) w.add(L.t("imp_warn_zero_amount"))
            val acc = draft.account(r.accountKey)
            if (kindNeedsAccount(r.kind)) {
                if (acc == null) w.add(L.t("imp_warn_missing_account"))
                else if (r.kind != ImportKind.TRANSFER && acc.currency != r.currency) {
                    w.add(String.format(L.t("imp_warn_currency_mismatch"), acc.currency, r.currency))
                }
            }
            if (r.kind == ImportKind.TRANSFER) {
                val to = draft.account(r.toAccountKey)
                if (acc == null || to == null || r.accountKey == r.toAccountKey) w.add(L.t("imp_warn_transfer_accounts"))
                else {
                    val cur = r.currency.uppercase(Locale.ROOT)
                    val fromCur = acc.currency.uppercase(Locale.ROOT)
                    val toCur = to.currency.uppercase(Locale.ROOT)
                    val ok = if (cur == draft.baseCurrency.uppercase(Locale.ROOT)) {
                        fromCur == cur && toCur == cur
                    } else r.rateMicro > 0L && (fromCur == cur || toCur == cur)
                    if (!ok) w.add(L.t("imp_warn_transfer_currency"))
                }
            }
            if ((r.kind == ImportKind.EXPENSE || r.kind == ImportKind.INCOME) && r.categoryKey.isEmpty()) {
                w.add(L.t("imp_warn_missing_category"))
            }
            if (r.kind == ImportKind.REFUND) {
                val linked = r.refundOfKey.isNotEmpty() && kinds.containsKey(r.refundOfKey) || r.refundOfEntryUid.isNotEmpty()
                if (!linked) w.add(L.t("imp_warn_no_refund_match"))
            }
            if (r.currency != baseOf(draft) && r.rateMicro <= 0L) w.add(L.t("imp_warn_missing_rate"))
            if (w.isNotEmpty()) out[r.key] = w
        }
        return out
    }

    private fun baseOf(draft: ImportDraft): String = draft.baseCurrency
    private fun kindNeedsAccount(k: ImportKind): Boolean = true

    const val WARN_ALREADY = "imp_warn_already"
    const val WARN_MISSING_TRANSFER = "imp_warn_transfer_accounts"
    private const val WARN_TRANSFER_FEE = "imp_warn_transfer_fee"
}

// ---------------------------------------------------------------- 构建上下文

private class BuildContext(
    val source: ImportSource,
    val table: ImportTable,
    val fileName: String,
    val fileHash: String,
    val base: String,
    val existingAccounts: List<Account>,
    val existingCategories: List<Account>,
    val projectNames: List<String>,
    val merchantNames: List<String>,
    val tagNames: List<String>,
    val knownRefs: Map<String, String>,
    val legacyMatches: Map<String, String>
) {
    private val accounts = ArrayList<ImportAccountOption>()
    private val categories = ArrayList<ImportCategoryOption>()
    private var newAccSeq = 0
    private var newCatSeq = 0

    private val accByLower = HashMap<String, Account>()
    private val catByLegacy = HashMap<String, Account>()
    private val catByLower = HashMap<String, Account>()

    init {
        for (a in existingAccounts) {
            accounts.add(
                ImportAccountOption(
                    key = "id:${a.id}", label = a.name, existingId = a.id, type = a.type,
                    groupKey = a.groupKey, currency = a.currency, channel = a.channel, archived = a.archived
                )
            )
            accByLower[a.name.trim().lowercase(Locale.ROOT)] = a
        }
        for (c in existingCategories) {
            categories.add(ImportCategoryOption("id:${c.id}", c.name, c.id, c.type == AccType.INCOME, c.isGroup))
            if (c.legacyKey != null) catByLegacy[c.legacyKey!!] = c
            catByLower[c.name.trim().lowercase(Locale.ROOT)] = c
        }
    }

    // ---------- 账户 ----------
    private fun currencyLooksLike(raw: String): String {
        val s = raw.lowercase(Locale.ROOT)
        return when {
            s.contains("dollar") || Regex("\\busd\\b").containsMatchIn(s) -> "USD"
            s.contains("hong kong") || s.contains("hkd") -> "HKD"
            s.contains("yen") || s.contains("jpy") -> "JPY"
            s.contains("singapore") || s.contains("sgd") -> "SGD"
            s.contains("euro") || s.contains("eur") -> "EUR"
            else -> base
        }
    }

    private fun findExistingAccount(raw: String, desiredCurrency: String): Account? {
        val candidates = LinkedHashSet<String>()
        candidates.add(raw.trim())
        candidates.add(raw.trim().lowercase(Locale.ROOT))
        Vouchers.mapSproutsAccount(raw)?.let { candidates.add(it); candidates.add(it.lowercase(Locale.ROOT)) }
        for (c in candidates) {
            val a = accByLower[c] ?: continue
            if (desiredCurrency.isEmpty() || a.currency.equals(desiredCurrency, true)) return a
        }
        return null
    }

    private fun newAccount(raw: String, desiredCurrency: String, role: String, labelOverride: String? = null): ImportAccountOption {
        val label = labelOverride ?: when {
            raw.contains("微信") || raw == "WeChat" -> "微信零钱"
            raw.contains("支付宝") || raw == "Alipay" -> "支付宝余额"
            Vouchers.mapSproutsAccount(raw)?.let { it != raw && it != "微信" && it != "支付宝" } == true -> Vouchers.mapSproutsAccount(raw)!!
            else -> raw.trim().ifEmpty { "导入账户" }
        }
        val low = raw.lowercase(Locale.ROOT)
        val isCredit = low.contains("信用卡") || low.contains("credit") || low.contains("huabei") || low.contains(("\u82b1" + Char(0x5457)))
        val type = if (isCredit) AccType.LIABILITY else AccType.ASSET
        val group = when {
            isCredit -> "credit"
            low.contains("现金") || low == "cash" || low == "home" -> "cash"
            low.contains("微信") || low.contains("支付宝") || low.contains("wechat") || low.contains("alipay") || low.contains("余额宝") -> "online"
            low.contains("借") || low == "lend" -> "receivable"
            else -> if (source == ImportSource.SPROUTS) "debit" else "online"
        }
        val channel = when {
            source == ImportSource.WECHAT -> if (low.contains("微信") || low.contains("零钱")) "wechat" else "bank"
            source == ImportSource.ALIPAY -> if (low.contains("支付宝") || low.contains("余额") || low.contains(("\u82b1" + Char(0x5457)))) "alipay" else "bank"
            else -> when {
                low.contains("微信") || low.contains("wechat") -> "wechat"
                low.contains("支付宝") || low.contains("alipay") || low.contains("余额宝") || low.contains("huabei") -> "alipay"
                low.contains("icbc") || low.contains("ccb") || low.contains("bank") || low.contains("visa") -> "bank"
                else -> ""
            }
        }
        val cur = desiredCurrency.ifEmpty { base }.uppercase(Locale.ROOT)
        val opt = ImportAccountOption(
            key = "new:${newAccSeq++}", label = label, existingId = null, type = type, groupKey = group,
            currency = cur, channel = channel, rateMicro = if (cur == base) MICRO else 0L,
            source = true, raw = raw.trim()
        )
        accounts.add(opt)
        return opt
    }

    private fun bindAccount(rawRaw: String, desiredCurrency: String, role: String): String {
        val raw = rawRaw.trim().ifEmpty { role }
        val desired = desiredCurrency.ifEmpty { base }
        val existing = findExistingAccount(raw, desired)
        if (existing != null) return "id:${existing.id}"
        // 复用同一 raw 已建的新账户
        accounts.firstOrNull { it.existingId == null && it.source && it.raw == raw }?.let { return it.key }
        val opt = newAccount(raw, desired, role)
        accounts[accounts.indexOf(opt)] = opt.copy(source = true, raw = raw)
        return opt.key
    }

    // ---------- 科目 ----------
    private fun bindCategory(rawLabel: String, income: Boolean, legacyKey: String?): String {
        val label = rawLabel.trim().ifEmpty { if (income) "其他收入" else "其他" }
        if (legacyKey != null) {
            val ex = catByLegacy[legacyKey]
            if (ex != null) return "id:${ex.id}"
        }
        catByLower[label.lowercase(Locale.ROOT)]?.let { a ->
            if ((a.type == AccType.INCOME) == income) return "id:${a.id}"
        }
        categories.firstOrNull { it.existingId == null && it.label == label && it.income == income }?.let { return it.key }
        val opt = ImportCategoryOption("new:${newCatSeq++}", label, existingId = null, income = income)
        categories.add(opt)
        return opt.key
    }

    private fun bindCategoryByName(name: String, income: Boolean): String {
        val l = name.trim().ifEmpty { if (income) "其他收入" else "其他" }
        catByLower[l.lowercase(Locale.ROOT)]?.let { a -> if ((a.type == AccType.INCOME) == income) return "id:${a.id}" }
        categories.firstOrNull { it.existingId == null && it.label == l && it.income == income }?.let { return it.key }
        val opt = ImportCategoryOption("new:${newCatSeq++}", l, null, income)
        categories.add(opt)
        return opt.key
    }

    // ---------- 小工具 ----------
    private fun cell(row: List<String>, header: String): String {
        val i = table.header.indexOfFirst { it.trim().equals(header.trim(), ignoreCase = true) }
        return if (i >= 0) row.getOrElse(i) { "" }.trim() else ""
    }

    private fun clean(s: String): String = s.replace("&nbsp;", " ").replace("\u00A0", " ").trim()

    private fun parseDateTime(s: String): Pair<String, String> {
        val t = s.trim()
        val date = Vouchers.parseDate(t)
        val time = Vouchers.parseTime(t).ifEmpty { "" }
        return date to time
    }

    private fun amountOf(raw: String): Long {
        val a = Vouchers.parseAmount(raw)
        return Math.round(a * 100.0).toLong()
    }

    private fun rateOf(raw: String): Long {
        val s = raw.trim().replace(",", "")
        val v = s.toDoubleOrNull() ?: return 0L
        return if (v > 0.0) Math.round(v * 1_000_000.0) else 0L
    }

    private fun iso(raw: String): String {
        val t = raw.trim()
        Currencies.isoOfSymbol(t)?.let { return it }
        val up = t.uppercase(Locale.ROOT)
        return if (up.matches(Regex("[A-Z]{3}"))) up else ""
    }

    private fun sha(s: String): String = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }.take(24)

    private fun fp(vararg parts: String): String = sha(parts.joinToString("\u001f"))

    private fun splitTags(s: String): List<String> =
        Vouchers.splitTags(s).map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    private fun cleanNote(s: String): String = clean(s).replace("\r\n", "\n").replace("\r", "\n").trim()

    private fun bindingList(rows: List<ImportRow>): List<ImportAccountBinding> {
        val m = LinkedHashMap<String, Pair<String, Int>>()
        for (r in rows) {
            if (r.sourceAccount.isNotEmpty()) {
                val cur = m[r.sourceAccount]
                m[r.sourceAccount] = (r.accountKey) to ((cur?.second ?: 0) + 1)
            }
            if (r.sourceToAccount.isNotEmpty()) {
                val cur = m[r.sourceToAccount]
                m[r.sourceToAccount] = (r.toAccountKey) to ((cur?.second ?: 0) + 1)
            }
        }
        return m.map { (raw, v) -> ImportAccountBinding(raw, v.first, v.second) }
    }

    private fun accountOpt(key: String): ImportAccountOption? = accounts.firstOrNull { it.key == key }

    // ============================================================ Sprouts
    fun buildSprouts(): ImportDraft {
        val h = table.header
        fun idx(name: String, vararg alt: String): Int {
            val names = listOf(name) + alt
            for (n in names) {
                val i = h.indexOfFirst { it.trim().equals(n, ignoreCase = true) }
                if (i >= 0) return i
            }
            return -1
        }
        val iType = idx("Type"); val iCur = idx("Currency"); val iAmt = idx("Amount")
        val iRate = idx("Currency rate (Relative standard currency)", "Currency rate", "Rate")
        val iProj = idx("Project"); val iCat = idx("Category"); val iParent = idx("Parent Category")
        val iAcc = idx("Account"); val iPay = idx("Payment account"); val iRecv = idx("Account receivable")
        val iMer = idx("Merchant"); val iDate = idx("Date time", "Date"); val iTags = idx("Tags"); val iNote = idx("Note")

        // 先推断每个 Sprouts 账户的币种（非转账行的 Currency 就是账户币种）
        val accCur = HashMap<String, String>()
        for (row in table.rows) {
            val type = cell(row, "Type").lowercase(Locale.ROOT)
            if (type != "transfer") {
                val a = cell(row, "Account").ifEmpty { if (type == "income") "" else "" }
                val c = iso(cell(row, "Currency"))
                if (a.isNotEmpty() && c.isNotEmpty()) accCur.putIfAbsent(a, c)
            } else {
                val from = cell(row, "Payment account"); val to = cell(row, "Account receivable")
                val c = iso(cell(row, "Currency"))
                if (from.isNotEmpty() && c.isNotEmpty() && from !in accCur) accCur[from] = c
                if (to.isNotEmpty() && c.isNotEmpty() && to !in accCur && from.isEmpty()) accCur[to] = c
            }
        }
        // 已知外币账户名推断
        for (row in table.rows) {
            val type = cell(row, "Type").lowercase(Locale.ROOT)
            val c = iso(cell(row, "Currency"))
            if (c.isEmpty()) continue
            for (name in listOf(cell(row, "Account"), cell(row, "Payment account"), cell(row, "Account receivable"))) {
                if (name.isNotEmpty() && currencyLooksLike(name).let { it != base && it == c }) accCur.putIfAbsent(name, c)
            }
            if (type == "transfer") {
                val from = cell(row, "Payment account"); val to = cell(row, "Account receivable")
                if (from.isNotEmpty() && to.isNotEmpty() && c != base) {
                    if (accCur[from] == null) accCur[from] = base
                    if (accCur[to] == null) accCur[to] = c
                }
            }
        }

        val raw = ArrayList<ImportRow>()
        val discounts = ArrayList<Triple<String, String, Long>>() // date|merchant, note, amount
        val refundRows = ArrayList<Int>()
        val skippedForeign = ArrayList<String>()
        var skippedUnsupported = 0
        // 外部去重键：整行规范化内容的哈希；同一文件里完全相同的行加出现序号。
        val extIds = HashMap<Int, String>()
        val extSeen = HashMap<String, Int>()
        for ((ri, row) in table.rows.withIndex()) {
            val f = fp(
                "sprouts", cell(row, "Type").lowercase(Locale.ROOT), iso(cell(row, "Currency")),
                cell(row, "Amount"), cell(row, "Currency rate (Relative standard currency)"),
                clean(cell(row, "Project")), clean(cell(row, "Category")), clean(cell(row, "Parent Category")),
                cell(row, "Account"), cell(row, "Payment account"), cell(row, "Account receivable"),
                clean(cell(row, "Merchant")), cell(row, "Date time"), cell(row, "Tags"), cleanNote(cell(row, "Note"))
            )
            val occ = extSeen[f] ?: 0
            extSeen[f] = occ + 1
            extIds[ri] = if (occ == 0) f else "$f#$occ"
        }

        for ((ri, row) in table.rows.withIndex()) {
            val type = cell(row, "Type").lowercase(Locale.ROOT)
            if (type.isEmpty() && row.all { it.isBlank() }) continue
            val dateRaw = cell(row, "Date time")
            val (date, time) = parseDateTime(dateRaw)
            val amtRaw = cell(row, "Amount")
            val magnitude = amountOf(amtRaw)
            val cur = iso(cell(row, "Currency")).ifEmpty { base }
            val rate = if (cur == base) MICRO else rateOf(cell(row, "Currency rate (Relative standard currency)"))
            val proj = clean(cell(row, "Project"))
            val catText = clean(cell(row, "Category")); val parentText = clean(cell(row, "Parent Category"))
            val merchant = clean(cell(row, "Merchant")); val note = cleanNote(cell(row, "Note"))
            val tags = splitTags(cell(row, "Tags"))
            val key = "s:$ri"
            val externalId = extIds.getValue(ri)
            if (type == "transfer" && catText.lowercase(Locale.ROOT) == "discount") {
                discounts.add(Triple(date + "|" + merchant, note, if (rate > 0) Math.round(magnitude * rate / 1_000_000.0) else magnitude))
                continue
            }
            val isRefund = type == "expense" && !amtRaw.contains('-')
            if (type == "transfer") {
                val fromRaw = cell(row, "Payment account").trim()
                val toRaw = cell(row, "Account receivable").trim()
                val fromCur = accCur[fromRaw]?.let { iso(it) }?.ifEmpty { null } ?: (if (fromRaw.isNotEmpty()) currencyLooksLike(fromRaw) else base)
                val toCur = accCur[toRaw]?.let { iso(it) }?.ifEmpty { null } ?: (if (toRaw.isNotEmpty()) currencyLooksLike(toRaw) else base)
                val fromKey = if (fromRaw.isNotEmpty()) bindAccount(fromRaw, fromCur, "from") else ""
                val toKey = if (toRaw.isNotEmpty()) bindAccount(toRaw, toCur, "to") else ""
                val w = ArrayList<String>()
                if (fromRaw.isEmpty() || toRaw.isEmpty() || fromKey == toKey) w.add(L.t("imp_warn_transfer_accounts"))
                val missingRate = cur != base && rate <= 0L
                if (missingRate) w.add(L.t("imp_warn_missing_rate"))
                raw.add(
                    ImportRow(
                        key = key, sourceIndex = ri, date = date, time = time, kind = ImportKind.TRANSFER,
                        amountMinor = magnitude, currency = cur, rateMicro = rate,
                        accountKey = fromKey, toAccountKey = toKey, sourceAccount = fromRaw, sourceToAccount = toRaw,
                        note = note, tags = tags, include = w.isEmpty(), transferCandidate = true,
                        externalId = externalId, sourceType = "Transfer", statusRaw = "",
                        warnings = w, raw = row
                    )
                )
                continue
            }
            if (type != "expense" && type != "income" && type != "") {
                skippedUnsupported++
                continue
            }
            val income = type == "income" || (type.isEmpty() && !amtRaw.contains('-'))
            if (cur != base && rate <= 0L) {
                skippedForeign.add(amtRaw)
                raw.add(
                    ImportRow(
                        key = key, sourceIndex = ri, date = date, time = time,
                        kind = if (isRefund) ImportKind.REFUND else if (income) ImportKind.INCOME else ImportKind.EXPENSE,
                        amountMinor = magnitude, currency = cur, rateMicro = 0L, include = false,
                        externalId = externalId, sourceType = type, statusRaw = "",
                        warnings = listOf(L.t("imp_warn_missing_rate")), raw = row
                    )
                )
                continue
            }
            val accRaw = cell(row, "Account").trim()
            val curForAcc = if (accRaw.isEmpty()) base else (accCur[accRaw]?.let { iso(it) } ?: if (cur != base) cur else base)
            val accKey = if (accRaw.isNotEmpty()) bindAccount(accRaw, curForAcc, "account") else bindAccount(if (income) "现金" else "现金", base, "account")
            val mappedKey = SproutsCsv.mapCategory(catText + " " + parentText, income)
            val catKey = if (mappedKey == "other" || mappedKey == "other_in") {
                val rawLabel = catText.ifEmpty { parentText }
                if (rawLabel.isEmpty() || rawLabel.lowercase(Locale.ROOT) in setOf("other", "其他")) bindCategory("", income, mappedKey)
                else bindCategory(rawLabel, income, null)
            } else bindCategory(catText.ifEmpty { parentText }, income, mappedKey)
            val warn = ArrayList<String>()
            if (cur != base && rate <= 0L) warn.add(L.t("imp_warn_missing_rate"))
            raw.add(
                ImportRow(
                    key = key, sourceIndex = ri, date = date, time = time,
                    kind = if (isRefund) ImportKind.REFUND else if (income) ImportKind.INCOME else ImportKind.EXPENSE,
                    amountMinor = magnitude, currency = cur, rateMicro = if (cur == base) MICRO else rate,
                    accountKey = accKey, sourceAccount = accRaw, categoryKey = catKey,
                    merchant = merchant, project = proj, tags = tags, note = note,
                    include = warn.isEmpty(), externalId = externalId, sourceType = type, statusRaw = "",
                    warnings = warn, raw = row
                )
            )
            if (isRefund) refundRows.add(raw.lastIndex)
        }

        // 退款配对：同商户、金额不超原支出、原支出日期不晚于退款；优先最近的。每笔原支出只用一次。
        refundRows.forEach { ri ->
            val r = raw[ri]
            val candidates = raw.withIndex().filter { (i, x) ->
                i != ri && x.kind == ImportKind.EXPENSE && x.merchant == r.merchant &&
                    x.amountMinor >= r.amountMinor && x.date <= r.date && x.amountMinor > 0
            }.sortedByDescending { it.value.date }
            val hit = candidates.firstOrNull()?.value
            if (hit != null) {
                raw[ri] = r.copy(refundOfKey = hit.key, categoryKey = hit.categoryKey, accountKey = hit.accountKey,
                    sourceAccount = hit.sourceAccount, currency = hit.currency, rateMicro = hit.rateMicro,
                    include = r.include)
            } else {
                raw[ri] = r.copy(include = false, warnings = r.warnings + L.t("imp_warn_no_refund_match"))
            }
        }
        // 折扣挂到同日、同商户（空商户则只按日期）的支出上。
        val rowsAfter = raw.toMutableList()
        for ((dm, note, amt) in discounts) {
            val date = dm.substringBefore("|"); val merchant = dm.substringAfter("|", "")
            val idx = rowsAfter.indexOfFirst { it.kind == ImportKind.EXPENSE && it.date == date && (merchant.isEmpty() || it.merchant == merchant) }
            if (idx >= 0) {
                val x = rowsAfter[idx]
                rowsAfter[idx] = x.copy(discountMinor = x.discountMinor + amt, discountNote = note)
            }
        }
        val finalRows = rowsAfter.mapIndexed { i, r -> applyDuplicate(r, i) }.toMutableList()
        // 退款的原交易若是旧账本里已有的（已被认成 duplicate），退款改为直接挂到那条旧凭证。
        for (i in finalRows.indices) {
            val r = finalRows[i]
            if (r.kind == ImportKind.REFUND && r.refundOfEntryUid.isEmpty() && r.refundOfKey.isNotEmpty()) {
                val orig = finalRows.firstOrNull { it.key == r.refundOfKey }
                if (orig != null && orig.duplicateEntryUid.isNotEmpty()) {
                    finalRows[i] = r.copy(refundOfKey = "", refundOfEntryUid = orig.duplicateEntryUid)
                }
            }
        }
        val includeTransfers = true
        return ImportDraft(
            source = ImportSource.SPROUTS, fileName = fileName, fileHash = fileHash,
            baseCurrency = base, statementCurrency = base,
            rows = finalRows, accounts = accounts, categories = categories, bindings = bindingList(finalRows),
            existingMerchants = merchantNames, existingProjects = projectNames, existingTags = tagNames,
            totalSourceRows = table.rows.size, skippedUnsupported = skippedUnsupported,
            includeTransfersDefault = includeTransfers, canToggleTransfers = true,
            notes = if (skippedForeign.isNotEmpty()) listOf(String.format(L.t("imp_warn_skipped_unrated"), skippedForeign.size)) else emptyList()
        )
    }

    // ============================================================ Alipay
    fun buildAlipay(): ImportDraft {
        val h = table.header
        fun c(row: List<String>, name: String): String {
            val i = h.indexOfFirst { it.trim() == name }
            return if (i >= 0) row.getOrElse(i) { "" }.trim() else ""
        }
        val raw = ArrayList<ImportRow>()
        var skippedClosed = 0
        var skippedNeutral = 0
        val refundPairs = ArrayList<Pair<Int, String>>() // refund row index → candidate original external id
        val seen = HashMap<String, Int>()
        for ((ri, row) in table.rows.withIndex()) {
            val dt = c(row, "交易时间")
            if (dt.isEmpty()) continue
            val (date, time) = parseDateTime(dt)
            val dir = c(row, "收/支")
            val status = c(row, "交易状态")
            val catRaw = clean(c(row, "交易分类"))
            val cp = clean(c(row, "交易对方"))
            val goods = cleanNote(c(row, "商品说明"))
            val amtRaw = c(row, "金额")
            val methodRaw = clean(c(row, "收/付款方式"))
            val order = c(row, "交易订单号").trim()
            val merchantOrder = c(row, "商家订单号").trim()
            val note = cleanNote(c(row, "备注"))
            val ext = order.ifEmpty { fp("alipay", date, time, amtRaw, cp, goods) }
            val key = "a:$ri"
            val isRefund = dir == "不计收支" && (catRaw == "退款" || status == "退款成功" || goods.startsWith("退款"))
            if (isRefund) {
                val prefix = order.substringBefore("_").substringBefore("*F-").substringBefore("*")
                refundPairs.add(ri to prefix)
                // 退款行先建；账户 / 科目后面从原交易补
                val wallet = bindAccount("支付宝余额", base, "account")
                raw.add(
                    ImportRow(
                        key = key, sourceIndex = ri, date = date, time = time, kind = ImportKind.REFUND,
                        amountMinor = amountOf(amtRaw), currency = base, rateMicro = MICRO,
                        accountKey = wallet, sourceAccount = "支付宝余额", categoryKey = bindCategory("退款", false, null),
                        merchant = cp, note = goods.ifEmpty { note }, include = false, externalId = ext,
                        sourceType = catRaw, statusRaw = status,
                        warnings = listOf(L.t("imp_warn_no_refund_match")), raw = row
                    )
                )
                continue
            }
            if (status == "交易关闭" || status == "等待付款" || status == "交易关闭退款" || status == "已关闭") {
                skippedClosed++; continue
            }
            if (dir == "不计收支") {
                skippedNeutral++; continue
            }
            if (dir != "支出" && dir != "收入") { skippedNeutral++; continue }
            val income = dir == "收入"
            val combo = methodRaw.contains("&")
            val method = methodRaw.substringBefore("&").trim()
                .replace("中国工商银行", "工商银行").replace("中国建设银行", "建设银行")
                .replace("中国农业银行", "农业银行")
            val effectiveMethod = if (method.isEmpty() || method == "/") "支付宝余额" else method
            val accKey = bindAccount(effectiveMethod, base, "account")
            val catKey = alipayCategory(catRaw, income)
            val w = ArrayList<String>()
            if (amtRaw.isEmpty() || amountOf(amtRaw) <= 0L) w.add(L.t("imp_warn_zero_amount"))
            if (combo) w.add(L.t("imp_warn_combo_payment"))
            val warns = w
            raw.add(
                ImportRow(
                    key = key, sourceIndex = ri, date = date, time = time,
                    kind = if (income) ImportKind.INCOME else ImportKind.EXPENSE,
                    amountMinor = amountOf(amtRaw), currency = base, rateMicro = MICRO,
                    accountKey = accKey, sourceAccount = effectiveMethod, categoryKey = catKey,
                    merchant = cp, note = goods.ifEmpty { note }, include = warns.isEmpty(),
                    externalId = ext, sourceType = catRaw, statusRaw = status, warnings = warns, raw = row
                )
            )
        }
        // 退款配对：先找同文件里的原单，再找 knownRefs 里的已导入原交易
        for ((ri, prefix) in refundPairs) {
            val r = raw.firstOrNull { it.sourceIndex == ri } ?: continue
            val origIdx = raw.indexOfFirst { it.sourceIndex != ri && it.kind == ImportKind.EXPENSE && it.externalId == prefix }
            val orig = if (origIdx >= 0) raw[origIdx] else null
            val existingUid = if (orig == null && prefix.isNotEmpty()) knownRefs[prefix] else null
            val updated = when {
                orig != null -> r.copy(refundOfKey = orig.key, categoryKey = orig.categoryKey, accountKey = orig.accountKey,
                    sourceAccount = orig.sourceAccount, include = true, warnings = emptyList())
                existingUid != null -> r.copy(refundOfEntryUid = existingUid, include = true, warnings = emptyList())
                else -> r
            }
            raw[raw.indexOfFirst { it.key == r.key }] = updated
        }
        val finalRows = raw.mapIndexed { i, r -> applyDuplicate(r, i) }
        return ImportDraft(
            source = ImportSource.ALIPAY, fileName = fileName, fileHash = fileHash,
            baseCurrency = base, statementCurrency = base, rows = finalRows,
            accounts = accounts, categories = categories, bindings = bindingList(finalRows),
            existingMerchants = merchantNames, existingProjects = projectNames, existingTags = tagNames,
            totalSourceRows = table.rows.size, skippedClosed = skippedClosed, skippedNeutral = skippedNeutral,
            includeTransfersDefault = false, canToggleTransfers = false
        )
    }

    private fun alipayCategory(raw: String, income: Boolean): String {
        val keywords = listOf(
            "餐饮" to "food", "交通" to "transport", "日用" to "shopping", "服饰" to "shopping",
            "文化" to "fun", "休闲" to "fun", "教育" to "edu", "医疗" to "health", "健康" to "health",
            "住房" to "home", "居家" to "home", "生活服务" to "home", "充值缴费" to "home",
            "投资理财" to "invest", "工资" to "salary", "奖金" to "bonus"
        )
        for ((kw, key) in keywords) {
            if ((income == (key in setOf("salary", "bonus", "invest"))) && raw.contains(kw)) {
                return bindCategory(raw, income, key)
            }
        }
        if (raw == "收入" || raw == "转账红包") {
            return if (income) bindCategory("其他收入", true, "other_in") else bindCategory("其他", false, "other")
        }
        if (!income && (raw == "其他" || raw == "商业服务" || raw == "亲友代付")) {
            return bindCategory(raw, false, "other")
        }
        // 不认识的分类保留原文，建新科目，不静默塞 Other
        return bindCategory(raw, income, null)
    }

    // ============================================================ WeChat
    fun buildWechat(): ImportDraft {
        val h = table.header
        fun c(row: List<String>, name: String): String {
            val i = h.indexOfFirst { it.trim() == name }
            return if (i >= 0) row.getOrElse(i) { "" }.trim() else ""
        }
        val raw = ArrayList<ImportRow>()
        var skippedNeutral = 0
        var skippedClosed = 0
        val neutralCandidates = ArrayList<Int>()
        for ((ri, row) in table.rows.withIndex()) {
            val dt = c(row, "交易时间")
            if (dt.isEmpty()) continue
            val (date, time) = parseDateTime(dt)
            val typ = c(row, "交易类型")
            val cp = clean(c(row, "交易对方"))
            val goods = cleanNote(c(row, "商品"))
            val dir = c(row, "收/支")
            val amtRaw = c(row, "金额(元)").ifEmpty { c(row, "金额（元）") }
            val method = clean(c(row, "支付方式"))
            val status = c(row, "当前状态")
            val tradeNo = c(row, "交易单号").trim()
            val walletRaw = "微信零钱"
            val rem = cleanNote(c(row, "备注"))
            val note = listOf(goods, rem).filter { it.isNotEmpty() && it != "/" }.joinToString(" · ")
            val key = "w:$ri"
            val ext = tradeNo.ifEmpty { fp("wechat", date, time, amtRaw, cp, goods, dir) }
            val amount = amountOf(amtRaw)
            if (dir == "/") {
                if (typ.contains("提现") || typ.contains("充值")) {
                    val fromRaw: String
                    val toRaw: String
                    if (typ.contains("提现")) {
                        fromRaw = walletRaw
                        toRaw = method.ifEmpty { cp }.ifEmpty { "银行卡" }.let { if (it == "/") "银行卡" else it }
                    } else {
                        fromRaw = method.ifEmpty { cp }.ifEmpty { "银行卡" }.let { if (it == "/") "银行卡" else it }
                        toRaw = walletRaw
                    }
                    val fk = bindAccount(fromRaw, base, "from"); val tk = bindAccount(toRaw, base, "to")
                    raw.add(
                        ImportRow(
                            key = key, sourceIndex = ri, date = date, time = time, kind = ImportKind.TRANSFER,
                            amountMinor = amount, currency = base, rateMicro = MICRO,
                            accountKey = fk, toAccountKey = tk, sourceAccount = fromRaw, sourceToAccount = toRaw,
                            note = note, include = false, transferCandidate = true, externalId = ext,
                            sourceType = typ, statusRaw = status, raw = row,
                            warnings = listOf(L.t("imp_warn_transfer_disabled"))
                        )
                    )
                } else {
                    skippedNeutral++
                }
                continue
            }
            if (dir != "支出" && dir != "收入") { skippedNeutral++; continue }
            val isRefund = dir == "收入" && (typ.contains("退款") || status.contains("退款"))
            val isExpense = dir == "支出"
            if (status == "交易关闭") { skippedClosed++; continue }
            val income = dir == "收入"
            val effMethod = when {
                method.isEmpty() || method == "/" || method == "零钱" -> walletRaw
                else -> method
            }
            val accKey = bindAccount(effMethod, base, "account")
            val catRaw = typ.ifEmpty { "其他" }
            val catKey = if (income) bindCategory("其他收入", true, "other_in") else bindCategory("其他", false, "other")
            val w = ArrayList<String>()
            if (amount <= 0L) w.add(L.t("imp_warn_zero_amount"))
            raw.add(
                ImportRow(
                    key = key, sourceIndex = ri, date = date, time = time,
                    kind = if (isRefund) ImportKind.REFUND else if (income) ImportKind.INCOME else ImportKind.EXPENSE,
                    amountMinor = amount, currency = base, rateMicro = MICRO,
                    accountKey = accKey, sourceAccount = effMethod, categoryKey = catKey,
                    merchant = cp.ifEmpty { typ }, note = note, include = w.isEmpty(),
                    externalId = ext, sourceType = typ, statusRaw = status, warnings = w, raw = row
                )
            )
        }
        // 微信退款配对：同商户 + 金额不超原支出 + 原支出日期不晚于退款；优先原状态里带“退款”的、最近的。
        val refunds = raw.filter { it.kind == ImportKind.REFUND }
        val usedOriginals = HashSet<String>()
        for (r in refunds) {
            val cands = raw.filter { o ->
                o.kind == ImportKind.EXPENSE && o.merchant == r.merchant && o.amountMinor >= r.amountMinor &&
                    o.date <= r.date && o.key !in usedOriginals && o.amountMinor > 0
            }.sortedWith(compareByDescending<ImportRow> { it.statusRaw.contains("退款") }.thenByDescending { it.date })
            val hit = cands.firstOrNull()
            val idx = raw.indexOfFirst { it.key == r.key }
            if (hit != null) {
                usedOriginals.add(hit.key)
                raw[idx] = r.copy(
                    refundOfKey = hit.key, categoryKey = hit.categoryKey, accountKey = hit.accountKey,
                    sourceAccount = hit.sourceAccount, merchant = hit.merchant, include = true, warnings = emptyList()
                )
            } else {
                raw[idx] = r.copy(include = false, warnings = listOf(L.t("imp_warn_no_refund_match")))
            }
        }
        // 原交易状态里写着“已退款/已全额退款”，但找不到对应退款行的，不擅自改金额；保留为普通支出。
        val finalRows = raw.mapIndexed { i, r -> applyDuplicate(r, i) }
        return ImportDraft(
            source = ImportSource.WECHAT, fileName = fileName, fileHash = fileHash,
            baseCurrency = base, statementCurrency = base, rows = finalRows,
            accounts = accounts, categories = categories, bindings = bindingList(finalRows),
            existingMerchants = merchantNames, existingProjects = projectNames, existingTags = tagNames,
            totalSourceRows = table.rows.size, skippedClosed = skippedClosed, skippedNeutral = skippedNeutral,
            includeTransfersDefault = false, canToggleTransfers = true
        )
    }

    // ---------- 重复标记 ----------
    private fun applyDuplicate(r: ImportRow, index: Int): ImportRow {
        if (r.externalId.isEmpty()) return r
        val dupUid = knownRefs[r.externalId] ?: legacyMatches[legacyKeyFor(r)]
        if (dupUid.isNullOrEmpty()) return r
        return r.copy(duplicateEntryUid = dupUid, include = false, lockInclude = true, warnings = (r.warnings + L.t("imp_warn_already")).distinct())
    }

    /** 旧账本（3.91 及以前 Sprouts 导入）的去重键：date|income|amount|categoryLegacy|note-or-merchant。 */
    private fun legacyKeyFor(r: ImportRow): String {
        if (source != ImportSource.SPROUTS) return ""
        if (r.kind == ImportKind.TRANSFER) {
            val from = accounts.firstOrNull { it.key == r.accountKey }?.label ?: r.sourceAccount
            val to = accounts.firstOrNull { it.key == r.toAccountKey }?.label ?: r.sourceToAccount
            val cur = r.currency.ifEmpty { base }
            return "transfer|${r.date}|$from|$to|${r.amountMinor}|$cur"
        }
        val income = r.kind == ImportKind.INCOME
        if (r.kind != ImportKind.INCOME && r.kind != ImportKind.EXPENSE) return ""
        val cat = categories.firstOrNull { it.key == r.categoryKey } ?: return ""
        val legacy = cat.existingId?.let { id -> existingCategories.firstOrNull { it.id == id }?.legacyKey }
            ?: if (income) "other_in" else "other"
        val baseMinor = if (r.currency == base || r.rateMicro == MICRO) r.amountMinor else Math.round(r.amountMinor * r.rateMicro / 1_000_000.0)
        val amount = String.format(Locale.US, "%.2f", baseMinor / 100.0)
        val tail = r.note.ifEmpty { r.merchant }
        return "${r.date}|$income|$amount|$legacy|$tail"
    }
}
