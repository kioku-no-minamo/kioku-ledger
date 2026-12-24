package com.kiokunominamo.ledger

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import kotlin.math.abs

/**
 * 实验性「离线 AI 账单导入」的纯逻辑（不依赖 Android，可直接在 JVM 上单测）。
 *
 * App 不调用任何 AI：用户把 [AiPrompt] 生成的提示词交给外部模型，再把模型输出的
 * JSON 信封通过分享 / 剪贴板 / 文件带回来。本文件只做：
 *  - 宽松提取 JSON 信封，但 JSON 语法本身严格解析（手写 parser，不引入依赖）；
 *  - 按 schema_version: 1 逐条校验必填字段与本地实体；
 *  - 把已知字段解析成可用于预填 / 入库的强类型草稿；
 *  - expected_total 对账与本地疑似重复提示（两者都不阻断）。
 *
 * 单条记录失败只进入 `reasons`（待手动补全），不会影响同批其他记录。
 */

internal enum class AiKind(val wire: String) {
    EXPENSE("expense"), INCOME("income"), TRANSFER("transfer");

    companion object {
        fun fromWire(raw: String?): AiKind? =
            entries.firstOrNull { it.wire == raw?.trim()?.lowercase(Locale.ROOT) }
    }
}

internal data class AiItem(val id: Long, val name: String, val label: String)

internal data class AiAccountItem(
    val id: Long,
    val name: String,
    val label: String,
    val groupKey: String,
    val groupLabel: String
)

internal data class AiContext(
    val baseCurrency: String,
    val currencyDecimals: Int,
    val expenseCategories: List<AiItem>,
    val incomeCategories: List<AiItem>,
    val accounts: List<AiAccountItem>,
    val projects: List<AiItem>,
    val merchants: List<AiItem>,
    val tags: List<AiItem>
) {
    fun categories(kind: AiKind): List<AiItem> = when (kind) {
        AiKind.INCOME -> incomeCategories
        else -> expenseCategories
    }
}

internal data class AiPromptSelection(
    val expenseCategories: Boolean = true,
    val incomeCategories: Boolean = true,
    val accounts: Boolean = true,
    val projects: Boolean = false,
    val tags: Boolean = false,
    val merchants: Boolean = false
)

internal enum class AiIssueCode {
    MISSING,
    INVALID,
    UNSUPPORTED_TYPE,
    UNMATCHED,
    AMBIGUOUS,
    SAME_ACCOUNTS,
    NOT_OBJECT
}

internal data class AiIssue(
    val code: AiIssueCode,
    val field: String = "",
    val value: String = ""
)

internal data class AiIgnored(val field: String, val value: String = "")

internal data class AiRecord(
    val index: Int,
    val kind: AiKind? = null,
    val amountMinor: Long? = null,
    val amountRaw: String? = null,
    val date: LocalDate? = null,
    val dateRaw: String? = null,
    val time: String = "",
    val categoryId: Long? = null,
    val accountId: Long? = null,
    val fromAccountId: Long? = null,
    val toAccountId: Long? = null,
    val projectId: Long? = null,
    val merchantId: Long? = null,
    val tagIds: List<Long> = emptyList(),
    val notInBudget: Boolean = false,
    val discountMinor: Long = 0L,
    val discountNote: String = "",
    val note: String = "",
    val reasons: List<AiIssue> = emptyList(),
    val ignored: List<AiIgnored> = emptyList(),
    val suspectedDuplicate: Boolean = false
) {
    val valid: Boolean get() = reasons.isEmpty()
    val key: Int get() = index
}

internal data class AiEnvelope(
    val schemaVersion: Int,
    val source: String? = null,
    val expectedTotalMinor: Long? = null,
    val records: List<AiRecord> = emptyList(),
    val currencyDecimals: Int = 2
) {
    val totalMinor: Long get() = records.sumOf { it.amountMinor ?: 0L }
    val expectedMismatch: Boolean
        get() = expectedTotalMinor != null && expectedTotalMinor != totalMinor
    val validCount: Int get() = records.count { it.valid }
    val rejectedCount: Int get() = records.count { !it.valid }
}

internal enum class AiParseCode {
    EMPTY,
    TOO_LARGE,
    NO_JSON,
    SCHEMA_MISSING,
    SCHEMA_UNSUPPORTED,
    RECORDS_MISSING,
    RECORDS_NOT_ARRAY,
    RECORDS_EMPTY
}

internal sealed class AiParseResult {
    data class Success(val envelope: AiEnvelope) : AiParseResult()
    data class Failure(val code: AiParseCode, val detail: String = "") : AiParseResult()
}

/** 本地已有记录的最小指纹；只用于非阻断的疑似重复提示。 */
internal data class AiExistingRecord(
    val date: String,
    val kind: AiKind,
    val amountMinor: Long,
    val accountId: Long,
    val fromAccountId: Long? = null
)

internal object AiImport {
    const val SCHEMA_VERSION = 1
    const val MAX_INPUT_CHARS = 2_000_000
    const val MAX_NOTE_CHARS = 2000
    const val MAX_SOURCE_CHARS = 120
    const val MAX_SHORT_CHARS = 120

    private val DATE_RE = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val TIME_RE = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")
    private val DATE_FMT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)

    // ------------------------------------------------------------------ public API

    fun parse(raw: String, ctx: AiContext, existing: List<AiExistingRecord> = emptyList()): AiParseResult {
        if (raw.isBlank()) return AiParseResult.Failure(AiParseCode.EMPTY)
        if (raw.length > MAX_INPUT_CHARS) return AiParseResult.Failure(AiParseCode.TOO_LARGE)
        val root = extractObject(raw) ?: return AiParseResult.Failure(AiParseCode.NO_JSON)

        val schemaValue = root.fields["schema_version"]
        if (schemaValue == null || schemaValue is AiJson.Null) {
            return AiParseResult.Failure(AiParseCode.SCHEMA_MISSING)
        }
        val schema = intValue(schemaValue)
            ?: return AiParseResult.Failure(AiParseCode.SCHEMA_UNSUPPORTED, brief(describe(schemaValue)))
        if (schema != SCHEMA_VERSION) {
            return AiParseResult.Failure(AiParseCode.SCHEMA_UNSUPPORTED, schema.toString())
        }

        val recordsValue = root.fields["records"]
        if (recordsValue == null || recordsValue is AiJson.Null) {
            return AiParseResult.Failure(AiParseCode.RECORDS_MISSING)
        }
        if (recordsValue !is AiJson.Arr) return AiParseResult.Failure(AiParseCode.RECORDS_NOT_ARRAY)
        if (recordsValue.items.isEmpty()) return AiParseResult.Failure(AiParseCode.RECORDS_EMPTY)

        val source = (root.fields["source"] as? AiJson.Str)?.value?.trim()
            ?.take(MAX_SOURCE_CHARS)?.takeIf { it.isNotEmpty() }
        val expected = when (val ev = root.fields["expected_total"]) {
            is AiJson.Str, is AiJson.Num -> numberText(ev)?.let { parseMajor(it, ctx.currencyDecimals) }
                ?.takeIf { it >= 0L }
            else -> null
        }

        val records = applyDuplicates(
            recordsValue.items.mapIndexed { i, v -> parseRecord(i, v, ctx) },
            existing
        )
        return AiParseResult.Success(
            AiEnvelope(
                schemaVersion = SCHEMA_VERSION,
                source = source,
                expectedTotalMinor = expected,
                records = records,
                currencyDecimals = ctx.currencyDecimals
            )
        )
    }

    /** 宽松定位 JSON 信封：支持前后解释文字、Markdown 代码围栏与 BOM。 */
    fun extractObject(raw: String): AiJson.Obj? {
        val text = raw.trim().removePrefix("\uFEFF")
        if (text.isEmpty()) return null
        val candidates = ArrayList<String>()
        candidates.add(text)
        Regex("```(?:json|JSON)?\\s*([\\s\\S]*?)```").findAll(text).forEach {
            candidates.add(it.groupValues[1].trim())
        }
        candidates.add(
            text.removePrefix("```json").removePrefix("```JSON").removePrefix("```").trim()
                .removeSuffix("```").trim()
        )
        var fallback: AiJson.Obj? = null
        for (c in candidates) {
            val v = tryParse(c) as? AiJson.Obj ?: continue
            if (v.fields.containsKey("schema_version") || v.fields.containsKey("records")) return v
            if (fallback == null) fallback = v
        }
        // 没有围栏、前后有说明文字：逐个尝试配对的 { ... } 片段。
        var start = text.indexOf('{')
        var tried = 0
        while (start >= 0 && tried++ < 800) {
            val chunk = balancedChunk(text, start)
            if (chunk != null) {
                val v = tryParse(chunk) as? AiJson.Obj
                if (v != null) {
                    if (v.fields.containsKey("schema_version") || v.fields.containsKey("records")) return v
                    if (fallback == null) fallback = v
                }
            }
            start = text.indexOf('{', start + 1)
        }
        return fallback
    }

    /** 把 JSON 字符串 / 数字金额解析为最小货币单位的整数；精度不符返回 null。 */
    fun parseMajor(raw: String, decimals: Int): Long? {
        val s = raw.trim()
        if (s.isEmpty() || s.length > 64) return null
        // 限制科学计数法指数，避免 BigDecimal.setScale 被超大指数拖入昂贵运算。
        val e = s.indexOfFirst { it == 'e' || it == 'E' }
        if (e >= 0) {
            val exp = s.substring(e + 1).removePrefix("+").toIntOrNull() ?: return null
            if (exp < -18 || exp > 18) return null
        }
        val b = try {
            BigDecimal(s)
        } catch (e: Exception) {
            return null
        }
        return try {
            b.setScale(decimals, RoundingMode.UNNECESSARY).movePointRight(decimals).longValueExact()
        } catch (e: Exception) {
            null
        }
    }

    fun normalizeTime(raw: String): String? = raw.trim().takeIf { TIME_RE.matches(it) }

    /** 本地已有凭证 → 疑似重复指纹；转账的 from 取插入顺序最后一条（Ledger.transfer 先写 to 再写 from）。 */
    fun existingRecords(entries: List<Entry>, accounts: Map<Long, Account>): List<AiExistingRecord> {
        val out = ArrayList<AiExistingRecord>()
        for (e in entries) {
            if (e.reversalOf != null) continue
            val expenseLegs = e.postings.filter { accounts[it.accountId]?.isExpenseSide == true }
            if (expenseLegs.size == 1) {
                val cat = accounts[expenseLegs[0].accountId] ?: continue
                val bal = e.postings.firstOrNull { accounts[it.accountId]?.isBalanceSide == true } ?: continue
                val amount = abs(expenseLegs[0].amountMinor)
                if (amount <= 0L) continue
                val kind = if (cat.ledgerType == AccType.INCOME) AiKind.INCOME else AiKind.EXPENSE
                out.add(AiExistingRecord(e.date, kind, amount, bal.accountId))
            } else if (expenseLegs.isEmpty() && e.postings.size == 2 &&
                e.postings.all { accounts[it.accountId]?.isBalanceSide == true }) {
                val amount = abs(e.postings[0].amountMinor)
                if (amount <= 0L) continue
                val from = e.postings.last().accountId
                out.add(AiExistingRecord(e.date, AiKind.TRANSFER, amount, from, from))
            }
        }
        return out
    }

    fun applyDuplicates(records: List<AiRecord>, existing: List<AiExistingRecord>): List<AiRecord> =
        records.map { it.copy(suspectedDuplicate = isDuplicate(it, existing)) }

    fun isDuplicate(r: AiRecord, existing: List<AiExistingRecord>): Boolean {
        val kind = r.kind ?: return false
        val day = r.date?.toString() ?: return false
        val amount = r.amountMinor ?: return false
        return when (kind) {
            AiKind.EXPENSE, AiKind.INCOME -> {
                val acc = r.accountId ?: return false
                existing.any {
                    it.kind == kind && it.date == day && it.amountMinor == amount && it.accountId == acc
                }
            }
            AiKind.TRANSFER -> {
                val from = r.fromAccountId ?: return false
                existing.any {
                    it.kind == AiKind.TRANSFER && it.date == day && it.amountMinor == amount &&
                        it.fromAccountId == from
                }
            }
        }
    }

    /** 编辑后的记录重新计算重复标记；不改原因（编辑器只允许产生合法值）。 */
    fun replaceRecord(
        env: AiEnvelope,
        record: AiRecord,
        existing: List<AiExistingRecord>
    ): AiEnvelope = env.copy(records = env.records.map {
        if (it.index == record.index) record.copy(suspectedDuplicate = isDuplicate(record, existing)) else it
    })

    // ------------------------------------------------------------------ parser

    private fun parseRecord(i: Int, value: AiJson, ctx: AiContext): AiRecord {
        if (value !is AiJson.Obj) {
            return AiRecord(i, reasons = listOf(AiIssue(AiIssueCode.NOT_OBJECT, value = brief(describe(value)))))
        }
        val m = value.fields
        val reasons = ArrayList<AiIssue>()
        val ignored = ArrayList<AiIgnored>()

        // type
        val typeVal = m["type"]
        val kind: AiKind?
        if (typeVal == null || typeVal is AiJson.Null) {
            kind = null
            reasons.add(AiIssue(AiIssueCode.MISSING, "type"))
        } else if (typeVal !is AiJson.Str) {
            kind = null
            reasons.add(AiIssue(AiIssueCode.INVALID, "type", brief(describe(typeVal))))
        } else {
            kind = AiKind.fromWire(typeVal.value)
            if (kind == null) {
                reasons.add(AiIssue(AiIssueCode.UNSUPPORTED_TYPE, "type", brief(typeVal.value.trim())))
            }
        }

        // amount
        val amountVal = m["amount"]
        var amountMinor: Long? = null
        var amountRaw: String? = null
        if (amountVal == null || amountVal is AiJson.Null) {
            reasons.add(AiIssue(AiIssueCode.MISSING, "amount"))
        } else {
            val raw = numberText(amountVal)
            amountRaw = raw?.let { brief(it) }
            val parsed = raw?.let { parseMajor(it, ctx.currencyDecimals) }
            if (parsed == null || parsed <= 0L) {
                reasons.add(AiIssue(AiIssueCode.INVALID, "amount", brief(raw ?: describe(amountVal))))
            } else {
                amountMinor = parsed
            }
        }

        // date（绝不默认填今天）
        val dateVal = m["date"]
        var date: LocalDate? = null
        var dateRaw: String? = null
        if (dateVal == null || dateVal is AiJson.Null) {
            reasons.add(AiIssue(AiIssueCode.MISSING, "date"))
        } else if (dateVal !is AiJson.Str) {
            dateRaw = brief(describe(dateVal))
            reasons.add(AiIssue(AiIssueCode.INVALID, "date", dateRaw))
        } else {
            val s = dateVal.value.trim()
            dateRaw = brief(s)
            val d = parseDate(s)
            if (d == null) reasons.add(AiIssue(AiIssueCode.INVALID, "date", dateRaw))
            else date = d
        }

        // time（非法 / 缺失只忽略）
        val timeVal = m["time"]
        var time = ""
        if (timeVal != null && timeVal !is AiJson.Null) {
            val s = (timeVal as? AiJson.Str)?.value?.trim()
            val norm = s?.let { normalizeTime(it) }
            if (norm == null) ignored.add(AiIgnored("time", brief(s ?: describe(timeVal))))
            else time = norm
        }

        // category / account / from_account / to_account
        var categoryId: Long? = null
        var accountId: Long? = null
        var fromAccountId: Long? = null
        var toAccountId: Long? = null
        if (kind == AiKind.EXPENSE || kind == AiKind.INCOME) {
            categoryId = matchCategory(kind, m["category"], reasons, ctx)
            accountId = matchAccount(m["account"], "account", reasons, ctx)
        } else if (kind == AiKind.TRANSFER) {
            fromAccountId = matchAccount(m["from_account"], "from_account", reasons, ctx)
            toAccountId = matchAccount(m["to_account"], "to_account", reasons, ctx)
            if (fromAccountId != null && toAccountId != null && fromAccountId == toAccountId) {
                reasons.add(AiIssue(AiIssueCode.SAME_ACCOUNTS, "to_account"))
            }
        }

        // note
        val noteVal = m["note"]
        val note = when (noteVal) {
            null, is AiJson.Null -> ""
            is AiJson.Str -> noteVal.value.trim().take(MAX_NOTE_CHARS)
            else -> {
                ignored.add(AiIgnored("note", brief(describe(noteVal))))
                ""
            }
        }

        // discount（只对 expense 生效）
        var discountMinor = 0L
        var discountNote = ""
        val discountVal = m["discount"]
        if (discountVal != null && discountVal !is AiJson.Null) {
            if (kind == AiKind.EXPENSE) {
                val d = discountVal as? AiJson.Obj
                if (d == null) {
                    ignored.add(AiIgnored("discount", brief(describe(discountVal))))
                } else {
                    val raw = numberText(d.fields["amount"])
                    val minor = raw?.let { parseMajor(it, ctx.currencyDecimals) }
                    if (minor == null || minor <= 0L) {
                        ignored.add(AiIgnored("discount", brief(raw ?: describe(d.fields["amount"] ?: AiJson.Null))))
                    } else {
                        discountMinor = minor
                        val nv = d.fields["note"]
                        discountNote = when (nv) {
                            null, is AiJson.Null -> ""
                            is AiJson.Str -> nv.value.trim().take(MAX_NOTE_CHARS)
                            else -> {
                                ignored.add(AiIgnored("discount.note", brief(describe(nv))))
                                ""
                            }
                        }
                    }
                }
            } else {
                ignored.add(AiIgnored("discount", brief(describe(discountVal))))
            }
        }

        // not_in_budget（严格布尔；只对 expense 生效）
        val budgetVal = m["not_in_budget"]
        var notInBudget = false
        if (budgetVal != null && budgetVal !is AiJson.Null) {
            if (kind == AiKind.EXPENSE) {
                if (budgetVal is AiJson.Bool) notInBudget = budgetVal.value
                else ignored.add(AiIgnored("not_in_budget", brief(describe(budgetVal))))
            } else {
                ignored.add(AiIgnored("not_in_budget", brief(describe(budgetVal))))
            }
        }

        // project / merchant（转账不显示维度；未命中只忽略）
        val projectId = if (kind == AiKind.TRANSFER) {
            ignoreIfPresent(m["project"], "project", ignored)
            null
        } else matchOptional(m["project"], "project", ctx.projects, ignored)
        val merchantId = if (kind == AiKind.TRANSFER) {
            ignoreIfPresent(m["merchant"], "merchant", ignored)
            null
        } else matchOptional(m["merchant"], "merchant", ctx.merchants, ignored)

        // tags：每个字符串独立匹配；未命中 / 类型错误只忽略
        val tagIds = ArrayList<Long>()
        val tagsVal = m["tags"]
        if (tagsVal != null && tagsVal !is AiJson.Null) {
            if (tagsVal !is AiJson.Arr) {
                ignored.add(AiIgnored("tags", brief(describe(tagsVal))))
            } else {
                for (item in tagsVal.items) {
                    if (item !is AiJson.Str) {
                        ignored.add(AiIgnored("tags", brief(describe(item))))
                        continue
                    }
                    val raw = item.value.trim()
                    when (val hit = findNamed(ctx.tags, raw)) {
                        is Hit.One -> if (hit.id !in tagIds) tagIds.add(hit.id)
                        else -> ignored.add(AiIgnored("tags", brief(raw)))
                    }
                }
            }
        }

        return AiRecord(
            index = i,
            kind = kind,
            amountMinor = amountMinor,
            amountRaw = amountRaw,
            date = date,
            dateRaw = dateRaw,
            time = time,
            categoryId = categoryId,
            accountId = accountId,
            fromAccountId = fromAccountId,
            toAccountId = toAccountId,
            projectId = projectId,
            merchantId = merchantId,
            tagIds = tagIds,
            notInBudget = notInBudget,
            discountMinor = discountMinor,
            discountNote = discountNote,
            note = note,
            reasons = reasons,
            ignored = ignored
        )
    }

    private fun matchCategory(
        kind: AiKind,
        v: AiJson?,
        reasons: MutableList<AiIssue>,
        ctx: AiContext
    ): Long? {
        val raw = validateRequiredString(v, "category", reasons) ?: return null
        return when (val hit = findCategory(ctx.categories(kind), raw)) {
            is Hit.One -> hit.id
            is Hit.None -> {
                reasons.add(AiIssue(AiIssueCode.UNMATCHED, "category", brief(raw)))
                null
            }
            is Hit.Many -> {
                reasons.add(AiIssue(AiIssueCode.AMBIGUOUS, "category", brief(raw)))
                null
            }
        }
    }

    private fun matchAccount(
        v: AiJson?,
        field: String,
        reasons: MutableList<AiIssue>,
        ctx: AiContext
    ): Long? {
        val raw = validateRequiredString(v, field, reasons) ?: return null
        return when (val hit = findAccount(ctx.accounts, raw)) {
            is Hit.One -> hit.id
            is Hit.None -> {
                reasons.add(AiIssue(AiIssueCode.UNMATCHED, field, brief(raw)))
                null
            }
            is Hit.Many -> {
                reasons.add(AiIssue(AiIssueCode.AMBIGUOUS, field, brief(raw)))
                null
            }
        }
    }

    private fun validateRequiredString(v: AiJson?, field: String, reasons: MutableList<AiIssue>): String? {
        if (v == null || v is AiJson.Null) {
            reasons.add(AiIssue(AiIssueCode.MISSING, field))
            return null
        }
        if (v !is AiJson.Str) {
            reasons.add(AiIssue(AiIssueCode.INVALID, field, brief(describe(v))))
            return null
        }
        val s = v.value.trim()
        if (s.isEmpty()) {
            reasons.add(AiIssue(AiIssueCode.INVALID, field, ""))
            return null
        }
        return s
    }

    private fun matchOptional(
        v: AiJson?,
        field: String,
        candidates: List<AiItem>,
        ignored: MutableList<AiIgnored>
    ): Long? {
        if (v == null || v is AiJson.Null) return null
        val s = (v as? AiJson.Str)?.value?.trim()
        if (s.isNullOrEmpty()) {
            ignored.add(AiIgnored(field, brief(s ?: describe(v))))
            return null
        }
        return when (val hit = findNamed(candidates, s)) {
            is Hit.One -> hit.id
            else -> {
                ignored.add(AiIgnored(field, brief(s)))
                null
            }
        }
    }

    private fun ignoreIfPresent(v: AiJson?, field: String, ignored: MutableList<AiIgnored>) {
        if (v == null || v is AiJson.Null) return
        val s = (v as? AiJson.Str)?.value?.trim()
        ignored.add(AiIgnored(field, brief(s ?: describe(v))))
    }

    // ------------------------------------------------------------------ matching

    private sealed class Hit {
        data class One(val id: Long) : Hit()
        object None : Hit()
        object Many : Hit()
    }

    private fun norm(s: String): String =
        Normalizer.normalize(s.trim(), Normalizer.Form.NFKC).lowercase(Locale.ROOT)

    private fun findNamed(items: List<AiItem>, raw: String): Hit {
        val wanted = norm(raw)
        if (wanted.isEmpty()) return Hit.None
        val ids = items.filter { norm(it.label) == wanted || norm(it.name) == wanted }
            .map { it.id }.distinct()
        return when (ids.size) {
            0 -> Hit.None
            1 -> Hit.One(ids[0])
            else -> Hit.Many
        }
    }

    private fun findCategory(items: List<AiItem>, raw: String): Hit = findNamed(items, raw)

    private fun findAccount(items: List<AiAccountItem>, raw: String): Hit {
        val wanted = norm(raw)
        if (wanted.isEmpty()) return Hit.None
        val direct = items.filter { norm(it.label) == wanted || norm(it.name) == wanted }
            .map { it.id }.distinct()
        if (direct.size == 1) return Hit.One(direct[0])
        if (direct.size > 1) return Hit.Many
        // 「分组名 / 账户名」消歧（也接受原始 groupKey）。
        val parts = raw.split('/', '／', limit = 2)
        if (parts.size != 2) return Hit.None
        val g = norm(parts[0])
        val n = norm(parts[1])
        if (g.isEmpty() || n.isEmpty()) return Hit.None
        val ids = items.filter {
            (norm(it.groupLabel) == g || norm(it.groupKey) == g) &&
                (norm(it.label) == n || norm(it.name) == n)
        }.map { it.id }.distinct()
        return when (ids.size) {
            0 -> Hit.None
            1 -> Hit.One(ids[0])
            else -> Hit.Many
        }
    }

    // ------------------------------------------------------------------ helpers

    private fun parseDate(raw: String): LocalDate? {
        if (!DATE_RE.matches(raw)) return null
        return try {
            LocalDate.parse(raw, DATE_FMT)
        } catch (e: Exception) {
            null
        }
    }

    private fun numberText(v: AiJson?): String? = when (v) {
        is AiJson.Str -> v.value.trim()
        is AiJson.Num -> v.raw
        else -> null
    }

    private fun intValue(v: AiJson): Int? {
        if (v !is AiJson.Num) return null
        return try {
            BigDecimal(v.raw).intValueExact()
        } catch (e: Exception) {
            null
        }
    }

    private fun describe(v: AiJson?): String = when (v) {
        null, is AiJson.Null -> "null"
        is AiJson.Str -> v.value
        is AiJson.Num -> v.raw
        is AiJson.Bool -> v.value.toString()
        is AiJson.Obj -> "{…}"
        is AiJson.Arr -> "[…]"
    }

    private fun brief(s: String): String {
        val oneLine = s.replace("\n", " ").replace("\r", " ").trim()
        return if (oneLine.length <= MAX_SHORT_CHARS) oneLine else oneLine.take(MAX_SHORT_CHARS) + "…"
    }

    private fun tryParse(s: String): AiJson? = try {
        AiJsonParser.parse(s)
    } catch (e: Exception) {
        null
    }

    private fun balancedChunk(s: String, start: Int): String? {
        if (start !in s.indices || s[start] != '{') return null
        var depth = 0
        var inStr = false
        var esc = false
        for (i in start until s.length) {
            val ch = s[i]
            if (inStr) {
                if (esc) esc = false
                else if (ch == '\\') esc = true
                else if (ch == '"') inStr = false
                continue
            }
            when (ch) {
                '"' -> inStr = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return s.substring(start, i + 1)
                }
            }
        }
        return null
    }

    // 所有单引号都不行，都是标准 JSON 双引号；这里故意不做「智能引号」宽松解析。

    /**
     * 无依赖的严格 JSON 解析器（RFC 8259）：不接受注释、尾逗号、单引号或未转义控制字符。
     * 这一层的严格是「确定性入库」的第一道门；宽松只发生在信封定位。
     */
    private object AiJsonParser {
        fun parse(s: String): AiJson {
            val p = P(s)
            p.ws()
            val v = p.value(0)
            p.ws()
            if (p.i != s.length) p.fail("trailing data")
            return v
        }

        private class P(val s: String) {
            var i = 0
            fun fail(msg: String): Nothing = throw IllegalArgumentException("$msg @ $i")
            fun ws() {
                while (i < s.length && (s[i] == ' ' || s[i] == '\n' || s[i] == '\r' || s[i] == '\t')) i++
            }
            fun value(depth: Int): AiJson {
                if (depth > 64) fail("too deep")
                if (i >= s.length) fail("eof")
                return when (s[i]) {
                    '{' -> obj(depth + 1)
                    '[' -> arr(depth + 1)
                    '"' -> AiJson.Str(str())
                    't' -> literal("true", AiJson.Bool(true))
                    'f' -> literal("false", AiJson.Bool(false))
                    'n' -> literal("null", AiJson.Null)
                    '-', in '0'..'9' -> AiJson.Num(num())
                    else -> fail("unexpected char")
                }
            }
            fun obj(depth: Int): AiJson.Obj {
                i++
                val out = LinkedHashMap<String, AiJson>()
                ws()
                if (i < s.length && s[i] == '}') {
                    i++
                    return AiJson.Obj(out)
                }
                while (true) {
                    ws()
                    if (i >= s.length || s[i] != '"') fail("object key")
                    val k = str()
                    ws()
                    if (i >= s.length || s[i] != ':') fail("colon")
                    i++
                    ws()
                    out[k] = value(depth)
                    ws()
                    if (i >= s.length) fail("object eof")
                    when (s[i]) {
                        ',' -> i++
                        '}' -> {
                            i++
                            return AiJson.Obj(out)
                        }
                        else -> fail("object separator")
                    }
                }
            }
            fun arr(depth: Int): AiJson.Arr {
                i++
                val out = ArrayList<AiJson>()
                ws()
                if (i < s.length && s[i] == ']') {
                    i++
                    return AiJson.Arr(out)
                }
                while (true) {
                    ws()
                    out.add(value(depth))
                    ws()
                    if (i >= s.length) fail("array eof")
                    when (s[i]) {
                        ',' -> i++
                        ']' -> {
                            i++
                            return AiJson.Arr(out)
                        }
                        else -> fail("array separator")
                    }
                }
            }
            fun str(): String {
                if (s[i] != '"') fail("quote")
                i++
                val b = StringBuilder()
                while (i < s.length) {
                    val ch = s[i++]
                    when {
                        ch == '"' -> return b.toString()
                        ch == '\\' -> {
                            if (i >= s.length) fail("escape eof")
                            when (val e = s[i++]) {
                                '"' -> b.append('"')
                                '\\' -> b.append('\\')
                                '/' -> b.append('/')
                                'b' -> b.append('\b')
                                'f' -> b.append('\u000C')
                                'n' -> b.append('\n')
                                'r' -> b.append('\r')
                                't' -> b.append('\t')
                                'u' -> {
                                    if (i + 4 > s.length) fail("unicode")
                                    val h = s.substring(i, i + 4)
                                    if (!h.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) fail("unicode")
                                    b.append(h.toInt(16).toChar())
                                    i += 4
                                }
                                else -> fail("escape $e")
                            }
                        }
                        ch.code < 0x20 -> fail("control")
                        else -> b.append(ch)
                    }
                }
                fail("string eof")
            }
            fun num(): String {
                val start = i
                if (s[i] == '-') i++
                if (i >= s.length) fail("number")
                if (s[i] == '0') {
                    i++
                    if (i < s.length && s[i] in '0'..'9') fail("leading zero")
                } else if (s[i] in '1'..'9') {
                    while (i < s.length && s[i] in '0'..'9') i++
                } else fail("number digit")
                if (i < s.length && s[i] == '.') {
                    i++
                    if (i >= s.length || s[i] !in '0'..'9') fail("fraction")
                    while (i < s.length && s[i] in '0'..'9') i++
                }
                if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
                    i++
                    if (i < s.length && (s[i] == '+' || s[i] == '-')) i++
                    if (i >= s.length || s[i] !in '0'..'9') fail("exponent")
                    while (i < s.length && s[i] in '0'..'9') i++
                }
                return s.substring(start, i)
            }
            fun literal(word: String, v: AiJson): AiJson {
                if (!s.startsWith(word, i)) fail("literal")
                i += word.length
                return v
            }
        }
    }
}

/** 内部 JSON 值类型；只用于 AI 导入的严格解析，不依赖 org.json。 */
internal sealed class AiJson {
    data class Obj(val fields: Map<String, AiJson>) : AiJson()
    data class Arr(val items: List<AiJson>) : AiJson()
    data class Str(val value: String) : AiJson()
    data class Num(val raw: String) : AiJson()
    data class Bool(val value: Boolean) : AiJson()
    object Null : AiJson()
}

/** 给 [AiPrompt] 用的账户提示名：重名时输出「分组 / 账户」，与校验的消歧格式一致。 */
internal fun aiAccountPromptName(account: AiAccountItem, all: List<AiAccountItem>): String {
    fun n(s: String) = Normalizer.normalize(s.trim(), Normalizer.Form.NFKC).lowercase(Locale.ROOT)
    val dup = all.count { n(it.label) == n(account.label) } > 1
    return if (dup) "${account.groupLabel} / ${account.label}" else account.label
}

internal object AiPrompt {
    private const val NONE = "未提供列表，无法确定时填 null"

    fun build(ctx: AiContext, selection: AiPromptSelection = AiPromptSelection()): String {
        val expense = if (selection.expenseCategories) labels(ctx.expenseCategories) else NONE
        val income = if (selection.incomeCategories) labels(ctx.incomeCategories) else NONE
        val accounts = if (selection.accounts) {
            ctx.accounts.takeIf { it.isNotEmpty() }?.joinToString("、") { aiAccountPromptName(it, ctx.accounts) } ?: NONE
        } else NONE
        val projects = if (selection.projects) labels(ctx.projects) else NONE
        val tags = if (selection.tags) labels(ctx.tags) else NONE
        val merchants = if (selection.merchants) labels(ctx.merchants) else NONE
        val dec = ctx.currencyDecimals

        return """
你是账单结构化提取器。请根据我随后提供的账单文本、CSV 或截图，提取交易记录并严格按以下 JSON 格式输出。

【输出要求】
1. 只输出一个 ```json 代码块，不要包含任何解释、寒暄或多余文字。
2. 顶层信封固定为：
   - "schema_version": 1
   - "source": 识别到的来源简写（如 "alipay"、"wechat"、"receipt"），不确定填 null
   - "expected_total": 若输入为同一张订单/小票拆出的多笔同类型交易，填该单最终实付总额字符串（如 "45.00"）；若为多笔无关账单混导，填 null
   - "records": 交易数组

【单条记录字段】
- "type" (必填): 仅限 "expense"、"income"、"transfer"
- "amount" (必填): 实付金额的十进制字符串（必须 > 0，保留 $dec 位小数，如 "18.00"）。严禁填入原价；若为外币且没有本位币实付金额，必须填 null。
- "date" (必填): "YYYY-MM-DD"。如果账单没有明确日期，必须填 null，严禁猜测当天日期。
- "time" (可选): "HH:mm"（24 小时制），没有则填 null。
- "category" (expense/income 必填，transfer 忽略): 必须从下方提供的对应列表原样选择；无法确定或列表未提供时填 null。
- "account" (expense/income 必填): 必须从下方提供的账户列表原样选择；无法确定或未提供时填 null。
- "from_account" / "to_account" (仅 transfer 必填): 均须从下方账户列表原样选择；无法确定填 null。
- "project" (可选): 项目归属；无法确定或未匹配列表填 null。
- "merchant" (可选): 商户名称；无法确定填 null。
- "tags" (可选): 字符串数组；无法确定填 null。
- "not_in_budget" (可选): 布尔值 true/false，不确定填 null。
- "discount" (可选): 对象 {"amount": "优惠金额字符串(>0)", "note": "优惠说明或null"}。仅作展示记录，不影响 amount。无优惠或优惠为 0 时填 null。
- "note" (可选): 商品名称或简短备注；不确定填 null。

【拆分与优惠分摊规则】
1. 同一张小票/订单包含多个商品时，按商品拆分为多条独立记录写入 records。
2. 存在整单满减、红包或优惠券时，按各商品原价比例分摊优惠到每条的 discount.amount，并确保每条 amount = 商品原价 - 分摊优惠；若出现 0.01 舍入尾差，将差额调整到最后一项，保证所有记录 amount 之和等于整单实付总额。
3. 严禁编造任何未出现的金额、日期、账户或科目；不确定一律填 null。
4. 遇到退款记录时，若无法确定应归入哪种类型与科目，将 type 或 category 设为 null。

【当前账本上下文（由用户选择注入）】
- 本位币: ${ctx.baseCurrency}
- 支出科目 (expense category): $expense
- 收入科目 (income category): $income
- 账户列表 (account): $accounts
- 项目列表 (project): $projects
- 标签列表 (tags): $tags
- 常用商户 (merchant): $merchants

以下是我要解析的账单内容：
```
""".trimIndent()
    }

    private fun labels(items: List<AiItem>): String =
        items.takeIf { it.isNotEmpty() }?.joinToString("、") { it.label } ?: NONE
}
