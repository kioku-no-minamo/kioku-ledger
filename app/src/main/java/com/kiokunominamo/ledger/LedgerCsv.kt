package com.kiokunominamo.ledger

/**
 * Minamo CSV 包与 SQLite 之间的转换（Android 侧）。
 * 纯格式 / 校验在 [MinamoBundle]；这里只负责把 DB 行读成 MBundle，以及把 MBundle 合并回 DB。
 */

/** 把当前账本的**全部账务数据**读成无损包（含隐藏 / 冲销凭证、归档 / 删除账户、预算、规则、汇率历史）。 */
fun Store.exportMinamoBundle(appVersion: String = AppInfo.FALLBACK_VERSION): MBundle {
    db.ensureUids()
    val d = db.readableDatabase
    val accUid = HashMap<Long, String>()
    val entryUid = HashMap<Long, String>()
    val postUid = HashMap<Long, String>()
    val projUid = HashMap<Long, String>()
    val merchUid = HashMap<Long, String>()
    val tagUid = HashMap<Long, String>()
    val ruleUid = HashMap<Long, String>()

    val accounts = ArrayList<MAccount>()
    d.rawQuery(
        "SELECT id,uid,parent_id,name,type,is_group,archived,deleted,sort_order,legacy_key,channel,currency,group_key,updated_at FROM accounts ORDER BY id",
        null
    ).use { c ->
        while (c.moveToNext()) {
            val id = c.getLong(0); val uid = c.getString(1)
            accUid[id] = uid
            accounts.add(
                MAccount(
                    uid = uid,
                    parentUid = if (c.isNull(2)) "" else accUid[c.getLong(2)] ?: "",
                    name = c.getString(3), type = AccType.of(c.getString(4)),
                    isGroup = c.getInt(5) == 1, archived = c.getInt(6) == 1, deleted = c.getInt(7) == 1,
                    sortOrder = c.getInt(8), legacyKey = c.getString(9) ?: "",
                    channel = c.getString(10) ?: "", currency = c.getString(11) ?: BASE_DEFAULT,
                    groupKey = c.getString(12) ?: "", updatedAt = c.getLong(13)
                )
            )
        }
    }
    // 父账户若在本次查询里刚好排在后（id 更大），第一遍会丢 parentUid；按 id 补一遍。
    val parentById = HashMap<Long, Long>()
    d.rawQuery("SELECT id,parent_id FROM accounts", null).use { c ->
        while (c.moveToNext()) if (!c.isNull(1)) parentById[c.getLong(0)] = c.getLong(1)
    }
    val accUidLookup = accUid
    val accountsFixed = accounts.map { a ->
        val id = accUidLookup.entries.firstOrNull { it.value == a.uid }?.key
        val p = if (id != null && parentById[id] != null) accUidLookup[parentById[id]] ?: "" else a.parentUid
        a.copy(parentUid = p)
    }.toMutableList()

    val projects = ArrayList<MProject>()
    d.rawQuery("SELECT id,uid,name,archived,sort_order,updated_at FROM projects ORDER BY id", null).use { c ->
        while (c.moveToNext()) {
            projUid[c.getLong(0)] = c.getString(1)
            projects.add(MProject(c.getString(1), c.getString(2), c.getInt(3) == 1, c.getInt(4), c.getLong(5)))
        }
    }
    val merchants = ArrayList<MMerchant>()
    d.rawQuery("SELECT id,uid,name,archived,updated_at FROM merchants ORDER BY id", null).use { c ->
        while (c.moveToNext()) {
            merchUid[c.getLong(0)] = c.getString(1)
            merchants.add(MMerchant(c.getString(1), c.getString(2), c.getInt(3) == 1, c.getLong(4)))
        }
    }
    val tags = ArrayList<MTag>()
    d.rawQuery("SELECT id,uid,name,updated_at FROM tags ORDER BY id", null).use { c ->
        while (c.moveToNext()) {
            tagUid[c.getLong(0)] = c.getString(1)
            tags.add(MTag(c.getString(1), c.getString(2), c.getLong(3)))
        }
    }

    val entries = ArrayList<MEntry>()
    d.rawQuery(
        "SELECT id,uid,date,memo,reversal_of,discount_minor,discount_note,refund_of,fee_of,time_min,not_in_budget,base_currency,updated_at FROM entries ORDER BY id",
        null
    ).use { c ->
        while (c.moveToNext()) {
            val id = c.getLong(0)
            entryUid[id] = c.getString(1)
            entries.add(
                MEntry(
                    uid = c.getString(1), date = c.getString(2), memo = c.getString(3),
                    reversalOfUid = if (c.isNull(4)) "" else entryUid[c.getLong(4)] ?: "",
                    discountMinor = c.getLong(5), discountNote = c.getString(6) ?: "",
                    refundOfUid = if (c.isNull(7)) "" else entryUid[c.getLong(7)] ?: "",
                    feeOfUid = if (c.isNull(8)) "" else entryUid[c.getLong(8)] ?: "",
                    time = c.getString(9) ?: "", notInBudget = c.getInt(10) == 1,
                    baseCurrency = c.getString(11) ?: BASE_DEFAULT, updatedAt = c.getLong(12)
                )
            )
        }
    }
    // 关联目标可能 id 更大：再补一次（上一条可能先取到 null）。
    val linkById = HashMap<Long, Triple<Long?, Long?, Long?>>()
    d.rawQuery("SELECT id,reversal_of,refund_of,fee_of FROM entries", null).use { c ->
        while (c.moveToNext()) {
            linkById[c.getLong(0)] = Triple(
                if (c.isNull(1)) null else c.getLong(1),
                if (c.isNull(2)) null else c.getLong(2),
                if (c.isNull(3)) null else c.getLong(3)
            )
        }
    }
    val entriesFixed = entries.map { e ->
        val id = entryUid.entries.firstOrNull { it.value == e.uid }?.key
        val l = if (id != null) linkById[id] else null
        e.copy(
            reversalOfUid = l?.first?.let { entryUid[it] } ?: e.reversalOfUid,
            refundOfUid = l?.second?.let { entryUid[it] } ?: e.refundOfUid,
            feeOfUid = l?.third?.let { entryUid[it] } ?: e.feeOfUid
        )
    }.toMutableList()

    val postings = ArrayList<MPosting>()
    d.rawQuery(
        "SELECT id,uid,entry_id,account_id,amount_minor,project_id,merchant_id,orig_minor,orig_currency,rate_micro FROM postings ORDER BY entry_id,id",
        null
    ).use { c ->
        while (c.moveToNext()) {
            postUid[c.getLong(0)] = c.getString(1)
            postings.add(
                MPosting(
                    uid = c.getString(1), entryUid = entryUid[c.getLong(2)] ?: "",
                    lineNo = 0, accountUid = accUid[c.getLong(3)] ?: "",
                    amountMinor = c.getLong(4),
                    projectUid = if (c.isNull(5)) "" else projUid[c.getLong(5)] ?: "",
                    merchantUid = if (c.isNull(6)) "" else merchUid[c.getLong(6)] ?: "",
                    origMinor = c.getLong(7), origCurrency = c.getString(8) ?: "",
                    rateMicro = c.getLong(9)
                )
            )
        }
    }
    // line_no 按 entry 内原 id 顺序从 1 开始（postings 已按 entry_id,id 排序）。
    val lineCounter = HashMap<String, Int>()
    val postingsFixed = postings.map { p ->
        val n = (lineCounter[p.entryUid] ?: 0) + 1
        lineCounter[p.entryUid] = n
        p.copy(lineNo = n)
    }.filter { it.entryUid.isNotEmpty() && it.accountUid.isNotEmpty() }

    val entryTags = ArrayList<Pair<String, String>>()
    d.rawQuery("SELECT entry_id,tag_id FROM entry_tags", null).use { c ->
        while (c.moveToNext()) {
            val e = entryUid[c.getLong(0)] ?: continue
            val t = tagUid[c.getLong(1)] ?: continue
            entryTags.add(e to t)
        }
    }
    val postingTags = ArrayList<Pair<String, String>>()
    d.rawQuery("SELECT posting_id,tag_id FROM posting_tags", null).use { c ->
        while (c.moveToNext()) {
            val p = postUid[c.getLong(0)] ?: continue
            val t = tagUid[c.getLong(1)] ?: continue
            postingTags.add(p to t)
        }
    }
    val postUidSet = postingsFixed.map { it.uid }.toSet()
    val postingTagsFixed = postingTags.filter { it.first in postUidSet }

    val budgets = ArrayList<MBudget>()
    d.rawQuery("SELECT id,uid,account_id,month,amount_minor,updated_at FROM budgets ORDER BY id", null).use { c ->
        while (c.moveToNext()) {
            val a = accUid[c.getLong(2)] ?: continue
            budgets.add(MBudget(c.getString(1), a, c.getString(3), c.getLong(4), c.getLong(5)))
        }
    }
    val rules = ArrayList<MRule>()
    d.rawQuery("SELECT id,uid,name,category_id,account_id,amount_minor,memo,freq,day_of_month,month_of_year,weekday,total_count,done_count,next_date,active,updated_at FROM recurring_rules ORDER BY id", null).use { c ->
        while (c.moveToNext()) {
            val cat = accUid[c.getLong(3)] ?: continue
            val acc = accUid[c.getLong(4)] ?: continue
            rules.add(
                MRule(
                    uid = c.getString(1), name = c.getString(2), categoryUid = cat, accountUid = acc,
                    amountMinor = c.getLong(5), memo = c.getString(6) ?: "", freq = c.getString(7) ?: "monthly",
                    dayOfMonth = c.getInt(8), monthOfYear = c.getInt(9), weekday = c.getInt(10),
                    totalCount = c.getInt(11), doneCount = c.getInt(12), nextDate = c.getString(13),
                    active = c.getInt(14) == 1, updatedAt = c.getLong(15)
                )
            )
        }
    }
    val rates = ArrayList<MRate>()
    d.rawQuery("SELECT currency,rate_micro,updated_at FROM rates ORDER BY currency", null).use { c ->
        while (c.moveToNext()) rates.add(MRate(c.getString(0), c.getLong(1), c.getLong(2)))
    }
    val history = ArrayList<MRateHistory>()
    d.rawQuery("SELECT id,uid,currency,rate_micro,updated_at,source FROM rate_history ORDER BY id", null).use { c ->
        while (c.moveToNext()) {
            history.add(MRateHistory(c.getString(1), c.getString(2), c.getLong(3), c.getLong(4), c.getString(5) ?: "manual"))
        }
    }
    val settings = linkedMapOf<String, String>()
    settings["base_currency"] = db.baseCurrency()
    settings["legacy_budget"] = budget.toString()

    return MBundle(
        bookName = book.name,
        baseCurrency = db.baseCurrency(),
        exportedAt = System.currentTimeMillis(),
        appVersion = appVersion,
        accounts = accountsFixed, entries = entriesFixed, postings = postingsFixed,
        tags = tags, entryTags = entryTags, postingTags = postingTagsFixed,
        projects = projects, merchants = merchants, budgets = budgets, rules = rules,
        rates = rates, rateHistory = history, settings = settings
    ).also { MinamoBundle.validate(it) }
}
