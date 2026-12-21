package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.app.Activity
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * 宽屏首页右栏：选中一条凭证后的详情。
 *
 * 只读 + 三个操作入口（编辑 / 删除 / 返回概况）。**编辑仍然走全屏编辑页**——
 * 这是 3.36 的范围；3.37 再把编辑器搬进右栏 / 居中 modal。
 *
 * 3.57 的 M3E 层级：
 * - 头部 = secondaryContainer 的非对称 48/48/16/48 圆角 hero（与左栏 primaryContainer hero 对仗，
 *   但轻一档）：48dp 返回 + Kioku Drop 品牌圆钮、TitleLarge 分类、DisplaySmall 自动缩字金额、日期 / 原币说明；
 * - 明细 = surfaceContainerLow 的 28dp 分组卡，行内是 label / value 的 M3E detail row + hairline 分隔；
 * - 操作 = m3Button FILLED（编辑）与 TEXT（删除，error 色）；删除按钮仍是 40dp 高 + 全圆 ripple。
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
        val pnlLegs = entry?.postings?.filter {
            acc[it.accountId]?.let { a -> a.leaf && a.isExpenseSide } == true
        } ?: emptyList()
        val isSplit = entry != null && (pnlLegs.size > 1 || entry.postings.size > 2)
        val subject = pnlLegs.firstOrNull()
        val payer = entry?.postings?.firstOrNull { acc[it.accountId]?.isExpenseSide != true }
        val payerAcc = payer?.let { acc[it.accountId] }
        val baseMinor = if (isSplit) pnlLegs.sumOf { abs(it.amountMinor) } else abs(subject?.amountMinor ?: 0L)
        val foreign = !isSplit && payer != null && payer.origCurrency.isNotEmpty() &&
            !payer.origCurrency.equals(store.baseCurrency, ignoreCase = true)
        val heroTitle = if (isSplit) {
            pnlLegs.joinToString(" · ") { p -> acc[p.accountId]?.let { accountLabel(it) } ?: "—" }
        } else {
            recordTitle(r)
        }

        // ---- Hero：返回 + 品牌圆钮 + 分类 + 金额 + 日期 / 外币说明 ----
        val head = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = act.roundBgCorners(
                c.secondaryContainer,
                floatArrayOf(Shape.XXL, Shape.XXL, Shape.L, Shape.XXL)
            )
            clipToOutline = true
            setPadding(act.dp(Space.l), act.dp(Space.l), act.dp(Space.l), act.dp(Space.l))
        }
        val top = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = ImageView(act).apply {
            setImageResource(R.drawable.ic_back)
            setColorFilter(c.onSecondaryContainer)
            val p = act.dp((Size.touchMin - Size.icon) / 2f)
            setPadding(p, p, p, p)
            background = act.rippleBg(
                0x00000000, Shape.FULL, withAlpha(c.onSecondaryContainer, StateLayer.PRESSED)
            )
            isClickable = true
            contentDescription = L.t("back")
            setOnClickListener { onClose() }
            with(Components) { pressScale(0.94f) }
        }
        top.addView(back, LinearLayout.LayoutParams(act.dp(Size.touchMin), act.dp(Size.touchMin)))
        top.addView(View(act), LinearLayout.LayoutParams(0, 1, 1f))
        // 品牌细节：Kioku Drop 的低透明度圆钮水印，不抢金额与操作。
        val brand = FrameLayout(act).apply {
            background = act.roundBg(withAlpha(c.onSecondaryContainer, 0.10f), Shape.FULL)
        }
        brand.addView(
            ImageView(act).apply {
                setImageResource(R.drawable.brand_kioku_mark)
                setColorFilter(withAlpha(c.onSecondaryContainer, 0.72f))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            FrameLayout.LayoutParams(act.dp(Size.iconSmall), act.dp(Size.iconSmall), Gravity.CENTER)
        )
        top.addView(brand, LinearLayout.LayoutParams(act.dp(Size.actionIconOrb), act.dp(Size.actionIconOrb)))
        head.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))
        head.addView(
            act.txt(heroTitle, TypeRole.TitleLarge.size, c.onSecondaryContainer, heavy = true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = act.dp(Space.xs) }
        )

        val amount = if (foreign) {
            Currencies.format(abs(payer!!.origMinor), payer.origCurrency, L.moneyLocale())
        } else {
            moneyText(baseMinor, store.currency)
        }
        head.addView(
            act.autoAmountTxt(amount, TypeRole.DisplaySmall, 24f, c.onSecondaryContainer),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = act.dp(Space.s) }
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
            act.txt(sub, TypeRole.BodyMedium.size, withAlpha(c.onSecondaryContainer, 0.78f)),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = act.dp(Space.xxs) }
        )
        col.addView(head, LinearLayout.LayoutParams(MATCH, WRAP))

        // ---- 明细卡：28dp surfaceContainerLow 分组；行 = label / value + hairline 分隔 ----
        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = act.roundBg(c.surfaceContainerLow, Shape.XL)
            setPadding(act.dp(Space.l), act.dp(Space.s), act.dp(Space.l), act.dp(Space.s))
        }
        fun divider() {
            card.addView(
                View(act).apply { setBackgroundColor(withAlpha(c.outlineVariant, 0.6f)) },
                LinearLayout.LayoutParams(MATCH, act.dp(Size.hairline))
            )
        }
        fun row(label: String, value: String, multiline: Boolean = false) {
            if (card.childCount > 0) divider()
            if (multiline) {
                val block = LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, act.dp(Space.m), 0, act.dp(Space.m))
                }
                block.addView(
                    act.txt(label, TypeRole.LabelMedium.size, c.onSurfaceVariant, heavy = true)
                )
                block.addView(
                    act.txt(value, TypeRole.BodyLarge.size, c.onSurface).apply {
                        setPadding(0, act.dp(Space.xs), 0, 0)
                    }
                )
                card.addView(block, LinearLayout.LayoutParams(MATCH, WRAP))
            } else {
                val line = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = act.dp(Size.touchMin)
                    setPadding(0, act.dp(Space.xs), 0, act.dp(Space.xs))
                }
                line.addView(
                    act.txt(label, TypeRole.BodyMedium.size, c.onSurfaceVariant),
                    LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = act.dp(Space.l) }
                )
                line.addView(
                    act.txt(value, TypeRole.BodyMedium.size, c.onSurface, medium = true).apply {
                        gravity = Gravity.END
                    },
                    LinearLayout.LayoutParams(0, WRAP, 1f)
                )
                card.addView(line, LinearLayout.LayoutParams(MATCH, WRAP))
            }
        }
        if (!isSplit) payerAcc?.let { row(L.t("account"), accountLabel(it)) }
        merchantName(store.merchants(), subject?.merchantId ?: payer?.merchantId)
            ?.let { row(L.t("merchant"), it) }
        projectName(store.projects(), subject?.projectId ?: payer?.projectId)
            ?.let { row(L.t("project"), it) }
        store.tagLabelOf(r.id).takeIf { it.isNotEmpty() }?.let { row(L.t("tags"), it) }
        r.note.trim().takeIf { it.isNotEmpty() }?.let { row(L.t("note"), it, multiline = true) }
        if (entry != null && isSplit) {
            val sb = StringBuilder()
            entry.postings.forEachIndexed { idx, p ->
                if (idx > 0) sb.append("\n")
                val a = acc[p.accountId]
                val debit = a != null && p.amountMinor * a.type.balanceSign > 0L
                sb.append(if (debit) L.t("split_debit") else L.t("split_credit")).append("  ")
                    .append(a?.let { accountLabel(it) } ?: "—").append("  ")
                    .append(moneyText(abs(p.amountMinor), store.currency))
                if (p.origCurrency.isNotEmpty() &&
                    !p.origCurrency.equals(store.baseCurrency, ignoreCase = true)
                ) {
                    sb.append("  (")
                        .append(Currencies.format(abs(p.origMinor), p.origCurrency, L.moneyLocale()))
                        .append(")")
                }
            }
            row(L.t("split_legs"), sb.toString(), multiline = true)
        }
        if (entry != null && entry.discountMinor > 0L) {
            row(L.t("discount"), moneyText(entry.discountMinor, store.currency))
        }
        if (card.childCount > 0) {
            col.addView(card, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = act.dp(Space.cardGap)
            })
        }

        // ---- 操作：m3Button FILLED（编辑）+ m3Button TEXT（删除，error 色）----
        val actions = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, act.dp(Space.l), 0, 0)
        }
        actions.addView(
            with(Components) {
                act.m3Button(L.t("edit"), Components.ButtonStyle.FILLED, c) { onEdit() }
            },
            LinearLayout.LayoutParams(0, act.dp(Size.button), 1f)
        )
        // m3Button 没有 error 变体：先走标准 TEXT 按钮拿到 40dp 全圆 + pressScale + LabelLarge，
        // 再把 label / 状态层换成 error 色（破坏性操作仍用错误语义）。
        val del = with(Components) {
            act.m3Button(L.t("delete"), Components.ButtonStyle.TEXT, c) { onDelete() }
        }
        for (i in 0 until del.childCount) {
            (del.getChildAt(i) as? TextView)?.setTextColor(c.error)
        }
        del.background = act.rippleBg(
            0x00000000, Shape.FULL, withAlpha(c.error, StateLayer.PRESSED)
        )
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
