package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.app.Activity
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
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
    private val onPendingFrom: (Long?) -> Unit = {},
    /** 从报表账户分组卡跳来：窄屏时滚到「账户」区，而不是停在科目区。 */
    private val focusAccounts: Boolean = false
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

        val accs = store.accounts()
        val balances = store.balancesOrig()
        val entrance = ArrayList<View>()

        pendingFrom?.let { id ->
            accs.firstOrNull { it.id == id }?.let { from -> entrance.add(banner(col, from)) }
        }

        // 科目 / 账户各占一列：按内容实际宽度判断（面板里用面板宽，
        // 整页时用 contentWidthPx）。两列太窄（<520dp）就退回单列。
        val available = if (inPane && paneWidthPx > 0) paneWidthPx else ctx.contentWidthPx()
        val twoCol = available - 2 * dp(Space.page) >= dp(Adaptive.accountsTwoColMinDp)
        // 分组行固定在前，其后是可见科目（按自定义顺序），最后是已隐藏科目。
        val subjectList = CategoryOrder.display(accs)
        val accountList = balanceAccountRows(accs)
        var targetAccountsView: View? = null
        val subjectCount = subjectList.count { it.leaf }
        val accountCount = accountList.count { it.leaf }
        if (twoCol) {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            val left = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            val right = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            section(left, L.t("subjects"), "$subjectCount")
            left.addView(
                card(subjectList, listOf(AccType.EXPENSE, AccType.INCOME), balances, L.t("subjects")),
                LinearLayout.LayoutParams(MATCH, WRAP)
            )
            section(right, L.t("accounts"), "$accountCount")
            right.addView(
                card(accountList, listOf(AccType.ASSET, AccType.LIABILITY), balances, L.t("accounts")),
                LinearLayout.LayoutParams(MATCH, WRAP)
            )
            row.addView(left, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                rightMargin = dp(Space.l)
            })
            row.addView(right, LinearLayout.LayoutParams(0, WRAP, 1f))
            col.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
            entrance.add(left)
            entrance.add(right)
            subjectHint(col, top = Space.s)
        } else {
            section(col, L.t("subjects"), "$subjectCount")
            subjectHint(col)
            val subjectCard = card(subjectList, listOf(AccType.EXPENSE, AccType.INCOME), balances, L.t("subjects"))
            col.addView(subjectCard, LinearLayout.LayoutParams(MATCH, WRAP))
            entrance.add(subjectCard)
            section(col, L.t("accounts"), "$accountCount")
            val accountCard = card(accountList, listOf(AccType.ASSET, AccType.LIABILITY), balances, L.t("accounts"))
            targetAccountsView = accountCard
            col.addView(accountCard, LinearLayout.LayoutParams(MATCH, WRAP))
            entrance.add(accountCard)
        }

        // 维度：项目 / 商户。只在凭证的科目腿上引用，不参与余额
        val projects = store.allProjects().map { DimRow(it.id, it.name, it.archived) }
        val merchants = store.allMerchants().map { DimRow(it.id, it.name, it.archived) }
        section(col, L.t("dimensions"), "${projects.size + merchants.size}")
        val projectCard = dimCard(L.t("project"), projects, isProject = true)
        col.addView(projectCard, LinearLayout.LayoutParams(MATCH, WRAP))
        entrance.add(projectCard)
        val merchantCard = dimCard(L.t("merchant"), merchants, isProject = false)
        col.addView(merchantCard, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.cardGap) })
        entrance.add(merchantCard)

        // 标签：挂在凭证上（不是分录），可改名、可删除（删除会从所有凭证上摘掉）
        val tags = store.tags()
        section(col, L.t("tags"), "${tags.size}")
        val tagBox = tagCard(tags, store.tagUsage())
        col.addView(tagBox, LinearLayout.LayoutParams(MATCH, WRAP))
        entrance.add(tagBox)

        animateIn(entrance)
        if (focusAccounts) {
            targetAccountsView?.let { target ->
                sv.post {
                    sv.scrollTo(0, (target.top - ctx.pageTopInsetPx()).coerceAtLeast(0))
                }
            }
        }
        return sv
    }

    /** 标签管理卡片：名字 + 用量，点开改名 / 删除。 */
    private fun tagCard(tags: List<Tag>, usage: Map<Long, Int>): LinearLayout {
        val box = groupCard()
        if (tags.isEmpty()) {
            box.addView(emptyBlock(L.t("tags_empty")), LinearLayout.LayoutParams(MATCH, WRAP))
        }
        for (t in tags) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(Size.listRowMin)
                setPadding(dp(Space.m), dp(Space.xs), dp(Space.m), dp(Space.xs))
                background = ctx.rippleBg(c.surfaceContainerHigh, Shape.L, withAlpha(c.onSurface, StateLayer.PRESSED))
                isClickable = true
                setOnClickListener { tagMenu(t, usage[t.id] ?: 0) }
                with(Components) { pressScale(0.985f) }
            }
            row.addView(hashOrb(), orbLp(Size.avatar))
            row.addView(
                ctx.txt(t.name, TypeRole.BodyLarge.size, c.onSurface),
                LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                    leftMargin = dp(Space.m)
                    rightMargin = dp(Space.s)
                }
            )
            row.addView(
                ctx.txt(String.format(L.t("tag_count"), usage[t.id] ?: 0), TypeRole.BodySmall.size, c.onSurfaceVariant)
            )
            box.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = if (box.childCount == 0) 0 else dp(Space.xxs)
            })
        }
        box.addView(
            actionButton(L.t("tag_new_short"), L.t("tag_new_short"), R.drawable.ic_add) {
                askTagName("", null)
            },
            LinearLayout.LayoutParams(WRAP, WRAP).apply {
                topMargin = dp(Space.m)
                leftMargin = dp(Space.xs)
            }
        )
        return box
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

    private fun dimCard(title: String, rows: List<DimRow>, isProject: Boolean): LinearLayout {
        val box = groupCard()
        val accent = if (isProject) c.primary else c.tertiary
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Space.xs), 0, dp(Space.xs), dp(Space.xs))
        }
        head.addView(dotOrb(accent), orbLp(Size.iconLarge))
        head.addView(
            ctx.txt(title, TypeRole.TitleMedium.size, c.onSurface, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(Space.m) }
        )
        head.addView(ctx.txt("${rows.size}", TypeRole.BodySmall.size, c.onSurfaceVariant))
        box.addView(head, LinearLayout.LayoutParams(MATCH, WRAP))
        if (rows.isEmpty()) {
            box.addView(emptyBlock(""), LinearLayout.LayoutParams(MATCH, WRAP))
        }
        for (r in rows) {
            box.addView(
                dimRow(r, accent, isProject),
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xxs) }
            )
        }
        box.addView(
            actionButton(L.t("add"), L.t("add") + " · " + title, R.drawable.ic_add) {
                askDimName("", isProject, null)
            },
            LinearLayout.LayoutParams(WRAP, WRAP).apply {
                topMargin = dp(Space.m)
                leftMargin = dp(Space.xs)
            }
        )
        return box
    }

    private fun dimRow(r: DimRow, accent: Int, isProject: Boolean): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.listRowMin)
            setPadding(dp(Space.m), dp(Space.xs), dp(Space.m), dp(Space.xs))
            background = ctx.rippleBg(c.surfaceContainerHigh, Shape.L, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { dimMenu(r, isProject) }
            with(Components) { pressScale(0.985f) }
        }
        row.addView(dotOrb(accent), orbLp(Size.avatar))
        row.addView(
            ctx.txt(r.name, TypeRole.BodyLarge.size, if (r.archived) c.onSurfaceVariant else c.onSurface),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                leftMargin = dp(Space.m)
                rightMargin = dp(Space.s)
            }
        )
        if (r.archived) row.addView(statusPill(L.t("archived")))
        row.addView(chevron(), LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall)))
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

    private fun section(parent: LinearLayout, title: String, trailing: String = "") {
        val head = with(Components) { ctx.m3SectionHeader(title, trailing, c) }
        parent.addView(head, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = dp(if (parent.childCount == 0) 0f else Space.xxl)
            bottomMargin = dp(Space.m)
        })
    }

    private fun subjectHint(parent: LinearLayout, top: Float = 0f) {
        parent.addView(
            ctx.txt(L.t("category_order_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setPadding(dp(Space.xs), dp(top), dp(Space.xs), 0)
            }, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(Space.s) }
        )
    }

    /**
     * 账户管理页的账户顺序，不再依赖数据库里 group 行与 leaf 行的 sort_order 巧合：
     * 先普通资产，再**整组信用卡**，最后其他负债。信用卡无论欠款还是溢缴都留在
     * Credit cards 组里，不随余额符号穿过零点而换区；当前性质写在行内副标题。
     */
    private fun balanceAccountRows(accs: List<Account>): List<Account> {
        val side = accs.filter { it.isBalanceSide }
        val order = compareBy<Account>({ it.sortOrder }, { it.id })
        val assetHeads = side.filter { it.isGroup && it.type == AccType.ASSET }.sortedWith(order)
        val assetLeaves = side.filter { it.leaf && !it.isCreditCard && it.type == AccType.ASSET }.sortedWith(order)
        val cards = side.filter { it.isCreditCard }.sortedWith(order)
        val liabHeads = side.filter { it.isGroup && it.type == AccType.LIABILITY }.sortedWith(order)
        val otherLiabilities = side.filter { it.leaf && !it.isCreditCard && it.type == AccType.LIABILITY }.sortedWith(order)
        val cardHeader = Account(
            CREDIT_CARD_HEADER_ID, "", AccType.LIABILITY, isGroup = true,
            sortOrder = Int.MAX_VALUE, groupKey = AccountGroups.CREDIT
        )
        return assetHeads + assetLeaves +
            (if (cards.isEmpty()) emptyList() else listOf(cardHeader) + cards) +
            liabHeads + otherLiabilities
    }

    private fun card(
        rows: List<Account>,
        addTypes: List<AccType>,
        balances: Map<Long, Long>,
        sectionTitle: String
    ): LinearLayout {
        val box = groupCard()
        if (rows.isEmpty()) {
            box.addView(emptyBlock(""), LinearLayout.LayoutParams(MATCH, WRAP))
        }
        for (a in rows) {
            val lp = LinearLayout.LayoutParams(MATCH, WRAP)
            if (a.isGroup) {
                if (box.childCount > 0) lp.topMargin = dp(Space.s)
            } else {
                lp.topMargin = dp(Space.xxs)
            }
            box.addView(row(a, balances), lp)
        }
        box.addView(
            actionButton(L.t("add"), L.t("add") + " · " + sectionTitle, R.drawable.ic_add) {
                askNewType(addTypes)
            },
            LinearLayout.LayoutParams(WRAP, WRAP).apply {
                topMargin = dp(Space.m)
                leftMargin = dp(Space.xs)
            }
        )
        return box
    }

    private fun row(a: Account, balances: Map<Long, Long>): LinearLayout {
        val virtualHeader = a.id == CREDIT_CARD_HEADER_ID
        val rawBalance = balances[a.id] ?: 0L
        val accent = if (virtualHeader) c.secondary else accentOf(a, rawBalance)
        val label = if (virtualHeader) L.t("credit_cards_title") else accountLabel(a)
        val catParent = if (a.isExpenseSide && a.leaf) {
            CategoryOrder.categoryParent(a, store.accounts())
        } else null
        if (a.isGroup) {
            val head = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(Size.touchMin)
                setPadding(dp(Space.xs), 0, dp(Space.xs), 0)
                if (!virtualHeader) {
                    background = ctx.rippleBg(0x00000000, Shape.L, withAlpha(c.onSurface, StateLayer.PRESSED))
                    isClickable = true
                    setOnClickListener { onAccountTap(a) }
                    with(Components) { pressScale(0.98f) }
                }
            }
            head.addView(accountOrb(a, accent), orbLp(Size.iconLarge))
            head.addView(
                ctx.txt(
                    label,
                    TypeRole.TitleMedium.size,
                    if (a.archived) c.onSurfaceVariant else c.onSurface,
                    heavy = true
                ),
                LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(Space.m) }
            )
            if (!virtualHeader) {
                head.addView(chevron(), LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall)))
            }
            return head
        }

        val hidden = a.archived
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.listRowMin)
            setPadding(
                dp(Space.m) + if (catParent != null) dp(Space.l) else 0,
                dp(Space.xs), dp(Space.m), dp(Space.xs)
            )
            background = ctx.rippleBg(c.surfaceContainerHigh, Shape.L, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { onAccountTap(a) }
            with(Components) { pressScale(0.985f) }
        }
        row.addView(accountOrb(a, accent), orbLp(Size.avatar))
        val mid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        mid.addView(
            ctx.txt(label, TypeRole.BodyLarge.size, if (hidden) c.onSurfaceVariant else c.onSurface)
        )
        if (catParent != null) {
            mid.addView(
                ctx.txt(accountLabel(catParent), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                    setPadding(0, dp(Space.xxs), 0, 0)
                }
            )
        }
        if (a.isBalanceSide) {
            val subtitle = if (a.isCreditCard && rawBalance != 0L) {
                val nature = a.statementType(rawBalance)
                val natureLabel = if (nature == AccType.ASSET) L.t("asset") else L.t("liability")
                accountGroupLabel(a.groupKey) + " · " + natureLabel
            } else {
                accountGroupLabel(a.groupKey)
            }
            mid.addView(
                ctx.txt(subtitle, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                    setPadding(0, dp(Space.xxs), 0, 0)
                }
            )
        }
        if (hidden) {
            mid.addView(
                statusPill(if (a.isExpenseSide) L.t("category_hidden") else L.t("archived")),
                LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Space.xs) }
            )
        }
        row.addView(
            mid,
            LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                leftMargin = dp(Space.m)
                rightMargin = dp(Space.s)
            }
        )
        if (a.isBalanceSide) {
            // 外币账户：金额按账户币种格式化，并在前面标出币种（CNY 的账户不加，免得每行都挂个 ¥）
            val foreign = a.currency != store.baseCurrency
            // 信用卡在信用方向下：欠款为正、溢缴为负；账户管理页统一显示为正的欠款 / 溢缴金额，
            // 当前是负债还是资产已经写在副标题里。
            val shown = if (a.isCreditCard) a.statementAmount(rawBalance) else rawBalance
            val text = if (foreign) {
                Currencies.format(shown, a.currency, L.moneyLocale())
            } else {
                money(shown / 100.0)
            }
            row.addView(
                ctx.txt(
                    text,
                    TypeRole.TitleSmall.size,
                    if (hidden) c.onSurfaceVariant else c.onSurface,
                    heavy = true
                ).apply { gravity = Gravity.END }
            )
        } else {
            row.addView(
                chevron(),
                LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall)).apply { leftMargin = dp(Space.xs) }
            )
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
        if (a.isBalanceSide && a.leaf) {
            items.add(L.t("acct_group"))
            actions.add { askGroup(a) }
        }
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
        val parent = CategoryOrder.categoryParent(a, accounts)
        // 排序只在同级里做：top-level 和 top-level 换，子分类只和兄弟换。
        val siblings = if (parent != null) {
            CategoryOrder.children(accounts, parent.id)
        } else {
            CategoryOrder.roots(accounts, a.type)
        }
        val idx = siblings.indexOfFirst { it.id == a.id }
        val items = arrayListOf<String>()
        val actions = arrayListOf<() -> Unit>()
        if (!a.archived) {
            if (idx > 0) {
                items.add(L.t("category_move_up"))
                actions.add { store.moveCategory(a.id, -1); reload() }
            }
            if (idx >= 0 && idx < siblings.lastIndex) {
                items.add(L.t("category_move_down"))
                actions.add { store.moveCategory(a.id, 1); reload() }
            }
        }
        if (!a.archived && parent == null) {
            items.add(L.t("add_subcategory"))
            actions.add { askSubcategory(a) }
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

    /** 给一个 top-level 科目加子分类（v3.85）：只支持一层，继承父级图标 / 色 / legacyKey。 */
    private fun askSubcategory(parent: Account) {
        val input = input("")
        MdDialog(act, c)
            .title(L.t("add_subcategory") + " · " + accountLabel(parent))
            .content(input)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                val v = input.text.toString().trim()
                if (v.isNotEmpty()) {
                    store.db.insertAccount(v, parent.type, parent.id, legacyKey = parent.legacyKey)
                    reload()
                }
            }
            .show()
        input.requestFocus()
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

    /** 账户分组：只影响记账页 Account chip 的分组展示；不碰余额 / 分录 / 报表。 */
    private fun askGroup(a: Account) {
        val keys = AccountGroups.ordered
        val labels = keys.map { accountGroupLabel(it) }
        val current = AccountGroups.normalize(a.groupKey)
        MdDialog(act, c)
            .title(accountLabel(a))
            .body(L.t("acct_group_hint"))
            .items(labels, keys.indexOf(current)) { i ->
                val key = keys.getOrNull(i) ?: return@items
                store.setAccountGroup(a.id, key)
                reload()
            }
            .negative(L.t("cancel"))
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
                "\n" + L.t(if (a.isCreditCard) "opening_hint_credit_card" else "opening_hint"),
            allowZero = true, allowNegative = true
        ) { minor, _ ->
            val delta = minor - current
            if (delta == 0L) {
                toast(L.t("opening_no_change"))
            } else {
                val e = Ledger.opening(
                    java.time.LocalDate.now().toString(), a.id, a.ledgerType, delta, equityId,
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
        // 账户区同时提供资产 / 负债时，再提供直接的「信用卡」入口：
        // 它落库为信用方向的 LIABILITY + Credit card 组，不要求用户先用资产型模拟。
        data class Choice(val type: AccType, val createGroup: String?, val label: String)
        val choices = types.map { Choice(it, null, typeName(it)) }.toMutableList()
        if (types.contains(AccType.LIABILITY)) {
            choices.add(Choice(AccType.LIABILITY, AccountGroups.CREDIT, L.t("acct_group_credit")))
        }
        val labels = choices.map { it.label }
        MdDialog(act, c)
            .title(L.t("add"))
            .items(labels, -1) { i ->
                val choice = choices.getOrNull(i) ?: return@items
                askNewName(choice.type, choice.createGroup)
            }
            .negative(L.t("cancel"))
            .show()
    }

    private fun askNewName(type: AccType, createGroup: String? = null) {
        val input = input("")
        var newId = 0L
        val title = if (createGroup == AccountGroups.CREDIT) L.t("acct_group_credit") else typeName(type)
        val dlg = MdDialog(act, c)
            .title(title)
            .content(input)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                val v = input.text.toString().trim()
                if (v.isNotEmpty()) {
                    newId = store.db.insertAccount(v, type, null, groupKey = createGroup ?: "")
                }
            }
        // 保存名字后：余额账户立即弹分组选择（选完 reload；取消也保留为 Other）。
        dlg.onDismiss {
            if (newId > 0L) {
                reload()
                if ((type == AccType.ASSET || type == AccType.LIABILITY) && createGroup == null) {
                    store.accountMap()[newId]?.let { askGroup(it) }
                }
            }
        }
        dlg.show()
    }

    private fun typeName(t: AccType): String = when (t) {
        AccType.EXPENSE -> L.t("expense")
        AccType.INCOME -> L.t("income")
        AccType.ASSET -> L.t("asset")
        AccType.LIABILITY -> L.t("liability")
        AccType.EQUITY -> L.t("equity")
    }

    // ---------------------------------------------------------------- M3E 视觉

    /** 28dp 圆角分组卡（surfaceContainerLow，8dp 内衬）；内部放 16dp 圆角的内嵌行。 */
    private fun groupCard(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = ctx.roundBg(c.surfaceContainerLow, Shape.XL)
        setPadding(dp(Space.s), dp(Space.s), dp(Space.s), dp(Space.s))
    }

    private fun orbLp(sizeDp: Float): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))

    private fun chevron(): ImageView = ImageView(ctx).apply {
        setImageResource(R.drawable.ic_chevron_right)
        setColorFilter(withAlpha(c.onSurfaceVariant, 0.72f))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun statusPill(label: String): TextView =
        with(Components) { ctx.m3StatusPill(label, c.surfaceContainerHighest, c.onSurfaceVariant) }

    /** 强调色圆点圆盘（小尺寸用于分组头，大尺寸用于行首）。 */
    private fun dotOrb(accent: Int): FrameLayout {
        val orb = FrameLayout(ctx).apply {
            background = ctx.roundBg(withAlpha(accent, 0.14f), Shape.FULL)
        }
        orb.addView(
            View(ctx).apply { background = ctx.roundBg(accent, Shape.FULL) },
            FrameLayout.LayoutParams(dp(Size.legendDot), dp(Size.legendDot), Gravity.CENTER)
        )
        return orb
    }

    /** 标签行首的 # 圆盘（tertiaryContainer，跟随动态色）。 */
    private fun hashOrb(): FrameLayout {
        val orb = FrameLayout(ctx).apply {
            background = ctx.roundBg(c.tertiaryContainer, Shape.FULL)
        }
        orb.addView(
            ctx.txt("#", TypeRole.TitleMedium.size, c.onTertiaryContainer, heavy = true).apply {
                gravity = Gravity.CENTER
            },
            FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER)
        )
        return orb
    }

    /**
     * 行首圆盘：有内置分类图标的科目用 categoryContainer + filled 图标；
     * 账户 / 自建科目 / 分组用强调色圆点。隐藏科目换成 outlined 图标 + 灰调。
     */
    private fun accountOrb(a: Account, accent: Int): FrameLayout {
        val iconKey = if (a.leaf && a.isExpenseSide) a.legacyKey else null
        val orb = FrameLayout(ctx).apply {
            background = ctx.roundBg(
                if (iconKey != null) categoryContainer(ctx, iconKey, c) else withAlpha(accent, 0.14f),
                Shape.FULL
            )
        }
        if (iconKey != null) {
            orb.addView(
                ImageView(ctx).apply {
                    setImageResource(if (a.archived) categoryIconLineRes(iconKey) else categoryIconRes(iconKey))
                    setColorFilter(if (a.archived) c.onSurfaceVariant else categoryColor(ctx, iconKey, c))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                FrameLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall), Gravity.CENTER)
            )
        } else {
            orb.addView(
                View(ctx).apply {
                    background = ctx.roundBg(if (a.archived) c.onSurfaceVariant else accent, Shape.FULL)
                },
                FrameLayout.LayoutParams(dp(Size.legendDot), dp(Size.legendDot), Gravity.CENTER)
            )
        }
        return orb
    }

    private fun accentOf(a: Account, balanceMinor: Long): Int = when {
        a.isBalanceSide -> when (a.statementType(balanceMinor)) {
            AccType.ASSET -> c.primary
            AccType.LIABILITY -> c.tertiary
            else -> c.secondary
        }
        else -> accentOfType(a.type)
    }

    private fun accentOfType(type: AccType): Int = when (type) {
        AccType.EXPENSE -> c.primary
        AccType.INCOME -> c.secondary
        AccType.ASSET -> c.primary
        AccType.LIABILITY -> c.tertiary
        AccType.EQUITY -> c.secondary
    }

    /** M3E tonal 行动按钮：全圆胶囊 + ic_add（20dp）；contentDescription 带上所属分组。 */
    private fun actionButton(label: String, desc: String, iconRes: Int, onClick: () -> Unit): LinearLayout =
        with(Components) {
            ctx.m3Button(label, Components.ButtonStyle.TONAL, c, iconRes) { onClick() }
        }.apply {
            contentDescription = desc
            (getChildAt(0) as? ImageView)?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            (getChildAt(1) as? TextView)?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

    /** 28dp 空态：品牌水印（低透明度 primary 着色）+ 可选说明，不抢数据行。 */
    private fun emptyBlock(text: String): LinearLayout {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(Space.l), dp(Space.xl), dp(Space.l), dp(Space.xl))
        }
        box.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.brand_kioku_mark)
                setColorFilter(withAlpha(c.primary, 0.26f))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(Size.brandMark), dp(Size.brandMark))
        )
        if (text.isNotEmpty()) {
            box.addView(
                ctx.txt(text, TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                    gravity = Gravity.CENTER
                    setLineSpacing(ctx.dpf(Space.xs), 1f)
                },
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
            )
        }
        return box
    }

    /** 入场：位移走 spatial 弹簧，透明度走 effects 弹簧；只做少量分组，避免长列表发卡。 */
    private fun animateIn(views: List<View>) {
        if (!Motion.enabled(ctx) || views.isEmpty()) return
        views.forEachIndexed { i, v ->
            v.alpha = 0f
            v.translationY = ctx.dpf(Space.l)
            MotionSpec.runSprings(
                ctx,
                spatial = M3ESpring.expressiveFastSpatial,
                effects = M3ESpring.expressiveFastEffects,
                startDelayMs = (i * STAGGER_STEP_MS).coerceAtMost(STAGGER_CAP_MS)
            ) { sp, ef ->
                v.alpha = ef
                v.translationY = ctx.dpf(Space.l) * (1f - sp)
            }
        }
    }

    /** 金额输入框（M3E 全圆角描边 field，22sp / 500 数字）。 */
    private fun amountInput(signed: Boolean = false): EditText = EditText(ctx).apply {
        var type = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        if (signed) type = type or InputType.TYPE_NUMBER_FLAG_SIGNED
        inputType = type
        styleField(TypeRole.TitleLarge.size, 500)
        hint = "0.00"
    }

    private fun input(initial: String): EditText = EditText(ctx).apply {
        setText(initial)
        inputType = InputType.TYPE_CLASS_TEXT
        styleField(TypeRole.BodyLarge.size, 400)
        setSelection(text.length)
    }

    /**
     * M3E 文本域：全圆角（FULL / 28dp）、1dp 描边；聚焦时描边转 primary。
     * 不再使用基线的 4dp outlinedFieldBg。
     */
    private fun EditText.styleField(textSp: Float, weight: Int) {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp)
        typeface = Font.of(ctx, weight)
        setTextColor(c.onSurface)
        setHintTextColor(withAlpha(c.onSurfaceVariant, 0.6f))
        background = ctx.roundBg(0x00000000, Shape.FULL, c.outline)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(Space.l), 0, dp(Space.l), 0)
        includeFontPadding = false
        setSingleLine(true)
        // setSingleLine(true) → setLines(1) 会重置 minHeight；必须在它之后设回 56dp。
        minHeight = dp(Size.textField)
        defaultFocusHighlightEnabled = false
        setOnFocusChangeListener { _, focused ->
            background = ctx.roundBg(0x00000000, Shape.FULL, if (focused) c.primary else c.outline)
        }
    }

    /** 转账第一步的提示条：显示转出账户，等待第二次点击选定转入账户。 */
    private fun banner(parent: LinearLayout, from: Account): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ctx.roundBgCorners(
                c.secondaryContainer,
                floatArrayOf(Shape.XL, Shape.XL, Shape.S, Shape.XL)
            )
            setPadding(dp(Space.l), dp(Space.s), dp(Space.s), dp(Space.s))
        }
        val orb = FrameLayout(ctx).apply {
            background = ctx.roundBg(withAlpha(c.onSecondaryContainer, 0.12f), Shape.FULL)
        }
        orb.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.ui_accounts)
                setColorFilter(c.onSecondaryContainer)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            FrameLayout.LayoutParams(dp(Size.chipIcon), dp(Size.chipIcon), Gravity.CENTER)
        )
        row.addView(orb, orbLp(Size.avatar))
        row.addView(
            ctx.txt(
                String.format(L.t("transfer_from"), accountLabel(from)),
                TypeRole.BodyMedium.size,
                c.onSecondaryContainer,
                medium = true
            ),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                leftMargin = dp(Space.m)
                rightMargin = dp(Space.s)
            }
        )
        val cancel = ctx.txt(L.t("cancel"), TypeRole.LabelLarge.size, c.onSecondaryContainer, heavy = true).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(Size.touchMin)
            setPadding(dp(Space.m), 0, dp(Space.m), 0)
            background = ctx.rippleBg(
                0x00000000, Shape.FULL,
                withAlpha(c.onSecondaryContainer, StateLayer.PRESSED)
            )
            isClickable = true
            setOnClickListener {
                onPendingFrom(null)
                onReload()
            }
            with(Components) { pressScale(0.97f) }
        }
        row.addView(cancel, LinearLayout.LayoutParams(WRAP, WRAP))
        parent.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        return row
    }

    /** 改动后重建整页（管理页数据量小，重建比局部刷新安全）。 */
    private fun reload() = onReload()

    private companion object {
        /** 账户页虚拟的 Credit cards 分组行，不是数据库记录。 */
        const val CREDIT_CARD_HEADER_ID = Long.MIN_VALUE

        /** 入场错峰步长 / 上限（ms）；只是错峰，弹簧本身走 MotionSpec。 */
        const val STAGGER_STEP_MS = 28L
        const val STAGGER_CAP_MS = 180L
    }
}
