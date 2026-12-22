package com.kiokunominamo.ledger

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase

/**
 * Kioku CSV 包 → 当前账本的预演与合并（3.92 引入；schema 跟随 Ledger.SCHEMA，当前 18）。
 *
 * 以稳定 uid 为第一身份：
 * - 包里有、账本没有 → 新增；
 * - 同 uid 且内容一致 → 不变（重复导入同一文件不产生任何写入）；
 * - 同 uid 内容不同且包里的 updatedAt 不旧于本地 → 更新；
 * - 本地更新（updatedAt 更新）→ 保留本地，标记冲突；不静默覆盖用户之后改过的账。
 * 旧账本在 schema 17 迁移时已给每行回填 uid，因此「老账本 + 新包」按 uid 合并；
 * 旧版 Sprouts 超级 CSV（无 uid）另走旧导入器 / 外部预览。
 *
 * 合并不会删除账本里多出来的行（不是 restore 镜像）；空账本导入即完整恢复。
 */
data class KiokuEntryPlan(
    val uid: String,
    val action: KiokuAction,
    val date: String,
    val time: String,
    val memo: String,
    val kind: String,
    val amountMinor: Long,
    val categories: List<String>,
    val accounts: List<String>,
    val localId: Long?,
    val bundleUpdatedAt: Long,
    val localUpdatedAt: Long
)

enum class KiokuAction { ADD, UPDATE, SAME, KEEP_LOCAL }

data class KiokuImportPlan(
    val blocked: String? = null,
    val entries: List<KiokuEntryPlan> = emptyList(),
    val accountsAdd: Int = 0,
    val accountsUpdate: Int = 0,
    val accountsSame: Int = 0,
    val accountsKeep: Int = 0,
    val projectsAdd: Int = 0,
    val projectsUpdate: Int = 0,
    val merchantsAdd: Int = 0,
    val merchantsUpdate: Int = 0,
    val tagsAdd: Int = 0,
    val tagsUpdate: Int = 0,
    val budgetsAdd: Int = 0,
    val budgetsUpdate: Int = 0,
    val rulesAdd: Int = 0,
    val rulesUpdate: Int = 0,
    val rateHistoryAdd: Int = 0,
    val baseCurrencyBefore: String = BASE_DEFAULT,
    val baseCurrencyAfter: String = BASE_DEFAULT,
    val legacyBudgetBefore: String = "",
    val legacyBudgetAfter: String = "",
    val hadEntries: Boolean = false
) {
    val addCount: Int get() = entries.count { it.action == KiokuAction.ADD }
    val updateCount: Int get() = entries.count { it.action == KiokuAction.UPDATE }
    val sameCount: Int get() = entries.count { it.action == KiokuAction.SAME }
    val keepCount: Int get() = entries.count { it.action == KiokuAction.KEEP_LOCAL }
}

data class KiokuApplyResult(
    val blocked: String? = null,
    val added: Int = 0,
    val updated: Int = 0,
    val same: Int = 0,
    val keptLocal: Int = 0,
    val excluded: Int = 0,
    val accountsAdded: Int = 0,
    val accountsUpdated: Int = 0
)

private fun accountCore(a: MAccount): String = listOf(
    a.name, a.type.name, a.parentUid, b(a.isGroup), b(a.archived), b(a.deleted),
    a.sortOrder.toString(), a.legacyKey, a.channel, a.currency, a.groupKey
).joinToString("\u001f")

private fun projectCore(p: MProject): String = listOf(p.name, b(p.archived), p.sortOrder.toString()).joinToString("\u001f")
private fun merchantCore(m: MMerchant): String = listOf(m.name, b(m.archived)).joinToString("\u001f")
private fun tagCore(t: MTag): String = t.name
private fun budgetCore(x: MBudget): String = listOf(x.accountUid, x.month, x.amountMinor.toString()).joinToString("\u001f")
private fun ruleCore(r: MRule): String = listOf(
    r.name, r.categoryUid, r.accountUid, r.amountMinor.toString(), r.memo, r.freq,
    r.dayOfMonth.toString(), r.monthOfYear.toString(), r.weekday.toString(),
    r.totalCount.toString(), r.doneCount.toString(), r.nextDate, b(r.active)
).joinToString("\u001f")

private fun b(v: Boolean): String = if (v) "1" else "0"

private fun entryCore(e: MEntry): String = listOf(
    e.date, e.time, e.memo, e.baseCurrency, b(e.notInBudget), e.discountMinor.toString(),
    e.discountNote, e.reversalOfUid, e.refundOfUid, e.feeOfUid
).joinToString("\u001f")

/** 比较凭证内容（忽略 updatedAt，但包含分录 uid/顺序、标签和链接）。 */
private fun entrySig(bundle: MBundle, e: MEntry): String {
    val posts = bundle.postings.filter { it.entryUid == e.uid }.sortedBy { it.lineNo }
    val pSig = posts.joinToString("\n") {
        listOf(it.uid, it.lineNo.toString(), it.accountUid, it.amountMinor.toString(), it.origMinor.toString(),
            it.origCurrency, it.rateMicro.toString(), it.projectUid, it.merchantUid).joinToString("\u001f")
    }
    val postUids = posts.map { it.uid }.toSet()
    val et = bundle.entryTags.filter { it.first == e.uid }.map { it.second }.sorted()
    val pt = bundle.postingTags.filter { it.first in postUids }.map { it.first + ">" + it.second }.sorted()
    return entryCore(e) + "\u001e" + pSig + "\u001e" + et.joinToString(",") + "\u001e" + pt.joinToString(",")
}

object KiokuImport {

    fun preview(store: Store, bundle: MBundle): KiokuImportPlan {
        val local = store.exportKiokuBundle()
        val had = local.entries.isNotEmpty()
        val blocked = if (had && local.baseCurrency != bundle.baseCurrency) "base_currency" else null

        val localAcc = local.accounts.associateBy { it.uid }
        val localProj = local.projects.associateBy { it.uid }
        val localMerch = local.merchants.associateBy { it.uid }
        val localTag = local.tags.associateBy { it.uid }
        val localRule = local.rules.associateBy { it.uid }
        val localBudgetUid = local.budgets.associateBy { it.uid }
        val localBudgetNatural = local.budgets.associateBy { it.accountUid + "\u001f" + it.month }
        val localHist = local.rateHistory.associateBy { it.uid }
        val localEntry = local.entries.associateBy { it.uid }

        fun newer(incoming: Long, existing: Long) = incoming >= existing

        var aAdd = 0; var aUpd = 0; var aSame = 0; var aKeep = 0
        for (a in bundle.accounts) {
            val l = localAcc[a.uid]
            when {
                l == null -> aAdd++
                accountCore(l) == accountCore(a) -> aSame++
                newer(a.updatedAt, l.updatedAt) -> aUpd++
                else -> aKeep++
            }
        }
        var pAdd = 0; var pUpd = 0
        for (p in bundle.projects) {
            val l = localProj[p.uid]
            if (l == null) pAdd++ else if (projectCore(l) != projectCore(p) && newer(p.updatedAt, l.updatedAt)) pUpd++
        }
        var mAdd = 0; var mUpd = 0
        for (m in bundle.merchants) {
            val l = localMerch[m.uid]
            if (l == null) mAdd++ else if (merchantCore(l) != merchantCore(m) && newer(m.updatedAt, l.updatedAt)) mUpd++
        }
        var tAdd = 0; var tUpd = 0
        for (t in bundle.tags) {
            val l = localTag[t.uid]
            if (l == null) tAdd++ else if (tagCore(l) != tagCore(t) && newer(t.updatedAt, l.updatedAt)) tUpd++
        }

        var bAdd = 0; var bUpd = 0
        for (x in bundle.budgets) {
            val l = localBudgetUid[x.uid] ?: localBudgetNatural[x.accountUid + "\u001f" + x.month]
            if (l == null) bAdd++
            else if (budgetCore(l) != budgetCore(x) && newer(x.updatedAt, l.updatedAt)) bUpd++
        }
        var rAdd = 0; var rUpd = 0
        for (x in bundle.rules) {
            val l = localRule[x.uid]
            if (l == null) rAdd++
            else if (ruleCore(l) != ruleCore(x) && newer(x.updatedAt, l.updatedAt)) rUpd++
        }
        var hAdd = 0
        for (x in bundle.rateHistory) if (x.uid !in localHist) hAdd++

        val entries = bundle.entries.map { e ->
            val l = localEntry[e.uid]
            val action = when {
                l == null -> KiokuAction.ADD
                entrySig(local, l) == entrySig(bundle, e) -> KiokuAction.SAME
                newer(e.updatedAt, l.updatedAt) && blocked == null -> KiokuAction.UPDATE
                else -> KiokuAction.KEEP_LOCAL
            }
            val kind: String
            val categories: List<String>
            val accounts: List<String>
            val ePosts = bundle.postings.filter { it.entryUid == e.uid }.sortedBy { it.lineNo }
            val expenseSide = ePosts.filter { p ->
                val t = bundle.accounts.firstOrNull { it.uid == p.accountUid }?.type
                t == AccType.EXPENSE || t == AccType.INCOME
            }
            if (e.refundOfUid.isNotEmpty()) kind = "refund"
            else if (e.reversalOfUid.isNotEmpty()) kind = "reversal"
            else if (expenseSide.any { p -> bundle.accounts.firstOrNull { it.uid == p.accountUid }?.type == AccType.INCOME }) kind = "income"
            else if (expenseSide.isNotEmpty()) kind = "expense"
            else kind = "transfer"
            categories = expenseSide.mapNotNull { p -> bundle.accounts.firstOrNull { it.uid == p.accountUid }?.name }.distinct()
            accounts = ePosts.filter { p -> expenseSide.none { it.uid == p.uid } }
                .mapNotNull { p -> bundle.accounts.firstOrNull { it.uid == p.accountUid }?.name }.distinct()
            val amount = when (kind) {
                "expense", "income", "refund", "reversal" ->
                    expenseSide.sumOf { kotlin.math.abs(it.amountMinor) }
                else -> ePosts.map { p ->
                    // 预览金额取经济方向的借方（转入）腿；信用方向的信用卡原始余额符号相反。
                    val a = bundle.accounts.firstOrNull { it.uid == p.accountUid }
                    p.amountMinor * (a?.balanceSign ?: 1L)
                }.filter { it > 0L }.sum()
            }
            KiokuEntryPlan(
                uid = e.uid, action = action, date = e.date, time = e.time, memo = e.memo,
                kind = kind, amountMinor = amount, categories = categories, accounts = accounts,
                localId = null,
                bundleUpdatedAt = e.updatedAt, localUpdatedAt = l?.updatedAt ?: 0L
            )
        }
        return KiokuImportPlan(
            blocked = blocked, entries = entries,
            accountsAdd = aAdd, accountsUpdate = aUpd, accountsSame = aSame, accountsKeep = aKeep,
            projectsAdd = pAdd, projectsUpdate = pUpd,
            merchantsAdd = mAdd, merchantsUpdate = mUpd,
            tagsAdd = tAdd, tagsUpdate = tUpd,
            budgetsAdd = bAdd, budgetsUpdate = bUpd,
            rulesAdd = rAdd, rulesUpdate = rUpd,
            rateHistoryAdd = hAdd,
            baseCurrencyBefore = local.baseCurrency,
            baseCurrencyAfter = if (had) local.baseCurrency else bundle.baseCurrency,
            legacyBudgetBefore = local.settings["legacy_budget"] ?: "0",
            legacyBudgetAfter = if (had && local.entries.isEmpty()) bundle.settings["legacy_budget"] ?: "0"
            else if (had && (local.settings["legacy_budget"]?.toDoubleOrNull() ?: 0.0) == 0.0) bundle.settings["legacy_budget"] ?: "0"
            else local.settings["legacy_budget"] ?: "0",
            hadEntries = had
        )
    }

    /**
     * 合并执行。默认与 [preview] 同一套规则；[excludeEntryUids] 是预览里被用户取消勾选的凭证。
     * 整个写入在一个 SQLite 事务里；任何失败回滚。
     * [editedUpdatedAt] 非空时，把这些 uid 的 updatedAt 视为“用户刚编辑”，从而覆盖本地旧版本。
     */
    fun apply(
        store: Store,
        bundle: MBundle,
        excludeEntryUids: Set<String> = emptySet(),
        fileHash: String = ""
    ): KiokuApplyResult {
        val local = store.exportKiokuBundle()
        val hadEntries = local.entries.isNotEmpty()
        if (hadEntries && local.baseCurrency != bundle.baseCurrency) {
            return KiokuApplyResult(blocked = "base_currency")
        }
        val w = store.db.writableDatabase
        w.beginTransaction()
        try {
            // 空账本（没有凭证）= 完整恢复：清掉种子账户 / 维度 / 汇率，避免包里的科目和默认科目重复。
            // 有凭证的旧账本走 UID 合并，不删本地多出来的任何一行。
            if (!hadEntries) {
                for (t in arrayOf(
                    "entry_tags", "posting_tags", "postings", "entries", "tags", "budgets",
                    "recurring_rules", "projects", "merchants", "accounts", "rates", "rate_history",
                    "import_refs"
                )) w.delete(t, null, null)
            }
            // ---------- 账户 ----------
            val localAcc = local.accounts.associateBy { it.uid }
            val accId = HashMap<String, Long>()
            val accUpdatedIds = HashSet<Long>()
            for (a in local.accounts) {
                val id = w.rawQuery("SELECT id FROM accounts WHERE uid=?", arrayOf(a.uid)).use {
                    if (it.moveToFirst()) it.getLong(0) else null
                }
                if (id != null) accId[a.uid] = id
            }
            val addAccounts = ArrayList<MAccount>()
            for (a in bundle.accounts) {
                val l = localAcc[a.uid]
                val id = accId[a.uid]
                if (id == null) {
                    addAccounts.add(a)
                } else if (l != null && accountCore(l) != accountCore(a) && a.updatedAt >= l.updatedAt) {
                    w.update("accounts", accountValues(a, parentId = null, uid = null), "id=?", arrayOf(id.toString()))
                    accUpdatedIds.add(id)
                }
            }
            for (a in addAccounts) {
                val cv = accountValues(a, parentId = null, uid = a.uid)
                val id = w.insertOrThrow("accounts", null, cv)
                accId[a.uid] = id
            }
            // 父级第二遍（此时所有 uid 都已映射）
            for (a in bundle.accounts) {
                val id = accId[a.uid] ?: continue
                val l = localAcc[a.uid]
                if (l != null && accountCore(l) != accountCore(a) && a.updatedAt < l.updatedAt) continue
                val pid = if (a.parentUid.isNotEmpty()) accId[a.parentUid] else null
                w.update("accounts", ContentValues().apply { if (pid != null) put("parent_id", pid) else putNull("parent_id") }, "id=?", arrayOf(id.toString()))
            }

            // ---------- 维度 ----------
            fun ensureDim(table: String, uid: String, core: String, incomingAt: Long, values: ContentValues): Long {
                val row = w.rawQuery("SELECT id,updated_at FROM $table WHERE uid=?", arrayOf(uid)).use {
                    if (it.moveToFirst()) it.getLong(0) to it.getLong(1) else null
                }
                if (row == null) {
                    values.put("uid", uid)
                    return w.insertOrThrow(table, null, values)
                }
                val (id, localAt) = row
                val localCore = when (table) {
                    "projects" -> local.projects.firstOrNull { it.uid == uid }?.let { projectCore(it) }
                    "merchants" -> local.merchants.firstOrNull { it.uid == uid }?.let { merchantCore(it) }
                    "tags" -> local.tags.firstOrNull { it.uid == uid }?.let { tagCore(it) }
                    else -> null
                }
                if (localCore != core && incomingAt >= localAt) w.update(table, values, "id=?", arrayOf(id.toString()))
                return id
            }
            val projId = HashMap<String, Long>()
            for (p in bundle.projects) {
                projId[p.uid] = ensureDim("projects", p.uid, projectCore(p), p.updatedAt, ContentValues().apply {
                    put("name", p.name); put("archived", if (p.archived) 1 else 0); put("sort_order", p.sortOrder); put("updated_at", p.updatedAt)
                })
            }
            val merchId = HashMap<String, Long>()
            for (m in bundle.merchants) {
                merchId[m.uid] = ensureDim("merchants", m.uid, merchantCore(m), m.updatedAt, ContentValues().apply {
                    put("name", m.name); put("archived", if (m.archived) 1 else 0); put("updated_at", m.updatedAt)
                })
            }
            val tagId = HashMap<String, Long>()
            for (t in bundle.tags) {
                tagId[t.uid] = ensureDim("tags", t.uid, tagCore(t), t.updatedAt, ContentValues().apply {
                    put("name", t.name); put("updated_at", t.updatedAt)
                })
            }

            // ---------- 凭证 ----------
            val localEntry = local.entries.associateBy { it.uid }
            val entryId = HashMap<String, Long>()
            for (e in local.entries) {
                val id = w.rawQuery("SELECT id FROM entries WHERE uid=?", arrayOf(e.uid)).use {
                    if (it.moveToFirst()) it.getLong(0) else null
                }
                if (id != null) entryId[e.uid] = id
            }
            var added = 0; var updated = 0; var same = 0; var kept = 0; var excluded = 0
            val touched = HashSet<String>()
            for (e in bundle.entries) {
                if (e.uid in excludeEntryUids) {
                    excluded++
                    continue
                }
                val l = localEntry[e.uid]
                val existingId = entryId[e.uid]
                if (existingId != null && l != null) {
                    if (entrySig(local, l) == entrySig(bundle, e)) {
                        same++
                        continue
                    }
                    if (e.updatedAt < l.updatedAt) {
                        kept++
                        continue
                    }
                    writeEntry(w, existingId, e, bundle, accId, projId, merchId, tagId)
                    updated++
                    touched.add(e.uid)
                } else {
                    val id = Ids.next()
                    val cv = entryValues(e)
                    cv.put("id", id)
                    w.insertOrThrow("entries", null, cv)
                    w.update("entries", ContentValues().apply { put("uid", e.uid) }, "id=?", arrayOf(id.toString()))
                    entryId[e.uid] = id
                    writeEntryPostings(w, id, e, bundle, accId, projId, merchId, tagId)
                    added++
                    touched.add(e.uid)
                }
            }
            // 凭证链接（refund/fee/reversal）在所有凭证 id 映射建立后写
            for (e in bundle.entries) {
                val id = entryId[e.uid] ?: continue
                if (e.uid !in touched) continue
                val rev = entryId[e.reversalOfUid]
                val ref = entryId[e.refundOfUid]
                val fee = entryId[e.feeOfUid]
                w.update("entries", ContentValues().apply {
                    if (rev != null) put("reversal_of", rev) else putNull("reversal_of")
                    if (ref != null) put("refund_of", ref) else putNull("refund_of")
                    if (fee != null) put("fee_of", fee) else putNull("fee_of")
                }, "id=?", arrayOf(id.toString()))
            }

            // ---------- 预算 ----------
            for (x in bundle.budgets) {
                val aid = accId[x.accountUid] ?: continue
                val rowId = w.rawQuery("SELECT id FROM budgets WHERE uid=?", arrayOf(x.uid)).use {
                    if (it.moveToFirst()) it.getLong(0) else null
                } ?: w.rawQuery("SELECT id FROM budgets WHERE account_id=? AND month=?", arrayOf(aid.toString(), x.month)).use {
                    if (it.moveToFirst()) it.getLong(0) else null
                }
                if (rowId == null) {
                    w.insertOrThrow("budgets", null, ContentValues().apply {
                        put("uid", x.uid); put("account_id", aid); put("month", x.month); put("amount_minor", x.amountMinor); put("updated_at", x.updatedAt)
                    })
                } else {
                    val oldAt = w.rawQuery("SELECT updated_at FROM budgets WHERE id=?", arrayOf(rowId.toString())).use {
                        if (it.moveToFirst()) it.getLong(0) else 0L
                    }
                    if (x.updatedAt >= oldAt) {
                        w.update("budgets", ContentValues().apply {
                            put("uid", x.uid); put("account_id", aid); put("month", x.month); put("amount_minor", x.amountMinor); put("updated_at", x.updatedAt)
                        }, "id=?", arrayOf(rowId.toString()))
                    }
                }
            }

            // ---------- 周期规则 ----------
            for (r in bundle.rules) {
                val cat = accId[r.categoryUid] ?: continue
                val acc = accId[r.accountUid] ?: continue
                val row = w.rawQuery("SELECT id,updated_at FROM recurring_rules WHERE uid=?", arrayOf(r.uid)).use {
                    if (it.moveToFirst()) it.getLong(0) to it.getLong(1) else null
                }
                val values = ContentValues().apply {
                    put("uid", r.uid); put("name", r.name); put("category_id", cat); put("account_id", acc)
                    put("amount_minor", r.amountMinor); put("memo", r.memo); put("freq", r.freq)
                    put("day_of_month", r.dayOfMonth); put("month_of_year", r.monthOfYear); put("weekday", r.weekday)
                    put("total_count", r.totalCount); put("done_count", r.doneCount); put("next_date", r.nextDate)
                    put("active", if (r.active) 1 else 0); put("updated_at", r.updatedAt)
                }
                if (row == null) w.insertOrThrow("recurring_rules", null, values)
                else if (r.updatedAt >= row.second) w.update("recurring_rules", values, "id=?", arrayOf(row.first.toString()))
            }

            // ---------- 汇率 / 历史 ----------
            for (x in bundle.rates) {
                val oldAt = w.rawQuery("SELECT updated_at FROM rates WHERE currency=?", arrayOf(x.currency)).use {
                    if (it.moveToFirst()) it.getLong(0) else null
                }
                if (oldAt == null || x.updatedAt >= oldAt) {
                    w.insertWithOnConflict("rates", null, ContentValues().apply {
                        put("currency", x.currency); put("rate_micro", x.rateMicro); put("updated_at", x.updatedAt)
                    }, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }
            for (x in bundle.rateHistory) {
                val exists = w.rawQuery("SELECT 1 FROM rate_history WHERE uid=?", arrayOf(x.uid)).use { it.moveToFirst() }
                if (!exists) {
                    w.insertOrThrow("rate_history", null, ContentValues().apply {
                        put("uid", x.uid); put("currency", x.currency); put("rate_micro", x.rateMicro)
                        put("updated_at", x.updatedAt); put("source", x.source)
                    })
                }
            }

            // ---------- 设置 ----------
            if (!hadEntries) {
                store.db.setMeta("base_currency", bundle.baseCurrency)
                bundle.settings["legacy_budget"]?.toDoubleOrNull()?.let { store.budget = it }
            } else {
                val curBudget = store.budget
                if (curBudget == 0.0) {
                    bundle.settings["legacy_budget"]?.toDoubleOrNull()?.let { store.budget = it }
                }
            }

            w.insertOrThrow("import_batches", null, ContentValues().apply {
                put("source", "kioku")
                put("file_name", "KiokuLedger.zip")
                put("file_hash", fileHash)
                put("imported_at", System.currentTimeMillis())
                put("total_rows", bundle.entries.size)
                put("added", added); put("updated", updated); put("skipped", excluded + kept)
                put("note", "same=$same kept=$kept")
            })

            w.setTransactionSuccessful()
            return KiokuApplyResult(
                added = added, updated = updated, same = same, keptLocal = kept, excluded = excluded,
                accountsAdded = addAccounts.size,
                accountsUpdated = accUpdatedIds.size
            )
        } catch (e: Exception) {
            throw e
        } finally {
            w.endTransaction()
        }
    }

    private fun accountValues(a: MAccount, parentId: Long?, uid: String?): ContentValues = ContentValues().apply {
        if (parentId != null) put("parent_id", parentId) else putNull("parent_id")
        put("name", a.name); put("type", AccountGroups.canonicalType(a.type, a.groupKey).name)
        put("is_group", if (a.isGroup) 1 else 0); put("archived", if (a.archived) 1 else 0)
        put("deleted", if (a.deleted) 1 else 0); put("sort_order", a.sortOrder)
        if (a.legacyKey.isNotEmpty()) put("legacy_key", a.legacyKey) else putNull("legacy_key")
        if (a.channel.isNotEmpty()) put("channel", a.channel) else putNull("channel")
        put("currency", a.currency); put("group_key", a.groupKey); put("updated_at", a.updatedAt)
        if (uid != null) put("uid", uid)
    }

    private fun entryValues(e: MEntry): ContentValues = ContentValues().apply {
        put("date", e.date); put("memo", e.memo)
        put("discount_minor", e.discountMinor)
        if (e.discountNote.isNotEmpty()) put("discount_note", e.discountNote) else putNull("discount_note")
        if (e.time.isNotEmpty()) put("time_min", e.time) else putNull("time_min")
        put("base_currency", e.baseCurrency); put("not_in_budget", if (e.notInBudget) 1 else 0)
        put("updated_at", e.updatedAt)
    }

    /** 更新既有凭证：保留本地 id 与 uid，整组重写分录 / 标签，再补链接。 */
    private fun writeEntry(
        w: SQLiteDatabase, id: Long, e: MEntry, bundle: MBundle,
        accId: Map<String, Long>, projId: Map<String, Long>, merchId: Map<String, Long>, tagId: Map<String, Long>
    ) {
        w.update("entries", entryValues(e), "id=?", arrayOf(id.toString()))
        w.delete("posting_tags", "posting_id IN (SELECT id FROM postings WHERE entry_id=?)", arrayOf(id.toString()))
        w.delete("postings", "entry_id=?", arrayOf(id.toString()))
        w.delete("entry_tags", "entry_id=?", arrayOf(id.toString()))
        writeEntryPostings(w, id, e, bundle, accId, projId, merchId, tagId)
    }

    private fun writeEntryPostings(
        w: SQLiteDatabase, id: Long, e: MEntry, bundle: MBundle,
        accId: Map<String, Long>, projId: Map<String, Long>, merchId: Map<String, Long>, tagId: Map<String, Long>
    ) {
        val posts = bundle.postings.filter { it.entryUid == e.uid }.sortedBy { it.lineNo }
        val postIds = HashMap<String, Long>()
        for (p in posts) {
            val aid = accId[p.accountUid] ?: continue
            val cv = ContentValues().apply {
                put("entry_id", id); put("account_id", aid); put("amount_minor", p.amountMinor)
                if (p.projectUid.isNotEmpty()) projId[p.projectUid]?.let { put("project_id", it) }
                if (p.merchantUid.isNotEmpty()) merchId[p.merchantUid]?.let { put("merchant_id", it) }
                put("orig_minor", p.origMinor); put("orig_currency", p.origCurrency); put("rate_micro", p.rateMicro)
            }
            val pid = w.insertOrThrow("postings", null, cv)
            w.update("postings", ContentValues().apply { put("uid", p.uid) }, "id=?", arrayOf(pid.toString()))
            postIds[p.uid] = pid
        }
        for ((entryUid, tagUid) in bundle.entryTags) {
            if (entryUid != e.uid) continue
            val tid = tagId[tagUid] ?: continue
            w.insertWithOnConflict("entry_tags", null, ContentValues().apply {
                put("entry_id", id); put("tag_id", tid)
            }, SQLiteDatabase.CONFLICT_IGNORE)
        }
        for ((postingUid, tagUid) in bundle.postingTags) {
            val pid = postIds[postingUid] ?: continue
            val tid = tagId[tagUid] ?: continue
            w.insertWithOnConflict("posting_tags", null, ContentValues().apply {
                put("posting_id", pid); put("tag_id", tid)
            }, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }
}
