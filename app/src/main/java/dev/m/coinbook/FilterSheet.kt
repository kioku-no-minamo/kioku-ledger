package dev.m.coinbook

import android.app.Activity
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView

/**
 * 维度筛选面板：M3 modal bottom sheet。
 *
 * 四个分组（全部 / 项目 / 商户 / 标签）可折叠，顶部带搜索框，支持多选。
 * **多选语义是 AND**：选中的每一条都要命中，最常用的是跨维度组合，
 * 例如「项目 X 且 商户 Y 且 标签 Z」。
 *
 * 与 AmountPad 一样是挂在 Activity content 上的 overlay；返回键由 MainActivity 先收这里。
 */
object FilterSheet {

    private var current: View? = null

    /** 面板是否正在显示（返回键要先收面板）。 */
    fun isShowing(): Boolean = current != null

    /** 收起并移除（幂等）。 */
    fun dismiss() {
        val v = current ?: return
        current = null
        val parent = v.parent as? ViewGroup ?: return
        val panel = (v as? ViewGroup)?.getChildAt(1)
        if (panel != null) {
            panel.animate().translationY(panel.height.toFloat())
                .setDuration(MotionSpec.stateMs(panel.context))
                .setInterpolator(MotionSpec.exit)
                .withEndAction { parent.removeView(v) }
                .start()
            v.animate().alpha(0f).setDuration(MotionSpec.stateMs(panel.context)).start()
        } else {
            parent.removeView(v)
        }
    }

    fun show(
        act: Activity,
        c: Colors,
        store: Store,
        selected: List<DimFilter>,
        onApply: (List<DimFilter>) -> Unit
    ) {
        dismiss()
        val ctx: Context = act
        val imm = act.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        act.currentFocus?.let { imm.hideSoftInputFromWindow(it.windowToken, 0) }

        // 选中集合：kind+id → DimFilter
        val chosen = LinkedHashMap<String, DimFilter>()
        selected.forEach { chosen[key(it)] = it }

        val projects = store.projects().map { DimFilter(true, it.id, it.name) }
        val merchants = store.merchants().map { DimFilter(false, it.id, it.name) }
        val usedTags = store.usedTagIds()
        val tags = store.tags().filter { it.id in usedTags }.map {
            DimFilter(false, it.id, it.name, isTag = true)
        }

        val overlay = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(MATCH, MATCH)
        }
        val scrim = View(ctx).apply {
            setBackgroundColor(0x66000000)
            isClickable = true
            setOnClickListener { dismiss() }
        }
        overlay.addView(scrim, LinearLayout.LayoutParams(MATCH, 0, 1f))

        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBgCorners(
                c.surfaceContainerLow, floatArrayOf(28f, 28f, 0f, 0f)
            )
        }
        overlay.addView(panel, LinearLayout.LayoutParams(MATCH, WRAP))

        // 拖拽条
        panel.addView(
            View(ctx).apply {
                background = ctx.roundBg(withAlpha(c.onSurfaceVariant, 0.4f), Shape.FULL)
            },
            LinearLayout.LayoutParams(ctx.dp(Size.sheetHandleW), ctx.dp(Size.sheetHandleH)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = ctx.dp(Space.m)
            }
        )

        // 标题
        panel.addView(
            ctx.txt(L.t("filter_title"), TypeRole.TitleLarge.size, c.onSurface),
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                leftMargin = ctx.dp(Space.xl); rightMargin = ctx.dp(Space.xl); topMargin = ctx.dp(Space.l)
            }
        )
        panel.addView(
            ctx.txt(L.t("filter_and_hint"), TypeRole.BodyMedium.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                leftMargin = ctx.dp(Space.xl); rightMargin = ctx.dp(Space.xl); topMargin = ctx.dp(Space.xs)
            }
        )

        // 搜索框：M3 outlined text field
        val search = EditText(ctx).apply {
            hint = L.t("filter_search")
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, TypeRole.BodyLarge.size)
            typeface = Font.of(ctx, 400)
            setTextColor(c.onSurface)
            setHintTextColor(withAlpha(c.onSurfaceVariant, 0.7f))
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            minHeight = ctx.dp(Size.textField)
            background = ctx.outlinedFieldBg(0x00000000, c.outline)
            setPadding(ctx.dp(Space.l), 0, ctx.dp(Space.l), 0)
        }
        panel.addView(search, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            leftMargin = ctx.dp(Space.xl); rightMargin = ctx.dp(Space.xl); topMargin = ctx.dp(Space.l)
        })

        // 分组列表（可滚动，最多占屏幕 42%）
        val listCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(Space.xl), ctx.dp(Space.s), ctx.dp(Space.xl), ctx.dp(Space.s))
        }
        val scroller = ScrollView(ctx).apply {
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(listCol, FrameLayout.LayoutParams(MATCH, WRAP))
        }
        panel.addView(scroller, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(Space.s) })
        // 列表高度上限 38% 屏高：用 layout 回调而不是 post，否则首次布局时高度还是 0、上限不生效，
        // 面板会顶出屏幕把「清除 / 应用」挤没。
        val listCap = (ctx.resources.displayMetrics.heightPixels * 0.38f).toInt()
        listCol.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val want = if (listCol.height > listCap) listCap else WRAP
            if (scroller.layoutParams.height != want) {
                scroller.layoutParams = scroller.layoutParams.apply { height = want }
                scroller.requestLayout()
            }
        }

        // 四个分组：全部 / 项目 / 商户 / 标签
        data class Section(
            val title: String,
            val items: List<DimFilter>,
            var expanded: Boolean,
            /** true = 「全部」那一行，点了清空筛选，不是分组。 */
            val clearRow: Boolean = false
        )

        val sections = arrayListOf(
            Section(L.t("filter_section_all"), emptyList(), false, clearRow = true),
            Section(L.t("filter_section_projects"), projects, true),
            Section(L.t("filter_section_merchants"), merchants, false),
            Section(L.t("filter_section_tags"), tags, false)
        )

        fun rebuild() {
            listCol.removeAllViews()
            val q = search.text.toString().trim()
            for (s in sections) {
                // 「全部」：一键清空（只有这一行是 clearRow，空分组不要误判成它）
                if (s.clearRow) {
                    listCol.addView(
                        with(Components) {
                            ctx.m3CheckRow(
                                L.t("filter_clear_all"), chosen.isEmpty(), c
                            ) {
                                chosen.clear()
                                rebuild()
                            }
                        },
                        LinearLayout.LayoutParams(MATCH, WRAP)
                    )
                    continue
                }
                val visible = if (q.isEmpty()) s.items else s.items.filter {
                    it.label.contains(q, ignoreCase = true)
                }
                // 分组标题：标题 + 选中数 + 折叠箭头
                val selCount = s.items.count { chosen.containsKey(key(it)) }
                val head = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = ctx.dp(Size.touchMin)
                    setPadding(0, ctx.dp(Space.s), 0, ctx.dp(Space.s))
                    isClickable = true
                    setOnClickListener {
                        s.expanded = !s.expanded
                        rebuild()
                    }
                }
                head.addView(
                    ctx.txt(s.title, TypeRole.TitleSmall.size, c.onSurface, true),
                    LinearLayout.LayoutParams(0, WRAP, 1f)
                )
                if (selCount > 0) {
                    head.addView(
                        ctx.txt("$selCount", TypeRole.LabelMedium.size, c.primary, true).apply {
                            setPadding(0, 0, ctx.dp(Space.s), 0)
                        }
                    )
                }
                head.addView(
                    ImageView(ctx).apply {
                        // 复用 chevron_right 旋转：展开朝上（-90°）、收起朝下（90°）
                        setImageResource(R.drawable.ic_chevron_right)
                        rotation = if (s.expanded) -90f else 90f
                        setColorFilter(c.onSurfaceVariant)
                    },
                    LinearLayout.LayoutParams(ctx.dp(Size.icon), ctx.dp(Size.icon))
                )
                listCol.addView(head, LinearLayout.LayoutParams(MATCH, WRAP))

                if (!s.expanded && q.isEmpty()) continue
                if (visible.isEmpty()) {
                    listCol.addView(
                        ctx.txt(L.t("filter_no_match"), TypeRole.BodyMedium.size, c.onSurfaceVariant)
                            .apply { setPadding(0, ctx.dp(Space.s), 0, ctx.dp(Space.s)) },
                        LinearLayout.LayoutParams(MATCH, WRAP)
                    )
                    continue
                }
                for (f in visible) {
                    listCol.addView(
                        with(Components) {
                            ctx.m3CheckRow(f.label, chosen.containsKey(key(f)), c) {
                                if (chosen.containsKey(key(f))) chosen.remove(key(f))
                                else chosen[key(f)] = f
                                rebuild()
                            }
                        },
                        LinearLayout.LayoutParams(MATCH, WRAP)
                    )
                }
            }
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c2: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c2: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                rebuild()
            }
        })
        rebuild()

        // 动作：清除 / 应用
        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(ctx.dp(Space.xl), ctx.dp(Space.s), ctx.dp(Space.xl), ctx.dp(Space.l))
        }
        actions.addView(
            with(Components) {
                ctx.m3Button(L.t("filter_clear"), Components.ButtonStyle.TEXT, c) {
                    chosen.clear()
                    rebuild()
                }
            }
        )
        actions.addView(
            with(Components) {
                ctx.m3Button(L.t("filter_apply"), Components.ButtonStyle.FILLED, c) {
                    val result = chosen.values.toList()
                    dismiss()
                    onApply(result)
                }
            },
            LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = ctx.dp(Space.s) }
        )
        panel.addView(actions, LinearLayout.LayoutParams(MATCH, WRAP))

        val root = act.findViewById<ViewGroup>(android.R.id.content)
        root.addView(overlay)
        current = overlay

        panel.post {
            val h = if (panel.height > 0) panel.height else act.dp(420f)
            panel.translationY = h.toFloat()
            scrim.alpha = 0f
            panel.animate().translationY(0f)
                .setDuration(MotionSpec.pageInMs(act))
                .setInterpolator(MotionSpec.enter).start()
            scrim.animate().alpha(1f).setDuration(MotionSpec.stateMs(act)).start()
        }
    }

    private fun key(f: DimFilter): String =
        (if (f.isTag) "t" else if (f.isProject) "p" else "m") + ":" + f.id

    private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
}
