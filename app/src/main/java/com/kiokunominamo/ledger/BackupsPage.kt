package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.app.Activity
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.Instant
import java.time.ZoneId

/**
 * 备份与恢复页（设置 → 备份与恢复）。
 *
 * 为什么要这一页：P1c「重标历史」每次都会在 `files/backup-*.json` 落一份整包快照，
 * 但那只是**写**——出问题的时候没有任何入口能把账变回去，等于备份是死的。
 * 恢复是**替换**语义（不是合并）：做完之后这本账和快照那一刻一模一样。
 *
 * 三条规矩：
 * 1. 恢复前**先给当前状态再存一份**（`backup-before-restore-*`），点错了还能回来；
 * 2. 确认框必须把「会丢掉几条」写在脸上，不能只说「确定恢复吗」；
 * 3. 别的账本的快照、schema 不兼容的包，直接不允许恢复（不是警告，是不给点）。
 */
class BackupsPage(
    private val act: Activity,
    private val c: Colors,
    private val store: Store,
    /** 恢复/备份后重建本页。 */
    private val onReload: () -> Unit
) {
    private val ctx = act as android.content.Context

    private fun dp(v: Float): Int = ctx.dp(v)

    fun build(inPane: Boolean = false): View {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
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

        val list = store.backups()
        val net = Ledger.netAssets(store.accountMap().values, store.visibleEntries())
        val entrance = ArrayList<View>()

        // 主结论：当前净资产占 primaryContainer 非对称 hero（48/16）。
        // 原来挤在说明卡最后一句里的「账本 · 本位币 · 净资产」升格为这一页的视觉锚点。
        val hero = hero(net)
        col.addView(hero, LinearLayout.LayoutParams(MATCH, WRAP))
        entrance.add(hero)

        // 手动备份：任何时候都能立刻存一份（恢复前也会自动存，但那是被动行为）
        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(Space.l), 0, 0)
        }
        actions.addView(
            with(Components) {
                ctx.m3Button(L.t("backup_now"), Components.ButtonStyle.TONAL, c, R.drawable.ic_add) {
                    val name = store.backupJson("manual")
                    Toast.makeText(ctx, L.t("backup_saved") + " " + name, Toast.LENGTH_SHORT).show()
                    onReload()
                }
            },
            LinearLayout.LayoutParams(WRAP, WRAP)
        )
        col.addView(actions, LinearLayout.LayoutParams(MATCH, WRAP))

        // 说明：恢复的后果全在这段里（正文 14sp，不再用 12sp 灰字埋掉）
        val intro = infoCard()
        col.addView(intro, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.l) })
        entrance.add(intro)

        section(
            col, L.t("backups"),
            if (list.size == 1) L.t("backup_count_one")
            else String.format(L.t("backup_count"), list.size)
        )

        if (list.isEmpty()) {
            val empty = groupCard()
            empty.addView(emptyBlock(L.t("backup_empty")), LinearLayout.LayoutParams(MATCH, WRAP))
            col.addView(empty, LinearLayout.LayoutParams(MATCH, WRAP))
            entrance.add(empty)
        } else {
            val box = groupCard()
            list.forEachIndexed { i, b ->
                val r = row(b)
                box.addView(r, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                    if (i > 0) topMargin = dp(Space.xxs)
                })
                if (i < ENTRANCE_CAP) entrance.add(r)
            }
            col.addView(box, LinearLayout.LayoutParams(MATCH, WRAP))
        }

        col.addView(
            ctx.txt(L.t("backup_footnote"), TypeRole.BodySmall.size, withAlpha(c.onSurfaceVariant, 0.8f))
                .apply { setPadding(dp(Space.xs), dp(Space.m), dp(Space.xs), 0) },
            LinearLayout.LayoutParams(MATCH, WRAP)
        )
        animateIn(entrance)
        return sv
    }

    // ---------------------------------------------------------------- M3E 方块

    /** primaryContainer hero：非对称大圆角（TL/TR/BL 48、BR 16）+ 强调字重自动缩字金额。 */
    private fun hero(net: Long): FrameLayout {
        val hero = FrameLayout(ctx).apply {
            background = ctx.roundBgCorners(
                c.primaryContainer,
                floatArrayOf(Shape.XXL, Shape.XXL, Shape.L, Shape.XXL)
            )
            clipToOutline = true
            setPadding(dp(Space.xl), dp(Space.l), dp(Space.xl), dp(Space.xl))
        }
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        // 紧凑栈 + 右侧浮盘：标签 → 8dp → 金额；品牌圆盘浮在右上角，不撑起标签行。
        body.addView(
            ctx.txt(L.t("net_assets"), TypeRole.LabelLarge.size, c.onPrimaryContainer, heavy = true),
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                rightMargin = dp(Size.heroOrb + Space.m)
            }
        )
        val orb = FrameLayout(ctx).apply {
            background = ctx.roundBg(c.tertiaryContainer, Shape.FULL)
        }
        orb.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.brand_kioku_mark)
                setColorFilter(c.onTertiaryContainer)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            FrameLayout.LayoutParams(dp(Size.icon + Space.m), dp(Size.icon + Space.m), Gravity.CENTER)
        )
        body.addView(
            autoAmount(moneyText(net, store.currency), TypeRole.DisplayMedium, 24f, c.onPrimaryContainer),
            LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = dp(Space.s)
                rightMargin = dp(Size.heroOrb + Space.m)
            }
        )
        body.addView(
            ctx.txt(
                store.book.displayName() + " · " + store.baseCurrency + " · " +
                    Currencies.symbol(store.baseCurrency),
                TypeRole.BodyMedium.size,
                withAlpha(c.onPrimaryContainer, 0.78f)
            ),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
        )
        hero.addView(body, FrameLayout.LayoutParams(MATCH, WRAP))
        hero.addView(
            orb,
            FrameLayout.LayoutParams(
                dp(Size.heroOrb), dp(Size.heroOrb), Gravity.TOP or Gravity.END
            )
        )
        return hero
    }

    /** 28dp 信息组：说明文字 + primaryContainer 信息圆盘。 */
    private fun infoCard(): LinearLayout {
        val card = groupCard(Space.l)
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        val orb = FrameLayout(ctx).apply {
            background = ctx.roundBg(c.primaryContainer, Shape.FULL)
        }
        orb.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.ui_info)
                setColorFilter(c.onPrimaryContainer)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            FrameLayout.LayoutParams(dp(Size.chipIcon), dp(Size.chipIcon), Gravity.CENTER)
        )
        row.addView(orb, LinearLayout.LayoutParams(dp(Size.avatar), dp(Size.avatar)))
        row.addView(
            ctx.txt(L.t("backup_intro"), TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                setLineSpacing(ctx.dpf(Space.xs), 1f)
                setPadding(0, dp(Space.s), 0, 0)
            },
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(Space.m) }
        )
        card.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        return card
    }

    /** 快照行：内嵌 16dp 圆角行 + 标签色圆盘 + 日期标题 + 元信息 + 箭头；点击进入恢复预演。 */
    private fun row(b: Store.BackupInfo): LinearLayout {
        val (container, on) = tagColors(b.name)
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.listRowTwoLine)
            setPadding(dp(Space.m), dp(Space.m), dp(Space.m), dp(Space.m))
            background = ctx.rippleBg(c.surfaceContainerHigh, Shape.L, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            setOnClickListener { confirm(b) }
            with(Components) { pressScale(0.985f) }
        }
        val orb = FrameLayout(ctx).apply {
            background = ctx.roundBg(container, Shape.FULL)
        }
        orb.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.ui_backups)
                setColorFilter(on)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            FrameLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall), Gravity.CENTER)
        )
        row.addView(orb, LinearLayout.LayoutParams(dp(Size.avatar), dp(Size.avatar)))
        val mid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        mid.addView(ctx.txt(timeText(b.at), TypeRole.TitleMedium.size, c.onSurface, heavy = true))
        mid.addView(
            ctx.txt(
                String.format(
                    L.t("backup_row"),
                    b.entries,
                    sizeText(b.bytes),
                    b.schema,
                    tagText(b.name)
                ),
                TypeRole.BodySmall.size,
                c.onSurfaceVariant
            ),
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.xxs) }
        )
        row.addView(
            mid,
            LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                leftMargin = dp(Space.m)
                rightMargin = dp(Space.s)
            }
        )
        row.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.ic_chevron_right)
                setColorFilter(withAlpha(c.onSurfaceVariant, 0.72f))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall))
        )
        return row
    }

    /** 按快照来源给圆盘配色：重标历史前 = primary，恢复前 = tertiary，手动 = secondary。 */
    private fun tagColors(name: String): Pair<Int, Int> {
        val body = name.removePrefix("backup-").removeSuffix(".json")
        val tag = body.substringBeforeLast('-', body)
        return when (tag) {
            "relabel" -> c.primaryContainer to c.onPrimaryContainer
            "before-restore" -> c.tertiaryContainer to c.onTertiaryContainer
            "manual" -> c.secondaryContainer to c.onSecondaryContainer
            else -> c.surfaceContainerHighest to c.onSurfaceVariant
        }
    }

    private fun groupCard(pad: Float = Space.s): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = ctx.roundBg(c.surfaceContainerLow, Shape.XL)
        setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
    }

    private fun section(parent: LinearLayout, title: String, trailing: String) {
        val head = with(Components) { ctx.m3SectionHeader(title, trailing, c) }
        parent.addView(head, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = dp(if (parent.childCount == 0) 0f else Space.xxl)
            bottomMargin = dp(Space.m)
        })
    }

    /** 28dp 空态 + 品牌水印（低透明度 primary 着色）。 */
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
        box.addView(
            ctx.txt(text, TypeRole.BodyMedium.size, c.onSurfaceVariant).apply {
                gravity = Gravity.CENTER
                setLineSpacing(ctx.dpf(Space.xs), 1f)
            },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
        )
        return box
    }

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

    /** 自动缩字的强调数字（API 26 原生 autoSize）：窄面板 / 大金额不换行、不裁切。 */
    private fun autoAmount(text: String, role: TypeRole, minSp: Float, color: Int): TextView {
        val tv = ctx.txt(text, role.size, color, heavy = true)
        tv.maxLines = 1
        tv.ellipsize = TextUtils.TruncateAt.END
        val lo = minSp.toInt().coerceAtLeast(1)
        val hi = role.size.toInt().coerceAtLeast(lo)
        tv.setAutoSizeTextTypeUniformWithPresetSizes((lo..hi).toList().toIntArray(), TypedValue.COMPLEX_UNIT_SP)
        return tv
    }

    private fun confirm(b: Store.BackupInfo) {
        val plan = store.planRestore(b.name) ?: return
        if (plan.blocked != null) {
            MdDialog(act, c)
                .title(L.t("backup_restore"))
                .body(L.t(plan.blocked))
                .negative(L.t("close"))
                .show()
            return
        }
        val body = StringBuilder()
        body.append(String.format(L.t("backup_plan_now"), plan.nowEntries, moneyText(plan.netNow, store.currency)))
        body.append('\n')
        body.append(String.format(L.t("backup_plan_snap"), plan.snapEntries, moneyText(plan.netSnap, store.currency)))
        body.append('\n')
        body.append(String.format(L.t("backup_plan_delta"), plan.added, plan.removed, plan.changed))
        if (plan.snapBase != plan.nowBase) {
            body.append('\n')
            body.append(String.format(L.t("backup_plan_base"), plan.nowBase, plan.snapBase))
        }
        body.append('\n')
        body.append(L.t("backup_plan_safe"))

        MdDialog(act, c)
            .title(L.t("backup_restore"))
            .body(body.toString())
            .negative(L.t("cancel"))
            .positive(L.t("backup_do"), c.error) {
                val ok = store.restoreBackup(b.name)
                Toast.makeText(
                    ctx,
                    if (ok) L.t("backup_done") else L.t("backup_failed"),
                    Toast.LENGTH_SHORT
                ).show()
                if (ok) onReload()
            }
            .show()
    }

    /** 快照名是 `backup-<tag>-<ts>.json`；标签只有三种来源，认不出就原样显示。 */
    private fun tagText(name: String): String {
        val body = name.removePrefix("backup-").removeSuffix(".json")
        val tag = body.substringBeforeLast('-', body)
        return when (tag) {
            "relabel" -> L.t("backup_tag_relabel")
            "before-restore" -> L.t("backup_tag_before_restore")
            "manual" -> L.t("backup_tag_manual")
            else -> tag
        }
    }

    private fun timeText(at: Long): String {
        val t = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
        return String.format(
            "%d-%02d-%02d %02d:%02d",
            t.year, t.monthValue, t.dayOfMonth, t.hour, t.minute
        )
    }

    private fun sizeText(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
        else -> String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        const val STAGGER_STEP_MS = 28L
        const val STAGGER_CAP_MS = 180L
        const val ENTRANCE_CAP = 8
    }
}
