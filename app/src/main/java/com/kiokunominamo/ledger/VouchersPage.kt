package com.kiokunominamo.ledger

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView

/**
 * 凭证流水页：把**所有**凭证按日期倒序列出来。
 *
 * 首页的记录列表是「按旧口径投影的记录」，只看得到有费用/收入腿的凭证；
 * 转账、期初、周期补记出来的凭证在那儿看不见——这一页补上这个缺口，
 * 也是「账本里到底有哪些凭证」最直接的答案。
 */
class VouchersPage(
    private val act: Activity,
    private val c: Colors,
    private val store: Store,
    private val filters: List<DimFilter> = emptyList(),
    private val onReload: () -> Unit
) {
    private val ctx = act as android.content.Context

    private fun dp(v: Float): Int = ctx.dp(v)

    private fun money(minor: Long): String = moneyText(minor, store.currency)

    fun build(inPane: Boolean = false): View {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                dp(Space.page),
                if (inPane) dp(Space.m) else ctx.pageTopInsetPx(),
                dp(Space.page),
                if (inPane) dp(Size.paneBottomInset) else ctx.pageBottomInsetPx()
            )
        }
        val sv = ScrollView(ctx).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            // 键盘导航时别让整页滚动区抢焦点（默认焦点高亮会盖住内容）
            isFocusable = false
            defaultFocusHighlightEnabled = false
            addView(col, ViewGroup.LayoutParams(MATCH, WRAP))
        }

        val accs = store.accountMap()
        val list = store.entriesMatching(filters, LIMIT).filter { it.feeOf == null }
        val fees = store.feeMap()

        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainer, Shape.L)
            setPadding(dp(Space.s), dp(Space.xs), dp(Space.s), dp(Space.xs))
        }
        if (list.isEmpty()) {
            box.addView(
                ctx.txt(L.t("vouchers_empty"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                    setPadding(dp(Space.s), dp(Space.l), dp(Space.s), dp(Space.l))
                }
            )
        }
        for (e in list) box.addView(row(e, accs, fees))
        col.addView(box, LinearLayout.LayoutParams(MATCH, WRAP))

        col.addView(
            ctx.txt(
                String.format(L.t("vouchers_hint"), list.size),
                12.5f, c.onSurfaceVariant
            ).apply { setPadding(dp(Space.s), dp(Space.m), dp(Space.s), 0) }
        )
        return sv
    }

    private fun row(e: Entry, accs: Map<Long, Account>, fees: Map<Long, Long> = emptyMap()): LinearLayout {
        val line = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Space.xs), dp(Space.m), dp(Space.xs), dp(Space.m))
            isClickable = true
            // 长按删除：转账这类不进记录列表的凭证，只能从这里删（红字冲销，连带删手续费/退款）
            setOnLongClickListener {
                MdDialog(act, c)
                    .title(L.t("delete_q"))
                    .negative(L.t("cancel"))
                    .positive(L.t("delete"), c.error) {
                        store.deleteVoucher(e.id)
                        onReload()
                    }
                    .show()
                true
            }
        }
        val mid = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, dp(Space.s), 0)
        }
        mid.addView(ctx.txt(summary(e, accs), TypeRole.BodyMedium.size, c.onSurface))
        val fee = fees[e.id] ?: 0L
        val sub = second(e, accs) + if (fee > 0L) " · " + String.format(L.t("fee_note"), money(fee)) else ""
        mid.addView(ctx.txt(sub, TypeRole.BodySmall.size, c.onSurfaceVariant))
        line.addView(mid, LinearLayout.LayoutParams(0, WRAP, 1f))
        val amount = amountOf(e, accs)
        if (amount != null) line.addView(ctx.txt(money(amount), TypeRole.BodyMedium.size, c.onSurface, true))
        return line
    }

    /** 主行：科目名（支出/收入）或「转账 / 期初」。 */
    private fun summary(e: Entry, accs: Map<Long, Account>): String {
        val subject = e.postings.firstOrNull { accs[it.accountId]?.isExpenseSide == true }
        if (subject != null) {
            val a = accs[subject.accountId]
            val kind = if (a?.type == AccType.INCOME) L.t("income") else L.t("expense")
            return (a?.let { accountLabel(it) } ?: "—") + " · " + kind
        }
        val type = kindOf(e, accs)
        return type
    }

    /** 副行：`11-21 · 备注`，没有备注就只显示日期。 */
    private fun second(e: Entry, accs: Map<Long, Account>): String {
        val parts = ArrayList<String>()
        parts.add(e.date)
        if (e.postings.none { accs[it.accountId]?.isExpenseSide == true }) {
            parts.add(route(e, accs))
        }
        if (e.memo.isNotEmpty()) parts.add(e.memo)
        parts.add(L.t("voucher_no") + " #" + e.id)
        return parts.filter { it.isNotEmpty() }.joinToString(" · ")
    }

    private fun kindOf(e: Entry, accs: Map<Long, Account>): String {
        if (e.refundOf != null) return L.t("refund")
        val hasEquity = e.postings.any { accs[it.accountId]?.type == AccType.EQUITY }
        return if (hasEquity) L.t("voucher_opening") else L.t("voucher_transfer")
    }

    /**
     * 转账/期初：贷方（钱从哪出）→ 借方（钱到哪去）。
     * 用「类型符号」判方向，而不是金额正负——期初是两腿同为正（借资产 / 贷权益）。
     */
    private fun route(e: Entry, accs: Map<Long, Account>): String {
        fun signed(p: Posting): Long = (accs[p.accountId]?.type?.balanceSign ?: 1L) * p.amountMinor
        val debit = e.postings.firstOrNull { signed(it) > 0 }?.accountId?.let { accs[it] }
        val credit = e.postings.firstOrNull { signed(it) < 0 }?.accountId?.let { accs[it] }
        val from = credit?.let { accountLabel(it) } ?: "—"
        val to = debit?.let { accountLabel(it) } ?: "—"
        return "$from → $to"
    }

    private fun amountOf(e: Entry, accs: Map<Long, Account>): Long? {
        val subject = e.postings.firstOrNull { accs[it.accountId]?.isExpenseSide == true }
        if (subject != null) return subject.amountMinor
        // 转账/期初：取借方那条腿的绝对值（期初两腿同号，取 max 也行，但借方更准）
        fun signed(p: Posting): Long = (accs[p.accountId]?.type?.balanceSign ?: 1L) * p.amountMinor
        return e.postings.firstOrNull { signed(it) > 0 }?.let { Math.abs(it.amountMinor) }
            ?: e.postings.maxOfOrNull { Math.abs(it.amountMinor) }
    }

    companion object {
        /** 一屏页里最多列这么多条，够看清最近账目又不至于太慢。 */
        const val LIMIT = 400
    }
}
