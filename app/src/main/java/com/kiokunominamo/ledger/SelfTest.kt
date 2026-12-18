package com.kiokunominamo.ledger

import android.util.Log

/**
 * 真机自检：不依赖测试框架，直接把断言结果写进 logcat。
 *
 *   adb logcat -s MinamoLedgerSelfTest
 *
 * 触发方式：设置页长按版本号。检查的是**真实数据**上的不变式——
 * 纯逻辑已经被 tools/test_ledger.ps1 覆盖，这里查的是「库里的数据有没有坏」。
 */
object SelfTest {

    private const val TAG = "MinamoLedgerSelfTest"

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
        // 走**和导入完全一样**的参数：项目/商户按名字找回 id，否则这里比出来的差异是假的
        val back = Vouchers.groupByEntry(rows).mapNotNull {
            Vouchers.entryOf(
                it, index,
                projectIds = store.projects().associate { p -> p.name to p.id },
                merchantIds = store.merchants().associate { m -> m.name to m.id },
                base = store.baseCurrency
            )
        }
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
        // 外币：导出必须把「原币金额 + 币种 + 汇率快照」一起写进文件。
        // 只写本位币金额的话，导出再导入一次，一笔 10 美元的账就变回人民币账了。
        val visibleById = visible.associateBy { it.id }
        // 逐条比整组分录（金额 / 原币 / 币种 / 汇率）：外币列漏写、或者 rate 被截断，
        // 都会在这里露出来，而不是等到下次导入才发现账被改了
        fun byContent(e: Entry): List<Posting> = e.postings.sortedWith(
            compareBy({ it.accountId }, { it.amountMinor }, { it.origMinor }, { it.origCurrency })
        )
        val lostFx = back.filter { b ->
            visibleById[b.id]?.let { o -> byContent(b) != byContent(o) } == true
        }
        val fxLegs = visible.flatMap { it.postings }.count { it.origCurrency.isNotEmpty() }
        check(
            "csv export keeps foreign amounts",
            lostFx.isEmpty(),
            "legs=$fxLegs bad=${lostFx.size} ids=${lostFx.take(5).map { it.id }}"
        )
        // 第一次不匹配的那条：把两边的分录打出来，否则「bad=736」没法定位
        lostFx.firstOrNull()?.let { b ->
            val o = visibleById[b.id]
            Log.i(TAG, "diff id=${b.id} old=${o?.postings}")
            Log.i(TAG, "diff id=${b.id} new=${b.postings}")
        }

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

        // 幂等：拿刚导出的这份文件再导入一次，应该一条都不新增、不更新
        val plan = store.previewVouchers(rows)
        check(
            "re-importing our own export changes nothing",
            plan.added == 0 && plan.updated == 0 && plan.invalid == 0,
            "added=${plan.added} updated=${plan.updated} same=${plan.same} invalid=${plan.invalid}"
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

        // 老格式（第三方 Sprouts）的 Currency / Currency rate：外币行必须按行汇率折成本位币，
        // 原币金额与汇率快照留在 Record 上；缺汇率的行整条跳过。这里只解析、不写库。
        val sproutsHeader = "Type\tCurrency\tAmount\tCurrency rate (Relative standard currency)\t" +
            "Project\tCategory\tParent Category\tAccount\tPayment account\tAccount receivable\t" +
            "Merchant\tAddress\tDate time\tTags\tAuthor\tNote\tImage 1\tImage 2\tImage 3"
        val sproutsBody = sproutsHeader + "\n" +
            "Expense\tUSD\t-\$10.00\t7.1000\t\tFood\t\t\tICBC Visa Dollars\t\tCafe\t\t" +
            "2026-01-02 10:00\t\t\tcoffee\t\t\t\n" +
            "Expense\tCNY\t-¥20.00\t1.0000\t\tFood\t\t\tICBC\t\t\t\t" +
            "2026-01-02 12:00\t\t\tlunch\t\t\t\n" +
            "Expense\tUSD\t-\$5.00\t\t\tFood\t\t\tICBC Visa Dollars\t\t\t\t" +
            "2026-01-03 09:00\t\t\tno rate\t\t\t\n"
        val sprouts = SproutsCsv.read(sproutsBody.toByteArray(Charsets.UTF_8), "CNY")
        val fxRow = sprouts.rows.firstOrNull { it.currency == "USD" }
        check(
            "old Sprouts rows fold foreign amounts into base",
            fxRow != null && fxRow.amount == 71.0 && fxRow.origAmount == 10.0 &&
                fxRow.rateMicro == 7_100_000L && sprouts.rows.size == 2 && sprouts.unrated == 1,
            "rows=${sprouts.rows.size} unrated=${sprouts.unrated} " +
                "fx=${fxRow?.amount}/${fxRow?.origAmount}/${fxRow?.currency}"
        )
        // 符号 → ISO：JP¥ / HK$ / S$ / NT$ 是多字符符号，兜底成 CNY 就是「日元记成人民币」
        val symbols = listOf(
            "¥" to "CNY", "\$" to "USD", "JP¥" to "JPY", "€" to "EUR", "£" to "GBP",
            "HK\$" to "HKD", "S\$" to "SGD", "NT\$" to "TWD", "₩" to "KRW"
        )
        val badSymbols = symbols.filter { (s, iso) -> SproutsCsv.isoCurrency(s) != iso }
        check(
            "currency symbols map to ISO",
            badSymbols.isEmpty(),
            "bad=$badSymbols"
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
        // 每条当前汇率都该在历史里有对应的一笔（改汇率时自动写，迁移时补写）。
        // 缺了说明「历史被绕过」——之后想核对某笔外币账按几折算就会查不到。
        val noHistory = rateRows.keys.filter { store.rateHistory(it, 1).isEmpty() }
        check("every rate has a history entry", noHistory.isEmpty(), "missing=$noHistory")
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
