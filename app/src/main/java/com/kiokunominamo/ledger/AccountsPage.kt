package com.kiokunominamo.ledger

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

    fun build(inPane: Boolean = false, paneWidthPx: Int = 0): View {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            // 顶部留出 AppBar 的高度（112dp = AB_COMPACT），否则首行会被标题栏压住
            setPadding(
                dp(Space.page),
                if (inPane) dp(Space.m) else ctx.pageTopInsetPx(),
                dp(Space.page),
                if (inPane) dp(Space.xl) else ctx.pageBottomInsetPx()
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

        val accs = store.accounts()
        val balances = store.balancesOrig()

        pendingFrom?.let { id -> accs.firstOrNull { it.id == id }?.let { banner(col, it) } }

        // 科目 / 账户各占一列：按内容实际宽度判断（面板里用面板宽，
        // 整页时用 contentWidthPx）。两列太窄（<520dp）就退回单列。
        val available = if (inPane && paneWidthPx > 0) paneWidthPx else ctx.contentWidthPx()
        val twoCol = available - 2 * dp(Space.page) >= dp(Adaptive.accountsTwoColMinDp)
        // 分组行固定在前，其后是可见科目（按自定义顺序），最后是已隐藏科目。
        val subjectList = CategoryOrder.display(accs)
        val accountList = accs.filter { it.isBalanceSide }
        if (twoCol) {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            val left = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            val right = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            section(left, ctx.txt(L.t("subjects"), TypeRole.BodyLarge.size, c.onSurface, true))
            subjectHint(left)
            card(left, subjectList, listOf(AccType.EXPENSE, AccType.INCOME), balances)
            section(right, ctx.txt(L.t("accounts"), TypeRole.BodyLarge.size, c.onSurface, true))
            card(right, accountList, listOf(AccType.ASSET, AccType.LIABILITY), balances)
            row.addView(left, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                rightMargin = dp(Space.l)
            })
            row.addView(right, LinearLayout.LayoutParams(0, WRAP, 1f))
            col.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = dp(if (col.childCount == 0) 0f else 20f)
            })
        } else {
            section(col, ctx.txt(L.t("subjects"), TypeRole.BodyLarge.size, c.onSurface, true))
            subjectHint(col)
            card(col, subjectList, listOf(AccType.EXPENSE, AccType.INCOME), balances)
            section(col, ctx.txt(L.t("accounts"), TypeRole.BodyLarge.size, c.onSurface, true))
            card(col, accountList, listOf(AccType.ASSET, AccType.LIABILITY), balances)
        }

        // 维度：项目 / 商户。只在凭证的科目腿上引用，不参与余额
        section(col, ctx.txt(L.t("dimensions"), TypeRole.BodyLarge.size, c.onSurface, true))
        dimCard(
            col, L.t("project"),
            store.allProjects().map { DimRow(it.id, it.name, it.archived) }, isProject = true
        )
        dimCard(
            col, L.t("merchant"),
            store.allMerchants().map { DimRow(it.id, it.name, it.archived) }, isProject = false
        )

        // 标签：挂在凭证上（不是分录），可改名、可删除（删除会从所有凭证上摘掉）
        section(col, ctx.txt(L.t("tags"), TypeRole.BodyLarge.size, c.onSurface, true))
        tagCard(col)
        return sv
    }

    /** 标签管理卡片：名字 + 用量，点开改名 / 删除。 */
    private fun tagCard(parent: LinearLayout) {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainer, Shape.L)
            setPadding(dp(Space.s), dp(Space.xs), dp(Space.s), dp(Space.xs))
        }
        val tags = store.tags()
        val usage = store.tagUsage()
        if (tags.isEmpty()) {
            box.addView(
                ctx.txt(L.t("tags_empty"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                    setPadding(dp(Space.s), dp(Space.m), dp(Space.s), dp(Space.m))
                }
            )
        }
        for (t in tags) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = ctx.rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
                setPadding(dp(Space.s), dp(Space.m), dp(Space.s), dp(Space.m))
                isClickable = true
                setOnClickListener { tagMenu(t, usage[t.id] ?: 0) }
            }
            row.addView(
                ctx.txt("#" + t.name, TypeRole.BodyMedium.size, c.onSurface),
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            row.addView(
                ctx.txt(String.format(L.t("tag_count"), usage[t.id] ?: 0), 12f, c.onSurfaceVariant)
            )
            box.addView(row)
        }
        box.addView(
            ctx.txt("+ " + L.t("tag_new_short"), TypeRole.BodyMedium.size, c.primary, true).apply {
                setPadding(dp(Space.s), dp(Space.m), dp(Space.s), dp(Space.m))
                isClickable = true
                setOnClickListener { askTagName("", null) }
            }, LinearLayout.LayoutParams(MATCH, WRAP)
        )
        parent.addView(box, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) })
    }

    private fun tagMenu(t: Tag, used: Int) {
        MdDialog(act, c)
            .title("#" + t.name)
            .items(listOf(L.t("rename"), L.t("delete")), -1) { i ->
                if (i == 0) {
                    askTagName(t.name, t.id)
                } else {
                    MdDialog(act, c)
                        .title(L.t("delete"))
                        .body(String.format(L.t("tag_delete_q"), t.name, used))
                        .negative(L.t("cancel"))
                        .positive(L.t("delete"), c.error) {
                            store.deleteTag(t.id)
                            reload()
                        }
                        .show()
                }
            }
            .negative(L.t("cancel"))
            .show()
    }

    /** 新增（id 为空）与重命名标签共用。 */
    private fun askTagName(initial: String, id: Long?) {
        val field = input(initial)
        MdDialog(act, c)
            .title(L.t("tags"))
            .content(field)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                val v = field.text.toString().trim().trimStart('#')
                if (v.isNotEmpty()) {
                    if (id == null) store.tagOf(v) else store.renameTag(id, v)
                    reload()
                }
            }
            .show()
    }

    /** 维度行（项目/商户共用）。 */
    private class DimRow(val id: Long, val name: String, val archived: Boolean)

    private fun dimCard(parent: LinearLayout, title: String, rows: List<DimRow>, isProject: Boolean) {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainer, Shape.L)
            setPadding(dp(Space.s), dp(Space.xs), dp(Space.s), dp(Space.xs))
        }
        // M3 区块标题（titleSmall / onSurfaceVariant）
        box.addView(
            with(Components) { ctx.m3SectionHeader(title, "", c) }.apply {
                setPadding(dp(Space.s), dp(Space.m), dp(Space.s), dp(Space.xxs))
            }
        )
        for (r in rows) box.addView(dimRow(r, isProject))
        box.addView(
            ctx.txt("+ " + L.t("add"), TypeRole.BodyMedium.size, c.primary, true).apply {
                setPadding(dp(Space.s), dp(Space.m), dp(Space.s), dp(Space.m))
                isClickable = true
                setOnClickListener { askDimName("", isProject, null) }
            }, LinearLayout.LayoutParams(MATCH, WRAP)
        )
        parent.addView(box, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) })
    }

    private fun dimRow(r: DimRow, isProject: Boolean): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ctx.rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
            setPadding(dp(Space.s), dp(Space.m), dp(Space.s), dp(Space.m))
            isClickable = true
            setOnClickListener { dimMenu(r, isProject) }
        }
        row.addView(
            ctx.txt(r.name, TypeRole.BodyMedium.size, if (r.archived) c.onSurfaceVariant else c.onSurface),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        if (r.archived) row.addView(ctx.txt(L.t("archived"), TypeRole.BodySmall.size, c.onSurfaceVariant))
        return row
    }

    private fun dimMenu(r: DimRow, isProject: Boolean) {
        val items = arrayListOf(L.t("rename"), if (r.archived) L.t("restore") else L.t("archive"))
        MdDialog(act, c)
            .title(r.name)
            .items(items, -1) { i ->
                when (i) {
                    0 -> askDimName(r.name, isProject, r.id)
                    else -> {
                        if (isProject) store.db.setProjectArchived(r.id, !r.archived)
                        else store.db.setMerchantArchived(r.id, !r.archived)
                        reload()
                    }
                }
            }
            .negative(L.t("cancel"))
            .show()
    }

    /** 新增（id 为空）与重命名共用。 */
    private fun askDimName(initial: String, isProject: Boolean, id: Long?) {
        val field = input(initial)
        MdDialog(act, c)
            .title(if (isProject) L.t("project") else L.t("merchant"))
            .content(field)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                val v = field.text.toString().trim()
                if (v.isNotEmpty()) {
                    if (id == null) {
                        if (isProject) store.db.insertProject(v) else store.db.insertMerchant(v)
                    } else {
                        if (isProject) store.db.renameProject(id, v) else store.db.renameMerchant(id, v)
                    }
                    reload()
                }
            }
            .show()
    }

    private fun section(parent: LinearLayout, title: View) {
        parent.addView(title, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = dp(if (parent.childCount == 0) 0f else 20f)
            bottomMargin = dp(Space.s)
        })
    }

    private fun subjectHint(parent: LinearLayout) {
        parent.addView(
            ctx.txt(L.t("category_order_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setPadding(dp(Space.xs), 0, dp(Space.xs), dp(Space.s))
            }, LinearLayout.LayoutParams(MATCH, WRAP)
        )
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
            setPadding(dp(Space.s), dp(Space.xs), dp(Space.s), dp(Space.xs))
        }
        for (a in rows) box.addView(row(a, balances))
        box.addView(
            ctx.txt("+ " + L.t("add"), TypeRole.BodyMedium.size, c.primary, true).apply {
                setPadding(dp(Space.s), dp(Space.m), dp(Space.s), dp(Space.m))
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
            setPadding(dp(Space.s), dp(Space.m), dp(Space.s), dp(Space.m))
            isClickable = true
            setOnClickListener { onAccountTap(a) }
        }
        val indent = if (a.parentId != null) dp(Space.m) else 0
        val label = accountLabel(a)
        row.addView(
            ctx.txt(if (a.isGroup) label + " ·" else label, TypeRole.BodyMedium.size,
                if (a.archived) c.onSurfaceVariant else c.onSurface),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = indent }
        )
        when {
            a.archived -> row.addView(
                ctx.txt(
                    if (a.isExpenseSide && a.leaf) L.t("category_hidden") else L.t("archived"),
                    TypeRole.BodySmall.size, c.onSurfaceVariant
                )
            )
            a.isBalanceSide -> {
                // 外币账户：金额按账户币种格式化，并在前面标出币种（CNY 的账户不加，免得每行都挂个 ¥）
                val foreign = a.currency != store.baseCurrency
                val text = if (foreign) {
                    Currencies.format(balances[a.id] ?: 0L, a.currency, L.moneyLocale())
                } else {
                    money((balances[a.id] ?: 0L) / 100.0)
                }
                row.addView(ctx.txt(text, TypeRole.BodySmall.size, c.onSurfaceVariant))
            }
        }
        return row
    }

    private fun money(v: Double): String = moneyText(v, store.currency)

    private fun toast(msg: String) =
        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

    private fun menu(a: Account) {
        if (a.isExpenseSide && a.leaf) {
            categoryMenu(a)
            return
        }
        // 菜单项与动作一一对应（早期用 offset 推下标，加一项就会错位）
        val items = arrayListOf<String>()
        val actions = arrayListOf<() -> Unit>()
        if (a.isBalanceSide && a.leaf && !a.archived) {
            // 渠道：决定提现手续费（微信/支付宝 → 银行卡）是否触发，与账户名无关
            items.add(L.t("channel"))
            actions.add { askChannel(a) }
            items.add(L.t("transfer_to"))
            actions.add {
                onPendingFrom(a.id)
                reload()
            }
            items.add(L.t("opening_balance"))
            actions.add { askOpening(a) }
            items.add(L.t("account_currency"))
            actions.add { askCurrency(a) }
        }
        items.add(L.t("rename"))
        actions.add { askRename(a) }
        items.add(if (a.archived) L.t("restore") else L.t("archive"))
        actions.add {
            store.db.setArchived(a.id, !a.archived)
            reload()
        }
        MdDialog(act, c)
            .title(accountLabel(a))
            .items(items, -1) { i -> actions.getOrNull(i)?.invoke() }
            .negative(L.t("cancel"))
            .show()
    }

    /**
     * 科目菜单：同类内上移 / 下移、重命名、隐藏 / 显示。
     * 隐藏的科目只能重命名 / 显示；移动只对可见科目开放（隐藏的永远排在最后）。
     */
    private fun categoryMenu(a: Account) {
        val accounts = store.accounts()
        val active = CategoryOrder.active(accounts, a.type)
        val idx = active.indexOfFirst { it.id == a.id }
        val items = arrayListOf<String>()
        val actions = arrayListOf<() -> Unit>()
        if (!a.archived) {
            if (idx > 0) {
                items.add(L.t("category_move_up"))
                actions.add { store.moveCategory(a.id, -1); reload() }
            }
            if (idx >= 0 && idx < active.lastIndex) {
                items.add(L.t("category_move_down"))
                actions.add { store.moveCategory(a.id, 1); reload() }
            }
        }
        items.add(L.t("rename"))
        actions.add { askRename(a) }
        items.add(if (a.archived) L.t("category_show") else L.t("category_hide"))
        actions.add {
            val ok = store.setCategoryHidden(a.id, !a.archived)
            if (!ok) toast(L.t("category_keep_one"))
            reload()
        }
        MdDialog(act, c)
            .title(accountLabel(a))
            .items(items, -1) { i -> actions.getOrNull(i)?.invoke() }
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

    /**
     * 账户币种：**只在空账户上可改**。
     *
     * 有分录的账户一律拒绝：历史金额是按旧币种记的，改完余额和币种就自相矛盾
     * （余额是 A 币的数、标签写 B 币）。「重标历史」需要汇率、会改报表数字，
     * 单独做成一个明确的动作，不在这个列表里顺手做。
     */
    /**
     * 账户币种。空账户直接改；**有历史的账户**走「重标历史」：
     * 先选币种 → 填一次性汇率 → 看预演（影响几条、净资产怎么变）→ 确认。
     * 重标会改报表数字，所以 confirm 用 error 色，并且动手前自动落一份整包快照。
     */
    private fun askCurrency(a: Account) {
        val used = store.db.postingCount(a.id)
        val labels = Currencies.ALL.map { it.iso + " · " + it.symbol }
        MdDialog(act, c)
            .title(L.t("account_currency"))
            .items(labels, Currencies.indexOf(a.currency)) { i ->
                val iso = Currencies.ALL[i].iso
                if (iso == a.currency) return@items
                if (used == 0) {
                    if (store.setAccountCurrency(a.id, iso)) reload()
                } else {
                    askRelabelRate(a, iso, used)
                }
            }
            .negative(L.t("cancel"))
            .show()
    }

    /** 重标历史的汇率输入。 */
    private fun askRelabelRate(a: Account, iso: String, used: Int) {
        val input = amountInput()
        input.hint = "7.1000"
        MdDialog(act, c)
            .title(String.format(L.t("relabel_title"), iso))
            .body(String.format(L.t("relabel_body"), used))
            .content(input)
            .negative(L.t("cancel"))
            .positive(L.t("next")) {
                val v = input.text.toString().trim().toDoubleOrNull()
                if (v == null || v <= 0) {
                    toast(L.t("relabel_rate_bad"))
                    return@positive
                }
                val rate = Math.round(v * 1_000_000)
                val plan = store.relabelPlan(a.id, iso, rate)
                MdDialog(act, c)
                    .title(L.t("relabel_confirm_title"))
                    .body(
                        String.format(
                            L.t("relabel_confirm_body"), plan.count,
                            moneyText(plan.netBefore, store.currency),
                            moneyText(plan.netAfter, store.currency)
                        )
                    )
                    .negative(L.t("cancel"))
                    .positive(L.t("relabel_do"), c.error) {
                        // 备份写不出来就中止（宁可不改账，也不能改了没回退）
                        val n = try {
                            store.relabelHistory(a.id, iso, rate)
                        } catch (e: Exception) {
                            toast(L.t("relabel_failed"))
                            return@positive
                        }
                        toast(String.format(L.t("relabel_done"), n))
                        reload()
                    }
                    .show()
            }
            .show()
    }

    /** 账户渠道：现金/微信/支付宝/银行卡，用于提现手续费的默认判定。 */
    private fun askChannel(a: Account) {
        val values = listOf("", Ledger.CH_WECHAT, Ledger.CH_ALIPAY, Ledger.CH_BANK)
        val labels = listOf(
            L.t("channel_none"), L.t("channel_wechat"), L.t("channel_alipay"), L.t("channel_bank")
        )
        val current = values.indexOf(a.channel).let { if (it < 0) 0 else it }
        MdDialog(act, c)
            .title(L.t("channel"))
            .items(labels, current) { i ->
                store.setChannel(a.id, values[i])
                reload()
            }
            .negative(L.t("cancel"))
            .show()
    }

    private fun askTransferAmount(fromId: Long, toId: Long) {
        val acc = store.accountMap()
        val from = acc[fromId] ?: return
        val to = acc[toId] ?: return
        val input = amountInput()
        MdDialog(act, c)
            .title(L.t("transfer"))
            .body(accountLabel(from) + " → " + accountLabel(to))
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

    /**
     * 期初余额：把账户余额建立（或调整）到目标值，差额进权益。
     *
     * 目标值语义是幂等的：同一个数存两次不会多出凭证（delta=0 时 [Ledger.opening] 返回 null）。
     * 资产与负债都按「自身正常方向为正」输入——信用卡欠 3000 就填 3000。
     */
    private fun askOpening(a: Account) {
        val current = store.balances()[a.id] ?: 0L
        val equityId = store.openingEquityId()
        if (equityId == null) {
            toast(L.t("opening_no_equity"))
            return
        }
        // 期初余额用内置键盘输入目标值（有符号，可负；0 有效）
        AmountPad.show(
            act, c, store.currency, L.t("opening_balance"), current,
            hint = accountLabel(a) + " · " + String.format(L.t("opening_current"), money(current / 100.0)) +
                "\n" + L.t("opening_hint"),
            allowZero = true, allowNegative = true
        ) { minor, _ ->
            val delta = minor - current
            if (delta == 0L) {
                toast(L.t("opening_no_change"))
            } else {
                val e = Ledger.opening(
                    java.time.LocalDate.now().toString(), a.id, a.type, delta, equityId,
                    L.t("opening_balance")
                )
                if (e != null && Ledger.validate(e, store.accountMap()) == null) {
                    store.addEntry(e)
                } else {
                    toast(L.t("invalid_amount"))
                }
            }
            reload()
        }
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

    /** 金额输入框（22sp / 500 数字，56dp outlined field）。 */
    private fun amountInput(signed: Boolean = false): EditText = EditText(ctx).apply {
        var type = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        if (signed) type = type or InputType.TYPE_NUMBER_FLAG_SIGNED
        inputType = type
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 22f)
        typeface = Font.of(ctx, 500)
        setTextColor(c.onSurface)
        setHintTextColor(withAlpha(c.onSurfaceVariant, 0.6f))
        hint = "0.00"
        background = ctx.outlinedFieldBg(0x00000000, c.outline)
        minHeight = dp(Size.listRowMin)
        setPadding(dp(Space.l), dp(Space.m), dp(Space.l), dp(Space.m))
        includeFontPadding = false
        setSingleLine(true)
    }

    private fun input(initial: String): EditText = EditText(ctx).apply {
        setText(initial)
        inputType = InputType.TYPE_CLASS_TEXT
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f)
        typeface = Font.of(ctx, 400)
        setTextColor(c.onSurface)
        background = ctx.outlinedFieldBg(0x00000000, c.outline)
        minHeight = dp(Size.listRowMin)
        setPadding(dp(Space.l), dp(Space.m), dp(Space.l), dp(Space.m))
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
            setPadding(dp(Space.m), dp(Space.xs), dp(Space.xs), dp(Space.xs))
        }
        row.addView(
            ctx.txt(String.format(L.t("transfer_from"), accountLabel(from)), 13f, c.onSecondaryContainer),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        row.addView(
            ctx.txt(L.t("cancel"), TypeRole.BodySmall.size, c.onSecondaryContainer, true).apply {
                setPadding(dp(Space.m), dp(Space.s), dp(Space.m), dp(Space.s))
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
