package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

internal data class DimOption(val id: Long, val name: String)

/**
 * 统一的项目 / 商户 / 标签选择器。
 *
 * 结构固定：搜索 → None → Add → 列表；标签多选（Done + 已选 N 个），
 * 项目 / 商户单选（点选项 / None 即关闭）。所有文案来自现有 i18n。
 *
 * 标签多选是**原地状态更新**：勾选只改 selected + 当前行 + 计数，
 * 不重建 editor、不重开 dialog、不丢滚动位置；只有新增项 / 搜索过滤才重建列表。
 */
internal class DimensionPickerDialog(
    private val act: MainActivity,
    private val c: Colors,
    private val title: String,
    private val hint: String?,
    private val multi: Boolean,
    initialOptions: List<DimOption>,
    initialSelected: Set<Long>,
    private val onSelectionChanged: (Set<Long>) -> Unit,
    private val onSingleSelected: (Long?) -> Unit,
    private val onAddRequested: (String) -> Unit,
    private val onDismissed: () -> Unit,
    /** SearchPage 复用：不显示 None / Add（条件用 chip 删除；不在选择器里新建维度）。 */
    private val showNone: Boolean = true,
    private val showAdd: Boolean = true
) {
    private val options = ArrayList(initialOptions)
    private val selected = LinkedHashSet(initialSelected)
    private val engine = DimensionSearch.engine(act)
    private var prepared = engine.prepare(options.map { it.name })

    private val dialog = Dialog(act)
    private var searchView: EditText? = null
    private var listCol: LinearLayout? = null
    private var listScroll: CappedScrollView? = null
    private var captionView: TextView? = null
    private var countView: TextView? = null
    private var hintView: TextView? = null
    private var noneRow: LinearLayout? = null
    private var noneLabel: TextView? = null
    private var noneBadge: FrameLayout? = null
    private var addRow: LinearLayout? = null

    private var query = ""
    private var dismissed = false
    private val holders = LinkedHashMap<Long, RowHolder>()

    private class RowHolder(val row: LinearLayout, val label: TextView, val badge: FrameLayout)

    init {
        buildAndShow()
    }

    private fun buildAndShow() {
        val dlgTitle = title
        act.run {
            val root = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundBg(c.surfaceContainerHigh, Shape.XL)
                clipToOutline = true
                setPadding(dp(Space.xl), dp(Space.xl), dp(Space.xl), dp(Space.m))
            }

            // 标题 + 多选计数
            val headRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            headRow.addView(
                txt(dlgTitle, TypeRole.HeadlineSmall.size, c.onSurface, heavy = true),
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            if (multi) {
                val cv = txt("", TypeRole.BodySmall.size, c.onSurfaceVariant, medium = true).apply {
                    gravity = Gravity.END
                }
                countView = cv
                headRow.addView(cv, LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(Space.s) })
            }
            root.addView(headRow, LinearLayout.LayoutParams(MATCH, WRAP))

            if (!hint.isNullOrBlank()) {
                val hv = txt(hint, TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                        setLineSpacing(dpf(Space.xs), 1f)
                        setPadding(0, dp(Space.s), 0, 0)
                    }
                hintView = hv
                root.addView(hv, LinearLayout.LayoutParams(MATCH, WRAP))
            }

            // 搜索框：M3E 胶囊填充式输入
            val search = EditText(this).apply {
                hint = L.t("filter_search_short")
                setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeRole.BodyLarge.size)
                typeface = Font.of(context, 400)
                letterSpacing = TypeRole.BodyLarge.letter / TypeRole.BodyLarge.size
                setTextColor(c.onSurface)
                setHintTextColor(withAlpha(c.onSurfaceVariant, 0.7f))
                inputType = InputType.TYPE_CLASS_TEXT
                imeOptions = EditorInfo.IME_ACTION_SEARCH
                background = overlayFieldBg(c, c.surfaceContainerHigh)
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setPadding(dp(Space.l), 0, dp(Space.l), 0)
                includeFontPadding = false
                setSingleLine(true)
                minHeight = dp(Size.textField)
                isFocusable = true
                isFocusableInTouchMode = true
                contentDescription = L.t("filter_search_short")
            }
            searchView = search
            root.addView(search, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.l) })

            // None / Add 固定置顶，不属于滚动列表。
            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(Space.s), 0, 0)
            }
            if (showNone) {
                val none = buildNoneRow()
                noneRow = none
                actions.addView(none, LinearLayout.LayoutParams(MATCH, WRAP))
            }
            if (showNone && showAdd) {
                actions.addView(View(this), LinearLayout.LayoutParams(MATCH, dp(Space.xxs)))
            }
            if (showAdd) {
                val add = buildAddRow()
                addRow = add
                actions.addView(add, LinearLayout.LayoutParams(MATCH, WRAP))
            }
            if (actions.childCount > 0) {
                root.addView(actions, LinearLayout.LayoutParams(MATCH, WRAP))
            }

            val cap = txt(L.t("dim_closest"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                visibility = View.GONE
                setPadding(dp(Space.xs), dp(Space.s), 0, dp(Space.xxs))
            }
            captionView = cap
            root.addView(cap, LinearLayout.LayoutParams(MATCH, WRAP))

            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            listCol = col
            val scroll = CappedScrollView(this) { maxListHeight(search.hasFocus()) }.apply {
                isFillViewport = false
                overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                addView(col, FrameLayout.LayoutParams(MATCH, WRAP))
            }
            listScroll = scroll
            root.addView(scroll, LinearLayout.LayoutParams(MATCH, WRAP))

            // 底部动作：多选用 Done，单选只有 Cancel。
            val footer = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                setPadding(0, dp(Space.xs), 0, 0)
            }
            footer.addView(pickerAction(if (multi) L.t("done") else L.t("cancel"), c.primary) {
                dialog.dismiss()
            })
            root.addView(footer, LinearLayout.LayoutParams(MATCH, WRAP))

            search.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c2: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c2: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString().orEmpty()
                    rebuildList(resetScroll = true)
                }
            })
            search.setOnFocusChangeListener { _, hasFocus ->
                // 搜索聚焦 + IME 弹起时把说明文字收起：大字体/小屏下 Done 才不会被顶出屏幕。
                hintView?.visibility = if (hasFocus) View.GONE else View.VISIBLE
                listScroll?.requestLayout()
                if (hasFocus) listScroll?.post { listScroll?.scrollTo(0, 0) }
            }

            dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            dialog.setContentView(root)
            dialog.setCanceledOnTouchOutside(true)
            dialog.window?.let { w ->
                w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                w.setDimAmount(0.42f)
                w.setGravity(Gravity.CENTER)
                w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                val dm = resources.displayMetrics
                val avail = dm.widthPixels - dp(Space.xl * 2f)
                w.setLayout(minOf(avail, dp(Size.dialogMax)), ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            dialog.setOnDismissListener {
                if (!dismissed) {
                    dismissed = true
                    onDismissed()
                }
            }
            dialog.show()
            rebuildList(resetScroll = true)
            updateSelectionUi()
        }
    }

    /** 搜索聚焦时把列表上限压到 14% 屏高，给系统 IME 留出空间；失焦恢复 42%。 */
    private fun maxListHeight(focused: Boolean): Int {
        val h = act.resources.displayMetrics.heightPixels
        return (h * if (focused) 0.14f else 0.42f).toInt().coerceAtLeast(act.dp(Size.touchMin * 2))
    }

    private fun buildNoneRow(): LinearLayout = act.run {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.touchMin)
            setPadding(dp(Space.l), dp(Space.m), dp(Space.l), dp(Space.m))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                if (multi) {
                    selected.clear()
                    onSelectionChanged(selected.toSet())
                    updateSelectionUi()
                } else {
                    onSingleSelected(null)
                    dialog.dismiss()
                }
            }
        }
        val label = txt(L.t("none"), TypeRole.BodyLarge.size, c.onSurface).apply {
            setTextColor(c.onSurface)
        }
        noneLabel = label
        row.addView(label, LinearLayout.LayoutParams(0, WRAP, 1f))
        val badge = FrameLayout(this)
        noneBadge = badge
        row.addView(badge, LinearLayout.LayoutParams(dp(Size.icon), dp(Size.icon)).apply {
            leftMargin = dp(Space.s)
        })
        row
    }

    private fun buildAddRow(): LinearLayout = act.run {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.touchMin)
            setPadding(dp(Space.l), dp(Space.m), dp(Space.l), dp(Space.m))
            background = rippleBg(c.surfaceContainerHighest, Shape.L, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            isFocusable = true
            contentDescription = L.t("add") + " · " + this@DimensionPickerDialog.title
            setOnClickListener {
                onAddRequested(searchView?.text?.toString()?.trim().orEmpty())
            }
        }
        row.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.ic_add)
                setColorFilter(c.primary)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(Size.chipIcon), dp(Size.chipIcon)).apply { rightMargin = dp(Space.s) }
        )
        row.addView(
            txt(L.t("add"), TypeRole.BodyLarge.size, c.primary, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        row
    }

    private fun rebuildList(resetScroll: Boolean) {
        val ranked = engine.rank(query.trim(), prepared)
        val q = query.trim()
        val showClosest = q.isNotEmpty() && ranked.isNotEmpty() && ranked.none { it.good }
        captionView?.visibility = if (showClosest) View.VISIBLE else View.GONE
        val col = listCol ?: return
        col.removeAllViews()
        holders.clear()
        for (r in ranked) {
            val opt = options.getOrNull(r.index) ?: continue
            val row = buildItemRow(opt)
            col.addView(row.row, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = if (col.childCount == 0) 0 else act.dp(Space.xxs)
            })
            holders[opt.id] = row
        }
        if (resetScroll) {
            listScroll?.post { listScroll?.scrollTo(0, 0) }
        }
        updateSelectionUi()
    }

    private fun buildItemRow(opt: DimOption): RowHolder = act.run {
        val on = opt.id in selected
        val fg = if (on) c.onSecondaryContainer else c.onSurface
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.listRowMin)
            setPadding(dp(Space.l), dp(Space.m), dp(Space.l), dp(Space.m))
            background = rippleBg(
                if (on) c.secondaryContainer else c.surfaceContainerHighest,
                Shape.L,
                withAlpha(fg, StateLayer.PRESSED)
            )
            isClickable = true
            isFocusable = true
            isSelected = on
            a11yState(L.t(if (on) "a11y_selected" else "a11y_not_selected"))
            setOnClickListener {
                if (multi) {
                    if (!selected.add(opt.id)) selected.remove(opt.id)
                    onSelectionChanged(selected.toSet())
                    updateSelectionUi()
                } else {
                    onSingleSelected(opt.id)
                    dialog.dismiss()
                }
            }
        }
        with(Components) { row.pressScale(0.98f) }
        val label = txt(opt.name, TypeRole.BodyLarge.size, fg, heavy = on).apply {
            setTextColor(fg)
        }
        val badge = FrameLayout(this)
        if (multi) {
            row.addView(badge, LinearLayout.LayoutParams(dp(Size.checkbox), dp(Size.checkbox)).apply {
                rightMargin = dp(Space.m)
            })
        }
        row.addView(label, LinearLayout.LayoutParams(0, WRAP, 1f))
        if (!multi) {
            row.addView(badge, LinearLayout.LayoutParams(dp(Size.icon), dp(Size.icon)).apply {
                leftMargin = dp(Space.s)
            })
        }
        RowHolder(row, label, badge)
    }

    private fun updateSelectionUi() {
        // None 行：空选时高亮（单选的“无”，多选的“清空全部”）。
        val noneOn = selected.isEmpty()
        noneRow?.let { row ->
            val fg = if (noneOn) c.onSecondaryContainer else c.onSurface
            row.background = act.rippleBg(
                if (noneOn) c.secondaryContainer else c.surfaceContainerHighest,
                Shape.L,
                withAlpha(fg, StateLayer.PRESSED)
            )
            row.isSelected = noneOn
            row.a11yState(L.t(if (noneOn) "a11y_selected" else "a11y_not_selected"))
            noneLabel?.setTextColor(fg)
            noneBadge?.let { badge ->
                badge.removeAllViews()
                badge.background = if (noneOn) act.roundBg(c.primary, Shape.FULL) else null
                if (noneOn) {
                    badge.addView(
                        ImageView(act).apply {
                            setImageResource(R.drawable.ic_check)
                            setColorFilter(c.onPrimary)
                        },
                        FrameLayout.LayoutParams(act.dp(Size.chipIcon), act.dp(Size.chipIcon), Gravity.CENTER)
                    )
                }
            }
        }
        for ((id, h) in holders) {
            val on = id in selected
            val fg = if (on) c.onSecondaryContainer else c.onSurface
            h.row.background = act.rippleBg(
                if (on) c.secondaryContainer else c.surfaceContainerHighest,
                Shape.L,
                withAlpha(fg, StateLayer.PRESSED)
            )
            h.row.isSelected = on
            h.row.a11yState(L.t(if (on) "a11y_selected" else "a11y_not_selected"))
            h.label.setTextColor(fg)
            h.label.typeface = Font.of(act, if (on) 700 else 400)
            h.badge.removeAllViews()
            if (multi) {
                // 复选框：选中主色实心 + 勾；未选中 2dp 描边空框（同 m3CheckRow）。
                h.badge.background = if (on) {
                    act.roundBg(c.primary, Shape.XS)
                } else {
                    act.roundBg(0x00000000, Shape.XS, c.outline)
                }
                if (on) {
                    h.badge.addView(
                        ImageView(act).apply {
                            setImageResource(R.drawable.ic_check)
                            setColorFilter(c.onPrimary)
                        },
                        FrameLayout.LayoutParams(act.dp(Size.chipIcon), act.dp(Size.chipIcon), Gravity.CENTER)
                    )
                }
            } else {
                h.badge.background = if (on) act.roundBg(c.primary, Shape.FULL) else null
                if (on) {
                    h.badge.addView(
                        ImageView(act).apply {
                            setImageResource(R.drawable.ic_check)
                            setColorFilter(c.onPrimary)
                        },
                        FrameLayout.LayoutParams(act.dp(Size.chipIcon), act.dp(Size.chipIcon), Gravity.CENTER)
                    )
                }
            }
        }
        countView?.let { cv ->
            if (selected.isEmpty()) {
                cv.text = ""
                cv.visibility = View.GONE
            } else {
                cv.text = String.format(L.t("dim_selected_count"), selected.size)
                cv.visibility = View.VISIBLE
            }
        }
    }

    /** 由 EditorPage 在新建成功后调用：追加选项、选中，多选保持打开，单选选中后关闭。 */
    fun addOption(option: DimOption) {
        val existing = options.any { it.id == option.id }
        if (!existing) {
            options.add(option)
            prepared = engine.prepare(options.map { it.name })
        }
        if (multi) {
            selected.add(option.id)
            onSelectionChanged(selected.toSet())
            if (!existing) {
                // 新增后按当前 query 重排；空 query 滚到新项。
                rebuildList(resetScroll = query.isNotBlank())
                if (query.isBlank()) listScroll?.post { listScroll?.fullScroll(View.FOCUS_DOWN) }
            } else {
                updateSelectionUi()
            }
        } else {
            onSingleSelected(option.id)
            dialog.dismiss()
        }
    }

    fun dismiss() {
        dialog.dismiss()
    }

    private fun pickerAction(label: String, color: Int, action: () -> Unit): TextView = act.run {
        txt(label, TypeRole.LabelLarge.size, color, heavy = true).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(Size.touchMin)
            minimumWidth = dp(Size.touchMin)
            setPadding(dp(Space.xl), 0, dp(Space.xl), 0)
            background = rippleBg(0x00000000, Shape.FULL, withAlpha(color, StateLayer.PRESSED))
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
            with(Components) { pressScale(0.97f) }
        }
    }
}

/** 列表高度封顶的 ScrollView：AT_MOST 让内容少时自然收缩，多时才滚。 */
private class CappedScrollView(ctx: Context, private val maxHeight: () -> Int) : ScrollView(ctx) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = MeasureSpec.makeMeasureSpec(maxHeight().coerceAtLeast(1), MeasureSpec.AT_MOST)
        super.onMeasure(widthMeasureSpec, h)
    }
}
