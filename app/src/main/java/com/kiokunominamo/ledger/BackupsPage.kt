package com.kiokunominamo.ledger

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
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
                if (inPane) dp(Space.xl) else ctx.pageBottomInsetPx()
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

        // 说明 + 当前状态：恢复的后果全在这两句里
        val intro = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainer, Shape.L)
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
        }
        intro.addView(
            ctx.txt(L.t("backup_intro"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setLineSpacing(ctx.dpf(3f), 1f)
            }
        )
        intro.addView(
            ctx.txt(
                String.format(
                    L.t("backup_current"),
                    store.book.displayName(),
                    store.baseCurrency + " · " + Currencies.symbol(store.baseCurrency),
                    moneyText(Ledger.netAssets(store.accountMap().values, store.visibleEntries()), store.currency)
                ),
                TypeRole.BodySmall.size,
                withAlpha(c.onSurfaceVariant, 0.75f)
            ).apply { setPadding(0, dp(Space.s), 0, 0) }
        )
        col.addView(intro, LinearLayout.LayoutParams(MATCH, WRAP))

        // 手动备份：任何时候都能立刻存一份（恢复前也会自动存，但那是被动行为）
        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(Space.m), 0, 0)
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
        actions.addView(
            ctx.txt(
                String.format(L.t("backup_count"), list.size),
                TypeRole.BodySmall.size,
                c.onSurfaceVariant
            ).apply { gravity = Gravity.CENTER_VERTICAL },
            LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(Space.m) }
        )
        col.addView(actions, LinearLayout.LayoutParams(MATCH, WRAP))

        if (list.isEmpty()) {
            col.addView(emptyCard(), LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) })
            return sv
        }

        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.roundBg(c.surfaceContainer, Shape.L)
            setPadding(dp(Space.l), dp(Space.s), dp(Space.l), dp(Space.s))
        }
        var first = true
        for (b in list) {
            if (!first) {
                box.addView(
                    View(ctx).apply { setBackgroundColor(withAlpha(c.outlineVariant, 0.6f)) },
                    LinearLayout.LayoutParams(MATCH, dp(Size.hairline)).apply { leftMargin = dp(Space.l) }
                )
            }
            first = false
            box.addView(row(b), LinearLayout.LayoutParams(MATCH, WRAP))
        }
        col.addView(box, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) })

        col.addView(
            ctx.txt(L.t("backup_footnote"), TypeRole.BodySmall.size, withAlpha(c.onSurfaceVariant, 0.8f))
                .apply { setPadding(dp(Space.l), dp(Space.m), dp(Space.l), 0) },
            LinearLayout.LayoutParams(MATCH, WRAP)
        )
        return sv
    }

    private fun row(b: Store.BackupInfo): View = with(Components) {
        ctx.m3ListItem(
            timeText(b.at),
            String.format(
                L.t("backup_row"),
                b.entries,
                sizeText(b.bytes),
                b.schema,
                tagText(b.name)
            ),
            c.onSurface,
            c.onSurfaceVariant,
            c,
            trailingIcon = R.drawable.ic_chevron_right
        ) { confirm(b) }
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

    private fun emptyCard(): View = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = ctx.roundBg(c.surfaceContainer, Shape.L)
        setPadding(dp(Space.xl), dp(Space.xl), dp(Space.xl), dp(Space.xl))
        addView(
            ctx.txt(L.t("backup_empty"), TypeRole.BodyMedium.size, c.onSurfaceVariant)
        )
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
    }
}
