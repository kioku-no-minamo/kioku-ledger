package com.kiokunominamo.ledger

import android.content.Context
import android.graphics.Color as AColor
import android.os.Build
import kotlin.math.abs
import kotlin.math.pow

/** M3 的 15 个颜色角色 + 5 级 surface 容器。 */
data class Colors(
    val primary: Int, val onPrimary: Int,
    val primaryContainer: Int, val onPrimaryContainer: Int,
    val secondary: Int, val onSecondary: Int,
    val secondaryContainer: Int, val onSecondaryContainer: Int,
    val tertiary: Int, val onTertiary: Int,
    val tertiaryContainer: Int, val onTertiaryContainer: Int,
    val error: Int, val onError: Int,
    val errorContainer: Int, val onErrorContainer: Int,
    val surface: Int, val onSurface: Int,
    val surfaceVariant: Int, val onSurfaceVariant: Int,
    val surfaceContainerLowest: Int, val surfaceContainerLow: Int,
    val surfaceContainer: Int, val surfaceContainerHigh: Int, val surfaceContainerHighest: Int,
    val outline: Int, val outlineVariant: Int,
    val inverseSurface: Int, val inverseOnSurface: Int,
    val dark: Boolean
)

/** M3 状态层不透明度（规范值，别再随手写 0.08/0.18）。 */
object StateLayer {
    const val HOVER = 0.08f
    const val FOCUS = 0.10f
    const val PRESSED = 0.10f
    const val DRAG = 0.16f
}

/** M3 形状量表：全局只用这五档 + 胶囊。 */
object Shape {
    const val XS = 4f      // 文本框顶部
    const val S = 8f       // chip
    const val M = 12f      // 卡片
    const val L = 16f      // FAB
    const val LPlus = 20f  // M3E large-increased：中型行动卡 / 品牌块
    const val XL = 28f     // 对话框
    const val XLPlus = 32f // M3E extra-large-increased：健康检查卡 / 工具卡
    const val XXL = 48f    // M3E extra-extra-large：报表 hero 的非对称大圆角
    const val FULL = 999f  // 胶囊（按钮/导航指示器）
}

fun withAlpha(color: Int, alpha: Float): Int {
    val a = (alpha.coerceIn(0f, 1f) * 255f).toInt()
    return AColor.argb(a, AColor.red(color), AColor.green(color), AColor.blue(color))
}

fun mix(a: Int, b: Int, t: Float): Int {
    val k = t.coerceIn(0f, 1f)
    return AColor.rgb(
        (AColor.red(a) + (AColor.red(b) - AColor.red(a)) * k).toInt(),
        (AColor.green(a) + (AColor.green(b) - AColor.green(a)) * k).toInt(),
        (AColor.blue(a) + (AColor.blue(b) - AColor.blue(a)) * k).toInt()
    )
}

fun hsv(h: Float, s: Float, v: Float): Int =
    AColor.HSVToColor(floatArrayOf(((h % 360f) + 360f) % 360f, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f)))

fun hueOf(color: Int): Float {
    val a = FloatArray(3)
    AColor.colorToHSV(color, a)
    return a[0]
}

// ---------------------------------------------------------------- 亮度 / 色调

private fun relLum(c: Int): Double {
    fun ch(v: Int): Double {
        val s = v / 255.0
        return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * ch(AColor.red(c)) + 0.7152 * ch(AColor.green(c)) + 0.0722 * ch(AColor.blue(c))
}

/** CIE Lab 的 L*（即 M3 的 tone）→ 相对亮度。 */
private fun yOfTone(tone: Float): Double {
    val l = tone.toDouble()
    return if (l > 8.0) ((l + 16.0) / 116.0).pow(3.0) else l / 903.3
}

/** sRGB 通道 → 线性光（IEC 61966-2-1）。 */
private fun srgbToLinear(v: Int): Double {
    val s = v / 255.0
    return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
}

private fun linearToSrgb(v: Double): Int {
    val c = v.coerceIn(0.0, 1.0)
    val s = if (c <= 0.0031308) 12.92 * c else 1.055 * c.pow(1.0 / 2.4) - 0.055
    return (s * 255.0 + 0.5).toInt().coerceIn(0, 255)
}

/**
 * 在线性光里混色。相对亮度本身就是线性光的加权和，所以按亮度比例插值时，
 * 线性光混合能保持目标 tone 的亮度；sRGB 直接混会在中段偏亮偏艳（深色 tone 30 容器尤其明显）。
 */
private fun mixLinear(a: Int, b: Int, t: Float): Int {
    val k = t.coerceIn(0f, 1f).toDouble()
    fun ch(ca: Int, cb: Int): Int =
        linearToSrgb(srgbToLinear(ca) * (1.0 - k) + srgbToLinear(cb) * k)
    return AColor.rgb(
        ch(AColor.red(a), AColor.red(b)),
        ch(AColor.green(a), AColor.green(b)),
        ch(AColor.blue(a), AColor.blue(b))
    )
}

/**
 * 一条色阶（11 档，按亮度升序）。
 * 取色时不做「资源名 ↔ tone」的硬编码猜测，而是把目标 tone 换算成亮度，
 * 在色阶里找到包夹它的两档做插值 —— 这样不管命名怎么变都取得到。
 */
private class Ramp(colors: IntArray) {
    private val cols = colors.sortedBy { relLum(it) }.toIntArray()
    private val lums = DoubleArray(cols.size) { relLum(cols[it]) }

    fun at(tone: Float): Int {
        val target = yOfTone(tone)
        if (target <= lums.first()) return cols.first()
        if (target >= lums.last()) return cols.last()
        for (i in 0 until cols.size - 1) {
            if (target >= lums[i] && target <= lums[i + 1]) {
                val span = lums[i + 1] - lums[i]
                val t = if (span < 1e-7) 0f else ((target - lums[i]) / span).toFloat()
                return mixLinear(cols[i], cols[i + 1], t)
            }
        }
        return cols.last()
    }
}

private fun syntheticRamp(hue: Float, chroma: Float): Ramp {
    val arr = IntArray(17) { i ->
        val tone = i * 100f / 16f
        val v = 0.04f + 0.94f * (tone / 100f).pow(0.92f)
        val s = chroma * (0.35f + 0.65f * (1f - abs(tone - 55f) / 100f))
        hsv(hue, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))
    }
    return Ramp(arr)
}

private class Ramps(
    val a1: Ramp, val a2: Ramp, val a3: Ramp, val n1: Ramp, val n2: Ramp
)

object AppTheme {

    private fun dynamicRamps(ctx: Context): Ramps? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null

        fun ramp(vararg ids: Int): Ramp? {
            val cs = ArrayList<Int>(ids.size)
            for (id in ids) {
                try {
                    cs.add(ctx.getColor(id))
                } catch (e: Exception) {
                }
            }
            return if (cs.size >= 5) Ramp(cs.toIntArray()) else null
        }

        val a1 = ramp(
            android.R.color.system_accent1_0,
            android.R.color.system_accent1_10,
            android.R.color.system_accent1_50,
            android.R.color.system_accent1_100,
            android.R.color.system_accent1_200,
            android.R.color.system_accent1_300,
            android.R.color.system_accent1_400,
            android.R.color.system_accent1_500,
            android.R.color.system_accent1_600,
            android.R.color.system_accent1_700,
            android.R.color.system_accent1_800,
            android.R.color.system_accent1_900,
            android.R.color.system_accent1_1000
        ) ?: return null
        val a2 = ramp(
            android.R.color.system_accent2_0,
            android.R.color.system_accent2_10,
            android.R.color.system_accent2_50,
            android.R.color.system_accent2_100,
            android.R.color.system_accent2_200,
            android.R.color.system_accent2_300,
            android.R.color.system_accent2_400,
            android.R.color.system_accent2_500,
            android.R.color.system_accent2_600,
            android.R.color.system_accent2_700,
            android.R.color.system_accent2_800,
            android.R.color.system_accent2_900,
            android.R.color.system_accent2_1000
        ) ?: return null
        val a3 = ramp(
            android.R.color.system_accent3_0,
            android.R.color.system_accent3_10,
            android.R.color.system_accent3_50,
            android.R.color.system_accent3_100,
            android.R.color.system_accent3_200,
            android.R.color.system_accent3_300,
            android.R.color.system_accent3_400,
            android.R.color.system_accent3_500,
            android.R.color.system_accent3_600,
            android.R.color.system_accent3_700,
            android.R.color.system_accent3_800,
            android.R.color.system_accent3_900,
            android.R.color.system_accent3_1000
        ) ?: return null
        val n1 = ramp(
            android.R.color.system_neutral1_0,
            android.R.color.system_neutral1_10,
            android.R.color.system_neutral1_50,
            android.R.color.system_neutral1_100,
            android.R.color.system_neutral1_200,
            android.R.color.system_neutral1_300,
            android.R.color.system_neutral1_400,
            android.R.color.system_neutral1_500,
            android.R.color.system_neutral1_600,
            android.R.color.system_neutral1_700,
            android.R.color.system_neutral1_800,
            android.R.color.system_neutral1_900,
            android.R.color.system_neutral1_1000
        ) ?: return null
        val n2 = ramp(
            android.R.color.system_neutral2_0,
            android.R.color.system_neutral2_10,
            android.R.color.system_neutral2_50,
            android.R.color.system_neutral2_100,
            android.R.color.system_neutral2_200,
            android.R.color.system_neutral2_300,
            android.R.color.system_neutral2_400,
            android.R.color.system_neutral2_500,
            android.R.color.system_neutral2_600,
            android.R.color.system_neutral2_700,
            android.R.color.system_neutral2_800,
            android.R.color.system_neutral2_900,
            android.R.color.system_neutral2_1000
        ) ?: return null
        return Ramps(a1, a2, a3, n1, n2)
    }

    /**
     * 用预设 seed 合成同一套 M3 色阶。预设只换色相 / 彩度，角色与明度映射完全一致。
     */
    private fun presetRamps(preset: ThemePreset): Ramps = Ramps(
        syntheticRamp(preset.primaryHue, preset.primaryChroma),
        syntheticRamp(preset.secondaryHue, preset.secondaryChroma),
        syntheticRamp(preset.tertiaryHue, preset.tertiaryChroma),
        syntheticRamp(preset.primaryHue, preset.neutralChroma),
        syntheticRamp(preset.primaryHue, preset.neutral2Chroma)
    )

    /**
     * @param themeId 预设 id；仅当 Dynamic Color 关闭 / 不支持时生效
     * @param dynamicEnabled 是否允许使用系统 Dynamic Color（支持时默认 true）
     * @param amoled 深色模式下是否使用 AMOLED 纯黑 surface
     */
    fun of(
        ctx: Context,
        dark: Boolean,
        themeId: String = ThemePreset.DEFAULT.id,
        dynamicEnabled: Boolean = true,
        amoled: Boolean = false
    ): Colors {
        val preset = ThemePreset.of(themeId)
        val sys = if (dynamicEnabled) dynamicRamps(ctx) else null
        val ramps: Ramps = sys ?: presetRamps(preset)
        val a1 = ramps.a1
        val a2 = ramps.a2
        val a3 = ramps.a3
        val n1 = ramps.n1
        val n2 = ramps.n2

        val base = if (!dark) Colors(
            primary = a1.at(40f), onPrimary = a1.at(100f),
            primaryContainer = a1.at(90f), onPrimaryContainer = a1.at(10f),
            secondary = a2.at(40f), onSecondary = a2.at(100f),
            secondaryContainer = a2.at(90f), onSecondaryContainer = a2.at(10f),
            tertiary = a3.at(40f), onTertiary = a3.at(100f),
            tertiaryContainer = a3.at(90f), onTertiaryContainer = a3.at(10f),
            error = 0xFFB3261E.toInt(), onError = 0xFFFFFFFF.toInt(),
            errorContainer = 0xFFF9DEDC.toInt(), onErrorContainer = 0xFF410E0B.toInt(),
            surface = n1.at(98f), onSurface = n1.at(10f),
            surfaceVariant = n2.at(90f), onSurfaceVariant = n2.at(30f),
            surfaceContainerLowest = n1.at(100f), surfaceContainerLow = n1.at(96f),
            surfaceContainer = n1.at(94f), surfaceContainerHigh = n1.at(92f),
            surfaceContainerHighest = n1.at(90f),
            outline = n2.at(50f), outlineVariant = n2.at(80f),
            inverseSurface = n1.at(20f), inverseOnSurface = n1.at(95f),
            dark = false
        ) else Colors(
            primary = a1.at(80f), onPrimary = a1.at(20f),
            primaryContainer = a1.at(30f), onPrimaryContainer = a1.at(90f),
            secondary = a2.at(80f), onSecondary = a2.at(20f),
            secondaryContainer = a2.at(30f), onSecondaryContainer = a2.at(90f),
            tertiary = a3.at(80f), onTertiary = a3.at(20f),
            tertiaryContainer = a3.at(30f), onTertiaryContainer = a3.at(90f),
            error = 0xFFF2B8B5.toInt(), onError = 0xFF601410.toInt(),
            errorContainer = 0xFF8C1D18.toInt(), onErrorContainer = 0xFFF9DEDC.toInt(),
            surface = n1.at(6f), onSurface = n1.at(90f),
            surfaceVariant = n2.at(30f), onSurfaceVariant = n2.at(80f),
            surfaceContainerLowest = n1.at(4f), surfaceContainerLow = n1.at(10f),
            surfaceContainer = n1.at(12f), surfaceContainerHigh = n1.at(17f),
            surfaceContainerHighest = n1.at(22f),
            outline = n2.at(60f), outlineVariant = n2.at(30f),
            inverseSurface = n1.at(90f), inverseOnSurface = n1.at(20f),
            dark = true
        )
        return if (dark && amoled) base.copy(
            surface = AmoledColors.SURFACE,
            surfaceContainerLowest = AmoledColors.CONTAINER_LOWEST,
            surfaceContainerLow = AmoledColors.CONTAINER_LOW,
            surfaceContainer = AmoledColors.CONTAINER,
            surfaceContainerHigh = AmoledColors.CONTAINER_HIGH,
            surfaceContainerHighest = AmoledColors.CONTAINER_HIGHEST
        ) else base
    }
}

// ---------------------------------------------------------------- 分类色

private val CAT_HUE = mapOf(
    "food" to 25f, "transport" to 210f, "shopping" to 330f, "fun" to 275f,
    "home" to 150f, "health" to 45f, "edu" to 240f, "other" to 200f,
    "salary" to 145f, "bonus" to 85f, "invest" to 170f, "other_in" to 300f
)

/**
 * 分类色的前景（图标 / 环形图 / 柱状图）用 tone 40（浅）/ 80（深），
 * 彩度拉到接近 M3 accent 色阶的水平——之前的 0.55/0.42 饱和度偏低，
 * 12 个分类看起来是一堆"灰扑扑"的土色，不像 Material You。
 */
fun categoryColor(ctx: Context, key: String, colors: Colors): Int {
    val h = CAT_HUE[key] ?: 262f
    return if (colors.dark) hsv(h, 0.58f, 0.86f) else hsv(h, 0.70f, 0.55f)
}

/**
 * 分类徽章的底色：M3 的容器色是**不透明**的 tone 90（浅）/ 30（深），
 * 而不是把前景色按 14% 透明度叠上去——后者在深色底上会发灰、发脏。
 */
fun categoryContainer(ctx: Context, key: String, colors: Colors): Int {
    val h = CAT_HUE[key] ?: 262f
    return if (colors.dark) hsv(h, 0.42f, 0.26f) else hsv(h, 0.26f, 0.94f)
}

/**
 * 图表（环形图 / 占比条）用色：比徽章前景**亮一档**（约 tone 60 / 70）。
 * tone 40 的橙在 HSV 里就是棕色，大面积填色会显得发脏；
 * 小面积图标用 40 没问题，图形填充得提亮。
 */
fun categoryColorChart(ctx: Context, key: String, colors: Colors): Int {
    val h = CAT_HUE[key] ?: 262f
    return if (colors.dark) hsv(h, 0.45f, 0.84f) else hsv(h, 0.62f, 0.76f)
}
