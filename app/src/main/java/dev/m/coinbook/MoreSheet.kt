package dev.m.coinbook

import android.app.Activity
import android.content.Context
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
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
 * 与 AmountPad / FilterSheet 一样挂在 Activity content 上，返回键由 MainActivity 先收。
 */
object MoreSheet {

    private var current: View? = null

    /** 借入款/借出款的别名：自己建的、内置的、以及 Sprouts 导入自动建的（`Lend`）都认。 */
    private val BORROW_NAMES = listOf("借入款", "Loan", "借入金", "Money borrowed", "Pecunia mutuata")
    private val LEND_NAMES = listOf("借出款", "Lend", "Money lent out", "貸付金", "Pecunia credita")

    fun isShowing(): Boolean = current != null

    fun dismiss() {
        val v = current ?: return
        current = null
        val parent = v.parent as? ViewGroup ?: return
        val panel = (v as? ViewGroup)?.getChildAt(1)
        if (panel == null) {
            parent.removeView(v)
            return
        }
        val h = if (panel.height > 0) panel.height else panel.measuredHeight
        val scrim = (v as ViewGroup).getChildAt(0)
        // 面板从当前位移（可能是拖到一半）直接滑到屏幕外；只淡出遮罩，别整层一起淡
        panel.animate().translationY(h.toFloat())
            .setDuration(MotionSpec.stateMs(panel.context))
            .setInterpolator(MotionSpec.exit)
            .withEndAction { parent.removeView(v) }
            .start()
        scrim.animate().alpha(0f).setDuration(MotionSpec.stateMs(panel.context)).start()
    }

    fun show(act: Activity, c: Colors, store: Store, onDone: () -> Unit) {
        dismiss()
        val ctx: Context = act
        val acc = store.accountMap()
        val bal = store.balances()
        val owe = findAccount(acc.values, BORROW_NAMES, AccType.LIABILITY)?.let { bal[it.id] ?: 0L } ?: 0L
        val recv = findAccount(acc.values, LEND_NAMES, AccType.ASSET)?.let { bal[it.id] ?: 0L } ?: 0L
        fun money(minor: Long) = moneyText(minor, store.currency)

        val overlay = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(MATCH, MATCH)
        }
        val scrim = View(ctx).apply {
            setBackgroundColor(0x66000000)
            isClickable = true
            setOnClickListener { dismiss() }
        }
        overlay.addView(scrim, LinearLayout.LayoutParams(MATCH, 0, 1f))

        val panel = SheetPanel(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBgCorners(c.surfaceContainerLow, floatArrayOf(28f, 28f, 0f, 0f))
        }
        overlay.addView(panel, LinearLayout.LayoutParams(MATCH, WRAP))

        panel.addView(
            View(ctx).apply {
                background = ctx.roundBg(withAlpha(c.onSurfaceVariant, 0.4f), Shape.FULL)
            },
            LinearLayout.LayoutParams(ctx.dp(Size.sheetHandleW), ctx.dp(Size.sheetHandleH)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = ctx.dp(Space.m)
            }
        )
        panel.addView(
            ctx.txt(L.t("more_title"), TypeRole.TitleLarge.size, c.onSurface),
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                leftMargin = ctx.dp(Space.xl); rightMargin = ctx.dp(Space.xl); topMargin = ctx.dp(Space.l)
            }
        )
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
                ctx.dp(Space.s), ctx.dp(Space.s), ctx.dp(Space.s), ctx.dp(Space.xl) + navInset
            )
        }
        panel.addView(rows, LinearLayout.LayoutParams(MATCH, WRAP))

        with(Components) {
            rows.addView(ctx.m3ListItem(
                L.t("transfer"), L.t("more_transfer_hint"), c.onSurface, c.onSurfaceVariant, c
            ) { dismiss(); transferFlow(act, c, store, onDone) })
            rows.addView(ctx.m3ListItem(
                L.t("more_contacts"),
                String.format(L.t("more_contacts_hint"), money(owe), money(recv)),
                c.onSurface, c.onSurfaceVariant, c
            ) { dismiss(); contactFlow(act, c, store, onDone) })
            rows.addView(ctx.m3ListItem(
                L.t("more_reimb"), L.t("more_reimb_hint"), c.onSurface, c.onSurfaceVariant, c
            ) { dismiss(); reimburseFlow(act, c, store, onDone) })
            rows.addView(ctx.m3ListItem(
                L.t("opening_balance"), L.t("more_opening_hint"), c.onSurface, c.onSurfaceVariant, c
            ) { dismiss(); openingFlow(act, c, store, onDone) })
        }

        val root = MdDialog.hostFor(act) ?: act.findViewById<ViewGroup>(android.R.id.content)

        // 先量一遍再放进去：第一帧就画在屏幕下方，避免「先闪在最终位置、再掉下去重滑」
        val wpx = act.resources.displayMetrics.widthPixels
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(wpx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        panel.translationY = panel.measuredHeight.toFloat()
        scrim.alpha = 0f

        // 跟手：往下拖时面板跟手、遮罩变淡；松手按位移决定关闭还是弹回
        panel.onDrag = { dy ->
            val h = panel.measuredHeight.coerceAtLeast(1)
            scrim.alpha = (1f - (dy / h)).coerceIn(0f, 1f)
        }
        panel.onRelease = { dy ->
            if (dy > panel.measuredHeight * 0.3f) {
                dismiss()
            } else {
                panel.animate().translationY(0f)
                    .setDuration(MotionSpec.stateMs(act))
                    .setInterpolator(MotionSpec.enter).start()
                scrim.animate().alpha(1f).setDuration(MotionSpec.stateMs(act)).start()
            }
        }

        root.addView(overlay)
        current = overlay

        panel.animate().translationY(0f)
            .setDuration(MotionSpec.pageInMs(act))
            .setInterpolator(MotionSpec.enter).start()
        scrim.animate().alpha(1f).setDuration(MotionSpec.stateMs(act)).start()
    }

    /**
     * 可下拉关闭的面板：只在**竖向滑动超过 touchSlop** 时接管手势，
     * 单击仍然交给子项（m3ListItem 的 ripple 与 onClick 不受影响）。
     */
    private class SheetPanel(ctx: Context) : LinearLayout(ctx) {

        var onDrag: ((Float) -> Unit)? = null
        var onRelease: ((Float) -> Unit)? = null

        private var downY = 0f
        private var dragging = false
        private val slop = ViewConfiguration.get(ctx).scaledTouchSlop

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = ev.rawY
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && ev.rawY - downY > slop) dragging = true
                }
            }
            return dragging
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    val dy = (ev.rawY - downY).coerceAtLeast(0f)
                    translationY = dy
                    onDrag?.invoke(dy)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    onRelease?.invoke(translationY)
                }
            }
            return true
        }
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
                        "\n" + L.t("opening_hint"),
                    allowZero = true, allowNegative = true
                ) { minor, _ ->
                    val delta = minor - cur
                    if (delta == 0L) {
                        toast(act, L.t("opening_no_change"))
                    } else {
                        val e = Ledger.opening(today(), a.id, a.type, delta, equityId, L.t("opening_balance"))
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
