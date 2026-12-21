package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.app.Activity
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import java.time.LocalTime
import java.util.Locale

/**
 * 手搓的 Material 3 Expressive 时刻输入：**两个 28dp 圆角的大号数字框（时 / 分）+ 步进按钮**。
 *
 * 为什么不用框架的 `TimePickerDialog`：跟 `DatePickerDialog` 是同一套旧 Material 灰底方角，
 * 跟运行时算出来的 `Colors` 完全不是一个语言（`DatePicker.kt` 同理）。
 *
 * 为什么不沿用旧的两列滚轮：旧实现「点选」而非「滚动吸附」，看着像滚轮却要精确点中，
 * 无障碍语义也弱。M3E 的时刻输入是两个 tonal 输入块：
 * - 每块 surfaceContainerHighest + Shape.XL（28dp），上方 LabelMedium 标签、中间 28sp 大数字；
 * - 数字可直接键盘输入（只允许 2 位，超范围立刻夹到 00–23 / 00–59，失焦补齐两位）；
 * - 右侧上下 chevron 是 48dp 触摸目标，按 1 递增 / 递减并循环（23→00、59→00）；
 * - 输入与步进都实时回调 `HH:mm`，初始化完成也会回调一次归一化值（与旧滚轮一致）。
 *
 * 交互：初始值来自已有凭证的 `time_min`，没有就落在**当前时刻**；
 * `onChange` 立刻回调，调用方负责更新表单上的文字。
 */
class MiniTimePicker(
    private val act: Activity,
    private val c: Colors,
    initial: String,
    private val onChange: (String) -> Unit
) : LinearLayout(act) {

    private var hour = 0
    private var minute = 0

    init {
        // "HH:mm" → 时 / 分；空串或坏值一律退回「现在」
        val parts = initial.trim().split(":")
        hour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: LocalTime.now().hour
        minute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: LocalTime.now().minute

        orientation = VERTICAL
        addView(twoFields(), LayoutParams(MATCH, WRAP))
        // 与旧滚轮一致：初始化完成就回调一次归一化后的 HH:mm，调用方拿到的 chosen 立即有效。
        onChange(value())
    }

    /** 当前选中的时刻 `HH:mm`。 */
    fun value(): String = String.format(Locale.US, "%02d:%02d", hour, minute)

    private fun twoFields(): View {
        val row = LinearLayout(act).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(
            unitField(L.t("hour"), hour, 23) { hour = it },
            LayoutParams(0, WRAP, 1f)
        )
        row.addView(
            act.txt(":", TypeRole.TitleLarge.size, c.onSurfaceVariant, heavy = true).apply {
                gravity = Gravity.CENTER
            },
            LayoutParams(WRAP, WRAP).apply {
                leftMargin = act.dp(Space.xs)
                rightMargin = act.dp(Space.xs)
            }
        )
        row.addView(
            unitField(L.t("minute"), minute, 59) { minute = it },
            LayoutParams(0, WRAP, 1f)
        )
        return row
    }

    /**
     * 一个「时」或「分」的输入块：28dp 圆角 tonal 容器，左边标签 + 大号两位数字，
     * 右边上下两个 48dp 步进按钮。数字可以直接输入，范围在 afterTextChanged 里夹紧。
     */
    private fun unitField(
        label: String,
        initialValue: Int,
        max: Int,
        onValue: (Int) -> Unit
    ): LinearLayout {
        var current = initialValue
        var syncing = false
        fun fmt(v: Int): String = String.format(Locale.US, "%02d", v)

        val value = EditText(act).apply {
            setText(fmt(current))
            inputType = InputType.TYPE_CLASS_NUMBER
            filters = arrayOf<InputFilter>(InputFilter.LengthFilter(2))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeRole.HeadlineMedium.size)
            typeface = Font.of(context, 500)
            setTextColor(c.onSurface)
            setHintTextColor(c.onSurfaceVariant)
            gravity = Gravity.CENTER
            background = null
            setPadding(0, 0, 0, 0)
            includeFontPadding = false
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_DONE
            setSelectAllOnFocus(true)
            contentDescription = label
        }

        fun setValue(v: Int) {
            current = v
            syncing = true
            value.setText(fmt(v))
            value.setSelection(value.text.length)
            syncing = false
        }

        fun normalize() {
            val typed = value.text.toString().trim().toIntOrNull()
            val v = (typed ?: current).coerceIn(0, max)
            if (typed == null || typed != v || value.text.toString() != fmt(v)) {
                setValue(v)
            }
        }

        value.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (syncing) return
                val raw = s?.toString()?.trim().orEmpty()
                if (raw.isEmpty()) return
                val n = raw.toIntOrNull() ?: return
                val v = n.coerceIn(0, max)
                if (n != v) {
                    // 超范围（如 29 时 / 75 分）：立刻改写为夹紧后的值，不等失焦。
                    syncing = true
                    s?.replace(0, s.length, fmt(v))
                    syncing = false
                }
                if (v != current) {
                    current = v
                    onValue(v)
                }
            }
        })
        value.setOnFocusChangeListener { _, hasFocus -> if (!hasFocus) normalize() }
        value.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                normalize()
                value.clearFocus()
                true
            } else {
                false
            }
        }

        // 步进循环（23→00 / 59→00）；chevron_left 转 90° = 上，chevron_right 转 90° = 下。
        val up = stepButton(R.drawable.ic_chevron_left, 90f, "+ " + label) {
            setValue((current + 1) % (max + 1))
            onValue(current)
        }
        val down = stepButton(R.drawable.ic_chevron_right, 90f, "− " + label) {
            setValue((current - 1 + (max + 1)) % (max + 1))
            onValue(current)
        }

        val valueCol = LinearLayout(act).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        valueCol.addView(
            act.txt(label, TypeRole.LabelMedium.size, c.onSurfaceVariant, medium = true).apply {
                gravity = Gravity.CENTER
            }
        )
        valueCol.addView(value, LayoutParams(MATCH, WRAP))

        val steps = LinearLayout(act).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
        }
        steps.addView(up, LayoutParams(act.dp(Size.touchMin), act.dp(Size.touchMin)))
        steps.addView(down, LayoutParams(act.dp(Size.touchMin), act.dp(Size.touchMin)))

        return LinearLayout(act).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = act.roundBg(c.surfaceContainerHighest, Shape.XL, c.outlineVariant)
            setPadding(
                act.dp(Space.m), act.dp(Space.s), act.dp(Space.xs), act.dp(Space.s)
            )
            addView(valueCol, LayoutParams(0, WRAP, 1f))
            addView(steps, LayoutParams(WRAP, WRAP).apply { leftMargin = act.dp(Space.xs) })
        }
    }

    /** 48dp 触摸目标 + 24dp chevron（旋转 90° 指上 / 下）+ r Full ripple + pressScale。 */
    private fun stepButton(res: Int, degrees: Float, desc: String, action: () -> Unit): ImageView =
        ImageView(act).apply {
            setImageResource(res)
            rotation = degrees
            setColorFilter(c.onSurfaceVariant)
            contentDescription = desc
            val p = act.dp((Size.touchMin - Size.icon) / 2f)
            setPadding(p, p, p, p)
            background = act.rippleBg(0x00000000, Shape.FULL, withAlpha(c.onSurface, StateLayer.PRESSED))
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
            with(Components) { pressScale(0.92f) }
        }
}
