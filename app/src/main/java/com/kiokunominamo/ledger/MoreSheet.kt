package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.app.Activity
import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import java.time.LocalDate

/**
 * 「更多」面板：**非常规记录**的入口（转账 / 往来 / 报销 / 期初）。
 *
 * 定位（与 Sprouts 的 More 页同一个思路）：不改交易类型、不加分录形态，
 * 只是把「本来要去账户页才找得到」的几个动作收进一个 FAB 长按出来的 sheet，
 * 并且每一行都带当前状态（待还 / 待收），让入口本身有信息量。
 *
 * 与 AmountPad 一样挂在 Activity content 上，返回键由 MainActivity 先收。
 */
object MoreSheet {

    /** 借入款/借出款的别名：自己建的、内置的、以及 Sprouts 导入自动建的（`Lend`）都认。 */
    private val BORROW_NAMES = listOf("借入款", "Loan", "借入金", "Money borrowed", "Pecunia mutuata")
    private val LEND_NAMES = listOf("借出款", "Lend", "Money lent out", "貸付金", "Pecunia credita")

    fun isShowing(): Boolean = BottomSheet.isShowing()

    fun dismiss() = BottomSheet.dismiss()

    fun show(act: Activity, c: Colors, store: Store, onDone: () -> Unit) {
        dismiss()
        val ctx: Context = act
        val acc = store.accountMap()
        val bal = store.balances()
        val owe = findAccount(acc.values, BORROW_NAMES, AccType.LIABILITY)?.let { bal[it.id] ?: 0L } ?: 0L
        val recv = findAccount(acc.values, LEND_NAMES, AccType.ASSET)?.let { bal[it.id] ?: 0L } ?: 0L
        fun money(minor: Long) = moneyText(minor, store.currency)


        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBgCorners(
                c.surfaceContainerLow, floatArrayOf(Shape.XL, Shape.XL, 0f, 0f)
            )
        }

        panel.addView(
            View(ctx).apply {
                background = ctx.roundBg(withAlpha(c.onSurfaceVariant, 0.4f), Shape.FULL)
            },
            LinearLayout.LayoutParams(ctx.dp(Size.sheetHandleW), ctx.dp(Size.sheetHandleH)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = ctx.dp(Space.m)
            }
        )
        // 标题行：TitleLarge 500 + 48dp 关闭按钮（contentDescription = a11y_close）
        val titleRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(
            ctx.txt(L.t("more_title"), TypeRole.TitleLarge.size, c.onSurface, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = ctx.dp(Space.xl) }
        )
        titleRow.addView(
            overlayIconButton(ctx, c, R.drawable.ic_close, L.t("a11y_close")) { dismiss() },
            LinearLayout.LayoutParams(ctx.dp(Size.touchMin), ctx.dp(Size.touchMin)).apply {
                rightMargin = ctx.dp(Space.s)
            }
        )
        panel.addView(titleRow, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = ctx.dp(Space.s)
        })
        panel.addView(
            ctx.txt(L.t("more_hint"), TypeRole.BodyMedium.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                leftMargin = ctx.dp(Space.xl); rightMargin = ctx.dp(Space.xl); topMargin = ctx.dp(Space.xs)
            }
        )

        // 手势导航下 systemWindowInsetBottom 常报 0，所以再补一段固定留白，别让最后一行压在手势条上
        val navInset = act.window.decorView.rootWindowInsets?.systemWindowInsetBottom ?: 0
        val rows = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                ctx.dp(Space.s), ctx.dp(Space.m), ctx.dp(Space.s), ctx.dp(Space.xl) + navInset
            )
        }
        panel.addView(rows, LinearLayout.LayoutParams(MATCH, WRAP))

        // M3E segmented list：行与行 2dp 间隙，每行 16dp 圆角 + 40dp 圆形图标槽
        // （primary / secondary / tertiary 容器各管一类动作）；标题 TitleMedium 700 + BodySmall 说明。
        fun addRow(row: LinearLayout) {
            rows.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = if (rows.childCount == 0) 0 else ctx.dp(Space.xxs)
            })
        }
        addRow(actionRow(
            ctx, c, R.drawable.ui_sync,
            c.secondaryContainer, c.onSecondaryContainer,
            L.t("transfer"), L.t("more_transfer_hint")
        ) { dismiss(); transferFlow(act, c, store, onDone) })
        addRow(actionRow(
            ctx, c, R.drawable.ui_link,
            c.tertiaryContainer, c.onTertiaryContainer,
            L.t("more_contacts"),
            String.format(L.t("more_contacts_hint"), money(owe), money(recv))
        ) { dismiss(); contactFlow(act, c, store, onDone) })
        addRow(actionRow(
            ctx, c, R.drawable.ui_history,
            c.primaryContainer, c.onPrimaryContainer,
            L.t("more_reimb"), L.t("more_reimb_hint")
        ) { dismiss(); reimburseFlow(act, c, store, onDone) })
        addRow(actionRow(
            ctx, c, R.drawable.ui_balance,
            c.secondaryContainer, c.onSecondaryContainer,
            L.t("opening_balance"), L.t("more_opening_hint")
        ) { dismiss(); openingFlow(act, c, store, onDone) })

        BottomSheet.show(act, c, panel)
    }

    /**
     * 一行「更多」动作：16dp 圆角 segmented row、40dp 圆形图标槽、TitleMedium 700 标题 +
     * BodySmall 说明、右侧 chevron；48dp+ 触摸（72dp 双行最小高）+ FULL 胶囊 ripple 的 16dp 版本。
     */
    private fun actionRow(
        ctx: Context,
        c: Colors,
        iconRes: Int,
        iconContainer: Int,
        iconTint: Int,
        title: String,
        supporting: String,
        onClick: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = ctx.dp(Size.listRowTwoLine)
            setPadding(ctx.dp(Space.m), ctx.dp(Space.m), ctx.dp(Space.l), ctx.dp(Space.m))
            background = ctx.rippleBg(
                c.surfaceContainerHigh,
                Shape.L,
                withAlpha(c.onSurface, StateLayer.PRESSED)
            )
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        with(Components) { row.pressScale(0.98f) }

        val well = FrameLayout(ctx).apply {
            background = ctx.roundBg(iconContainer, Shape.FULL)
        }
        well.addView(
            ImageView(ctx).apply {
                setImageResource(iconRes)
                setColorFilter(iconTint)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            FrameLayout.LayoutParams(ctx.dp(Size.icon), ctx.dp(Size.icon), Gravity.CENTER)
        )
        row.addView(
            well,
            LinearLayout.LayoutParams(ctx.dp(Size.avatar), ctx.dp(Size.avatar)).apply {
                rightMargin = ctx.dp(Space.m)
            }
        )

        val textCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        textCol.addView(
            ctx.txt(title, TypeRole.TitleMedium.size, c.onSurface, heavy = true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
        )
        textCol.addView(
            ctx.txt(supporting, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setPadding(0, ctx.dp(Space.xxs), 0, 0)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
        )
        row.addView(textCol, LinearLayout.LayoutParams(0, WRAP, 1f))

        row.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.ic_chevron_right)
                setColorFilter(c.onSurfaceVariant)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(ctx.dp(Size.icon), ctx.dp(Size.icon)).apply {
                leftMargin = ctx.dp(Space.s)
            }
        )
        return row
    }

    // ---------------------------------------------------------------- 转账

    private fun transferFlow(act: Activity, c: Colors, store: Store, onDone: () -> Unit) {
        val acc = store.accountMap()
        val bal = store.balances()
        val list = acc.values
            .filter { it.leaf && !it.archived && it.isBalanceSide }
            .sortedWith(compareBy({ it.type.ordinal }, { it.sortOrder }, { it.id }))
        if (list.size < 2) {
            toast(act, L.t("more_need_accounts"))
            return
        }
        val labels = list.map { accountLabel(it) + "   " + moneyText(bal[it.id] ?: 0L, store.currency) }
        MdDialog(act, c)
            .title(L.t("transfer_from_short"))
            .items(labels, -1) { i ->
                val from = list[i]
                val rest = list.filter { it.id != from.id }
                val restLabels = rest.map { accountLabel(it) + "   " + moneyText(bal[it.id] ?: 0L, store.currency) }
                MdDialog(act, c)
                    .title(L.t("transfer_to_short"))
                    .items(restLabels, -1) { j ->
                        val to = rest[j]
                        AmountPad.show(
                            act, c, store.currency, L.t("transfer"), 0L,
                            hint = accountLabel(from) + " → " + accountLabel(to)
                        ) { minor, _ ->
                            val e = if (minor > 0L) Ledger.transfer(today(), minor, from, to) else null
                            if (e != null && Ledger.validate(e, store.accountMap()) == null) {
                                store.addEntry(e)
                                onDone()
                            } else {
                                toast(act, L.t("invalid_amount"))
                            }
                        }
                    }
                    .negative(L.t("cancel"))
                    .show()
            }
            .negative(L.t("cancel"))
            .show()
    }

    // ---------------------------------------------------------------- 往来（借出 / 借入）

    private fun contactFlow(act: Activity, c: Colors, store: Store, onDone: () -> Unit) {
        MdDialog(act, c)
            .title(L.t("more_contacts"))
            .items(listOf(L.t("contact_lend"), L.t("contact_borrow")), -1) { i ->
                val lending = i == 0
                val acc = store.accountMap()
                val bal = store.balances()
                // 借出：从资产账户出，进「借出款」（资产）；借入：从「借入款」（负债）出，进资产账户
                val moneySide = acc.values
                    .filter { it.leaf && !it.archived && it.isBalanceSide }
                    .sortedWith(compareBy({ it.type.ordinal }, { it.sortOrder }, { it.id }))
                if (moneySide.isEmpty()) {
                    toast(act, L.t("more_need_accounts"))
                    return@items
                }
                val counterName = L.t(if (lending) "contact_lend_account" else "contact_borrow_account")
                val counterType = if (lending) AccType.ASSET else AccType.LIABILITY
                val counter = ensureCounter(store, counterName, counterType)
                    ?: run { toast(act, L.t("opening_no_equity")); return@items }
                val labels = moneySide.map {
                    accountLabel(it) + "   " + moneyText(bal[it.id] ?: 0L, store.currency)
                }
                MdDialog(act, c)
                    .title(if (lending) L.t("contact_lend_hint") else L.t("contact_borrow_hint"))
                    .items(labels, -1) { j ->
                        val other = moneySide[j]
                        val from = if (lending) other else counter
                        val to = if (lending) counter else other
                        AmountPad.show(
                            act, c, store.currency, L.t("more_contacts"), 0L,
                            hint = accountLabel(from) + " → " + accountLabel(to)
                        ) { minor, _ ->
                            val e = if (minor > 0L) Ledger.transfer(today(), minor, from, to) else null
                            if (e != null && Ledger.validate(e, store.accountMap()) == null) {
                                store.addEntry(e)
                                onDone()
                            } else {
                                toast(act, L.t("invalid_amount"))
                            }
                        }
                    }
                    .negative(L.t("cancel"))
                    .show()
            }
            .negative(L.t("cancel"))
            .show()
    }

    private fun ensureCounter(store: Store, name: String, type: AccType): Account? {
        val names = if (type == AccType.ASSET) LEND_NAMES else BORROW_NAMES
        findAccount(store.accountMap().values, names, type)?.let { return it }
        return store.ensureAccount(name, type)
    }

    // ---------------------------------------------------------------- 报销（= 退款）

    private fun reimburseFlow(act: Activity, c: Colors, store: Store, onDone: () -> Unit) {
        val acc = store.accountMap()
        val candidates = store.visibleEntries()
            .filter { e -> e.postings.any { acc[it.accountId]?.isExpenseSide == true && it.amountMinor > 0 } }
            .sortedByDescending { it.date }
            .take(40)
        if (candidates.isEmpty()) {
            toast(act, L.t("reimb_none"))
            return
        }
        val labels = candidates.map { e ->
            val leg = e.postings.first { acc[it.accountId]?.isExpenseSide == true && it.amountMinor > 0 }
            val left = leg.amountMinor - store.refundedOf(e.id)
            e.date + " · " + (e.memo.ifEmpty { accountLabel(acc[leg.accountId]!!) }) + "   " +
                moneyText(left, store.currency)
        }
        MdDialog(act, c)
            .title(L.t("reimb_pick"))
            .items(labels, -1) { i ->
                val original = candidates[i]
                val leg = original.postings.first {
                    acc[it.accountId]?.isExpenseSide == true && it.amountMinor > 0
                }
                val left = (leg.amountMinor - store.refundedOf(original.id)).coerceAtLeast(0L)
                if (left <= 0L) {
                    toast(act, L.t("more_nothing_left"))
                    return@items
                }
                AmountPad.show(
                    act, c, store.currency, L.t("more_reimb"), left,
                    hint = original.date + " · " + original.memo
                ) { minor, _ ->
                    val id = store.addRefund(original, minor, false, today(), "")
                    if (id > 0L) onDone() else toast(act, L.t("invalid_amount"))
                }
            }
            .negative(L.t("cancel"))
            .show()
    }

    // ---------------------------------------------------------------- 期初余额

    private fun openingFlow(act: Activity, c: Colors, store: Store, onDone: () -> Unit) {
        val acc = store.accountMap()
        val bal = store.balances()
        val list = acc.values
            .filter { it.leaf && !it.archived && it.isBalanceSide }
            .sortedWith(compareBy({ it.type.ordinal }, { it.sortOrder }, { it.id }))
        if (list.isEmpty()) {
            toast(act, L.t("more_need_accounts"))
            return
        }
        val labels = list.map {
            accountLabel(it) + "   " + moneyText(bal[it.id] ?: 0L, store.currency)
        }
        MdDialog(act, c)
            .title(L.t("opening_balance"))
            .items(labels, -1) { i ->
                val a = list[i]
                val cur = bal[a.id] ?: 0L
                val equityId = store.openingEquityId() ?: run {
                    toast(act, L.t("opening_no_equity")); return@items
                }
                AmountPad.show(
                    act, c, store.currency, L.t("opening_balance"), cur,
                    hint = accountLabel(a) + " · " +
                        String.format(L.t("opening_current"), moneyText(cur, store.currency)) +
                        "\n" + L.t(if (a.isCreditCard) "opening_hint_credit_card" else "opening_hint"),
                    allowZero = true, allowNegative = true
                ) { minor, _ ->
                    val delta = minor - cur
                    if (delta == 0L) {
                        toast(act, L.t("opening_no_change"))
                    } else {
                        val e = Ledger.opening(today(), a.id, a.ledgerType, delta, equityId, L.t("opening_balance"))
                        if (e != null && Ledger.validate(e, store.accountMap()) == null) {
                            store.addEntry(e)
                            onDone()
                        } else {
                            toast(act, L.t("invalid_amount"))
                        }
                    }
                }
            }
            .negative(L.t("cancel"))
            .show()
    }

    // ---------------------------------------------------------------- 小工具

    private fun findAccount(accounts: Collection<Account>, names: List<String>, type: AccType): Account? =
        accounts.firstOrNull { it.leaf && !it.archived && it.type == type && it.name in names }

    private fun today(): String = LocalDate.now().toString()

    private fun toast(act: Activity, msg: String) {
        Toast.makeText(act, msg, Toast.LENGTH_SHORT).show()
    }

    private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
}
