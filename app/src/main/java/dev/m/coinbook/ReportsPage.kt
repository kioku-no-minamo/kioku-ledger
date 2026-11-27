package dev.m.coinbook

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView

/**
 * 报表页：净资产 / 试算平衡 / 会计等式 / 账户余额。
 *
 * 只读——所有数字都来自 [Ledger] 的聚合，这一页同时也是「账本体检」：
 * 试算平衡（借方合计 = 贷方合计）与会计等式（资产 − 负债 = 权益 + 收支结余）
 * 任意一条不成立，就说明库里的数据坏了，不是显示问题。
 *
 * 金额一律按「自身正常方向为正」读：负债为正 = 欠钱，权益为正 = 期初投入。
 */
class ReportsPage(
    private val act: Activity,
    private val c: Colors,
    private val store: Store
) {
    private val ctx = act as android.content.Context

    private fun dp(v: Float): Int = ctx.dp(v)

    private fun money(minor: Long): String {
        val neg = minor < 0
        val s = String.format(java.util.Locale.US, "%,.2f", Math.abs(minor) / 100.0)
        return (if (neg) "-" else "") + store.currency + s
    }

    fun build(): View {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            // 与账户页一致：顶部让出 112dp 的 AppBar，底部让出 FAB 与导航
            setPadding(dp(16f), dp(112f), dp(16f), dp(140f))
        }
        val sv = ScrollView(ctx).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(col, ViewGroup.LayoutParams(MATCH, WRAP))
        }

        val accs = store.accounts()
        val entries = store.visibleEntries()
        val bal = store.balances()

        val assets = Ledger.typeTotal(accs, bal, AccType.ASSET)
        val liabilities = Ledger.typeTotal(accs, bal, AccType.LIABILITY)
        val equity = Ledger.typeTotal(accs, bal, AccType.EQUITY)
        val income = Ledger.typeTotal(accs, bal, AccType.INCOME)
        val expense = Ledger.typeTotal(accs, bal, AccType.EXPENSE)
        val net = assets - liabilities
        val surplus = income - expense
        val (debit, credit) = Ledger.trialBalance(accs, entries)

        // Hero：净资产。这一版没有资产负债表，净资产就是整本的结论。
        val hero = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.primaryContainer, Shape.XL)
            setPadding(dp(24f), dp(22f), dp(24f), dp(22f))
        }
        hero.addView(ctx.txt(L.t("net_assets"), 14f, withAlpha(c.onPrimaryContainer, 0.78f), true))
        hero.addView(
            ctx.txt(money(net), 40f, c.onPrimaryContainer, heavy = true)
                .apply { setPadding(0, dp(6f), 0, 0) }
        )
        hero.addView(
            ctx.txt(L.t("report_formula"), 12.5f, withAlpha(c.onPrimaryContainer, 0.7f))
                .apply { setPadding(0, dp(6f), 0, 0) }
        )
        col.addView(hero, LinearLayout.LayoutParams(MATCH, WRAP))

        // 试算平衡：核对「每一笔都借贷相等」这条不变式
        section(col, L.t("report_trial"))
        val trial = card(col)
        row(trial, L.t("report_debit"), money(debit))
        row(trial, L.t("report_credit"), money(credit))
        row(trial, L.t("report_diff"), money(debit - credit), strong = true)
        divider(trial)
        status(trial, L.t(if (debit == credit) "report_balanced" else "report_unbalanced"), debit == credit)

        // 会计等式：资产 − 负债 = 权益 + 收支结余
        section(col, L.t("report_equation"))
        val eq = card(col)
        row(eq, L.t("report_assets"), money(assets))
        row(eq, L.t("report_liabilities"), money(liabilities))
        divider(eq)
        row(eq, L.t("report_income"), money(income))
        row(eq, L.t("report_expense"), money(expense))
        row(eq, L.t("report_surplus"), money(surplus), strong = true)
        divider(eq)
        row(eq, L.t("report_equity"), money(equity))
        row(eq, L.t("net_assets"), money(net), strong = true)
        status(eq, L.t(if (net == equity + surplus) "report_ok" else "report_bad"), net == equity + surplus)

        // 账户余额：按类型分组，组头带小计（含权益——账户页不显示它）
        section(col, L.t("report_accounts"))
        val list = card(col)
        for (type in listOf(AccType.ASSET, AccType.LIABILITY, AccType.EQUITY)) {
            val leaves = accs.filter { it.leaf && it.type == type }
            if (leaves.isEmpty()) continue
            header(list, typeName(type), money(Ledger.typeTotal(accs, bal, type)))
            for (a in leaves) row(list, a.name, money(bal[a.id] ?: 0L))
        }
        return sv
    }

    // ---------------------------------------------------------------- 组件

    private fun section(parent: LinearLayout, title: String) {
        parent.addView(
            ctx.txt(title, 16f, c.onSurface, true),
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = dp(20f)
                bottomMargin = dp(6f)
            }
        )
    }

    private fun card(parent: LinearLayout): LinearLayout {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainer, Shape.L)
            setPadding(dp(16f), dp(10f), dp(16f), dp(10f))
        }
        parent.addView(box, LinearLayout.LayoutParams(MATCH, WRAP))
        return box
    }

    private fun header(parent: LinearLayout, label: String, value: String) {
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(14f), 0, dp(2f))
        }
        r.addView(ctx.txt(label, 12f, c.onSurfaceVariant, true), LinearLayout.LayoutParams(0, WRAP, 1f))
        r.addView(ctx.txt(value, 12f, c.onSurfaceVariant, true), LinearLayout.LayoutParams(WRAP, WRAP))
        parent.addView(r, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    private fun row(parent: LinearLayout, label: String, value: String, strong: Boolean = false) {
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10f), 0, dp(10f))
        }
        r.addView(
            ctx.txt(label, 13.5f, if (strong) c.onSurface else c.onSurfaceVariant, strong),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        r.addView(ctx.txt(value, 13.5f, c.onSurface, true), LinearLayout.LayoutParams(WRAP, WRAP))
        parent.addView(r, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    private fun divider(parent: LinearLayout) {
        parent.addView(
            View(ctx).apply { setBackgroundColor(withAlpha(c.outlineVariant, 0.6f)) },
            LinearLayout.LayoutParams(MATCH, dp(1f)).apply {
                topMargin = dp(4f)
                bottomMargin = dp(4f)
            }
        )
    }

    /** 校验结果行：图标 + 文字，失败用 error 色（不靠感叹号或 emoji）。 */
    private fun status(parent: LinearLayout, text: String, ok: Boolean) {
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8f), 0, dp(6f))
        }
        val icon = ImageView(ctx).apply {
            setImageResource(if (ok) R.drawable.ic_check else R.drawable.ui_error)
            setColorFilter(if (ok) c.primary else c.error)
        }
        r.addView(icon, LinearLayout.LayoutParams(dp(18f), dp(18f)).apply { rightMargin = dp(8f) })
        r.addView(ctx.txt(text, 13f, if (ok) c.onSurfaceVariant else c.error, true))
        parent.addView(r, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    private fun typeName(t: AccType): String = when (t) {
        AccType.EXPENSE -> L.t("expense")
        AccType.INCOME -> L.t("income")
        AccType.ASSET -> L.t("asset")
        AccType.LIABILITY -> L.t("liability")
        AccType.EQUITY -> L.t("equity")
    }
}
