package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Region
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** 流图节点（Sankey / Chord 共用）：名字、金额、紧凑金额文本、颜色。 */
data class ChartNode(
    val label: String,
    val value: Long,
    val valueText: String,
    val color: Int,
    /** 下钻用：该节点对应的真实账户 / 科目 id（Other 聚合项 = 被合并的所有 id）。 */
    val accountIds: Set<Long> = emptySet()
)

/** 节点下标之间的流；[value] 为本位币分。 */
data class ChartLink(
    val source: Int,
    val target: Int,
    val value: Long
)

data class FlowGraphData(
    val sources: List<ChartNode>,
    val targets: List<ChartNode>,
    val links: List<ChartLink>
) {
    val total: Long get() = sources.sumOf { it.value }
}

/** 热力图一行：分类 + 周一..周日（0..6）的金额（本位币分）。 */
data class HeatRow(
    val label: String,
    val values: LongArray,
    /** 下钻用：该行覆盖的费用科目 id（Other 聚合行 = 被合并的所有 id）。 */
    val accountIds: Set<Long> = emptySet()
)

/**
 * 图表画布上的轻量点击识别：只按「按下 → 抬起且位移未超 slop」派发点击；
 * 纵向拖动仍交给外层 ScrollView 拦截（与普通可点 View 相同）。命中回调返回 false
 * 时走 [onMiss]（卡片空白处 → 放大图表）。没有图例文字的 Canvas 图靠它做点击下钻。
 */
class ChartTapHandler(
    context: Context,
    private val hit: (Float, Float) -> Boolean,
    private val onMiss: (() -> Unit)? = null
) : View.OnTouchListener {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop.toDouble()
    private var downX = 0f
    private var downY = 0f
    private var tracking = false

    override fun onTouch(v: View, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                tracking = true
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (tracking && Math.hypot((e.x - downX).toDouble(), (e.y - downY).toDouble()) > slop) {
                    tracking = false
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val click = tracking &&
                    Math.hypot((e.x - downX).toDouble(), (e.y - downY).toDouble()) <= slop
                tracking = false
                if (click) {
                    if (!hit(e.x, e.y)) onMiss?.invoke()
                    v.performClick()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                tracking = false
                return true
            }
        }
        return false
    }

    companion object {
        /** 有任一点击回调时才挂 listener；否则把事件留给外层卡片（整卡放大）。 */
        fun install(
            v: View,
            context: Context,
            onMiss: (() -> Unit)?,
            anyHit: Boolean,
            hit: (Float, Float) -> Boolean
        ) {
            if (!anyHit && onMiss == null) return
            v.setOnTouchListener(ChartTapHandler(context, hit, onMiss))
        }
    }
}

private fun fitText(text: String, paint: Paint, maxWidth: Float): String {
    if (maxWidth <= 0f) return ""
    if (paint.measureText(text) <= maxWidth) return text
    var end = text.length
    while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) end--
    return if (end <= 1) "" else text.substring(0, end) + "…"
}

private fun centeredBaseline(paint: Paint, cy: Float): Float {
    val fm = paint.fontMetrics
    return cy - (fm.ascent + fm.descent) / 2f
}

/** 热力格里的紧凑金额：¥1,234.56 → 1.2k；¥86 → 86；¥0.5 → 0.5。 */
private fun compactCellValue(minor: Long): String {
    val yuan = minor / 100.0
    return when {
        yuan >= 10000.0 -> String.format(java.util.Locale.US, "%.0fk", yuan / 1000.0)
        yuan >= 1000.0 -> String.format(java.util.Locale.US, "%.1fk", yuan / 1000.0)
        yuan >= 100.0 -> String.format(java.util.Locale.US, "%.0f", yuan)
        yuan >= 10.0 -> String.format(java.util.Locale.US, "%.0f", yuan)
        yuan >= 1.0 -> String.format(java.util.Locale.US, "%.1f", yuan)
        else -> String.format(java.util.Locale.US, "%.2f", yuan)
    }
}

/** 在深/浅色动态色里，从 onSurface / onPrimary 中选与背景亮度差更大的那个。 */
private fun contrastOn(bg: Int, onSurface: Int, onPrimary: Int): Int {
    val l = Color.luminance(bg)
    val dSurface = abs(l - Color.luminance(onSurface))
    val dPrimary = abs(l - Color.luminance(onPrimary))
    return if (dSurface >= dPrimary) onSurface else onPrimary
}

/**
 * Sankey：付款账户（左）→ 支出分类（右）。节点高度与条带宽度正比于金额；
 * 源/目标全部用 M3 颜色角色（分类色来自 `categoryColorChart`）。
 */
class SankeyView(ctx: Context) : View(ctx), RevealableChart {
    var graph: FlowGraphData? = null
    var labelColor: Int = 0
    var mutedColor: Int = 0
    /** 点击下钻：节点 / 丝带 / 空白处（空白通常回卡片放大）。 */
    var onNodeTap: ((source: Boolean, index: Int) -> Unit)? = null
    var onLinkTap: ((index: Int) -> Unit)? = null
    var onMissTap: (() -> Unit)? = null
    override var reveal = 1f

    private class Geom(
        val xS: Float, val xT: Float, val barW: Float, val labelW: Float, val labelGap: Float,
        val sy: FloatArray, val sh: FloatArray, val ty: FloatArray, val th: FloatArray,
        val linkPaths: List<Path>, val linkRegions: List<Region>,
        val sourceRects: List<RectF>, val targetRects: List<RectF>
    )

    init {
        ChartTapHandler.install(
            this, ctx, onMiss = { onMissTap?.invoke() }, anyHit = true,
            hit = { x, y -> hitTest(x, y) }
        )
    }

    private fun geometry(g: FlowGraphData): Geom? {
        if (g.sources.isEmpty() || g.targets.isEmpty()) return null
        val total = g.total
        if (total <= 0L) return null
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return null
        val pad = context.dpf(4f)
        val gap = context.dpf(10f)
        val labelW = min(w * 0.28f, context.dpf(88f))
        val labelGap = context.dpf(6f)
        val barW = context.dpf(7f)
        val xS = labelW + labelGap
        val xT = w - labelW - labelGap - barW

        fun layout(nodes: List<ChartNode>): Pair<FloatArray, FloatArray> {
            val n = nodes.size
            val avail = h - pad * 2f - gap * (n - 1).coerceAtLeast(0)
            val minH = context.dpf(32f)
            val hs = FloatArray(n)
            nodes.forEachIndexed { i, node ->
                hs[i] = maxOf(avail * (node.value.toFloat() / total.toFloat()), minH)
            }
            val sum = hs.sum()
            if (sum > avail && n > 0) {
                val excess = sum - avail
                val reducible = hs.sumOf { (it - minH).toDouble() }.toFloat()
                if (reducible > 0.001f) {
                    for (i in 0 until n) hs[i] -= excess * (hs[i] - minH) / reducible
                }
                val sum2 = hs.sum()
                if (sum2 > avail && sum2 > 0f) {
                    val k = avail / sum2
                    for (i in 0 until n) hs[i] *= k
                }
            }
            val ys = FloatArray(n)
            var y = pad
            for (i in 0 until n) {
                ys[i] = y
                y += hs[i] + gap
            }
            return ys to hs
        }

        val (sy, sh) = layout(g.sources)
        val (ty, th) = layout(g.targets)
        val sUsed = LongArray(g.sources.size)
        val tUsed = LongArray(g.targets.size)
        val midX = (xS + barW + xT) / 2f
        val paths = ArrayList<Path>(g.links.size)
        val regions = ArrayList<Region>(g.links.size)
        val clip = Region(0, 0, w.toInt(), h.toInt())
        for (link in g.links) {
            val src = g.sources.getOrNull(link.source)
            val dst = g.targets.getOrNull(link.target)
            val path = Path()
            if (src != null && dst != null && src.value > 0L && dst.value > 0L) {
                val sy0 = sy[link.source] + sh[link.source] * (sUsed[link.source].toFloat() / src.value)
                val sy1 = sy[link.source] + sh[link.source] * ((sUsed[link.source] + link.value).toFloat() / src.value)
                val ty0 = ty[link.target] + th[link.target] * (tUsed[link.target].toFloat() / dst.value)
                val ty1 = ty[link.target] + th[link.target] * ((tUsed[link.target] + link.value).toFloat() / dst.value)
                sUsed[link.source] += link.value
                tUsed[link.target] += link.value
                path.moveTo(xS + barW, sy0)
                path.cubicTo(midX, sy0, midX, ty0, xT, ty0)
                path.lineTo(xT, ty1)
                path.cubicTo(midX, ty1, midX, sy1, xS + barW, sy1)
                path.close()
            }
            val region = Region()
            if (!path.isEmpty) region.setPath(path, clip)
            paths.add(path)
            regions.add(region)
        }
        val sRects = g.sources.indices.map { i -> RectF(0f, sy[i], xS + barW, sy[i] + sh[i]) }
        val tRects = g.targets.indices.map { i -> RectF(xT, ty[i], w, ty[i] + th[i]) }
        return Geom(xS, xT, barW, labelW, labelGap, sy, sh, ty, th, paths, regions, sRects, tRects)
    }

    private fun hitTest(x: Float, y: Float): Boolean {
        val g = graph ?: return false
        val geom = geometry(g) ?: return false
        for (i in g.sources.indices) {
            if (geom.sourceRects[i].contains(x, y)) {
                onNodeTap?.invoke(true, i)
                return onNodeTap != null
            }
        }
        for (i in g.targets.indices) {
            if (geom.targetRects[i].contains(x, y)) {
                onNodeTap?.invoke(false, i)
                return onNodeTap != null
            }
        }
        // 后画的丝带在上层：从后往前命中。
        for (i in g.links.indices.reversed()) {
            if (geom.linkRegions[i].contains(x.toInt(), y.toInt())) {
                onLinkTap?.invoke(i)
                return onLinkTap != null
            }
        }
        return false
    }

    override fun onDraw(canvas: Canvas) {
        val g = graph ?: return
        val geom = geometry(g) ?: return
        val grow = reveal.coerceIn(0f, 1f)
        val ribbon = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        for ((i, link) in g.links.withIndex()) {
            val dst = g.targets.getOrNull(link.target) ?: continue
            val path = geom.linkPaths[i]
            if (path.isEmpty) continue
            ribbon.color = withAlpha(dst.color, 0.38f * grow)
            canvas.drawPath(path, ribbon)
        }

        val bar = Paint(Paint.ANTI_ALIAS_FLAG)
        for ((i, node) in g.sources.withIndex()) {
            bar.color = node.color
            canvas.drawRoundRect(
                RectF(geom.xS, geom.sy[i], geom.xS + geom.barW, geom.sy[i] + geom.sh[i]),
                geom.barW / 2f, geom.barW / 2f, bar
            )
        }
        for ((i, node) in g.targets.withIndex()) {
            bar.color = node.color
            canvas.drawRoundRect(
                RectF(geom.xT, geom.ty[i], geom.xT + geom.barW, geom.ty[i] + geom.th[i]),
                geom.barW / 2f, geom.barW / 2f, bar
            )
        }

        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Font.of(context, 500)
            textSize = context.dpf(TypeRole.LabelMedium.size)
            color = labelColor
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Font.of(context, 400)
            textSize = context.dpf(TypeRole.LabelSmall.size)
            color = mutedColor
        }
        val nameH = namePaint.fontMetrics.descent - namePaint.fontMetrics.ascent
        val valueH = valuePaint.fontMetrics.descent - valuePaint.fontMetrics.ascent
        val lineGap = context.dpf(1f)

        fun nodeLabel(node: ChartNode, cy: Float, rightAligned: Boolean, maxW: Float) {
            val blockH = nameH + valueH + lineGap
            val top = cy - blockH / 2f
            val nameBase = top - namePaint.fontMetrics.ascent
            val valueBase = top + nameH + lineGap - valuePaint.fontMetrics.ascent
            val name = fitText(node.label, namePaint, maxW)
            namePaint.textAlign = if (rightAligned) Paint.Align.RIGHT else Paint.Align.LEFT
            valuePaint.textAlign = namePaint.textAlign
            val x = if (rightAligned) geom.xS - geom.labelGap else geom.xT + geom.barW + geom.labelGap
            canvas.drawText(name, x, nameBase, namePaint)
            canvas.drawText(node.valueText, x, valueBase, valuePaint)
        }
        for ((i, node) in g.sources.withIndex()) {
            nodeLabel(node, geom.sy[i] + geom.sh[i] / 2f, true, geom.labelW - context.dpf(6f))
        }
        for ((i, node) in g.targets.withIndex()) {
            nodeLabel(node, geom.ty[i] + geom.th[i] / 2f, false, geom.labelW - context.dpf(6f))
        }
    }
}

/**
 * Chord：把付款账户放在左半圈、支出分类放在右半圈；丝带连接两边，粗细代表金额。
 * 节点文字收进卡片下方的两栏图例，圆内只放总量，窄屏也不会文字打架。
 */
class ChordView(ctx: Context) : View(ctx), RevealableChart {
    var graph: FlowGraphData? = null
    var onNodeTap: ((source: Boolean, index: Int) -> Unit)? = null
    var onLinkTap: ((index: Int) -> Unit)? = null
    var onMissTap: (() -> Unit)? = null
    override var reveal = 1f

    private class Geom(
        val cx: Float, val cy: Float, val r: Float, val stroke: Float,
        val sStart: FloatArray, val sSweep: FloatArray,
        val tStart: FloatArray, val tSweep: FloatArray,
        val linkPaths: List<Path>, val linkRegions: List<Region>
    )

    init {
        ChartTapHandler.install(
            this, ctx, onMiss = { onMissTap?.invoke() }, anyHit = true,
            hit = { x, y -> hitTest(x, y) }
        )
    }

    private fun geometry(g: FlowGraphData): Geom? {
        if (g.sources.isEmpty() || g.targets.isEmpty()) return null
        val total = g.total
        if (total <= 0L) return null
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return null
        val cx = w / 2f
        val cy = h / 2f
        val r = min(w, h) / 2f - context.dpf(8f)
        if (r <= context.dpf(28f)) return null
        val stroke = context.dpf(11f)
        val gapAngle = 4f

        fun segments(nodes: List<ChartNode>, start: Double, span: Double): Pair<FloatArray, FloatArray> {
            val n = nodes.size
            val usable = (span - gapAngle * (n - 1).coerceAtLeast(0)).coerceAtLeast(1.0)
            val starts = FloatArray(n)
            val sweeps = FloatArray(n)
            var a = start
            for (i in 0 until n) {
                val sw = usable * (nodes[i].value.toDouble() / total.toDouble())
                starts[i] = a.toFloat()
                sweeps[i] = sw.toFloat()
                a += sw + gapAngle
            }
            return starts to sweeps
        }
        // 左边 110°..250°（账户），右边 -70°..70°（分类）；canvas 角度顺时针、0° 在右。
        val (sStart, sSweep) = segments(g.sources, 110.0, 140.0)
        val (tStart, tSweep) = segments(g.targets, -70.0, 140.0)

        fun px(a: Float, radius: Float = r): Float =
            cx + radius * cos(Math.toRadians(a.toDouble())).toFloat()
        fun py(a: Float, radius: Float = r): Float =
            cy + radius * sin(Math.toRadians(a.toDouble())).toFloat()

        val sUsed = LongArray(g.sources.size)
        val tUsed = LongArray(g.targets.size)
        val paths = ArrayList<Path>(g.links.size)
        val regions = ArrayList<Region>(g.links.size)
        val clip = Region(0, 0, w.toInt(), h.toInt())
        for (link in g.links) {
            val src = g.sources.getOrNull(link.source)
            val dst = g.targets.getOrNull(link.target)
            val path = Path()
            if (src != null && dst != null && src.value > 0L && dst.value > 0L) {
                val sa0 = sStart[link.source] + sSweep[link.source] * (sUsed[link.source].toFloat() / src.value)
                val sa1 = sStart[link.source] + sSweep[link.source] * ((sUsed[link.source] + link.value).toFloat() / src.value)
                val ta0 = tStart[link.target] + tSweep[link.target] * (tUsed[link.target].toFloat() / dst.value)
                val ta1 = tStart[link.target] + tSweep[link.target] * ((tUsed[link.target] + link.value).toFloat() / dst.value)
                sUsed[link.source] += link.value
                tUsed[link.target] += link.value
                val s0x = px(sa0); val s0y = py(sa0)
                val s1x = px(sa1); val s1y = py(sa1)
                val t0x = px(ta0); val t0y = py(ta0)
                val t1x = px(ta1); val t1y = py(ta1)
                path.moveTo(s0x, s0y)
                path.cubicTo(
                    s0x + (cx - s0x) * 0.52f, s0y + (cy - s0y) * 0.52f,
                    t0x + (cx - t0x) * 0.52f, t0y + (cy - t0y) * 0.52f,
                    t0x, t0y
                )
                path.lineTo(t1x, t1y)
                path.cubicTo(
                    t1x + (cx - t1x) * 0.52f, t1y + (cy - t1y) * 0.52f,
                    s1x + (cx - s1x) * 0.52f, s1y + (cy - s1y) * 0.52f,
                    s1x, s1y
                )
                path.close()
            }
            val region = Region()
            if (!path.isEmpty) region.setPath(path, clip)
            paths.add(path)
            regions.add(region)
        }
        return Geom(cx, cy, r, stroke, sStart, sSweep, tStart, tSweep, paths, regions)
    }

    private fun within(start: Float, sweep: Float, angle: Float): Boolean {
        var d = (angle - start) % 360f
        if (d < 0f) d += 360f
        return d <= sweep
    }

    private fun hitTest(x: Float, y: Float): Boolean {
        val g = graph ?: return false
        val geom = geometry(g) ?: return false
        val dx = x - geom.cx
        val dy = y - geom.cy
        val dist = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
        // 圆环上的节点弧：命中带比 11dp 线宽再宽 20dp，方便点按。
        if (abs(dist - geom.r) <= geom.stroke / 2f + context.dpf(10f)) {
            val ang = Math.toDegrees(Math.atan2(dy.toDouble(), dx.toDouble())).toFloat()
            for (i in g.sources.indices) {
                if (within(geom.sStart[i], geom.sSweep[i], ang)) {
                    onNodeTap?.invoke(true, i)
                    return onNodeTap != null
                }
            }
            for (i in g.targets.indices) {
                if (within(geom.tStart[i], geom.tSweep[i], ang)) {
                    onNodeTap?.invoke(false, i)
                    return onNodeTap != null
                }
            }
        }
        // 丝带：后画在上层，从后往前命中。
        for (i in g.links.indices.reversed()) {
            if (geom.linkRegions[i].contains(x.toInt(), y.toInt())) {
                onLinkTap?.invoke(i)
                return onLinkTap != null
            }
        }
        return false
    }

    override fun onDraw(canvas: Canvas) {
        val g = graph ?: return
        val geom = geometry(g) ?: return
        val grow = reveal.coerceIn(0f, 1f)
        val ribbon = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        for ((i, link) in g.links.withIndex()) {
            val dst = g.targets.getOrNull(link.target) ?: continue
            val path = geom.linkPaths[i]
            if (path.isEmpty) continue
            ribbon.color = withAlpha(dst.color, 0.34f * grow)
            canvas.drawPath(path, ribbon)
        }
        val box = RectF(geom.cx - geom.r, geom.cy - geom.r, geom.cx + geom.r, geom.cy + geom.r)
        val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = geom.stroke
            strokeCap = Paint.Cap.ROUND
        }
        for ((i, node) in g.sources.withIndex()) {
            arcPaint.color = node.color
            canvas.drawArc(box, geom.sStart[i], geom.sSweep[i] * grow, false, arcPaint)
        }
        for ((i, node) in g.targets.withIndex()) {
            arcPaint.color = node.color
            canvas.drawArc(box, geom.tStart[i], geom.tSweep[i] * grow, false, arcPaint)
        }
        // 不在圆心盖色板 / 文字：中心丝带保持完整，Total 放到卡片标题行右侧的 tonal 胶囊里。
    }
}

/** 分类 × 星期热力图：格内写紧凑金额，颜色从 surfaceContainerHigh 混到 primary。 */
class HeatmapView(ctx: Context) : View(ctx), RevealableChart {
    var rows: List<HeatRow> = emptyList()
    var weekdayLabels: List<String> = emptyList()
    var primaryColor: Int = 0
    var surfaceColor: Int = 0
    var emptyCellColor: Int = 0
    var labelColor: Int = 0
    var mutedColor: Int = 0
    var onSurfaceColor: Int = 0
    var onPrimaryColor: Int = 0
    var lessText: String = ""
    var moreText: String = ""
    /** 点击下钻：格子 / 行标签 / 星期表头；空白处（卡片放大）。 */
    var onCellTap: ((row: HeatRow, weekday: Int) -> Unit)? = null
    var onRowTap: ((row: HeatRow) -> Unit)? = null
    var onWeekdayTap: ((weekday: Int) -> Unit)? = null
    var onMissTap: (() -> Unit)? = null
    override var reveal = 1f

    init {
        ChartTapHandler.install(
            this, ctx, onMiss = { onMissTap?.invoke() }, anyHit = true,
            hit = { x, y -> hitTest(x, y) }
        )
    }

    private fun hitTest(x: Float, y: Float): Boolean {
        if (rows.isEmpty()) return false
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return false
        val labelW = min(w * 0.27f, context.dpf(86f))
        val left = labelW + context.dpf(2f)
        val gridW = (w - left).coerceAtLeast(1f)
        val colW = gridW / 7f
        val cellGap = context.dpf(3f)
        val cellH = context.dpf(26f)
        val rowGap = context.dpf(4f)
        val headerH = context.dpf(18f)
        // 星期表头
        if (x >= left && y >= 0f && y <= headerH + context.dpf(5f)) {
            val c = ((x - left) / colW).toInt().coerceIn(0, 6)
            if (rows.any { it.values.getOrElse(c) { 0L } > 0L }) {
                onWeekdayTap?.invoke(c)
                return onWeekdayTap != null
            }
        }
        if (y >= headerH) {
            val ri = ((y - headerH) / (cellH + rowGap)).toInt()
            if (ri in rows.indices) {
                val top = headerH + ri * (cellH + rowGap)
                if (y <= top + cellH) {
                    val row = rows[ri]
                    if (x < left) {
                        onRowTap?.invoke(row)
                        return onRowTap != null
                    }
                    val c = ((x - left) / colW).toInt().coerceIn(0, 6)
                    if (row.values.getOrElse(c) { 0L } > 0L) {
                        onCellTap?.invoke(row, c)
                        return onCellTap != null
                    }
                }
            }
        }
        return false
    }

    override fun onDraw(canvas: Canvas) {
        if (rows.isEmpty()) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val grow = reveal.coerceIn(0f, 1f)
        val labelW = min(w * 0.27f, context.dpf(86f))
        val left = labelW + context.dpf(2f)
        val gridW = (w - left).coerceAtLeast(1f)
        val colW = gridW / 7f
        val cellGap = context.dpf(3f)
        val cellH = context.dpf(26f)
        val rowGap = context.dpf(4f)
        val headerH = context.dpf(18f)
        val maxV = rows.maxOf { row -> row.values.maxOrNull() ?: 0L }.coerceAtLeast(1L)

        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Font.of(context, 500)
            textSize = context.dpf(TypeRole.LabelMedium.size)
            color = labelColor
            textAlign = Paint.Align.RIGHT
        }
        val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Font.of(context, 500)
            textSize = context.dpf(TypeRole.LabelSmall.size)
            color = mutedColor
            textAlign = Paint.Align.CENTER
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Font.of(context, 500)
            textSize = context.dpf(TypeRole.LabelSmall.size)
            textAlign = Paint.Align.CENTER
        }
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        for (c in 0 until 7) {
            val x = left + colW * c + colW / 2f
            canvas.drawText(weekdayLabels.getOrElse(c) { "" }, x, centeredBaseline(headPaint, headerH / 2f), headPaint)
        }
        for ((ri, row) in rows.withIndex()) {
            val y = headerH + ri * (cellH + rowGap)
            val cy = y + cellH / 2f
            canvas.drawText(
                fitText(row.label, namePaint, labelW - context.dpf(6f)),
                labelW - context.dpf(2f), centeredBaseline(namePaint, cy), namePaint
            )
            for (c in 0 until 7) {
                val v = row.values.getOrElse(c) { 0L }
                val x = left + colW * c + cellGap / 2f
                val cw = (colW - cellGap).coerceAtLeast(1f)
                val rect = RectF(x, y, x + cw, y + cellH)
                val rr = context.dpf(5f)
                if (v <= 0L) {
                    cellPaint.color = emptyCellColor
                    // 保留 emptyCellColor 自带的低 alpha（0.09），只乘 reveal；之前覆盖成 255
                    // 会让空白格比低金额格还亮，色阶方向反了。
                    cellPaint.alpha = (Color.alpha(emptyCellColor) * grow).toInt()
                    canvas.drawRoundRect(rect, rr, rr, cellPaint)
                } else {
                    val t = sqrt((v.toFloat() / maxV.toFloat()).coerceIn(0f, 1f))
                    val bg = mix(surfaceColor, primaryColor, 0.14f + 0.86f * t)
                    cellPaint.color = bg
                    cellPaint.alpha = (255 * grow).toInt()
                    canvas.drawRoundRect(rect, rr, rr, cellPaint)
                    val text = compactCellValue(v)
                    valuePaint.color = contrastOn(bg, onSurfaceColor, onPrimaryColor)
                    valuePaint.alpha = (255 * grow).toInt()
                    valuePaint.textSize = context.dpf(TypeRole.LabelSmall.size)
                    val fit = fitText(text, valuePaint, cw - context.dpf(2f))
                    canvas.drawText(fit, x + cw / 2f, centeredBaseline(valuePaint, cy), valuePaint)
                }
            }
        }

        // 底部色阶图例：Less ▢▢▢▢▢ More
        val legendPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Font.of(context, 400)
            textSize = context.dpf(TypeRole.LabelSmall.size)
            color = mutedColor
        }
        val sq = context.dpf(8f)
        val sp = context.dpf(3f)
        val midGap = context.dpf(7f)
        val lessW = legendPaint.measureText(lessText)
        val moreW = legendPaint.measureText(moreText)
        val squaresW = 5 * sq + 4 * sp
        val totalW = lessW + midGap + squaresW + midGap + moreW
        var x = w - totalW
        val cy = h - context.dpf(9f)
        val base = centeredBaseline(legendPaint, cy)
        legendPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(lessText, x, base, legendPaint)
        x += lessW + midGap
        val sqPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 5) {
            val t = i / 4f
            sqPaint.color = mix(surfaceColor, primaryColor, 0.14f + 0.86f * t)
            canvas.drawRoundRect(RectF(x, cy - sq / 2f, x + sq, cy + sq / 2f), sp, sp, sqPaint)
            x += sq + sp
        }
        x += midGap - sp
        canvas.drawText(moreText, x, base, legendPaint)
    }
}

/** 径向柱：周一到周日七圈，弧长相对花费最多的一天；中心显示峰值星期与占比。 */
class RadialBarView(ctx: Context) : View(ctx), RevealableChart {
    var values: List<Long> = emptyList()
    var colors: List<Int> = emptyList()
    var trackColor: Int = 0
    var centerTop: String = ""
    var centerSub: String = ""
    var centerFoot: String = ""
    var titleColor: Int = 0
    var mutedColor: Int = 0
    /** 点击星期环下钻；[onMissTap] 回卡片放大。 */
    var onWeekdayTap: ((weekday: Int) -> Unit)? = null
    var onMissTap: (() -> Unit)? = null
    override var reveal = 1f

    init {
        ChartTapHandler.install(
            this, ctx, onMiss = { onMissTap?.invoke() }, anyHit = true,
            hit = { x, y -> hitTest(x, y) }
        )
    }

    private fun hitTest(x: Float, y: Float): Boolean {
        if (values.isEmpty()) return false
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return false
        val cx = w / 2f
        val cy = h / 2f
        val ringW = context.dpf(8f)
        val gap = context.dpf(5f)
        val outerR = min(w, h) / 2f - context.dpf(4f)
        val dist = Math.hypot((x - cx).toDouble(), (y - cy).toDouble()).toFloat()
        // 环与环的点击带会重叠（5dp gap + 10dp slop）：选离手指最近的一圈，而不是第一圈命中。
        var best = -1
        var bestDiff = Float.MAX_VALUE
        val tol = ringW / 2f + context.dpf(10f)
        for (i in values.indices) {
            val r = outerR - i * (ringW + gap) - ringW / 2f
            if (r <= ringW) break
            val diff = abs(dist - r)
            if (diff <= tol && diff < bestDiff) {
                best = i
                bestDiff = diff
            }
        }
        if (best >= 0 && values[best] > 0L) {
            onWeekdayTap?.invoke(best)
            return onWeekdayTap != null
        }
        return false
    }

    override fun onDraw(canvas: Canvas) {
        if (values.isEmpty()) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val grow = reveal.coerceIn(0f, 1f)
        val n = values.size
        val maxV = (values.maxOrNull() ?: 0L).coerceAtLeast(1L)
        val cx = w / 2f
        val cy = h / 2f
        val ringW = context.dpf(8f)
        val gap = context.dpf(5f)
        val outerR = min(w, h) / 2f - context.dpf(4f)
        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = ringW
            color = trackColor
        }
        val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = ringW
            strokeCap = Paint.Cap.ROUND
        }
        for (i in 0 until n) {
            val r = outerR - i * (ringW + gap) - ringW / 2f
            if (r <= ringW) break
            canvas.drawCircle(cx, cy, r, track)
            val frac = values[i].toFloat() / maxV.toFloat()
            if (frac > 0f) {
                arc.color = colors.getOrElse(i) { titleColor }
                canvas.drawArc(
                    RectF(cx - r, cy - r, cx + r, cy + r),
                    -90f, 320f * frac * grow, false, arc
                )
            }
        }
        val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = context.dpf(TypeRole.LabelSmall.size)
            typeface = Font.of(context, 400)
            color = mutedColor
        }
        val topP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = context.dpf(TypeRole.TitleLarge.size)
            typeface = Font.of(context, 500)
            color = titleColor
        }
        canvas.drawText(centerSub, cx, cy - context.dpf(20f), subP)
        canvas.drawText(centerTop, cx, centeredBaseline(topP, cy + context.dpf(2f)), topP)
        canvas.drawText(centerFoot, cx, cy + context.dpf(31f), subP)
    }
}
