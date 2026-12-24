package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.abs

/**
 * 门面：设置项仍在 SharedPreferences，账务数据走 SQLite（[Db]）。
 *
 * 第 1 步的策略是**存储换掉、界面行为不变**：旧界面要 `Record`，这里把凭证
 * 投影成 `Record`（一条两腿凭证 ↔ 一行旧记录），所以首页/统计/CSV 不用重写。
 * 第 2、3 步再逐步让界面直接消费凭证与账户。
 */
class Store(ctx: Context) {

    private val app = ctx.applicationContext
    private val prefs = app.getSharedPreferences("kioku-ledger", Context.MODE_PRIVATE)

    /** 当前账本；数据全部落在它自己的库文件里。 */
    val book: Book = Books.current(app)
    val db = Db(app, book.file)

    /**
     * 首次启动时把 v1 的 records.json 迁进来；返回迁移报告（无迁移时为 null）。
     * 只有默认账本（沿用 kioku-ledger.db 的那本）才接收旧数据，新账本永远从空开始。
     */
    fun migrateIfNeeded(): Migration.Result? =
        if (book.id == Books.DEFAULT_ID) Migration.run(app, db) else null

    /** 语言偏好："zh" / "en" / "ja" / "es" / "la"；null = 跟随系统语言。 */
    var langPref: String?
        get() = prefs.getString("lang", null)
        set(v) {
            val e = prefs.edit()
            if (v == null) e.remove("lang") else e.putString("lang", v)
            e.apply()
        }

    /** 实际生效的语言（跟随系统时按系统 locale 推导：中文 / 日本語 / Español / English）。 */
    var lang: String
        get() = resolveLanguage(langPref, Locale.getDefault().language)
        set(v) = run { langPref = v }

    // ---------------------------------------------------------------- 外观（3.94）
    // 全部是设备级偏好，不进账本 / 同步 / 导入导出包。

    /** 主题预设 id；Dynamic Color 关闭 / 不支持时使用。 */
    var themePreset: String
        get() = ThemePreset.of(prefs.getString(AppearanceRules.KEY_THEME, null)).id
        set(v) = prefs.edit().putString(AppearanceRules.KEY_THEME, ThemePreset.of(v).id).apply()

    /** Dynamic Color 开关：默认开启；不支持时由 AppTheme / UI 忽略。 */
    var dynamicColor: Boolean
        get() = prefs.getBoolean(AppearanceRules.KEY_DYNAMIC, true)
        set(v) = prefs.edit().putBoolean(AppearanceRules.KEY_DYNAMIC, v).apply()

    /** 颜色模式：跟随系统（默认）/ 浅色 / 深色。 */
    var colorMode: ColorMode
        get() = ColorMode.of(prefs.getString(AppearanceRules.KEY_COLOR_MODE, null))
        set(v) = prefs.edit().putString(AppearanceRules.KEY_COLOR_MODE, v.key).apply()

    /** AMOLED 纯黑深色模式，默认关闭。 */
    var amoledDark: Boolean
        get() = prefs.getBoolean(AppearanceRules.KEY_AMOLED, false)
        set(v) = prefs.edit().putBoolean(AppearanceRules.KEY_AMOLED, v).apply()

    fun resolvedDark(systemDark: Boolean): Boolean = AppearanceRules.darkFor(colorMode, systemDark)

    /**
     * 本位币的**显示符号**。从 v13 起本位币是 `meta.base_currency`（ISO），
     * 符号由 [Currencies] 决定——符号不再是独立设置（以前那个「只改符号」的选项
     * 会让金额单位和数字对不上，已下线）。
     */
    val currency: String get() = Currencies.symbol(baseCurrency)

    /** 重标历史的预演：影响多少条、净资产（本位币）会从多少变到多少。 */
    data class RelabelPlan(val count: Int, val netBefore: Long, val netAfter: Long)

    fun relabelPlan(accountId: Long, iso: String, rateMicro: Long): RelabelPlan {
        val acc = accountMap()
        val all = entries()
        val hit = all.filter { e -> e.postings.any { it.accountId == accountId } }
        val before = Ledger.netAssets(acc.values, Ledger.visible(all))
        val after = all.map {
            if (it.postings.any { p -> p.accountId == accountId }) {
                Ledger.relabelEntry(it, acc, accountId, iso, rateMicro)
            } else {
                it
            }
        }
        return RelabelPlan(hit.size, before, Ledger.netAssets(acc.values, Ledger.visible(after)))
    }

    /**
     * 重标历史（**会改账**）：把该账户的全部历史分录按 [rateMicro] 折算成 [iso]，
     * 同时把该账户的币种改过去。返回改动的凭证条数。
     *
     * 动手之前先把整包快照落到 `files/backup-relabel-*.json`——出问题可以手工回灌。
     */
    fun relabelHistory(accountId: Long, iso: String, rateMicro: Long): Int {
        val acc = accountMap()
        val target = acc[accountId] ?: return 0
        if (rateMicro <= 0L) return 0
        val hit = entries().filter { e -> e.postings.any { it.accountId == accountId } }
        if (hit.isEmpty()) {
            db.upsertAccount(target.copy(currency = iso))
            return 0
        }
        backupJson("relabel")
        val out = hit.map { Ledger.relabelEntry(it, acc, accountId, iso, rateMicro) }
        db.replaceEntries(out)
        db.upsertAccount(target.copy(currency = iso))
        db.setRate(iso, rateMicro)
        return out.size
    }

    /** 危险操作前的整包快照（`files/backup-<tag>-<ts>.json`），返回文件名。 */
    fun backupJson(tag: String): String {
        val name = "backup-" + tag + "-" + System.currentTimeMillis() + ".json"
        try {
            java.io.File(app.filesDir, name).writeText(bundleJson(), Charsets.UTF_8)
        } catch (e: Exception) {
            // 备份失败也要让调用方知道；这里不吞异常
            throw e
        }
        return name
    }

    // ---------------------------------------------------------------- 备份与恢复

    /** 一份本机快照的元信息。只解析文件头，不建对象图。 */
    data class BackupInfo(
        val name: String,
        val at: Long,
        val bytes: Long,
        val entries: Int,
        val schema: Int,
        val book: String,
        val base: String
    )

    /**
     * 恢复预演：**现在这本账**和**快照**差多少。
     *
     * 恢复的语义是「变回快照那一刻」，所以这里给出的是**增 / 删 / 改**三档，
     * 而不是合并时会「更新几条」。用户在确认前必须看到「会丢掉 N 条」。
     */
    data class RestorePlan(
        val name: String,
        val at: Long,
        val book: String,
        val schema: Int,
        val snapBase: String,
        val nowBase: String,
        val snapEntries: Int,
        val nowEntries: Int,
        /** 只有快照里有：恢复后会被加回来。 */
        val added: Int,
        /** 只有现在有：恢复后会**消失**。 */
        val removed: Int,
        /** 两边都有但内容不同：恢复后回到快照那一版。 */
        val changed: Int,
        val netNow: Long,
        val netSnap: Long,
        /** 非空 = 不能恢复，值是给用户看的 key（`backup_bad_schema` 等）。 */
        val blocked: String? = null
    )

    private fun backupFiles(): List<java.io.File> =
        (app.filesDir.listFiles() ?: emptyArray())
            .filter { it.isFile && it.name.startsWith("backup-") && it.name.endsWith(".json") }
            .sortedByDescending { it.lastModified() }

    private fun readJson(f: java.io.File): JSONObject? = try {
        JSONObject(f.readText())
    } catch (e: Exception) {
        null
    }

    /** 本机快照列表，新的在前。解析不了的包直接跳过（不让一个坏文件挡住整页）。 */
    fun backups(): List<BackupInfo> = backupFiles().mapNotNull { f ->
        val root = readJson(f) ?: return@mapNotNull null
        BackupInfo(
            name = f.name,
            at = f.lastModified(),
            bytes = f.length(),
            entries = root.optJSONArray("entries")?.length() ?: 0,
            schema = root.optInt("schema", 0),
            book = root.optString("book", ""),
            base = root.optString("baseCurrency", BASE_DEFAULT)
        )
    }

    fun planRestore(name: String): RestorePlan? {
        val f = java.io.File(app.filesDir, name)
        if (!f.isFile) return null
        val root = readJson(f) ?: return null
        val schema = root.optInt("schema", 0)
        val snapBook = root.optString("book", "")
        val snapAcc = bundleAccounts(root).associateBy { it.id }
        val snapEnt = Ledger.visible(bundleEntries(root))
        val nowEnt = visibleEntries()
        val nowById = nowEnt.associateBy { it.id }
        val snapById = snapEnt.associateBy { it.id }

        var added = 0
        var changed = 0
        for ((id, e) in snapById) {
            val cur = nowById[id]
            if (cur == null) added++ else if (cur.updatedAt != e.updatedAt) changed++
        }
        var removed = 0
        for (id in nowById.keys) if (id !in snapById) removed++

        val blocked = when {
            schema < Ledger.MIN_COMPAT || schema > Ledger.SCHEMA -> "backup_bad_schema"
            snapBook.isNotEmpty() && snapBook != book.id -> "backup_other_book"
            else -> null
        }
        return RestorePlan(
            name = f.name,
            at = f.lastModified(),
            book = snapBook,
            schema = schema,
            snapBase = root.optString("baseCurrency", BASE_DEFAULT),
            nowBase = baseCurrency,
            snapEntries = snapEnt.size,
            nowEntries = nowEnt.size,
            added = added,
            removed = removed,
            changed = changed,
            netNow = Ledger.netAssets(accountMap().values, nowEnt),
            netSnap = Ledger.netAssets(snapAcc.values, snapEnt),
            blocked = blocked
        )
    }

    /**
     * 用快照**整体替换**这本账（不是合并）。
     *
     * 步骤：先给当前状态落一份 `backup-before-restore-*.json`（恢复错了还能再回来），
     * 再清空整本、按快照全量写回，最后把本位币也切回快照里的那个。
     *
     * 之所以不直接 `importBundle`：那是**合并**（按 updatedAt 取新、不删本地多出来的），
     * 恢复要的是「一模一样」，否则快照之后新记的凭证会留下来。
     */
    fun restoreBackup(name: String): Boolean {
        val f = java.io.File(app.filesDir, name)
        if (!f.isFile) return false
        val text = try {
            f.readText()
        } catch (e: Exception) {
            return false
        }
        val root = readJson(f) ?: return false
        val schema = root.optInt("schema", 0)
        if (schema < Ledger.MIN_COMPAT || schema > Ledger.SCHEMA) return false
        val snapBook = root.optString("book", "")
        if (snapBook.isNotEmpty() && snapBook != book.id) return false

        backupJson("before-restore")
        db.wipeBook()
        importBundle(text)
        root.optString("baseCurrency", "").takeIf { it.isNotEmpty() }?.let {
            db.setMeta("base_currency", it)
        }
        return true
    }

    /** 快照里的账户（与 [importBundle] 同一套字段，旧包缺 currency 就按本位币）。 */
    private fun bundleAccounts(root: JSONObject): List<Account> {
        val arr = root.optJSONArray("accounts") ?: return emptyList()
        val out = ArrayList<Account>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optLong("id", 0L)
            if (id == 0L) continue
            out.add(
                Account(
                    id = id,
                    name = o.optString("name", ""),
                    type = AccType.of(o.optString("type")),
                    parentId = if (o.has("parentId")) o.optLong("parentId") else null,
                    isGroup = o.optBoolean("isGroup", false),
                    archived = o.optBoolean("archived", false),
                    sortOrder = o.optInt("sortOrder", 0),
                    legacyKey = if (o.has("legacyKey")) o.optString("legacyKey") else null,
                    currency = o.optString("currency", BASE_DEFAULT),
                    groupKey = o.optString("groupKey", "")
                )
            )
        }
        return out
    }

    /** 快照里的凭证（只用于预演计数与净资产，不写库）。 */
    private fun bundleEntries(root: JSONObject): List<Entry> {
        val arr = root.optJSONArray("entries") ?: return emptyList()
        val out = ArrayList<Entry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optLong("id", 0L)
            if (id == 0L) continue
            out.add(
                Entry(
                    id = id,
                    date = o.optString("date", ""),
                    memo = o.optString("memo", ""),
                    reversalOf = if (o.has("reversalOf")) o.optLong("reversalOf") else null,
                    discountMinor = o.optLong("discountMinor", 0L),
                    discountNote = o.optString("discountNote", ""),
                    refundOf = if (o.has("refundOf")) o.optLong("refundOf") else null,
                    feeOf = if (o.has("feeOf")) o.optLong("feeOf") else null,
                    updatedAt = o.optLong("updatedAt", 0L),
                    notInBudget = o.optBoolean("notInBudget", false),
                    postings = parsePostings(o.optJSONArray("postings"))
                )
            )
        }
        return out
    }


    /** 某币种对当前本位币的汇率（1 单位 = rate/1e6）；没填过返回 null。 */
    fun rateOf(iso: String): Long? =
        if (iso == baseCurrency) 1_000_000L else db.rates()[iso]

    /** 记住一条汇率（下次记账带出来）。[source] 只用于历史展示：manual / fetch / base / relabel。 */
    fun setRate(iso: String, rateMicro: Long, source: String = "manual") {
        if (iso != baseCurrency && rateMicro > 0L) db.setRate(iso, rateMicro, source)
    }

    /** 某币种的汇率历史（新的在前），给汇率页的「历史」用。 */
    fun rateHistory(iso: String, limit: Int = 50): List<Db.RatePoint> = db.rateHistory(iso, limit)

    /** 汇率页要的「汇率 + 更新时间」；本位币不在这里面（它永远是 1.0）。 */
    fun rateRows(): Map<String, Pair<Long, Long>> = db.rateRows()

    /** 清掉某币种的汇率（汇率页的「留空保存」）。 */
    fun clearRate(iso: String) {
        if (iso != baseCurrency) db.clearRate(iso)
    }

    /**
     * 「批量拉取」最后一次成功的结果缓存（按本位币分开存）。value = 时间戳 + iso→micro。
     * 存在 SharedPreferences 里（同 prefs，重启还在）；格式坏了一律当没有。
     */
    fun cachedRates(base: String): Pair<Long, Map<String, Long>>? {
        val raw = prefs.getString("rates_cache_$base", null) ?: return null
        val parts = raw.split('|')
        if (parts.size != 3) return null
        val at = parts[0].toLongOrNull() ?: return null
        val isos = parts[1].split(',').filter { it.isNotEmpty() }
        val vals = parts[2].split(',').mapNotNull { it.toLongOrNull() }
        if (isos.isEmpty() || isos.size != vals.size) return null
        return at to isos.zip(vals).toMap()
    }

    /** 记下批量拉取的结果：时间戳 + 各币种 micro。 */
    fun saveCachedRates(base: String, at: Long, rates: Map<String, Long>) {
        prefs.edit().putString(
            "rates_cache_$base",
            "$at|${rates.keys.joinToString(",")}|${rates.values.joinToString(",")}"
        ).apply()
    }

    /**
     * 各账户的**原币**余额：外币账户累加 `origMinor`，本币账户与 [balances] 完全相同
     * （本币腿的 orig 恒等于 amount）。账户页显示用它。
     */
    fun balancesOrig(): Map<Long, Long> = Ledger.balancesOrig(visibleEntries())

    /** 当前本位币（ISO）。 */
    val baseCurrency: String get() = db.baseCurrency()

    /**
     * 改账户币种。**有分录的账户不允许改**：历史金额是按旧币种记的，
     * 改完账就自相矛盾（余额是 A 币、币种写 B 币）。重标历史留给后续的专门流程。
     *
     * 返回 false 表示被拒绝（调用方要给出提示）。
     */
    fun setAccountCurrency(id: Long, iso: String): Boolean {
        if (db.postingCount(id) > 0) return false
        val a = db.accounts().firstOrNull { it.id == id } ?: return false
        db.upsertAccount(a.copy(currency = Currencies.of(iso).iso))
        return true
    }

    /**
     * 旧的单一月度总额（元），只作为**回落值**保留：一个科目预算都没设时，
     * 首页仍按它显示总预算，老用户的数字不会凭空消失。
     */
    var budget: Double
        get() = prefs.getString("budget", "0")?.toDoubleOrNull() ?: 0.0
        set(v) = prefs.edit().putString("budget", v.toString()).apply()

    var davUrl: String
        get() = prefs.getString("dav_url", "") ?: ""
        set(v) = prefs.edit().putString("dav_url", v).apply()

    var davUser: String
        get() = prefs.getString("dav_user", "") ?: ""
        set(v) = prefs.edit().putString("dav_user", v).apply()

    var davPass: String
        get() = prefs.getString("dav_pass", "") ?: ""
        set(v) = prefs.edit().putString("dav_pass", v).apply()

    var lastSync: Long
        get() = prefs.getLong("last_sync", 0L)
        set(v) = prefs.edit().putLong("last_sync", v).apply()

    // ---------------------------------------------------------------- 读取

    fun accounts(): List<Account> = db.accounts()

    fun accountMap(): Map<Long, Account> = accounts().associateBy { it.id }

    // ---------------------------------------------------------------- 科目排序 / 隐藏

    /** 把科目在同类中上移 / 下移一位（只允许可见叶子科目）。 */
    fun moveCategory(id: Long, delta: Int): Boolean {
        val accs = accounts()
        val target = accs.firstOrNull { it.id == id } ?: return false
        if (!target.leaf || !target.isExpenseSide || target.archived) return false
        val layout = CategoryOrder.move(accs, target.type, id, delta) ?: return false
        db.setCategoryLayout(layout.active, layout.hidden)
        return true
    }

    /**
     * 隐藏 / 重新显示一个科目；隐藏只影响选择器，历史 / 预算 / 报表不动。
     * 返回 false 表示拒绝（同 type 最后一个可见科目不能隐藏）。
     */
    fun setCategoryHidden(id: Long, hidden: Boolean): Boolean {
        val accs = accounts()
        val target = accs.firstOrNull { it.id == id } ?: return false
        if (!target.leaf || !target.isExpenseSide) return false
        val layout = if (hidden) {
            CategoryOrder.hide(accs, target.type, id)
        } else {
            CategoryOrder.show(accs, target.type, id)
        } ?: return false
        db.setCategoryLayout(layout.active, layout.hidden)
        return true
    }

    /** 全部凭证（含红字）。 */
    fun entries(): List<Entry> = db.entries()

    /** 界面上显示的凭证：被冲销的原件与原红字都不单独出现。 */
    fun visibleEntries(): List<Entry> = Ledger.visible(entries())

    /**
     * 维度筛选：**多选语义是 AND** —— 选中的每一条都要命中。
     *
     * 同一维度内多选（两个项目）几乎不会出现，AND 主要服务于跨维度组合：
     * 「项目 X 且 商户 Y 且 标签 Z」。
     */
    private fun matches(
        e: Entry,
        filters: List<DimFilter>,
        tagMap: Map<Long, List<Long>>,
        acc: Map<Long, Account> = emptyMap(),
        refundNotes: Map<Long, List<String>> = emptyMap()
    ): Boolean {
        if (filters.isEmpty()) return true
        val dims = EntryDims(
            projectIds = e.postings.mapNotNull { it.projectId }.toSet(),
            merchantIds = e.postings.mapNotNull { it.merchantId }.toSet(),
            tagIds = (tagMap[e.id] ?: emptyList()).toSet()
        )
        // 「某一天」「只看支出/收入」不从维度表查，直接看凭证本身。
        // 只有真的带了这类条件时才计算：平时的维度筛选一行都不用多跑。
        val noteFields = if (filters.any { it.note != null }) {
            NoteSearch.fields(e, refundNotes[e.id] ?: emptyList()).map { it.second }
        } else emptyList()
        // v3.89 结构化条件：只在该条件存在时算，避免平时的列表筛选多跑账户 / 分录。
        val accountIds = if (filters.any { it.isAccount }) {
            e.postings.map { it.accountId }.toSet()
        } else emptySet()
        val categoryIds = if (filters.any { it.isCategory }) SearchFacts.categoryIds(e, acc) else emptySet()
        val amount = if (filters.any { it.amountMinMinor != null || it.amountMaxMinor != null }) {
            SearchFacts.amountMinor(e, acc)
        } else null
        val entryKind = if (filters.any { it.entryKind != null }) SearchFacts.entryKind(e, acc) else null
        return matchesFilters(
            filters, dims,
            dayOfMonth = if (filters.any { it.day != null }) e.day().dayOfMonth else null,
            kind = if (filters.any { it.kind != null }) kindOf(e, acc) else null,
            noteFields = noteFields,
            date = e.date,
            accountIds = accountIds,
            categoryIds = categoryIds,
            amountMinor = amount,
            entryKind = entryKind
        )
    }

    /**
     * 查询前的准备：标签表只在带标签筛选时取；账户表只在带方向 / 类型 / 账户 / 科目 / 金额条件时取；
     * 备注筛选才取退款备注。都按查询取一次，不是每条凭证取一次。
     */
    private fun filterContext(
        filters: List<DimFilter>
    ): Triple<Map<Long, List<Long>>, Map<Long, Account>, Map<Long, List<String>>> {
        val tagMap = if (filters.any { it.isTag }) db.entryTagMap() else emptyMap()
        val acc = if (filters.any {
                it.kind != null || it.entryKind != null || it.isAccount || it.isCategory ||
                    it.amountMinMinor != null || it.amountMaxMinor != null
            }
        ) accountMap() else emptyMap()
        val refunds = if (filters.any { it.note != null }) refundNotesByEntry() else emptyMap()
        return Triple(tagMap, acc, refunds)
    }

    /** 原凭证 id → 关联退款凭证的备注（不含空白；重复文本保留给 NoteSearch 去重）。 */
    fun refundNotesByEntry(): Map<Long, List<String>> =
        entries().filter { it.refundOf != null && it.memo.isNotBlank() }
            .groupBy({ it.refundOf!! }, { it.memo })

    fun monthEntries(ym: YearMonth, filters: List<DimFilter> = emptyList()): List<Entry> {
        val (tagMap, acc, refunds) = filterContext(filters)
        return visibleEntries().filter { it.month() == ym && matches(it, filters, tagMap, acc, refunds) }
    }

    /** 按维度/标签筛选后的全部可见凭证（报表与流水用）。 */
    fun entriesMatching(
        filters: List<DimFilter> = emptyList(),
        limit: Int = Int.MAX_VALUE
    ): List<Entry> {
        val (tagMap, acc, refunds) = filterContext(filters)
        return visibleEntries()
            .filter { matches(it, filters, tagMap, acc, refunds) }
            .sortedWith(compareByDescending<Entry> { it.date }.thenByDescending { it.id })
            .take(limit)
    }

    /** 按维度筛选后的各账户余额（只统计被筛中的凭证里的腿）。 */
    fun balancesMatching(filters: List<DimFilter> = emptyList()): Map<Long, Long> {
        if (filters.isEmpty()) return balances()
        val acc = accountMap()
        val out = HashMap<Long, Long>()
        for (e in entriesMatching(filters)) {
            for (p in e.postings) {
                val a = acc[p.accountId] ?: continue
                out[a.id] = (out[a.id] ?: 0L) + p.amountMinor * a.balanceSign
            }
        }
        return out
    }

    /** 凭证流水：全部可见凭证，日期倒序，最多 [limit] 条。 */
    fun streamEntries(limit: Int = 400): List<Entry> =
        visibleEntries()
            .sortedWith(compareByDescending<Entry> { it.date }.thenByDescending { it.id })
            .take(limit)

    fun expenseOf(ym: YearMonth, filters: List<DimFilter> = emptyList()): Double =
        Ledger.flowTotal(accounts(), convertForReport(monthEntries(ym, filters)), AccType.EXPENSE) / 100.0

    fun incomeOf(ym: YearMonth, filters: List<DimFilter> = emptyList()): Double =
        Ledger.flowTotal(accounts(), convertForReport(monthEntries(ym, filters)), AccType.INCOME) / 100.0

    /**
     * 某月**每天**的净额（分，收入 − 支出）：日 → 净额。首页日历用。
     *
     * 口径与首页的「本月收入 / 本月支出」一致：同样跟随维度筛选，用叶子账户的发生额。
     * 净额为 0 的日期不进返回值（日历上不显示数字）。
     */
    fun dailyNet(ym: YearMonth, filters: List<DimFilter> = emptyList()): Map<Int, Long> {
        val acc = accountMap()
        val expenseIds = acc.values.filter { it.leaf && it.type == AccType.EXPENSE }.map { it.id }.toSet()
        val incomeIds = acc.values.filter { it.leaf && it.type == AccType.INCOME }.map { it.id }.toSet()
        val out = HashMap<Int, Long>()
        for (e in convertForReport(monthEntries(ym, filters))) {
            var net = 0L
            for (p in e.postings) {
                when {
                    p.accountId in expenseIds -> net -= p.amountMinor
                    p.accountId in incomeIds -> net += p.amountMinor
                }
            }
            if (net != 0L) {
                val d = e.day().dayOfMonth
                out[d] = (out[d] ?: 0L) + net
            }
        }
        return out
    }

    fun netAssets(): Double =
        Ledger.netAssets(accounts(), convertForReport(visibleEntries())) / 100.0

    /** 账户余额（分），只含叶子。**当前本位币口径**（外币凭证已折算）。 */
    fun balances(): Map<Long, Long> = Ledger.balances(convertForReport(visibleEntries()))

    // ---------------------------------------------------------------- 本位币折算

    /**
     * 上一次报表折算里**因为缺汇率被跳过**的凭证数。
     *
     * 约定是「不按 1.0 兜底」——宁可在界面上说「N 笔缺汇率」，也不要悄悄给出一个错的净资产。
     */
    var lastMissingRate: Int = 0
        private set

    /** 折算用的汇率表；`db.rates()` 已经含本位币自己那一行（1.0）。 */
    private fun reportRates(): Map<String, Long> = db.rates()

    /**
     * 把凭证金额折算到**当前**本位币——只给报表口径用，不改库、不影响列表与编辑。
     *
     * 每条凭证按它自己的 [Entry.baseCurrency]（记账那一刻的本位币）逐腿换算；
     * **末腿承担舍入残差**，保证 Σ=0 不被四舍五入破坏。缺汇率的凭证整条跳过并计数。
     */
    private fun convertForReport(list: List<Entry>): List<Entry> {
        val base = baseCurrency
        val rates = reportRates()
        val acc = accountMap()
        var missing = 0
        val out = ArrayList<Entry>(list.size)
        for (e in list) {
            if (e.baseCurrency == base || e.postings.isEmpty()) {
                out.add(e)
                continue
            }
            val ps = ArrayList<Posting>(e.postings.size)
            var signed = 0L
            var ok = true
            for (i in 0 until e.postings.size - 1) {
                val p = e.postings[i]
                val v = Ledger.convert(p.amountMinor, e.baseCurrency, base, rates)
                if (v == null) {
                    ok = false
                    break
                }
                ps.add(p.copy(amountMinor = v))
                signed += signOf(acc, p) * v
            }
            if (!ok) {
                missing++
                continue
            }
            val last = e.postings.last()
            val s = signOf(acc, last)
            ps.add(last.copy(amountMinor = if (s == 0L) -signed else -signed * s))
            out.add(e.copy(postings = ps))
        }
        lastMissingRate = missing
        return out
    }

    /**
     * 当前本位币下，有多少条凭证因为缺汇率而**折算不出来**。
     *
     * 约定是「不按 1.0 兜底」：这些凭证不会进报表，所以必须显式告诉用户有几条、
     * 缺的是哪个币种（汇率页会一并列出缺的币种）。
     */
    fun missingRateEntries(): Int {
        val base = baseCurrency
        val rates = reportRates()
        return visibleEntries().count { e ->
            e.baseCurrency != base &&
                e.postings.any { Ledger.convert(it.amountMinor, e.baseCurrency, base, rates) == null }
        }
    }

    /**
     * 平衡是 `Σ sign(type)·amount = 0`（每条腿按自己的正常方向为正），
     * 所以缩放后要把**带符号的**残差吃掉，不能按 `Σ amount = 0` 算——收入腿两条都是正数。
     */
    private fun signOf(acc: Map<Long, Account>, p: Posting): Long =
        acc[p.accountId]?.balanceSign ?: 1L

    /**
     * 切换本位币的预演。
     *
     * 切换本身**不改任何历史数字**（每张凭证仍记着记账那一刻的 [Entry.baseCurrency]），
     * 变的是「折算到哪个本位币」——所以这里算出的是：切换后有多少条要重算、
     * 缺哪些汇率、净资产会从多少变成多少。
     */
    data class BaseSwitchPlan(
        val from: String,
        val to: String,
        /** baseCurrency 不等于目标本位币、需要折算的凭证数。 */
        val entriesConverted: Int,
        /** 折算要用但目前 `rates` 里没有的币种（含旧本位币）。 */
        val missingCurrencies: List<String>,
        /** 缺汇率、切换后会从报表里消失的凭证数。 */
        val entriesDropped: Int,
        val netNow: Long,
        val netAfter: Long
    )

    fun planBaseSwitch(to: String): BaseSwitchPlan {
        val from = baseCurrency
        val now = Ledger.netAssets(accounts(), convertForReport(visibleEntries()))
        if (to == from) {
            return BaseSwitchPlan(from, to, 0, emptyList(), 0, now, now)
        }
        val rates = db.rates()
        val r = rates[to] ?: return BaseSwitchPlan(from, to, 0, listOf(to), 0, now, now)
        // 切换后整张表都要按新基准缩放：new = old * 1e6 / r（r = 1 单位新本位币值多少旧本位币）
        val after = HashMap<String, Long>()
        for ((cur, v) in rates) after[cur] = scaleRate(v, r)
        after[to] = MICRO

        val acc = accountMap()
        var need = 0
        var dropped = 0
        val missing = LinkedHashSet<String>()
        val converted = ArrayList<Entry>(visibleEntries().size)
        for (e in visibleEntries()) {
            if (e.baseCurrency == to || e.postings.isEmpty()) {
                converted.add(e)
                continue
            }
            need++
            val ps = ArrayList<Posting>(e.postings.size)
            var signed = 0L
            var ok = true
            for (i in 0 until e.postings.size - 1) {
                val p = e.postings[i]
                val v = Ledger.convert(p.amountMinor, e.baseCurrency, to, after)
                if (v == null) {
                    ok = false
                    missing.add(e.baseCurrency)
                    break
                }
                ps.add(p.copy(amountMinor = v))
                signed += signOf(acc, p) * v
            }
            if (ok) {
                val last = e.postings.last()
                val s = signOf(acc, last)
                ps.add(last.copy(amountMinor = if (s == 0L) -signed else -signed * s))
                converted.add(e.copy(postings = ps, baseCurrency = to))
            } else {
                dropped++
            }
        }
        val netAfter = Ledger.netAssets(accounts(), converted)
        return BaseSwitchPlan(from, to, need, missing.toList(), dropped, now, netAfter)
    }

    /** 汇率换算：把「相对旧本位币」的 1e6 分值改成「相对新本位币」。 */
    private fun scaleRate(rateMicro: Long, r: Long): Long =
        if (r <= 0L) 0L else java.math.BigDecimal.valueOf(rateMicro)
            .multiply(java.math.BigDecimal.valueOf(MICRO))
            .divide(java.math.BigDecimal.valueOf(r), 0, java.math.RoundingMode.HALF_UP)
            .toLong()

    /**
     * 切换本位币（**会改口径**）。
     *
     * 只改 `meta.base_currency` 一行、外加把整张 `rates` 按新基准缩放：历史金额不动，
     * 报表从这一刻起按新本位币折算。动手前先落一份整包快照 `backup-base-<ts>.json`。
     *
     * 为什么必须缩放整张表：`rates` 存的是「1 单位外币 = 多少**当前**本位币」，
     * 换基准之后原来每一行的含义都变了（CNY 从 1.0 变成 1/r），不缩放会把所有折算算错。
     */
    fun switchBase(to: String): Boolean {
        if (to == baseCurrency) return false
        if (Currencies.of(to).iso != to) return false
        val rates = db.rates()
        val r = rates[to] ?: return false       // 没有目标币种的汇率，无从换算
        backupJson("base")
        val scaled = rates.map { (cur, v) -> cur to scaleRate(v, r) }
        db.setMeta("base_currency", to)
        for ((cur, v) in scaled) db.setRate(cur, v, "base")
        db.setRate(to, MICRO, "base")
        return true
    }

    /** 本地新建的凭证按**当前**本位币打标（Ledger 的构造器不知道本位币是谁）。 */
    private fun tagBase(e: Entry): Entry =
        if (e.baseCurrency == BASE_DEFAULT) e.copy(baseCurrency = baseCurrency) else e

    // ---------------------------------------------------------------- 预算

    /** 某月各科目的预算（分）：科目 id → 金额。 */
    fun budgetsOf(ym: YearMonth): Map<Long, Long> = db.budgetsOf(ym.toString())

    /**
     * 某月预算合计（分）：有按科目的设置就求和，否则回落到旧的单一总额。
     */
    fun budgetTotalOf(ym: YearMonth): Long {
        val perSubject = budgetsOf(ym)
        if (perSubject.isNotEmpty()) return perSubject.values.sum()
        return Math.round(budget * 100.0)
    }

    /**
     * 某月各支出科目的发生额（分），供预算进度用。
     * - includeNotInBudget=false：跳过带「Not in budget」的凭证（预算口径）；
     * - 子分类的支出同时累加到它的 top-level 父科目，父级预算因此包含子分类。
     */
    fun subjectSpendOf(
        ym: YearMonth,
        filters: List<DimFilter> = emptyList(),
        includeNotInBudget: Boolean = true
    ): Map<Long, Long> {
        val acc = accountMap()
        val expenseIds = acc.values.filter { it.leaf && it.type == AccType.EXPENSE }.map { it.id }.toSet()
        val out = HashMap<Long, Long>()
        for (e in convertForReport(monthEntries(ym, filters))) {
            if (!includeNotInBudget && e.notInBudget) continue
            for (p in e.postings) {
                if (p.accountId in expenseIds) {
                    out[p.accountId] = (out[p.accountId] ?: 0L) + p.amountMinor
                    val root = categoryRootOf(acc, p.accountId)
                    if (root != p.accountId) out[root] = (out[root] ?: 0L) + p.amountMinor
                }
            }
        }
        return out
    }

    private fun categoryRootOf(acc: Map<Long, Account>, id: Long): Long {
        val a = acc[id] ?: return id
        val p = a.parentId?.let { acc[it] } ?: return id
        return if (p.leaf && p.isExpenseSide && p.type == a.type) p.id else id
    }

    /** 旧版「单一月度总额」预算的已用金额：全部支出，但跳过 Not in budget 的凭证。 */
    fun budgetExpenseOf(ym: YearMonth, filters: List<DimFilter> = emptyList()): Long {
        val acc = accountMap()
        val expenseIds = acc.values.filter { it.leaf && it.type == AccType.EXPENSE }.map { it.id }.toSet()
        var sum = 0L
        for (e in convertForReport(monthEntries(ym, filters))) {
            if (e.notInBudget) continue
            for (p in e.postings) if (p.accountId in expenseIds) sum += p.amountMinor
        }
        return sum
    }

    /** 设某科目当月预算（分）；≤ 0 表示清掉。 */
    fun setBudget(ym: YearMonth, accountId: Long, amountMinor: Long) =
        db.setBudget(accountId, ym.toString(), amountMinor)

    /**
     * 沿用某个来源月份的按科目预算：只补目标月**还没设**的科目，不覆盖已有设置。
     * 返回补上的科目数。
     */
    fun carryBudgets(from: YearMonth, to: YearMonth): Int {
        val src = db.budgetsOf(from.toString())
        if (src.isEmpty()) return 0
        val dst = db.budgetsOf(to.toString())
        var n = 0
        for ((accId, amount) in src) {
            if (dst.containsKey(accId) || amount <= 0L) continue
            db.setBudget(accId, to.toString(), amount)
            n++
        }
        return n
    }

    // ---------------------------------------------------------------- 周期/分期

    fun rules(): List<RecurringRule> = db.rules()

    fun addRule(r: RecurringRule): Long = db.insertRule(r)

    // ---------------------------------------------------------------- 标签

    fun tags(): List<Tag> = db.tags()

    /** 按名字取标签，没有就建（记账页里临时打标签用）。 */
    fun tagOf(name: String): Tag? {
        val n = name.trim()
        if (n.isEmpty()) return null
        tags().firstOrNull { it.name == n }?.let { return it }
        val id = db.insertTag(n)
        return Tag(id, n)
    }

    fun entryTagIds(entryId: Long): List<Long> = db.entryTagMap()[entryId] ?: emptyList()

    // ---------------------------------------------------------------- 退款

    /** 原凭证 id → 已退金额（分），首页列表一次拿走，避免每行查一次库。 */
    fun refundMap(): Map<Long, Long> {
        val out = HashMap<Long, Long>()
        for (e in entries()) {
            val of = e.refundOf ?: continue
            val leg = e.postings.firstOrNull()?.amountMinor ?: 0L
            out[of] = (out[of] ?: 0L) + (-leg)
        }
        return out
    }

    /** 有折扣的凭证：entryId → 折扣额（分）。首页列表用它标一个气泡。 */
    fun discountMap(): Map<Long, Long> {
        val out = HashMap<Long, Long>()
        for (e in entries()) {
            if (e.discountMinor > 0L) out[e.id] = e.discountMinor
        }
        return out
    }

    // ---------------------------------------------------------------- 手续费

    /** 转账 id → 已收手续费（分）。 */
    fun feeMap(): Map<Long, Long> {
        val out = HashMap<Long, Long>()
        for (e in entries()) {
            val of = e.feeOf ?: continue
            val leg = e.postings.firstOrNull()?.amountMinor ?: 0L
            out[of] = (out[of] ?: 0L) + leg
        }
        return out
    }

    fun feesOf(entryId: Long): List<Entry> = entries().filter { it.feeOf == entryId }

    fun deleteFeesOf(entryId: Long): Int {
        var n = 0
        for (f in feesOf(entryId)) {
            db.deleteEntryPhysically(f.id)
            n++
        }
        return n
    }

    /** 「手续费」支出科目：没有就建一个（归在支出组下）。 */
    fun feeSubject(): Account? {
        val existing = accounts().firstOrNull { it.leaf && it.type == AccType.EXPENSE && it.name == FEE_SUBJECT }
        if (existing != null) return existing
        val id = db.insertExpenseSubject(FEE_SUBJECT)
        return accountMap()[id]
    }

    /** 记一笔提现手续费（独立凭证，指回转账）。 */
    fun addFee(transfer: Entry, amountMinor: Long, payAccountId: Long, date: String): Long {
        val cat = feeSubject() ?: return 0L
        val payType = accountMap()[payAccountId]?.ledgerType ?: AccType.ASSET
        val fee = Ledger.fee(transfer, amountMinor, cat.id, payAccountId, date, payAccountType = payType)
        if (Ledger.validate(fee, accountMap()) != null) return 0L
        return addEntry(fee)
    }

    /**
     * 删除一张凭证：转账要连带删掉它的手续费（手续费是派生凭证，不留在回收站里）。
     * 其余情况按红字冲销处理，原件可以从回收站撤回。
     */
    fun deleteVoucher(id: Long) {
        val e = db.entry(id) ?: return
        deleteFeesOf(id)
        deleteRefundsOf(id)
        val rev = Ledger.reversal(e, Ids.next(), System.currentTimeMillis(), L.t("reversal_prefix"))
        addEntry(rev)
    }
    /** 某条凭证名下的退款凭证。 */
    fun refundsOf(entryId: Long): List<Entry> = entries().filter { it.refundOf == entryId }

    fun setChannel(id: Long, channel: String) = db.setChannel(id, channel)

    fun setAccountGroup(id: Long, key: String) = db.setAccountGroup(id, key)

    /** 手续费科目名按当前语言取，建科目时就用对的语言落库。 */
    private val FEE_SUBJECT get() = L.t("fee_subject")

    /**
     * 删除某条凭证名下的退款。
     *
     * 退款是我们生成出来的派生凭证（记录列表里本来就不单独展示），所以这里**物理删除**
     * 而不是冲销——否则「删除退款」会在回收站里再堆一张没人看得懂的红字。
     */
    fun deleteRefundsOf(entryId: Long): Int {
        var n = 0
        for (r in refundsOf(entryId)) {
            db.deleteEntryPhysically(r.id)
            n++
        }
        return n
    }

    /** 这条凭证已经被退回去多少（分）。 */
    fun refundedOf(entryId: Long): Long =
        entries().filter { it.refundOf == entryId }.sumOf { e ->
            // 退款凭证里科目腿是负数，取反即为退回金额
            -(e.postings.firstOrNull()?.amountMinor ?: 0L)
        }.takeIf { it > 0 } ?: 0L

    /** 给某条凭证记一笔退款（单独一张凭证，`refundOf` 指回原凭证）。 */
    fun addRefund(
        original: Entry,
        amountMinor: Long,
        income: Boolean,
        date: String,
        note: String = ""
    ): Long {
        val acc = accountMap()
        val subject = original.postings.firstOrNull { acc[it.accountId]?.isExpenseSide == true }
            ?: return 0L
        val payer = original.postings.firstOrNull { acc[it.accountId]?.isExpenseSide != true }
            ?: return 0L
        val memo = note.ifEmpty { original.memo }
        val payerType = acc[payer.accountId]?.ledgerType ?: AccType.ASSET
        val refund = Ledger.refund(
            original = original,
            amountMinor = amountMinor,
            accountId = payer.accountId,
            categoryId = subject.accountId,
            date = date,
            income = income,
            memo = memo,
            accountType = payerType
        )
        if (Ledger.validate(refund, acc) != null) return 0L
        return addEntry(refund)
    }

    fun renameTag(id: Long, name: String) = db.renameTag(id, name)

    fun deleteTag(id: Long) = db.deleteTag(id)

    /** 标签 → 挂了多少张凭证。 */
    fun tagUsage(): Map<Long, Int> = db.tagUsage()

    /** 某张凭证的标签名（导出 CSV 用）。 */
    fun tagNamesOf(entryId: Long): List<String> {
        val ids = entryTagIds(entryId)
        if (ids.isEmpty()) return emptyList()
        val byId = tags().associateBy { it.id }
        return ids.mapNotNull { byId[it]?.name }
    }

    /** 至少挂在一张凭证上的标签 id（筛选列表只列这些，免得留一堆空标签）。 */
    fun usedTagIds(): Set<Long> = db.entryTagMap().values.flatten().toSet()

    fun setEntryTags(entryId: Long, tagIds: List<Long>) = db.setEntryTags(entryId, tagIds)

    /** 凭证标签的显示文本（`#出差 #报销`），无标签返回空串。 */
    fun tagLabelOf(entryId: Long): String {
        val ids = entryTagIds(entryId)
        if (ids.isEmpty()) return ""
        val byId = tags().associateBy { it.id }
        return ids.mapNotNull { byId[it]?.name }.joinToString(" ") { "#$it" }
    }

    /** 编辑已有规则：整条写回（进度与下次到期日由 UI 决定是否保留）。 */
    fun updateRule(r: RecurringRule) = db.upsertRule(r.copy(updatedAt = System.currentTimeMillis()))

    fun setRuleActive(id: Long, active: Boolean) = db.setRuleActive(id, active)

    fun deleteRule(id: Long) = db.deleteRule(id)

    /**
     * 前台补记：把今天（含）之前到期的规则逐次落成凭证，返回补记条数。
     * 启动时跑一次就够；凭证日期用**到期日**，晚开几天也不会记错月份。
     */
    fun postDueRules(today: LocalDate = LocalDate.now()): Int {
        val rules = db.rules()
        if (rules.isEmpty()) return 0
        val base = baseCurrency
        val rates = db.rates()
        val due = Recurring.dueEntries(today, rules, accountMap(), base) { iso ->
            if (iso.equals(base, ignoreCase = true)) MICRO else rates[iso] ?: 0L
        }
        if (due.isEmpty()) return 0
        for ((_, entry) in due) db.insertEntry(tagBase(entry))
        // 只有真正记出凭证的规则才推进；外币缺汇率的规则保持 due 状态（补汇率后下次再补）。
        val postedRuleIds = due.map { it.first.id }.toSet()
        for (r in rules) {
            if (r.id !in postedRuleIds) continue
            val f = Recurring.finalState(r, today)
            if (f.doneCount != r.doneCount || f.nextDate != r.nextDate || f.active != r.active) {
                db.updateRuleProgress(r.id, f.doneCount, f.nextDate, f.active)
            }
        }
        return due.size
    }

    /** 期初余额的对方账户（权益类叶子）。seed 已建「期初余额」，这里只做兜底补建。 */
    fun openingEquityId(): Long? {
        accounts().firstOrNull { it.type == AccType.EQUITY && it.leaf }?.let { return it.id }
        val id = db.insertAccount("期初余额", AccType.EQUITY, null)
        return if (id > 0L) id else null
    }

    /**
     * 兼容投影：一条两腿凭证 → 一条旧版 `Record`。
     * 转账等没有费用/收入腿的凭证不出现在旧视图里（它们本来也不该算进支出）。
     */
    fun monthRecords(ym: YearMonth, filters: List<DimFilter> = emptyList()): List<Record> {
        val acc = accountMap()
        val dims = dimNames()
        return monthEntries(ym, filters).mapNotNull { project(it, acc, dims) }
    }

    /** 任意日期区间的记录（统计页按周/按年用），口径与 monthRecords 一致。 */
    fun recordsIn(
        from: java.time.LocalDate,
        to: java.time.LocalDate,
        filters: List<DimFilter> = emptyList()
    ): List<Record> {
        val acc = accountMap()
        val dims = dimNames()
        val (tagMap, accM, refunds) = filterContext(filters)
        return visibleEntries()
            .filter { e ->
                val d = try { java.time.LocalDate.parse(e.date) } catch (ex: Exception) { null }
                d != null && !d.isBefore(from) && !d.isAfter(to) && matches(e, filters, tagMap, accM, refunds)
            }
            .mapNotNull { project(it, acc, dims) }
    }

    fun live(): List<Record> {
        val acc = accountMap()
        val dims = dimNames()
        return visibleEntries().mapNotNull { project(it, acc, dims) }
    }

    /** 维度 id → 名字；含已归档的，历史上引用过的还要显示得出来。 */
    private class DimNames(val projects: Map<Long, String>, val merchants: Map<Long, String>)

    private fun dimNames(): DimNames = DimNames(
        allProjects().associate { it.id to it.name },
        allMerchants().associate { it.id to it.name }
    )

    private fun project(e: Entry, acc: Map<Long, Account>, dims: DimNames): Record? {
        // 退款是独立凭证，但**不对用户单独展示**：只在原凭证上标注「已退款」
        if (e.refundOf != null || e.feeOf != null) return null
        val pnlLegs = e.postings.filter { p ->
            acc[p.accountId]?.let { it.leaf && it.isExpenseSide } == true
        }
        if (pnlLegs.isEmpty()) return null
        // 与 kindOf 一致：有费用腿就是支出，否则是收入。拆分类时把所有损益腿并成一行凭证。
        val expLegs = pnlLegs.filter { acc[it.accountId]?.type == AccType.EXPENSE }
        val legs = if (expLegs.isNotEmpty()) expLegs else pnlLegs
        val leg = legs.first()
        val a = acc[leg.accountId] ?: return null
        val names = listOfNotNull(
            leg.projectId?.let { dims.projects[it] },
            leg.merchantId?.let { dims.merchants[it] }
        )
        // 钱从哪个账户出/进——外币的原币金额挂在它身上（科目腿恒为本位币）。
        // 多账户 / 多币种的多腿凭证没有唯一原币金额（如工资分两个账户、换汇带损益），
        // 这时列表按本位币合计显示；单账户的外币凭证仍保持原来的原币显示。
        val others = e.postings.filter { p -> legs.none { it === p } }
        val moneyLeg = if (others.size == 1) {
            others.firstOrNull {
                it.origCurrency.isNotEmpty() &&
                    !it.origCurrency.equals(baseCurrency, ignoreCase = true)
            }
        } else null
        val totalMinor = legs.sumOf { it.amountMinor }
        val parts = legs.mapNotNull { p ->
            val pa = acc[p.accountId] ?: return@mapNotNull null
            RecordPart(pa.legacyKey ?: "other", p.amountMinor / 100.0, accountLabel(pa))
        }
        return Record(
            id = e.id,
            income = a.type == AccType.INCOME,
            amount = abs(totalMinor) / 100.0,
            category = a.legacyKey ?: "other",
            note = e.memo,
            date = e.date,
            updatedAt = e.updatedAt,
            dimLabel = names.joinToString(" · "),
            origAmount = if (moneyLeg != null) abs(moneyLeg.origMinor) / 100.0 else 0.0,
            currency = moneyLeg?.origCurrency ?: "",
            parts = parts,
            notInBudget = e.notInBudget
        )
    }

    // ---------------------------------------------------------------- 写入

    fun addExpense(
        date: String,
        amountMinor: Long,
        categoryId: Long,
        accountId: Long,
        memo: String,
        projectId: Long? = null,
        merchantId: Long? = null
    ): Long {
        val payType = accountMap()[accountId]?.ledgerType ?: AccType.ASSET
        return db.insertEntry(tagBase(Ledger.expense(
            date, amountMinor, categoryId, accountId, memo, projectId, merchantId, payType
        )))
    }

    fun addIncome(
        date: String,
        amountMinor: Long,
        categoryId: Long,
        accountId: Long,
        memo: String,
        projectId: Long? = null,
        merchantId: Long? = null
    ): Long {
        val payType = accountMap()[accountId]?.ledgerType ?: AccType.ASSET
        return db.insertEntry(tagBase(Ledger.income(
            date, amountMinor, categoryId, accountId, memo, projectId, merchantId, payType
        )))
    }

    fun addEntry(e: Entry): Long = db.insertEntry(tagBase(e))

    /** 删除 = 红字冲销。 */
    fun deleteEntry(id: Long): Boolean = db.reverseEntry(id) != null

    /** 清空：物理删除全部凭证（账户与科目保留）。 */
    fun clear() = db.deleteAllEntries()

    // ---------------------------------------------------------------- 维度

    /** 选择器用的维度（已归档的不出现）。 */
    fun projects(): List<Project> = db.projects()

    fun merchants(): List<Merchant> = db.merchants()

    /** 管理页用的维度（含已归档）。 */
    fun allProjects(): List<Project> = db.projects(includeArchived = true)

    fun allMerchants(): List<Merchant> = db.merchants(includeArchived = true)

    /** 编辑已有记录时读回维度（`Record` 是旧口径的投影，不带这两个字段）。 */
    fun dimensionsOf(entryId: Long): Pair<Long?, Long?> {
        val e = db.entry(entryId) ?: return null to null
        val leg = e.postings.firstOrNull { it.projectId != null || it.merchantId != null }
            ?: e.postings.firstOrNull()
        return leg?.projectId to leg?.merchantId
    }

    // ---------------------------------------------------------------- 回收站

    /** 一条被冲销的记录：[reversalId] 是那条红字凭证，[record] 是原件投影。 */
    class Reversed(val reversalId: Long, val record: Record)

    /**
     * 回收站：被红字冲销掉、且仍能投影成记录的凭证。
     * 转账/期初这类没有费用腿的凭证不列（它们在列表里本来就不可见）。
     */
    fun deletedRecords(): List<Reversed> {
        val all = entries()
        val byId = all.associateBy { it.id }
        val acc = accountMap()
        val dims = dimNames()
        val out = ArrayList<Reversed>()
        for (e in all) {
            val origId = e.reversalOf ?: continue
            val orig = byId[origId] ?: continue
            val r = project(orig, acc, dims) ?: continue
            out.add(Reversed(e.id, r))
        }
        return out.sortedByDescending { it.record.updatedAt }
    }

    /** 恢复已冲销：物理删掉红字凭证，原件重新出现在列表里。 */
    fun restoreReversed(reversalId: Long) = db.deleteEntryPhysically(reversalId)

    // ---------------------------------------------------------------- 同步

    /** v2 快照：账户 + 凭证（含分录）。entries 是原子单位。 */
    fun bundleJson(): String {
        val acc = JSONArray()
        for (a in accounts()) {
            acc.put(JSONObject().apply {
                put("id", a.id)
                put("name", a.name)
                put("type", a.type.name)
                if (a.parentId != null) put("parentId", a.parentId)
                put("isGroup", a.isGroup)
                put("archived", a.archived)
                put("sortOrder", a.sortOrder)
                if (a.legacyKey != null) put("legacyKey", a.legacyKey)
                put("currency", a.currency)
                put("groupKey", a.groupKey)
            })
        }
        val ent = JSONArray()
        for (e in entries()) {
            ent.put(JSONObject().apply {
                put("id", e.id)
                put("date", e.date)
                put("memo", e.memo)
                if (e.reversalOf != null) put("reversalOf", e.reversalOf)
                put("baseCurrency", e.baseCurrency)
                put("notInBudget", e.notInBudget)
                put("updatedAt", e.updatedAt)
                put("postings", JSONArray().apply {
                    for (p in e.postings) put(JSONObject().apply {
                        put("accountId", p.accountId)
                        put("amountMinor", p.amountMinor)
                        if (p.projectId != null) put("projectId", p.projectId)
                        if (p.merchantId != null) put("merchantId", p.merchantId)
                        // 原币是**显示**用的，丢了不会让账不平，但会让「我到底花了几美元」消失
                        put("origMinor", p.origMinor)
                        put("origCurrency", p.origCurrency)
                        put("rateMicro", p.rateMicro)
                    })
                })
            })
        }
        // v3：维度也要整包带走，否则另一台设备上的分录会指向不存在的项目/商户
        val proj = JSONArray()
        // includeArchived：归档也是一种状态，丢了它就等于把归档的项目/商户复活或删掉
        for (p in allProjects()) {
            proj.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("archived", p.archived)
                put("sortOrder", p.sortOrder)
            })
        }
        val merch = JSONArray()
        for (m in allMerchants()) {
            merch.put(JSONObject().apply {
                put("id", m.id)
                put("name", m.name)
                put("archived", m.archived)
            })
        }
        // v4：预算也整包带走（它是设置，丢了另一台设备就看不到进度）
        val bud = JSONArray()
        for (b in db.allBudgets()) {
            bud.put(JSONObject().apply {
                put("accountId", b.accountId)
                put("month", b.month)
                put("amountMinor", b.amountMinor)
            })
        }
        // 周期规则也要带走：不然换台设备，规则只留在原来那台
        val rec = JSONArray()
        for (r in rules()) {
            rec.put(JSONObject().apply {
                put("id", r.id)
                put("name", r.name)
                put("categoryId", r.categoryId)
                put("accountId", r.accountId)
                put("amountMinor", r.amountMinor)
                put("memo", r.memo)
                put("freq", r.freq)
                put("dayOfMonth", r.dayOfMonth)
                put("monthOfYear", r.monthOfYear)
                put("weekday", r.weekday)
                put("totalCount", r.totalCount)
                put("doneCount", r.doneCount)
                put("nextDate", r.nextDate)
                put("active", r.active)
                put("updatedAt", r.updatedAt)
            })
        }
        // 汇率表：切换本位币后折算全靠它，丢了两台设备算出来的净资产会不一样
        val rateArr = JSONArray()

        for ((cur, micro) in db.rates()) {
            rateArr.put(JSONObject().apply {
                put("currency", cur)
                put("rateMicro", micro)
            })
        }
        // 标签：名字表 + 凭证归属，都进包（entry_id 跨设备稳定）
        val tagArr = JSONArray()
        for (t in tags()) {
            tagArr.put(JSONObject().apply {
                put("id", t.id)
                put("name", t.name)
            })
        }
        val etArr = JSONArray()
        for ((entryId, tagIds) in db.entryTagMap()) {
            for (tagId in tagIds) {
                etArr.put(JSONArray().apply {
                    put(entryId)
                    put(tagId)
                })
            }
        }
        return JSONObject().apply {
            put("app", "kioku-ledger")
            put("schema", Ledger.SCHEMA)
            // 一个端点可能被多本账共用：带上账本 id，导入时拒绝串账
            put("book", book.id)
            put("exportedAt", System.currentTimeMillis())
            put("accounts", acc)
            put("projects", proj)
            put("merchants", merch)
            put("budgets", bud)
            put("recurring", rec)
            put("baseCurrency", db.baseCurrency())
            put("rates", rateArr)
            put("tags", tagArr)
            put("entryTags", etArr)
            put("entries", ent)
        }.toString()
    }

    /**
     * 合并远端快照：按 id 取 updatedAt 较新者，凭证整体替换。返回变化条数。
     *
     * 只接受 [Ledger.MIN_COMPAT]..[Ledger.SCHEMA] 的包。schema 18 改了信用卡记账方向，
     * 旧 JSON 快照可能带相反方向的历史分录，直接拒绝而不是静默漏账。
     *
     * 返回变更条数（≥0）；无法解析 / 版本不符 / 属于别的书返回负值。同步调用方必须
     * 把负值当作错误并停止上传，不能把「拒绝合并」误当成 0 条变更覆盖远端。
     */
    fun importBundle(text: String): Int {
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            return -2
        }
        val schema = root.optInt("schema", 1)
        if (schema < Ledger.MIN_COMPAT || schema > Ledger.SCHEMA) return -1   // 版本不匹配：拒绝写入
        // 同一个 WebDAV 端点被多本账共用时，别把别的账合并进来（旧包没有 book 字段，默认放行）
        val remoteBook = root.optString("book", "")
        if (remoteBook.isNotEmpty() && remoteBook != book.id) return -3

        var changed = 0

        // 维度先写：分录可能引用它们
        val projArr = root.optJSONArray("projects") ?: JSONArray()
        for (i in 0 until projArr.length()) {
            val o = projArr.optJSONObject(i) ?: continue
            val id = o.optLong("id", 0L)
            if (id == 0L) continue
            db.upsertProject(
                Project(id, o.optString("name", ""), o.optBoolean("archived", false), o.optInt("sortOrder", 0))
            )
            changed++
        }
        val merchArr = root.optJSONArray("merchants") ?: JSONArray()
        for (i in 0 until merchArr.length()) {
            val o = merchArr.optJSONObject(i) ?: continue
            val id = o.optLong("id", 0L)
            if (id == 0L) continue
            db.upsertMerchant(Merchant(id, o.optString("name", ""), o.optBoolean("archived", false)))
            changed++
        }

        val budArr = root.optJSONArray("budgets") ?: JSONArray()
        for (i in 0 until budArr.length()) {
            val o = budArr.optJSONObject(i) ?: continue
            val accountId = o.optLong("accountId", 0L)
            val month = o.optString("month", "")
            if (accountId == 0L || month.isEmpty()) continue
            db.setBudget(accountId, month, o.optLong("amountMinor", 0L))
            changed++
        }

        // 周期规则：同一 id 取 updatedAt 较新的那份（补记会推进 doneCount/nextDate，
        // 无脑覆盖会让另一台设备上已经记过的期数倒退）
        val localRules = rules().associateBy { it.id }
        val recArr = root.optJSONArray("recurring") ?: JSONArray()
        for (i in 0 until recArr.length()) {
            val o = recArr.optJSONObject(i) ?: continue
            val id = o.optLong("id", 0L)
            if (id == 0L) continue
            val incoming = RecurringRule(
                id = id,
                name = o.optString("name", ""),
                categoryId = o.optLong("categoryId", 0L),
                accountId = o.optLong("accountId", 0L),
                amountMinor = o.optLong("amountMinor", 0L),
                memo = o.optString("memo", ""),
                freq = o.optString("freq", "monthly"),
                dayOfMonth = o.optInt("dayOfMonth", 1),
                monthOfYear = o.optInt("monthOfYear", 1),
                weekday = o.optInt("weekday", 1),
                totalCount = o.optInt("totalCount", 0),
                doneCount = o.optInt("doneCount", 0),
                nextDate = o.optString("nextDate", ""),
                active = o.optBoolean("active", true),
                updatedAt = o.optLong("updatedAt", 0L)
            )
            if (incoming.nextDate.isEmpty() || incoming.categoryId == 0L || incoming.accountId == 0L) continue
            val local = localRules[id]
            if (local == null || incoming.updatedAt > local.updatedAt) {
                db.upsertRule(incoming)
                changed++
            }
        }

        // 标签：先名字表、再凭证归属
        val tagArr = root.optJSONArray("tags") ?: JSONArray()
        for (i in 0 until tagArr.length()) {
            val o = tagArr.optJSONObject(i) ?: continue
            val id = o.optLong("id", 0L)
            val name = o.optString("name", "")
            if (id == 0L || name.isEmpty()) continue
            db.upsertTag(Tag(id, name))
            changed++
        }
        val etArr = root.optJSONArray("entryTags") ?: JSONArray()
        for (i in 0 until etArr.length()) {
            val pair = etArr.optJSONArray(i) ?: continue
            val entryId = pair.optLong(0, 0L)
            val tagId = pair.optLong(1, 0L)
            if (entryId == 0L || tagId == 0L) continue
            db.upsertEntryTag(entryId, tagId)
            changed++
        }

        // 汇率：本机没有的币种才补，已有的不覆盖——远端可能是个更旧的包，
        // 覆盖会把本机刚手工填的汇率顶掉（汇率没有 updatedAt 可比较，见 v13 的 rates 表）
        val rateArr = root.optJSONArray("rates") ?: JSONArray()
        // 必须是**物理行**：db.rates() 会 putIfAbsent 一个本位币行，
        // 用它判断「本地已有」会让本位币的 1.0 永远写不回库（新账本 / 恢复后都缺）
        val localRates = db.rateRows().keys
        for (i in 0 until rateArr.length()) {
            val o = rateArr.optJSONObject(i) ?: continue
            val cur = o.optString("currency", "")
            val micro = o.optLong("rateMicro", 0L)
            if (cur.isEmpty() || micro <= 0L) continue
            if (cur !in localRates) {
                db.setRate(cur, micro)
                changed++
            }
        }

        val localAcc = accountMap().toMutableMap()
        val accArr = root.optJSONArray("accounts") ?: JSONArray()
        for (i in 0 until accArr.length()) {
            val o = accArr.optJSONObject(i) ?: continue
            val id = o.optLong("id", 0L)
            if (id == 0L) continue
            val a = Account(
                id = id,
                name = o.optString("name", ""),
                type = AccType.of(o.optString("type")),
                parentId = if (o.has("parentId")) o.optLong("parentId") else null,
                isGroup = o.optBoolean("isGroup", false),
                archived = o.optBoolean("archived", false),
                sortOrder = o.optInt("sortOrder", 0),
                legacyKey = if (o.has("legacyKey")) o.optString("legacyKey") else null,
                // 旧包没有 currency：按本位币处理，正确
                currency = o.optString("currency", BASE_DEFAULT),
                groupKey = o.optString("groupKey", "")
            )
            if (localAcc[id] == null) {
                db.upsertAccount(a)
                localAcc[id] = a
                changed++
            } else if (CategoryOrder.needsSync(localAcc[id]!!, a)) {
                db.upsertAccount(a)
                localAcc[id] = a
                changed++
            }
        }

        /** 本次合并里的冲突：true = 保留远端（本机被覆盖），false = 保留本机（远端被忽略）。 */
        val conflicts = ArrayList<Boolean>()
        val localEnt = entries().associateBy { it.id }
        val entArr = root.optJSONArray("entries") ?: JSONArray()
        for (i in 0 until entArr.length()) {
            val o = entArr.optJSONObject(i) ?: continue
            val id = o.optLong("id", 0L)
            if (id == 0L) continue
            val remote = Entry(
                id = id,
                date = o.optString("date", ""),
                memo = o.optString("memo", ""),
                reversalOf = if (o.has("reversalOf")) o.optLong("reversalOf") else null,
                discountMinor = o.optLong("discountMinor", 0L),
                discountNote = o.optString("discountNote", ""),
                refundOf = if (o.has("refundOf")) o.optLong("refundOf") else null,
                feeOf = if (o.has("feeOf")) o.optLong("feeOf") else null,
                notInBudget = o.optBoolean("notInBudget", false),
                updatedAt = o.optLong("updatedAt", 0L),
                postings = parsePostings(o.optJSONArray("postings"))
            )
            if (Ledger.validate(remote, localAcc) != null) continue
            val cur = localEnt[id]
            // 冲突判定：同一条记录两边都有、内容不同，且**双方都在上次同步之后改过**。
            // 只有一方改过属于正常同步，不算冲突。
            if (cur != null && Ledger.isConflict(cur, remote, lastSync)) {
                conflicts.add(remote.updatedAt > cur.updatedAt)
            }
            if (cur == null || remote.updatedAt > cur.updatedAt) {
                db.upsertEntry(remote)
                changed++
            }
        }
        lastConflicts = conflicts.size
        lastConflictRemoteWins = conflicts.count { it }
        return changed
    }


    /** 上次同步的冲突条数（供设置页展示）。 */
    var lastConflicts: Int = 0
        private set

    /** 上次同步的冲突里，有多少条是「保留远端、本机被覆盖」。 */
    var lastConflictRemoteWins: Int = 0
        private set
    private fun parsePostings(arr: JSONArray?): List<Posting> {
        if (arr == null) return emptyList()
        val out = ArrayList<Posting>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                Posting(
                    accountId = o.optLong("accountId"),
                    amountMinor = o.optLong("amountMinor"),
                    projectId = if (o.has("projectId")) o.optLong("projectId") else null,
                    merchantId = if (o.has("merchantId")) o.optLong("merchantId") else null,
                    // 旧包没有这三项：按「本位币、汇率 1.0、原币=本位币金额」还原
                    origMinor = if (o.has("origMinor")) o.optLong("origMinor") else o.optLong("amountMinor"),
                    origCurrency = o.optString("origCurrency", ""),
                    rateMicro = o.optLong("rateMicro", MICRO).let { if (it <= 0L) MICRO else it }
                )
            )
        }
        return out
    }

    // ---------------------------------------------------------------- CSV

    /**
     * CSV 导入：每条旧格式记录 → 一条两腿凭证（走默认现金账户）。
     * 去重口径沿用旧规则（同键按出现次数比对），保证重复导入幂等。
     */
    /** Sprouts 导入的汇总：新增 / 重复跳过 / 认不出的账户名（会落到默认账户）。 */
    data class SproutsSummary(
        val added: Int,
        val dup: Int,
        val unmapped: List<String>,
        val discountsApplied: Int = 0,
        val discountsUnmatched: Int = 0,
        val refundsApplied: Int = 0,
        val refundsUnmatched: Int = 0,
        val transfersApplied: Int = 0,
        val transfersUnmatched: Int = 0
    )

    fun importRows(
        rows: List<Record>,
        discounts: List<SproutsCsv.Discount> = emptyList(),
        refunds: List<SproutsCsv.Refund> = emptyList(),
        transfers: List<SproutsCsv.TransferRow> = emptyList()
    ): SproutsSummary {
        val existing = HashMap<String, Int>()
        for (r in live()) {
            val k = keyOf(r)
            existing[k] = (existing[k] ?: 0) + 1
        }
        val seen = HashMap<String, Int>()
        val acc = accountMap()
        val base = baseCurrency
        val byLegacy = acc.values.filter { it.legacyKey != null }.associateBy { it.legacyKey!! }
        val cash = acc.values.firstOrNull { it.name == "现金" && it.leaf }
            ?: acc.values.firstOrNull { it.type == AccType.ASSET && it.leaf }
            ?: return SproutsSummary(0, rows.size, emptyList())

        var added = 0
        var dup = 0
        var appliedDiscounts = 0
        var unmatchedDiscounts = 0
        val unmapped = LinkedHashSet<String>()
        // 折扣行要挂到同一天、同一商户的那笔支出上，先记下插入结果
        val touched = HashMap<String, Long>()
        // 商户为空时按日期兜底（Sprouts 的折扣行经常不带商户，只按「日期+商户」永远配不上）
        val touchedByDate = HashMap<String, Long>()
        for (r in rows) {
            val k = keyOf(r)
            val idx = seen[k] ?: 0
            seen[k] = idx + 1
            if (idx < (existing[k] ?: 0)) {
                dup++
                continue
            }
            val cat = byLegacy[r.category] ?: byLegacy[if (r.income) "other_in" else "other"] ?: continue
            // 外币行：read() 已按行汇率把 amount 折成本位币，原币金额与汇率快照单独带过来，
            // 这里直接生成外币分录（否则第三方文件里的 $10 会被记成 ¥10）。
            val fx = r.currency.isNotBlank() &&
                !r.currency.equals(base, ignoreCase = true) && r.rateMicro > 0L
            val minor = Math.round(r.amount * 100.0)
            val origMinor = Math.round(r.origAmount * 100.0)
            if ((if (fx) origMinor else minor) <= 0L) continue
            // 账户：按 Sprouts 的 Account 列映射到本库账户；认不出来就落到默认账户并记下来
            val bookName = Vouchers.mapSproutsAccount(r.account)
            // 外币行新建的账户直接带上行币种（原来会建出“CNY 账户装 USD 分录”）
            val payAcc = bookName?.let { ensureAssetAccount(it, if (fx) r.currency else null) }
            if (bookName != null && payAcc == null) unmapped.add(r.account.trim())
            if (bookName == null && r.account.isNotBlank()) unmapped.add(r.account.trim())
            val payId = payAcc?.id ?: cash.id
            val payType = db.account(payId)?.ledgerType ?: AccType.ASSET
            // 商户 / 项目：按名字找，没有就建一个；空名字不建
            val mName = r.merchant.trim()
            val merchantId = if (mName.isEmpty()) null else merchantByName(mName)
            val pName = r.project.trim()
            val projectId = if (pName.isEmpty()) null else projectByName(pName)
            val e = when {
                fx && r.income -> Ledger.incomeFx(
                    r.date, origMinor, r.currency, r.rateMicro, cat.id, payId, r.note, projectId, merchantId,
                    payType
                )
                fx -> Ledger.expenseFx(
                    r.date, origMinor, r.currency, r.rateMicro, cat.id, payId, r.note, projectId, merchantId,
                    payType
                )
                r.income -> Ledger.income(
                    r.date, minor, cat.id, payId, r.note, projectId, merchantId, payType
                )
                else -> Ledger.expense(
                    r.date, minor, cat.id, payId, r.note, projectId, merchantId, payType
                )
            }
            val entryId = db.insertEntry(
                e.copy(updatedAt = System.currentTimeMillis(), timeMin = r.time, baseCurrency = base)
            )
            if (entryId > 0L && !r.income) {
                touched["${r.date}|${mName}"] = entryId
                touchedByDate[r.date] = entryId
            }
            // 标签：拆开、找/建，挂到凭证上
            val names = Vouchers.splitTags(r.tags)
            if (entryId > 0 && names.isNotEmpty()) {
                val ids = names.mapNotNull { tagOf(it)?.id }
                if (ids.isNotEmpty()) setEntryTags(entryId, ids)
            }
            added++
        }
        // 转账：Payment account → Account receivable。两侧都要能映射到本库账户、且不是同一个账户，
        // 否则无法构成一笔平衡的转账，只计数不瞎猜。
        var appliedTransfers = 0
        var unmatchedTransfers = 0
        for (tr in transfers) {
            val fromName = Vouchers.mapSproutsAccount(tr.from)
            val toName = Vouchers.mapSproutsAccount(tr.to)
            // 外币转账：行金额是**转出账户**的原币。先判币种，新建的转出账户要带上它
            val isFxTransfer = tr.currency.isNotBlank() &&
                !tr.currency.equals(base, ignoreCase = true) && tr.rateMicro > 0L
            val fromAcc = fromName?.let { ensureAssetAccount(it, if (isFxTransfer) tr.currency else null) }
                ?: if (tr.from.isBlank()) cash else null
            val toAcc = toName?.let { ensureAssetAccount(it) }
            // 两侧映射到同一个账户（如 ICBC 与 CCB 都落到「银行卡」）时，
            // 在本库模型里它只是同一账户内部划转，净额不变，因此跳过并计数。
            if (fromAcc == null || toAcc == null || fromAcc.id == toAcc.id) {
                unmatchedTransfers++
                if (fromName == null && tr.from.isNotBlank()) unmapped.add(tr.from.trim())
                if (toName == null && tr.to.isNotBlank()) unmapped.add(tr.to.trim())
                continue
            }
            // 外币转账：走 transferFx 让转入侧按汇率折成本位币
            val e = if (isFxTransfer) {
                Ledger.transferFx(tr.date, tr.amountMinor, tr.currency, tr.rateMicro, fromAcc, toAcc, tr.note.trim())
            } else {
                Ledger.transfer(tr.date, tr.amountMinor, fromAcc, toAcc, tr.note.trim())
            }
            val id = db.insertEntry(e.copy(updatedAt = System.currentTimeMillis(), baseCurrency = base))
            if (id > 0L) appliedTransfers++ else unmatchedTransfers++
        }
        // 退款：Sprouts 用「正数 Expense」表示退款，这里对接成本库的内置退款凭证。
        // 匹配规则见 Ledger.matchRefunds：同商户、金额不超原支出、日期不晚于退款、原支出只用一次。
        var appliedRefunds = 0
        var unmatchedRefunds = 0
        if (refunds.isNotEmpty()) {
            val accAll = accountMap()
            val merchantNames = merchants().associate { it.id to it.name }
            val dims = dimNames()
            val candidates = ArrayList<RefundCandidate>()
            val byId = HashMap<Long, Entry>()
            for (e in visibleEntries()) {
                if (e.refundOf != null || e.feeOf != null) continue
                val leg = e.postings.firstOrNull { accAll[it.accountId]?.isExpenseSide == true } ?: continue
                if (leg.amountMinor <= 0L) continue
                byId[e.id] = e
                candidates.add(
                    RefundCandidate(
                        id = e.id,
                        date = e.date,
                        merchantId = e.postings.firstOrNull { it.merchantId != null }?.merchantId,
                        amountMinor = leg.amountMinor
                    )
                )
            }
            val requests = refunds.map { r ->
                val m = r.merchant.trim()
                RefundRequest(
                    amountMinor = r.amountMinor,
                    date = r.date,
                    merchantId = if (m.isEmpty()) null else merchantByName(m)
                )
            }
            val pairs = matchRefunds(requests, candidates)
            val matchedIndex = pairs.map { it.first }.toSet()
            for ((idx, cand) in pairs) {
                val original = byId[cand.id] ?: continue
                val r = refunds[idx]
                val id = addRefund(
                    original = original,
                    amountMinor = r.amountMinor,
                    income = false,
                    date = r.date,
                    note = r.note.trim()
                )
                if (id > 0L) appliedRefunds++ else unmatchedRefunds++
            }
            unmatchedRefunds += refunds.size - matchedIndex.size
            // 只用于避免 IDE 未使用告警（merchantNames 供调试时对照）
            if (merchantNames.isEmpty() && appliedRefunds < 0) unmatchedRefunds = 0
        }
        // 折扣：只写 discount_minor，不动分录（与 App 内折扣口径一致）
        for (d in discounts) {
            val merchant = d.merchant.trim()
            // 商户为空时退回「当天那笔支出」，否则这类折扣永远挂不上
            val id = touched["${d.date}|$merchant"]
                ?: if (merchant.isEmpty()) touchedByDate[d.date] else null
            if (id == null) {
                unmatchedDiscounts++
                continue
            }
            val cur = db.entry(id) ?: continue
            db.updateEntry(cur.copy(discountMinor = cur.discountMinor + d.amountMinor))
            appliedDiscounts++
        }
        return SproutsSummary(
            added, dup, unmapped.toList(),
            appliedDiscounts, unmatchedDiscounts,
            appliedRefunds, unmatchedRefunds,
            appliedTransfers, unmatchedTransfers
        )
    }

    /**
     * 按名字找某类型的叶子账户，没有就建一个（父节点挂在同类型的组下）。
     * 导入银行卡、以及「往来」里建借入款/借出款都走这里。
     *
     * [currencyIso]：只在**新建**账户时生效——老格式导入的外币行，新建的账户直接记成该币种
     * （以前会建出“CNY 账户装 USD 分录”）。已有的同名账户不动：它可能已经在用别的币种。
     */
    fun ensureAccount(name: String, type: AccType, currencyIso: String? = null): Account? {
        val n = name.trim()
        if (n.isEmpty()) return null
        accounts().firstOrNull { it.leaf && !it.archived && it.name == n && it.type == type }
            ?.let { return it }
        val parent = accounts().firstOrNull { it.isGroup && it.type == type }?.id
        val id = db.insertAccount(n, type, parent)
        if (id <= 0L) return null
        val channel = when {
            type != AccType.ASSET -> ""
            n == "现金" -> ""
            n == "微信" -> Ledger.CH_WECHAT
            n == "支付宝" -> Ledger.CH_ALIPAY
            else -> Ledger.CH_BANK
        }
        if (channel.isNotEmpty()) db.setChannel(id, channel)
        val iso = currencyIso?.trim()?.uppercase(Locale.ROOT)
            ?.takeIf { it.isNotEmpty() && it != baseCurrency && Currencies.ALL.any { c -> c.iso == it } }
        if (iso != null) setAccountCurrency(id, iso)
        return accounts().firstOrNull { it.id == id }
    }

    /**
     * 按名字找资产账户，没有就建一个（导入银行卡时用：ICBC / CCB / 各币种 Visa 各一张卡）。
     * 渠道按名字推断，保证提现手续费判定（微信/支付宝 → 银行卡 0.1%）仍然成立。
     */
    fun ensureAssetAccount(name: String, currencyIso: String? = null): Account? =
        ensureAccount(name, AccType.ASSET, currencyIso)

    /** 商户名 → id：已有就用，没有就建（导入时用，避免同一家店重复建）。 */
    /** 项目名 → id：已有就用，没有就建。 */
    private fun projectByName(name: String): Long {
        projects().firstOrNull { it.name == name }?.let { return it.id }
        return db.insertProject(name)
    }
    private fun merchantByName(name: String): Long {
        merchants().firstOrNull { it.name == name }?.let { return it.id }
        return db.insertMerchant(name)
    }
    /**
     * 去重键：日期 + 收/支 + 金额 + 分类 + 备注。
     *
     * 备注为空时退回商户名 —— 旧版本会把商户名塞进备注，用同一个键才能让「修好之后再导入
     * 同一个文件」仍算重复，而不是凭空多出一批记录。
     */
    private fun keyOf(r: Record): String =
        "${r.date}|${r.income}|${"%.2f".format(Locale.US, r.amount)}|${r.category}|${r.note.ifEmpty { r.merchant }}"

    // ---------------------------------------------------------------- 凭证 CSV

    /** 显示名 → 候选账户：原始名与翻译名都进索引，导回时两种写法都认；同名不同类也能区分。 */
    private fun voucherIndex(): Map<String, List<Account>> =
        Vouchers.accountIndex(accounts()) { a -> accountLabel(a) }

    /**
     * 文件里没带时刻（老导出写死 `00:00`，回读成空串）时沿用库里已有的 `time_min`。
     * 不这样的话，「导出 → 再导入」一次就把 Sprouts 导入时记下的分钟抹掉了。
     */
    private fun keepTime(e: Entry, cur: Entry?): Entry {
        if (cur == null) return e
        return e.copy(
            timeMin = if (e.timeMin.isNotEmpty() || cur.timeMin.isEmpty()) e.timeMin else cur.timeMin,
            // CSV 不携带 Not in budget；重导自己导出的文件时保留本地已有属性，不能被默认 false 抹掉。
            notInBudget = cur.notInBudget
        )
    }

    /** 按凭证导出：两腿 1 行、多腿 N−1 行，转账/期初各 1 行；带项目/商户/标签。 */
    fun exportVouchers(): List<VoucherRow> {
        val acc = accountMap()
        val projects = projects().associate { it.id to it.name }
        val merchants = merchants().associate { it.id to it.name }
        // 带上本位币：外币腿才会把「原币金额 + 币种 + 汇率」一起写进文件
        return Ledger.visible(entries()).flatMap { e ->
            Vouchers.rowsOf(
                e, acc, { a -> accountLabel(a) }, projects, merchants, tagNamesOf(e.id),
                base = baseCurrency
            )
        }
    }

    /**
     * 按 Entry ID 合并导入：已存在的凭证整条替换（重复导入幂等），否则新增。
     * 返回（新增, 更新）。
     */
    /**
     * 导入预览：只算不写。返回 (新增, 更新, 无变化, 无法解析)。
     *
     * 与 [importVouchers] 用同一套解析（Vouchers.entryOf），所以预览数字就是导入结果；
     * 内容完全一致的不算「更新」，避免把重复导入报成改动。
     */
    fun previewVouchers(rows: List<VoucherRow>): ImportPlan {
        val index = voucherIndex()
        val acc = accountMap()
        val projectIds = projects().associate { it.name to it.id }
        val merchantIds = merchants().associate { it.name to it.id }
        val existing = entries().associateBy { it.id }
        var added = 0
        var updated = 0
        var same = 0
        var invalid = 0
        for (group in Vouchers.groupByEntry(rows)) {
            val e = Vouchers.entryOf(group, index, projectIds, merchantIds, baseCurrency)
            if (e == null || Ledger.validate(e, acc) != null) {
                invalid++
                continue
            }
            val cur = existing[e.id]
            when {
                cur == null -> added++
                Ledger.differs(cur, keepTime(e, cur)) -> updated++
                else -> same++
            }
        }
        return ImportPlan(added, updated, same, invalid)
    }

    data class ImportPlan(val added: Int, val updated: Int, val same: Int, val invalid: Int)
    fun importVouchers(rows: List<VoucherRow>): Pair<Int, Int> {
        val index = voucherIndex()
        val acc = accountMap()
        val projectIds = projects().associate { it.name to it.id }
        val merchantIds = merchants().associate { it.name to it.id }
        val existing = entries().associateBy { it.id }
        var added = 0
        var updated = 0
        val now = System.currentTimeMillis()
        for (group in Vouchers.groupByEntry(rows)) {
            // rates：文件本位币与当前本位币不同时，Base amount 要折过来
            val e = Vouchers.entryOf(group, index, projectIds, merchantIds, baseCurrency, db.rates()) ?: continue
            if (Ledger.validate(e, acc) != null) continue
            val cur = existing[e.id]
            if (cur != null) {
                db.updateEntry(keepTime(e, cur).copy(updatedAt = now))
                updated++
            } else {
                db.insertEntry(e.copy(updatedAt = now))
                added++
            }
            // 标签按名字找/建；CSV 里没有标签的凭证保持原样（不清空）
            val names = group.flatMap { it.tags }.distinct()
            if (names.isNotEmpty()) {
                setEntryTags(e.id, names.mapNotNull { tagOf(it)?.id })
            }
        }
        return added to updated
    }
}
