package com.kiokunominamo.ledger

import android.content.ContentValues
import java.security.MessageDigest
import java.util.Locale

/**
 * 外部来源导入的 Android 侧胶水：
 * - 选文件字节 → 表格解析 → 建预览草稿（含已有 refs / 旧账本指纹）；
 * - 预览里的草稿 → 单事务写入（新账户 / 科目 / 商户 / 项目 / 标签、凭证、退款、转账、import_refs）。
 */
data class ImportCommitResult(
    val added: Int = 0,
    val expenseCount: Int = 0,
    val incomeCount: Int = 0,
    val transferCount: Int = 0,
    val refundCount: Int = 0,
    val skipped: Int = 0,
    val skippedDuplicates: Int = 0,
    val errors: Int = 0,
    val accountsAdded: Int = 0,
    val categoriesAdded: Int = 0,
    val merchantsAdded: Int = 0,
    val projectsAdded: Int = 0,
    val tagsAdded: Int = 0,
    val batchId: Long = 0L
)

object ImportOps {

    fun sourceKey(source: ImportSource): String = when (source) {
        ImportSource.SPROUTS -> "sprouts"
        ImportSource.ALIPAY -> "alipay"
        ImportSource.WECHAT -> "wechat"
    }

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun readTable(source: ImportSource, bytes: ByteArray): ImportTable = when (source) {
        ImportSource.SPROUTS -> ImportTableReader.readSproutsCsv(bytes)
        ImportSource.ALIPAY -> ImportTableReader.readAlipayCsv(bytes)
        ImportSource.WECHAT -> ImportTableReader.readWeChatXlsx(bytes)
    }

    /** 解析文件 + 读旧账本上下文 → 可编辑草稿（不写 DB）。真实样本 951～1133 行。 */
    fun prepare(store: Store, source: ImportSource, bytes: ByteArray, fileName: String): ImportDraft {
        val table = readTable(source, bytes)
        val hash = sha256(bytes)
        val src = sourceKey(source)
        val d = store.db.readableDatabase
        val known = HashMap<String, String>()
        d.rawQuery(
            "SELECT r.external_id, r.entry_uid FROM import_refs r JOIN entries e ON e.uid = r.entry_uid WHERE r.source=?",
            arrayOf(src)
        ).use { c -> while (c.moveToNext()) known[c.getString(0)] = c.getString(1) }
        val legacy = if (source == ImportSource.SPROUTS) legacySproutsMatches(store) else emptyMap()
        val prev = d.rawQuery(
            "SELECT COUNT(*) FROM import_batches WHERE source=? AND file_hash=?",
            arrayOf(src, hash)
        ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        return ImportDraftBuilder.build(
            source = source, table = table, fileName = fileName, fileHash = hash,
            baseCurrency = store.baseCurrency,
            existingAccounts = store.accounts(),
            existingCategories = store.accounts(),
            existingProjects = store.allProjects(),
            existingMerchants = store.allMerchants(),
            existingTags = store.tags(),
            knownRefs = known, legacyMatches = legacy, previousImports = prev
        )
    }

    /**
     * 旧版 Sprouts 导入器（<=3.90）没有 import_refs：用它的去重键去认「旧账本」。
     * 键 = date|income|baseAmount(2dp)|category legacyKey|note-or-merchant，
     * 对应 Store.keyOf / Ledger 投影，尽量让升级后的第一次 Sprouts 重导不重复。
     */
    private fun legacySproutsMatches(store: Store): Map<String, String> {
        val acc = store.accountMap()
        val merchants = store.allMerchants().associateBy { it.id }
        val out = HashMap<String, String>()
        val base = store.baseCurrency
        for (e in store.db.entries()) {
            if (e.reversalOf != null || e.refundOf != null || e.feeOf != null) continue
            val subj = e.postings.firstOrNull { acc[it.accountId]?.isExpenseSide == true }
            if (subj == null) {
                // 旧账本的 Sprouts 转账：没有损益腿。按 (日期, 转出, 转入, 原币金额, 币种) 认。
                // 换成经济方向（转出为负、转入为正），否则信用方向的信用卡会让两条腿同号。
                fun economic(p: Posting): Long =
                    p.amountMinor * (acc[p.accountId]?.balanceSign ?: 1L)
                val neg = e.postings.firstOrNull { economic(it) < 0L } ?: continue
                val pos = e.postings.firstOrNull { economic(it) > 0L } ?: continue
                val from = acc[neg.accountId]?.name ?: continue
                val to = acc[pos.accountId]?.name ?: continue
                val origLeg = e.postings.firstOrNull { it.origCurrency.isNotEmpty() }
                val cur = origLeg?.origCurrency?.takeIf { it.isNotEmpty() }
                    ?: acc[pos.accountId]?.currency?.takeIf { it != base }
                    ?: acc[neg.accountId]?.currency?.takeIf { it != base }
                    ?: base
                val amt = origLeg?.let { kotlin.math.abs(it.origMinor) } ?: kotlin.math.abs(neg.amountMinor)
                val key = "transfer|${e.date}|$from|$to|$amt|$cur"
                out.putIfAbsent(key, store.db.uidOf("entries", e.id) ?: "")
                continue
            }
            val a = acc[subj.accountId] ?: continue
            val income = a.type == AccType.INCOME
            val amount = String.format(Locale.US, "%.2f", subj.amountMinor / 100.0)
            val legacy = a.legacyKey ?: if (income) "other_in" else "other"
            val merchant = subj.merchantId?.let { merchants[it]?.name } ?: ""
            val tail = e.memo.ifEmpty { merchant }
            val key = "${e.date}|$income|$amount|$legacy|$tail"
            out.putIfAbsent(key, store.db.uidOf("entries", e.id) ?: "")
        }
        return out.filterValues { it.isNotEmpty() }
    }

    /**
     * 执行提交。只写 `include && !duplicate && validate 无阻断警告` 的行。
     * 所有写入在一个 SQLite 事务里；中途异常整体回滚。
     */
    fun commit(store: Store, draft: ImportDraft): ImportCommitResult {
        val validation = ImportDraftBuilder.validate(draft)
        val included = draft.rows.filter {
            it.include && it.duplicateEntryUid.isEmpty() && validation[it.key].orEmpty().isEmpty()
        }
        val includedKeys = included.map { it.key }.toSet()
        // 退款行依赖原交易：若原交易不在本次 included 且不在 DB，由下面逐行跳过。
        val w = store.db.writableDatabase
        val now = System.currentTimeMillis()
        val src = sourceKey(draft.source)
        val batchId: Long
        var added = 0; var expCount = 0; var incCount = 0; var xferCount = 0; var refundCount = 0
        var errors = 0
        val accountIds = HashMap<String, Long>()
        val categoryIds = HashMap<String, Long>()
        val merchantIds = HashMap<String, Long>()
        val projectIds = HashMap<String, Long>()
        val tagIds = HashMap<String, Long>()
        var accountsAdded = 0; var categoriesAdded = 0; var merchantsAdded = 0; var projectsAdded = 0; var tagsAdded = 0

        w.beginTransaction()
        try {
            val allAccounts = store.accounts()
            val parentOfType = HashMap<AccType, Long>()
            for (a in allAccounts) if (a.isGroup) parentOfType.putIfAbsent(a.type, a.id)

            // 需要的账户 = included 行的 accountKey / toAccountKey（以及同文件退款的原账户）。
            val reqAcc = LinkedHashSet<String>()
            for (r in included) {
                if (r.accountKey.isNotEmpty()) reqAcc.add(r.accountKey)
                if (r.toAccountKey.isNotEmpty()) reqAcc.add(r.toAccountKey)
            }
            for (key in reqAcc) {
                val o = draft.account(key) ?: continue
                if (o.existingId != null) {
                    if (allAccounts.any { it.id == o.existingId }) accountIds[key] = o.existingId
                } else {
                    val actualType = AccountGroups.canonicalType(o.type, o.groupKey)
                    val parent = parentOfType[actualType]
                    val cv = ContentValues().apply {
                        put("name", o.label.trim().ifEmpty { "Imported account" })
                        put("type", actualType.name)
                        if (parent != null) put("parent_id", parent)
                        put("is_group", 0); put("archived", 0); put("deleted", 0); put("sort_order", 99)
                        if (o.channel.isNotEmpty()) put("channel", o.channel) else putNull("channel")
                        put("currency", o.currency.uppercase(Locale.ROOT).ifEmpty { draft.baseCurrency })
                        put("group_key", if (actualType == AccType.ASSET || actualType == AccType.LIABILITY) AccountGroups.normalize(o.groupKey).takeIf { it != AccountGroups.OTHER } ?: "" else "")
                        put("updated_at", now)
                    }
                    val id = w.insertOrThrow("accounts", null, cv)
                    accountIds[key] = id
                    accountsAdded++
                }
            }

            // 需要的科目（新建 = top-level 收入/支出科目）
            val reqCat = LinkedHashSet<String>()
            for (r in included) if (r.categoryKey.isNotEmpty()) reqCat.add(r.categoryKey)
            for (key in reqCat) {
                val o = draft.category(key) ?: continue
                if (o.existingId != null) {
                    if (allAccounts.any { it.id == o.existingId }) categoryIds[key] = o.existingId
                } else {
                    val type = if (o.income) AccType.INCOME else AccType.EXPENSE
                    val parent = parentOfType[type]
                    val id = w.insertOrThrow("accounts", null, ContentValues().apply {
                        put("name", o.label.trim().ifEmpty { if (o.income) "Other income" else "Other" })
                        put("type", type.name)
                        if (parent != null) put("parent_id", parent)
                        put("is_group", 0); put("archived", 0); put("deleted", 0); put("sort_order", 99)
                        put("currency", draft.baseCurrency); put("group_key", ""); put("updated_at", now)
                    })
                    categoryIds[key] = id
                    categoriesAdded++
                }
            }

            fun merchantId(name: String): Long? {
                val n = name.trim().ifEmpty { return null }
                merchantIds[n]?.let { return it }
                store.allMerchants().firstOrNull { it.name == n }?.let { merchantIds[n] = it.id; return it.id }
                val id = store.db.insertMerchant(n)
                merchantIds[n] = id; merchantsAdded++
                return id
            }
            fun projectId(name: String): Long? {
                val n = name.trim().ifEmpty { return null }
                projectIds[n]?.let { return it }
                store.allProjects().firstOrNull { it.name == n }?.let { projectIds[n] = it.id; return it.id }
                val id = store.db.insertProject(n)
                projectIds[n] = id; projectsAdded++
                return id
            }
            fun tagId(name: String): Long? {
                val n = name.trim().ifEmpty { return null }
                tagIds[n]?.let { return it }
                store.tags().firstOrNull { it.name == n }?.let { tagIds[n] = it.id; return it.id }
                val id = store.db.insertTag(n)
                tagIds[n] = id; tagsAdded++
                return id
            }

            fun putRef(row: ImportRow, entryUid: String, hash: String) {
                if (row.externalId.isEmpty() || entryUid.isEmpty()) return
                w.insertWithOnConflict("import_refs", null, ContentValues().apply {
                    put("source", src); put("external_id", row.externalId); put("entry_uid", entryUid)
                    put("file_hash", hash); put("imported_at", now)
                }, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
            }
            fun putTags(entryId: Long, row: ImportRow) {
                val ids = row.tags.mapNotNull { tagId(it) }.distinct()
                if (ids.isNotEmpty()) store.db.setEntryTags(entryId, ids)
            }
            fun baseAmount(row: ImportRow): Long =
                if (row.currency.equals(draft.baseCurrency, true)) row.amountMinor
                else Ledger.baseOf(row.amountMinor, row.rateMicro)

            val rowEntry = HashMap<String, Long>()

            // 1) 支出 / 收入 / 转账
            for (r in included) {
                if (r.kind == ImportKind.REFUND) continue
                try {
                    val date = r.date
                    if (date.isEmpty()) { errors++; continue }
                    val acctId = accountIds[r.accountKey] ?: run { errors++; continue }
                    val acct = store.db.account(acctId) ?: run { errors++; continue }
                    val proj = projectId(r.project)
                    val merch = merchantId(r.merchant)
                    val note = r.note
                    val t = r.time.ifEmpty { "" }
                    val e: Entry
                    if (r.kind == ImportKind.TRANSFER) {
                        val toId = accountIds[r.toAccountKey] ?: run { errors++; continue }
                        if (toId == acctId) { errors++; continue }
                        val to = store.db.account(toId) ?: run { errors++; continue }
                        val cur = r.currency.uppercase(Locale.ROOT)
                        val fromCur = acct.currency.uppercase(Locale.ROOT)
                        val toCur = to.currency.uppercase(Locale.ROOT)
                        val baseCur = draft.baseCurrency.uppercase(Locale.ROOT)
                        e = if (cur == baseCur && fromCur == baseCur && toCur == baseCur) {
                            Ledger.transfer(date, r.amountMinor, acct, to, note)
                        } else if (cur != baseCur && fromCur == cur && r.rateMicro > 0L) {
                            Ledger.transferFx(date, r.amountMinor, cur, r.rateMicro, acct, to, note, origIsFrom = true)
                        } else if (cur != baseCur && toCur == cur && fromCur != cur && r.rateMicro > 0L) {
                            val baseAmt = Ledger.baseOf(r.amountMinor, r.rateMicro)
                            Ledger.transferFx(date, baseAmt, cur, r.rateMicro, acct, to, note, origIsFrom = false)
                        } else if (cur != baseCur && fromCur == cur && toCur == cur && r.rateMicro > 0L) {
                            Ledger.transferFx(date, r.amountMinor, cur, r.rateMicro, acct, to, note, origIsFrom = true)
                        } else {
                            // 两边币种 / 行币种 / 汇率对不上：不猜，记错误并跳过
                            android.util.Log.w("KiokuImport", "transfer mismatch ${r.key} cur=${r.currency} rate=${r.rateMicro} ${acct.currency}->${to.currency}")
                            errors++; continue
                        }
                        xferCount++
                    } else {
                        val catId = categoryIds[r.categoryKey] ?: run { errors++; continue }
                        val baseCur = draft.baseCurrency.uppercase(Locale.ROOT)
                        val cur = r.currency.uppercase(Locale.ROOT)
                        if (!cur.equals(acct.currency, true)) {
                            android.util.Log.w("KiokuImport", "account currency mismatch ${r.key} $cur != ${acct.currency}")
                            errors++; continue
                        }
                        val income = r.kind == ImportKind.INCOME
                        if (cur != baseCur && r.rateMicro <= 0L) { errors++; continue }
                        e = if (cur != baseCur) {
                            if (income) Ledger.incomeFx(
                                date, r.amountMinor, cur, r.rateMicro, catId, acctId, note, proj, merch,
                                accountType = acct.ledgerType
                            )
                            else Ledger.expenseFx(
                                date, r.amountMinor, cur, r.rateMicro, catId, acctId, note, proj, merch,
                                accountType = acct.ledgerType
                            )
                        } else {
                            if (income) Ledger.income(
                                date, r.amountMinor, catId, acctId, note, proj, merch,
                                accountType = acct.ledgerType
                            )
                            else Ledger.expense(
                                date, r.amountMinor, catId, acctId, note, proj, merch,
                                accountType = acct.ledgerType
                            )
                        }
                        if (income) incCount++ else expCount++
                    }
                    val finalE = e.copy(
                        updatedAt = now, timeMin = t, baseCurrency = draft.baseCurrency
                    )
                    val id = store.db.insertEntry(finalE)
                    if (id <= 0L) { errors++; continue }
                    val uid = store.db.uidOf("entries", id) ?: ""
                    rowEntry[r.key] = id
                    putTags(id, r)
                    putRef(r, uid, draft.fileHash)
                    added++
                } catch (ex: Exception) {
                    android.util.Log.e("KiokuImport", "row ${r.key} failed", ex)
                    errors++
                }
            }

            // 2) 退款（依赖原交易；原交易可以在本次或已在账本）
            for (r in included) {
                if (r.kind != ImportKind.REFUND) continue
                try {
                    val original: Entry? = when {
                        r.refundOfKey.isNotEmpty() -> rowEntry[r.refundOfKey]?.let { store.db.entry(it) }
                        r.refundOfEntryUid.isNotEmpty() -> run {
                            val id = w.rawQuery("SELECT id FROM entries WHERE uid=?", arrayOf(r.refundOfEntryUid)).use {
                                if (it.moveToFirst()) it.getLong(0) else null
                            }
                            id?.let { store.db.entry(it) }
                        }
                        else -> null
                    }
                    if (original == null) {
                        android.util.Log.w("KiokuImport", "refund original missing ${r.key} key=${r.refundOfKey} uid=${r.refundOfEntryUid}")
                        errors++; continue
                    }
                    val accMap = store.accountMap()
                    val subj = original.postings.firstOrNull { accMap[it.accountId]?.isExpenseSide == true } ?: run { errors++; continue }
                    val payer = original.postings.firstOrNull { accMap[it.accountId]?.isExpenseSide != true } ?: run { errors++; continue }
                    val income = accMap[subj.accountId]?.type == AccType.INCOME
                    val amtBase = baseAmount(r)
                    if (amtBase <= 0L || amtBase > kotlin.math.abs(subj.amountMinor)) { errors++; continue }
                    val memo = r.note.ifEmpty { original.memo }
                    val e = Ledger.refund(
                        original = original, amountMinor = amtBase, accountId = payer.accountId,
                        categoryId = subj.accountId, date = r.date, income = income, memo = memo,
                        accountType = accMap[payer.accountId]?.ledgerType ?: AccType.ASSET
                    ).copy(updatedAt = now, timeMin = r.time, baseCurrency = draft.baseCurrency)
                    val id = store.db.insertEntry(e)
                    if (id <= 0L) { errors++; continue }
                    val uid = store.db.uidOf("entries", id) ?: ""
                    rowEntry[r.key] = id
                    putTags(id, r)
                    putRef(r, uid, draft.fileHash)
                    refundCount++
                    added++
                } catch (ex: Exception) {
                    android.util.Log.e("KiokuImport", "refund ${r.key} failed", ex)
                    errors++
                }
            }

            // 3) 已识别为重复的行也记 import_refs（旧账本按指纹认出的，下次直接按 ref 认）
            for (r in draft.rows) {
                if (r.duplicateEntryUid.isNotEmpty() && r.externalId.isNotEmpty()) {
                    w.insertWithOnConflict("import_refs", null, ContentValues().apply {
                        put("source", src); put("external_id", r.externalId); put("entry_uid", r.duplicateEntryUid)
                        put("file_hash", draft.fileHash); put("imported_at", now)
                    }, android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE)
                }
            }

            val duplicateCount = draft.rows.count { it.duplicateEntryUid.isNotEmpty() }
            val skipped = draft.rows.size - added
            w.insertOrThrow("import_batches", null, ContentValues().apply {
                put("source", src); put("file_name", draft.fileName); put("file_hash", draft.fileHash)
                put("imported_at", now); put("total_rows", draft.rows.size); put("added", added)
                put("updated", 0); put("skipped", skipped)
                put("note", "dup=$duplicateCount excluded=${draft.rows.count { !it.include && it.duplicateEntryUid.isEmpty() }} errors=$errors")
            })
            batchId = w.rawQuery("SELECT last_insert_rowid()", null).use { if (it.moveToFirst()) it.getLong(0) else 0L }
            w.setTransactionSuccessful()
        } finally {
            w.endTransaction()
        }
        return ImportCommitResult(
            added = added, expenseCount = expCount, incomeCount = incCount,
            transferCount = xferCount, refundCount = refundCount,
            skipped = draft.rows.size - added,
            skippedDuplicates = draft.rows.count { it.duplicateEntryUid.isNotEmpty() },
            errors = errors, accountsAdded = accountsAdded, categoriesAdded = categoriesAdded,
            merchantsAdded = merchantsAdded, projectsAdded = projectsAdded, tagsAdded = tagsAdded,
            batchId = batchId
        )
    }
}
