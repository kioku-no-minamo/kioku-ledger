package dev.m.coinbook

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/**
 * M3 的字体是 Roboto。只带 400 / 500 两档：M3 里"强调"就是 Medium(500)，
 * 没有 Bold——旧代码把 Title/Label 全渲染成 700，那是 Material 2 的观感。
 * 缺字（中文等）由系统按字形回退，不影响 CJK 显示。
 */
object Font {
    private val cache = HashMap<Int, Typeface>()

    fun of(ctx: Context, weight: Int): Typeface = cache.getOrPut(weight) {
        try {
            ctx.resources.getFont(if (weight >= 500) R.font.roboto_medium else R.font.roboto_regular)
        } catch (e: Exception) {
            Typeface.create(Typeface.SANS_SERIF, if (weight >= 500) Typeface.BOLD else Typeface.NORMAL)
        }
    }
}

fun Context.dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

fun Context.roundBg(color: Int, radius: Float, strokeColor: Int? = null): GradientDrawable {
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.setColor(color)
    g.cornerRadius = dpf(radius)
    if (strokeColor != null) g.setStroke(dp(1f).coerceAtLeast(1), strokeColor)
    return g
}

fun Context.rippleBg(fill: Int, radius: Float, ripple: Int): RippleDrawable =
    RippleDrawable(ColorStateList.valueOf(ripple), roundBg(fill, radius), null)

/**
 * 统一入口：字号吸附到 M3 排版角色，套上该角色的行高与字距，字重用 400/500 两档。
 * `medium` 表示"要比正文更强调"，落到 500；粗体(700)在 M3 里没有对应角色，不用。
 */
fun Context.txt(s: CharSequence, sizeSp: Float, color: Int, medium: Boolean = false): TextView {
    val role = TypeRole.snap(sizeSp)
    return TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, role.size)
        setTextColor(color)
        typeface = Font.of(this@txt, if (medium || role.medium) 500 else 400)
        includeFontPadding = false
        setLineSpacing(0f, role.line / role.size)
        letterSpacing = role.letter / role.size
    }
}

/** M3 outlined text field：4dp 圆角 + 1dp 描边。 */
fun Context.outlinedFieldBg(fill: Int, outline: Int): GradientDrawable =
    roundBg(fill, Shape.XS, outline)

/** 圆角进度条 */
class BarView(ctx: Context) : View(ctx) {
    var ratio: Float = 0f
        set(v) {
            field = v
            invalidate()
        }
    var trackColor: Int = 0xFFE7E0EC.toInt()
        set(v) {
            field = v
            invalidate()
        }
    var fillColor: Int = 0xFF6750A4.toInt()
        set(v) {
            field = v
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        val r = h / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = trackColor
        canvas.drawRoundRect(0f, 0f, width.toFloat(), h, r, r, p)
        val w = width * ratio.coerceIn(0f, 1f)
        if (w > 1.5f) {
            p.color = fillColor
            val rr = minOf(r, w / 2f)
            canvas.drawRoundRect(0f, 0f, w, h, rr, rr, p)
        }
    }
}

/** 环形占比图 */
class DonutView(ctx: Context) : View(ctx) {
    private val parts = ArrayList<Pair<Float, Int>>()
    var centerTop = ""
    var centerSub = ""
    var cTop = 0
    var cSub = 0
    var emptyColor = 0

    fun setData(list: List<Pair<Float, Int>>) {
        parts.clear()
        parts.addAll(list)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val stroke = context.dpf(22f)
        val r = (minOf(w, h) - stroke) / 2f - context.dpf(4f)
        if (r <= 0f) return
        val box = RectF(w / 2f - r, h / 2f - r, w / 2f + r, h / 2f + r)

        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.STROKE
        p.strokeWidth = stroke
        p.strokeCap = Paint.Cap.ROUND
        p.color = emptyColor
        canvas.drawCircle(w / 2f, h / 2f, r, p)

        val total = parts.sumOf { it.first.toDouble() }.toFloat()
        if (total > 0f) {
            var start = -90f
            val gap = if (parts.size > 1) 5f else 0f
            for (item in parts) {
                val sweep = item.first / total * 360f
                if (sweep <= 0.2f) continue
                p.color = item.second
                canvas.drawArc(box, start + gap / 2f, (sweep - gap).coerceAtLeast(0.6f), false, p)
                start += sweep
            }
        }

        val tp = Paint(Paint.ANTI_ALIAS_FLAG)
        tp.color = cTop
        tp.textAlign = Paint.Align.CENTER
        tp.typeface = Font.of(context, 500)
        tp.textSize = context.dpf(21f)
        canvas.drawText(centerTop, w / 2f, h / 2f + tp.textSize * 0.34f, tp)

        if (centerSub.isNotEmpty()) {
            val sp = Paint(Paint.ANTI_ALIAS_FLAG)
            sp.color = cSub
            sp.textAlign = Paint.Align.CENTER
            sp.textSize = context.dpf(11.5f)
            canvas.drawText(centerSub, w / 2f, h / 2f - context.dpf(20f), sp)
        }
    }
}

/** 柱状趋势图 */
class TrendView(ctx: Context) : View(ctx) {
    val labels = ArrayList<String>()
    val values = ArrayList<Float>()
    var barColor = 0
    var barColorCurrent = 0
    var labelColor = 0

    override fun onDraw(canvas: Canvas) {
        if (values.isEmpty()) return
        val n = values.size
        val maxV = (values.maxOrNull() ?: 0f).coerceAtLeast(1f)
        val w = width.toFloat()
        val h = height.toFloat()
        val labelH = context.dpf(20f)
        val topPad = context.dpf(16f)
        val barAreaH = h - labelH - topPad
        val slot = w / n
        val barW = minOf(slot * 0.46f, context.dpf(24f))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        for (i in 0 until n) {
            val cx = slot * i + slot / 2f
            val v = values[i]
            val bh = barAreaH * (v / maxV)
            val rr = minOf(barW / 2f, context.dpf(7f))
            if (v > 0f) {
                p.color = if (i == n - 1) barColorCurrent else barColor
                canvas.drawRoundRect(
                    RectF(cx - barW / 2f, topPad + barAreaH - bh, cx + barW / 2f, topPad + barAreaH),
                    rr, rr, p
                )
            }
            p.color = labelColor
            p.textSize = context.dpf(10.5f)
            p.textAlign = Paint.Align.CENTER
            canvas.drawText(labels[i], cx, h - context.dpf(3f), p)
        }
    }
}

/** 分类 → 矢量图标（替代 emoji，emoji 会破坏 M3 的视觉一致性）。 */
fun categoryIconRes(key: String): Int = when (key) {
    "food" -> R.drawable.cat_food
    "transport" -> R.drawable.cat_transport
    "shopping" -> R.drawable.cat_shopping
    "fun" -> R.drawable.cat_fun
    "home" -> R.drawable.cat_home
    "health" -> R.drawable.cat_health
    "edu" -> R.drawable.cat_edu
    "salary" -> R.drawable.cat_salary
    "bonus" -> R.drawable.cat_bonus
    "invest" -> R.drawable.cat_invest
    "other_in" -> R.drawable.cat_other_in
    else -> R.drawable.cat_other
}
