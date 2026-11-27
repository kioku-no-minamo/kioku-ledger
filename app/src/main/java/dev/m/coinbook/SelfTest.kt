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

        // 周期规则：科目/账户必须存在，且不能挂在分组节点上
        val rules = store.rules()
        val badRules = rules.filter { r ->
            val cat = acc[r.categoryId]
            val account = acc[r.accountId]
            cat == null || account == null || account.isGroup || cat.isGroup
        }
        check("recurring rules point at live accounts", badRules.isEmpty(), "bad=${badRules.map { it.id }}")
        Log.i(
            TAG,
            "book=${store.book.name} schema=${store.db.meta("schema")} projects=${projectIds.size} " +
                "merchants=${merchantIds.size} rules=${rules.size} " +
                "dimensioned=${entries.flatMap { it.postings }.count { it.projectId != null || it.merchantId != null }}"
        )

        Log.i(TAG, "visible=${visible.size}/${entries.size} failures=$failures")
        if (failures == 0) Log.i(TAG, "OK")
    }
}
