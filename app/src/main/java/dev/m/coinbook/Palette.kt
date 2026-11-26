package dev.m.coinbook

import android.content.Context
import android.graphics.Color as AColor
import android.os.Build

/** Material You 风格的运行时色板（用种子色相推导全部色调）。 */
data class Colors(
    val primary: Int, val onPrimary: Int,
    val primaryContainer: Int, val onPrimaryContainer: Int,
    val secondaryContainer: Int, val onSecondaryContainer: Int,
    val tertiary: Int, val onTertiary: Int,
    val tertiaryContainer: Int, val onTertiaryContainer: Int,
    val surface: Int, val onSurface: Int,
    val surfaceLow: Int, val surfaceContainer: Int, val surfaceHigh: Int,
    val onSurfaceVariant: Int, val outline: Int, val outlineVariant: Int,
    val error: Int, val errorContainer: Int, val onErrorContainer: Int,
    val dark: Boolean
)

fun hsv(h: Float, s: Float, v: Float): Int =
    AColor.HSVToColor(floatArrayOf(((h % 360f) + 360f) % 360f, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f)))

fun hueOf(color: Int): Float {
    val a = FloatArray(3)
    AColor.colorToHSV(color, a)
    return a[0]
}

fun withAlpha(color: Int, alpha: Float): Int {
    val a = (alpha.coerceIn(0f, 1f) * 255f).toInt()
    return AColor.argb(a, AColor.red(color), AColor.green(color), AColor.blue(color))
}

object AppTheme {

    /** 优先取系统动态取色（Android 12+），否则用默认紫色种子。 */
    private fun seedHue(ctx: Context): Float {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                val col = ctx.getColor(android.R.color.system_accent1_200)
                val a = FloatArray(3)
                AColor.colorToHSV(col, a)
                if (a[1] > 0.06f) return a[0]
            } catch (_: Throwable) {
            }
        }
        return 262f
    }

    fun of(ctx: Context, dark: Boolean): Colors {
        val h = seedHue(ctx)
        return if (!dark) Colors(
            primary = hsv(h, 0.55f, 0.50f),
            onPrimary = 0xFFFFFFFF.toInt(),
            primaryContainer = hsv(h, 0.42f, 0.93f),
            onPrimaryContainer = hsv(h, 0.62f, 0.24f),
            secondaryContainer = hsv(h, 0.26f, 0.92f),
            onSecondaryContainer = hsv(h, 0.52f, 0.24f),
            tertiary = hsv(h + 128f, 0.48f, 0.40f),
            onTertiary = 0xFFFFFFFF.toInt(),
            tertiaryContainer = hsv(h + 128f, 0.30f, 0.93f),
            onTertiaryContainer = hsv(h + 128f, 0.55f, 0.22f),
            surface = hsv(h, 0.045f, 0.988f),
            onSurface = hsv(h, 0.16f, 0.11f),
            surfaceLow = hsv(h, 0.05f, 0.968f),
            surfaceContainer = hsv(h, 0.065f, 0.946f),
            surfaceHigh = hsv(h, 0.075f, 0.912f),
            onSurfaceVariant = hsv(h, 0.09f, 0.40f),
            outline = hsv(h, 0.07f, 0.60f),
            outlineVariant = hsv(h, 0.08f, 0.86f),
            error = 0xFFB3261E.toInt(),
            errorContainer = 0xFFF9DEDC.toInt(),
            onErrorContainer = 0xFF410E0B.toInt(),
            dark = false
        ) else Colors(
            primary = hsv(h, 0.42f, 0.82f),
            onPrimary = hsv(h, 0.70f, 0.16f),
            primaryContainer = hsv(h, 0.40f, 0.34f),
            onPrimaryContainer = hsv(h, 0.32f, 0.93f),
            secondaryContainer = hsv(h, 0.22f, 0.28f),
            onSecondaryContainer = hsv(h, 0.24f, 0.92f),
            tertiary = hsv(h + 128f, 0.40f, 0.78f),
            onTertiary = hsv(h + 128f, 0.80f, 0.14f),
            tertiaryContainer = hsv(h + 128f, 0.35f, 0.26f),
            onTertiaryContainer = hsv(h + 128f, 0.28f, 0.90f),
            surface = hsv(h, 0.12f, 0.072f),
            onSurface = hsv(h, 0.05f, 0.93f),
            surfaceLow = hsv(h, 0.11f, 0.118f),
            surfaceContainer = hsv(h, 0.10f, 0.155f),
            surfaceHigh = hsv(h, 0.09f, 0.195f),
            onSurfaceVariant = hsv(h, 0.06f, 0.74f),
            outline = hsv(h, 0.06f, 0.55f),
            outlineVariant = hsv(h, 0.07f, 0.30f),
            error = 0xFFF2B8B5.toInt(),
            errorContainer = 0xFF8C1D18.toInt(),
            onErrorContainer = 0xFFF9DEDC.toInt(),
            dark = true
        )
    }
}

/** 每个分类固定一个色相，保证同一分类颜色稳定。 */
private val CAT_HUE = mapOf(
    "food" to 18f, "transport" to 200f, "shopping" to 320f, "fun" to 268f,
    "home" to 145f, "health" to 45f, "edu" to 235f, "other" to 0f,
    "salary" to 128f, "bonus" to 88f, "invest" to 170f, "other_in" to 300f
)

fun categoryColor(ctx: Context, key: String, colors: Colors): Int {
    val h = CAT_HUE[key] ?: 262f
    return if (colors.dark) hsv(h, 0.45f, 0.78f) else hsv(h, 0.52f, 0.62f)
}
