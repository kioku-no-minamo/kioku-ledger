package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.content.Context
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.TextWatcher
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate

/**
 * 搜索页（v3.89）：从原来的「搜索与筛选」底部面板重构为独立整页。
 *
 * 设计：
 * - 顶部关键字输入框：直接搜备注（主备注 / 折扣备注 / 退款备注），输入即生效（140ms debounce）；
 * - 搜索条件全部作为 chip：关键字、日期 range、类型、项目、商户、标签、账户、科目、金额 range；
 *   **每一条都是 AND**；同一维度可加多个 chip（例如两个标签 = 同时具备两个标签）；
 * - `+ 添加条件` 打开条件菜单；点 chip 编辑，点 × 删除；`Clear` 一键清空；
 * - 结果实时列在页内（跨全部月份，含转账 / 期初，退款凭证本身不单列、退款备注挂原凭证），
 *   支持关键字高亮片段；点结果打开凭证；从凭证返回 / 保存后回到搜索页；
 * - 条件复用 `act.dimFilters`：离开搜索页后 Home / Stats / Reports / Vouchers / 日历沿用同一套 AND 条件，
 *   Home chip 行可点回搜索页继续编辑（v3.87 的筛选状态模型保留）。
 *
 * 关键词只搜备注文本（含退款 / 折扣备注）；其它数据通过结构化条件搜索（选择器支持拼音 / 罗马字）。
 */
internal class SearchPage(
    private val act: MainActivity,
    private val c: Colors,
    private val store: Store
) {
    private val ctx: Context = act

    private var scroll: ScrollView? = null
    private var search: EditText? = null
    private var chipsHost: LinearLayout? = null
    private var resultsBox: LinearLayout? = null
    private var countView: TextView? = null
    private var clearAll: TextView? = null

    /** 程序性改搜索框（回填 / 芯片删除）时，别让 TextWatcher 又反过来改 dimFilters。 */
    private var textGuard = false
    private var pendingRefresh: Runnable? = null
    private var pendingTagIds: Set<Long>? = null
    private var openingResult = false

    private fun dp(v: Float): Int = ctx.dp(v)
    private fun money(minor: Long): String = moneyText(minor, store.currency)

    fun build(): View {
        val (sv, col) = act.pageScroll()
        scroll = sv

        val field = EditText(ctx).apply {
            hint = L.t("search_hint")
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeRole.BodyLarge.size)
            typeface = Font.of(ctx, 400)
            letterSpacing = TypeRole.BodyLarge.letter / TypeRole.BodyLarge.size
            setTextColor(c.onSurface)
            setHintTextColor(withAlpha(c.onSurfaceVariant, 0.7f))
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            background = ctx.overlayFieldBg(c, c.surfaceContainerHigh)
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setPadding(dp(Space.l), 0, dp(Space.l), 0)
            includeFontPadding = false
            isSingleLine = true
            // isSingleLine 会重置 minHeight，必须在它之后设置。
            minHeight = dp(Size.textField)
            isFocusable = true
            isFocusableInTouchMode = true
        }
        search = field
        val initialNote = act.dimFilters.firstOrNull { it.note != null }?.note?.trim().orEmpty()
        if (initialNote.isNotEmpty()) {
            textGuard = true
            field.setText(initialNote)
            field.setSelection(initialNote.length)
            textGuard = false
        }
        field.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                flushSearchNow()
                act.hideKeyboard()
                field.clearFocus()
                true
            } else false
        }
        col.addView(field, LinearLayout.LayoutParams(MATCH, WRAP))
        col.addView(
            ctx.txt(L.t("search_and_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setLineSpacing(ctx.dpf(Space.xs), 1f)
                setPadding(dp(Space.xs), dp(Space.xs), dp(Space.xs), 0)
            },
            LinearLayout.LayoutParams(MATCH, WRAP)
        )

        // ---- 条件区：每个搜索条件一个 chip（+ Add condition）
        val condHead = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.touchMin)
        }
        condHead.addView(
            View(ctx).apply { background = ctx.roundBg(c.primary, Shape.FULL) },
            LinearLayout.LayoutParams(dp(Size.sectionMarkW), dp(Size.sectionMarkH))
        )
        condHead.addView(
            ctx.txt(L.t("search_conditions"), TypeRole.TitleMedium.size, c.onSurface, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(Space.m) }
        )
        val clear = ctx.txt(L.t("filter_clear"), TypeRole.LabelLarge.size, c.primary, medium = true).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(Size.touchMin)
            setPadding(dp(Space.l), 0, dp(Space.l), 0)
            background = ctx.rippleBg(0x00000000, Shape.FULL, withAlpha(c.primary, StateLayer.PRESSED))
            isClickable = true
            isFocusable = true
            setOnClickListener { clearAllFilters() }
        }
        clearAll = clear
        condHead.addView(clear, LinearLayout.LayoutParams(WRAP, WRAP))
        col.addView(condHead, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xl) })
        val chips = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        chipsHost = chips
        col.addView(chips, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) })

        // ---- 结果区
        val rh = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.touchMin)
        }
        rh.addView(
            View(ctx).apply { background = ctx.roundBg(c.primary, Shape.FULL) },
            LinearLayout.LayoutParams(dp(Size.sectionMarkW), dp(Size.sectionMarkH))
        )
        rh.addView(
            ctx.txt(L.t("search_results"), TypeRole.TitleMedium.size, c.onSurface, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(Space.m) }
        )
        val cv = ctx.txt("0", TypeRole.LabelMedium.size, c.onSecondaryContainer, heavy = true).apply {
            gravity = Gravity.CENTER
            background = ctx.roundBg(c.secondaryContainer, Shape.FULL)
            setPadding(dp(Space.s), 0, dp(Space.s), 0)
            minHeight = dp(Size.pill)
            includeFontPadding = false
        }
        countView = cv
        rh.addView(cv, LinearLayout.LayoutParams(WRAP, WRAP))
        col.addView(rh, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xl) })

        val rb = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        resultsBox = rb
        col.addView(rb, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xs) })

        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c2: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c2: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (textGuard) return
                scheduleRefresh()
            }
        })
        render()
        return sv
    }

    // ---------------------------------------------------------------- keyword

    private fun scheduleRefresh() {
        val s = search ?: return
        pendingRefresh?.let { s.removeCallbacks(it) }
        val r = Runnable {
            pendingRefresh = null
            if (s.isAttachedToWindow) syncKeywordFromField()
        }
        pendingRefresh = r
        s.postDelayed(r, 140L)
    }

    private fun flushSearchNow() {
        val s = search ?: return
        pendingRefresh?.let { s.removeCallbacks(it); pendingRefresh = null }
        if (s.isAttachedToWindow) syncKeywordFromField()
    }

    private fun syncKeywordFromField() {
        val q = search?.text?.toString()?.trim().orEmpty()
        val has = act.dimFilters.any { it.note != null }
        if (q.isEmpty()) {
            if (has) {
                act.dimFilters = act.dimFilters.filterNot { it.note != null }
                render()
            }
        } else {
            val cur = act.dimFilters.firstOrNull { it.note != null }
            if (cur?.note != q) {
                act.dimFilters = act.dimFilters.filterNot { it.note != null } + keywordFilter(q)
                render()
            }
        }
    }

    private fun keywordFilter(q: String): DimFilter =
        DimFilter(false, 0L, noteFilterLabel(q), note = q)

    private fun focusKeyword() {
        val s = search ?: return
        scroll?.post { scroll?.smoothScrollTo(0, 0) }
        s.requestFocus()
        s.setSelection(s.text.length)
        val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        s.postDelayed({ imm.showSoftInput(s, InputMethodManager.SHOW_IMPLICIT) }, 160L)
    }

    private fun dismissKeyboardForDialog() {
        val s = search
        pendingRefresh?.let { s?.removeCallbacks(it); pendingRefresh = null }
        // 先 hide（要看 currentFocus 的 windowToken）再清焦点；反过来 hideKeyboard 会直接 return。
        act.hideKeyboard()
        act.currentFocus?.clearFocus()
    }

    // ---------------------------------------------------------------- chips

    private fun render() {
        renderChips()
        renderResults()
    }

    private fun renderChips() {
        val host = chipsHost ?: return
        host.removeAllViews()
        val fallbackW = (act.contentWidthPx() - dp(Space.page * 2f)).coerceAtLeast(dp(Size.touchMin))
        val flow = ChipFlow(ctx, dp(Space.s), dp(Space.s), fallbackW)
        for (f in act.dimFilters) {
            val chip = with(Components) {
                ctx.m3InputChip(
                    label = f.label,
                    selected = true,
                    onBody = { editCondition(f) },
                    onClose = { removeCondition(f) },
                    c = c
                )
            }
            flow.addView(chip)
        }
        flow.addView(
            with(Components) {
                ctx.m3InputChip(
                    label = L.t("search_add_condition"),
                    selected = false,
                    onBody = { showAddMenu() },
                    c = c
                )
            }
        )
        host.addView(flow, LinearLayout.LayoutParams(MATCH, WRAP))
        clearAll?.visibility = if (act.dimFilters.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun removeCondition(f: DimFilter) {
        act.dimFilters = act.dimFilters.filterNot { it == f }
        if (f.note != null) {
            pendingRefresh?.let { search?.removeCallbacks(it); pendingRefresh = null }
            textGuard = true
            search?.setText("")
            textGuard = false
        }
        render()
    }

    private fun clearAllFilters() {
        act.dimFilters = emptyList()
        pendingRefresh?.let { search?.removeCallbacks(it); pendingRefresh = null }
        textGuard = true
        search?.setText("")
        textGuard = false
        render()
        scroll?.post { scroll?.smoothScrollTo(0, 0) }
    }

    private fun editCondition(f: DimFilter) {
        when {
            f.note != null -> focusKeyword()
            f.day != null -> pickDateRange(null)
            f.fromDate != null || f.toDate != null -> pickDateRange(f)
            f.amountMinMinor != null || f.amountMaxMinor != null -> askAmountRange(f)
            f.kind != null || f.entryKind != null -> pickType(f)
            f.isAccount -> pickAccount(f)
            f.isCategory -> pickCategory(f)
            f.isTag -> pickTags()
            f.isProject -> pickProject(f)
            else -> pickMerchant(f)
        }
    }

    /** 把一条结构化条件写入列表：替换同一条件的旧 chip；同类同值不重复添加。 */
    private fun putCondition(existing: DimFilter?, fresh: DimFilter) {
        val list = act.dimFilters.toMutableList()
        if (existing != null) {
            list.remove(existing)
        }
        if (list.none { sameTarget(it, fresh) }) list.add(fresh)
        act.dimFilters = list
        render()
    }

    private fun sameTarget(a: DimFilter, b: DimFilter): Boolean =
        a.isProject == b.isProject && a.isTag == b.isTag && a.isAccount == b.isAccount &&
            a.isCategory == b.isCategory && a.id == b.id && a.day == b.day &&
            a.kind == b.kind && a.note == b.note && a.fromDate == b.fromDate &&
            a.toDate == b.toDate && a.amountMinMinor == b.amountMinMinor &&
            a.amountMaxMinor == b.amountMaxMinor && a.entryKind == b.entryKind

    private fun showAddMenu() {
        flushSearchNow()
        dismissKeyboardForDialog()
        val labels = listOf(
            L.t("search_cond_keyword"), L.t("date"), L.t("project"), L.t("merchant"),
            L.t("tags"), L.t("account"), L.t("category"), L.t("search_cond_type"), L.t("amount")
        )
        MdDialog(act, c)
            .title(L.t("search_add_condition"))
            .items(labels, -1) { i ->
                when (i) {
                    0 -> search?.postDelayed({ focusKeyword() }, 260L)
                    1 -> pickDateRange(null)
                    2 -> pickProject(null)
                    3 -> pickMerchant(null)
                    4 -> pickTags()
                    5 -> pickAccount(null)
                    6 -> pickCategory(null)
                    7 -> pickType(null)
                    8 -> askAmountRange(null)
                }
            }
            .negative(L.t("cancel"))
            .show()
    }

    // ---------------------------------------------------------------- dimension / account / category pickers

    private fun openSinglePicker(
        title: String,
        options: List<DimOption>,
        selectedId: Long?,
        onPick: (Long) -> Unit
    ) {
        flushSearchNow()
        dismissKeyboardForDialog()
        DimensionPickerDialog(
            act = act,
            c = c,
            title = title,
            hint = null,
            multi = false,
            initialOptions = options,
            initialSelected = if (selectedId != null) setOf(selectedId) else emptySet(),
            onSelectionChanged = {},
            onSingleSelected = { id -> if (id != null) onPick(id) },
            onAddRequested = {},
            onDismissed = {},
            showNone = false,
            showAdd = false
        )
    }

    private fun pickProject(existing: DimFilter?) {
        val list = store.allProjects().sortedWith(compareBy({ it.archived }, { it.sortOrder }, { it.id }))
        val opts = list.map {
            DimOption(it.id, it.name + if (it.archived) " · " + L.t("archived") else "")
        }
        openSinglePicker(L.t("project"), opts, existing?.id) pick@{ id ->
            val p = list.firstOrNull { it.id == id } ?: return@pick
            putCondition(existing, DimFilter(true, p.id, L.t("project") + " · " + p.name))
        }
    }

    private fun pickMerchant(existing: DimFilter?) {
        val list = store.allMerchants().sortedWith(compareBy({ it.archived }, { it.name }, { it.id }))
        val opts = list.map {
            DimOption(it.id, it.name + if (it.archived) " · " + L.t("archived") else "")
        }
        openSinglePicker(L.t("merchant"), opts, existing?.id) pick@{ id ->
            val m = list.firstOrNull { it.id == id } ?: return@pick
            putCondition(existing, DimFilter(false, m.id, L.t("merchant") + " · " + m.name))
        }
    }

    private fun accountDisplay(a: Account): String {
        val cur = if (a.currency != store.baseCurrency) " · " + a.currency else ""
        val arch = if (a.archived) " · " + L.t("archived") else ""
        return accountLabel(a) + cur + arch
    }

    private fun pickAccount(existing: DimFilter?) {
        val list = store.accounts().filter { it.leaf && it.isBalanceSide }
            .sortedWith(compareBy({ it.type.ordinal }, { it.sortOrder }, { it.id }))
        val opts = list.map { DimOption(it.id, accountDisplay(it)) }
        openSinglePicker(L.t("account"), opts, existing?.id) pick@{ id ->
            val a = list.firstOrNull { it.id == id } ?: return@pick
            putCondition(existing, DimFilter(false, a.id, L.t("account") + " · " + accountDisplay(a), isAccount = true))
        }
    }

    private fun pickCategory(existing: DimFilter?) {
        val all = store.accounts()
        val list = CategoryOrder.display(all).filter { it.leaf && it.isExpenseSide }
        fun disp(a: Account): String =
            categoryPathLabel(a, all) + if (a.archived) " · " + L.t("archived") else ""
        val opts = list.map { DimOption(it.id, disp(it)) }
        openSinglePicker(L.t("category"), opts, existing?.id) pick@{ id ->
            val a = list.firstOrNull { it.id == id } ?: return@pick
            putCondition(existing, DimFilter(false, a.id, L.t("category") + " · " + disp(a), isCategory = true))
        }
    }

    private fun pickTags() {
        flushSearchNow()
        dismissKeyboardForDialog()
        val tags = store.tags()
        val initial = act.dimFilters.filter { it.isTag }.map { it.id }.toSet()
        pendingTagIds = initial
        DimensionPickerDialog(
            act = act,
            c = c,
            title = L.t("tags"),
            hint = null,
            multi = true,
            initialOptions = tags.map { DimOption(it.id, it.name) },
            initialSelected = initial,
            onSelectionChanged = { ids -> pendingTagIds = ids },
            onSingleSelected = {},
            onAddRequested = {},
            onDismissed = {
                val chosen = pendingTagIds ?: initial
                val rest = act.dimFilters.filterNot { it.isTag }.toMutableList()
                for (t in tags) {
                    if (t.id in chosen) {
                        rest.add(DimFilter(false, t.id, L.t("tags") + " · " + t.name, isTag = true))
                    }
                }
                act.dimFilters = rest
                render()
            },
            showNone = false,
            showAdd = false
        )
    }

    // ---------------------------------------------------------------- type / date / amount

    private fun typeChipLabel(code: String): String =
        L.t("search_cond_type") + " · " + searchTypeLabel(code)

    private fun pickType(existing: DimFilter?) {
        flushSearchNow()
        dismissKeyboardForDialog()
        val codes = listOf(
            SearchFacts.KIND_EXPENSE, SearchFacts.KIND_INCOME,
            SearchFacts.KIND_TRANSFER, SearchFacts.KIND_OPENING
        )
        val cur = when {
            existing?.kind == FlowKind.EXPENSE -> SearchFacts.KIND_EXPENSE
            existing?.kind == FlowKind.INCOME -> SearchFacts.KIND_INCOME
            else -> existing?.entryKind
        }
        MdDialog(act, c)
            .title(L.t("search_cond_type"))
            .items(codes.map { searchTypeLabel(it) }, codes.indexOf(cur)) { i ->
                val code = codes[i]
                val rest = act.dimFilters.filterNot { it.kind != null || it.entryKind != null }.toMutableList()
                val fresh = when (code) {
                    SearchFacts.KIND_EXPENSE -> DimFilter(
                        false, 1L, typeChipLabel(code), kind = FlowKind.EXPENSE
                    )
                    SearchFacts.KIND_INCOME -> DimFilter(
                        false, 2L, typeChipLabel(code), kind = FlowKind.INCOME
                    )
                    else -> DimFilter(false, 0L, typeChipLabel(code), entryKind = code)
                }
                rest.add(fresh)
                act.dimFilters = rest
                render()
            }
            .negative(L.t("cancel"))
            .show()
    }

    private fun parseIsoDate(s: String?): LocalDate? = try {
        if (s.isNullOrEmpty()) null else LocalDate.parse(s)
    } catch (e: Exception) {
        null
    }

    private fun pickDateRange(existing: DimFilter?) {
        flushSearchNow()
        dismissKeyboardForDialog()
        val today = LocalDate.now()
        val start0 = parseIsoDate(existing?.fromDate) ?: today.withDayOfMonth(1)
        val end0 = parseIsoDate(existing?.toDate) ?: today
        var start = start0
        val startPicker = MiniDatePicker(act, c, start0) { d -> start = d }
        MdDialog(act, c)
            .title(L.t("date") + " · " + L.t("search_date_from"))
            .content(startPicker)
            .negative(L.t("cancel"))
            .positive(L.t("next")) {
                var end = if (end0.isBefore(start)) start else end0
                val endPicker = MiniDatePicker(act, c, end) { d -> end = d }
                MdDialog(act, c)
                    .title(L.t("date") + " · " + L.t("search_date_to"))
                    .content(endPicker)
                    .negative(L.t("cancel"))
                    .positiveGuard {
                        if (end.isBefore(start)) {
                            act.toast(L.t("search_date_invalid"))
                            false
                        } else true
                    }
                    .positive(L.t("filter_apply")) { setDateRange(start, end) }
                    .show()
            }
            .show()
    }

    private fun setDateRange(start: LocalDate, end: LocalDate) {
        act.dimFilters = act.dimFilters.filterNot {
            it.day != null || it.fromDate != null || it.toDate != null
        } + DimFilter(
            false, 0L, searchDateLabel(start.toString(), end.toString()),
            fromDate = start.toString(), toDate = end.toString()
        )
        render()
    }

    private fun plainAmount(minor: Long): String =
        if (minor % 100L == 0L) (minor / 100L).toString()
        else String.format(java.util.Locale.US, "%.2f", minor / 100.0)

    private fun amountField(hint: String, initial: String): EditText = EditText(ctx).apply {
        this.hint = hint
        setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeRole.BodyLarge.size)
        typeface = Font.of(ctx, 400)
        setTextColor(c.onSurface)
        setHintTextColor(withAlpha(c.onSurfaceVariant, 0.7f))
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        imeOptions = EditorInfo.IME_ACTION_DONE
        background = ctx.overlayFieldBg(c, c.surfaceContainerHigh)
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        setPadding(dp(Space.l), 0, dp(Space.l), 0)
        includeFontPadding = false
        isSingleLine = true
        minHeight = dp(Size.textField)
        setText(initial)
    }

    private fun askAmountRange(existing: DimFilter?) {
        flushSearchNow()
        dismissKeyboardForDialog()
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val minField = amountField(L.t("search_amount_min"), existing?.amountMinMinor?.let { plainAmount(it) } ?: "")
        val maxField = amountField(L.t("search_amount_max"), existing?.amountMaxMinor?.let { plainAmount(it) } ?: "")
        col.addView(minField, LinearLayout.LayoutParams(MATCH, WRAP))
        col.addView(maxField, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) })
        col.addView(
            ctx.txt(L.t("search_amount_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setPadding(dp(Space.xs), dp(Space.s), dp(Space.xs), 0)
            },
            LinearLayout.LayoutParams(MATCH, WRAP)
        )
        val err = ctx.txt("", TypeRole.BodySmall.size, c.error).apply {
            visibility = View.GONE
            setPadding(dp(Space.xs), dp(Space.xs), dp(Space.xs), 0)
        }
        col.addView(err, LinearLayout.LayoutParams(MATCH, WRAP))

        var remove = false
        var next: DimFilter? = null
        fun parse(f: EditText): Pair<Boolean, Long?> {
            val raw = f.text.toString().trim().replace(",", "")
            if (raw.isEmpty()) return true to null
            val d = raw.toDoubleOrNull()
            if (d == null || d < 0.0 || d.isNaN() || d.isInfinite()) return false to null
            return true to Math.round(d * 100.0)
        }

        MdDialog(act, c)
            .title(L.t("amount"))
            .content(col)
            .negative(L.t("cancel"))
            .positiveGuard {
                val (ok1, lo) = parse(minField)
                val (ok2, hi) = parse(maxField)
                if (!ok1 || !ok2) {
                    err.text = L.t("invalid_amount")
                    err.visibility = View.VISIBLE
                    false
                } else {
                    err.visibility = View.GONE
                    if (lo == null && hi == null) {
                        remove = true
                    } else {
                        val mn = if (lo != null && hi != null) minOf(lo, hi) else lo
                        val mx = if (lo != null && hi != null) maxOf(lo, hi) else hi
                        next = DimFilter(
                            false, 0L, searchAmountLabel(mn, mx, store.currency),
                            amountMinMinor = mn, amountMaxMinor = mx
                        )
                    }
                    true
                }
            }
            .positive(L.t("ok")) {
                val rest = act.dimFilters.filterNot {
                    it.amountMinMinor != null || it.amountMaxMinor != null
                }.toMutableList()
                if (!remove) next?.let { rest.add(it) }
                act.dimFilters = rest
                render()
            }
            .show()
    }

    // ---------------------------------------------------------------- results

    private class ResultContext(
        val accs: Map<Long, Account>,
        val refunds: Map<Long, List<String>>,
        val tags: Map<Long, List<Long>>,
        val projects: Map<Long, String>,
        val merchants: Map<Long, String>,
        val tagNames: Map<Long, String>,
        val keyword: String,
        val terms: List<String>
    )

    private fun renderResults() {
        val box = resultsBox ?: return
        box.removeAllViews()
        val filters = act.dimFilters
        val keyword = filters.filter { it.note != null && it.note.isNotBlank() }
            .joinToString(" ") { it.note!!.trim() }.trim()
        val terms = NoteSearch.parse(keyword)
        val all = store.entriesMatching(filters).filter { it.refundOf == null && it.feeOf == null }
        val total = all.size
        countView?.text = String.format(L.t("vouchers_count"), total)
        if (total == 0) {
            val empty = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = ctx.roundBg(c.surfaceContainerLow, Shape.XL)
                setPadding(dp(Space.l), dp(Space.xl), dp(Space.l), dp(Space.xl))
            }
            empty.addView(
                ImageView(ctx).apply {
                    setImageResource(R.drawable.brand_kioku_mark)
                    setColorFilter(withAlpha(c.primary, 0.26f))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                LinearLayout.LayoutParams(dp(Size.brandMark), dp(Size.brandMark))
            )
            empty.addView(
                ctx.txt(L.t("no_match"), TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(Space.m), 0, 0)
                },
                LinearLayout.LayoutParams(MATCH, WRAP)
            )
            box.addView(empty, LinearLayout.LayoutParams(MATCH, WRAP))
            return
        }

        val accs = store.accountMap()
        val rc = ResultContext(
            accs = accs,
            refunds = store.refundNotesByEntry(),
            tags = store.db.entryTagMap(),
            projects = store.allProjects().associate { it.id to it.name },
            merchants = store.allMerchants().associate { it.id to it.name },
            tagNames = store.tags().associate { it.id to it.name },
            keyword = keyword,
            terms = terms
        )
        val shown = all.take(RESULT_LIMIT)
        for (e in shown) {
            val row = resultRow(e, rc)
            box.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = dp(Space.s)
            })
        }
        if (total > shown.size) {
            box.addView(
                ctx.txt(
                    String.format(L.t("search_show_limited"), shown.size, total),
                    TypeRole.BodySmall.size, c.onSurfaceVariant
                ).apply { setPadding(dp(Space.xs), dp(Space.m), dp(Space.xs), 0) },
                LinearLayout.LayoutParams(MATCH, WRAP)
            )
        }
    }

    private fun pnlLegs(e: Entry, rc: ResultContext): List<Posting> =
        e.postings.filter { p -> rc.accs[p.accountId]?.let { it.leaf && it.isExpenseSide } == true }

    private fun titleFor(legs: List<Posting>, e: Entry, rc: ResultContext): String {
        if (legs.isNotEmpty()) {
            val names = legs.mapNotNull { rc.accs[it.accountId]?.let { a -> accountLabel(a) } }.distinct()
            return names.joinToString(" · ").ifEmpty { "—" }
        }
        val equity = e.postings.any { rc.accs[it.accountId]?.type == AccType.EQUITY }
        return L.t(if (equity) "voucher_opening" else "voucher_transfer")
    }

    private fun amountFor(e: Entry, legs: List<Posting>, rc: ResultContext): Pair<String, Boolean> {
        if (legs.isNotEmpty()) {
            val exp = legs.filter { rc.accs[it.accountId]?.type == AccType.EXPENSE }
            val chosen = if (exp.isNotEmpty()) exp else legs
            val income = exp.isEmpty()
            val totalMinor = chosen.sumOf { kotlin.math.abs(it.amountMinor) }
            val others = e.postings.filter { p -> chosen.none { it === p } }
            val moneyLeg = if (others.size == 1) {
                others.firstOrNull {
                    it.origCurrency.isNotEmpty() &&
                        !it.origCurrency.equals(store.baseCurrency, ignoreCase = true)
                }
            } else null
            val body = if (moneyLeg != null) {
                Currencies.format(kotlin.math.abs(moneyLeg.origMinor), moneyLeg.origCurrency, L.moneyLocale())
            } else moneyText(totalMinor, store.currency)
            return ((if (income) "+" else "-") + body) to income
        }
        return moneyText(SearchFacts.amountMinor(e, rc.accs), store.currency) to false
    }

    private fun accountLine(e: Entry, legs: List<Posting>, rc: ResultContext): String {
        val balance = e.postings.filter { p ->
            rc.accs[p.accountId]?.let { it.leaf && it.isBalanceSide } == true
        }
        if (balance.isEmpty()) return ""
        fun name(p: Posting): String = rc.accs[p.accountId]?.let { accountLabel(it) } ?: "—"
        val names = if (legs.isNotEmpty()) {
            balance.map { name(it) }.distinct()
        } else {
            fun signed(p: Posting): Long =
                (rc.accs[p.accountId]?.type?.balanceSign ?: 1L) * p.amountMinor
            val from = balance.filter { signed(it) < 0 }
            val to = balance.filter { signed(it) > 0 }
            if (from.isNotEmpty() && to.isNotEmpty()) {
                (from.map { name(it) } + to.map { name(it) }).distinct()
            } else balance.map { name(it) }.distinct()
        }
        if (names.isEmpty()) return ""
        val arrow = if (legs.isEmpty() && names.size > 1) " → " else " · "
        return L.t("account") + " · " + names.joinToString(arrow)
    }

    private fun dimsLine(e: Entry, rc: ResultContext): String {
        val parts = ArrayList<String>()
        val pids = e.postings.mapNotNull { it.projectId }.distinct()
        for (id in pids) parts.add(L.t("project") + " · " + (rc.projects[id] ?: "#$id"))
        val mids = e.postings.mapNotNull { it.merchantId }.distinct()
        for (id in mids) parts.add(L.t("merchant") + " · " + (rc.merchants[id] ?: "#$id"))
        val tids = rc.tags[e.id] ?: emptyList()
        if (tids.isNotEmpty()) {
            val names = tids.mapNotNull { rc.tagNames[it] }
            if (names.isNotEmpty()) parts.add(L.t("tags") + " · " + names.joinToString(" "))
        }
        return parts.joinToString(" · ")
    }

    private fun fieldLabel(f: NoteSearch.Field): String = when (f) {
        NoteSearch.Field.NOTE -> L.t("note")
        NoteSearch.Field.DISCOUNT -> L.t("discount")
        NoteSearch.Field.REFUND -> L.t("refund")
    }

    private fun highlightedLine(label: String, text: String, terms: List<String>): TextView {
        val sn = NoteSearch.snippet(text, terms, 64)
        val prefix = "$label · "
        val sp = SpannableString(prefix + sn.text)
        sp.setSpan(ForegroundColorSpan(c.primary), 0, prefix.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        for (r in sn.ranges) {
            val a = prefix.length + r.first
            val b = prefix.length + r.last + 1
            if (a >= prefix.length && b <= sp.length && a < b) {
                sp.setSpan(BackgroundColorSpan(withAlpha(c.primary, 0.22f)), a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sp.setSpan(StyleSpan(Typeface.BOLD), a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return ctx.txt("", TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
            this.text = sp
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(Space.xxs), 0, 0)
        }
    }

    private fun plainNoteLine(label: String, text: String): TextView =
        ctx.txt("$label · $text", TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(Space.xxs), 0, 0)
        }

    private fun orbFor(e: Entry, legs: List<Posting>, rc: ResultContext): FrameLayout {
        val subjectAcc = legs.firstOrNull()?.let { rc.accs[it.accountId] }
        val key = subjectAcc?.legacyKey
        val (bg, fg, icon) = when {
            key != null -> Triple(
                categoryContainer(ctx, key, c), categoryColor(ctx, key, c), categoryIconRes(key)
            )
            subjectAcc != null -> Triple(c.primaryContainer, c.onPrimaryContainer, R.drawable.cat_other)
            e.postings.any { rc.accs[it.accountId]?.type == AccType.EQUITY } -> Triple(
                c.secondaryContainer, c.onSecondaryContainer, R.drawable.ui_balance
            )
            else -> Triple(c.secondaryContainer, c.onSecondaryContainer, R.drawable.ui_accounts)
        }
        return FrameLayout(ctx).apply {
            background = ctx.roundBg(bg, Shape.FULL)
            addView(
                ImageView(ctx).apply {
                    setImageResource(icon)
                    setColorFilter(fg)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                FrameLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall), Gravity.CENTER)
            )
        }
    }

    private fun resultRow(e: Entry, rc: ResultContext): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            background = ctx.rippleBg(
                c.surfaceContainerHigh, Shape.L,
                withAlpha(c.onSurface, StateLayer.PRESSED)
            )
            setPadding(dp(Space.m), dp(Space.m), dp(Space.m), dp(Space.m))
            minimumHeight = dp(Size.listRowTwoLine)
            isClickable = true
            isFocusable = true
        }
        with(Components) { row.pressScale(0.985f) }
        val legs = pnlLegs(e, rc)
        row.addView(
            orbFor(e, legs, rc),
            LinearLayout.LayoutParams(dp(Size.avatar), dp(Size.avatar))
        )
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
            leftMargin = dp(Space.m)
        })

        val title = titleFor(legs, e, rc)
        val (amountTxt, income) = amountFor(e, legs, rc)
        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(
            ctx.txt(title, TypeRole.BodyLarge.size, c.onSurface, medium = true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        top.addView(
            ctx.autoAmountTxt(amountTxt, TypeRole.TitleMedium, 12f, if (income) c.tertiary else c.onSurface),
            LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(Space.s) }
        )
        col.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))

        val d = e.day()
        val dateText = if (d.year == LocalDate.now().year) L.dateShort(d) else "${d.year} · ${L.dateShort(d)}"
        val acct = accountLine(e, legs, rc)
        val meta = listOf(dateText, acct).filter { it.isNotEmpty() }.joinToString(" · ")
        col.addView(
            ctx.txt(meta, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setPadding(0, dp(Space.xxs), 0, 0)
            },
            LinearLayout.LayoutParams(MATCH, WRAP)
        )
        val dims = dimsLine(e, rc)
        if (dims.isNotEmpty()) {
            col.addView(
                ctx.txt(dims, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                    setPadding(0, dp(Space.xxs), 0, 0)
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                },
                LinearLayout.LayoutParams(MATCH, WRAP)
            )
        }

        val refundNotes = rc.refunds[e.id] ?: emptyList()
        val hits = if (rc.keyword.isNotEmpty()) NoteSearch.find(e, refundNotes, rc.keyword) else null
        val desc = StringBuilder("$dateText $title $amountTxt")
        if (hits != null && hits.isNotEmpty()) {
            for (m in hits.take(2)) {
                col.addView(highlightedLine(fieldLabel(m.field), m.text, rc.terms), LinearLayout.LayoutParams(MATCH, WRAP))
                desc.append(" | ").append(fieldLabel(m.field)).append(": ").append(m.text)
            }
        } else {
            val fields = NoteSearch.fields(e, refundNotes)
            for ((field, text) in fields.take(2)) {
                col.addView(plainNoteLine(fieldLabel(field), text), LinearLayout.LayoutParams(MATCH, WRAP))
                desc.append(" | ").append(fieldLabel(field)).append(": ").append(text)
            }
        }
        row.contentDescription = desc.toString()
        row.setOnClickListener {
            if (openingResult) return@setOnClickListener
            // 输入关键字时键盘可能还开着：先把清空 / 焦点收掉，再进编辑页，
            // 否则宿主会保留旧的 IME 底部 inset，把编辑页压扁。
            flushSearchNow()
            pendingRefresh?.let { search?.removeCallbacks(it); pendingRefresh = null }
            val imeWasOpen = search?.hasFocus() == true
            act.hideKeyboard()
            act.currentFocus?.clearFocus()
            if (imeWasOpen) {
                // IME 收起与 insets 回传是异步的：等键盘真正退场再建编辑页，
                // 否则内置金额键盘会按压缩后的宿主高度定高，把编辑页挤成「只看得到金额」。
                openingResult = true
                row.postDelayed({
                    openingResult = false
                    if (row.isAttachedToWindow) act.panes.openEditorEntry(e.id, row)
                }, 320L)
            } else {
                openingResult = true
                act.panes.openEditorEntry(e.id, row)
            }
        }
        return row
    }

    /** 极简流式布局：条件 chips 按可用宽度自动换行（纯 framework，无 Flexbox）。 */
    private class ChipFlow(
        ctx: Context,
        private val hGap: Int,
        private val vGap: Int,
        private val fallbackW: Int
    ) : ViewGroup(ctx) {

        override fun generateDefaultLayoutParams(): LayoutParams =
            LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val mode = View.MeasureSpec.getMode(widthMeasureSpec)
            val specW = View.MeasureSpec.getSize(widthMeasureSpec)
            val width = if (mode == View.MeasureSpec.UNSPECIFIED || specW <= 0) fallbackW else specW
            val childW = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST)
            val childH = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            var x = 0
            var y = 0
            var rowH = 0
            for (i in 0 until childCount) {
                val ch = getChildAt(i)
                ch.measure(childW, childH)
                val cw = ch.measuredWidth.coerceAtMost(width)
                if (x > 0 && x + cw > width) {
                    x = 0
                    y += rowH + vGap
                    rowH = 0
                }
                x += cw + hGap
                if (ch.measuredHeight > rowH) rowH = ch.measuredHeight
            }
            val h = if (childCount == 0) 0 else y + rowH
            setMeasuredDimension(width, View.resolveSize(h, heightMeasureSpec))
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val width = r - l
            var x = 0
            var y = 0
            var rowH = 0
            for (i in 0 until childCount) {
                val ch = getChildAt(i)
                val cw = ch.measuredWidth.coerceAtMost(width)
                if (x > 0 && x + cw > width) {
                    x = 0
                    y += rowH + vGap
                    rowH = 0
                }
                ch.layout(x, y, x + cw, y + ch.measuredHeight)
                x += cw + hGap
                if (ch.measuredHeight > rowH) rowH = ch.measuredHeight
            }
        }
    }

    companion object {
        /** 单页最多渲染 80 条（全账 919 条时仍可滚动浏览 / 加条件缩小）；超过时底部显示提示。 */
        const val RESULT_LIMIT = 80
        const val PAGE_ID = 10
    }
}
