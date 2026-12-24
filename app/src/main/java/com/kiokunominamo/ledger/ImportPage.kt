package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** 外部导入预览的筛选。 */
enum class ImportFilter { ALL, INCLUDE, SKIP, DUPLICATE, WARN }

/** 导入页的 Activity 级会话：切页 / 旋转 / 弹窗回来都不丢草稿、选择与滚动位置。 */
internal class ImportSession {
    var external: ImportDraft? = null
    var originalExternal: ImportDraft? = null
    var undo: ArrayDeque<ImportDraft> = ArrayDeque()
    var kioku: MBundle? = null
    var kiokuPlan: KiokuImportPlan? = null
    var kiokuOriginal: MBundle? = null
    var kiokuExclude: MutableSet<String> = mutableSetOf()
    var page: Int = 0
    var filter: ImportFilter = ImportFilter.ALL
    var selected: MutableSet<String> = mutableSetOf()
    var scrollY: Int = 0
    var kiokuUndo: ArrayDeque<MBundle> = ArrayDeque()
}

/**
 * 导入 / 导出中心（3.92，页面 id 12）。
 *
 * 顶层：四个来源卡片（Kioku 无损 ZIP 包 / Sprouts CSV / 支付宝 CSV / 微信 XLSX）。
 * 外部来源预览：分页列表 + 跨页选择 + 单笔编辑 + 批量只改维度 / 纳入状态 +
 * 账户映射（含新建账户的币种 / 类型 / 汇率）。
 * Kioku 包：整本账本摘要 + 逐笔新增 / 更新 / 不变 / 保留本地 + 可选排除。
 */
class ImportPage(
    private val act: MainActivity,
    private val c: Colors,
    private val store: Store
) {
    private val ctx: Context = act
    private val pageSize = 25

    companion object {
        const val PAGE_ID = 12

        fun openPicker(act: MainActivity, kind: String) {
            act.importPick = kind
            if (act.importSession == null) act.importSession = ImportSession()
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                runCatching {
                    putExtra(
                        android.provider.DocumentsContract.EXTRA_INITIAL_URI,
                        android.provider.DocumentsContract.buildDocumentUri(
                            "com.android.externalstorage.documents", "primary:Download"
                        )
                    )
                }
            }
            try {
                act.startActivityForResult(intent, act.REQ_IMPORT)
            } catch (e: Exception) {
                act.toast(L.t("import_fail"))
            }
        }

        /** SAF 回调：读文件 → 解析 → 建会话 → 打开预览页。同步读取（样本 ≤ 250KB）。 */
        fun onFilePicked(act: MainActivity, uri: Uri) {
            val kind = act.importPick
            act.importPick = ""
            if (kind.isEmpty()) return
            val name = try {
                act.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            } catch (e: Exception) { null } ?: uri.lastPathSegment ?: "import"
            val bytes = try {
                act.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            } catch (e: Exception) { null }
            if (bytes == null || bytes.isEmpty()) {
                act.toast(L.t("import_fail"))
                return
            }
            // 实验性 AI 导入：.json / .txt 文件先解码为文本，再走严格信封提取与草稿预览。
            if (kind == "ai") {
                AiImportPage.startFromText(act, bytes.toString(Charsets.UTF_8), name)
                return
            }
            val session = ImportSession()
            try {
                if (kind == "kioku") {
                    val b = KiokuBundle.read(bytes)
                    session.kioku = b
                    session.kiokuOriginal = b
                    session.kiokuPlan = KiokuImport.preview(act.store, b)
                } else {
                    val source = when (kind) {
                        "sprouts" -> ImportSource.SPROUTS
                        "alipay" -> ImportSource.ALIPAY
                        else -> ImportSource.WECHAT
                    }
                    val d = ImportOps.prepare(act.store, source, bytes, name)
                    session.external = d
                    session.originalExternal = d
                }
            } catch (e: Exception) {
                act.toast(L.t("import_fail"))
                return
            }
            act.importSession = session
            act.showPage(PAGE_ID)
        }
    }

    fun build(): View {
        // AI 草稿是独立会话；旧 importSession 保持原样，清空后回到普通导入中心。
        act.aiImportSession?.let { return AiImportPage(act, c, store).build(it) }
        val (sv, col) = act.pageScroll()
        sv.setOnScrollChangeListener { _, _, y, _, _ -> act.importSession?.scrollY = y }
        val session = act.importSession
        when {
            session == null || (session.external == null && session.kioku == null) -> sourceChooser(col)
            session.kioku != null -> buildKioku(col, session)
            else -> buildExternal(col, session, session.external!!)
        }
        sv.post {
            val y = act.importSession?.scrollY ?: 0
            if (y > 0) sv.scrollTo(0, y)
        }
        return sv
    }

    // ================================================================ 来源选择

    private fun sourceChooser(col: LinearLayout) {
        col.addView(section(L.t("import_choose_source"), top = 0f))
        col.addView(hint(L.t("import_choose_source_hint")))
        val cards = listOf(
            Triple("kioku", L.t("import_source_kioku"), L.t("import_source_kioku_desc")),
            Triple("sprouts", L.t("import_source_sprouts"), L.t("import_source_sprouts_desc")),
            Triple("alipay", L.t("import_source_alipay"), L.t("import_source_alipay_desc")),
            Triple("wechat", L.t("import_source_wechat"), L.t("import_source_wechat_desc"))
        )
        for ((kind, title, desc) in cards) {
            val card = with(Components) { ctx.m3Card(c.surfaceContainerLow) }.apply {
                isClickable = true
                background = ctx.rippleBg(c.surfaceContainerLow, Shape.XL, withAlpha(c.onSurface, StateLayer.PRESSED))
                setOnClickListener { openPicker(act, kind) }
                with(Components) { pressScale(0.985f) }
            }
            card.addView(act.txt(title, TypeRole.TitleMedium.size, c.onSurface, heavy = true))
            card.addView(
                act.txt(desc, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                    setPadding(0, act.dp(Space.xs), 0, 0)
                }
            )
            col.addView(card, act.lpw(top = Space.m))
        }
        // 实验性 AI 账单导入。App 不调用模型：只生成提示词、接收 JSON 信封并做确定性校验。
        col.addView(section(L.t("ai_import_section"), top = Space.xl))
        col.addView(hint(L.t("ai_import_hint")))
        val aiCard = with(Components) { ctx.m3Card(c.surfaceContainerLow) }
        aiCard.addView(
            with(Components) {
                ctx.m3Button(
                    L.t("ai_copy_prompt"), Components.ButtonStyle.FILLED, c
                ) { AiImportPage.openPromptBuilder(act) }
            },
            act.lpw(top = Space.s)
        )
        aiCard.addView(
            with(Components) {
                ctx.m3Button(
                    L.t("ai_import_clipboard"), Components.ButtonStyle.TONAL, c,
                    iconRes = R.drawable.ui_import
                ) { AiImportPage.importFromClipboard(act) }
            },
            act.lpw(top = Space.s)
        )
        aiCard.addView(
            with(Components) {
                ctx.m3Button(
                    L.t("ai_import_file"), Components.ButtonStyle.TEXT, c
                ) { openPicker(act, "ai") }
            },
            act.lpw(top = Space.s)
        )
        col.addView(aiCard, act.lpw(top = Space.m))
        col.addView(hint(L.t("import_choose_source_footer")), act.lpw(top = Space.m))
    }

    // ================================================================ 外部来源预览

    private fun buildExternal(col: LinearLayout, session: ImportSession, draft: ImportDraft) {
        val valMap = ImportDraftBuilder.validate(draft)
        val warningsOf: (ImportRow) -> List<String> = { r ->
            (r.warnings + valMap[r.key].orEmpty()).distinct()
        }
        val included = draft.rows.filter { it.include && it.duplicateEntryUid.isEmpty() && valMap[it.key].orEmpty().isEmpty() }
        val dupCount = draft.rows.count { it.duplicateEntryUid.isNotEmpty() }
        val warnCount = draft.rows.count { r -> r.duplicateEntryUid.isEmpty() && valMap[r.key].orEmpty().isNotEmpty() }
        val skippedCount = draft.rows.count { r ->
            !r.include && r.duplicateEntryUid.isEmpty() && valMap[r.key].orEmpty().isEmpty()
        }

        // --- 文件摘要
        val info = with(Components) { ctx.m3Card(c.surfaceContainerLow) }
        info.addView(act.txt(draft.fileName, TypeRole.TitleMedium.size, c.onSurface, heavy = true).apply {
            maxLines = 2; ellipsize = TextUtils.TruncateAt.END
        })
        info.addView(
            act.txt(sourceTitle(draft.source) + " · " + draft.totalSourceRows + " " + L.t("imp_rows_unit"),
                TypeRole.BodySmall.size, c.onSurfaceVariant).apply { setPadding(0, act.dp(Space.xxs), 0, 0) }
        )
        val statRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        fun stat(label: String, value: String, color: Int) {
            val cell = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, act.dp(Space.s), 0, 0)
            }
            cell.addView(act.txt(value, TypeRole.TitleLarge.size, color, heavy = true))
            cell.addView(act.txt(label, TypeRole.LabelSmall.size, c.onSurfaceVariant))
            statRow.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        stat(L.t("imp_to_import"), included.size.toString(), c.primary)
        stat(L.t("imp_skipped"), skippedCount.toString(), c.onSurfaceVariant)
        stat(L.t("imp_duplicates"), dupCount.toString(), c.onSurfaceVariant)
        stat(L.t("imp_attention"), warnCount.toString(), if (warnCount > 0) c.error else c.onSurfaceVariant)
        info.addView(statRow)
        col.addView(info, act.lpw(top = Space.m))

        // 跳过说明
        val skipParts = ArrayList<String>()
        if (draft.skippedClosed > 0) skipParts.add(String.format(L.t("imp_skipped_closed"), draft.skippedClosed))
        if (draft.skippedNeutral > 0) skipParts.add(String.format(L.t("imp_skipped_neutral"), draft.skippedNeutral))
        if (draft.skippedUnsupported > 0) skipParts.add(String.format(L.t("imp_skipped_unsupported"), draft.skippedUnsupported))
        if (skipParts.isNotEmpty()) col.addView(hint(skipParts.joinToString(" · ")))
        if (draft.previousImports > 0) {
            col.addView(banner(String.format(L.t("imp_previous_imported"), draft.previousImports), c.tertiaryContainer, c.onTertiaryContainer), act.lpw(top = Space.m))
        }
        if (draft.notes.isNotEmpty()) col.addView(banner(draft.notes.joinToString("\n"), c.secondaryContainer, c.onSecondaryContainer), act.lpw(top = Space.m))

        // --- 账户映射
        col.addView(section(L.t("imp_accounts_section")))
        col.addView(hint(L.t("imp_accounts_hint")))
        if (draft.bindings.isEmpty()) {
            col.addView(hint(L.t("imp_accounts_none")))
        } else {
            val card = with(Components) { ctx.m3Card(c.surfaceContainerLow) }
            for (b in draft.bindings) {
                val target = draft.account(b.targetKey)
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = act.dp(Size.listRowTwoLine)
                    setPadding(0, act.dp(Space.s), 0, act.dp(Space.s))
                    isClickable = true
                    background = ctx.rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
                    setOnClickListener { openAccountChooser(session, b) }
                }
                val textCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                textCol.addView(act.txt(b.raw, TypeRole.BodyLarge.size, c.onSurface).apply {
                    maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                })
                val tLabel = target?.let { accountOptionLabel(draft, it) } ?: "—"
                textCol.addView(act.txt("→ " + tLabel + " · " + b.count, TypeRole.BodySmall.size, c.onSurfaceVariant))
                row.addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                if (target != null && target.existingId == null) {
                    val edit = pill(L.t("edit"), false) { openAccountEdit(session, target.key) }
                    row.addView(edit, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        leftMargin = act.dp(Space.s)
                    })
                }
                card.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            col.addView(card, act.lpw(top = Space.s))
        }

        // 转账开关
        if (draft.canToggleTransfers) {
            val tr = with(Components) {
                ctx.m3CheckRow(L.t("imp_transfers"), draft.includeTransfersDefault, c) {
                    val nd = ImportDraftBuilder.setTransfersEnabled(draft, !draft.includeTransfersDefault)
                    applyDraft(session, nd)
                }
            }
            col.addView(tr, act.lpw(top = Space.s))
            col.addView(hint(L.t("imp_transfers_hint")))
        }

        // --- 逐笔预览
        col.addView(section(L.t("imp_rows_section"), trailing = draft.rows.size.toString()))
        val filtered = filterRows(draft, valMap, session.filter)
        val pages = ((filtered.size + pageSize - 1) / pageSize).coerceAtLeast(1)
        if (session.page >= pages) session.page = pages - 1
        val pageRows = filtered.drop(session.page * pageSize).take(pageSize)

        // filters
        val chipRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val chipScroll = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false }
        fun chip(label: String, f: ImportFilter) {
            val v = with(Components) {
                ctx.m3InputChip(label, session.filter == f, {
                    session.filter = f
                    session.page = 0
                    session.scrollY = 0
                    act.showPage(PAGE_ID)
                }, c = c)
            }
            chipRow.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                rightMargin = act.dp(Space.xs)
            })
        }
        chip(L.t("all") + " " + draft.rows.size, ImportFilter.ALL)
        chip(L.t("imp_filter_include") + " " + included.size, ImportFilter.INCLUDE)
        chip(L.t("imp_filter_skip") + " " + skippedCount, ImportFilter.SKIP)
        chip(L.t("imp_filter_duplicate") + " " + dupCount, ImportFilter.DUPLICATE)
        chip(L.t("imp_filter_warn") + " " + warnCount, ImportFilter.WARN)
        chipScroll.addView(chipRow)
        col.addView(chipScroll, act.lpw(top = Space.s))

        // selection / undo 工具行
        val tools = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val selectedLabel = act.txt("", TypeRole.BodySmall.size, c.onSurfaceVariant)
        val bulkButtons = ArrayList<TextView>()
        fun bulkLabelText(): String = L.t("imp_bulk_edit") + " (" + session.selected.size + ")"
        fun refreshBulk() {
            selectedLabel.text = String.format(L.t("imp_selected"), session.selected.size)
            for (b in bulkButtons) {
                b.text = bulkLabelText()
                b.visibility = if (session.selected.isEmpty()) View.GONE else View.VISIBLE
            }
        }
        val selectAll = pill(L.t("imp_select_all"), false) {
            session.selected.addAll(filtered.map { it.key })
            for (b in bulkButtons) b.text = bulkLabelText()
            act.showPage(PAGE_ID)
        }
        tools.addView(selectAll)
        val clearSel = pill(L.t("imp_clear_selection"), false) {
            session.selected.clear()
            for (b in bulkButtons) b.text = bulkLabelText()
            refreshBulk()
            act.showPage(PAGE_ID)
        }
        tools.addView(clearSel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = act.dp(Space.xs) })
        tools.addView(selectedLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = act.dp(Space.s) })
        col.addView(tools, act.lpw(top = Space.s))

        fun addBulkBar() {
            val bar = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val bulk = pill(bulkLabelText(), true) { openBulk(session) }
            bulk.visibility = if (session.selected.isEmpty()) View.GONE else View.VISIBLE
            bulkButtons.add(bulk)
            bar.addView(bulk)
            if (session.undo.isNotEmpty()) {
                val undo = pill(L.t("imp_undo"), false) {
                    session.external = session.undo.removeLast()
                    session.selected.retainAll(session.external!!.rows.map { it.key }.toSet())
                    act.showPage(PAGE_ID)
                }
                bar.addView(undo, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = act.dp(Space.xs) })
            }
            if (session.undo.size >= 2 || (session.originalExternal != null && session.external != session.originalExternal)) {
                val reset = pill(L.t("imp_reset_all"), false) {
                    session.originalExternal?.let { session.external = it }
                    session.undo.clear()
                    session.selected.clear()
                    act.showPage(PAGE_ID)
                }
                bar.addView(reset, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = act.dp(Space.xs) })
            }
            col.addView(bar, act.lpw(top = Space.s))
        }
        addBulkBar()

        if (pageRows.isEmpty()) {
            col.addView(hint(L.t("no_match")), act.lpw(top = Space.m))
        } else {
            for (r in pageRows) {
                val card = rowCard(session, draft, r, warningsOf(r), bulkButtons, ::refreshBulk)
                col.addView(card, act.lpw(top = Space.s))
            }
        }

        // 分页
        val pager = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val prev = pill("‹", false) {
            if (session.page > 0) { session.page--; session.scrollY = 0; act.showPage(PAGE_ID) }
        }.apply { contentDescription = L.t("back") }
        prev.isEnabled = session.page > 0
        prev.alpha = if (session.page > 0) 1f else 0.35f
        val next = pill("›", false) {
            if (session.page < pages - 1) { session.page++; session.scrollY = 0; act.showPage(PAGE_ID) }
        }.apply { contentDescription = L.t("next") }
        next.isEnabled = session.page < pages - 1
        next.alpha = if (session.page < pages - 1) 1f else 0.35f
        val pageInfo = act.txt(
            String.format(L.t("imp_page"), session.page + 1, pages, filtered.size),
            TypeRole.BodySmall.size, c.onSurfaceVariant
        ).apply { gravity = Gravity.CENTER }
        pager.addView(prev)
        pager.addView(pageInfo, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        pager.addView(next)
        col.addView(pager, act.lpw(top = Space.m))

        addBulkBar()
        refreshBulk()

        // --- 底部动作
        val actions = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val choose = pill(L.t("imp_choose_another"), false) {
            act.importSession = ImportSession()
            session.scrollY = 0
            act.showPage(PAGE_ID)
        }
        actions.addView(choose)
        val importBtn = pill(String.format(L.t("imp_import_n"), included.size), true) {
            doExternalImport(session, draft)
        }
        importBtn.isEnabled = included.isNotEmpty()
        importBtn.alpha = if (included.isNotEmpty()) 1f else 0.4f
        actions.addView(importBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = act.dp(Space.s) })
        col.addView(actions, act.lpw(top = Space.l))
        if (included.isEmpty()) col.addView(hint(L.t("imp_nothing")))

        // 小提示
        col.addView(hint(L.t("imp_edit_hint")), act.lpw(top = Space.m))
    }

    private fun rowCard(
        session: ImportSession, draft: ImportDraft, r: ImportRow, warnings: List<String>,
        bulkButtons: List<TextView>, refreshBulk: () -> Unit
    ): LinearLayout {
        val card = with(Components) { ctx.m3Card(c.surfaceContainerLow) }.apply {
            setPadding(act.dp(Space.s), act.dp(Space.m), act.dp(Space.s), act.dp(Space.m))
        }
        val line = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val check = CheckBox(ctx).apply {
            isChecked = r.key in session.selected
            contentDescription = L.t("imp_select_row")
            buttonTintList = android.content.res.ColorStateList.valueOf(c.primary)
            setOnCheckedChangeListener { _, checked ->
                if (checked) session.selected.add(r.key) else session.selected.remove(r.key)
                refreshBulk()
            }
            setPadding(0, 0, 0, 0)
        }
        line.addView(check, LinearLayout.LayoutParams(act.dp(Size.touchMin), act.dp(Size.touchMin)))
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            background = ctx.rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
            setPadding(act.dp(Space.xs), act.dp(Space.xs), act.dp(Space.xs), act.dp(Space.xs))
            setOnClickListener { openRowEditor(session, r.key) }
        }
        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(act.txt(
            r.date + (if (r.time.isNotEmpty()) " " + r.time else "") + " · " + kindLabel(r.kind),
            TypeRole.LabelMedium.size, c.onSurfaceVariant, heavy = true
        ), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val acc = draft.account(r.accountKey)
        val cur = if (r.currency == draft.baseCurrency) draft.baseCurrency else r.currency
        top.addView(act.txt(
            moneyIn(r.amountMinor, cur, draft.baseCurrency, r.rateMicro),
            TypeRole.TitleMedium.size, c.onSurface, heavy = true
        ))
        body.addView(top)
        val second = StringBuilder()
        when (r.kind) {
            ImportKind.TRANSFER -> {
                second.append(acc?.label ?: "—").append(" → ").append(draft.account(r.toAccountKey)?.label ?: "—")
            }
            ImportKind.REFUND -> {
                val orig = if (r.refundOfKey.isNotEmpty()) L.t("imp_refund_linked_row") else L.t("imp_refund_linked_old")
                second.append(L.t("refund")).append(" · ").append(orig)
            }
            else -> {
                second.append(draft.category(r.categoryKey)?.label ?: L.t("imp_no_category"))
                if (acc != null) second.append(" · ").append(acc.label)
            }
        }
        if (r.merchant.isNotEmpty()) second.append(" · ").append(r.merchant)
        body.addView(act.txt(second.toString(), TypeRole.BodySmall.size, c.onSurface).apply {
            setPadding(0, act.dp(Space.xxs), 0, 0)
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        })
        if (r.note.isNotEmpty()) {
            body.addView(act.txt(r.note.replace("\n", " "), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setPadding(0, act.dp(Space.xxs), 0, 0)
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            })
        }
        val warnText = warnings.joinToString(" · ")
        if (warnText.isNotEmpty()) {
            body.addView(act.txt(warnText, TypeRole.LabelSmall.size, if (r.duplicateEntryUid.isNotEmpty()) c.onSurfaceVariant else c.error).apply {
                setPadding(0, act.dp(Space.xs), 0, 0)
            })
        }
        line.addView(body, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val stateCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        val state = when {
            r.duplicateEntryUid.isNotEmpty() -> L.t("imp_status_duplicate")
            !r.include -> L.t("imp_status_skipped")
            else -> L.t("imp_status_included")
        }
        val st = act.txt(state, TypeRole.LabelSmall.size, if (r.include && r.duplicateEntryUid.isEmpty()) c.primary else c.onSurfaceVariant, heavy = true)
        stateCol.addView(st)
        if (r.duplicateEntryUid.isEmpty() && !r.lockInclude) {
            val toggle = pill(if (r.include) L.t("imp_exclude") else L.t("imp_include"), false) {
                val nd = draft.copy(rows = draft.rows.map { x ->
                    if (x.key == r.key) x.copy(include = !x.include) else x
                })
                applyDraft(session, nd)
            }
            stateCol.addView(toggle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = act.dp(Space.xs)
            })
            stateCol.addView(act.txt("›", TypeRole.TitleMedium.size, c.onSurfaceVariant).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = act.dp(Space.xxs)
            })
        }
        line.addView(stateCol, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = act.dp(Space.xs)
        })
        card.addView(line, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return card
    }

    private fun filterRows(draft: ImportDraft, valMap: Map<String, List<String>>, f: ImportFilter): List<ImportRow> {
        return draft.rows.filter { r ->
            val dup = r.duplicateEntryUid.isNotEmpty()
            val bad = valMap[r.key].orEmpty().isNotEmpty()
            when (f) {
                ImportFilter.ALL -> true
                ImportFilter.INCLUDE -> r.include && !dup && !bad
                ImportFilter.SKIP -> !r.include && !dup && !bad
                ImportFilter.DUPLICATE -> dup
                ImportFilter.WARN -> !dup && bad
            }
        }
    }

    private fun applyDraft(session: ImportSession, nd: ImportDraft, saveUndo: Boolean = true) {
        if (saveUndo) {
            session.external?.let { session.undo.addLast(it) }
            while (session.undo.size > 20) session.undo.removeFirst()
        }
        session.external = nd
        session.selected.retainAll(nd.rows.map { it.key }.toSet())
        act.showPage(PAGE_ID)
    }

    // ---------- 账户映射弹窗
    private fun accountOptionLabel(draft: ImportDraft, o: ImportAccountOption): String {
        val cur = if (o.currency != draft.baseCurrency) " · " + o.currency else ""
        val tag = if (o.existingId == null) " · " + L.t("imp_new_account") else ""
        return o.label + cur + tag
    }

    private fun openAccountChooser(session: ImportSession, b: ImportAccountBinding) {
        val draft = session.external ?: return
        val labels = draft.accounts.map { accountOptionLabel(draft, it) }.toMutableList()
        val curIdx = draft.accounts.indexOfFirst { it.key == b.targetKey }
        labels.add(L.t("imp_create_account"))
        MdDialog(act, c)
            .title(String.format(L.t("imp_choose_account"), b.raw))
            .items(labels, curIdx) { i ->
                val nd = if (i < draft.accounts.size) {
                    ImportDraftBuilder.remapAccount(draft, b.raw, b.targetKey, draft.accounts[i].key)
                } else {
                    val base = maxNewAcc(draft) + 1
                    val rawCr = draft.rows.firstOrNull { it.sourceAccount == b.raw || it.sourceToAccount == b.raw }?.currency
                        ?: draft.statementCurrency
                    val opt = ImportAccountOption(
                        key = "new:$base", label = b.raw, existingId = null, type = AccType.ASSET,
                        groupKey = AccountGroups.OTHER, currency = rawCr, rateMicro = if (rawCr == draft.baseCurrency) MICRO else 0L,
                        source = true, raw = b.raw
                    )
                    val d2 = draft.copy(accounts = draft.accounts + opt)
                    ImportDraftBuilder.remapAccount(d2, b.raw, b.targetKey, opt.key)
                }
                applyDraft(session, nd)
            }
            .negative(L.t("cancel"))
            .show()
    }

    private fun maxNewAcc(draft: ImportDraft): Int =
        draft.accounts.mapNotNull { it.key.removePrefix("new:").toIntOrNull() }.maxOrNull() ?: -1

    private fun openAccountEdit(session: ImportSession, key: String) {
        val draft = session.external ?: return
        val o = draft.account(key) ?: return
        if (o.existingId != null) return
        var type = o.type
        var group = AccountGroups.normalize(o.groupKey)
        val nameField = act.dialogs.fieldInput(o.label, numeric = false, hint = L.t("imp_account_name"))
        val curField = act.dialogs.fieldInput(o.currency, numeric = false, hint = L.t("imp_account_currency"))
        val rateStr = if (o.currency != draft.baseCurrency && o.rateMicro > 0L) String.format(java.util.Locale.US, "%.6f", o.rateMicro / 1_000_000.0) else ""
        val rateField = act.dialogs.fieldInput(rateStr, numeric = true, hint = L.t("imp_account_rate"))
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        body.addView(label(L.t("imp_account_name")))
        body.addView(nameField, act.lpw(top = 4f))
        // 重绘 type 文本：直接替换 TextView 引用
        lateinit var typeRow: LinearLayout
        typeRow = fieldRow(L.t("imp_account_type"), typeLabel(type)) {
            // Credit card 的记账方向固定为信用方向；要改成资产型，先切到其他分组。
            if (group != AccountGroups.CREDIT) {
                type = if (type == AccType.ASSET) AccType.LIABILITY else AccType.ASSET
                (typeRow.getChildAt(1) as? TextView)?.text = typeLabel(type)
            }
        }
        body.addView(typeRow, act.lpw(top = Space.s))
        lateinit var groupRow: LinearLayout
        groupRow = fieldRow(L.t("imp_account_group"), groupLabel(group)) {
            val idx = AccountGroups.ordered.indexOf(group)
            group = AccountGroups.ordered[(idx + 1) % AccountGroups.ordered.size]
            if (group == AccountGroups.CREDIT) {
                type = AccType.LIABILITY
                (typeRow.getChildAt(1) as? TextView)?.text = typeLabel(type)
            }
            (groupRow.getChildAt(1) as? TextView)?.text = groupLabel(group)
        }
        body.addView(groupRow, act.lpw(top = Space.s))
        body.addView(label(L.t("imp_account_currency")), act.lpw(top = Space.s))
        body.addView(curField, act.lpw(top = 4f))
        body.addView(label(String.format(L.t("imp_account_rate_hint"), draft.baseCurrency)), act.lpw(top = Space.s))
        body.addView(rateField, act.lpw(top = 4f))

        var parsedName = o.label; var parsedCurrency = o.currency; var parsedRate = o.rateMicro
        MdDialog(act, c)
            .title(L.t("imp_edit_account"))
            .content(body)
            .negative(L.t("cancel"))
            .positiveGuard {
                val n = nameField.text.toString().trim()
                val ccy = curField.text.toString().trim().uppercase(java.util.Locale.ROOT)
                if (n.isEmpty()) { act.toast(L.t("imp_account_name")); return@positiveGuard false }
                if (!Regex("[A-Z]{3}").matches(ccy)) { act.toast(L.t("imp_account_currency")); return@positiveGuard false }
                val r = if (ccy == draft.baseCurrency) MICRO else {
                    val v = rateField.text.toString().trim().replace(",", "").toDoubleOrNull()
                    if (v == null || v <= 0.0) { act.toast(L.t("imp_account_rate")); return@positiveGuard false }
                    Math.round(v * 1_000_000.0)
                }
                parsedName = n; parsedCurrency = ccy; parsedRate = r
                true
            }
            .positive(L.t("save")) {
                val nd = ImportDraftBuilder.editAccount(draft, key, parsedName, type, group, parsedCurrency, parsedRate)
                applyDraft(session, nd)
            }
            .show()
    }

    private fun typeLabel(t: AccType): String = if (t == AccType.LIABILITY) L.t("liability") else L.t("asset")
    private fun groupLabel(g: String): String = L.t("acct_group_" + AccountGroups.normalize(g))

    // ---------- 单笔编辑
    private fun openRowEditor(session: ImportSession, key: String) {
        val draft = session.external ?: return
        val row = draft.row(key) ?: return
        var cur = row
        val content = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        fun editDialog(title: String, initial: String, numeric: Boolean, onText: (String) -> Unit) {
            val inp = act.dialogs.fieldInput(initial, numeric = numeric)
            MdDialog(act, c).title(title).content(inp).negative(L.t("cancel")).positive(L.t("save")) {
                onText(inp.text.toString().trim())
            }.show()
        }

        lateinit var dateRow: LinearLayout
        dateRow = fieldRow(L.t("date"), cur.date) {
            val picker = MiniDatePicker(act, c, runCatching { java.time.LocalDate.parse(cur.date) }.getOrDefault(java.time.LocalDate.now())) { d ->
                cur = cur.copy(date = d.toString())
                (dateRow.getChildAt(1) as? TextView)?.text = cur.date
            }
            MdDialog(act, c).title(L.t("date")).content(picker).negative(L.t("cancel")).positive(L.t("done")) { }.show()
        }
        content.addView(dateRow)

        lateinit var timeRow: LinearLayout
        timeRow = fieldRow(L.t("time"), cur.time.ifEmpty { "—" }) {
            editDialog(L.t("time"), cur.time, false) { s ->
                if (s.isEmpty() || Regex("([01]?\\d|2[0-3]):[0-5]\\d").matches(s)) {
                    val norm = if (s.isEmpty()) "" else s.split(":").let { String.format(java.util.Locale.US, "%02d:%02d", it[0].toInt(), it[1].toInt()) }
                    cur = cur.copy(time = norm)
                    (timeRow.getChildAt(1) as? TextView)?.text = norm.ifEmpty { "—" }
                } else act.toast(L.t("time"))
            }
        }
        content.addView(timeRow)

        lateinit var toRow: LinearLayout
        lateinit var catRow: LinearLayout
        lateinit var kindRow: LinearLayout
        fun refreshKindRows() {
            toRow.visibility = if (cur.kind == ImportKind.TRANSFER) View.VISIBLE else View.GONE
            catRow.visibility = if (cur.kind == ImportKind.EXPENSE || cur.kind == ImportKind.INCOME) View.VISIBLE else View.GONE
            (catRow.getChildAt(1) as? TextView)?.text = draft.category(cur.categoryKey)?.label ?: "—"
            (toRow.getChildAt(1) as? TextView)?.text = draft.account(cur.toAccountKey)?.label ?: "—"
        }
        if (cur.kind != ImportKind.REFUND) {
            kindRow = fieldRow(L.t("imp_kind"), kindLabel(cur.kind)) {
                val opts = listOf(L.t("expense"), L.t("income"), L.t("transfer"))
                val kinds = listOf(ImportKind.EXPENSE, ImportKind.INCOME, ImportKind.TRANSFER)
                MdDialog(act, c).title(L.t("imp_kind")).items(opts, kinds.indexOf(cur.kind)) { i ->
                    val k = kinds[i]
                    var x = cur.copy(kind = k)
                    if (k == ImportKind.TRANSFER) {
                        x = x.copy(categoryKey = "")
                    } else if (x.categoryKey.isEmpty()) {
                        val inc = k == ImportKind.INCOME
                        x = x.copy(categoryKey = draft.categories.firstOrNull { it.income == inc }?.key ?: "")
                    }
                    cur = x
                    (kindRow.getChildAt(1) as? TextView)?.text = kindLabel(k)
                    refreshKindRows()
                }.negative(L.t("cancel")).show()
            }
            content.addView(kindRow)
        }

        lateinit var amtRow: LinearLayout
        amtRow = fieldRow(L.t("amount"), moneyIn(cur.amountMinor, cur.currency, draft.baseCurrency, cur.rateMicro)) {
            editDialog(L.t("amount"), String.format(java.util.Locale.US, "%.2f", cur.amountMinor / 100.0), true) { s ->
                val v = s.replace(",", "").toDoubleOrNull()
                if (v == null || v <= 0.0) act.toast(L.t("imp_warn_zero_amount"))
                else {
                    cur = cur.copy(amountMinor = Math.round(v * 100.0))
                    (amtRow.getChildAt(1) as? TextView)?.text = moneyIn(cur.amountMinor, cur.currency, draft.baseCurrency, cur.rateMicro)
                }
            }
        }
        content.addView(amtRow)

        lateinit var accRow: LinearLayout
        accRow = fieldRow(L.t("account"), draft.account(cur.accountKey)?.label ?: "—") {
            chooseAccountForRow(session, draft, cur) { picked ->
                var x = cur.copy(accountKey = picked.key, sourceAccount = picked.raw)
                if (draft.source != ImportSource.SPROUTS && x.kind != ImportKind.TRANSFER) {
                    x = x.copy(currency = picked.currency, rateMicro = picked.rateMicro)
                }
                cur = x
                (accRow.getChildAt(1) as? TextView)?.text = picked.label
                (amtRow.getChildAt(1) as? TextView)?.text = moneyIn(cur.amountMinor, cur.currency, draft.baseCurrency, cur.rateMicro)
            }
        }
        content.addView(accRow)

        toRow = fieldRow(L.t("imp_to_account"), draft.account(cur.toAccountKey)?.label ?: "—") {
            chooseAccountForRow(session, draft, cur, to = true) { picked ->
                cur = cur.copy(toAccountKey = picked.key, sourceToAccount = picked.raw)
                (toRow.getChildAt(1) as? TextView)?.text = picked.label
            }
        }
        content.addView(toRow)

        catRow = fieldRow(L.t("category"), draft.category(cur.categoryKey)?.label ?: "—") {
            val inc = cur.kind == ImportKind.INCOME
            val opts = draft.categories.filter { it.income == inc }
            MdDialog(act, c).title(L.t("category")).items(opts.map { it.label }, opts.indexOfFirst { it.key == cur.categoryKey }) { i ->
                if (i in opts.indices) {
                    cur = cur.copy(categoryKey = opts[i].key)
                    (catRow.getChildAt(1) as? TextView)?.text = opts[i].label
                }
            }.negative(L.t("cancel")).show()
        }
        content.addView(catRow)
        refreshKindRows()

        lateinit var merRow: LinearLayout
        merRow = fieldRow(L.t("merchant"), cur.merchant.ifEmpty { "—" }) {
            editDialog(L.t("merchant"), cur.merchant, false) { s ->
                cur = cur.copy(merchant = s)
                (merRow.getChildAt(1) as? TextView)?.text = s.ifEmpty { "—" }
            }
        }
        content.addView(merRow)

        lateinit var projRow: LinearLayout
        projRow = fieldRow(L.t("project"), cur.project.ifEmpty { "—" }) {
            editDialog(L.t("project"), cur.project, false) { s ->
                cur = cur.copy(project = s)
                (projRow.getChildAt(1) as? TextView)?.text = s.ifEmpty { "—" }
            }
        }
        content.addView(projRow)

        lateinit var tagRow: LinearLayout
        tagRow = fieldRow(L.t("tags"), if (cur.tags.isEmpty()) "—" else cur.tags.joinToString(", ")) {
            editDialog(L.t("tags"), cur.tags.joinToString(", "), false) { s ->
                val ts = s.split(',', '，', ';', '；').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                cur = cur.copy(tags = ts)
                (tagRow.getChildAt(1) as? TextView)?.text = if (ts.isEmpty()) "—" else ts.joinToString(", ")
            }
        }
        content.addView(tagRow)

        lateinit var noteRow: LinearLayout
        noteRow = fieldRow(L.t("note"), cur.note.replace("\n", " ").ifEmpty { "—" }) {
            val inp = act.dialogs.fieldInput(cur.note, numeric = false).apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                isSingleLine = false
                minLines = 3
                gravity = Gravity.TOP or Gravity.START
                setPadding(act.dp(Space.l), act.dp(Space.m), act.dp(Space.l), act.dp(Space.m))
            }
            MdDialog(act, c).title(L.t("note")).content(inp).negative(L.t("cancel")).positive(L.t("save")) {
                cur = cur.copy(note = inp.text.toString().trim())
                (noteRow.getChildAt(1) as? TextView)?.text = cur.note.replace("\n", " ").ifEmpty { "—" }
            }.show()
        }
        content.addView(noteRow)

        if (row.duplicateEntryUid.isEmpty() && !row.lockInclude) {
            lateinit var incRow: LinearLayout
            incRow = fieldRow(L.t("imp_include"), if (cur.include) L.t("imp_status_included") else L.t("imp_status_skipped")) {
                cur = cur.copy(include = !cur.include)
                (incRow.getChildAt(1) as? TextView)?.text = if (cur.include) L.t("imp_status_included") else L.t("imp_status_skipped")
            }
            content.addView(incRow)
        }

        val rawInfo = buildString {
            append(draft.source.name).append(" · ").append(row.sourceType)
            if (row.statusRaw.isNotEmpty()) append(" · ").append(row.statusRaw)
        }
        content.addView(act.txt(rawInfo, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
            setPadding(0, act.dp(Space.s), 0, 0)
        })

        val scroll = ScrollView(ctx).apply { isFillViewport = true }
        scroll.addView(content)
        MdDialog(act, c)
            .title(L.t("imp_edit_row"))
            .content(scroll, 480f)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                val nd = draft.copy(rows = draft.rows.map { if (it.key == key) cur else it })
                applyDraft(session, nd)
            }
            .show()
    }

    private fun chooseAccountForRow(session: ImportSession, draft: ImportDraft, row: ImportRow, to: Boolean = false, onPick: (ImportAccountOption) -> Unit) {
        val curKey = if (to) row.toAccountKey else row.accountKey
        val labels = draft.accounts.map { accountOptionLabel(draft, it) }
        val curIdx = draft.accounts.indexOfFirst { it.key == curKey }
        MdDialog(act, c)
            .title(if (to) L.t("imp_to_account") else L.t("account"))
            .items(labels, curIdx) { i -> if (i in draft.accounts.indices) onPick(draft.accounts[i]) }
            .negative(L.t("cancel"))
            .show()
    }

    // ---------- 批量
    private fun openBulk(session: ImportSession) {
        val draft = session.external ?: return
        if (session.selected.isEmpty()) return
        val sel = draft.rows.filter { it.key in session.selected }
        val summary = String.format(L.t("imp_bulk_summary"), sel.size)
        val opts = listOf(
            L.t("imp_bulk_account"), L.t("imp_bulk_category"), L.t("imp_bulk_merchant"), L.t("imp_bulk_project"),
            L.t("imp_bulk_add_tags"), L.t("imp_bulk_remove_tags"),
            L.t("imp_bulk_include"), L.t("imp_bulk_skip"),
            L.t("imp_bulk_clear_merchant"), L.t("imp_bulk_clear_project"), L.t("imp_bulk_clear_tags")
        )
        MdDialog(act, c).title(L.t("imp_bulk_edit")).body(summary).items(opts, -1) { i ->
            when (i) {
                0 -> {
                    val labels = draft.accounts.map { accountOptionLabel(draft, it) }
                    MdDialog(act, c).title(L.t("imp_bulk_account")).items(labels, -1) { k ->
                        val o = draft.accounts[k]
                        val nd = draft.copy(rows = draft.rows.map { r ->
                            if (r.key !in session.selected) r else {
                                var x = r.copy(accountKey = o.key, sourceAccount = o.raw)
                                if (draft.source != ImportSource.SPROUTS && x.kind != ImportKind.TRANSFER) {
                                    x = x.copy(currency = o.currency, rateMicro = o.rateMicro)
                                }
                                x
                            }
                        })
                        applyDraft(session, nd)
                    }.negative(L.t("cancel")).show()
                }
                1 -> {
                    val optsC = draft.categories.filter { it.income == false }
                    MdDialog(act, c).title(L.t("imp_bulk_category")).items(optsC.map { it.label }, -1) { k ->
                        val cat = optsC[k]
                        val nd = draft.copy(rows = draft.rows.map { r ->
                            if (r.key in session.selected && (r.kind == ImportKind.EXPENSE)) r.copy(categoryKey = cat.key) else r
                        })
                        applyDraft(session, nd)
                    }.negative(L.t("cancel")).show()
                }
                2 -> askBulkText(session, draft, L.t("merchant")) { text ->
                    applyDraft(session, draft.copy(rows = draft.rows.map { if (it.key in session.selected) it.copy(merchant = text) else it }))
                }
                3 -> askBulkText(session, draft, L.t("project")) { text ->
                    applyDraft(session, draft.copy(rows = draft.rows.map { if (it.key in session.selected) it.copy(project = text) else it }))
                }
                4 -> askBulkText(session, draft, L.t("imp_bulk_add_tags")) { text ->
                    val add = text.split(',', '，', ';', '；').map { it.trim() }.filter { it.isNotEmpty() }
                    applyDraft(session, draft.copy(rows = draft.rows.map { if (it.key in session.selected) it.copy(tags = (it.tags + add).distinct()) else it }))
                }
                5 -> askBulkText(session, draft, L.t("imp_bulk_remove_tags")) { text ->
                    val rem = text.split(',', '，', ';', '；').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
                    applyDraft(session, draft.copy(rows = draft.rows.map { if (it.key in session.selected) it.copy(tags = it.tags.filterNot { t -> t.lowercase() in rem }) else it }))
                }
                6 -> applyDraft(session, draft.copy(rows = draft.rows.map {
                    if (it.key in session.selected && !it.lockInclude && it.duplicateEntryUid.isEmpty()) it.copy(include = true) else it
                }))
                7 -> applyDraft(session, draft.copy(rows = draft.rows.map {
                    if (it.key in session.selected && !it.lockInclude) it.copy(include = false) else it
                }))
                8 -> applyDraft(session, draft.copy(rows = draft.rows.map { if (it.key in session.selected) it.copy(merchant = "") else it }))
                9 -> applyDraft(session, draft.copy(rows = draft.rows.map { if (it.key in session.selected) it.copy(project = "") else it }))
                10 -> applyDraft(session, draft.copy(rows = draft.rows.map { if (it.key in session.selected) it.copy(tags = emptyList()) else it }))
            }
        }.negative(L.t("cancel")).show()
    }

    private fun askBulkText(session: ImportSession, draft: ImportDraft, title: String, onText: (String) -> Unit) {
        val inp = act.dialogs.fieldInput("", numeric = false)
        MdDialog(act, c).title(title).content(inp).negative(L.t("cancel")).positive(L.t("save")) {
            onText(inp.text.toString().trim())
        }.show()
    }

    // ---------- 导入执行
    private fun doExternalImport(session: ImportSession, draft: ImportDraft) {
        val valMap = ImportDraftBuilder.validate(draft)
        val n = draft.rows.count { it.include && it.duplicateEntryUid.isEmpty() && valMap[it.key].orEmpty().isEmpty() }
        if (n == 0) { act.toast(L.t("import_none")); return }
        try {
            store.backupJson("import")
        } catch (e: Exception) { /* 备份失败不拦导入；事务仍保证原子性 */ }
        val res = try {
            ImportOps.commit(store, draft)
        } catch (e: Exception) {
            act.toast(L.t("import_fail")); return
        }
        act.importSession = null
        val lines = ArrayList<String>()
        lines.add(String.format(L.t("imp_result_added"), res.added))
        if (res.expenseCount + res.incomeCount + res.transferCount + res.refundCount > 0) {
            lines.add(String.format(L.t("imp_result_kinds"), res.expenseCount, res.incomeCount, res.transferCount, res.refundCount))
        }
        if (res.skippedDuplicates > 0) lines.add(String.format(L.t("imp_result_duplicates"), res.skippedDuplicates))
        if (res.errors > 0) lines.add(String.format(L.t("imp_result_errors"), res.errors))
        if (res.accountsAdded + res.categoriesAdded + res.merchantsAdded + res.projectsAdded + res.tagsAdded > 0) {
            lines.add(String.format(L.t("imp_result_new"), res.accountsAdded, res.categoriesAdded, res.merchantsAdded, res.projectsAdded, res.tagsAdded))
        }
        MdDialog(act, c).title(L.t("import_done")).body(lines.joinToString("\n")).positive(L.t("ok")) {
            act.showPage(if (act.pageOrigin != PAGE_ID) act.pageOrigin else 2, PageAnim.SLIDE_BACK)
        }.show()
    }

    // ================================================================ Kioku 无损包预览

    private fun buildKioku(col: LinearLayout, session: ImportSession) {
        val bundle = session.kioku ?: return
        val plan = session.kiokuPlan ?: KiokuImport.preview(store, bundle).also { session.kiokuPlan = it }
        val info = with(Components) { ctx.m3Card(c.surfaceContainerLow) }
        info.addView(act.txt(L.t("import_source_kioku"), TypeRole.TitleMedium.size, c.onSurface, heavy = true))
        info.addView(act.txt(bundle.bookName.ifBlank { "Kioku Ledger" }, TypeRole.BodySmall.size, c.onSurfaceVariant))
        info.addView(
            act.txt(
                String.format(L.t("imp_kioku_summary"), bundle.entries.size, bundle.accounts.size,
                    bundle.budgets.size, bundle.rules.size, bundle.rates.size),
                TypeRole.BodyMedium.size, c.onSurface
            ).apply { setPadding(0, act.dp(Space.s), 0, 0) }
        )
        if (bundle.exportedAt > 0L) {
            val t = java.time.Instant.ofEpochMilli(bundle.exportedAt).atZone(java.time.ZoneId.systemDefault())
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
            info.addView(act.txt(String.format(L.t("imp_kioku_exported"), t), TypeRole.BodySmall.size, c.onSurfaceVariant))
        }
        if (plan.blocked == "base_currency") {
            info.addView(banner(String.format(L.t("imp_kioku_base_mismatch"), bundle.baseCurrency, store.baseCurrency), c.errorContainer, c.onErrorContainer), act.lpw(top = Space.s))
        } else if (!plan.hadEntries) {
            info.addView(banner(L.t("imp_kioku_will_replace"), c.tertiaryContainer, c.onTertiaryContainer), act.lpw(top = Space.s))
        } else {
            info.addView(banner(L.t("imp_kioku_merge_note"), c.secondaryContainer, c.onSecondaryContainer), act.lpw(top = Space.s))
        }
        col.addView(info, act.lpw(top = Space.m))

        if (plan.blocked == null) {
            val stat = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            fun cell(label: String, value: Int, color: Int) {
                val v = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                v.addView(act.txt(value.toString(), TypeRole.TitleLarge.size, color, heavy = true))
                v.addView(act.txt(label, TypeRole.LabelSmall.size, c.onSurfaceVariant))
                stat.addView(v, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            cell(L.t("imp_kioku_new"), plan.addCount, c.primary)
            cell(L.t("imp_kioku_update"), plan.updateCount, c.primary)
            cell(L.t("imp_kioku_same"), plan.sameCount, c.onSurfaceVariant)
            cell(L.t("imp_kioku_keep"), plan.keepCount + session.kiokuExclude.size, c.onSurfaceVariant)
            col.addView(stat, act.lpw(top = Space.m))
            if (plan.accountsAdd + plan.accountsUpdate + plan.projectsAdd + plan.merchantsAdd + plan.tagsAdd + plan.budgetsAdd + plan.rulesAdd > 0) {
                col.addView(hint(String.format(L.t("imp_kioku_assets"),
                    plan.accountsAdd, plan.projectsAdd + plan.merchantsAdd + plan.tagsAdd)), act.lpw(top = Space.s))
            }
        } else {
            col.addView(hint(L.t("imp_kioku_base_hint")), act.lpw(top = Space.s))
        }

        if (plan.blocked == null) {
            col.addView(section(L.t("imp_rows_section"), trailing = plan.entries.size.toString()))
            val entries = plan.entries
            val pages = ((entries.size + pageSize - 1) / pageSize).coerceAtLeast(1)
            if (session.page >= pages) session.page = pages - 1
            val pageRows = entries.drop(session.page * pageSize).take(pageSize)
            for (p in pageRows) {
                val excluded = p.uid in session.kiokuExclude
                val card = with(Components) { ctx.m3Card(c.surfaceContainerLow) }.apply {
                    setPadding(act.dp(Space.m), act.dp(Space.m), act.dp(Space.m), act.dp(Space.m))
                }
                val line = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                val cb = CheckBox(ctx).apply {
                    isChecked = !excluded && p.action != KiokuAction.SAME && p.action != KiokuAction.KEEP_LOCAL
                    isEnabled = p.action == KiokuAction.ADD || p.action == KiokuAction.UPDATE
                    buttonTintList = android.content.res.ColorStateList.valueOf(c.primary)
                    setOnCheckedChangeListener { _, v ->
                        if (p.action == KiokuAction.ADD || p.action == KiokuAction.UPDATE) {
                            if (v) session.kiokuExclude.remove(p.uid) else session.kiokuExclude.add(p.uid)
                        }
                    }
                    contentDescription = L.t("imp_select_row")
                }
                line.addView(cb, LinearLayout.LayoutParams(act.dp(Size.touchMin), act.dp(Size.touchMin)))
                val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                top.addView(act.txt(p.date + (if (p.time.isNotEmpty()) " " + p.time else "") + " · " + kiokuKindLabel(p.kind), TypeRole.LabelMedium.size, c.onSurfaceVariant, heavy = true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                top.addView(act.txt(moneyIn(p.amountMinor, bundle.baseCurrency, bundle.baseCurrency, MICRO), TypeRole.TitleMedium.size, c.onSurface, heavy = true))
                body.addView(top)
                val detail = (p.categories + p.accounts).joinToString(" · ")
                if (detail.isNotEmpty()) body.addView(act.txt(detail, TypeRole.BodySmall.size, c.onSurface))
                if (p.memo.isNotEmpty()) body.addView(act.txt(p.memo.replace("\n", " "), TypeRole.BodySmall.size, c.onSurfaceVariant).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                body.addView(act.txt(actionLabel(p.action), TypeRole.LabelSmall.size, if (p.action == KiokuAction.KEEP_LOCAL) c.error else c.onSurfaceVariant, heavy = true).apply { setPadding(0, act.dp(Space.xxs), 0, 0) })
                line.addView(body, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                card.addView(line)
                col.addView(card, act.lpw(top = Space.s))
            }
            val pager = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val prev = pill("‹", false) { if (session.page > 0) { session.page--; session.scrollY = 0; act.showPage(PAGE_ID) } }
            val next = pill("›", false) { if (session.page < pages - 1) { session.page++; session.scrollY = 0; act.showPage(PAGE_ID) } }
            pager.addView(prev)
            pager.addView(act.txt(String.format(L.t("imp_page"), session.page + 1, pages, entries.size), TypeRole.BodySmall.size, c.onSurfaceVariant).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            pager.addView(next)
            col.addView(pager, act.lpw(top = Space.m))
        }

        val actions = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val choose = pill(L.t("imp_choose_another"), false) {
            act.importSession = ImportSession(); session.scrollY = 0; act.showPage(PAGE_ID)
        }
        actions.addView(choose)
        val imp = pill(
            String.format(L.t("imp_import_n"), plan.addCount + plan.updateCount - session.kiokuExclude.count { uid ->
                plan.entries.any { it.uid == uid && (it.action == KiokuAction.ADD || it.action == KiokuAction.UPDATE) }
            }),
            true
        ) { doKiokuImport(session, bundle, plan) }
        imp.isEnabled = plan.blocked == null && (plan.addCount + plan.updateCount - session.kiokuExclude.size) > 0
        imp.alpha = if (imp.isEnabled) 1f else 0.4f
        actions.addView(imp, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = act.dp(Space.s) })
        col.addView(actions, act.lpw(top = Space.l))
        if (plan.blocked == null) {
            col.addView(hint(L.t("imp_kioku_edit_hint")), act.lpw(top = Space.m))
        }
    }

    private fun doKiokuImport(session: ImportSession, bundle: MBundle, plan: KiokuImportPlan) {
        if (plan.blocked != null) return
        val includedCount = plan.addCount + plan.updateCount - session.kiokuExclude.count { uid ->
            plan.entries.any { it.uid == uid && (it.action == KiokuAction.ADD || it.action == KiokuAction.UPDATE) }
        }
        if (includedCount <= 0) { act.toast(L.t("import_none")); return }
        try { store.backupJson("import") } catch (e: Exception) { }
        val res = try {
            KiokuImport.apply(store, bundle, excludeEntryUids = session.kiokuExclude, fileHash = "")
        } catch (e: Exception) {
            act.toast(L.t("import_fail")); return
        }
        if (res.blocked != null) { act.toast(L.t("import_fail")); return }
        act.importSession = null
        val lines = ArrayList<String>()
        lines.add(String.format(L.t("imp_kioku_result"), res.added, res.updated, res.same, res.keptLocal))
        if (res.accountsAdded + res.accountsUpdated > 0) lines.add(String.format(L.t("imp_result_accounts"), res.accountsAdded, res.accountsUpdated))
        lines.add(L.t("imp_kioku_result_note"))
        MdDialog(act, c).title(L.t("import_done")).body(lines.joinToString("\n")).positive(L.t("ok")) {
            act.showPage(if (act.pageOrigin != PAGE_ID) act.pageOrigin else 2, PageAnim.SLIDE_BACK)
        }.show()
    }

    // ================================================================ 小部件

    private fun sourceTitle(s: ImportSource): String = when (s) {
        ImportSource.SPROUTS -> L.t("import_source_sprouts")
        ImportSource.ALIPAY -> L.t("import_source_alipay")
        ImportSource.WECHAT -> L.t("import_source_wechat")
    }

    private fun kindLabel(k: ImportKind): String = when (k) {
        ImportKind.EXPENSE -> L.t("expense")
        ImportKind.INCOME -> L.t("income")
        ImportKind.TRANSFER -> L.t("transfer")
        ImportKind.REFUND -> L.t("refund")
    }

    private fun kiokuKindLabel(k: String): String = when (k) {
        "expense" -> L.t("expense"); "income" -> L.t("income"); "transfer" -> L.t("transfer")
        "refund" -> L.t("refund"); "reversal" -> L.t("imp_reversal"); else -> k
    }

    private fun actionLabel(a: KiokuAction): String = when (a) {
        KiokuAction.ADD -> L.t("imp_kioku_new")
        KiokuAction.UPDATE -> L.t("imp_kioku_update")
        KiokuAction.SAME -> L.t("imp_kioku_same")
        KiokuAction.KEEP_LOCAL -> L.t("imp_kioku_keep")
    }

    private fun moneyIn(m: Long, cur: String, base: String, rate: Long): String {
        val isBase = cur.equals(base, true)
        val baseMinor = if (isBase) m else Ledger.baseOf(m, rate)
        val s = moneyText(baseMinor / 100.0, store.currency)
        return if (isBase) s else "${moneyText(m / 100.0, Currencies.symbol(cur))} ($s)"
    }

    private fun section(title: String, trailing: String = "", top: Float = Space.xl): LinearLayout =
        with(Components) { ctx.m3SectionHeader(title, trailing, c) }.apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = act.dp(top); bottomMargin = act.dp(Space.m)
            }
        }

    private fun hint(s: String): TextView = act.txt(s, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
        setPadding(act.dp(Space.xs), act.dp(Space.xs), act.dp(Space.xs), 0)
    }

    private fun label(s: String): TextView = act.txt(s, TypeRole.LabelMedium.size, c.onSurfaceVariant, heavy = true).apply {
        setPadding(0, act.dp(Space.s), 0, 0)
    }

    private fun banner(text: String, bg: Int, fg: Int): TextView =
        act.txt(text, TypeRole.BodySmall.size, fg).apply {
            background = ctx.roundBg(bg, Shape.L)
            setPadding(act.dp(Space.m), act.dp(Space.s), act.dp(Space.m), act.dp(Space.s))
        }

    private fun pill(text: String, filled: Boolean, onClick: () -> Unit): TextView =
        act.txt(text, TypeRole.LabelLarge.size, if (filled) c.onPrimary else c.primary, heavy = true).apply {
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
        row.addView(act.txt(labelText, TypeRole.BodyMedium.size, c.onSurfaceVariant), LinearLayout.LayoutParams(act.dp(Space.xxl * 3.5f), ViewGroup.LayoutParams.WRAP_CONTENT))
        row.addView(act.txt(value, TypeRole.BodyMedium.size, c.onSurface).apply {
            maxLines = 2; ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(act.txt("›", TypeRole.TitleMedium.size, c.onSurfaceVariant))
        return row
    }

    private fun fieldButton(text: String, onClick: () -> Unit): TextView = pill(text, false, onClick)
}
