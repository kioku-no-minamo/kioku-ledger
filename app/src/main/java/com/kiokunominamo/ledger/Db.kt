package com.kiokunominamo.ledger

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.concurrent.atomic.AtomicInteger

/** 本地主键：毫秒时间戳 + 三位序号，跨设备碰撞概率极低，且天然递增。 */
object Ids {
    private val seq = AtomicInteger(0)
    fun next(): Long = System.currentTimeMillis() * 1000L + (seq.getAndIncrement() % 1000)
}

/**
 * SQLite 存储：`accounts` 一张表五类（科目与账户共用），`entries` 凭证头，
 * `postings` 分录行（一行一账户）。聚合查询交给 SQL，业务规则在 [Ledger]。
 */
/** 一本账一个库文件：文件名由 [Books] 决定，默认是历史上的 `kioku-ledger.db`。 */
class Db(ctx: Context, fileName: String = NAME) : SQLiteOpenHelper(ctx, fileName, null, Ledger.SCHEMA) {

    companion object {
        const val NAME = "kioku-ledger.db"

        // 旧分类键 → 名称/图标/配色沿用，迁移时按这些 key 建默认科目
        val DEFAULT_CATEGORIES = listOf(
            "food" to "餐饮", "transport" to "交通", "shopping" to "购物",
            "fun" to "休闲", "home" to "居住", "health" to "医疗",
            "edu" to "教育", "other" to "其他",
            "salary" to "工资", "bonus" to "奖金", "invest" to "理财",
            "other_in" to "其他"
        )
        val DEFAULT_ACCOUNTS = listOf("现金", "微信", "支付宝", "银行卡")
        val DEFAULT_LIABILITIES = listOf("信用卡", "借入款")

        /** v17：带稳定 `uid` 的表（导出 / 合并 / 重复导入幂等）。 */
        val UID_TABLES = setOf(
            "accounts", "entries", "postings", "projects", "merchants", "tags",
            "budgets", "recurring_rules", "rate_history"
        )
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT)"""
        )
        db.execSQL(
            """CREATE TABLE accounts(
                 id INTEGER PRIMARY KEY, name TEXT NOT NULL, type TEXT NOT NULL,
                 parent_id INTEGER, is_group INTEGER NOT NULL DEFAULT 0,
                 archived INTEGER NOT NULL DEFAULT 0, deleted INTEGER NOT NULL DEFAULT 0,
                 sort_order INTEGER NOT NULL DEFAULT 0, legacy_key TEXT, channel TEXT,
                 currency TEXT NOT NULL DEFAULT 'CNY', group_key TEXT NOT NULL DEFAULT '',
                 updated_at INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE entries(
                 id INTEGER PRIMARY KEY, date TEXT NOT NULL, memo TEXT NOT NULL DEFAULT '',
                 reversal_of INTEGER, discount_minor INTEGER NOT NULL DEFAULT 0, discount_note TEXT,
                 refund_of INTEGER, fee_of INTEGER, time_min TEXT,
                 not_in_budget INTEGER NOT NULL DEFAULT 0,
                 base_currency TEXT NOT NULL DEFAULT 'CNY',
                 updated_at INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE postings(
                 id INTEGER PRIMARY KEY AUTOINCREMENT, entry_id INTEGER NOT NULL,
                 account_id INTEGER NOT NULL, amount_minor INTEGER NOT NULL,
                 project_id INTEGER, merchant_id INTEGER,
                 orig_minor INTEGER NOT NULL DEFAULT 0,
                 orig_currency TEXT NOT NULL DEFAULT '',
                 rate_micro INTEGER NOT NULL DEFAULT 1000000)"""
        )
        db.execSQL("CREATE INDEX idx_postings_entry ON postings(entry_id)")
        db.execSQL("CREATE INDEX idx_postings_acct ON postings(account_id)")
        db.execSQL("CREATE INDEX idx_entries_date ON entries(date)")
        createDimensionTables(db)
        createBudgetTable(db)
        createRecurringTable(db)
        createEntryTagTable(db)
        createRateTable(db)
        createRateHistoryTable(db)
        seed(db)
        db.insert("meta", null, ContentValues().apply { put("key", "schema"); put("value", Ledger.SCHEMA.toString()) })
        // 本位币：切它属于后续版本的事，但 v13 起就有这一行，报表按它折算
        db.insert("meta", null, ContentValues().apply { put("key", "base_currency"); put("value", BASE_DEFAULT) })
        db.insert("rates", null, ContentValues().apply {
            put("currency", BASE_DEFAULT)
            put("rate_micro", MICRO)
            put("updated_at", System.currentTimeMillis())
        })
        // v17：稳定 UID + 导入幂等（新库也统一走同一套 helper，DDL 与老库升级保持一致）
        addUidSupport(db)
    }

    /**
     * v3 的维度表。`onCreate` 与 `onUpgrade(2→3)` 共用同一份 DDL，
     * 都用 `IF NOT EXISTS`，所以老库升级、新库直建都只建一次。
     */
    private fun createDimensionTables(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS projects(
                 id INTEGER PRIMARY KEY, name TEXT NOT NULL,
                 archived INTEGER NOT NULL DEFAULT 0, sort_order INTEGER NOT NULL DEFAULT 0,
                 updated_at INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS merchants(
                 id INTEGER PRIMARY KEY, name TEXT NOT NULL,
                 archived INTEGER NOT NULL DEFAULT 0, updated_at INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS tags(
                 id INTEGER PRIMARY KEY, name TEXT NOT NULL, updated_at INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS posting_tags(
                 posting_id INTEGER NOT NULL, tag_id INTEGER NOT NULL,
                 PRIMARY KEY(posting_id, tag_id))"""
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_posting_tags_tag ON posting_tags(tag_id)")
    }

    /**
     * v7：凭证级标签。`posting_tags` 的键是自增 posting id，跨设备不稳定，
     * 改挂在 (entry_id, tag_id) 上——凭证 id 是全局唯一且跨设备一致的。
     */
    private fun createEntryTagTable(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS entry_tags(
                 entry_id INTEGER NOT NULL, tag_id INTEGER NOT NULL,
                 PRIMARY KEY(entry_id, tag_id))"""
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_entry_tags_tag ON entry_tags(tag_id)")
    }

    /**
     * v13：汇率表。一行一个币种：1 单位该币 = `rate_micro/1e6` 单位**当前本位币**。
     * 当前本位币自己恒为 [MICRO]；切换本位币后其余各行需要重填（切的时候会提示）。
     */
    private fun createRateTable(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS rates(
                 currency TEXT PRIMARY KEY, rate_micro INTEGER NOT NULL,
                 updated_at INTEGER NOT NULL)"""
        )
    }

    /**
     * v14：汇率历史。每改一次汇率留一条，可以回头看「三月份我是按几折算的」。
     *
     * 为什么另立一张表：`rates` 只放**当前**值（主键是币种），改一次旧值就没了；
     * 而汇率是「凭证快照的解释依据」——三个月后想核对某笔外币账，得知道自己当时填的是多少。
     */
    private fun createRateHistoryTable(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS rate_history(
                 id INTEGER PRIMARY KEY, currency TEXT NOT NULL,
                 rate_micro INTEGER NOT NULL, updated_at INTEGER NOT NULL,
                 source TEXT NOT NULL DEFAULT 'manual')"""
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_rate_history ON rate_history(currency, updated_at)")
    }

    /** v4：按科目、按月的预算。(account_id, month) 唯一，改预算就是 upsert。 */
    private fun createBudgetTable(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS budgets(
                 id INTEGER PRIMARY KEY, account_id INTEGER NOT NULL,
                 month TEXT NOT NULL, amount_minor INTEGER NOT NULL,
                 updated_at INTEGER NOT NULL, UNIQUE(account_id, month))"""
        )
    }

    /**
     * v5：周期/分期规则。`total_count` = 0 表示永久，> 0 表示分期；
     * `next_date` 是下一次该记的日期，补记时逐次推进。
     */
    private fun createRecurringTable(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS recurring_rules(
                 id INTEGER PRIMARY KEY, name TEXT NOT NULL,
                 category_id INTEGER NOT NULL, account_id INTEGER NOT NULL,
                 amount_minor INTEGER NOT NULL, memo TEXT NOT NULL DEFAULT '',
                 freq TEXT NOT NULL DEFAULT 'monthly',
                 day_of_month INTEGER NOT NULL DEFAULT 1,
                 month_of_year INTEGER NOT NULL DEFAULT 1,
                 weekday INTEGER NOT NULL DEFAULT 1,
                 total_count INTEGER NOT NULL DEFAULT 0, done_count INTEGER NOT NULL DEFAULT 0,
                 next_date TEXT NOT NULL, active INTEGER NOT NULL DEFAULT 1,
                 updated_at INTEGER NOT NULL)"""
        )
    }

    /** v6：周期规则支持每周/每年。老库 ALTER 加列，默认 monthly，等价于原行为。 */
    private fun addRecurringFreqColumns(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE recurring_rules ADD COLUMN freq TEXT NOT NULL DEFAULT 'monthly'")
        db.execSQL("ALTER TABLE recurring_rules ADD COLUMN month_of_year INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE recurring_rules ADD COLUMN weekday INTEGER NOT NULL DEFAULT 1")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldV: Int, newV: Int) {
        // v2 是第一个 SQLite 版本；之后逐级 ALTER，不做破坏性重建。
        if (oldV < 3) {
            createDimensionTables(db)
            db.execSQL("UPDATE meta SET value='3' WHERE key='schema'")
        }
        if (oldV < 4) {
            createBudgetTable(db)
            db.execSQL("UPDATE meta SET value='4' WHERE key='schema'")
        }
        if (oldV < 5) {
            createRecurringTable(db)
            db.execSQL("UPDATE meta SET value='5' WHERE key='schema'")
        }
        if (oldV < 6) {
            addRecurringFreqColumns(db)
            db.execSQL("UPDATE meta SET value='6' WHERE key='schema'")
        }
        if (oldV < 7) {
            createEntryTagTable(db)
            db.execSQL("UPDATE meta SET value='7' WHERE key='schema'")
        }
        if (oldV < 8) {
            // v8：折扣（只记录）与退款关联
            db.execSQL("ALTER TABLE entries ADD COLUMN discount_minor INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE entries ADD COLUMN refund_of INTEGER")
            db.execSQL("UPDATE meta SET value='8' WHERE key='schema'")
        }
        if (oldV < 9) {
            // v9：提现手续费关联
            db.execSQL("ALTER TABLE entries ADD COLUMN fee_of INTEGER")
            db.execSQL("UPDATE meta SET value='9' WHERE key='schema'")
        }
        if (oldV < 10) {
            // v10：账户渠道属性（wechat / alipay / bank），一次性按老名字回填
            db.execSQL("ALTER TABLE accounts ADD COLUMN channel TEXT")
            db.execSQL("UPDATE accounts SET channel='wechat' WHERE name IN ('微信','WeChat')")
            db.execSQL("UPDATE accounts SET channel='alipay' WHERE name IN ('支付宝','Alipay')")
            db.execSQL("UPDATE accounts SET channel='bank' WHERE name IN ('银行卡','Bank card')")
            db.execSQL("UPDATE meta SET value='10' WHERE key='schema'")
        }
        if (oldV < 11) {
            // v11：记录的时刻（HH:mm），导入时保留精确到分钟的时间
            db.execSQL("ALTER TABLE entries ADD COLUMN time_min TEXT")
            db.execSQL("UPDATE meta SET value='11' WHERE key='schema'")
        }
        if (oldV < 12) {
            // v12：折扣备注
            db.execSQL("ALTER TABLE entries ADD COLUMN discount_note TEXT")
            db.execSQL("UPDATE meta SET value='12' WHERE key='schema'")
        }
        if (oldV < 13) {
            // v13：多币种地基（P0）。**老数据一律按本位币处理**：
            // 币种 CNY、汇率 1.0、原币金额 = 本位币金额 → 迁移后所有报表数字一分不差。
            db.execSQL("ALTER TABLE accounts ADD COLUMN currency TEXT NOT NULL DEFAULT 'CNY'")
            db.execSQL("ALTER TABLE entries ADD COLUMN base_currency TEXT NOT NULL DEFAULT 'CNY'")
            db.execSQL("ALTER TABLE postings ADD COLUMN orig_minor INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE postings ADD COLUMN orig_currency TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE postings ADD COLUMN rate_micro INTEGER NOT NULL DEFAULT $MICRO")
            db.execSQL("UPDATE postings SET orig_minor = amount_minor")
            createRateTable(db)
        createRateHistoryTable(db)
            db.execSQL(
                "INSERT OR REPLACE INTO rates(currency, rate_micro, updated_at) " +
                    "VALUES('$BASE_DEFAULT', $MICRO, ${System.currentTimeMillis()})"
            )
            db.execSQL("INSERT OR REPLACE INTO meta(key, value) VALUES('base_currency', '$BASE_DEFAULT')")
            db.execSQL("UPDATE meta SET value='13' WHERE key='schema'")
        }
        if (oldV < 14) {
            // v14：汇率历史。把当前这张表原样抄一份当起点，别让用户看到「一片空白的历史」
            createRateHistoryTable(db)
            db.execSQL(
                "INSERT INTO rate_history(currency, rate_micro, updated_at, source) " +
                    "SELECT currency, rate_micro, updated_at, 'migrated' FROM rates"
            )
            db.execSQL("UPDATE meta SET value='14' WHERE key='schema'")
        }
        if (oldV < 15) {
            // v15：账户分组（只影响记账页账户 chip 的分组展示，不改余额 / 分录 / 报表）。
            // 明确无歧义的种子账户先给默认组；其余保持 Other，由用户在账户菜单里手动选。
            db.execSQL("ALTER TABLE accounts ADD COLUMN group_key TEXT NOT NULL DEFAULT ''")
            val seeds = listOf(
                "现金" to "cash", "Cash" to "cash",
                "微信" to "online", "WeChat" to "online",
                "支付宝" to "online", "Alipay" to "online",
                "银行卡" to "debit", "Bank card" to "debit",
                "信用卡" to "credit", "Credit card" to "credit",
                "Lend" to "receivable", "应收款" to "receivable", "应收" to "receivable",
                "借入款" to "payable", "Borrow" to "payable", "应付款" to "payable"
            )
            for ((name, key) in seeds) {
                db.execSQL(
                    "UPDATE accounts SET group_key=? WHERE is_group=0 AND type IN ('ASSET','LIABILITY') AND name=?",
                    arrayOf(key, name)
                )
            }
            db.execSQL("UPDATE meta SET value='15' WHERE key='schema'")
        }
        if (oldV < 16) {
            // v16：每笔凭证可选属性「Not in budget」；只影响预算进度口径，不改分录 / 报表。
            db.execSQL("ALTER TABLE entries ADD COLUMN not_in_budget INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE meta SET value='16' WHERE key='schema'")
        }
        if (oldV < 17) {
            // v17：稳定 UID（跨设备合并 / 重复导入幂等）与 import_refs / import_batches。
            // 逐表 ALTER，保持旧行原 id；UID 用 randomblob(16) 回填，之后新行由触发器自动补。
            addUidSupport(db)
            db.execSQL("UPDATE meta SET value='17' WHERE key='schema'")
        }
        if (oldV < 18) {
            // v18：Credit card 组固定为信用方向。旧版把 credit 组的部分账户建成了 ASSET，
            // 其分录符号是资产方向；逐账户把历史分录取反，再改为 LIABILITY（信用方向）。
            normalizeCreditCardAccounts(db)
            db.execSQL("UPDATE meta SET value='18' WHERE key='schema'")
        }
    }

    /**
     * v18 的信用卡历史数据规范化。
     *
     * 旧模型让用户用 ASSET 型账户模拟信用卡（消费时直接减资产），或把信用卡建为
     * LIABILITY 型。新模型统一为：Credit card 组的叶子账户按信用方向记账（LIABILITY），
     * 正余额是欠款、负余额是溢缴。迁移只改 Credit card 组的 ASSET 型叶子：
     * 它的所有 posting（本位币与原币金额）取反，账户 type 改为 LIABILITY。
     * 已经处于负债方向的历史数据原样保留，可重复执行。
     */
    private fun normalizeCreditCardAccounts(db: SQLiteDatabase) {
        val now = System.currentTimeMillis()
        val converted = ArrayList<Long>()
        db.rawQuery(
            "SELECT id FROM accounts WHERE is_group=0 AND group_key=? AND type='ASSET'",
            arrayOf(AccountGroups.CREDIT)
        ).use { c ->
            while (c.moveToNext()) converted.add(c.getLong(0))
        }
        for (id in converted) {
            val arg = arrayOf(id.toString())
            db.execSQL(
                "UPDATE postings SET amount_minor=-amount_minor, orig_minor=-orig_minor WHERE account_id=?",
                arg
            )
            db.execSQL(
                "UPDATE accounts SET type='LIABILITY', updated_at=? WHERE id=?",
                arrayOf(now.toString(), id.toString())
            )
            // 分录变了但 postings 没有 updated_at；提升所属凭证的更新时间，同步才不会保留旧版本。
            db.execSQL(
                "UPDATE entries SET updated_at=? WHERE id IN " +
                    "(SELECT entry_id FROM postings WHERE account_id=?)",
                arrayOf(now.toString(), id.toString())
            )
        }
    }

    /**
     * v17 的 UID / 导入幂等支撑：
     * - 给所有可跨设备合并、需要稳定身份的表加 `uid`（32 位 lowercase hex，128-bit）；
     * - 回填旧行的 uid，之后任何插入（旧代码路径）由 AFTER INSERT 触发器自动补；
     * - `import_refs` 保存外部单号 / 旧版指纹 → entry_uid，用来做重复导入幂等；
     * - `import_batches` 保存文件级导入摘要（同文件再次导入时提示）。
     *
     * 纯 SQL，不依赖 Android API；新库 onCreate 与老库 onUpgrade(→17) 共用。
     */
    private fun addUidSupport(db: SQLiteDatabase) {
        val tables = listOf(
            "accounts", "entries", "postings", "projects", "merchants", "tags",
            "budgets", "recurring_rules", "rate_history"
        )
        fun hasCol(table: String, col: String): Boolean =
            db.rawQuery("PRAGMA table_info($table)", null).use { c ->
                var found = false
                while (c.moveToNext()) {
                    if (c.getString(1) == col) {
                        found = true
                        break
                    }
                }
                found
            }
        for (t in tables) {
            if (!hasCol(t, "uid")) {
                db.execSQL("ALTER TABLE $t ADD COLUMN uid TEXT NOT NULL DEFAULT ''")
            }
            db.execSQL("UPDATE $t SET uid = lower(hex(randomblob(16))) WHERE uid IS NULL OR uid = ''")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_${t}_uid ON $t(uid)")
            db.execSQL("DROP TRIGGER IF EXISTS trg_${t}_uid")
            db.execSQL(
                """CREATE TRIGGER trg_${t}_uid AFTER INSERT ON $t
                   WHEN NEW.uid IS NULL OR NEW.uid = ''
                   BEGIN
                     UPDATE $t SET uid = lower(hex(randomblob(16))) WHERE id = NEW.id;
                   END"""
            )
        }
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS import_refs(
                 source TEXT NOT NULL,
                 external_id TEXT NOT NULL,
                 entry_uid TEXT NOT NULL,
                 file_hash TEXT NOT NULL DEFAULT '',
                 imported_at INTEGER NOT NULL,
                 PRIMARY KEY(source, external_id))"""
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_import_refs_entry ON import_refs(entry_uid)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS import_batches(
                 id INTEGER PRIMARY KEY AUTOINCREMENT,
                 source TEXT NOT NULL,
                 file_name TEXT NOT NULL DEFAULT '',
                 file_hash TEXT NOT NULL DEFAULT '',
                 imported_at INTEGER NOT NULL,
                 total_rows INTEGER NOT NULL DEFAULT 0,
                 added INTEGER NOT NULL DEFAULT 0,
                 updated INTEGER NOT NULL DEFAULT 0,
                 skipped INTEGER NOT NULL DEFAULT 0,
                 note TEXT NOT NULL DEFAULT '')"""
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_import_batches_hash ON import_batches(file_hash)")
    }

    /** 表的 id→uid 映射（导出 / 合并用）。表名只来自内部常量，不接受外部输入。 */
    fun uidMap(table: String): Map<Long, String> {
        val t = table.takeIf { it in UID_TABLES } ?: return emptyMap()
        return readableDatabase.rawQuery("SELECT id, uid FROM $t", null).use { c ->
            val out = HashMap<Long, String>(c.count)
            while (c.moveToNext()) out[c.getLong(0)] = c.getString(1)
            out
        }
    }

    fun uidOf(table: String, id: Long): String? {
        val t = table.takeIf { it in UID_TABLES } ?: return null
        return readableDatabase.rawQuery("SELECT uid FROM $t WHERE id=?", arrayOf(id.toString())).use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }

    fun setUid(table: String, id: Long, uid: String) {
        val t = table.takeIf { it in UID_TABLES } ?: return
        if (uid.isEmpty()) return
        writableDatabase.update(t, ContentValues().apply { put("uid", uid) }, "id=?", arrayOf(id.toString()))
    }

    /** 补齐任何历史空 uid（正常由迁移回填 / 触发器生成；导出 / 合并前再兜底一次）。 */
    fun ensureUids() {
        val w = writableDatabase
        for (t in UID_TABLES) {
            w.execSQL("UPDATE $t SET uid = lower(hex(randomblob(16))) WHERE uid IS NULL OR uid = ''")
        }
    }

    // ---------------------------------------------------------------- 币种

    /** 当前本位币（ISO）。老库没有这一行时按 CNY。 */
    fun baseCurrency(): String = meta("base_currency") ?: BASE_DEFAULT

    /** 汇率表：1 单位某币 = rate/1e6 单位当前本位币。本位币自己一定是 [MICRO]。 */
    fun rates(): Map<String, Long> {
        val out = HashMap<String, Long>()
        readableDatabase.rawQuery("SELECT currency, rate_micro FROM rates", null).use { c ->
            while (c.moveToNext()) out[c.getString(0)] = c.getLong(1)
        }
        // 本位币自己缺失时补上：没有它，任何折算都会失败
        out.putIfAbsent(baseCurrency(), MICRO)
        return out
    }

    /** 某个账户挂了多少条分录（改币种前要确认它是不是空的）。 */
    fun postingCount(accountId: Long): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM postings WHERE account_id=?", arrayOf(accountId.toString())
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    /**
     * 汇率 + 它是什么时候填的（毫秒）。汇率页要显示「更新于 …」，
     * 只有一眼能看出这条汇率多老，才敢信它。
     */
    fun rateRows(): Map<String, Pair<Long, Long>> {
        val out = HashMap<String, Pair<Long, Long>>()
        readableDatabase.rawQuery(
            "SELECT currency, rate_micro, updated_at FROM rates", null
        ).use { c ->
            while (c.moveToNext()) out[c.getString(0)] = c.getLong(1) to c.getLong(2)
        }
        return out
    }

    /**
     * 删掉某币种的汇率。删完 [rates] 里就没有它了，[Ledger.convert] 会返回 null，
     * 报表据此报「缺汇率」而不是悄悄按 1.0 折算。
     */
    fun clearRate(currency: String) {
        writableDatabase.delete("rates", "currency=?", arrayOf(currency))
    }

    /**
     * 记住一条汇率，**同时在历史表里留一笔**。
     *
     * 值没变就不写历史（避免每次打开页面 Save 都刷一条）；[source] 只用于展示
     * （manual / base / relabel / fetch），不参与任何计算。
     */
    fun setRate(currency: String, rateMicro: Long, source: String = "manual") {
        if (currency.isEmpty() || rateMicro <= 0L) return
        val db = writableDatabase
        val now = System.currentTimeMillis()
        val before = db.rawQuery(
            "SELECT rate_micro FROM rates WHERE currency=?", arrayOf(currency)
        ).use { if (it.moveToFirst()) it.getLong(0) else -1L }
        db.beginTransaction()
        try {
            db.insertWithOnConflict(
                "rates", null,
                ContentValues().apply {
                    put("currency", currency)
                    put("rate_micro", rateMicro)
                    put("updated_at", now)
                },
                SQLiteDatabase.CONFLICT_REPLACE
            )
            if (before != rateMicro) {
                db.insert(
                    "rate_history", null,
                    ContentValues().apply {
                        put("currency", currency)
                        put("rate_micro", rateMicro)
                        put("updated_at", now)
                        put("source", source)
                    }
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** 一条汇率历史：值 + 时间 + 来源。 */
    data class RatePoint(val rateMicro: Long, val at: Long, val source: String)

    /** 某币种的汇率历史，新的在前（最多 [limit] 条）。 */
    fun rateHistory(currency: String, limit: Int = 50): List<RatePoint> =
        readableDatabase.rawQuery(
            "SELECT rate_micro, updated_at, source FROM rate_history " +
                "WHERE currency=? ORDER BY updated_at DESC, id DESC LIMIT ?",
            arrayOf(currency, limit.toString())
        ).use { c ->
            val out = ArrayList<RatePoint>()
            while (c.moveToNext()) out.add(RatePoint(c.getLong(0), c.getLong(1), c.getString(2)))
            out
        }

    /** 建默认树：权益>期初余额、资产组、负债组、支出科目组、收入科目组。 */
    private fun seed(db: SQLiteDatabase) {
        val now = System.currentTimeMillis()

        // 只能用手上的 db 句柄，不能调 setChannel() 这类走 writableDatabase 的成员函数：
        // 那时 onCreate 还没返回，再次 getDatabase 会抛 "getDatabase called recursively"。
        fun ins(
            name: String,
            type: AccType,
            parent: Long?,
            group: Boolean,
            order: Int,
            legacy: String? = null,
            channel: String? = null,
            groupKey: String = ""
        ): Long {
            val cv = ContentValues().apply {
                put("name", name)
                put("type", type.name)
                if (parent != null) put("parent_id", parent)
                put("is_group", if (group) 1 else 0)
                put("sort_order", order)
                if (legacy != null) put("legacy_key", legacy)
                if (channel != null) put("channel", channel)
                put("group_key", groupKey)
                put("updated_at", now)
            }
            return db.insert("accounts", null, cv)
        }

        ins("期初余额", AccType.EQUITY, null, false, 0)

        val assetGroup = ins("资产", AccType.ASSET, null, true, 1)
        DEFAULT_ACCOUNTS.forEachIndexed { i, n ->
            val ch = when (i) { 1 -> Ledger.CH_WECHAT; 2 -> Ledger.CH_ALIPAY; 3 -> Ledger.CH_BANK; else -> null }
            val g = when (n) {
                "现金" -> AccountGroups.CASH
                "微信", "支付宝" -> AccountGroups.ONLINE
                "银行卡" -> AccountGroups.DEBIT
                else -> ""
            }
            ins(n, AccType.ASSET, assetGroup, false, i, channel = ch, groupKey = g)
        }

        val liabGroup = ins("负债", AccType.LIABILITY, null, true, 2)
        DEFAULT_LIABILITIES.forEachIndexed { i, n ->
            val g = if (n == "信用卡") AccountGroups.CREDIT else AccountGroups.PAYABLE
            ins(n, AccType.LIABILITY, liabGroup, false, i, groupKey = g)
        }

        val expenseGroup = ins("支出", AccType.EXPENSE, null, true, 3)
        DEFAULT_CATEGORIES.take(8).forEachIndexed { i, (key, name) ->
            ins(name, AccType.EXPENSE, expenseGroup, false, i, key)
        }

        val incomeGroup = ins("收入", AccType.INCOME, null, true, 4)
        DEFAULT_CATEGORIES.drop(8).forEachIndexed { i, (key, name) ->
            ins(name, AccType.INCOME, incomeGroup, false, i, key)
        }
    }

    // ---------------------------------------------------------------- accounts

    fun accounts(): List<Account> = readableDatabase.rawQuery(
        "SELECT id,name,type,parent_id,is_group,archived,sort_order,legacy_key,channel,currency,group_key FROM accounts " +
            "WHERE deleted=0 ORDER BY type, sort_order, id", null
    ).use { c ->
        val out = ArrayList<Account>(c.count)
        while (c.moveToNext()) {
            out.add(
                Account(
                    id = c.getLong(0),
                    name = c.getString(1),
                    type = AccType.of(c.getString(2)),
                    parentId = if (c.isNull(3)) null else c.getLong(3),
                    isGroup = c.getInt(4) == 1,
                    archived = c.getInt(5) == 1,
                    sortOrder = c.getInt(6),
                    legacyKey = if (c.isNull(7)) null else c.getString(7),
                    channel = if (c.isNull(8)) "" else c.getString(8),
                    currency = if (c.isNull(9)) BASE_DEFAULT else c.getString(9),
                    groupKey = if (c.isNull(10)) "" else c.getString(10)
                )
            )
        }
        out
    }

    fun account(id: Long): Account? = accounts().firstOrNull { it.id == id }

    fun insertAccount(
        name: String,
        type: AccType,
        parentId: Long?,
        groupKey: String = "",
        legacyKey: String? = null
    ): Long {
        val normalizedGroup = AccountGroups.normalize(groupKey).takeIf { it != AccountGroups.OTHER } ?: ""
        val actualType = AccountGroups.canonicalType(type, groupKey)
        val cv = ContentValues().apply {
            put("name", name)
            put("type", actualType.name)
            if (parentId != null) put("parent_id", parentId)
            if (legacyKey != null) put("legacy_key", legacyKey)
            put("is_group", 0)
            put("sort_order", 99)
            put("group_key", normalizedGroup)
            put("updated_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("accounts", null, cv)
    }

    fun renameAccount(id: Long, name: String) {
        writableDatabase.update(
            "accounts",
            ContentValues().apply {
                put("name", name)
                put("updated_at", System.currentTimeMillis())
            }, "id=?", arrayOf(id.toString())
        )
    }

    fun setArchived(id: Long, archived: Boolean) {
        writableDatabase.update(
            "accounts",
            ContentValues().apply {
                put("archived", if (archived) 1 else 0)
                put("updated_at", System.currentTimeMillis())
            }, "id=?", arrayOf(id.toString())
        )
    }

    /**
     * 一次事务写回某个 type 的科目顺序与隐藏位：可见科目排在前（0..n-1），
     * 隐藏科目接在后面。只动叶子科目；分组行 / 账户行不传进来。
     */
    fun setCategoryLayout(activeIds: List<Long>, hiddenIds: List<Long>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val now = System.currentTimeMillis()
            var rank = 0
            for (id in activeIds) {
                db.update(
                    "accounts",
                    ContentValues().apply {
                        put("sort_order", rank++)
                        put("archived", 0)
                        put("updated_at", now)
                    }, "id=? AND deleted=0", arrayOf(id.toString())
                )
            }
            for (id in hiddenIds) {
                db.update(
                    "accounts",
                    ContentValues().apply {
                        put("sort_order", rank++)
                        put("archived", 1)
                        put("updated_at", now)
                    }, "id=? AND deleted=0", arrayOf(id.toString())
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** 有分录引用时禁止物理删除，只能归档。 */
    fun referenced(id: Long): Boolean = readableDatabase.rawQuery(
        "SELECT 1 FROM postings WHERE account_id=? LIMIT 1", arrayOf(id.toString())
    ).use { it.moveToFirst() }

    // ---------------------------------------------------------------- dimensions

    /** 维度列表。[includeArchived] 只给管理页用，选择器永远只看在用的。 */
    fun projects(includeArchived: Boolean = false): List<Project> = readableDatabase.rawQuery(
        "SELECT id,name,archived,sort_order FROM projects" +
            (if (includeArchived) "" else " WHERE archived=0") + " ORDER BY sort_order, id", null
    ).use { c ->
        val out = ArrayList<Project>(c.count)
        while (c.moveToNext()) {
            out.add(
                Project(
                    id = c.getLong(0),
                    name = c.getString(1),
                    archived = c.getInt(2) == 1,
                    sortOrder = c.getInt(3)
                )
            )
        }
        out
    }

    fun merchants(includeArchived: Boolean = false): List<Merchant> = readableDatabase.rawQuery(
        "SELECT id,name,archived FROM merchants" +
            (if (includeArchived) "" else " WHERE archived=0") + " ORDER BY name, id", null
    ).use { c ->
        val out = ArrayList<Merchant>(c.count)
        while (c.moveToNext()) {
            out.add(Merchant(id = c.getLong(0), name = c.getString(1), archived = c.getInt(2) == 1))
        }
        out
    }

    /** 账户的渠道属性（wechat / alipay / bank），决定提现手续费怎么判。 */
    fun setChannel(id: Long, channel: String) {
        writableDatabase.update(
            "accounts",
            ContentValues().apply { put("channel", channel) },
            "id=?", arrayOf(id.toString())
        )
    }

    /**
     * 账户分组。Credit card 组带固定信用方向的语义：
     * 把资产型账户移入 Credit card 时，将历史分录方向取反并改为 LIABILITY；
     * 移出 Credit card 时保留现有方向（已成为普通负债账户，不再按余额自动重分类）。
     */
    fun setAccountGroup(id: Long, key: String) {
        val k = AccountGroups.normalize(key)
        val stored = if (k == AccountGroups.OTHER) "" else k
        val db = writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            val a = account(id)
            val convertToCredit = a != null && !a.isGroup && k == AccountGroups.CREDIT &&
                a.type == AccType.ASSET
            if (convertToCredit) {
                val arg = arrayOf(id.toString())
                db.execSQL(
                    "UPDATE postings SET amount_minor=-amount_minor, orig_minor=-orig_minor WHERE account_id=?",
                    arg
                )
                db.execSQL(
                    "UPDATE entries SET updated_at=? WHERE id IN " +
                        "(SELECT entry_id FROM postings WHERE account_id=?)",
                    arrayOf(now.toString(), id.toString())
                )
                db.execSQL(
                    "UPDATE accounts SET group_key=?, type='LIABILITY', updated_at=? WHERE id=?",
                    arrayOf(stored, now.toString(), id.toString())
                )
            } else {
                db.update(
                    "accounts",
                    ContentValues().apply {
                        put("group_key", stored)
                        put("updated_at", now)
                    },
                    "id=?", arrayOf(id.toString())
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** 建一个支出科目（叶子），父节点是支出组；已存在同名就不重复建。 */
    fun insertExpenseSubject(name: String): Long {
        val db = writableDatabase
        val parent = db.rawQuery(
            "SELECT id FROM accounts WHERE type='EXPENSE' AND parent_id IS NULL AND is_group=1 LIMIT 1",
            null
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }
        db.rawQuery("SELECT id FROM accounts WHERE lower(name)=lower(?) AND type='EXPENSE' LIMIT 1", arrayOf(name))
            .use { c -> if (c.moveToFirst()) return c.getLong(0) }
        return db.insert("accounts", null, ContentValues().apply {
            put("name", name)
            put("type", "EXPENSE")
            put("parent_id", if (parent != 0L) parent else null)
            put("is_group", 0)
            put("archived", 0)
            put("sort_order", 99)
            put("updated_at", System.currentTimeMillis())
        })
    }

    fun insertProject(name: String, sortOrder: Int = 99): Long {
        val cv = ContentValues().apply {
            put("name", name)
            put("sort_order", sortOrder)
            put("updated_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("projects", null, cv)
    }

    fun insertMerchant(name: String): Long {
        val cv = ContentValues().apply {
            put("name", name)
            put("updated_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("merchants", null, cv)
    }

    /** 自检用：全部维度 id（含已归档），分录引用必须能在这里找到。 */
    fun allProjectIds(): Set<Long> = readableDatabase.rawQuery("SELECT id FROM projects", null)
        .use { c -> val s = HashSet<Long>(); while (c.moveToNext()) s.add(c.getLong(0)); s }

    fun allMerchantIds(): Set<Long> = readableDatabase.rawQuery("SELECT id FROM merchants", null)
        .use { c -> val s = HashSet<Long>(); while (c.moveToNext()) s.add(c.getLong(0)); s }

    fun renameProject(id: Long, name: String) {
        writableDatabase.update(
            "projects",
            ContentValues().apply { put("name", name); put("updated_at", System.currentTimeMillis()) },
            "id=?", arrayOf(id.toString())
        )
    }

    fun setProjectArchived(id: Long, archived: Boolean) {
        writableDatabase.update(
            "projects",
            ContentValues().apply {
                put("archived", if (archived) 1 else 0)
                put("updated_at", System.currentTimeMillis())
            }, "id=?", arrayOf(id.toString())
        )
    }

    fun renameMerchant(id: Long, name: String) {
        writableDatabase.update(
            "merchants",
            ContentValues().apply { put("name", name); put("updated_at", System.currentTimeMillis()) },
            "id=?", arrayOf(id.toString())
        )
    }

    fun setMerchantArchived(id: Long, archived: Boolean) {
        writableDatabase.update(
            "merchants",
            ContentValues().apply {
                put("archived", if (archived) 1 else 0)
                put("updated_at", System.currentTimeMillis())
            }, "id=?", arrayOf(id.toString())
        )
    }

    /** 同步用：按 id 整条写入（不删除本地多出来的维度）。 */
    fun upsertProject(p: Project) {
        val cv = ContentValues().apply {
            put("id", p.id)
            put("name", p.name)
            put("archived", if (p.archived) 1 else 0)
            put("sort_order", p.sortOrder)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("projects", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun upsertMerchant(m: Merchant) {
        val cv = ContentValues().apply {
            put("id", m.id)
            put("name", m.name)
            put("archived", if (m.archived) 1 else 0)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("merchants", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // ---------------------------------------------------------------- budgets

    /** 某月各科目预算（分）。 */
    fun budgetsOf(month: String): Map<Long, Long> = readableDatabase.rawQuery(
        "SELECT account_id, amount_minor FROM budgets WHERE month=?", arrayOf(month)
    ).use { c ->
        val m = HashMap<Long, Long>()
        while (c.moveToNext()) m[c.getLong(0)] = c.getLong(1)
        m
    }

    /** 同步用：全部预算。 */
    fun allBudgets(): List<Budget> = readableDatabase.rawQuery(
        "SELECT account_id, month, amount_minor FROM budgets ORDER BY month, account_id", null
    ).use { c ->
        val out = ArrayList<Budget>()
        while (c.moveToNext()) out.add(Budget(c.getLong(0), c.getString(1), c.getLong(2)))
        out
    }

    /** 设某科目某月预算；金额 ≤ 0 表示清掉这条设置。 */
    fun setBudget(accountId: Long, month: String, amountMinor: Long) {
        val db = writableDatabase
        if (amountMinor <= 0L) {
            db.delete("budgets", "account_id=? AND month=?", arrayOf(accountId.toString(), month))
            return
        }
        db.insertWithOnConflict(
            "budgets", null,
            ContentValues().apply {
                put("account_id", accountId)
                put("month", month)
                put("amount_minor", amountMinor)
                put("updated_at", System.currentTimeMillis())
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    // ---------------------------------------------------------------- recurring

    fun rules(): List<RecurringRule> = readableDatabase.rawQuery(
        "SELECT id,name,category_id,account_id,amount_minor,memo,day_of_month," +
            "total_count,done_count,next_date,active,updated_at," +
            "freq,month_of_year,weekday FROM recurring_rules " +
            "ORDER BY active DESC, id", null
    ).use { c ->
        val out = ArrayList<RecurringRule>(c.count)
        while (c.moveToNext()) {
            out.add(
                RecurringRule(
                    id = c.getLong(0),
                    name = c.getString(1),
                    categoryId = c.getLong(2),
                    accountId = c.getLong(3),
                    amountMinor = c.getLong(4),
                    memo = c.getString(5),
                    dayOfMonth = c.getInt(6),
                    totalCount = c.getInt(7),
                    doneCount = c.getInt(8),
                    nextDate = c.getString(9),
                    active = c.getInt(10) == 1,
                    updatedAt = c.getLong(11),
                    freq = c.getString(12) ?: "monthly",
                    monthOfYear = c.getInt(13),
                    weekday = c.getInt(14)
                )
            )
        }
        out
    }

    fun insertRule(r: RecurringRule): Long {
        val cv = ContentValues().apply {
            put("name", r.name)
            put("category_id", r.categoryId)
            put("account_id", r.accountId)
            put("amount_minor", r.amountMinor)
            put("memo", r.memo)
            put("freq", r.freq)
            put("day_of_month", r.dayOfMonth)
            put("month_of_year", r.monthOfYear)
            put("weekday", r.weekday)
            put("total_count", r.totalCount)
            put("done_count", r.doneCount)
            put("next_date", r.nextDate)
            put("active", if (r.active) 1 else 0)
            put("updated_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("recurring_rules", null, cv)
    }

    /** 同步用：按 id 整条写入（合并策略在 Store 里按 updatedAt 判定）。 */
    fun upsertRule(r: RecurringRule) {
        val cv = ContentValues().apply {
            put("id", r.id)
            put("name", r.name)
            put("category_id", r.categoryId)
            put("account_id", r.accountId)
            put("amount_minor", r.amountMinor)
            put("memo", r.memo)
            put("freq", r.freq)
            put("day_of_month", r.dayOfMonth)
            put("month_of_year", r.monthOfYear)
            put("weekday", r.weekday)
            put("total_count", r.totalCount)
            put("done_count", r.doneCount)
            put("next_date", r.nextDate)
            put("active", if (r.active) 1 else 0)
            put("updated_at", if (r.updatedAt != 0L) r.updatedAt else System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("recurring_rules", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** 补记之后只更新「记到哪」这几列。 */
    fun updateRuleProgress(id: Long, doneCount: Int, nextDate: String, active: Boolean) {
        writableDatabase.update(
            "recurring_rules",
            ContentValues().apply {
                put("done_count", doneCount)
                put("next_date", nextDate)
                put("active", if (active) 1 else 0)
                put("updated_at", System.currentTimeMillis())
            }, "id=?", arrayOf(id.toString())
        )
    }

    fun setRuleActive(id: Long, active: Boolean) {
        writableDatabase.update(
            "recurring_rules",
            ContentValues().apply {
                put("active", if (active) 1 else 0)
                put("updated_at", System.currentTimeMillis())
            }, "id=?", arrayOf(id.toString())
        )
    }

    /** 删除规则只删规则本身；已经补记出来的凭证是账，保留。 */
    fun deleteRule(id: Long) {
        writableDatabase.delete("recurring_rules", "id=?", arrayOf(id.toString()))
    }

    // ---------------------------------------------------------------- tags

    fun tags(): List<Tag> = readableDatabase.rawQuery(
        "SELECT id,name FROM tags ORDER BY name", null
    ).use { c ->
        val out = ArrayList<Tag>(c.count)
        while (c.moveToNext()) out.add(Tag(c.getLong(0), c.getString(1)))
        out
    }

    fun insertTag(name: String): Long = writableDatabase.insert(
        "tags", null, ContentValues().apply {
            put("name", name)
            put("updated_at", System.currentTimeMillis())
        }
    )

    fun upsertTag(t: Tag) {
        writableDatabase.insertWithOnConflict(
            "tags", null,
            ContentValues().apply {
                put("id", t.id)
                put("name", t.name)
                put("updated_at", System.currentTimeMillis())
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun deleteTag(id: Long) {
        writableDatabase.delete("tags", "id=?", arrayOf(id.toString()))
        writableDatabase.delete("entry_tags", "tag_id=?", arrayOf(id.toString()))
    }

    fun renameTag(id: Long, name: String) {
        writableDatabase.update(
            "tags",
            ContentValues().apply { put("name", name); put("updated_at", System.currentTimeMillis()) },
            "id=?", arrayOf(id.toString())
        )
    }

    /** 每个标签挂了多少张凭证（管理页显示用量，也提醒删除的影响面）。 */
    fun tagUsage(): Map<Long, Int> {
        val out = HashMap<Long, Int>()
        readableDatabase.rawQuery("SELECT tag_id, COUNT(*) FROM entry_tags GROUP BY tag_id", null).use { c ->
            while (c.moveToNext()) out[c.getLong(0)] = c.getInt(1)
        }
        return out
    }

    /** 凭证 → 标签 id 列表（筛选与标签展示共用一次查询）。 */
    fun entryTagMap(): Map<Long, List<Long>> {
        val out = HashMap<Long, MutableList<Long>>()
        readableDatabase.rawQuery("SELECT entry_id,tag_id FROM entry_tags", null).use { c ->
            while (c.moveToNext()) {
                out.getOrPut(c.getLong(0)) { ArrayList() }.add(c.getLong(1))
            }
        }
        return out
    }

    fun setEntryTags(entryId: Long, tagIds: List<Long>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("entry_tags", "entry_id=?", arrayOf(entryId.toString()))
            for (t in tagIds.distinct()) {
                db.insertWithOnConflict(
                    "entry_tags", null,
                    ContentValues().apply {
                        put("entry_id", entryId)
                        put("tag_id", t)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun upsertEntryTag(entryId: Long, tagId: Long) {
        writableDatabase.insertWithOnConflict(
            "entry_tags", null,
            ContentValues().apply {
                put("entry_id", entryId)
                put("tag_id", tagId)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    // ---------------------------------------------------------------- entries

    /** 一条分录写成 ContentValues（三处写 postings 的地方共用，免得再漏列）。 */
    private fun postingValues(entryId: Long, p: Posting): ContentValues = ContentValues().apply {
        put("entry_id", entryId)
        put("account_id", p.accountId)
        put("amount_minor", p.amountMinor)
        if (p.projectId != null) put("project_id", p.projectId)
        if (p.merchantId != null) put("merchant_id", p.merchantId)
        put("orig_minor", p.origMinor)
        put("orig_currency", p.origCurrency)
        put("rate_micro", p.rateMicro)
    }

    fun insertEntry(e: Entry): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val id = if (e.id != 0L) e.id else Ids.next()
            val cv = ContentValues().apply {
                put("id", id)
                put("date", e.date)
                put("memo", e.memo)
                if (e.reversalOf != null) put("reversal_of", e.reversalOf)
                put("discount_minor", e.discountMinor)
                if (e.discountNote.isNotEmpty()) put("discount_note", e.discountNote)
                if (e.refundOf != null) put("refund_of", e.refundOf)
                if (e.feeOf != null) put("fee_of", e.feeOf)
                if (e.timeMin.isNotEmpty()) put("time_min", e.timeMin)
                put("base_currency", e.baseCurrency)
                put("not_in_budget", if (e.notInBudget) 1 else 0)
                put("updated_at", if (e.updatedAt != 0L) e.updatedAt else System.currentTimeMillis())
            }
            db.insertOrThrow("entries", null, cv)
            for (p in e.postings) {
                db.insertOrThrow("postings", null, postingValues(id, p))
            }
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    fun entries(): List<Entry> = queryEntries("1=1", null)

    fun entriesBetween(from: String, to: String): List<Entry> =
        queryEntries("date>=? AND date<=?", arrayOf(from, to))

    fun entry(id: Long): Entry? = queryEntries("id=?", arrayOf(id.toString())).firstOrNull()

    private fun queryEntries(where: String, args: Array<String>?): List<Entry> {
        val heads = ArrayList<Entry>()
        readableDatabase.rawQuery(
            "SELECT id,date,memo,reversal_of,updated_at,discount_minor,refund_of,fee_of,time_min,discount_note," +
                "base_currency,not_in_budget " +
                "FROM entries " +
                "WHERE $where ORDER BY date DESC, id DESC",
            args
        ).use { c ->
            while (c.moveToNext()) {
                heads.add(
                    Entry(
                        id = c.getLong(0),
                        date = c.getString(1),
                        memo = c.getString(2),
                        reversalOf = if (c.isNull(3)) null else c.getLong(3),
                        updatedAt = c.getLong(4),
                        discountMinor = c.getLong(5),
                        refundOf = if (c.isNull(6)) null else c.getLong(6),
                        feeOf = if (c.isNull(7)) null else c.getLong(7),
                        timeMin = if (c.isNull(8)) "" else c.getString(8),
                        discountNote = if (c.isNull(9)) "" else c.getString(9),
                        baseCurrency = if (c.isNull(10)) BASE_DEFAULT else c.getString(10),
                        notInBudget = c.getInt(11) == 1
                    )
                )
            }
        }
        if (heads.isEmpty()) return heads

        val byId = HashMap<Long, MutableList<Posting>>(heads.size)
        val ids = heads.joinToString(",") { it.id.toString() }
        readableDatabase.rawQuery(
            "SELECT entry_id,account_id,amount_minor,project_id,merchant_id," +
                "orig_minor,orig_currency,rate_micro FROM postings WHERE entry_id IN ($ids)",
            null
        ).use { c ->
            while (c.moveToNext()) {
                byId.getOrPut(c.getLong(0)) { ArrayList() }.add(
                    Posting(
                        accountId = c.getLong(1),
                        amountMinor = c.getLong(2),
                        projectId = if (c.isNull(3)) null else c.getLong(3),
                        merchantId = if (c.isNull(4)) null else c.getLong(4),
                        // 老库这两列不存在时会走 ALTER 的默认值；再兜一层 0 视为「没有原币信息」
                        origMinor = if (c.isNull(5) || c.getLong(5) == 0L) c.getLong(2) else c.getLong(5),
                        origCurrency = if (c.isNull(6)) "" else c.getString(6),
                        rateMicro = if (c.isNull(7) || c.getLong(7) <= 0L) MICRO else c.getLong(7)
                    )
                )
            }
        }
        return heads.map { it.copy(postings = byId[it.id] ?: emptyList()) }
    }

    /** 删除 = 红字冲销。返回冲销凭证 id；原件不存在或已被冲销时返回 null。 */
    fun reverseEntry(id: Long): Long? {
        val original = entry(id) ?: return null
        if (original.isReversal()) return null
        val already = entries().any { it.reversalOf == id }
        if (already) return null
        val rev = Ledger.reversal(original, Ids.next(), System.currentTimeMillis(), L.t("reversal_prefix"))
        return insertEntry(rev)
    }

    /** 恢复已冲销：物理删掉那条红字凭证，原件重新回到可见视图。 */
    fun deleteEntryPhysically(id: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("postings", "entry_id=?", arrayOf(id.toString()))
            db.delete("entries", "id=?", arrayOf(id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun deleteAllEntries() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("postings", null, null)
            db.delete("entries", null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * 恢复快照前**清空整本账**（只留 `meta.schema`）。
     *
     * 恢复的语义是「让这本账变回快照那一刻」，不是合并：合并（[Store.importBundle]）
     * 会把「快照之后新记的凭证」留下来，那样恢复完还是一本被改过的账。
     * 删表顺序先子后父，`entry_tags` 和 `postings` 都是引用方。
     */
    fun wipeBook() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (t in arrayOf(
                "entry_tags", "postings", "entries", "tags", "budgets",
                "recurring_rules", "projects", "merchants", "accounts", "rates"
            )) {
                db.delete(t, null, null)
            }
            // 本位币跟着快照走，但不能连 schema 一起删
            db.delete("meta", "key = ?", arrayOf("base_currency"))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** 编辑：同一 id 原地替换内容与分录（仍须平衡）。 */
    fun updateEntry(e: Entry) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.update(
                "entries",
                ContentValues().apply {
                    put("date", e.date)
                    put("memo", e.memo)
                    put("discount_minor", e.discountMinor)
                    if (e.discountNote.isNotEmpty()) put("discount_note", e.discountNote) else putNull("discount_note")
                    if (e.refundOf != null) put("refund_of", e.refundOf) else putNull("refund_of")
                    if (e.feeOf != null) put("fee_of", e.feeOf) else putNull("fee_of")
                    if (e.timeMin.isNotEmpty()) put("time_min", e.timeMin) else putNull("time_min")
                    put("base_currency", e.baseCurrency)
                    put("not_in_budget", if (e.notInBudget) 1 else 0)
                    put("updated_at", e.updatedAt)
                }, "id=?", arrayOf(e.id.toString())
            )
            db.delete("postings", "entry_id=?", arrayOf(e.id.toString()))
            for (p in e.postings) {
                db.insertOrThrow("postings", null, postingValues(e.id, p))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** 批量整条替换（重标历史用）：一个事务里做完，中途失败不会只改一半。 */
    fun replaceEntries(list: List<Entry>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (e in list) upsertEntry(e)   // 内部是嵌套事务，SQLite 支持
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** 同步用：整条凭证替换（含分录），不破坏平衡。 */
    fun upsertEntry(e: Entry) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val exists = readableDatabase.rawQuery(
                "SELECT 1 FROM entries WHERE id=?", arrayOf(e.id.toString())
            ).use { it.moveToFirst() }
            val cv = ContentValues().apply {
                put("date", e.date)
                put("memo", e.memo)
                if (e.reversalOf != null) put("reversal_of", e.reversalOf) else putNull("reversal_of")
                put("base_currency", e.baseCurrency)
                put("not_in_budget", if (e.notInBudget) 1 else 0)
                put("updated_at", e.updatedAt)
            }
            if (exists) {
                db.update("entries", cv, "id=?", arrayOf(e.id.toString()))
                db.delete("postings", "entry_id=?", arrayOf(e.id.toString()))
            } else {
                db.insertOrThrow("entries", null, cv.apply { put("id", e.id) })
            }
            for (p in e.postings) {
                db.insertOrThrow("postings", null, postingValues(e.id, p))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun upsertAccount(a: Account) {
        val actualType = AccountGroups.canonicalType(a.type, a.groupKey)
        val cv = ContentValues().apply {
            put("name", a.name)
            put("type", actualType.name)
            if (a.parentId != null) put("parent_id", a.parentId) else putNull("parent_id")
            put("is_group", if (a.isGroup) 1 else 0)
            put("archived", if (a.archived) 1 else 0)
            put("sort_order", a.sortOrder)
            if (a.legacyKey != null) put("legacy_key", a.legacyKey) else putNull("legacy_key")
            put("currency", a.currency)
            put("group_key", AccountGroups.normalize(a.groupKey).takeIf { it != AccountGroups.OTHER } ?: "")
            put("updated_at", System.currentTimeMillis())
        }
        if (accounts().any { it.id == a.id }) {
            writableDatabase.update("accounts", cv, "id=?", arrayOf(a.id.toString()))
        } else {
            writableDatabase.insertWithOnConflict(
                "accounts", null, cv.apply { put("id", a.id) }, SQLiteDatabase.CONFLICT_REPLACE
            )
        }
    }

    // ---------------------------------------------------------------- meta

    fun meta(key: String): String? = readableDatabase.rawQuery(
        "SELECT value FROM meta WHERE key=?", arrayOf(key)
    ).use { if (it.moveToFirst()) it.getString(0) else null }

    fun setMeta(key: String, value: String) {
        writableDatabase.insertWithOnConflict(
            "meta", null,
            ContentValues().apply { put("key", key); put("value", value) },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }
}
