package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale

/** AI 导入的 Activity 级会话：编辑 / 勾选 / 滚动在弹窗与编辑器返回后都不丢。 */
internal class AiImportSession(
    var envelope: AiEnvelope,
    val context: AiContext,
    val existing: List<AiExistingRecord>,
    val inputName: String = ""
) {
    val selected: MutableSet<Int> = envelope.records.filter { it.valid }.map { it.index }.toMutableSet()
    var scrollY: Int = 0
    /** 「去手动填写」当前打开的行；保存成功后从 AI 草稿中移除，返回时不再显示为未完成。 */
    var manualOpenKey: Int? = null

    fun markManualSaved() {
        val key = manualOpenKey
        if (key != null) {
            envelope = envelope.copy(records = envelope.records.filter { it.index != key })
            selected.remove(key)
        }
        manualOpenKey = null
    }
}

/**
 * 实验性 AI 账单导入的预览与交互（页面 id 12 的 AI 分支）。
 *
 * 入口：ImportPage 的「复制提示词 / 剪贴板 / 文件」、系统分享 ACTION_SEND。
 * 解析 / 校验 / Prompt / 重复检测在纯逻辑 [AiImport] / [AiPrompt]；本类只做展示、
 * 微调、手动补全预填、确认与事务性入库。
 */
internal class AiImportPage(
    private val act: MainActivity,
    private val c: Colors,
    private val store: Store
) {
    private val ctx: Context = act

    companion object {
        // ------------------------------------------------------------ 入口

        fun startFromText(act: MainActivity, raw: String, inputName: String = "") {
            val context = aiContextOf(act.store)
            val existing = AiImport.existingRecords(
                Ledger.visible(act.store.entries()), act.store.accountMap()
            )
            when (val result = AiImport.parse(raw, context, existing)) {
                is AiParseResult.Failure -> showFailure(act, result)
                is AiParseResult.Success -> {
                    act.aiImportSession = AiImportSession(result.envelope, context, existing, inputName)
                    act.importSession = null
                    act.showPage(ImportPage.PAGE_ID, PageAnim.SLIDE_FORWARD)
                }
            }
        }

        fun importFromClipboard(act: MainActivity) {
            val text = try {
                val cm = act.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val clip = cm?.primaryClip
                if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(act)?.toString()
                else null
            } catch (e: Exception) {
                null
            }
            startFromText(act, text.orEmpty(), "clipboard")
        }

        fun openPromptBuilder(act: MainActivity) = act.run {
            val context = aiContextOf(store)
            var sel = AiPromptSelection()
            val column = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(Space.l), dp(Space.xs), dp(Space.l), dp(Space.xs))
            }
            fun rebuild() {
                column.removeAllViews()
                column.addView(
                    txt(L.t("ai_prompt_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                        setLineSpacing(dpf(Space.xs), 1f)
                        setPadding(0, 0, 0, dp(Space.s))
                    }
                )
                fun check(label: String, on: Boolean, flip: () -> AiPromptSelection) {
                    column.addView(m3CheckRow(label, on, c) {
                        sel = flip()
                        rebuild()
                    })
                }
                check(
                    L.t("ai_ctx_expense_categories"), sel.expenseCategories,
                    { sel.copy(expenseCategories = !sel.expenseCategories) }
                )
                check(
                    L.t("ai_ctx_income_categories"), sel.incomeCategories,
                    { sel.copy(incomeCategories = !sel.incomeCategories) }
                )
                check(
                    L.t("ai_ctx_accounts"), sel.accounts,
                    { sel.copy(accounts = !sel.accounts) }
                )
                check(
                    L.t("ai_ctx_projects"), sel.projects,
                    { sel.copy(projects = !sel.projects) }
                )
                check(
                    L.t("ai_ctx_tags"), sel.tags,
                    { sel.copy(tags = !sel.tags) }
                )
                check(
                    L.t("ai_ctx_merchants"), sel.merchants,
                    { sel.copy(merchants = !sel.merchants) }
                )
            }
            rebuild()
            val sv = ScrollView(this).apply {
                isFillViewport = true
                overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            MdDialog(this, c)
                .title(L.t("ai_prompt_title"))
                .content(sv, 430f)
                .negative(L.t("cancel"))
                .positive(L.t("ai_prompt_copy_action")) {
                    copyText(this, AiPrompt.build(context, sel))
                    toast(L.t("ai_prompt_copied"))
                }
                .show()
        }

        private fun copyText(act: MainActivity, text: String) {
            val cm = act.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            cm.setPrimaryClip(ClipData.newPlainText("Kioku Ledger AI prompt", text))
        }

        private fun showFailure(act: MainActivity, failure: AiParseResult.Failure) {
            MdDialog(act, act.c)
                .title(L.t("ai_error_title"))
                .body(errorMessage(failure))
                .positive(L.t("ok")) { }
                .show()
        }

        private fun errorMessage(f: AiParseResult.Failure): String = when (f.code) {
            AiParseCode.EMPTY -> L.t("ai_err_empty")
            AiParseCode.TOO_LARGE -> L.t("ai_err_too_large")
            AiParseCode.NO_JSON -> L.t("ai_err_no_json")
            AiParseCode.SCHEMA_MISSING -> L.t("ai_err_schema_missing")
            AiParseCode.SCHEMA_UNSUPPORTED -> String.format(L.t("ai_err_schema_unsupported"), f.detail.ifEmpty { "?" })
            AiParseCode.RECORDS_MISSING -> L.t("ai_err_records_missing")
            AiParseCode.RECORDS_NOT_ARRAY -> L.t("ai_err_records_not_array")
            AiParseCode.RECORDS_EMPTY -> L.t("ai_err_records_empty")
        }

        /** 本地上下文：只注入可见 / 可选的本地实体；v1 账户只接受本位币叶子账户。 */
        fun aiContextOf(store: Store): AiContext {
            val all = store.accounts()
            val base = store.baseCurrency
            fun cats(type: AccType): List<AiItem> =
                CategoryOrder.active(all, type).map {
                    AiItem(it.id, it.name, categoryPathLabel(it, all))
                }
            val accounts = all.filter {
                it.leaf && !it.archived && it.isBalanceSide &&
                    it.currency.equals(base, ignoreCase = true)
            }.map {
                AiAccountItem(
                    it.id, it.name, accountLabel(it),
                    AccountGroups.normalize(it.groupKey), accountGroupLabel(it.groupKey)
                )
            }
            //「常用商户」：有凭证引用的排前，其余按名称。
            val used = HashMap<Long, Int>()
            for (e in store.entries()) {
                for (p in e.postings) p.merchantId?.let { used[it] = (used[it] ?: 0) + 1 }
            }
            val merchants = store.merchants()
                .sortedWith(compareByDescending<Merchant> { used[it.id] ?: 0 }.thenBy { it.name })
                .map { AiItem(it.id, it.name, it.name) }
            return AiContext(
                baseCurrency = base,
                currencyDecimals = Currencies.decimals(base),
                expenseCategories = cats(AccType.EXPENSE),
                incomeCategories = cats(AccType.INCOME),
                accounts = accounts,
                projects = store.projects().map { AiItem(it.id, it.name, it.name) },
                merchants = merchants,
                tags = store.tags().map { AiItem(it.id, it.name, it.name) }
            )
        }
    }

    // ------------------------------------------------------------ preview page

    fun build(session: AiImportSession): View = act.run {
        val (sv, col) = pageScroll()
        sv.setOnScrollChangeListener { _, _, y, _, _ -> session.scrollY = y }
        val env = session.envelope

        col.addView(section(L.t("ai_preview_title"), top = 0f))
        col.addView(hint(L.t("ai_preview_hint")))

        val info = with(Components) { ctx.m3Card(c.surfaceContainerLow) }
        info.addView(
            txt(
                L.t("ai_source_label") + " · " + (env.source ?: "—"),
                TypeRole.TitleMedium.size, c.onSurface, heavy = true
            )
        )
        val totalLine = L.t("ai_detail_total") + " · " + moneyText(env.totalMinor, store.currency)
        info.addView(
            txt(totalLine, TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                setPadding(0, dp(Space.xs), 0, 0)
            }
        )
        env.expectedTotalMinor?.let { expected ->
            info.addView(
                txt(
                    L.t("ai_expected_total") + " · " + moneyText(expected, store.currency),
                    TypeRole.BodyMedium.size,
                    if (env.expectedMismatch) c.error else c.onSurfaceVariant
                ).apply { setPadding(0, dp(Space.xxs), 0, 0) }
            )
        }
        info.addView(
            txt(
                String.format(L.t("ai_valid_section"), env.validCount) + "  ·  " +
                    String.format(L.t("ai_rejected_section"), env.rejectedCount),
                TypeRole.BodySmall.size, c.onSurfaceVariant
            ).apply { setPadding(0, dp(Space.s), 0, 0) }
        )
        col.addView(info, lpw(top = Space.m))
        if (env.expectedMismatch) {
            col.addView(
                banner(
                    String.format(
                        L.t("ai_total_mismatch"),
                        moneyText(env.totalMinor, store.currency),
                        moneyText(env.expectedTotalMinor ?: 0L, store.currency)
                    ),
                    c.errorContainer, c.onErrorContainer
                ),
                lpw(top = Space.m)
            )
        }

        val valid = env.records.filter { it.valid }
        val rejected = env.records.filter { !it.valid }

        // 选择工具行
        val tools = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tools.addView(
            pill(L.t("ai_select_all"), false) {
                valid.forEach { session.selected.add(it.index) }
                showPage(ImportPage.PAGE_ID)
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                rightMargin = dp(Space.s)
            }
        )
        tools.addView(
            pill(L.t("ai_select_none"), false) {
                session.selected.clear()
                showPage(ImportPage.PAGE_ID)
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        col.addView(tools, lpw(top = Space.m))

        if (valid.isNotEmpty()) {
            col.addView(section(String.format(L.t("ai_valid_section"), valid.size), top = Space.xl))
            for (r in valid) col.addView(recordCard(session, r), lpw(top = Space.m))
        }
        if (rejected.isNotEmpty()) {
            col.addView(section(String.format(L.t("ai_rejected_section"), rejected.size), top = Space.xl))
            for (r in rejected) col.addView(recordCard(session, r), lpw(top = Space.m))
        }

        val selectedCount = valid.count { it.index in session.selected }
        if (valid.isNotEmpty()) {
            val importBtn = with(Components) {
                m3Button(
                    String.format(L.t("ai_import_selected"), selectedCount),
                    Components.ButtonStyle.FILLED, c, iconRes = R.drawable.ui_import
                ) { confirmImport(session) }
            }
            col.addView(importBtn, lpw(top = Space.xl, bottom = Space.xl))
        } else {
            col.addView(
                banner(L.t("ai_import_none"), c.tertiaryContainer, c.onTertiaryContainer),
                lpw(top = Space.xl, bottom = Space.xl)
            )
        }

        sv.post {
            if (session.scrollY > 0) sv.scrollTo(0, session.scrollY)
        }
        return sv
    }

    private fun recordCard(session: AiImportSession, r: AiRecord): View = act.run {
        val env = session.envelope
        val card = with(Components) { ctx.m3Card(c.surfaceContainerLow) }
        if (r.valid) {
            card.isClickable = true
            card.background = rippleBg(
                c.surfaceContainerLow, Shape.XL, withAlpha(c.onSurface, StateLayer.PRESSED)
            )
            card.setOnClickListener { openRowEditor(session, r) }
        }
        card.addView(
            txt(
                L.t("ai_source_label") + " · " + (env.source ?: "—"),
                TypeRole.LabelMedium.size, c.onSurfaceVariant, heavy = true
            )
        )
        val heading = typeLabel(r.kind) + " · " + amountText(r)
        if (r.valid) {
            card.addView(ctx.m3CheckRow(heading, r.index in session.selected, c) {
                if (r.index in session.selected) session.selected.remove(r.index)
                else session.selected.add(r.index)
                showPage(ImportPage.PAGE_ID)
            })
        } else {
            card.addView(
                txt(heading, TypeRole.TitleMedium.size, c.onSurface, heavy = true).apply {
                    setPadding(0, dp(Space.xs), 0, 0)
                }
            )
        }

        if (r.suspectedDuplicate) {
            card.addView(
                txt(
                    L.t("ai_suspected_duplicate"), TypeRole.LabelMedium.size,
                    c.onTertiaryContainer, heavy = true
                ).apply {
                    background = roundBg(c.tertiaryContainer, Shape.FULL)
                    setPadding(dp(Space.m), dp(Space.xs), dp(Space.m), dp(Space.xs))
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(Space.s)
                    gravity = Gravity.START
                }
            )
        }

        if (!r.valid) {
            for (issue in r.reasons) {
                card.addView(
                    txt("• " + reasonText(issue), TypeRole.BodyMedium.size, c.error).apply {
                        setPadding(0, dp(Space.xs), 0, 0)
                    }
                )
            }
        }

        val details = ArrayList<String>()
        if (r.kind == AiKind.TRANSFER) {
            r.fromAccountId?.let {
                details.add(L.t("transfer_from_short") + " · " + accountName(session.context, it))
            }
            r.toAccountId?.let {
                details.add(L.t("transfer_to_short") + " · " + accountName(session.context, it))
            }
        } else {
            r.categoryId?.let {
                details.add(L.t("category") + " · " + categoryName(session.context, it))
            }
            r.accountId?.let {
                details.add(L.t("account") + " · " + accountName(session.context, it))
            }
        }
        val dateText = r.date?.toString() ?: r.dateRaw
        if (!dateText.isNullOrEmpty()) {
            details.add(L.t("date") + " · " + dateText + (if (r.time.isNotEmpty()) " · " + r.time else ""))
        } else if (r.time.isNotEmpty()) {
            details.add(L.t("time") + " · " + r.time)
        }
        if (r.discountMinor > 0L) {
            details.add(
                L.t("discount") + " · " + moneyText(r.discountMinor, store.currency) +
                    (if (r.discountNote.isNotEmpty()) " · " + r.discountNote else "")
            )
        }
        if (r.notInBudget) details.add(L.t("not_in_budget"))
        r.projectId?.let {
            itemName(session.context.projects, it)?.let { s -> details.add(L.t("project") + " · " + s) }
        }
        r.merchantId?.let {
            itemName(session.context.merchants, it)?.let { s -> details.add(L.t("merchant") + " · " + s) }
        }
        if (r.tagIds.isNotEmpty()) {
            val names = r.tagIds.mapNotNull { id -> itemName(session.context.tags, id) }
            if (names.isNotEmpty()) details.add(L.t("tags") + " · " + names.joinToString("、"))
        }
        if (r.note.isNotEmpty()) details.add(L.t("note") + " · " + r.note)
        for (line in details) {
            card.addView(
                txt(line, TypeRole.BodyMedium.size, c.onSurface).apply {
                    maxLines = if (line.startsWith(L.t("note") + " ")) 5 else 2
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, dp(Space.xs), 0, 0)
                }
            )
        }
        if (r.ignored.isNotEmpty()) {
            card.addView(
                txt(ignoredText(r), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                    setPadding(0, dp(Space.s), 0, 0)
                }
            )
        }

        if (r.valid) {
            card.addView(
                pill(L.t("edit"), false) { openRowEditor(session, r) },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(Space.s)
                    gravity = Gravity.END
                }
            )
        } else {
            card.addView(
                pill(L.t("ai_manual_fill"), true) { openManualEditor(session, r) },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(Space.m)
                    gravity = Gravity.START
                }
            )
        }
        return card
    }

    // ------------------------------------------------------------ labels / text

    private fun typeLabel(kind: AiKind?): String = when (kind) {
        AiKind.EXPENSE -> L.t("expense")
        AiKind.INCOME -> L.t("income")
        AiKind.TRANSFER -> L.t("transfer")
        null -> "—"
    }

    private fun amountText(r: AiRecord): String =
        r.amountMinor?.let { moneyText(it, store.currency) }
            ?: r.amountRaw?.takeIf { it.isNotEmpty() } ?: "—"

    private fun categoryName(c: AiContext, id: Long): String =
        (c.expenseCategories + c.incomeCategories).firstOrNull { it.id == id }?.label ?: "—"

    private fun accountName(c: AiContext, id: Long): String =
        c.accounts.firstOrNull { it.id == id }?.let { aiAccountPromptName(it, c.accounts) } ?: "—"

    private fun itemName(items: List<AiItem>, id: Long): String? = items.firstOrNull { it.id == id }?.label

    private fun ignoredText(r: AiRecord): String {
        val parts = r.ignored.map { x ->
            val label = when (x.field) {
                "time" -> L.t("time")
                "discount", "discount.note" -> L.t("discount")
                "not_in_budget" -> L.t("not_in_budget")
                "project" -> L.t("project")
                "merchant" -> L.t("merchant")
                "tags" -> L.t("tags")
                "note" -> L.t("note")
                else -> x.field
            }
            if (x.value.isBlank()) label else label + "「" + x.value + "」"
        }
        return L.t("ai_ignored_prefix") + " " + parts.joinToString("；")
    }

    private fun fieldLabel(field: String): String = when (field) {
        "type" -> L.t("imp_kind")
        "amount" -> L.t("amount")
        "date" -> L.t("date")
        "category" -> L.t("category")
        "account" -> L.t("account")
        "from_account" -> L.t("transfer_from_short")
        "to_account" -> L.t("transfer_to_short")
        else -> field
    }

    private fun reasonText(issue: AiIssue): String {
        val field = fieldLabel(issue.field)
        val value = issue.value.ifEmpty { L.t("none") }
        return when (issue.code) {
            AiIssueCode.MISSING -> String.format(L.t("ai_reason_missing"), field)
            AiIssueCode.INVALID -> String.format(L.t("ai_reason_invalid"), field, value)
            AiIssueCode.UNSUPPORTED_TYPE -> String.format(L.t("ai_reason_unsupported_type"), value)
            AiIssueCode.UNMATCHED -> String.format(L.t("ai_reason_unmatched"), field, value)
            AiIssueCode.AMBIGUOUS -> String.format(L.t("ai_reason_ambiguous"), field, value)
            AiIssueCode.SAME_ACCOUNTS -> L.t("ai_reason_same_accounts")
            AiIssueCode.NOT_OBJECT -> L.t("ai_reason_not_object")
        }
    }

    // ------------------------------------------------------------ batch import

    private fun confirmImport(session: AiImportSession) = act.run {
        val env = session.envelope
        val rows = env.records.filter { it.valid && it.index in session.selected }
        if (rows.isEmpty()) {
            toast(L.t("ai_import_none"))
            return@run
        }
        MdDialog(this, c)
            .title(L.t("ai_confirm_title"))
            .body(String.format(L.t("ai_confirm_body"), rows.size))
            .negative(L.t("cancel"))
            .positive(L.t("ai_import_action")) { doImport(session, rows) }
            .show()
    }

    private fun doImport(session: AiImportSession, rows: List<AiRecord>) = act.run {
        try {
            store.backupJson("import")
        } catch (e: Exception) {
            // 备份失败不拦导入；写入仍在单事务内。
        }
        val accMap = store.accountMap()
        val knownTags = session.context.tags.map { it.id }.toSet()
        val now = System.currentTimeMillis()
        var added = 0
        try {
            val db = store.db.writableDatabase
            db.beginTransaction()
            try {
                for (r in rows) {
                    if (!r.valid || r.amountMinor == null || r.date == null) throw IllegalStateException("invalid ai row")
                    val date = r.date.toString()
                    val base = when (r.kind) {
                        AiKind.TRANSFER -> {
                            val from = accMap[r.fromAccountId] ?: throw IllegalStateException("missing from account")
                            val to = accMap[r.toAccountId] ?: throw IllegalStateException("missing to account")
                            if (from.id == to.id) throw IllegalStateException("same transfer account")
                            Ledger.transfer(date, r.amountMinor, from, to, r.note)
                        }
                        AiKind.INCOME -> {
                            val cat = accMap[r.categoryId] ?: throw IllegalStateException("missing category")
                            val acc = accMap[r.accountId] ?: throw IllegalStateException("missing account")
                            Ledger.income(
                                date, r.amountMinor, cat.id, acc.id, r.note,
                                r.projectId, r.merchantId, acc.ledgerType
                            )
                        }
                        AiKind.EXPENSE, null -> {
                            val cat = accMap[r.categoryId] ?: throw IllegalStateException("missing category")
                            val acc = accMap[r.accountId] ?: throw IllegalStateException("missing account")
                            Ledger.expense(
                                date, r.amountMinor, cat.id, acc.id, r.note,
                                r.projectId, r.merchantId, acc.ledgerType
                            )
                        }
                    }
                    val expense = r.kind == AiKind.EXPENSE
                    val entry = base.copy(
                        discountMinor = if (expense) r.discountMinor else 0L,
                        discountNote = if (expense) r.discountNote else "",
                        notInBudget = expense && r.notInBudget,
                        timeMin = r.time,
                        baseCurrency = store.baseCurrency,
                        updatedAt = now
                    )
                    val err = Ledger.validate(entry, accMap)
                    if (err != null) throw IllegalStateException("invalid entry: $err")
                    val id = store.addEntry(entry)
                    val tags = r.tagIds.filter { it in knownTags }
                    if (tags.isNotEmpty()) store.setEntryTags(id, tags)
                    added++
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } catch (e: Exception) {
            toast(L.t("ai_import_fail"))
            return@run
        }
        aiImportSession = null
        val dest = if (pageOrigin != ImportPage.PAGE_ID) pageOrigin else 2
        MdDialog(this, c)
            .title(L.t("ai_import_done_title"))
            .body(String.format(L.t("ai_import_result"), added))
            .positive(L.t("ok")) { }
            // 确认或返回都必须离开已失效的预览页，防止旧闭包被再次点击造成重复导入。
            .onDismiss { showPage(dest, PageAnim.SLIDE_BACK) }
            .show()
    }

    // ------------------------------------------------------------ valid-row editor

    private fun switchKind(r: AiRecord, k: AiKind, c: AiContext): AiRecord {
        if (r.kind == k) return r
        return when (k) {
            AiKind.TRANSFER -> {
                val from = r.fromAccountId ?: r.accountId ?: c.accounts.firstOrNull()?.id
                val to = r.toAccountId ?: c.accounts.firstOrNull { it.id != from }?.id
                r.copy(
                    kind = k, categoryId = null, accountId = null,
                    fromAccountId = from, toAccountId = to,
                    projectId = null, merchantId = null,
                    discountMinor = 0L, discountNote = "", notInBudget = false
                )
            }
            else -> {
                var x = r.copy(
                    kind = k,
                    accountId = r.accountId ?: r.fromAccountId ?: c.accounts.firstOrNull()?.id,
                    fromAccountId = null, toAccountId = null
                )
                if (x.categoryId == null || c.categories(k).none { it.id == x.categoryId }) {
                    x = x.copy(categoryId = c.categories(k).firstOrNull()?.id)
                }
                if (k != AiKind.EXPENSE) {
                    x = x.copy(discountMinor = 0L, discountNote = "", notInBudget = false)
                }
                x
            }
        }
    }

    private fun openRowEditor(session: AiImportSession, original: AiRecord) = act.run {
        var cur = original
        val context = session.context
        val content = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        fun editText(
            title: String, initial: String, numeric: Boolean, multiline: Boolean = false,
            onText: (String) -> Unit
        ) {
            val inp = dialogs.fieldInput(initial, numeric = numeric)
            if (multiline) {
                inp.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                inp.isSingleLine = false
                inp.minLines = 3
                inp.gravity = Gravity.TOP or Gravity.START
                inp.setPadding(dp(Space.l), dp(Space.m), dp(Space.l), dp(Space.m))
            }
            MdDialog(this, c)
                .title(title).content(inp)
                .negative(L.t("cancel"))
                .positive(L.t("save")) { onText(inp.text.toString().trim()) }
                .show()
        }

        val notBudgetHolder = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        var refreshRows: () -> Unit = {}

        fun refreshNotBudget() {
            notBudgetHolder.removeAllViews()
            notBudgetHolder.addView(ctx.m3CheckRow(L.t("not_in_budget"), cur.notInBudget, c) {
                cur = cur.copy(notInBudget = !cur.notInBudget)
                refreshNotBudget()
            })
        }

        lateinit var typeRow: LinearLayout
        lateinit var amountRow: LinearLayout
        lateinit var dateRow: LinearLayout
        lateinit var timeRow: LinearLayout
        lateinit var catRow: LinearLayout
        lateinit var accRow: LinearLayout
        lateinit var fromRow: LinearLayout
        lateinit var toRow: LinearLayout
        lateinit var projectRow: LinearLayout
        lateinit var merchantRow: LinearLayout
        lateinit var tagsRow: LinearLayout
        lateinit var discountRow: LinearLayout
        lateinit var discountNoteRow: LinearLayout
        lateinit var noteRow: LinearLayout

        // type
        typeRow = fieldRow(L.t("imp_kind"), typeLabel(cur.kind)) {
            val kinds = listOf(AiKind.EXPENSE, AiKind.INCOME, AiKind.TRANSFER)
            MdDialog(this, c).title(L.t("imp_kind"))
                .items(kinds.map { typeLabel(it) }, kinds.indexOf(cur.kind)) { i ->
                    if (i in kinds.indices) {
                        cur = switchKind(cur, kinds[i], context)
                        refreshRows()
                    }
                }
                .negative(L.t("cancel")).show()
        }
        content.addView(typeRow)

        // amount
        amountRow = fieldRow(L.t("amount"), amountText(cur)) {
            val inp = dialogs.fieldInput(
                cur.amountMinor?.let { majorText(it, context.currencyDecimals) } ?: "", numeric = true
            )
            MdDialog(this, c)
                .title(L.t("amount")).content(inp)
                .negative(L.t("cancel"))
                .positiveGuard {
                    val v = AiImport.parseMajor(inp.text.toString().trim(), context.currencyDecimals)
                    if (v == null || v <= 0L) {
                        toast(L.t("invalid_amount"))
                        false
                    } else true
                }
                .positive(L.t("save")) {
                    val v = AiImport.parseMajor(inp.text.toString().trim(), context.currencyDecimals)
                    if (v != null && v > 0L) {
                        cur = cur.copy(amountMinor = v)
                        amountRowValue(amountRow, amountText(cur))
                    }
                }
                .show()
        }
        content.addView(amountRow)

        // date
        dateRow = fieldRow(L.t("date"), cur.date?.toString() ?: (cur.dateRaw ?: "—")) {
            val picker = MiniDatePicker(this, c, cur.date ?: LocalDate.now()) { d ->
                cur = cur.copy(date = d)
                dateRowValue(dateRow, d.toString())
            }
            MdDialog(this, c).title(L.t("date")).content(picker)
                .negative(L.t("cancel")).positive(L.t("done")) { }.show()
        }
        content.addView(dateRow)

        // time
        timeRow = fieldRow(L.t("time"), cur.time.ifEmpty { "—" }) {
            editText(L.t("time"), cur.time, numeric = false) { s ->
                val norm = normalizeEditorTime(s)
                if (norm == null) toast(L.t("time"))
                else {
                    cur = cur.copy(time = norm)
                    timeRowValue(timeRow, norm.ifEmpty { "—" })
                }
            }
        }
        content.addView(timeRow)

        // category
        catRow = fieldRow(L.t("category"), categoryName(context, cur.categoryId ?: -1L)) {
            val opts = context.categories(cur.kind ?: AiKind.EXPENSE)
            val idx = opts.indexOfFirst { it.id == cur.categoryId }
            MdDialog(this, c).title(L.t("category")).items(opts.map { it.label }, idx) { i ->
                if (i in opts.indices) {
                    cur = cur.copy(categoryId = opts[i].id)
                    catRowValue(catRow, opts[i].label)
                }
            }.negative(L.t("cancel")).show()
        }
        content.addView(catRow)

        // account
        accRow = fieldRow(L.t("account"), accountName(context, cur.accountId ?: -1L)) {
            pickAccount(context, cur.accountId) { id ->
                cur = cur.copy(accountId = id)
                accRowValue(accRow, accountName(context, id))
            }
        }
        content.addView(accRow)

        fromRow = fieldRow(L.t("transfer_from_short"), accountName(context, cur.fromAccountId ?: -1L)) {
            pickAccount(context, cur.fromAccountId) { id ->
                cur = cur.copy(fromAccountId = id)
                fromRowValue(fromRow, accountName(context, id))
            }
        }
        content.addView(fromRow)
        toRow = fieldRow(L.t("transfer_to_short"), accountName(context, cur.toAccountId ?: -1L)) {
            pickAccount(context, cur.toAccountId) { id ->
                cur = cur.copy(toAccountId = id)
                toRowValue(toRow, accountName(context, id))
            }
        }
        content.addView(toRow)

        // project / merchant
        projectRow = fieldRow(L.t("project"), cur.projectId?.let { itemName(context.projects, it) } ?: "—") {
            pickRef(L.t("project"), context.projects, cur.projectId) { id ->
                cur = cur.copy(projectId = id, ignored = cur.ignored.filter { it.field != "project" })
                projectRowValue(projectRow, id?.let { itemName(context.projects, it) } ?: "—")
            }
        }
        content.addView(projectRow)
        merchantRow = fieldRow(L.t("merchant"), cur.merchantId?.let { itemName(context.merchants, it) } ?: "—") {
            pickRef(L.t("merchant"), context.merchants, cur.merchantId) { id ->
                cur = cur.copy(merchantId = id, ignored = cur.ignored.filter { it.field != "merchant" })
                merchantRowValue(merchantRow, id?.let { itemName(context.merchants, it) } ?: "—")
            }
        }
        content.addView(merchantRow)

        // tags
        tagsRow = fieldRow(L.t("tags"), tagText(context, cur.tagIds)) {
            pickTags(cur.tagIds.toSet()) { ids ->
                cur = cur.copy(tagIds = ids.toList(), ignored = cur.ignored.filter { it.field != "tags" })
                tagsRowValue(tagsRow, tagText(context, cur.tagIds))
            }
        }
        content.addView(tagsRow)

        // discount (expense only)
        discountRow = fieldRow(L.t("discount"), cur.discountMinor.takeIf { it > 0 }?.let {
            moneyText(it, store.currency)
        } ?: "—") {
            val inp = dialogs.fieldInput(
                cur.discountMinor.takeIf { it > 0 }?.let { majorText(it, context.currencyDecimals) } ?: "0",
                numeric = true
            )
            MdDialog(this, c).title(L.t("discount")).content(inp)
                .negative(L.t("cancel"))
                .positiveGuard {
                    val raw = inp.text.toString().trim()
                    val v = if (raw.isEmpty() || raw == "0") 0L else AiImport.parseMajor(raw, context.currencyDecimals)
                    if (v == null || v < 0L) {
                        toast(L.t("invalid_amount"))
                        false
                    } else true
                }
                .positive(L.t("save")) {
                    val raw = inp.text.toString().trim()
                    val v = if (raw.isEmpty() || raw == "0") 0L else AiImport.parseMajor(raw, context.currencyDecimals)
                    if (v != null && v >= 0L) {
                        cur = cur.copy(
                            discountMinor = v,
                            ignored = cur.ignored.filter { it.field != "discount" && it.field != "discount.note" }
                        )
                        discountRowValue(
                            discountRow,
            if (v > 0) moneyText(v, store.currency) else "—"
                        )
                    }
                }
                .show()
        }
        content.addView(discountRow)
        discountNoteRow = fieldRow(
            L.t("discount_note_hint"), cur.discountNote.ifEmpty { "—" }
        ) {
            editText(L.t("discount"), cur.discountNote, numeric = false) { s ->
                cur = cur.copy(discountNote = s)
                discountNoteRowValue(discountNoteRow, s.ifEmpty { "—" })
            }
        }
        content.addView(discountNoteRow)
        content.addView(notBudgetHolder)
        refreshNotBudget()

        // note
        noteRow = fieldRow(L.t("note"), cur.note.replace("\n", " ").ifEmpty { "—" }) {
            editText(L.t("note"), cur.note, numeric = false, multiline = true) { s ->
                cur = cur.copy(note = s)
                noteRowValue(noteRow, s.replace("\n", " ").ifEmpty { "—" })
            }
        }
        content.addView(noteRow)

        refreshRows = {
            val transfer = cur.kind == AiKind.TRANSFER
            val expense = cur.kind == AiKind.EXPENSE
            catRow.visibility = if (transfer) View.GONE else View.VISIBLE
            accRow.visibility = if (transfer) View.GONE else View.VISIBLE
            fromRow.visibility = if (transfer) View.VISIBLE else View.GONE
            toRow.visibility = if (transfer) View.VISIBLE else View.GONE
            projectRow.visibility = if (transfer) View.GONE else View.VISIBLE
            merchantRow.visibility = if (transfer) View.GONE else View.VISIBLE
            discountRow.visibility = if (expense) View.VISIBLE else View.GONE
            discountNoteRow.visibility = if (expense) View.VISIBLE else View.GONE
            notBudgetHolder.visibility = if (expense) View.VISIBLE else View.GONE
            typeRowValue(typeRow, typeLabel(cur.kind))
            catRowValue(catRow, categoryName(context, cur.categoryId ?: -1L))
            accRowValue(accRow, accountName(context, cur.accountId ?: -1L))
            fromRowValue(fromRow, accountName(context, cur.fromAccountId ?: -1L))
            toRowValue(toRow, accountName(context, cur.toAccountId ?: -1L))
            projectRowValue(projectRow, cur.projectId?.let { itemName(context.projects, it) } ?: "—")
            merchantRowValue(merchantRow, cur.merchantId?.let { itemName(context.merchants, it) } ?: "—")
            discountRowValue(
                discountRow,
                cur.discountMinor.takeIf { it > 0 }?.let {
            moneyText(it, store.currency)
                } ?: "—"
            )
            discountNoteRowValue(discountNoteRow, cur.discountNote.ifEmpty { "—" })
            refreshNotBudget()
        }
        refreshRows()

        val scroll = ScrollView(ctx).apply {
            isFillViewport = true
            addView(content)
        }
        MdDialog(this, c)
            .title(L.t("ai_row_edit"))
            .content(scroll, 500f)
            .negative(L.t("cancel"))
            .positiveGuard {
                when {
                    cur.kind == AiKind.TRANSFER && cur.fromAccountId == cur.toAccountId -> {
                        toast(L.t("ai_reason_same_accounts"))
                        false
                    }
                    cur.kind != AiKind.TRANSFER &&
                        (cur.categoryId == null || cur.accountId == null) -> {
                        toast(L.t("ai_import_none"))
                        false
                    }
                    cur.amountMinor == null || cur.date == null -> {
                        toast(L.t("invalid_amount"))
                        false
                    }
                    else -> true
                }
            }
            .positive(L.t("save")) {
                val updated = cur.copy(
                    reasons = emptyList(),
                    kind = cur.kind ?: AiKind.EXPENSE
                )
                session.envelope = AiImport.replaceRecord(session.envelope, updated, session.existing)
                showPage(ImportPage.PAGE_ID)
            }
            .show()
    }

    private fun pickAccount(context: AiContext, current: Long?, onPick: (Long) -> Unit) = act.run {
        val labels = context.accounts.map { aiAccountPromptName(it, context.accounts) }
        val idx = context.accounts.indexOfFirst { it.id == current }
        MdDialog(this, c).title(L.t("account")).items(labels, idx) { i ->
            if (i in context.accounts.indices) onPick(context.accounts[i].id)
        }.negative(L.t("cancel")).show()
    }

    private fun pickRef(title: String, items: List<AiItem>, current: Long?, onPick: (Long?) -> Unit) = act.run {
        val labels = listOf(L.t("none")) + items.map { it.label }
        val idx = if (current == null) 0 else items.indexOfFirst { it.id == current } + 1
        MdDialog(this, c).title(title).items(labels, idx) { i ->
            onPick(if (i <= 0) null else items.getOrNull(i - 1)?.id)
        }.negative(L.t("cancel")).show()
    }

    private fun pickTags(initial: Set<Long>, onDone: (Set<Long>) -> Unit) = act.run {
        val chosen = LinkedHashSet(initial)
        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(Space.l), dp(Space.xs), dp(Space.l), dp(Space.xs))
        }
        fun rebuild() {
            column.removeAllViews()
            if (store.tags().isEmpty()) {
                column.addView(txt(L.t("tags_empty"), TypeRole.BodySmall.size, c.onSurfaceVariant))
            }
            for (tag in store.tags()) {
                column.addView(ctx.m3CheckRow(tag.name, tag.id in chosen, c) {
                    if (tag.id in chosen) chosen.remove(tag.id) else chosen.add(tag.id)
                    rebuild()
                })
            }
        }
        rebuild()
        val sv = ScrollView(this).apply { isFillViewport = true; addView(column) }
        MdDialog(this, c).title(L.t("tags")).content(sv, 360f)
            .negative(L.t("cancel"))
            .positive(L.t("save")) { onDone(chosen) }
            .show()
    }

    private fun normalizeEditorTime(s: String): String? {
        if (s.isEmpty()) return ""
        val m = Regex("^([01]?\\d|2[0-3]):([0-5]\\d)$").matchEntire(s) ?: return null
        return String.format(Locale.US, "%02d:%s", m.groupValues[1].toInt(), m.groupValues[2])
    }

    private fun majorText(minor: Long, decimals: Int): String =
        BigDecimal.valueOf(minor).movePointLeft(decimals).setScale(decimals).toPlainString()

    private fun tagText(context: AiContext, ids: List<Long>): String {
        val names = ids.mapNotNull { id -> itemName(context.tags, id) }
        return if (names.isEmpty()) "—" else names.joinToString("、")
    }

    // 字段行值的 setter 们（TextView 在 fieldRow 里是第 2 个 child）。
    private fun fieldValue(row: LinearLayout): TextView? = row.getChildAt(1) as? TextView
    private fun typeRowValue(row: LinearLayout, v: String) = fieldValue(row)?.let { it.text = v }
    private fun amountRowValue(row: LinearLayout, v: String) = fieldValue(row)?.let { it.text = v }
    private fun dateRowValue(row: LinearLayout, v: String) = fieldValue(row)?.let { it.text = v }
    private fun timeRowValue(row: LinearLayout, v: String) = fieldValue(row)?.let { it.text = v }
    private fun catRowValue(row: LinearLayout, v: String) = fieldValue(row)?.let { it.text = v }
    private fun accRowValue(row: LinearLayout, v: String) = fieldValue(row)?.let { it.text = v }
    private fun fromRowValue(row: LinearLayout, v: String) = fieldValue(row)?.let { it.text = v }
    private fun toRowValue(row: LinearLayout, v: String) = fieldValue(row)?.let { it.text = v }
    private fun projectRowValue(row: LinearLayout, v: String) = fieldValue(row)?.let { it.text = v }
    private fun merchantRowValue(row: LinearLayout, v: String) = fieldValue(row)?.let { it.text = v }
    private fun tagsRowValue(row: LinearLayout, v: String) = fieldValue(row)?.let { it.text = v }
    private fun discountRowValue(row: LinearLayout, v: String) = fieldValue(row)?.let { it.text = v }
    private fun discountNoteRowValue(row: LinearLayout, v: String) = fieldValue(row)?.let { it.text = v }
    private fun noteRowValue(row: LinearLayout, v: String) = fieldValue(row)?.let { it.text = v }

    // ------------------------------------------------------------ manual editor

    private fun openManualEditor(session: AiImportSession, r: AiRecord) = act.run {
        session.manualOpenKey = r.index
        val accs = store.accounts()
        val wallets = accs.filter { it.leaf && !it.archived && it.isBalanceSide }
        val cash = wallets.firstOrNull { it.name == "现金" } ?: wallets.firstOrNull()
        val k = r.kind
        panes.openEditor(
            r = null, origin = null, entryId = -1L, returnPage = ImportPage.PAGE_ID,
            prefill = {
                draftIncome = k == AiKind.INCOME
                draftTransfer = k == AiKind.TRANSFER
                draftDate = r.date ?: LocalDate.now()
                draftTime = r.time
                draftNote = r.note
                draftProjectId = r.projectId
                draftMerchantId = r.merchantId
                draftTagIds.clear()
                draftTagIds.addAll(r.tagIds)
                draftDiscount = if (k == AiKind.EXPENSE) r.discountMinor else 0L
                draftDiscountNote = if (k == AiKind.EXPENSE) r.discountNote else ""
                draftNotInBudget = k == AiKind.EXPENSE && r.notInBudget
                draftRateMicro = 0L
                draftSplit = false
                draftSplitFromSimple = false
                draftLegs = emptyList()
                draftAccountGroup = null
                amountText = r.amountMinor?.let { majorText(it, session.context.currencyDecimals) } ?: ""
                if (k == AiKind.TRANSFER) {
                    draftCatId = 0L
                    draftAccountId = r.fromAccountId?.takeIf { id -> wallets.any { it.id == id } }
                        ?: cash?.id ?: 0L
                    draftToAccountId = r.toAccountId?.takeIf { id ->
                        id != draftAccountId && wallets.any { it.id == id }
                    } ?: wallets.firstOrNull { it.id != draftAccountId }?.id ?: 0L
                } else {
                    val type = if (draftIncome) AccType.INCOME else AccType.EXPENSE
                    draftCatId = r.categoryId?.takeIf { id ->
                        accs.any { it.id == id && it.leaf && it.isExpenseSide && it.type == type }
                    } ?: CategoryOrder.defaultCategory(accs, type)
                    draftAccountId = r.accountId?.takeIf { id -> wallets.any { it.id == id } }
                        ?: cash?.id ?: 0L
                    draftToAccountId = 0L
                }
            },
            viaTransform = false
        )
    }

    // ------------------------------------------------------------ small UI helpers

    private fun section(title: String, trailing: String = "", top: Float = Space.xl): LinearLayout =
        with(Components) { ctx.m3SectionHeader(title, trailing, c) }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = act.dp(top)
                bottomMargin = act.dp(Space.m)
            }
        }

    private fun hint(s: String): TextView = act.txt(s, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
        setPadding(act.dp(Space.xs), act.dp(Space.xs), act.dp(Space.xs), 0)
    }

    private fun banner(text: String, bg: Int, fg: Int): TextView =
        act.txt(text, TypeRole.BodySmall.size, fg).apply {
            background = ctx.roundBg(bg, Shape.L)
            setPadding(act.dp(Space.m), act.dp(Space.s), act.dp(Space.m), act.dp(Space.s))
        }

    private fun pill(text: String, filled: Boolean, onClick: () -> Unit): TextView =
        act.txt(
            text, TypeRole.LabelLarge.size,
            if (filled) c.onPrimary else c.primary, heavy = true
        ).apply {
            gravity = Gravity.CENTER
            minHeight = act.dp(Size.button)
            setPadding(act.dp(Space.l), 0, act.dp(Space.l), 0)
            background = ctx.rippleBg(
                if (filled) c.primary else c.secondaryContainer, Shape.FULL,
                withAlpha(if (filled) c.onPrimary else c.onSecondaryContainer, StateLayer.PRESSED)
            )
            isClickable = true
            setOnClickListener { onClick() }
            with(Components) { pressScale(0.97f) }
        }

    private fun fieldRow(labelText: String, value: String, onClick: () -> Unit): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = act.dp(Size.listRowMin)
            setPadding(0, act.dp(Space.xs), 0, act.dp(Space.xs))
            isClickable = true
            background = ctx.rippleBg(0x00000000, Shape.S, withAlpha(c.onSurface, StateLayer.PRESSED))
            setOnClickListener { onClick() }
        }
        row.addView(
            act.txt(labelText, TypeRole.BodyMedium.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(act.dp(Space.xxl * 3.5f), ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        row.addView(
            act.txt(value, TypeRole.BodyMedium.size, c.onSurface).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(act.txt("›", TypeRole.TitleMedium.size, c.onSurfaceVariant))
        return row
    }
}
