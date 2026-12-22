package com.kiokunominamo.ledger

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Kioku Ledger 自己的无损 CSV 包（3.92 引入；schema 跟随 Ledger.SCHEMA，当前 18）。
 *
 * 一个 `.zip`，里面是若干 RFC 4180 标准 CSV（UTF-8，不带 BOM）：
 * - manifest.csv：格式版本 / schema / app 版本 / 导出时间 / 账本名 / 本位币；
 * - files.csv：每个 CSV 的行数与 SHA-256（导入时强制校验）；
 * - accounts / entries / postings / tags / entry_tags / posting_tags / projects /
 *   merchants / budgets / recurring_rules / rates / rate_history / settings。
 *
 * 关系只用稳定 `uid`（32 hex）表示：跨设备、改名、改 id 都不会丢关系；Sprint 17 起
 * DB 里所有需要合并的表都有 uid。纯 Kotlin，不依赖 Android，可以走 JVM 断言。
 *
 * 约定：金额是带符号整数“分”；布尔 0/1；日期 YYYY-MM-DD，时间 HH:mm，月份 YYYY-MM；
 * 时间戳 epoch ms；空串表示 NULL / 空；列顺序固定；行序由 [write] 规范化后稳定。
 */
data class MAccount(
    val uid: String, val parentUid: String = "", val name: String, val type: AccType,
    val isGroup: Boolean = false, val archived: Boolean = false, val deleted: Boolean = false,
    val sortOrder: Int = 0, val legacyKey: String = "", val channel: String = "",
    val currency: String = BASE_DEFAULT, val groupKey: String = "", val updatedAt: Long = 0L
) {
    /** Credit card 组始终按信用方向校验；落库前由 KiokuImport 规范成 LIABILITY。 */
    val ledgerType: AccType
        get() = if (!isGroup && AccountGroups.normalize(groupKey) == AccountGroups.CREDIT &&
            (type == AccType.ASSET || type == AccType.LIABILITY)
        ) AccType.LIABILITY else type

    val balanceSign: Long get() = ledgerType.balanceSign
}

data class MEntry(
    val uid: String, val date: String, val time: String = "", val memo: String = "",
    val baseCurrency: String = BASE_DEFAULT, val notInBudget: Boolean = false,
    val discountMinor: Long = 0L, val discountNote: String = "",
    val reversalOfUid: String = "", val refundOfUid: String = "", val feeOfUid: String = "",
    val updatedAt: Long = 0L
)

data class MPosting(
    val uid: String, val entryUid: String, val lineNo: Int, val accountUid: String,
    val amountMinor: Long, val origMinor: Long = amountMinor, val origCurrency: String = "",
    val rateMicro: Long = MICRO, val projectUid: String = "", val merchantUid: String = ""
)

data class MTag(val uid: String, val name: String, val updatedAt: Long = 0L)
data class MProject(val uid: String, val name: String, val archived: Boolean = false, val sortOrder: Int = 0, val updatedAt: Long = 0L)
data class MMerchant(val uid: String, val name: String, val archived: Boolean = false, val updatedAt: Long = 0L)
data class MBudget(val uid: String, val accountUid: String, val month: String, val amountMinor: Long, val updatedAt: Long = 0L)
data class MRate(val currency: String, val rateMicro: Long, val updatedAt: Long = 0L)
data class MRateHistory(val uid: String, val currency: String, val rateMicro: Long, val updatedAt: Long, val source: String = "manual")

data class MRule(
    val uid: String, val name: String, val categoryUid: String, val accountUid: String,
    val amountMinor: Long, val memo: String = "", val freq: String = "monthly",
    val dayOfMonth: Int = 1, val monthOfYear: Int = 1, val weekday: Int = 1,
    val totalCount: Int = 0, val doneCount: Int = 0, val nextDate: String,
    val active: Boolean = true, val updatedAt: Long = 0L
)

/** 整本账本的 CSV 包（不含其它账本、WebDAV 凭据、语言 / 主题等设备偏好）。 */
data class MBundle(
    val bookName: String = "",
    val baseCurrency: String = BASE_DEFAULT,
    val exportedAt: Long = 0L,
    val appVersion: String = "",
    val accounts: List<MAccount> = emptyList(),
    val entries: List<MEntry> = emptyList(),
    val postings: List<MPosting> = emptyList(),
    val tags: List<MTag> = emptyList(),
    val entryTags: List<Pair<String, String>> = emptyList(),
    val postingTags: List<Pair<String, String>> = emptyList(),
    val projects: List<MProject> = emptyList(),
    val merchants: List<MMerchant> = emptyList(),
    val budgets: List<MBudget> = emptyList(),
    val rules: List<MRule> = emptyList(),
    val rates: List<MRate> = emptyList(),
    val rateHistory: List<MRateHistory> = emptyList(),
    /** 账本级设置：base_currency、legacy_budget（月度总预算，旧口径）。 */
    val settings: Map<String, String> = emptyMap()
) {
    val entryTagsByEntry: Map<String, List<String>>
        get() = entryTags.groupBy({ it.first }, { it.second })
    val postingTagsByPosting: Map<String, List<String>>
        get() = postingTags.groupBy({ it.first }, { it.second })
}

object KiokuBundle {
    const val FORMAT = "kioku-ledger-csv"
    const val FORMAT_VERSION = 1
    const val MANIFEST = "manifest.csv"
    const val FILES = "files.csv"
    const val MAX_ENTRY_BYTES = 64 * 1024 * 1024
    private const val BOM = "\uFEFF"

    private val HEADERS = linkedMapOf(
        "accounts.csv" to listOf(
            "account_uid", "parent_uid", "name", "type", "is_group", "archived", "deleted",
            "sort_order", "legacy_key", "channel", "currency", "group_key", "updated_at"
        ),
        "entries.csv" to listOf(
            "entry_uid", "date", "time", "memo", "base_currency", "not_in_budget",
            "discount_minor", "discount_note", "reversal_of_uid", "refund_of_uid",
            "fee_of_uid", "updated_at"
        ),
        "postings.csv" to listOf(
            "posting_uid", "entry_uid", "line_no", "account_uid", "amount_minor",
            "orig_minor", "orig_currency", "rate_micro", "project_uid", "merchant_uid"
        ),
        "tags.csv" to listOf("tag_uid", "name", "updated_at"),
        "entry_tags.csv" to listOf("entry_uid", "tag_uid"),
        "posting_tags.csv" to listOf("posting_uid", "tag_uid"),
        "projects.csv" to listOf("project_uid", "name", "archived", "sort_order", "updated_at"),
        "merchants.csv" to listOf("merchant_uid", "name", "archived", "updated_at"),
        "budgets.csv" to listOf("budget_uid", "account_uid", "month", "amount_minor", "updated_at"),
        "recurring_rules.csv" to listOf(
            "rule_uid", "name", "category_uid", "account_uid", "amount_minor", "memo", "freq",
            "day_of_month", "month_of_year", "weekday", "total_count", "done_count",
            "next_date", "active", "updated_at"
        ),
        "rates.csv" to listOf("currency", "rate_micro", "updated_at"),
        "rate_history.csv" to listOf("history_uid", "currency", "rate_micro", "updated_at", "source"),
        "settings.csv" to listOf("key", "value")
    )

    class BundleException(message: String) : Exception(message)

    // ---------------------------------------------------------------- 写

    /**
     * 写出 ZIP。行序在这里做规范化，保证同一份数据导出两次（以及导回再导出）字节稳定：
     * 账户按 type/sort/uid，分录按 date/time/uid，分录明细按 entry 顺序 + line_no。
     */
    fun write(bundle: MBundle): ByteArray {
        val accounts = bundle.accounts.sortedWith(compareBy({ it.type.name }, { it.sortOrder }, { it.uid }))
        val entries = bundle.entries.sortedWith(compareBy({ it.date }, { it.time }, { it.uid }))
        val entryOrder = entries.map { it.uid }.withIndex().associate { it.value to it.index }
        val postings = bundle.postings.sortedWith(
            compareBy({ entryOrder[it.entryUid] ?: Int.MAX_VALUE }, { it.lineNo }, { it.uid })
        )
        val tags = bundle.tags.sortedBy { it.uid }
        val projects = bundle.projects.sortedBy { it.uid }
        val merchants = bundle.merchants.sortedBy { it.uid }
        val budgets = bundle.budgets.sortedWith(compareBy({ it.month }, { it.accountUid }, { it.uid }))
        val rules = bundle.rules.sortedBy { it.uid }
        val rates = bundle.rates.sortedBy { it.currency }
        val history = bundle.rateHistory.sortedWith(compareBy({ it.currency }, { it.updatedAt }, { it.uid }))
        val entryTags = bundle.entryTags.distinct().sortedWith(compareBy({ entryOrder[it.first] ?: Int.MAX_VALUE }, { it.second }))
        val postingOrder = postings.map { it.uid }.withIndex().associate { it.value to it.index }
        val postingTags = bundle.postingTags.distinct()
            .sortedWith(compareBy({ postingOrder[it.first] ?: Int.MAX_VALUE }, { it.second }))

        val csv = linkedMapOf<String, String>()
        csv["accounts.csv"] = csvText(HEADERS.getValue("accounts.csv"), accounts.map {
            listOf(it.uid, it.parentUid, it.name, it.type.name, b(it.isGroup), b(it.archived), b(it.deleted),
                it.sortOrder.toString(), it.legacyKey, it.channel, it.currency, it.groupKey, it.updatedAt.toString())
        })
        csv["entries.csv"] = csvText(HEADERS.getValue("entries.csv"), entries.map {
            listOf(it.uid, it.date, it.time, it.memo, it.baseCurrency, b(it.notInBudget),
                it.discountMinor.toString(), it.discountNote, it.reversalOfUid, it.refundOfUid,
                it.feeOfUid, it.updatedAt.toString())
        })
        csv["postings.csv"] = csvText(HEADERS.getValue("postings.csv"), postings.map {
            listOf(it.uid, it.entryUid, it.lineNo.toString(), it.accountUid, it.amountMinor.toString(),
                it.origMinor.toString(), it.origCurrency, it.rateMicro.toString(), it.projectUid, it.merchantUid)
        })
        csv["tags.csv"] = csvText(HEADERS.getValue("tags.csv"), tags.map { listOf(it.uid, it.name, it.updatedAt.toString()) })
        csv["entry_tags.csv"] = csvText(HEADERS.getValue("entry_tags.csv"), entryTags.map { listOf(it.first, it.second) })
        csv["posting_tags.csv"] = csvText(HEADERS.getValue("posting_tags.csv"), postingTags.map { listOf(it.first, it.second) })
        csv["projects.csv"] = csvText(HEADERS.getValue("projects.csv"), projects.map {
            listOf(it.uid, it.name, b(it.archived), it.sortOrder.toString(), it.updatedAt.toString())
        })
        csv["merchants.csv"] = csvText(HEADERS.getValue("merchants.csv"), merchants.map {
            listOf(it.uid, it.name, b(it.archived), it.updatedAt.toString())
        })
        csv["budgets.csv"] = csvText(HEADERS.getValue("budgets.csv"), budgets.map {
            listOf(it.uid, it.accountUid, it.month, it.amountMinor.toString(), it.updatedAt.toString())
        })
        csv["recurring_rules.csv"] = csvText(HEADERS.getValue("recurring_rules.csv"), rules.map {
            listOf(it.uid, it.name, it.categoryUid, it.accountUid, it.amountMinor.toString(), it.memo,
                it.freq, it.dayOfMonth.toString(), it.monthOfYear.toString(), it.weekday.toString(),
                it.totalCount.toString(), it.doneCount.toString(), it.nextDate, b(it.active), it.updatedAt.toString())
        })
        csv["rates.csv"] = csvText(HEADERS.getValue("rates.csv"), rates.map {
            listOf(it.currency, it.rateMicro.toString(), it.updatedAt.toString())
        })
        csv["rate_history.csv"] = csvText(HEADERS.getValue("rate_history.csv"), history.map {
            listOf(it.uid, it.currency, it.rateMicro.toString(), it.updatedAt.toString(), it.source)
        })
        val settings = bundle.settings.toMutableMap()
        settings["base_currency"] = bundle.baseCurrency
        csv["settings.csv"] = csvText(HEADERS.getValue("settings.csv"), settings.entries.sortedBy { it.key }.map { listOf(it.key, it.value) })

        val fileRows = ArrayList<List<String>>()
        val payloads = linkedMapOf<String, ByteArray>()
        for ((name, text) in csv) {
            val bytes = text.toByteArray(Charsets.UTF_8)
            payloads[name] = bytes
            fileRows.add(listOf(name, csvRowCount(text).toString(), sha256(bytes)))
        }
        val manifest = listOf(
            listOf("key", "value"),
            listOf("format", FORMAT),
            listOf("format_version", FORMAT_VERSION.toString()),
            listOf("schema", Ledger.SCHEMA.toString()),
            listOf("app_version", bundle.appVersion),
            listOf("exported_at", bundle.exportedAt.toString()),
            listOf("book_name", bundle.bookName),
            listOf("base_currency", bundle.baseCurrency)
        )
        payloads[MANIFEST] = csvText(manifest[0], manifest.drop(1)).toByteArray(Charsets.UTF_8)
        payloads[FILES] = csvText(listOf("file", "rows", "sha256"), fileRows).toByteArray(Charsets.UTF_8)

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in payloads) {
                // 固定条目时间：ZipEntry 默认取当前时钟，导出跨过 DOS 2 秒边界时字节会不同，
                // 既破坏「同一数据导出字节稳定」，也让往返测试偶发失败。
                zip.putNextEntry(ZipEntry(name).apply { time = 0L })
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    // ---------------------------------------------------------------- 读

    /**
     * 读 ZIP 并做严格校验：格式 / format_version / schema / 文件清单 / 行数 / SHA-256。
     * 解析失败或校验不通过统一抛 [BundleException]，UI 直接展示对应文案。
     */
    fun read(bytes: ByteArray): MBundle {
        val files = HashMap<String, ByteArray>()
        var total = 0L
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.isDirectory) continue
                    val name = e.name
                    if (name.contains("..") || name.startsWith("/")) throw BundleException("bad_entry")
                    val buf = ByteArrayOutputStream()
                    val tmp = ByteArray(8192)
                    while (true) {
                        val n = zip.read(tmp)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_ENTRY_BYTES) throw BundleException("too_large")
                        buf.write(tmp, 0, n)
                    }
                    files[name] = buf.toByteArray()
                }
            }
        } catch (e: BundleException) {
            throw e
        } catch (e: Exception) {
            throw BundleException("bad_zip")
        }
        val manifestBytes = files[MANIFEST] ?: throw BundleException("missing_manifest")
        val manifestRows = parseCsv(decodeUtf8(manifestBytes))
        val manifest = HashMap<String, String>()
        for (r in manifestRows.drop(1)) if (r.size >= 2) manifest[r[0]] = r[1]
        if (manifest["format"] != FORMAT) throw BundleException("bad_format")
        if (manifest["format_version"]?.toIntOrNull() != FORMAT_VERSION) throw BundleException("bad_format_version")
        val schema = manifest["schema"]?.toIntOrNull() ?: 0
        if (schema != Ledger.SCHEMA) throw BundleException("bad_schema")
        val fileListBytes = files[FILES] ?: throw BundleException("missing_files")
        val fileList = parseCsv(decodeUtf8(fileListBytes))
        val declared = HashMap<String, Pair<Int, String>>()
        for (r in fileList.drop(1)) {
            if (r.size < 3) continue
            declared[r[0]] = (r[1].toIntOrNull() ?: -1) to r[2]
        }
        for ((name, bytes) in files) {
            if (name == MANIFEST || name == FILES) continue
            val d = declared[name] ?: throw BundleException("undeclared:$name")
            if (d.first != csvRowCount(decodeUtf8(bytes))) throw BundleException("rows:$name")
            if (d.second != sha256(bytes)) throw BundleException("sha:$name")
        }
        for ((h, cols) in HEADERS) {
            val bytes = files[h] ?: throw BundleException("missing:$h")
            if (!declared.containsKey(h)) throw BundleException("undeclared:$h")
            val rows = parseCsv(decodeUtf8(bytes))
            if (rows.isEmpty() || rows[0] != cols) throw BundleException("header:$h")
        }

        fun table(name: String): List<Map<String, String>> {
            val cols = HEADERS.getValue(name)
            val rows = parseCsv(decodeUtf8(files.getValue(name)))
            return rows.drop(1).filter { it.any { c -> c.isNotEmpty() } }.map { row ->
                val m = HashMap<String, String>(cols.size)
                for (i in cols.indices) m[cols[i]] = row.getOrElse(i) { "" }
                m
            }
        }

        fun req(m: Map<String, String>, key: String, row: String): String =
            m[key] ?: throw BundleException("missing_column:$key:$row")
        fun long(m: Map<String, String>, key: String, row: String): Long =
            req(m, key, row).toLongOrNull() ?: throw BundleException("bad_int:$key:$row")
        fun int(m: Map<String, String>, key: String, row: String): Int =
            req(m, key, row).toIntOrNull() ?: throw BundleException("bad_int:$key:$row")
        fun bool(m: Map<String, String>, key: String, row: String): Boolean = when (req(m, key, row)) {
            "1" -> true; "0" -> false; else -> throw BundleException("bad_bool:$key:$row")
        }

        val accounts = table("accounts.csv").map { m ->
            MAccount(
                uid = req(m, "account_uid", "accounts"), parentUid = m["parent_uid"]!!, name = req(m, "name", "accounts"),
                type = runCatching { AccType.valueOf(req(m, "type", "accounts")) }.getOrElse { throw BundleException("bad_type:accounts") },
                isGroup = bool(m, "is_group", "accounts"), archived = bool(m, "archived", "accounts"),
                deleted = bool(m, "deleted", "accounts"), sortOrder = int(m, "sort_order", "accounts"),
                legacyKey = m["legacy_key"]!!, channel = m["channel"]!!, currency = req(m, "currency", "accounts"),
                groupKey = m["group_key"]!!, updatedAt = long(m, "updated_at", "accounts")
            )
        }
        val entries = table("entries.csv").map { m ->
            MEntry(
                uid = req(m, "entry_uid", "entries"), date = req(m, "date", "entries"), time = m["time"]!!,
                memo = m["memo"]!!, baseCurrency = req(m, "base_currency", "entries"),
                notInBudget = bool(m, "not_in_budget", "entries"), discountMinor = long(m, "discount_minor", "entries"),
                discountNote = m["discount_note"]!!, reversalOfUid = m["reversal_of_uid"]!!,
                refundOfUid = m["refund_of_uid"]!!, feeOfUid = m["fee_of_uid"]!!,
                updatedAt = long(m, "updated_at", "entries")
            )
        }
        val postings = table("postings.csv").map { m ->
            MPosting(
                uid = req(m, "posting_uid", "postings"), entryUid = req(m, "entry_uid", "postings"),
                lineNo = int(m, "line_no", "postings"), accountUid = req(m, "account_uid", "postings"),
                amountMinor = long(m, "amount_minor", "postings"), origMinor = long(m, "orig_minor", "postings"),
                origCurrency = m["orig_currency"]!!, rateMicro = long(m, "rate_micro", "postings"),
                projectUid = m["project_uid"]!!, merchantUid = m["merchant_uid"]!!
            )
        }
        val tags = table("tags.csv").map { m -> MTag(req(m, "tag_uid", "tags"), req(m, "name", "tags"), long(m, "updated_at", "tags")) }
        val projects = table("projects.csv").map { m ->
            MProject(req(m, "project_uid", "projects"), req(m, "name", "projects"), bool(m, "archived", "projects"), int(m, "sort_order", "projects"), long(m, "updated_at", "projects"))
        }
        val merchants = table("merchants.csv").map { m ->
            MMerchant(req(m, "merchant_uid", "merchants"), req(m, "name", "merchants"), bool(m, "archived", "merchants"), long(m, "updated_at", "merchants"))
        }
        val budgets = table("budgets.csv").map { m ->
            MBudget(req(m, "budget_uid", "budgets"), req(m, "account_uid", "budgets"), req(m, "month", "budgets"), long(m, "amount_minor", "budgets"), long(m, "updated_at", "budgets"))
        }
        val rules = table("recurring_rules.csv").map { m ->
            MRule(
                uid = req(m, "rule_uid", "recurring_rules"), name = req(m, "name", "recurring_rules"),
                categoryUid = req(m, "category_uid", "recurring_rules"), accountUid = req(m, "account_uid", "recurring_rules"),
                amountMinor = long(m, "amount_minor", "recurring_rules"), memo = m["memo"]!!, freq = req(m, "freq", "recurring_rules"),
                dayOfMonth = int(m, "day_of_month", "recurring_rules"), monthOfYear = int(m, "month_of_year", "recurring_rules"),
                weekday = int(m, "weekday", "recurring_rules"), totalCount = int(m, "total_count", "recurring_rules"),
                doneCount = int(m, "done_count", "recurring_rules"), nextDate = req(m, "next_date", "recurring_rules"),
                active = bool(m, "active", "recurring_rules"), updatedAt = long(m, "updated_at", "recurring_rules")
            )
        }
        val rates = table("rates.csv").map { m -> MRate(req(m, "currency", "rates"), long(m, "rate_micro", "rates"), long(m, "updated_at", "rates")) }
        val history = table("rate_history.csv").map { m ->
            MRateHistory(req(m, "history_uid", "rate_history"), req(m, "currency", "rate_history"), long(m, "rate_micro", "rate_history"), long(m, "updated_at", "rate_history"), m["source"]!!)
        }
        val settings = table("settings.csv").associate { req(it, "key", "settings") to (it["value"] ?: "") }
        val entryTags = table("entry_tags.csv").map { req(it, "entry_uid", "entry_tags") to req(it, "tag_uid", "entry_tags") }
        val postingTags = table("posting_tags.csv").map { req(it, "posting_uid", "posting_tags") to req(it, "tag_uid", "posting_tags") }

        val bundle = MBundle(
            bookName = manifest["book_name"] ?: "",
            baseCurrency = manifest["base_currency"] ?: settings["base_currency"] ?: BASE_DEFAULT,
            exportedAt = manifest["exported_at"]?.toLongOrNull() ?: 0L,
            appVersion = manifest["app_version"] ?: "",
            accounts = accounts, entries = entries, postings = postings, tags = tags,
            entryTags = entryTags, postingTags = postingTags, projects = projects, merchants = merchants,
            budgets = budgets, rules = rules, rates = rates, rateHistory = history, settings = settings
        )
        validate(bundle)
        return bundle
    }

    /** 结构 / 引用 / 平衡校验。坏包在预览前就拒绝，别等写库才发现。 */
    fun validate(b: MBundle) {
        fun uniq(name: String, ids: List<String>) {
            if (ids.any { it.isBlank() }) throw BundleException("blank_uid:$name")
            if (ids.toSet().size != ids.size) throw BundleException("dup_uid:$name")
            if (ids.any { !it.matches(Regex("[0-9a-f]{32}")) }) throw BundleException("bad_uid:$name")
        }
        uniq("accounts", b.accounts.map { it.uid })
        uniq("entries", b.entries.map { it.uid })
        uniq("postings", b.postings.map { it.uid })
        uniq("tags", b.tags.map { it.uid })
        uniq("projects", b.projects.map { it.uid })
        uniq("merchants", b.merchants.map { it.uid })
        uniq("budgets", b.budgets.map { it.uid })
        uniq("rules", b.rules.map { it.uid })
        uniq("rate_history", b.rateHistory.map { it.uid })
        val acc = b.accounts.associateBy { it.uid }
        val entry = b.entries.associateBy { it.uid }
        val tag = b.tags.associateBy { it.uid }
        val post = b.postings.associateBy { it.uid }
        for (a in b.accounts) if (a.parentUid.isNotEmpty() && a.parentUid !in acc) throw BundleException("dangling:parent:${a.uid}")
        for (e in b.entries) {
            for (ref in listOf(e.reversalOfUid, e.refundOfUid, e.feeOfUid)) if (ref.isNotEmpty() && ref !in entry) throw BundleException("dangling:entry_link:${e.uid}")
        }
        for (p in b.postings) {
            if (p.entryUid !in entry) throw BundleException("dangling:posting_entry:${p.uid}")
            if (p.accountUid !in acc) throw BundleException("dangling:posting_account:${p.uid}")
            if (p.projectUid.isNotEmpty() && b.projects.none { it.uid == p.projectUid }) throw BundleException("dangling:posting_project:${p.uid}")
            if (p.merchantUid.isNotEmpty() && b.merchants.none { it.uid == p.merchantUid }) throw BundleException("dangling:posting_merchant:${p.uid}")
        }
        for ((e, t) in b.entryTags) if (e !in entry || t !in tag) throw BundleException("dangling:entry_tag:$e:$t")
        for ((p, t) in b.postingTags) if (p !in post || t !in tag) throw BundleException("dangling:posting_tag:$p:$t")
        for (x in b.budgets) if (x.accountUid !in acc) throw BundleException("dangling:budget:${x.uid}")
        for (r in b.rules) {
            if (r.categoryUid !in acc || r.accountUid !in acc) throw BundleException("dangling:rule:${r.uid}")
            if (r.nextDate.isEmpty()) throw BundleException("bad_rule_date:${r.uid}")
        }
        val byEntry = b.postings.groupBy { it.entryUid }
        for (e in b.entries) {
            val legs = byEntry[e.uid].orEmpty().sortedBy { it.lineNo }
            if (legs.size < 2) throw BundleException("unbalanced:${e.uid}")
            if (legs.map { it.lineNo }.toSet().size != legs.size) throw BundleException("dup_line:${e.uid}")
            if (legs.any { it.amountMinor == 0L }) throw BundleException("zero_amount:${e.uid}")
            if (legs.any { acc[it.accountUid]?.isGroup == true }) throw BundleException("group_account:${e.uid}")
            // 复式平衡按账户类型方向：资产 / 费用借记为正，负债 / 权益 / 收入贷记为正。
            // 收入凭证两条腿都是正数（借资产、贷收入），不能用原始 sum==0 判断！
            val signed = legs.sumOf { p -> (acc[p.accountUid]?.balanceSign ?: 1L) * p.amountMinor }
            if (signed != 0L) throw BundleException("unbalanced:${e.uid}")
            try {
                java.time.LocalDate.parse(e.date)
            } catch (ex: Exception) {
                throw BundleException("bad_date:${e.uid}")
            }
        }
    }

    // ---------------------------------------------------------------- CSV 工具

    private fun b(v: Boolean) = if (v) "1" else "0"

    private fun csvText(header: List<String>, rows: List<List<String>>): String {
        val sb = StringBuilder()
        sb.append(header.joinToString(",") { csvCell(it) }).append("\r\n")
        for (r in rows) sb.append(r.joinToString(",") { csvCell(it) }).append("\r\n")
        return sb.toString()
    }

    private fun csvCell(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + s.replace("\"", "\"\"") + "\""
        } else s

    private fun decodeUtf8(bytes: ByteArray): String {
        val s = String(bytes, Charsets.UTF_8)
        return if (s.startsWith(BOM)) s.substring(1) else s
    }

    /** 行数 = 逻辑记录数，不是物理换行数（多行备注在一对引号里）。 */
    private fun csvRowCount(text: String): Int = parseCsv(text).size - 1

    private fun parseCsv(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        fun endCell() {
            row.add(cell.toString())
            cell.setLength(0)
        }
        fun endRow() {
            endCell()
            // 完全空行（0 列或一列空串）跳过
            if (!(row.size == 1 && row[0].isEmpty())) rows.add(row)
            row = ArrayList()
        }
        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        cell.append('"')
                        i++
                    } else inQuotes = false
                } else cell.append(ch)
            } else {
                when (ch) {
                    '"' -> if (cell.isEmpty()) inQuotes = true else cell.append(ch)
                    ',' -> endCell()
                    '\r' -> {
                        endRow()
                        if (i + 1 < text.length && text[i + 1] == '\n') i++
                    }
                    '\n' -> endRow()
                    else -> cell.append(ch)
                }
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
