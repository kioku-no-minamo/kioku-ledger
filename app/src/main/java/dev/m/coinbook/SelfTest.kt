package dev.m.coinbook

import android.util.Log

/**
 * 真机自检：不依赖测试框架，直接把断言结果写进 logcat。
 *
 *   adb logcat -s CoinbookSelfTest
 *
 * 触发方式：设置页长按版本号。检查的是**真实数据**上的不变式——
 * 纯逻辑已经被 tools/test_ledger.ps1 覆盖，这里查的是「库里的数据有没有坏」。
 */
object SelfTest {

    private const val TAG = "CoinbookSelfTest"

    fun run(store: Store) {
        val acc = store.accountMap()
        val entries = store.entries()
        val visible = Ledger.visible(entries)
        val balances = store.balances()

        var failures = 0

        fun check(name: String, ok: Boolean, detail: String = "") {
            if (!ok) failures++
            Log.i(TAG, (if (ok) "PASS " else "FAIL ") + name + (if (detail.isEmpty()) "" else "  $detail"))
        }

        check("accounts > 0", acc.isNotEmpty(), "count=${acc.size}")
        // 新账本一开始就是空的，所以只验证读得出来，不要求非空
        check("entries readable", true, "count=${entries.size}")

        val unbalanced = entries.filter { !Ledger.balanced(it, acc) }
        check("all entries balanced", unbalanced.isEmpty(), "bad=${unbalanced.map { it.id }}")

        val missingPostings = entries.filter { it.postings.size < 2 }
        check("every entry has >= 2 legs", missingPostings.isEmpty(), "bad=${missingPostings.size}")

        val orphan = entries.flatMap { e -> e.postings.map { it.accountId } }.distinct()
            .filter { acc[it] == null }
        check("no orphan postings", orphan.isEmpty(), "orphan=${orphan.size}")

        val groupPosted = entries.flatMap { e -> e.postings }
            .filter { acc[it.accountId]?.isGroup == true }
        check("no postings on group nodes", groupPosted.isEmpty(), "bad=${groupPosted.size}")

        // 反冲配对：每条红字都必须有原件，且净额归零
        val originals = entries.associateBy { it.id }
        val brokenReversals = entries.filter { it.reversalOf != null }
            .filter { rev -> originals[rev.reversalOf] == null }
        check("reversals point at a live original", brokenReversals.isEmpty(), "bad=${brokenReversals.size}")

        val net = store.netAssets()
        val assets = acc.values.filter { it.type == AccType.ASSET }.sumOf { balances[it.id] ?: 0L } / 100.0
        val liabs = acc.values.filter { it.type == AccType.LIABILITY }.sumOf { balances[it.id] ?: 0L } / 100.0
        check("net assets = assets - liabilities", kotlin.math.abs(net - (assets - liabs)) < 0.005,
            "net=$net assets=$assets liabilities=$liabs")

        val dupIds = entries.groupBy { it.id }.filter { it.value.size > 1 }
        check("entry ids unique", dupIds.isEmpty(), "dupes=${dupIds.size}")

        // 维度：分录只能引用存在的项目/商户（同步回来的旧包可能缺维度表）
        val projectIds = store.db.allProjectIds()
        val merchantIds = store.db.allMerchantIds()
        val danglingProjects = entries.flatMap { it.postings }.mapNotNull { it.projectId }.distinct()
            .filter { it !in projectIds }
        val danglingMerchants = entries.flatMap { it.postings }.mapNotNull { it.merchantId }.distinct()
            .filter { it !in merchantIds }
        check("no dangling project refs", danglingProjects.isEmpty(), "bad=$danglingProjects")
        check("no dangling merchant refs", danglingMerchants.isEmpty(), "bad=$danglingMerchants")

        // 导出/回导自洽：按凭证导出后能原样拼回（转账靠 Account receivable、折扣是单独一行）
        val index = Vouchers.accountIndex(store.accounts()) { a -> accountLabel(a) }
        val rows = store.exportVouchers()
        val back = Vouchers.groupByEntry(rows).mapNotNull { Vouchers.entryOf(it, index) }
        check(
            "csv export groups back to every visible entry",
            back.size == visible.size,
            "rows=${rows.size} back=${back.size} visible=${visible.size}"
        )
        val badBack = back.filter { !Ledger.balanced(it, acc) }
        check(
            "csv export entries balance",
            badBack.isEmpty(),
            "bad=${badBack.size} ids=${badBack.take(5).map { it.id }} " +
                "postings=${badBack.firstOrNull()?.postings}"
        )
        // 真正写成字节再读回来：UTF-16LE + BOM、制表符转义、多行备注都在这一层
        val reread = Vouchers.read(
            Vouchers.write(rows, store.currency, SproutsCsv.isoCurrency(store.currency))
        )
        check(
            "csv export survives write/read",
            reread != null && Vouchers.groupByEntry(reread).size == visible.size,
            "reread=${reread?.size ?: -1} groups=" +
                (reread?.let { Vouchers.groupByEntry(it).size } ?: -1)
        )

        // 时刻：库里带 time_min 的凭证（Sprouts 导入的），导出→回导后不能丢
        val timeById = visible.associate { it.id to it.timeMin }
        val backById = back.associateBy { it.id }
        val lostTimes = timeById.filter { (id, t) -> t.isNotEmpty() && backById[id]?.timeMin != t }
        check(
            "csv export keeps entry minutes",
            lostTimes.isEmpty(),
            "timed=${timeById.count { it.value.isNotEmpty() }} lost=${lostTimes.size} " +
                "ids=${lostTimes.keys.take(5)}"
        )

        // 周期规则：科目/账户必须存在，且不能挂在分组节点上
        val rules = store.rules()
        val badRules = rules.filter { r ->
            val cat = acc[r.categoryId]
            val account = acc[r.accountId]
            cat == null || account == null || account.isGroup || cat.isGroup
        }
        check("recurring rules point at live accounts", badRules.isEmpty(), "bad=${badRules.map { it.id }}")

        // 汇率表：值必须是正的（0 或负数会让折算把金额变成 0 / 反向），
        // 另外记一笔「有多少外币分录的币种已经没有汇率了」——这不是错误
        // （删汇率是允许的动作），但看日志时得知道报表里那些「缺汇率」是哪儿来的
        val rateRows = store.rateRows()
        val badRates = rateRows.filterValues { (r, _) -> r <= 0L }.keys
        check("rate table values positive", badRates.isEmpty(), "bad=$badRates")
        val rateMap = store.db.rates()
        val foreignCurs = entries.flatMap { it.postings }
            .map { it.origCurrency }.filter { it.isNotEmpty() && it != store.baseCurrency }
            .distinct()
        val unrated = foreignCurs.filter { rateMap[it] == null }
        Log.i(
            TAG,
            "rates=${rateRows.size} base=${store.baseCurrency} foreign=$foreignCurs " +
                "missing_rate=$unrated"
        )
        Log.i(
            TAG,
            "book=${store.book.displayName()} schema=${store.db.meta("schema")} projects=${projectIds.size} " +
                "merchants=${merchantIds.size} rules=${rules.size} " +
                "dimensioned=${entries.flatMap { it.postings }.count { it.projectId != null || it.merchantId != null }}"
        )

        Log.i(TAG, "visible=${visible.size}/${entries.size} failures=$failures")
        if (failures == 0) Log.i(TAG, "OK")
    }
}
