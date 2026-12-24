package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.text.method.PasswordTransformationMethod
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.YearMonth
import kotlin.math.abs

/**
 * 对话框与小流程（3.51 起是独立的类）：语言 / 本位币 / 预算 / 账本 / 删除确认 / 更新日志 / WebDAV / CSV 导入导出。
 *
 * 这些流程都在操作宿主 MainActivity 的状态（store、month、file chooser 回调…），
 * 方法体用 act.run 借用宿主成员，与搬之前的扩展函数一致。
 */
internal class MainDialogs(private val act: MainActivity) {
    fun askLanguage() {
        act.run {
        MdDialog(this, c)
            .title(L.t("language"))
            .items(
                listOf(L.t("lang_system"), "中文", "English", "日本語", "Español", "Latina"),
                when (store.langPref) {
                    null -> 0
                    "zh" -> 1
                    "en" -> 2
                    "ja" -> 3
                    "es" -> 4
                    else -> 5
                }
            ) { i ->
                store.langPref = when (i) {
                    0 -> null
                    1 -> "zh"
                    2 -> "en"
                    3 -> "ja"
                    4 -> "es"
                    else -> "la"
                }
                L.lang = store.lang
        L.langPrefProvider = { store.langPref }
                recreate()
            }
            .negative(L.t("cancel"))
            .show()
        }
    }

    /**
     * 本位币：选一个 → 预演（要折算多少条 / 缺哪些汇率 / 净资产怎么变）→ red 确认 → 切换。
     *
     * 切换**不改历史金额**：每张凭证都记着记账那一刻的本位币，报表按 `rates` 两级折算。
     */
    fun askBaseCurrency() {
        act.run {
        val cur = store.baseCurrency
        val items = Currencies.ALL.map { "${it.iso}  ${it.symbol}" }
        val selected = Currencies.ALL.indexOfFirst { it.iso == cur }
        MdDialog(this, c)
            .title(L.t("base_switch_title"))
            .items(items, selected) { i ->
                val to = Currencies.ALL[i].iso
                if (to != cur) confirmBaseSwitch(to)
            }
            .negative(L.t("cancel"))
            .show()
        }
    }

    fun confirmBaseSwitch(to: String) {
        act.run {
        val p = store.planBaseSwitch(to)
        val body = StringBuilder()
        body.append(String.format(L.t("base_switch_what"), Currencies.symbol(p.from), Currencies.symbol(p.to)))
        body.append("\n\n")
        body.append(
            String.format(
                L.t("base_switch_plan"),
                p.entriesConverted,
                moneyText(p.netNow, store.currency),
                moneyText(p.netAfter, Currencies.symbol(to))
            )
        )
        if (p.missingCurrencies.isEmpty()) {
            body.append('\n')
            body.append(L.t("base_switch_rates_ok"))
        } else {
            body.append('\n')
            body.append(
                String.format(
                    L.t("base_switch_missing"),
                    p.missingCurrencies.joinToString("、") { it + " · " + Currencies.symbol(it) }
                )
            )
            if (p.entriesDropped > 0) {
                body.append('\n')
                body.append(String.format(L.t("base_switch_dropped"), p.entriesDropped))
            }
        }
        body.append("\n\n")
        body.append(L.t("base_switch_safe"))

        MdDialog(this, c)
            .title(String.format(L.t("base_switch_confirm"), to))
            .body(body.toString())
            .negative(L.t("cancel"))
            .positive(L.t("base_switch_do"), c.error) {
                val ok = store.switchBase(to)
                toast(if (ok) L.t("base_switch_done") else L.t("backup_failed"))
                if (ok) showPage(2)
            }
            .show()
        }
    }

    /**
     * 对话框里的输入框：M3E 全圆角（FULL）填充式，不要系统那条下划线。
     *
     * 背景用 [overlayFieldBg]：surfaceContainerHighest 底色 + outlineVariant 描边，
     * 聚焦时描边切到 primary；44/48 的大圆角由 Shape.FULL 表达，不再用 4dp 的
     * 基线 outlined field。
     */
    fun fieldInput(
        initial: String,
        numeric: Boolean = true,
        password: Boolean = false,
        hint: String = "",
        uri: Boolean = false
    ): EditText = act.run {
        EditText(this).apply {
        setText(initial)
        inputType = when {
            password -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            uri -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            numeric -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            else -> InputType.TYPE_CLASS_TEXT
        }
        if (uri) {
            // Gboard 对普通文本框会推联系人 / 电话号码；URL 专用键盘 + 关闭联想 /
            // 个性化学习 / 自动填充，避免在 WebDAV 地址栏出现电话号码候选。
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        setHint(hint)
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, TypeRole.BodyLarge.size)
        typeface = Font.of(context, 400)
        letterSpacing = TypeRole.BodyLarge.letter / TypeRole.BodyLarge.size
        setTextColor(c.onSurface)
        setHintTextColor(withAlpha(c.onSurfaceVariant, 0.7f))
        background = overlayFieldBg(c)
        // M3E 文本输入：56dp 高、16dp 水平内边距、FULL 胶囊
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        setPadding(dp(Space.l), 0, dp(Space.l), 0)
        includeFontPadding = false
        setSingleLine(true)
        // setSingleLine(true) 会换成单行 TransformationMethod，覆盖 inputType=password 自带的掩码；
        // 这里显式装回，避免已保存的 WebDAV 密码在对话框里明文显示。
        if (password) transformationMethod = PasswordTransformationMethod.getInstance()
        // 坑：TextView.setSingleLine(true) 内部 setLines(1) 会把 minHeight 切回 LINES 模式，
        // 之前先设的 56dp 会被丢掉 → 输入框塌成一行（3.57 用户截图）。必须在 setSingleLine 之后设。
        minHeight = dp(Size.textField)
        setSelection(text.length)
        }
    }

    /**
     * 预算设置：先选科目，再填当月额度。
     * 列表里带上当前额度（没设为「—」），合计放在标题下；填 0 即清掉该科目的预算。
     */
    fun askBudget() {
        act.run {
        val budgets = store.budgetsOf(month)
        val all = store.accounts()
        // 可见科目按自定义顺序；已经设了预算的隐藏科目也要列出来，否则没法改 / 清零。
        val subjects = CategoryOrder.active(all, AccType.EXPENSE) +
            CategoryOrder.hidden(all, AccType.EXPENSE).filter { budgets.containsKey(it.id) }
        if (subjects.isEmpty()) return
        val labels = subjects.map { a ->
            val v = budgets[a.id]
            categoryPathLabel(a, all) + "  " + (if (v != null) money(v / 100.0) else "—")
        }.toMutableList()
        labels.add(L.t("budget_carry"))
        MdDialog(this, c)
            .title(L.t("set_budget"))
            .body(L.t("budget_by_subject"))
            .items(labels, -1) { i ->
                if (i < subjects.size) {
                    askSubjectBudget(subjects[i])
                } else {
                    val n = store.carryBudgets(month.minusMonths(1), month)
                    toast(
                        if (n > 0) String.format(L.t("budget_carried"), n)
                        else L.t("budget_carry_none")
                    )
                    showPage(page)
                }
            }
            .negative(L.t("cancel"))
            .show()
        }
    }

    /**
     * 账本：列表里点一本就切过去（当前的打勾），末尾挂「新建 / 重命名 / 删除」三个动作。
     * 切账本等于换库文件，所以动作之后都 [recreate]，让 Store 重新指向新库。
     */
    fun askBooks() {
        act.run {
        val books = Books.load(this)
        val currentId = Books.currentId(this)
        val labels = books.map { if (it.id == currentId) "✓ " else "   " }.zip(books) { mark, b ->
            mark + b.displayName()
        }.toMutableList() + listOf(
            L.t("book_new"), L.t("book_rename"), L.t("book_delete")
        )
        val n = books.size
        MdDialog(this, c)
            .title(L.t("books"))
            .items(labels, -1) { i ->
                when {
                    i < n -> {
                        val target = books[i]
                        if (target.id == currentId) return@items
                        Books.switchTo(this, target.id)
                        recreate()
                    }
                    i == n -> askBookName("", create = true)
                    i == n + 1 -> askBookName(store.book.displayName(), create = false)
                    else -> MdDialog(this, c)
                        .title(L.t("book_delete_q"))
                        .negative(L.t("cancel"))
                        .positive(L.t("delete"), c.error) {
                            Books.delete(this, currentId)
                            recreate()
                        }
                        .show()
                }
            }
            .negative(L.t("cancel"))
            .show()
        }
    }

    fun askBookName(initial: String, create: Boolean) {
        act.run {
        val input = fieldInput(initial, numeric = false)
        MdDialog(this, c)
            .title(if (create) L.t("book_new") else L.t("book_rename"))
            .content(input)
            .negative(L.t("cancel"))
            .positive(L.t("save")) {
                val v = input.text.toString().trim()
                if (v.isNotEmpty()) {
                    if (create) Books.create(this, v) else Books.rename(this, store.book.id, v)
                    recreate()
                }
            }
            .show()
        input.post {
            input.requestFocus()
            input.setSelection(input.text.length)
        }
        }
    }

    fun askSubjectBudget(a: Account) {
        act.run {
        val current = store.budgetsOf(month)[a.id] ?: 0L
        // 预算用内置键盘；0 = 清除该科目的额度，所以允许 0
        AmountPad.show(
            this, c, store.currency, accountLabel(a), current,
            hint = L.t("budget_zero_tip"), allowZero = true
        ) { minor, _ ->
            store.setBudget(month, a.id, minor)
            showPage(page)
        }
        }
    }

    fun confirmDelete(r: Record) {
        act.run {
        MdDialog(this, c)
            .title(L.t("delete_q"))
            .negative(L.t("cancel"))
            .positive(L.t("delete"), c.error) {
                store.deleteEntry(r.id)
                toast(L.t("deleted"))
                showPage(page)
            }
            .show()
        }
    }

    fun confirmDeleteById(id: Long) {
        act.run {
        MdDialog(this, c)
            .title(L.t("delete_q"))
            .negative(L.t("cancel"))
            .positive(L.t("delete"), c.error) {
                store.deleteEntry(id)
                toast(L.t("deleted"))
                val returnPage = editorReturnPage
                editorReturnPage = 0
                editId = -1L
                editorOpen = false
                draftSplit = false
                draftSplitFromSimple = false
                draftLegs = emptyList()
                showPage(returnPage, if (returnPage != 0) PageAnim.SLIDE_BACK else PageAnim.NONE)
            }
            .show()
        }
    }

    fun confirmClear() {
        act.run {
        MdDialog(this, c)
            .title(L.t("clear"))
            .body(L.t("clear_q"))
            .negative(L.t("cancel"))
            .positive(L.t("clear"), c.error) {
                store.clear()
                toast(L.t("clear_done"))
                showPage(page)
            }
            .show()
        }
    }

    fun showChangelog() {
        act.run {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, dp(Space.s), 0)
        }
        Changelog.entries.forEachIndexed { idx, e ->
            if (idx > 0) col.addView(View(this), LinearLayout.LayoutParams(MATCH, dp(Space.l)))
            val head = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(txt("v" + e.version, TypeRole.TitleMedium.size, c.onSurface, heavy = true))
            head.addView(txt("   " + e.date, TypeRole.BodySmall.size, c.onSurfaceVariant))
            if (idx == 0) {
                head.addView(
                    txt("NEW", TypeRole.LabelSmall.size, c.onPrimary, heavy = true).apply {
                        setPadding(dp(Space.s), dp(Space.xxs), dp(Space.s), dp(Space.xxs))
                        background = roundBg(c.primary, Shape.FULL)
                        gravity = Gravity.CENTER
                        minHeight = dp(Size.pill)
                    },
                    LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(Space.s) }
                )
            }
            col.addView(head)
            for (item in e.items) {
                // 悬挂缩进：圆点单独占一列，折行后与文字左缘对齐
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(Space.xs), 0, 0)
                }
                row.addView(
                    txt("·", TypeRole.BodySmall.size, c.onSurfaceVariant).apply { gravity = Gravity.TOP },
                    LinearLayout.LayoutParams(dp(Space.m), WRAP)
                )
                row.addView(
                    txt(item.text(), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                        setLineSpacing(dpf(Space.xs), 1f)
                    },
                    LinearLayout.LayoutParams(0, WRAP, 1f)
                )
                col.addView(row)
            }
        }
        val scroller = ScrollView(this).apply {
            addView(col, ViewGroup.LayoutParams(MATCH, WRAP))
        }
        MdDialog(this, c)
            .title(L.t("changelog"))
            .content(scroller, 330f)
            .positive(L.t("close")) { }
            .show()
        }
    }

    /**
     * 开源许可：整份 `res/raw/third_party_notices.txt` 放进对话框的可滚动正文。
     * 版式与更新日志一致（BodySmall / onSurfaceVariant），不重排原文的换行。
     */
    fun showLicenses() {
        act.run {
            val notice = try {
                resources.openRawResource(R.raw.third_party_notices).bufferedReader().use { it.readText() }
            } catch (e: Exception) {
                ""
            }
            val body = txt(notice, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setLineSpacing(dpf(Space.xs), 1f)
                setTextIsSelectable(true)
                setPadding(dp(Space.s), 0, dp(Space.s), 0)
            }
            val scroller = ScrollView(this).apply {
                addView(body, ViewGroup.LayoutParams(MATCH, WRAP))
            }
            MdDialog(this, c)
                .title(L.t("licenses"))
                .content(scroller, 360f)
                .positive(L.t("close")) { }
                .show()
        }
    }

    // ---------------------------------------------------------------- csv

    // ---------------------------------------------------------------- webdav

    fun askDav() {
        act.run {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val urlField = fieldInput(
            store.davUrl, numeric = false, hint = "https://host/dav/kioku-ledger.json", uri = true
        )
        val userField = fieldInput(store.davUser, numeric = false, hint = L.t("dav_user"))
        val passField = fieldInput(store.davPass, numeric = false, password = true, hint = L.t("dav_pass"))
        box.addView(urlField, lpw(bottom = Space.xs))
        // 地址要填到「文件」而不是目录：同步就是把整个 bundle 上传到这个 URL
        box.addView(
            txt(L.t("dav_url_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setPadding(dp(Space.s), 0, dp(Space.s), dp(Space.s))
            },
            lpw()
        )
        box.addView(userField, lpw(bottom = Space.s))
        box.addView(passField)
        MdDialog(this, c)
            .title(L.t("dav_section"))
            .content(box)
            .negative(L.t("cancel"))
            .positiveGuard {
                val raw = urlField.text.toString().trim()
                if (raw.isNotEmpty() && DavEndpoint.normalize(raw) == null) {
                    toast(L.t("dav_url_invalid"))
                    false
                } else true
            }
            .positive(L.t("save")) {
                val raw = urlField.text.toString().trim()
                store.davUrl = DavEndpoint.normalize(raw) ?: ""
                store.davUser = userField.text.toString().trim()
                store.davPass = passField.text.toString()
                showPage(page)
            }
            .show()
        }
    }

    fun runSync() {
        act.run {
        if (store.davUrl.isBlank()) {
            toast(L.t("no_url"))
            askDav()
            return
        }
        toast(L.t("syncing"))
        Thread {
            val r = SyncEngine.sync(store)
            runOnUiThread {
                if (r.ok) {
                    toast(String.format(L.t("sync_ok"), r.pulled))
                    // 两边都改过同一条记录：合并时按修改时间取新，但要让用户知道发生了覆盖
                    if (store.lastConflicts > 0) {
                        MdDialog(this, c)
                            .title(L.t("sync_conflict"))
                            .body(
                                String.format(
                                    L.t("sync_conflict_body"),
                                    store.lastConflicts,
                                    store.lastConflictRemoteWins,
                                    store.lastConflicts - store.lastConflictRemoteWins
                                )
                            )
                            .positive(L.t("ok")) { }
                            .show()
                    }
                } else {
                    toast(L.t("sync_fail") + "  (" + r.message + ")")
                }
                showPage(page)
            }
        }.start()
        }
    }

    fun lastSyncText(): String = act.run {
        if (store.lastSync == 0L) L.t("never") else fmtDateTime(store.lastSync)
    }

    fun fmtDateTime(ms: Long): String = act.run {
        try {
        Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
        } catch (e: Exception) {
        "—"
        }
    }
    fun davLabel(): String {
        act.run {
        val u = store.davUrl
        if (u.isBlank()) return L.t("not_set")
        val trimmed = u.substringAfter("://").removeSuffix("/")
        return if (trimmed.length > 26) "…" + trimmed.takeLast(25) else trimmed
        }
    }


    fun exportCsv() {
        act.run {
        val name = "KiokuLedger_" + LocalDate.now().toString() + ".csv"
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/csv"
            putExtra(Intent.EXTRA_TITLE, name)
        }
        try {
            startActivityForResult(i, REQ_CSV)
        } catch (e: Exception) {
            toast(L.t("export_fail"))
        }
        }
    }

    /** 3.92 导出：两个选项——Kioku 无损 CSV 包（ZIP）或纯 Sprouts 兼容 CSV。 */
    fun exportChooser() {
        act.run {
            MdDialog(this, c)
                .title(L.t("export"))
                .body(L.t("export_choose_body"))
                .items(listOf(L.t("export_kioku"), L.t("export_sprouts")), -1) { i ->
                    act.exportKind = if (i == 0) "kioku" else "sprouts"
                    val date = LocalDate.now().toString()
                    val i2 = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        runCatching {
                            putExtra(
                                android.provider.DocumentsContract.EXTRA_INITIAL_URI,
                                android.provider.DocumentsContract.buildDocumentUri(
                                    "com.android.externalstorage.documents", "primary:Download"
                                )
                            )
                        }
                        if (i == 0) {
                            type = "application/zip"
                            putExtra(Intent.EXTRA_TITLE, "KiokuLedger_$date.zip")
                        } else {
                            type = "text/csv"
                            putExtra(Intent.EXTRA_TITLE, "Sprouts_$date.csv")
                        }
                    }
                    try {
                        startActivityForResult(i2, REQ_CSV)
                    } catch (e: Exception) {
                        toast(L.t("export_fail"))
                    }
                }
                .negative(L.t("cancel"))
                .show()
        }
    }

    /** onActivityResult(REQ_CSV) 的统一落点：按 exportKind 走无损包 / 纯 Sprouts。 */
    fun writeExport(uri: Uri) {
        if (act.exportKind == "sprouts") writeSproutsCsv(uri) else writeKiokuZip(uri)
    }

    fun writeKiokuZip(uri: Uri) {
        act.run {
            try {
                val bundle = store.exportKiokuBundle(AppInfo.versionName(this))
                val bytes = KiokuBundle.write(bundle)
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes); out.flush()
                } ?: throw IllegalStateException("no stream")
                toast(L.t("export_done"))
            } catch (e: Exception) {
                android.util.Log.e("KiokuExport", "kioku zip export failed", e)
                toast(L.t("export_fail"))
            }
        }
    }

    fun writeSproutsCsv(uri: Uri) {
        act.run {
            try {
                val rows = store.exportVouchers()
                val bytes = SproutsExport.write(rows, store.currency, SproutsCsv.isoCurrency(store.currency))
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes); out.flush()
                } ?: throw IllegalStateException("no stream")
                toast(L.t("export_done"))
            } catch (e: Exception) {
                android.util.Log.e("KiokuExport", "sprouts csv export failed", e)
                toast(L.t("export_fail"))
            }
        }
    }

    fun importCsv() {
        act.run {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        try {
            startActivityForResult(i, REQ_IMPORT)
        } catch (e: Exception) {
            toast(L.t("import_fail"))
        }
        }
    }

    fun writeCsv(uri: Uri) {
        act.run {
        try {
            // 按凭证导出：带 Entry ID，转账/期初也在里面，重复导入幂等
            val rows = store.exportVouchers()
            val bytes = Vouchers.write(rows, store.currency, SproutsCsv.isoCurrency(store.currency))
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
                out.flush()
            }
            toast(L.t("export_done"))
        } catch (e: Exception) {
            toast(L.t("export_fail"))
        }
        }
    }

    fun readCsv(uri: Uri) {
        act.run {
        try {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes == null) {
                toast(L.t("import_fail"))
                return
            }
            // 带 Entry ID 的包走「按凭证合并」，否则回落到 Sprouts / 旧格式
            val vouchers = Vouchers.read(bytes)
            if (vouchers != null) {
                if (vouchers.isEmpty()) {
                    toast(L.t("import_none"))
                    return
                }
                // 先预览再确认：把「会新增几条、会更新几条、重复导入无变化几条」摆出来
                val plan = store.previewVouchers(vouchers)
                MdDialog(this, c)
                    .title(L.t("import_preview"))
                    .body(
                        String.format(
                            L.t("import_preview_body"), plan.added, plan.updated, plan.same, plan.invalid
                        )
                    )
                    .negative(L.t("cancel"))
                    .positive(L.t("import_confirm")) {
                        val (added, updated) = store.importVouchers(vouchers)
                        toast(String.format(L.t("import_vouchers"), added, updated))
                        month = YearMonth.now()
                        showPage(page)
                    }
                    .show()
                return
            }
            val parsed = SproutsCsv.read(bytes, store.baseCurrency)
            if (parsed.rows.isEmpty()) {
                toast(L.t("import_none"))
                return
            }
            val counts = store.importRows(
                parsed.rows, parsed.discounts, parsed.refunds, parsed.transfers
            )
            // 导入结果是多行汇总：Toast 在多数 ROM 上只显示 2 行，
            // 改成 M3 对话框把「导入数 / 重复数 / 折扣 / 退款 / 未映射账户 / 跳过转账」一次列清。
            val lines = ArrayList<String>()
            lines.add(String.format(L.t("import_ok"), counts.added, counts.dup))
            // 外币行缺汇率：read() 已跳过，单独说清，不然用户只会发现「少了几条」
            if (parsed.unrated > 0) {
                lines.add(String.format(L.t("import_unrated"), parsed.unrated))
            }
            if (counts.discountsApplied > 0 || counts.discountsUnmatched > 0) {
                lines.add(
                    String.format(
                        L.t("import_discounts"),
                        counts.discountsApplied, counts.discountsUnmatched
                    )
                )
            }
            if (counts.refundsApplied > 0 || counts.refundsUnmatched > 0) {
                lines.add(
                    String.format(
                        L.t("import_refunds"),
                        counts.refundsApplied, counts.refundsUnmatched
                    )
                )
            }
            if (counts.unmapped.isNotEmpty()) {
                lines.add(String.format(L.t("import_unmapped"), counts.unmapped.joinToString("、")))
            }
            if (counts.transfersApplied > 0 || counts.transfersUnmatched > 0) {
                lines.add(
                    String.format(
                        L.t("import_transfers"),
                        counts.transfersApplied, counts.transfersUnmatched
                    )
                )
            }
            month = YearMonth.now()
            showPage(page)
            MdDialog(this, c)
                .title(L.t("import_done"))
                .body(lines.joinToString("\n"))
                .positive(L.t("ok")) { }
                .show()
            month = YearMonth.now()
            showPage(page)
        } catch (e: Exception) {
            toast(L.t("import_fail"))
        }
        }
    }
}
