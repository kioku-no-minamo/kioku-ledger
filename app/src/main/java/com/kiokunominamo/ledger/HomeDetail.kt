package com.kiokunominamo.ledger

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout

/**
 * 宽屏首页右栏：选中一条凭证后的详情。
 *
 * 只读 + 三个操作入口（编辑 / 删除 / 返回概况）。**编辑仍然走全屏编辑页**——
 * 这是 3.36 的范围；3.37 再把编辑器搬进右栏 / 居中 modal。
 *
 * 放在单独文件里：这段是「平板交互」的新面，后面 3.37 还要长，不再往 3800 行的
 * `MainActivity` 里塞。
 */
object HomeDetail {

    fun build(
        act: Activity,
        c: Colors,
        store: Store,
        r: Record,
        onEdit: () -> Unit,
        onDelete: () -> Unit,
        onClose: () -> Unit
    ): View {
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val entry = store.db.entry(r.id)
        val acc = store.accountMap()
        val subject = entry?.postings?.firstOrNull { acc[it.accountId]?.isExpenseSide == true }
        val payer = entry?.postings?.firstOrNull { acc[it.accountId]?.isExpenseSide != true }
        val payerAcc = payer?.let { acc[it.accountId] }
        val baseMinor = kotlin.math.abs(subject?.amountMinor ?: 0L)
        val foreign = payer != null && payer.origCurrency.isNotEmpty() &&
            !payer.origCurrency.equals(store.baseCurrency, ignoreCase = true)

        // ---- 头卡：返回 + 分类 + 金额 + 日期 ----
        val head = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = act.roundBg(c.surfaceContainer, Shape.L)
            setPadding(act.dp(Space.l), act.dp(Space.m), act.dp(Space.l), act.dp(Space.l))
        }
        val top = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = ImageView(act).apply {
            setImageResource(R.drawable.ic_back)
            setColorFilter(c.onSurface)
            val p = act.dp((Size.iconButton - Size.icon) / 2f)
            setPadding(p, p, p, p)
            background = act.rippleBg(0x00000000, Shape.FULL, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { onClose() }
        }
        top.addView(back, LinearLayout.LayoutParams(act.dp(Size.iconButton), act.dp(Size.iconButton)))
        top.addView(
            act.txt(L.cat(r.category), TypeRole.BodyLarge.size, c.onSurface, true).apply {
                setPadding(act.dp(Space.s), 0, 0, 0)
            },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        head.addView(top)

        val amount = if (foreign) {
            Currencies.format(kotlin.math.abs(payer!!.origMinor), payer.origCurrency, L.moneyLocale())
        } else {
            moneyText(baseMinor, store.currency)
        }
        head.addView(
            act.txt(amount, TypeRole.DisplaySmall.size, c.onSurface, heavy = true).apply {
                setPadding(act.dp(Space.xs), act.dp(Space.s), 0, 0)
                maxLines = 1
            }
        )
        val sub = buildString {
            if (foreign) {
                append("≈ ")
                append(moneyText(baseMinor, store.currency))
                append(" · ")
            }
            append(r.date)
            val t = entry?.timeMin?.takeIf { it.isNotEmpty() }
            if (t != null) append(" · ").append(t)
        }
        head.addView(
            act.txt(sub, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setPadding(act.dp(Space.xs), act.dp(Space.xxs), 0, 0)
            }
        )
        col.addView(head, LinearLayout.LayoutParams(MATCH, WRAP))

        // ---- 明细卡：账户 / 商户 / 项目 / 标签 / 备注 / 折扣 ----
        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = act.roundBg(c.surfaceContainer, Shape.L)
            setPadding(act.dp(Space.l), act.dp(Space.xs), act.dp(Space.l), act.dp(Space.s))
        }
        fun row(label: String, value: String) {
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, act.dp(Space.m), 0, act.dp(Space.m))
            }
            row.addView(act.txt(label, TypeRole.BodySmall.size, c.onSurfaceVariant))
            row.addView(
                act.txt(value, TypeRole.BodyMedium.size, c.onSurface).apply {
                    setPadding(0, act.dp(Space.xxs), 0, 0)
                }
            )
            card.addView(row)
        }
        payerAcc?.let { row(L.t("account"), accountLabel(it)) }
        merchantName(store.merchants(), subject?.merchantId ?: payer?.merchantId)
            ?.let { row(L.t("merchant"), it) }
        projectName(store.projects(), subject?.projectId ?: payer?.projectId)
            ?.let { row(L.t("project"), it) }
        store.tagLabelOf(r.id).takeIf { it.isNotEmpty() }?.let { row(L.t("tags"), it) }
        r.note.trim().takeIf { it.isNotEmpty() }?.let { row(L.t("note"), it) }
        if (entry != null && entry.discountMinor > 0L) {
            row(L.t("discount"), moneyText(entry.discountMinor, store.currency))
        }
        if (card.childCount > 0) {
            col.addView(card, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = act.dp(Space.cardGap)
            })
        }

        // ---- 操作 ----
        val actions = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, act.dp(Space.l), 0, 0)
        }
        actions.addView(
            with(Components) {
                act.m3Button(L.t("edit"), Components.ButtonStyle.FILLED, c) { onEdit() }
            },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        val del = act.txt(L.t("delete"), TypeRole.LabelLarge.size, c.error, true).apply {
            gravity = Gravity.CENTER
            minimumHeight = act.dp(Size.button)
            setPadding(act.dp(Space.xl), 0, act.dp(Space.xl), 0)
            background = act.rippleBg(0x00000000, Shape.FULL, withAlpha(c.error, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { onDelete() }
        }
        actions.addView(
            del,
            LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = act.dp(Space.s) }
        )
        col.addView(actions, LinearLayout.LayoutParams(MATCH, WRAP))
        return col
    }

    /** 维度 id → 名字；空 / 0 返回 null（分录上没挂维度）。 */
    private fun merchantName(list: List<Merchant>, id: Long?): String? =
        list.firstOrNull { it.id == id }?.name?.takeIf { it.isNotEmpty() }

    private fun projectName(list: List<Project>, id: Long?): String? =
        list.firstOrNull { it.id == id }?.name?.takeIf { it.isNotEmpty() }
}
