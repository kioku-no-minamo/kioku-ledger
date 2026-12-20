package com.kiokunominamo.ledger

import android.app.Activity
import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.InputType
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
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
 * 搜索与筛选面板（v3.87 起从维度筛选升级）：M3 modal bottom sheet。
 *
 * 顶部搜索框同时承担两件事：
 * - **搜备注**：输入即显示 Notes 结果（主备注 / 折扣备注 / 退款备注，全账搜索，带高亮与片段；
 *   点结果直接打开该凭证）；可把当前关键词显式勾成「按备注筛选」；
 * - **搜维度**：项目 / 商户 / 标签用拼音 / 罗马字 / typo 引擎（与 DimensionPicker 一致）过滤 chips。
 *
 * 三个分组（项目 / 商户 / 标签）可折叠，支持多选。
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
 * - 仍是「每次改动全量 rebuild」的简单模型（搜索 / 选中 / 折叠都走同一条路）；
 * - IME 弹起时把标题提示 / 全部行折叠、列表收到 21% 屏高，BottomSheet 让出 IME 底部；
 *   收起键盘后列表回到 38% 屏高；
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
        onApply: (List<DimFilter>) -> Unit,
        /** 点一条备注搜索结果：收起面板并打开该凭证（v3.87）。 */
        onOpen: (Record) -> Unit = {}
    ) {
        dismiss()
        val ctx: Context = act
        val imm = act.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        act.currentFocus?.let { imm.hideSoftInputFromWindow(it.windowToken, 0) }

        // 选中集合：kind+id → DimFilter
        val chosen = LinkedHashMap<String, DimFilter>()
        selected.forEach { chosen[key(it)] = it }
        // 备注筛选只有一个；从筛选 chip 重新打开时把关键词回填到搜索框。
        val initialNote = chosen.values.firstOrNull { it.note != null }?.note?.trim().orEmpty()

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
        val hintView = ctx.txt(L.t("filter_and_hint"), TypeRole.BodyMedium.size, c.onSurfaceVariant)
        panel.addView(hintView, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            leftMargin = ctx.dp(Space.xl); rightMargin = ctx.dp(Space.xl)
            topMargin = ctx.dp(Space.xs)
        })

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
        if (initialNote.isNotEmpty()) {
            search.setText(initialNote)
            search.setSelection(initialNote.length)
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
        // 38% 屏高是浏览态上限；输入关键词时收成 21%（键盘弹起后给备注结果 + Clear/Apply 留位置）。
        // 直接在每次 layout / rebuild 后按当前搜索文本算，不依赖变量捕获时机。
        fun fitScroller() {
            val qNow = search.text.toString().trim()
            // IME 可见时（Android 15+ 用 WindowInsets.Type.ime）收成 21% 屏高，
            // 让搜索结果 + Clear/Apply 全在键盘上方；收起键盘后回到 38% 浏览上限。
            val ime = if (android.os.Build.VERSION.SDK_INT >= 30) {
                scroller.rootWindowInsets?.getInsets(android.view.WindowInsets.Type.ime())?.bottom ?: 0
            } else 0
            val cap = (ctx.resources.displayMetrics.heightPixels * if (ime > 0) 0.21f else 0.38f).toInt()
            val want = if (listCol.height > cap) cap else WRAP
            if (scroller.layoutParams.height != want) {
                scroller.layoutParams = LinearLayout.LayoutParams(MATCH, want).apply {
                    topMargin = ctx.dp(Space.s)
                }
                panel.requestLayout()
                scroller.requestLayout()
                // 改 layoutParams 时可能正处在本次 layout 回调里，第一次 requestLayout 会被吞；
                // 再 post 一轮，保证下一帧按新高度重新 measure / layout（3.87 真机验证）。
                scroller.post { scroller.requestLayout() }
            }
        }
        listCol.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            fitScroller()
        }
        // IME 弹起 / 收起不改变 listCol 自身高度；用 global layout 监听 insets 变化重算上限。
        scroller.viewTreeObserver.addOnGlobalLayoutListener { fitScroller() }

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
        // 维度搜索升级：与 DimensionPicker 同一套读音 / typo 引擎（首次输入时才加载读音表）。
        var dimPrepared: List<List<PreparedDimName>>? = null
        fun dimVisible(q: String, si: Int): List<DimFilter> {
            if (q.isEmpty()) return sections[si].items
            val prep = dimPrepared ?: run {
                val eng = DimensionSearch.engine(ctx)
                sections.map { eng.prepare(it.items.map { f -> f.label }) }.also { dimPrepared = it }
            }
            val eng = DimensionSearch.engine(ctx)
            return eng.rank(q, prep[si]).filter { it.good }.map { sections[si].items[it.index] }
        }
        // 备注搜索结果缓存：同一查询下切换 chip / 折叠 / show all 不重复扫描全账。
        var notesHits: List<Store.NoteHit> = emptyList()
        var notesQuery: String? = null
        var showAllNotes = false
        fun openHit(rec: Record) {
            imm.hideSoftInputFromWindow(search.windowToken, 0)
            dismiss()
            onOpen(rec)
        }

        fun rebuild() {
            val anim = animateSection
            animateSection = null
            listCol.removeAllViews()
            val q = search.text.toString().trim()
            val fq = NoteSearch.fold(q)
            hintView.visibility = if (q.isEmpty()) View.VISIBLE else View.GONE
            val noteActive = q.isNotEmpty() && chosen.values.any {
                it.note != null && NoteSearch.fold(it.note.trim()) == fq
            }
            if (q.isEmpty()) {
                notesHits = emptyList()
                notesQuery = null
                showAllNotes = false
            } else if (notesQuery != q) {
                notesHits = store.searchNotes(q)
                notesQuery = q
                showAllNotes = false
            }
            val terms = NoteSearch.parse(q)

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
            if (q.isNotEmpty()) allPanel.visibility = View.GONE
            listCol.addView(allPanel, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                bottomMargin = ctx.dp(Space.s)
            })

            // ---- 备注搜索结果（v3.87）：主备注 / 折扣备注 / 退款备注，全账搜索 ----
            if (q.isNotEmpty()) {
                val hits = notesHits
                val np = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    background = ctx.roundBg(c.surfaceContainer, Shape.XL)
                    setPadding(ctx.dp(Space.s), ctx.dp(Space.s), ctx.dp(Space.s), ctx.dp(Space.s))
                }
                val nh = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = ctx.dp(Size.touchMin)
                    setPadding(ctx.dp(Space.s), 0, ctx.dp(Space.s), 0)
                }
                nh.addView(
                    ctx.txt(L.t("filter_notes"), TypeRole.TitleMedium.size, c.onSurface, heavy = true),
                    LinearLayout.LayoutParams(0, WRAP, 1f)
                )
                nh.addView(
                    ctx.txt("${hits.size}", TypeRole.LabelMedium.size, c.onSecondaryContainer, heavy = true).apply {
                        gravity = Gravity.CENTER
                        background = ctx.roundBg(c.secondaryContainer, Shape.FULL)
                        setPadding(ctx.dp(Space.s), 0, ctx.dp(Space.s), 0)
                        minHeight = ctx.dp(Size.pill)
                        includeFontPadding = false
                    },
                    LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = ctx.dp(Space.s) }
                )
                np.addView(nh, LinearLayout.LayoutParams(MATCH, WRAP))

                if (hits.isEmpty()) {
                    np.addView(
                        ctx.txt(L.t("filter_notes_empty"), TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                            setPadding(ctx.dp(Space.m), ctx.dp(Space.xs), ctx.dp(Space.m), ctx.dp(Space.m))
                        },
                        LinearLayout.LayoutParams(MATCH, WRAP)
                    )
                } else {
                    // 「按这条备注筛选」：显式勾选才加入 chosen，不会因为只是搜维度而误加备注 AND。
                    val useLabel = String.format(L.t("filter_note_use"), q)
                    val toggle = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        minimumHeight = ctx.dp(Size.touchMin)
                        setPadding(ctx.dp(Space.m), 0, ctx.dp(Space.m), 0)
                        background = if (noteActive) {
                            ctx.rippleBg(
                                c.secondaryContainer, Shape.M,
                                withAlpha(c.onSecondaryContainer, StateLayer.PRESSED)
                            )
                        } else {
                            ctx.rippleBg(
                                c.surfaceContainerHigh, Shape.M,
                                withAlpha(c.onSurface, StateLayer.PRESSED)
                            )
                        }
                        isClickable = true
                        isFocusable = true
                        isSelected = noteActive
                        contentDescription = useLabel
                        setOnClickListener {
                            chosen.entries.removeAll { it.value.note != null }
                            if (!noteActive) {
                                val f = noteFilterFor(q)
                                chosen[key(f)] = f
                            }
                            rebuild()
                        }
                    }
                    with(Components) { toggle.pressScale(0.98f) }
                    val tfg = if (noteActive) c.onSecondaryContainer else c.onSurface
                    toggle.addView(
                        ImageView(ctx).apply {
                            setImageResource(R.drawable.ic_filter)
                            setColorFilter(if (noteActive) tfg else c.onSurfaceVariant)
                            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        },
                        LinearLayout.LayoutParams(ctx.dp(Size.chipIcon), ctx.dp(Size.chipIcon)).apply {
                            rightMargin = ctx.dp(Space.s)
                        }
                    )
                    toggle.addView(
                        ctx.txt(
                            useLabel, TypeRole.BodyLarge.size, tfg,
                            medium = !noteActive, heavy = noteActive
                        ).apply {
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                        },
                        LinearLayout.LayoutParams(0, WRAP, 1f)
                    )
                    if (noteActive) {
                        toggle.addView(
                            ImageView(ctx).apply {
                                setImageResource(R.drawable.ic_check)
                                setColorFilter(tfg)
                                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                            },
                            LinearLayout.LayoutParams(ctx.dp(Size.chipIcon), ctx.dp(Size.chipIcon)).apply {
                                leftMargin = ctx.dp(Space.s)
                            }
                        )
                    }
                    val shown = if (showAllNotes) hits else hits.take(6)
                    for (h in shown) {
                        np.addView(
                            noteResultRow(ctx, c, h, terms, store.baseCurrency) { rec -> openHit(rec) },
                            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                                leftMargin = ctx.dp(Space.xs)
                                rightMargin = ctx.dp(Space.xs)
                                topMargin = ctx.dp(Space.s)
                            }
                        )
                    }
                    if (hits.size > 6) {
                        val lbl = if (showAllNotes) L.t("filter_notes_show_less")
                        else String.format(L.t("filter_notes_show_all"), hits.size)
                        np.addView(
                            ctx.txt(lbl, TypeRole.LabelLarge.size, c.primary, medium = true).apply {
                                gravity = Gravity.CENTER
                                minimumHeight = ctx.dp(Size.touchMin)
                                isClickable = true
                                isFocusable = true
                                background = ctx.rippleBg(
                                    0x00000000, Shape.FULL,
                                    withAlpha(c.primary, StateLayer.PRESSED)
                                )
                                setOnClickListener {
                                    showAllNotes = !showAllNotes
                                    rebuild()
                                }
                            },
                            LinearLayout.LayoutParams(MATCH, ctx.dp(Size.touchMin)).apply {
                                topMargin = ctx.dp(Space.xs)
                            }
                        )
                    }
                    // 「按备注筛选」放在结果之后：输入时键盘占位，先看到命中的备注；
                    // 收起键盘 / 继续滚动即可用整行开关把关键词应用为 AND 筛选条件。
                    np.addView(toggle, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                        leftMargin = ctx.dp(Space.xs)
                        rightMargin = ctx.dp(Space.xs)
                        topMargin = ctx.dp(Space.xs)
                    })
                }
                listCol.addView(np, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                    bottomMargin = ctx.dp(Space.s)
                })
            }

            for ((si, s) in sections.withIndex()) {
                val visible = dimVisible(q, si)
                if (q.isNotEmpty() && visible.isEmpty()) continue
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
            listCol.post { fitScroller() }
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c2: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c2: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                val q = search.text.toString().trim()
                // 已经在按备注筛选时，编辑关键词 = 原地更新筛选；清空搜索 = 去掉备注筛选。
                // 尚未启用备注筛选时，输入只做预览，不会自动把维度搜索变成备注 AND。
                if (chosen.values.any { it.note != null }) {
                    chosen.entries.removeAll { it.value.note != null }
                    if (q.isNotEmpty()) {
                        val f = noteFilterFor(q)
                        chosen[key(f)] = f
                    }
                }
                showAllNotes = false
                rebuild()
            }
        })
        // 键盘 Search = 直接启用当前关键词的备注筛选（再点 Apply 应用），然后收键盘。
        search.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                val q = search.text.toString().trim()
                if (q.isNotEmpty()) {
                    val same = chosen.values.any {
                        it.note != null && NoteSearch.fold(it.note.trim()) == NoteSearch.fold(q)
                    }
                    if (!same) {
                        chosen.entries.removeAll { it.value.note != null }
                        val f = noteFilterFor(q)
                        chosen[key(f)] = f
                        rebuild()
                    }
                }
                imm.hideSoftInputFromWindow(search.windowToken, 0)
                true
            } else {
                false
            }
        }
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

    /** 备注关键词的 `DimFilter`：只有 note 非空，其余字段占位。 */
    private fun noteFilterFor(query: String): DimFilter {
        val q = query.trim().replace(Regex("\\s+"), " ")
        return DimFilter(false, 0L, noteFilterLabel(q), note = q)
    }

    /**
     * 筛选 key：day / kind / note 必须各有独立命名空间，
     * 否则例如「12 月 6 日」（id=6）和 id=6 的商户会互相覆盖。
     */
    private fun key(f: DimFilter): String = when {
        f.note != null -> "q:" + NoteSearch.fold(f.note.trim())
        f.day != null -> "d:" + f.day
        f.kind != null -> "k:" + f.kind.name
        f.isTag -> "t:" + f.id
        f.isProject -> "p:" + f.id
        else -> "m:" + f.id
    }

    /**
     * 一条备注搜索结果（v3.87）：分类图标 + 科目名 + 金额 + 日期 + 命中的备注字段摘要。
     * 摘要里命中的词用 primary 淡底 + 粗体高亮；退款 / 折扣备注分别标 Refund / Discount。
     */
    private fun noteResultRow(
        ctx: Context,
        c: Colors,
        hit: Store.NoteHit,
        terms: List<String>,
        baseCurrency: String,
        onOpen: (Record) -> Unit
    ): LinearLayout {
        val rec = hit.record
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            background = ctx.rippleBg(
                c.surfaceContainerHigh, Shape.L,
                withAlpha(c.onSurface, StateLayer.PRESSED)
            )
            setPadding(ctx.dp(Space.m), ctx.dp(Space.s), ctx.dp(Space.m), ctx.dp(Space.s))
            isClickable = true
            isFocusable = true
            minimumHeight = ctx.dp(Size.touchMin)
        }
        with(Components) { row.pressScale(0.985f) }
        val accent = categoryColor(ctx, rec.category, c)
        val orb = ImageView(ctx).apply {
            setImageResource(categoryIconRes(rec.category))
            setColorFilter(accent)
            background = ctx.roundBg(categoryContainer(ctx, rec.category, c), Shape.FULL)
            val p = ctx.dp((Size.iconLarge - Size.chipIcon) / 2f)
            setPadding(p, p, p, p)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        row.addView(orb, LinearLayout.LayoutParams(ctx.dp(Size.iconLarge), ctx.dp(Size.iconLarge)).apply {
            topMargin = ctx.dp(Space.xxs)
        })
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
            leftMargin = ctx.dp(Space.s)
        })

        val amount = if (rec.currency.isNotEmpty()) {
            Currencies.format(Math.round(rec.origAmount * 100), rec.currency, L.moneyLocale())
        } else {
            moneyText(Math.round(rec.amount * 100), Currencies.symbol(baseCurrency), L.moneyLocale())
        }
        val amountShown = (if (rec.income) "+" else "-") + amount
        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(
            ctx.txt(recordTitle(rec), TypeRole.BodyLarge.size, c.onSurface, medium = true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        top.addView(
            ctx.autoAmountTxt(amountShown, TypeRole.TitleMedium, 12f, if (rec.income) c.tertiary else c.onSurface),
            LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = ctx.dp(Space.s) }
        )
        col.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))

        val d = rec.day()
        val dateTxt = if (d.year == java.time.LocalDate.now().year) L.dateShort(d) else "${d.year} · ${L.dateShort(d)}"
        col.addView(
            ctx.txt(dateTxt, TypeRole.LabelSmall.size, c.onSurfaceVariant).apply {
                setPadding(0, ctx.dp(Space.xxs), 0, 0)
            },
            LinearLayout.LayoutParams(MATCH, WRAP)
        )

        val desc = StringBuilder("$dateTxt ${recordTitle(rec)} $amountShown")
        for (m in hit.matches.take(2)) {
            val label = when (m.field) {
                NoteSearch.Field.NOTE -> L.t("note")
                NoteSearch.Field.DISCOUNT -> L.t("discount")
                NoteSearch.Field.REFUND -> L.t("refund")
            }
            val sn = NoteSearch.snippet(m.text, terms, 64)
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
            val tv = ctx.txt("", TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                text = sp
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, ctx.dp(Space.xxs), 0, 0)
            }
            col.addView(tv, LinearLayout.LayoutParams(MATCH, WRAP))
            desc.append(" | ").append(prefix).append(sn.text)
        }
        row.contentDescription = desc.toString()
        row.setOnClickListener { onOpen(rec) }
        return row
    }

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
