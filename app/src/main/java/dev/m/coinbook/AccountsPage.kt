package dev.m.coinbook

import android.app.Activity
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

/**
 * 账户与科目管理页。
 *
 * 独立成文件（而不是继续塞进 MainActivity）：科目与账户共用一张 `accounts` 表、
 * 五类 type，但**呈现层是两组独立的树**——支出/收入叫「科目」，资产/负债/权益叫「账户」。
 *
 * 规则：有分录引用时不允许物理删除，只能归档；归档后仍可用于历史查询。
 */
class AccountsPage(
    private val act: Activity,
    private val c: Colors,
    private val store: Store,
    private val onReload: () -> Unit,
    /** 转账已选的转出账户；页面每次重建都换实例，所以状态由外部持有。 */
    private val pendingFrom: Long? = null,
    private val onPendingFrom: (Long?) -> Unit = {}
) {
    private val ctx = act as android.content.Context

    private fun dp(v: Float): Int = ctx.dp(v)

    fun build(): View {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            // 顶部留出 AppBar 的高度（112dp = AB_COMPACT），否则首行会被标题栏压住
            setPadding(dp(16f), dp(112f), dp(16f), dp(140f))
        }
        val sv = ScrollView(ctx).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(col, ViewGroup.LayoutParams(MATCH, WRAP))
        }

        val accs = store.accounts()
        val balances = store.balances()

        pendingFrom?.let { id -> accs.firstOrNull { it.id == id }?.let { banner(col, it) } }

        section(col, ctx.txt(L.t("subjects"), 16f, c.onSurface, true))
        card(col, accs.filter { it.type == AccType.EXPENSE || it.type == AccType.INCOME },
            listOf(AccType.EXPENSE, AccType.INCOME), balances)
        section(col, ctx.txt(L.t("accounts"), 16f, c.onSurface, true))
        card(col, accs.filter { it.isBalanceSide },
            listOf(AccType.ASSET, AccType.LIABILITY), balances)
        return sv
    }

    private fun section(parent: LinearLayout, title: View) {
        parent.addView(title, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = dp(if (parent.childCount == 0) 0f else 20f)
            bottomMargin = dp(6f)
        })
    }

    private fun card(
        parent: LinearLayout,
        rows: List<Account>,
        addTypes: List<AccType>,
        balances: Map<Long, Long>
    ) {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainer, Shape.L)
            setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
        }
        for (a in rows) box.addView(row(a, balances))
        box.addView(
            ctx.txt("+ " + L.t("add"), 14f, c.primary, true).apply {
                setPadding(dp(6f), dp(14f), dp(6f), dp(14f))
                isClickable = true
                setOnClickListener { askNewType(addTypes) }
            }, LinearLayout.LayoutParams(MATCH, WRAP)
        )
        parent.addView(box, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    private fun row(a: Account, balances: Map<Long, Long>): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ctx.rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
            setPadding(dp(6f), dp(12f), dp(6f), dp(12f))
            isClickable = true
            setOnClickListener { onAccountTap(a) }
        }
        val indent = if (a.parentId != null) dp(10f) else 0
        row.addView(
            ctx.txt(if (a.isGroup) a.name + " ·" else a.name, 14f,
                if (a.archived) c.onSurfaceVariant else c.onSurface),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = indent }
        )
        when {
            a.archived -> row.addView(ctx.txt(L.t("archived"), 12f, c.onSurfaceVariant))
            a.isBalanceSide -> {
                val v = (balances[a.id] ?: 0L) / 100.0
                row.addView(ctx.txt(money(v), 13f, c.onSurfaceVariant))
            }
        }
        return row
    }

    private fun money(v: Double): String {
        val cur = store.currency
        val neg = v < 0
        val s = String.format(java.util.Locale.US, "%,.2f", Math.abs(v))
        return (if (neg) "-" else "") + cur + s
    }

    private fun toast(msg: String) =
        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

    private fun menu(a: Account) {
        val items = arrayListOf<String>()
        if (a.isBalanceSide && a.leaf && !a.archived) items.add(L.t("transfer_to"))
        items.add(L.t("rename"))
        items.add(if (a.archived) L.t("restore") else L.t("archive"))
        MdDialog(act, c)
            .title(a.name)
            .items(items, -1) { i ->
                val offset = if (items.size == 3) 1 else 0
                when {
                    offset == 1 && i == 0 -> {
                        onPendingFrom(a.id)
                        reload()
                    }
                    i == offset -> askRename(a)
                    else -> {
                        store.db.setArchived(a.id, !a.archived)
                        reload()
                    }
                }
            }
            .negative(L.t("cancel"))
            .show()
    }

    /**
     * 转账：先点「转账到…」记下转出账户，再点另一个资产/负债账户作为转入，
     * 然后输金额。两步点击，避免嵌套对话框。
     */
    private fun onAccountTap(a: Account) {
        val from = pendingFrom
        if (from == null) {
            menu(a)
            return
        }
        if (from == a.id) {
            // 再点转出账户本身 = 取消
            onPendingFrom(null)
            reload()
            return
        }
        if (!a.isBalanceSide || a.isGroup || a.archived) {
            // 不能作为转入账户：照常出菜单，转出状态留着（与提示条保持一致）
            menu(a)
            return
        }
        askTransferAmount(from, a.id)
    }

    private fun askTransferAmount(fromId: Long, toId: Long) {
        val acc = store.accountMap()
        val from = acc[fromId] ?: return
        val to = acc[toId] ?: return
        val input = EditText(ctx).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Font.of(ctx, 500)
            setTextColor(c.onSurface)
            setHintTextColor(withAlpha(c.onSurfaceVariant, 0.6f))
            hint = "0.00"
            background = ctx.outlinedFieldBg(0x00000000, c.outline)
            minHeight = dp(56f)
            setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
            includeFontPadding = false
            setSingleLine(true)
        }
        MdDialog(act, c)
            .title(L.t("transfer"))
            .body(from.name + " → " + to.name)
            .content(input)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                val minor = Math.round((input.text.toString().trim().toDoubleOrNull() ?: 0.0) * 100.0)
                val e = if (minor > 0L) {
                    Ledger.transfer(java.time.LocalDate.now().toString(), minor, from, to)
                } else {
                    null
                }
                if (e != null && Ledger.validate(e, acc) == null) {
                    store.addEntry(e)
                } else {
                    // 金额无效或凭证不合法：说清楚，别静默吞掉
                    toast(L.t("invalid_amount"))
                }
                onPendingFrom(null)
                reload()
            }
            .show()
    }

    private fun askRename(a: Account) {
        val input = input(a.name)
        MdDialog(act, c)
            .title(L.t("rename"))
            .content(input)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                val v = input.text.toString().trim()
                if (v.isNotEmpty()) {
                    store.db.renameAccount(a.id, v)
                    reload()
                }
            }
            .show()
    }

    private fun askNewType(types: List<AccType>) {
        val labels = types.map { typeName(it) }
        MdDialog(act, c)
            .title(L.t("add"))
            .items(labels, -1) { i -> askNewName(types[i]) }
            .negative(L.t("cancel"))
            .show()
    }

    private fun askNewName(type: AccType) {
        val input = input("")
        MdDialog(act, c)
            .title(typeName(type))
            .content(input)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                val v = input.text.toString().trim()
                if (v.isNotEmpty()) {
                    store.db.insertAccount(v, type, null)
                    reload()
                }
            }
            .show()
    }

    private fun typeName(t: AccType): String = when (t) {
        AccType.EXPENSE -> L.t("expense")
        AccType.INCOME -> L.t("income")
        AccType.ASSET -> L.t("asset")
        AccType.LIABILITY -> L.t("liability")
        AccType.EQUITY -> L.t("equity")
    }

    private fun input(initial: String): EditText = EditText(ctx).apply {
        setText(initial)
        inputType = InputType.TYPE_CLASS_TEXT
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f)
        typeface = Font.of(ctx, 400)
        setTextColor(c.onSurface)
        background = ctx.outlinedFieldBg(0x00000000, c.outline)
        minHeight = dp(56f)
        setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
        includeFontPadding = false
        setSingleLine(true)
        setSelection(text.length)
    }

    /** 转账第一步的提示条：显示转出账户，等待第二次点击选定转入账户。 */
    private fun banner(parent: LinearLayout, from: Account) {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ctx.roundBg(c.secondaryContainer, Shape.L)
            setPadding(dp(14f), dp(6f), dp(6f), dp(6f))
        }
        row.addView(
            ctx.txt(String.format(L.t("transfer_from"), from.name), 13f, c.onSecondaryContainer),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        row.addView(
            ctx.txt(L.t("cancel"), 13f, c.onSecondaryContainer, true).apply {
                setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
                background = ctx.rippleBg(
                    0x00000000, Shape.FULL,
                    withAlpha(c.onSecondaryContainer, StateLayer.PRESSED)
                )
                isClickable = true
                setOnClickListener {
                    onPendingFrom(null)
                    onReload()
                }
            }
        )
        parent.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    /** 改动后重建整页（管理页数据量小，重建比局部刷新安全）。 */
    private fun reload() = onReload()
}
