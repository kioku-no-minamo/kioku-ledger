package com.kiokunominamo.ledger

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.fonts.Font as AFont
import android.graphics.fonts.FontFamily as AFontFamily
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.text.DecimalFormat
import java.util.Locale

val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/**
 * 金额格式化（分 → `-¥1,027.69`）：负号在货币符号**前面**。
 * 首页曾经是 `¥-1,027.69`、账户页是 `-¥1,027.69`，两处不一致——统一走这里。
 */
/** 金额显示的唯一出口：符号位置、千分位与小数点都按 locale 走（见 [Money]）。 */
fun moneyText(minor: Long, currency: String, locale: Locale = L.moneyLocale()): String =
    Money.format(minor, currency, locale)

fun moneyText(v: Double, currency: String, locale: Locale = L.moneyLocale()): String =
    moneyText(Math.round(v * 100), currency, locale)

/**
 * 账户/科目的显示名：科目有 `legacyKey`，直接走分类文案表；其余走 [L.account]
 * （内置账户翻译，用户改过的名字原样显示）。
 */
/**
 * 账户/科目的显示名。
 *
 * 种子科目（餐饮、交通…）在库里存的是中文名，靠 [Account.legacyKey] 在**显示时**翻译，
 * 所以切语言后历史凭证也跟着变。但用户改过名的科目要尊重他的文本——只有当名字仍是
 * 种子名时才翻译，否则原样显示。
 */
fun accountLabel(a: Account): String {
    val key = a.legacyKey
    if (key != null) {
        val seedName = Db.Companion.DEFAULT_CATEGORIES.firstOrNull { it.first == key }?.second
        if (seedName != null && a.name == seedName) return L.cat(key)
        return a.name
    }
    return L.account(a.name)
}

/** 账户分组（v3.84）的本地化显示名；空串 / 未知 key 都归 Other。 */
fun accountGroupLabel(key: String?): String = when (AccountGroups.normalize(key)) {
    AccountGroups.CASH -> L.t("acct_group_cash")
    AccountGroups.DEBIT -> L.t("acct_group_debit")
    AccountGroups.CREDIT -> L.t("acct_group_credit")
    AccountGroups.ONLINE -> L.t("acct_group_online")
    AccountGroups.RECEIVABLE -> L.t("acct_group_receivable")
    AccountGroups.PAYABLE -> L.t("acct_group_payable")
    else -> L.t("acct_group_other")
}

/** 科目显示名：子分类用「父级 · 子级」；top-level 与旧科目保持原名。 */
fun categoryPathLabel(a: Account, accounts: List<Account>): String {
    val p = CategoryOrder.categoryParent(a, accounts)
    return if (p != null) accountLabel(p) + " · " + accountLabel(a) else accountLabel(a)
}

/** 备注筛选 chip / banner 的短标签：`Note · “关键词”`（过长截断，不换行）。 */
fun noteFilterLabel(query: String): String {
    val q = query.trim().replace(Regex("\\s+"), " ")
    val short = if (q.length > 24) q.take(24).trimEnd() + "…" else q
    return L.t("search_cond_keyword") + " · “" + short + "”"
}

/** 绝对日期 range chip：`Date · 2026-12-01 – 2026-12-20`（同一天只写一次）。 */
fun searchDateLabel(from: String, to: String): String =
    L.t("date") + " · " + if (from == to) from else "$from – $to"

/** 类型条件 chip 的值：支出 / 收入 / 转账 / 期初。 */
fun searchTypeLabel(code: String): String = when (code) {
    SearchFacts.KIND_EXPENSE -> L.t("expense")
    SearchFacts.KIND_INCOME -> L.t("income")
    SearchFacts.KIND_TRANSFER -> L.t("voucher_transfer")
    else -> L.t("voucher_opening")
}

/** 金额 range chip：`Amount · ¥10.00 – ¥50.00` / `≥ ¥10.00` / `≤ ¥50.00`。 */
fun searchAmountLabel(minMinor: Long?, maxMinor: Long?, symbol: String): String {
    val lo = minMinor?.let { moneyText(it, symbol) }
    val hi = maxMinor?.let { moneyText(it, symbol) }
    val body = when {
        lo != null && hi != null -> "$lo – $hi"
        lo != null -> "≥ $lo"
        else -> "≤ $hi"
    }
    return L.t("amount") + " · " + body
}

/** 凭证列表标题：拆分类用「Split · N legs」；单腿优先用实际的科目 / 子分类名。 */
fun recordTitle(r: Record): String {
    if (r.parts.size > 1) return String.format(L.t("split_record_title"), r.parts.size)
    return r.parts.firstOrNull()?.name?.takeIf { it.isNotEmpty() } ?: L.cat(r.category)
}

/**
 * M3 的字体是 Roboto（拉丁）+ Noto Sans SC（中日韩）。只带 400 / 500 两档：
 * M3 里"强调"就是 Medium(500)，没有 Bold——旧代码把 Title/Label 全渲染成 700，
 * 那是 Material 2 的观感。
 *
 * 为什么要自带中文字体：Roboto 没有 CJK 字形，中文会回退到系统 `sans-serif`，
 * 而那台设备的 fonts.xml 把它指向了 ROM 自带的 SysFont，于是中英文像两个 App。
 *
 * API 29+ 用 [Typeface.CustomFallbackBuilder] 串成「Roboto → Noto SC」：
 * 拉丁取 Roboto，缺字回退到 Noto。API 26–28 没有多家族回退 API，
 * 直接用 Noto SC（它本身含拉丁字形，至少前后一致）。
 */
object Font {
    private val cache = HashMap<Int, Typeface>()
    private var cacheLang: String = ""

    fun of(ctx: Context, weight: Int): Typeface {
        // 语言一变，字体链也要换（中日共用汉字，但字形偏好不同），所以缓存按语言分组
        if (cacheLang != L.lang) {
            cache.clear()
            cacheLang = L.lang
        }
        return cache.getOrPut(weight) { build(ctx, weight) }
    }

    private fun build(ctx: Context, weight: Int): Typeface {
        val w = when {
            weight >= 600 -> 700
            weight >= 500 -> 500
            else -> 400
        }
        val latinRes = when (w) {
            700 -> R.font.roboto_bold
            500 -> R.font.roboto_medium
            else -> R.font.roboto_regular
        }
        // 中日都只有 400 / 500 两档，700 时落到 500（CJK 的"粗"用 500 已经够）
        // 日语界面用打包的 Noto Sans JP，汉字按日文字形渲染（SC 与 JP 的「直」「骨」等写法不同）
        val jp = L.lang == "ja"
        val cjkRes = when {
            jp && w >= 500 -> R.font.noto_jp_medium
            jp -> R.font.noto_jp_regular
            w >= 500 -> R.font.noto_sc_medium
            else -> R.font.noto_sc_regular
        }

        // API 29+：Roboto 打底，缺的 CJK 字形回退到 Noto Sans SC，
        // 这样英文仍是 Roboto、中文不再落到 ROM 的 SysFont。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val latin = AFontFamily.Builder(AFont.Builder(ctx.resources, latinRes).build()).build()
                val cjk = AFontFamily.Builder(AFont.Builder(ctx.resources, cjkRes).build()).build()
                return Typeface.CustomFallbackBuilder(latin)
                    .addCustomFallback(cjk)
                    .build()
            } catch (e: Exception) {
                // 落到下面的单字体路径
            }
        }

        // API 26–28 没有多家族回退 API：直接全用 Noto Sans SC（它自带拉丁字形，
        // 至少中英文出自同一套字）。
        return load(ctx, cjkRes) ?: load(ctx, latinRes)
            ?: Typeface.create(Typeface.SANS_SERIF, if (w >= 500) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun load(ctx: Context, res: Int): Typeface? = try {
        ctx.resources.getFont(res)
    } catch (e: Exception) {
        null
    }
}

fun Context.dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

fun Context.roundBg(color: Int, radius: Float, strokeColor: Int? = null): GradientDrawable {
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.setColor(color)
    g.cornerRadius = dpf(radius)
    if (strokeColor != null) g.setStroke(dp(Size.hairline).coerceAtLeast(1), strokeColor)
    return g
}

fun Context.rippleBg(fill: Int, radius: Float, ripple: Int): RippleDrawable =
    RippleDrawable(ColorStateList.valueOf(ripple), roundBg(fill, radius), null)

/** 只有 1dp 描边、没有填充的 ripple 容器（M3 outlined chip / 描边按钮用）。 */
fun Context.rippleOutlineBg(radius: Float, ripple: Int, stroke: Int): RippleDrawable =
    RippleDrawable(ColorStateList.valueOf(ripple), roundBg(0x00000000, radius, stroke), null)

/** 逐角圆角 + ripple（M3E connected button group / 非对称卡片用）。 */
fun Context.rippleBgCorners(fill: Int, radii: FloatArray, ripple: Int): RippleDrawable =
    RippleDrawable(ColorStateList.valueOf(ripple), roundBgCorners(fill, radii), null)

/**
 * 每角独立圆角（单位 dp，顺序 TL,TR,BR,BL，每角 x/y 相同）。
 * M3 的 segmented button 用得上：选中段只在外侧跟随胶囊，靠分隔线一侧是直角。
 */
fun Context.roundBgCorners(color: Int, radii: FloatArray, strokeColor: Int? = null): GradientDrawable {
    val g = GradientDrawable()
    g.shape = GradientDrawable.RECTANGLE
    g.setColor(color)
    g.cornerRadii = FloatArray(8) { dpf(radii.getOrElse(it / 2) { 0f }) }
    if (strokeColor != null) g.setStroke(dp(Size.hairline).coerceAtLeast(1), strokeColor)
    return g
}

/**
 * 统一入口：字号吸附到 M3 排版角色，套上该角色的行高与字距。
 * `medium` = 比正文强调一档（500）；`heavy` = M3E emphasized 样式：
 * ≥22sp（Display / Headline / TitleLarge）用 500，<22sp（TitleMedium / TitleSmall /
 * Label* / 强调数字）用 700。**不是一律 700**——大字号加粗会显笨重。
 * 说明：`txt` 接收的是 Float 字号，`TypeRole.snap()` 会丢失角色 identity，所以这里按
 * 字号阈值判断；Body 的 emphasized（500）请用 `medium = true`。
 */
fun Context.txt(
    s: CharSequence,
    sizeSp: Float,
    color: Int,
    medium: Boolean = false,
    heavy: Boolean = false
): TextView {
    val role = TypeRole.snap(sizeSp)
    val weight = when {
        heavy -> role.emphasizedWeight()
        medium || role.medium -> 500
        else -> 400
    }
    return TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, role.size)
        setTextColor(color)
        typeface = Font.of(this@txt, weight)
        includeFontPadding = false
        setLineSpacing(0f, role.line / role.size)
        letterSpacing = role.letter / role.size
    }
}

/**
 * M3E outlined text field：**全圆（FULL）** + 1dp 描边，去掉基线 4dp 方框。
 * 页面里优先用 `surfaceContainerHigh` 填充的全圆字段；这个 helper 兜住 outlined 变体。
 */
fun Context.outlinedFieldBg(fill: Int, outline: Int): GradientDrawable =
    roundBg(fill, Shape.FULL, outline)

/** 圆角进度条 */
class BarView(ctx: Context) : View(ctx) {
    var ratio: Float = 0f
        set(v) {
            field = v
            invalidate()
        }
    // 颜色必须由调用方按 `Colors` 角色传入（这里原来是 M3 基线的紫色 / 灰紫写死值）；
    // 0 = 透明，忘传就看得出问题，不会悄悄用上一版主题色。
    var trackColor: Int = 0
        set(v) {
            field = v
            invalidate()
        }
    var fillColor: Int = 0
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

/** 可以按 0..1 进度做入场 reveal 的自绘图表（Stats 页统一由 MotionSpec spatial 驱动）。 */
interface RevealableChart {
    var reveal: Float
}

/** 环形占比图 */
class DonutView(ctx: Context) : View(ctx), RevealableChart {
    private val parts = ArrayList<Pair<Float, Int>>()
    var centerTop = ""
    var centerSub = ""
    var cTop = 0
    var cSub = 0
    var emptyColor = 0
    /** M3E reveal：0..1，由页面用 MotionSpec spatial 驱动；clamp 后不会画出 >360°。 */
    override var reveal = 1f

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
        val grow = reveal.coerceIn(0f, 1f)
        if (total > 0f) {
            var start = -90f
            val gap = if (parts.size > 1) 5f else 0f
            for (item in parts) {
                val sweep = item.first / total * 360f
                if (sweep <= 0.2f) continue
                p.color = item.second
                val shown = ((sweep - gap).coerceAtLeast(0.6f)) * grow
                if (shown > 0.5f) canvas.drawArc(box, start + gap / 2f, shown, false, p)
                start += sweep
            }
        }

        val tp = Paint(Paint.ANTI_ALIAS_FLAG)
        tp.color = cTop
        tp.textAlign = Paint.Align.CENTER
        tp.typeface = Font.of(context, 500)
        tp.textSize = context.dpf(TypeRole.TitleLarge.size)
        canvas.drawText(centerTop, w / 2f, h / 2f + tp.textSize * 0.34f, tp)

        if (centerSub.isNotEmpty()) {
            val sp = Paint(Paint.ANTI_ALIAS_FLAG)
            sp.color = cSub
            sp.textAlign = Paint.Align.CENTER
            sp.textSize = context.dpf(TypeRole.LabelSmall.size)
            canvas.drawText(centerSub, w / 2f, h / 2f - context.dpf(20f), sp)
        }
    }
}

/** 柱状趋势图 */
class TrendView(ctx: Context) : View(ctx), RevealableChart {
    val labels = ArrayList<String>()
    val values = ArrayList<Float>()
    var barColor = 0
    var barColorCurrent = 0
    var labelColor = 0
    /** M3E reveal：0..1；柱高从底部长出来，避免负值 / 过冲。 */
    override var reveal = 1f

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
        val grow = reveal.coerceIn(0f, 1f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        for (i in 0 until n) {
            val cx = slot * i + slot / 2f
            val v = values[i]
            val bh = barAreaH * (v / maxV) * grow
            val rr = minOf(barW / 2f, context.dpf(7f))
            if (v > 0f) {
                p.color = if (i == n - 1) barColorCurrent else barColor
                canvas.drawRoundRect(
                    RectF(cx - barW / 2f, topPad + barAreaH - bh, cx + barW / 2f, topPad + barAreaH),
                    rr, rr, p
                )
            }
            p.color = labelColor
            p.textSize = context.dpf(TypeRole.LabelSmall.size)
            p.textAlign = Paint.Align.CENTER
            canvas.drawText(labels[i], cx, h - context.dpf(3f), p)
        }
    }
}

/** 分类 → 矢量图标（Material Symbols Rounded，filled；用于首页徽章 / 选中的 chip）。 */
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

/**
 * 分类 → outlined Rounded 变体（未选中的 chip）。
 * M3E 的状态语言：未选 outline → 选中 filled；不是只换颜色。
 */
fun categoryIconLineRes(key: String): Int = when (key) {
    "food" -> R.drawable.cat_food_line
    "transport" -> R.drawable.cat_transport_line
    "shopping" -> R.drawable.cat_shopping_line
    "fun" -> R.drawable.cat_fun_line
    "home" -> R.drawable.cat_home_line
    "health" -> R.drawable.cat_health_line
    "edu" -> R.drawable.cat_edu_line
    "salary" -> R.drawable.cat_salary_line
    "bonus" -> R.drawable.cat_bonus_line
    "invest" -> R.drawable.cat_invest_line
    "other_in" -> R.drawable.cat_other_in_line
    else -> R.drawable.cat_other_line
}
