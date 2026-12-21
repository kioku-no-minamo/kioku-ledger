package com.kiokunominamo.ledger

import android.content.Context
import android.os.Build
import com.kiokunominamo.design.*

/**
 * 账本侧的 Android 主题适配（3.95 抽到 kioku-design 后只留这层 + 账本自己的分类色）。
 *
 * 颜色数学 / 预设 seed / AMOLED 解析都在共享库 `com.kiokunominamo.design` 的
 * [ThemeResolver]；本文件只负责：
 *  - API 31+ 读取系统 Dynamic Color 的 system_accent* / system_neutral* → 共享 [Ramps]
 *  - 暴露沿用旧签名的 [AppTheme.of] 给页面 / 小组件
 *  - 账本专属的 categoryColor* 固定色
 *
 * 共享库源码在 submodule `shared/`（kioku-design），纯 Kotlin、无 Android import。
 */
object AppTheme {

    /** 从 Android 12+ 系统资源读 Dynamic Color 的 5 条色阶；不支持 / 读取失败返回 null。 */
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
        return ThemeResolver.resolve(dark, preset, sys, amoled)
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
