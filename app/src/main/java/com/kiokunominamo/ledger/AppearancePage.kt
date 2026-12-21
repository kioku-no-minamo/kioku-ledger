package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 外观设置（3.94）：主题预设 / Dynamic Color / Color Mode / AMOLED Dark Mode。
 *
 * 从设置 → 偏好 → Appearance 进入。每次修改只写设备级 SharedPreferences 后
 * `recreate()` 让所有页面 / AppBar / 系统栏拿到新 Colors，再回到本页（见
 * [reopenAfterRecreate]）；不像语言切换那样退回 Home。
 */
internal class AppearancePage(
    private val act: MainActivity,
    private val c: Colors,
    private val store: Store
) {

    companion object {
        const val PAGE_ID = 13
        /** `recreate()` 后重新落到 Appearance 页的一次性标记。 */
        @Volatile
        var reopenAfterRecreate = false

        fun dynamicSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

        /** 设置 → Preferences 里 Appearance 行的摘要。 */
        fun summary(store: Store): String {
            val dynamic = AppearanceRules.dynamicActive(dynamicSupported(), store.dynamicColor)
            val name = if (dynamic) L.t("theme_dynamic_short") else L.t(ThemePreset.of(store.themePreset).nameKey)
            return name + " · " + L.t(store.colorMode.labelKey)
        }
    }

    private fun dp(v: Float): Int = act.dp(v)

    fun build(): View {
        val (sv, col) = act.pageScroll()
        val dark = act.isDark()
        val supported = dynamicSupported()
        val preset = ThemePreset.of(store.themePreset)
        val dynamic = AppearanceRules.dynamicActive(supported, store.dynamicColor)
        val mode = store.colorMode

        col.addView(currentCard(preset, dynamic, mode), lp(top = 0f))

        header(col, L.t("theme_section"))
        col.addView(hint(L.t("theme_presets_hint")), lp(top = Space.s))
        col.addView(presetGrid(preset.id, dynamic, dark), lp(top = Space.m))

        header(col, L.t("theme_dynamic"))
        col.addView(
            switchRow(
                title = L.t("theme_dynamic_label"),
                hint = if (supported) L.t("theme_dynamic_hint") else L.t("theme_dynamic_unsupported"),
                checked = dynamic,
                enabled = supported
            ) { on ->
                store.dynamicColor = on
                applyAndReopen()
            },
            lp(top = Space.m)
        )

        header(col, L.t("theme_color_mode"))
        val modeLabels = listOf(
            L.t("theme_mode_system"), L.t("theme_mode_light"), L.t("theme_mode_dark")
        )
        col.addView(
            with(Components) {
                act.m3ConnectedButtonGroup(modeLabels, mode.ordinal, c) { i ->
                    store.colorMode = ColorMode.entries[i]
                    applyAndReopen()
                }
            },
            lp(top = Space.m)
        )
        col.addView(hint(L.t("theme_color_mode_hint")), lp(top = Space.s))

        header(col, L.t("theme_amoled"))
        col.addView(
            switchRow(
                title = L.t("theme_amoled_label"),
                hint = L.t("theme_amoled_hint"),
                checked = store.amoledDark,
                enabled = true
            ) { on ->
                store.amoledDark = on
                applyAndReopen()
            },
            lp(top = Space.m)
        )

        col.addView(hint(L.t("theme_footnote")), lp(top = Space.xl))
        return sv
    }

    private fun applyAndReopen() {
        reopenAfterRecreate = true
        act.recreate()
    }

    private fun lp(top: Float): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(top) }

    private fun header(col: LinearLayout, title: String) {
        val h = with(Components) { act.m3SectionHeader(title, "", c) }
        col.addView(h, lp(top = Space.xxl))
    }

    private fun hint(text: String): TextView = act.txt(text, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
        setLineSpacing(dp(Space.xs).toFloat(), 1f)
    }

    // ---------------------------------------------------------------- 当前外观预览

    private fun currentCard(preset: ThemePreset, dynamic: Boolean, mode: ColorMode): LinearLayout {
        val dark = act.isDark()
        val amoled = AppearanceRules.amoledFor(dark, store.amoledDark)
        val name = if (dynamic) L.t("theme_dynamic") else L.t(preset.nameKey)
        val subtitle = L.t(mode.labelKey) + if (amoled) " · AMOLED" else ""

        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = act.roundBg(c.surfaceContainerHigh, Shape.XL)
            setPadding(dp(Space.l), dp(Space.l), dp(Space.l), dp(Space.l))
        }
        card.addView(act.txt(L.t("theme_current"), TypeRole.LabelMedium.size, c.onSurfaceVariant, heavy = true))
        card.addView(
            act.txt(name, TypeRole.TitleLarge.size, c.onSurface, heavy = true).apply {
                setPadding(0, dp(Space.xs), 0, 0)
            }
        )

        // 五个色片直接取样当前生效的 Colors：Dynamic / 预设 / 明暗 / AMOLED 都会反映在这里。
        val swatches = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        val colors = listOf(c.primary, c.secondary, c.tertiary, c.primaryContainer, c.surface)
        colors.forEachIndexed { i, color ->
            swatches.addView(
                View(act).apply {
                    background = act.roundBg(color, Shape.FULL, if (i == colors.lastIndex) c.outlineVariant else null)
                },
                LinearLayout.LayoutParams(dp(Size.iconLarge - Space.xxs), dp(Size.iconLarge - Space.xxs)).apply {
                    if (i < colors.lastIndex) rightMargin = dp(Space.s)
                }
            )
        }
        card.addView(swatches, lp(top = Space.m))
        card.addView(
            act.txt(subtitle, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setPadding(0, dp(Space.s), 0, 0)
            }
        )
        return card
    }

    // ---------------------------------------------------------------- 主题预设

    private fun presetGrid(currentId: String, dynamic: Boolean, dark: Boolean): LinearLayout {
        val grid = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        ThemePreset.entries.chunked(2).forEachIndexed { rowIndex, chunk ->
            val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            chunk.forEach { p ->
                val selected = !dynamic && p.id == currentId
                row.addView(
                    presetTile(p, selected, dark),
                    LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                        leftMargin = dp(Space.xs)
                        rightMargin = dp(Space.xs)
                    }
                )
            }
            if (chunk.size == 1) row.addView(View(act), LinearLayout.LayoutParams(0, 1, 1f))
            grid.addView(row, lp(top = if (rowIndex == 0) 0f else Space.s))
        }
        return grid
    }

    private fun presetTile(p: ThemePreset, selected: Boolean, dark: Boolean): LinearLayout {
        val pc = AppTheme.of(act, dark, p.id, dynamicEnabled = false, amoled = false)
        val fg = if (selected) c.onSecondaryContainer else c.onSurface
        val tile = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = dp(Size.touchMin + Space.xxl + Space.xxs)
            setPadding(dp(Space.m), dp(Space.m), dp(Space.m), dp(Space.m))
            background = act.rippleBg(
                if (selected) c.secondaryContainer else c.surfaceContainerHigh,
                Shape.L,
                withAlpha(fg, StateLayer.PRESSED)
            )
            clipToOutline = true
            isClickable = true
            isFocusable = true
            isSelected = selected
            a11yState(L.t(if (selected) "a11y_selected" else "a11y_not_selected"))
            setOnClickListener {
                store.themePreset = p.id
                if (dynamicSupported() && store.dynamicColor) store.dynamicColor = false
                applyAndReopen()
            }
            with(Components) { pressScale(0.98f) }
        }

        val top = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val dots = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(pc.primary, pc.secondary, pc.tertiary).forEachIndexed { i, color ->
            dots.addView(View(act).apply { background = act.roundBg(color, Shape.FULL) },
                LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall)).apply {
                    if (i < 2) rightMargin = dp(Space.xs)
                })
        }
        top.addView(dots, LinearLayout.LayoutParams(WRAP, WRAP))
        top.addView(View(act), LinearLayout.LayoutParams(0, 1, 1f))
        top.addView(
            ImageView(act).apply {
                setImageResource(R.drawable.ui_check_circle_fill)
                setColorFilter(if (selected) c.onSecondaryContainer else c.outline)
                visibility = if (selected) View.VISIBLE else View.INVISIBLE
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(Size.iconSmall), dp(Size.iconSmall))
        )
        tile.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))
        tile.addView(
            act.txt(L.t(p.nameKey), TypeRole.LabelLarge.size, fg, heavy = true).apply {
                setPadding(0, dp(Space.s), 0, 0)
                maxLines = 1
            }
        )
        return tile
    }

    // ---------------------------------------------------------------- 开关行

    /**
     * 整行可点的 M3 开关（Dynamic Color / AMOLED）。关闭时也保留 checked 状态的可读性；
     * disabled（不支持 Dynamic Color）时整行降透明度并不可点。
     */
    private fun switchRow(
        title: String,
        hint: String,
        checked: Boolean,
        enabled: Boolean,
        onChange: (Boolean) -> Unit
    ): LinearLayout {
        var on = checked
        val fg = c.onSurface
        val row = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Size.touchMin)
            setPadding(dp(Space.l), dp(Space.m), dp(Space.l), dp(Space.m))
            background = act.roundBg(c.surfaceContainerLow, Shape.XL)
            clipToOutline = true
            isClickable = enabled
            isFocusable = enabled
            isEnabled = enabled
            alpha = if (enabled) 1f else 0.55f
        }
        val textCol = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        textCol.addView(act.txt(title, TypeRole.BodyLarge.size, fg, medium = true))
        textCol.addView(
            act.txt(hint, TypeRole.BodySmall.size, c.onSurfaceVariant).apply {
                setPadding(0, dp(Space.xxs), 0, 0)
                setLineSpacing(dp(Space.xs).toFloat(), 1f)
            }
        )
        row.addView(textCol, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
            rightMargin = dp(Space.m)
        })

        val sw = FrameLayout(act)
        val track = View(act)
        val knob = View(act)
        sw.addView(track, FrameLayout.LayoutParams(dp(Size.switchWidth), dp(Size.switchHeight), Gravity.CENTER_VERTICAL))
        sw.addView(knob, FrameLayout.LayoutParams(dp(Size.switchKnob), dp(Size.switchKnob)).apply {
            gravity = Gravity.CENTER_VERTICAL
        })
        row.addView(sw, LinearLayout.LayoutParams(dp(Size.switchWidth), dp(Size.switchHeight)))

        fun paint() {
            track.background = act.roundBg(
                if (on) c.primary else c.surfaceContainerHighest,
                Shape.FULL,
                if (on) null else c.outline
            )
            knob.background = act.roundBg(if (on) c.onPrimary else c.outline, Shape.FULL)
            val kp = knob.layoutParams as FrameLayout.LayoutParams
            kp.gravity = Gravity.CENTER_VERTICAL or (if (on) Gravity.END else Gravity.START)
            kp.leftMargin = if (on) 0 else dp(Space.xs)
            kp.rightMargin = if (on) dp(Space.xs) else 0
            knob.layoutParams = kp
            row.isSelected = on
            row.a11yState(L.t(if (on) "a11y_selected" else "a11y_not_selected"))
        }
        paint()
        if (enabled) {
            row.setOnClickListener {
                on = !on
                paint()
                onChange(on)
            }
            with(Components) { row.pressScale(0.985f) }
        }
        return row
    }
}
