package dev.m.coinbook

import android.app.Activity
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import java.time.LocalDate

/**
 * 周期记账页（v1 只做「每月同一日」的补记）。
 *
 * 规则本身就是一张表：科目 + 账户 + 金额 + 每月几号 + 期数（0 = 永久）。
 * 到期补记在 App 启动时由 [Store.postDueRules] 完成，这里只负责看与增删改状态。
 */
class RecurringPage(
    private val act: Activity,
    private val c: Colors,
    private val store: Store,
    private val onReload: () -> Unit
) {
    private val ctx = act as android.content.Context

    private fun dp(v: Float): Int = ctx.dp(v)

    private fun money(minor: Long): String = moneyText(minor, store.currency)

    fun build(): View {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(112f), dp(16f), dp(140f))
        }
        val sv = ScrollView(ctx).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(col, ViewGroup.LayoutParams(MATCH, WRAP))
        }

        val rules = store.rules()
        val accs = store.accountMap()

        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainer, Shape.L)
            setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
        }
        if (rules.isEmpty()) {
            box.addView(
                ctx.txt(L.t("recurring_empty"), 13f, c.onSurfaceVariant).apply {
                    setPadding(dp(8f), dp(16f), dp(8f), dp(16f))
                }
            )
        }
        for (r in rules) box.addView(row(r, accs))
        box.addView(
            ctx.txt("+ " + L.t("add"), 14f, c.primary, true).apply {
                setPadding(dp(6f), dp(14f), dp(6f), dp(14f))
                isClickable = true
                setOnClickListener { askNewRule() }
            }, LinearLayout.LayoutParams(MATCH, WRAP)
        )
        col.addView(box, LinearLayout.LayoutParams(MATCH, WRAP))

        col.addView(
            ctx.txt(L.t("recurring_hint"), 12.5f, c.onSurfaceVariant).apply {
                setPadding(dp(8f), dp(14f), dp(8f), 0)
            }
        )
        return sv
    }

    private fun row(r: RecurringRule, accs: Map<Long, Account>): LinearLayout {
        val line = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ctx.rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
            setPadding(dp(6f), dp(10f), dp(6f), dp(10f))
            isClickable = true
            setOnClickListener { menu(r) }
        }
        val mid = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, dp(8f), 0)
        }
        mid.addView(ctx.txt(r.name, 14f, if (r.active) c.onSurface else c.onSurfaceVariant, true))
        val cat = accs[r.categoryId]?.name ?: "—"
        val when2 = L.t("recurring_monthly") + " " + r.dayOfMonth + " " + L.t("day") + " · " + cat
        val progress = if (r.totalCount > 0) {
            " · " + r.doneCount + "/" + r.totalCount
        } else {
            " · " + L.t("recurring_forever")
        }
        mid.addView(ctx.txt(when2 + progress, 12.5f, c.onSurfaceVariant))
        line.addView(mid, LinearLayout.LayoutParams(0, WRAP, 1f))
        line.addView(ctx.txt(money(r.amountMinor), 14f, c.onSurface, true))
        return line
    }

    private fun menu(r: RecurringRule) {
        val items = listOf(
            if (r.active) L.t("pause") else L.t("resume"),
            L.t("delete")
        )
        MdDialog(act, c)
            .title(r.name)
            .items(items, -1) { i ->
                when (i) {
                    0 -> {
                        store.setRuleActive(r.id, !r.active)
                        onReload()
                    }
                    else -> MdDialog(act, c)
                        .title(L.t("delete_q"))
                        .negative(L.t("cancel"))
                        .positive(L.t("delete"), c.error) {
                            store.deleteRule(r.id)
                            onReload()
                        }
                        .show()
                }
            }
            .negative(L.t("cancel"))
            .show()
    }

    // ---------------------------------------------------------------- 新增

    private fun askNewRule() {
        val inputs = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        val name = field(L.t("recurring_name"), "")
        val amount = field(L.t("amount"), "", numeric = true)
        val day = field("", "1", numeric = true)
        val count = field("", "0", numeric = true)
        inputs.addView(name, LinearLayout.LayoutParams(MATCH, dp(52f)))
        inputs.addView(amount, LinearLayout.LayoutParams(MATCH, dp(52f)))
        // 数字框填了值以后 hint 就没了，所以给「每月几号 / 期数」加显式标签
        inputs.addView(labeled(L.t("recurring_day"), day))
        inputs.addView(labeled(L.t("recurring_count"), count))

        val expenses = store.accounts().filter { it.leaf && (it.type == AccType.EXPENSE || it.type == AccType.INCOME) }
        val balances = store.accounts().filter { it.leaf && it.isBalanceSide && !it.archived }
        var catId = expenses.firstOrNull()?.id ?: 0L
        var accId = balances.firstOrNull()?.id ?: 0L
        val catLabel = ctx.txt("", 13.5f, c.onSurface)
        val accLabel = ctx.txt("", 13.5f, c.onSurface)
        fun refresh() {
            catLabel.text = store.accountMap()[catId]?.name ?: "—"
            accLabel.text = store.accountMap()[accId]?.name ?: "—"
        }
        refresh()
        inputs.addView(
            pickerRow(L.t("category"), catLabel, expenses.map { it.name }) { i ->
                catId = expenses[i].id
                refresh()
            }
        )
        inputs.addView(
            pickerRow(L.t("account"), accLabel, balances.map { it.name }) { i ->
                accId = balances[i].id
                refresh()
            }
        )

        MdDialog(act, c)
            .title(L.t("recurring"))
            .body(L.t("recurring_form_hint"))
            .content(inputs)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                val minor = Math.round((amount.text.toString().trim().toDoubleOrNull() ?: 0.0) * 100.0)
                val dayOfMonth = day.text.toString().trim().toIntOrNull()?.coerceIn(1, 28) ?: 1
                val total = count.text.toString().trim().toIntOrNull() ?: 0
                // 名称为空就用科目名，少一个必填项
                val title = name.text.toString().trim()
                    .ifEmpty { store.accountMap()[catId]?.name ?: L.t("recurring") }
                if (minor > 0L && catId != 0L && accId != 0L) {
                    val first = Recurring.firstDue(LocalDate.now(), dayOfMonth)
                    store.addRule(
                        RecurringRule(
                            name = title,
                            categoryId = catId,
                            accountId = accId,
                            amountMinor = minor,
                            memo = title,
                            dayOfMonth = dayOfMonth,
                            totalCount = if (total > 0) total else 0,
                            nextDate = first.toString()
                        )
                    )
                    onReload()
                }
            }
            .show()
    }

    /** 一行「标签 + 当前值」，点了弹出 picker。 */
    private fun pickerRow(
        label: String,
        valueView: android.widget.TextView,
        options: List<String>,
        onPick: (Int) -> Unit
    ): LinearLayout {
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), dp(10f), dp(4f), dp(10f))
            isClickable = true
            background = ctx.rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
            setOnClickListener {
                MdDialog(act, c)
                    .title(label)
                    .items(options, -1) { i -> onPick(i) }
                    .negative(L.t("cancel"))
                    .show()
            }
        }
        r.addView(ctx.txt(label, 13.5f, c.onSurfaceVariant), LinearLayout.LayoutParams(0, WRAP, 1f))
        r.addView(valueView)
        return r
    }

    /** 小标签 + 输入框（数字框必填默认值，光靠 hint 看不出填的是什么）。 */
    private fun labeled(label: String, fieldView: EditText): LinearLayout {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6f), 0, 0)
        }
        box.addView(
            ctx.txt(label, 12f, c.onSurfaceVariant).apply { setPadding(dp(2f), 0, 0, dp(2f)) }
        )
        box.addView(fieldView, LinearLayout.LayoutParams(MATCH, dp(48f)))
        return box
    }

    private fun field(hint: String, initial: String, numeric: Boolean = false): EditText =
        EditText(ctx).apply {
            setText(initial)
            this.hint = hint
            inputType = if (numeric) {
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            } else {
                InputType.TYPE_CLASS_TEXT
            }
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Font.of(ctx, 400)
            setTextColor(c.onSurface)
            setHintTextColor(withAlpha(c.onSurfaceVariant, 0.6f))
            background = ctx.outlinedFieldBg(0x00000000, c.outline)
            setPadding(dp(16f), 0, dp(16f), 0)
            includeFontPadding = false
            setSingleLine(true)
        }
}
