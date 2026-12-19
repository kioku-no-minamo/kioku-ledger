package com.kiokunominamo.ledger

import android.app.Activity
import android.content.Context
import android.graphics.Paint
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView

/**
 * 维度筛选面板：M3 modal bottom sheet。
 *
 * 三个分组（项目 / 商户 / 标签）可折叠，顶部带搜索框，支持多选。
 * **多选语义是 AND**：选中的每一条都要命中，最常用的是跨维度组合，
 * 例如「项目 X 且 商户 Y 且 标签 Z」。
 *
 * M3E 重做：
 * - 面板 28dp 顶角；标题 TitleLarge(500) + 48dp 关闭按钮；搜索框 FULL 胶囊填充式；
 * - 每个分组是 28dp 圆角的 inset panel（surfaceContainer），组头 48dp：
 *   TitleMedium(700) + 选中数斜角胶囊 + chevron（切换时 spatial spring 旋转）；
 * - 选项用可换行的 M3E filter chips：未选 12dp 描边 / 选中 FULL secondaryContainer + 勾，
 *   48dp 触摸目标，两行自动换行（长名字按宽度截断，contentDescription 保留全名）；
 * - 展开 / 收起有 effects 淡入 + spatial 4dp 下滑，切组不再整屏跳变；
 * - 仍是「每次改动全量 rebuild」的简单模型（搜索 / 选中 / 折叠都走同一条路），
 *   状态只存在 chosen / sections 里；日期与收支方向筛选（day / kind）不在此面板展示，
 *   但会随 chosen 原样保留 / 清除 / 应用，与基线语义一致。
 *
 * 与 AmountPad 一样是挂在 Activity content 上的 overlay；返回键由 MainActivity 先收这里。
 */
object FilterSheet {

    /** 面板是否正在显示（返回键要先收面板）。 */
    fun isShowing(): Boolean = BottomSheet.isShowing()

    /** 收起并移除（幂等）。 */
    fun dismiss() = BottomSheet.dismiss()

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

        // 面板宽（与 BottomSheet 的 640dp 上限一致）→ 用于行宽 / 标签截断的估算。
        val dm = ctx.resources.displayMetrics
        val panelW = minOf(dm.widthPixels, ctx.dp(Size.sheetMax))
        // listCol 左右 12 + panel 左右 8 = 40dp；chips 在 panel 内描边。
        val flowW = (panelW - ctx.dp((Space.m + Space.s) * 2f))
            .coerceAtLeast(ctx.dp(Size.dialogContentMin))
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = ctx.dpf(TypeRole.LabelLarge.size)
            typeface = Font.of(ctx, 700)
        }
        val chipTextMax = (flowW - ctx.dp(Space.l * 2f + Size.chipIcon + Space.s))
            .coerceAtLeast(ctx.dp(Size.touchMin))

        fun fitLabel(raw: String): String {
            if (labelPaint.measureText(raw) <= chipTextMax) return raw
            var n = raw.length
            while (n > 1 && labelPaint.measureText(raw.take(n) + "…") > chipTextMax) n--
            return raw.take(n) + "…"
        }

        /** M3E filter chip：未选 12dp outline，选中 FULL secondaryContainer + 勾；48dp 触摸目标。 */
        fun chip(rawLabel: String, isOn: Boolean, onTap: () -> Unit): LinearLayout {
            val fg = if (isOn) c.onSecondaryContainer else c.onSurfaceVariant
            val v = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = ctx.dp(Size.touchMin)
                setPadding(
                    ctx.dp(if (isOn) Space.m else Space.l), 0,
                    ctx.dp(Space.l), 0
                )
                background = if (isOn) {
                    ctx.rippleBg(c.secondaryContainer, Shape.FULL, withAlpha(fg, StateLayer.PRESSED))
                } else {
                    ctx.rippleOutlineBg(
                        Shape.M,
                        withAlpha(c.onSurface, StateLayer.PRESSED),
                        c.outlineVariant
                    )
                }
                isClickable = true
                isFocusable = true
                isSelected = isOn
                contentDescription = rawLabel
                setOnClickListener { onTap() }
            }
            with(Components) { v.pressScale(0.96f) }
            if (isOn) {
                v.addView(
                    ImageView(ctx).apply {
                        setImageResource(R.drawable.ic_check)
                        setColorFilter(fg)
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },
                    LinearLayout.LayoutParams(ctx.dp(Size.chipIcon), ctx.dp(Size.chipIcon)).apply {
                        rightMargin = ctx.dp(Space.s)
                    }
                )
            }
            v.addView(
                ctx.txt(
                    fitLabel(rawLabel),
                    TypeRole.LabelLarge.size,
                    fg,
                    medium = !isOn,
                    heavy = isOn
                ).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
            )
            return v
        }

        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBgCorners(
                c.surfaceContainerLow, floatArrayOf(Shape.XL, Shape.XL, 0f, 0f)
            )
        }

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

        // 标题行：TitleLarge 500 + 48dp 关闭（contentDescription 走 a11y_close）
        val titleRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(
            ctx.txt(L.t("filter_title"), TypeRole.TitleLarge.size, c.onSurface, heavy = true),
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = ctx.dp(Space.xl) }
        )
        titleRow.addView(
            overlayIconButton(ctx, c, R.drawable.ic_close, L.t("a11y_close")) { dismiss() },
            LinearLayout.LayoutParams(ctx.dp(Size.touchMin), ctx.dp(Size.touchMin)).apply {
                rightMargin = ctx.dp(Space.s)
            }
        )
        panel.addView(titleRow, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = ctx.dp(Space.s)
        })
        panel.addView(
            ctx.txt(L.t("filter_and_hint"), TypeRole.BodyMedium.size, c.onSurfaceVariant),
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                leftMargin = ctx.dp(Space.xl); rightMargin = ctx.dp(Space.xl)
                topMargin = ctx.dp(Space.xs)
            }
        )

        // 搜索框：M3E FULL 胶囊填充式（surfaceContainerHigh + outlineVariant，聚焦描边 primary）
        val search = EditText(ctx).apply {
            hint = L.t(
                if (resources.configuration.fontScale > 1.1f) "filter_search_short" else "filter_search"
            )
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeRole.BodyLarge.size)
            typeface = Font.of(ctx, 400)
            letterSpacing = TypeRole.BodyLarge.letter / TypeRole.BodyLarge.size
            setTextColor(c.onSurface)
            setHintTextColor(withAlpha(c.onSurfaceVariant, 0.7f))
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            background = ctx.overlayFieldBg(c, c.surfaceContainerHigh)
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setPadding(ctx.dp(Space.l), 0, ctx.dp(Space.l), 0)
            includeFontPadding = false
            isSingleLine = true
            // isSingleLine=true 会重置 minHeight；高度必须在它之后设置。
            minHeight = ctx.dp(Size.textField)
        }
        search.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                imm.hideSoftInputFromWindow(search.windowToken, 0)
                true
            } else {
                false
            }
        }
        panel.addView(search, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            leftMargin = ctx.dp(Space.xl); rightMargin = ctx.dp(Space.xl)
            topMargin = ctx.dp(Space.l)
        })

        // 分组列表（可滚动，最多占屏幕 38%）
        val listCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(Space.m), ctx.dp(Space.s), ctx.dp(Space.m), ctx.dp(Space.s))
        }
        val scroller = ScrollView(ctx).apply {
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(listCol, FrameLayout.LayoutParams(MATCH, WRAP))
        }
        panel.addView(scroller, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = ctx.dp(Space.s)
        })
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

        // 三个分组：项目 / 商户 / 标签（「全部」是独立的 clear-all 面板）
        data class Section(
            val title: String,
            val items: List<DimFilter>,
            var expanded: Boolean
        )

        val sections = arrayListOf(
            Section(L.t("filter_section_projects"), projects, true),
            Section(L.t("filter_section_merchants"), merchants, false),
            Section(L.t("filter_section_tags"), tags, false)
        )
        var animateSection: Section? = null

        fun rebuild() {
            val anim = animateSection
            animateSection = null
            listCol.removeAllViews()
            val q = search.text.toString().trim()

            // 「全部」：一键清空（含 day / kind 筛选）。当前没有任何筛选时是高亮胶囊态。
            val allOn = chosen.isEmpty()
            val allPanel = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = ctx.roundBg(c.surfaceContainer, Shape.XL)
                setPadding(ctx.dp(Space.s), ctx.dp(Space.s), ctx.dp(Space.s), ctx.dp(Space.s))
            }
            val allRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = ctx.dp(Size.touchMin)
                setPadding(ctx.dp(Space.m), 0, ctx.dp(Space.m), 0)
                background = if (allOn) {
                    ctx.rippleBg(
                        c.secondaryContainer, Shape.FULL,
                        withAlpha(c.onSecondaryContainer, StateLayer.PRESSED)
                    )
                } else {
                    ctx.rippleBg(
                        0x00000000, Shape.FULL,
                        withAlpha(c.onSurface, StateLayer.PRESSED)
                    )
                }
                isClickable = true
                isFocusable = true
                isSelected = allOn
                setOnClickListener {
                    chosen.clear()
                    rebuild()
                }
            }
            with(Components) { allRow.pressScale(0.98f) }
            val allFg = if (allOn) c.onSecondaryContainer else c.onSurface
            allRow.addView(
                ImageView(ctx).apply {
                    setImageResource(
                        if (allOn) R.drawable.ui_check_circle_fill else R.drawable.ui_check_circle
                    )
                    setColorFilter(if (allOn) allFg else c.onSurfaceVariant)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                LinearLayout.LayoutParams(ctx.dp(Size.icon), ctx.dp(Size.icon)).apply {
                    rightMargin = ctx.dp(Space.m)
                }
            )
            allRow.addView(
                ctx.txt(
                    L.t("filter_clear_all"),
                    TypeRole.BodyLarge.size,
                    allFg,
                    heavy = allOn
                ),
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            if (allOn) {
                allRow.addView(
                    ImageView(ctx).apply {
                        setImageResource(R.drawable.ic_check)
                        setColorFilter(allFg)
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },
                    LinearLayout.LayoutParams(ctx.dp(Size.chipIcon), ctx.dp(Size.chipIcon)).apply {
                        leftMargin = ctx.dp(Space.s)
                    }
                )
            }
            allPanel.addView(allRow, LinearLayout.LayoutParams(MATCH, WRAP))
            listCol.addView(allPanel, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                bottomMargin = ctx.dp(Space.s)
            })

            for (s in sections) {
                val visible = if (q.isEmpty()) s.items else s.items.filter {
                    it.label.contains(q, ignoreCase = true)
                }
                val selCount = s.items.count { chosen.containsKey(key(it)) }
                val open = s.expanded || q.isNotEmpty()
                val doAnim = anim === s && q.isEmpty()

                val panelS = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    background = ctx.roundBg(c.surfaceContainer, Shape.XL)
                    setPadding(ctx.dp(Space.s), ctx.dp(Space.s), ctx.dp(Space.s), ctx.dp(Space.s))
                }

                // 组头：TitleMedium 700 + 选中数胶囊 + 折叠 chevron（spatial spring 旋转）
                val head = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = ctx.dp(Size.touchMin)
                    setPadding(ctx.dp(Space.s), 0, ctx.dp(Space.s), 0)
                    background = ctx.rippleBg(
                        0x00000000, Shape.L, withAlpha(c.onSurface, StateLayer.PRESSED)
                    )
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        s.expanded = !s.expanded
                        animateSection = s
                        rebuild()
                    }
                }
                head.addView(
                    ctx.txt(s.title, TypeRole.TitleMedium.size, c.onSurface, heavy = true),
                    LinearLayout.LayoutParams(0, WRAP, 1f)
                )
                if (selCount > 0) {
                    head.addView(
                        ctx.txt("$selCount", TypeRole.LabelMedium.size, c.onSecondaryContainer, heavy = true)
                            .apply {
                                gravity = Gravity.CENTER
                                background = ctx.roundBg(c.secondaryContainer, Shape.FULL)
                                setPadding(ctx.dp(Space.s), 0, ctx.dp(Space.s), 0)
                                minHeight = ctx.dp(Size.pill)
                                includeFontPadding = false
                            },
                        LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = ctx.dp(Space.s) }
                    )
                }
                val chev = ImageView(ctx).apply {
                    setImageResource(R.drawable.ic_chevron_right)
                    setColorFilter(c.onSurfaceVariant)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                val targetRot = if (open) -90f else 90f
                if (doAnim) {
                    // 旧状态 → 新状态：展开（open=true）前是 90°，收起前是 -90°
                    val from = if (open) 90f else -90f
                    chev.rotation = from
                    MotionSpec.spatial(ctx, M3ESpring.expressiveFastSpatial) { p ->
                        chev.rotation = from + (targetRot - from) * p
                    }
                } else {
                    chev.rotation = targetRot
                }
                head.addView(
                    chev,
                    LinearLayout.LayoutParams(ctx.dp(Size.icon), ctx.dp(Size.icon)).apply {
                        leftMargin = ctx.dp(Space.xs)
                    }
                )
                panelS.addView(head, LinearLayout.LayoutParams(MATCH, WRAP))

                if (open) {
                    if (visible.isEmpty()) {
                        panelS.addView(
                            ctx.txt(L.t("filter_no_match"), TypeRole.BodyMedium.size, c.onSurfaceVariant)
                                .apply {
                                    setPadding(
                                        ctx.dp(Space.m), ctx.dp(Space.xs),
                                        ctx.dp(Space.m), ctx.dp(Space.m)
                                    )
                                },
                            LinearLayout.LayoutParams(MATCH, WRAP)
                        )
                    } else {
                        val flow = ChipFlow(
                            ctx,
                            hGap = ctx.dp(Space.s),
                            vGap = ctx.dp(Space.s),
                            fallbackW = flowW
                        )
                        for (f in visible) {
                            flow.addView(chip(f.label, chosen.containsKey(key(f))) {
                                if (chosen.containsKey(key(f))) chosen.remove(key(f))
                                else chosen[key(f)] = f
                                rebuild()
                            })
                        }
                        if (doAnim && s.expanded) {
                            // 展开：新出现的 chip 区从 4dp 上移 + 淡入；spatial 只动位移，effects 只动 alpha。
                            flow.alpha = 0f
                            flow.translationY = -ctx.dpf(Space.xs)
                            MotionSpec.runSprings(
                                ctx,
                                spatial = M3ESpring.expressiveFastSpatial,
                                effects = M3ESpring.expressiveFastEffects
                            ) { sp, ef ->
                                flow.alpha = ef
                                flow.translationY = -ctx.dpf(Space.xs) * (1f - sp)
                            }
                        }
                        panelS.addView(flow, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                            topMargin = ctx.dp(Space.xs)
                            bottomMargin = ctx.dp(Space.xs)
                        })
                    }
                }
                listCol.addView(panelS, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                    bottomMargin = ctx.dp(Space.s)
                })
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

        // 动作：清除 / 应用（48dp 触摸目标；m3Button 自带 FULL 胶囊 + pressScale）
        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(ctx.dp(Space.xl), ctx.dp(Space.s), ctx.dp(Space.xl), ctx.dp(Space.l))
        }
        val clearBtn = with(Components) {
            ctx.m3Button(L.t("filter_clear"), Components.ButtonStyle.TEXT, c) {
                chosen.clear()
                rebuild()
            }
        }.apply { minimumHeight = ctx.dp(Size.touchMin) }
        val applyBtn = with(Components) {
            ctx.m3Button(L.t("filter_apply"), Components.ButtonStyle.FILLED, c) {
                val result = chosen.values.toList()
                dismiss()
                onApply(result)
            }
        }.apply { minimumHeight = ctx.dp(Size.touchMin) }
        actions.addView(clearBtn)
        actions.addView(applyBtn, LinearLayout.LayoutParams(WRAP, WRAP).apply {
            leftMargin = ctx.dp(Space.s)
        })
        panel.addView(actions, LinearLayout.LayoutParams(MATCH, WRAP))

        BottomSheet.show(act, c, panel)
    }

    private fun key(f: DimFilter): String =
        (if (f.isTag) "t" else if (f.isProject) "p" else "m") + ":" + f.id

    /**
     * 极简流式布局：filter chips 按可用宽度自动换行（纯 framework，无 Flexbox）。
     * 只负责测量 / 摆放；子 View 的触摸与状态完全自理。宽度为 0（未测量）时退回估算值。
     */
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

    private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
}
