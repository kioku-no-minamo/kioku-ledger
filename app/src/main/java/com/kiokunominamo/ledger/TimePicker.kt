package com.kiokunominamo.ledger

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalTime
import java.util.Locale

/**
 * 手搓的 Material 3 风格时刻选择器：**两列滚轮**（时 / 分）。
 *
 * 为什么不用框架的 `TimePickerDialog`：跟 `DatePickerDialog` 是同一套旧 Material 灰底方角，
 * 跟运行时算出来的 `Colors` 完全不是一个语言（`DatePicker.kt` 同理）。
 *
 * 为什么不用 M3 的**表盘**（dial）：那是一整套圆形手势 + 指针 + 扇区高亮，
 * 在纯 framework View 里要自己算角度、命中测试和无障碍语义；本 App 的时刻只到分钟、
 * 一天最多选一次，滚轮更直接，也不会在小屏上把对话框撑到半屏以上。
 *
 * 交互：初始值来自已有凭证的 `time_min`，没有就落在**当前时刻**；
 * 点哪一格就选中哪一格（`onChange` 立刻回调，调用方负责更新表单上的文字）。
 */
class MiniTimePicker(
    private val act: Activity,
    private val c: Colors,
    initial: String,
    private val onChange: (String) -> Unit
) : LinearLayout(act) {

    private var hour = 0
    private var minute = 0
    private val hourItems = ArrayList<TextView>()
    private val minuteItems = ArrayList<TextView>()

    init {
        // "HH:mm" → 时 / 分；空串或坏值一律退回「现在」
        val parts = initial.trim().split(":")
        hour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: LocalTime.now().hour
        minute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: LocalTime.now().minute

        orientation = VERTICAL
        addView(header(), LayoutParams(MATCH, WRAP))
        addView(columns(), LayoutParams(MATCH, WRAP).apply { topMargin = act.dp(Space.s) })
    }

    /** 当前选中的时刻 `HH:mm`。 */
    fun value(): String = String.format(Locale.US, "%02d:%02d", hour, minute)

    private fun header(): View {
        val row = LinearLayout(act).apply { orientation = HORIZONTAL }
        row.addView(
            act.txt(L.t("hour"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply { gravity = Gravity.CENTER },
            LayoutParams(0, WRAP, 1f)
        )
        row.addView(
            act.txt(L.t("minute"), TypeRole.BodySmall.size, c.onSurfaceVariant).apply { gravity = Gravity.CENTER },
            LayoutParams(0, WRAP, 1f)
        )
        return row
    }

    private fun columns(): View {
        val row = LinearLayout(act).apply { orientation = HORIZONTAL }
        val heights = act.dp(Size.touchMin) * WHEEL_ROWS
        row.addView(
            wheel(0..23, hourItems, heights) { hour = it; sync() },
            LayoutParams(0, heights, 1f)
        )
        row.addView(
            wheel(0..59, minuteItems, heights) { minute = it; sync() },
            LayoutParams(0, heights, 1f).apply { marginStart = act.dp(Space.s) }
        )
        sync()
        centerOn(hourItems, hour)
        centerOn(minuteItems, minute)
        return row
    }

    private fun wheel(
        range: IntRange,
        sink: MutableList<TextView>,
        viewport: Int,
        onPick: (Int) -> Unit
    ): ScrollView {
        val list = LinearLayout(act).apply { orientation = VERTICAL }
        // 上下留白：让第一格与最后一格也能滚到正中，不然选 00 / 59 时永远偏在边上
        val pad = (viewport - act.dp(Size.touchMin)) / 2
        list.setPadding(0, pad, 0, pad)
        for (v in range) {
            // 只有被点中的那一格回调，滚轮本身不做「滚动即选中」——那需要吸附与惯性判断，
            // 在 framework View 里做不好就会变成「滑过头就改了值」
            val item = act.txt(
                String.format(Locale.US, "%02d", v),
                TypeRole.BodyLarge.size,
                c.onSurface
            ).apply {
                gravity = Gravity.CENTER
                // 单行定高：高度用 token，宽度撑满一列
                minHeight = act.dp(Size.touchMin)
                isClickable = true
                setOnClickListener { onPick(v) }
                tag = v
            }
            sink.add(item)
            list.addView(item, LayoutParams(MATCH, act.dp(Size.touchMin)))
        }
        return ScrollView(act).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            addView(list, android.widget.FrameLayout.LayoutParams(MATCH, WRAP))
        }
    }

    /**
     * 选中态与滚动位置都靠「重刷」：24 / 60 个格子足够便宜，
     * 比在 ScrollView 里维护滚动监听（还会跟用户的手指打架）稳得多。
     */
    private fun sync() {
        paint(hourItems, hour)
        paint(minuteItems, minute)
        onChange(value())
    }

    private fun paint(items: List<TextView>, selected: Int) {
        for (v in items) {
            val on = (v.tag as Int) == selected
            v.setTextColor(if (on) c.onPrimaryContainer else c.onSurface)
            v.typeface = Font.of(act, if (on) 500 else 400)
            v.background = if (on) {
                act.roundBg(c.primaryContainer, Shape.M)
            } else {
                act.rippleBg(0x00000000, Shape.M, withAlpha(c.onSurface, StateLayer.PRESSED))
            }
        }
    }

    private fun centerOn(items: List<TextView>, index: Int) {
        if (index !in items.indices) return
        val item = items[index]
        item.post {
            val parent = item.parent as? View ?: return@post
            val scroll = parent.parent as? ScrollView ?: return@post
            val pad = (scroll.height - item.height) / 2
            scroll.scrollTo(0, item.top - pad.coerceAtLeast(0))
        }
    }

    private companion object {
        /** 滚轮可见的行数（5 行 = 240dp，恰好能看清「上下各两格」）。 */
        const val WHEEL_ROWS = 5
    }
}
