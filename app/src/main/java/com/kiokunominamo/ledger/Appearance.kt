package com.kiokunominamo.ledger

/**
 * 外观设置（3.94）的纯逻辑部分：偏好值解析 / 主题预设 / 颜色模式 / AMOLED 规则。
 *
 * 这里不依赖 Android，`tools/test_ledger.ps1` 直接覆盖；真正生成 Material 色阶、
 * 读取系统 Dynamic Color 和持久化在 Palette.kt / Store.kt。
 *
 * 约定：
 * - **主题预设只换 seed（色相与彩度）**，明度映射 / 角色结构 / 对比度全部沿用同一套；
 * - **Dynamic Color 是取色来源**：支持（Android 12+）且开启时用系统壁纸色阶；关掉或
 *   不支持时退回所选预设；
 * - **Color Mode** 跟随系统（默认）/ 强制浅色 / 强制深色；
 * - **AMOLED Dark Mode** 默认关闭，只在深色模式下把 surface 容器压成纯黑 / 近黑。
 */

enum class ColorMode(val key: String, val labelKey: String) {
    SYSTEM("system", "theme_mode_system"),
    LIGHT("light", "theme_mode_light"),
    DARK("dark", "theme_mode_dark");

    companion object {
        fun of(key: String?): ColorMode = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

/**
 * 几套可选的 seed 配色。每个预设给 origin 三个色相种子（primary / secondary / tertiary）
 * 和彩度；neutral 用 primary 的色相低彩度合成，保持同一套 tonal 结构不变。
 */
enum class ThemePreset(
    val id: String,
    val nameKey: String,
    val primaryHue: Float,
    val secondaryHue: Float,
    val tertiaryHue: Float,
    val primaryChroma: Float = 0.55f,
    val secondaryChroma: Float = 0.28f,
    val tertiaryChroma: Float = 0.42f,
    val neutralChroma: Float = 0.06f,
    val neutral2Chroma: Float = 0.12f
) {
    KIOKU("kioku", "theme_preset_kioku", 262f, 274f, 358f),
    SAKURA("sakura", "theme_preset_sakura", 340f, 350f, 30f),
    MATCHA("matcha", "theme_preset_matcha", 138f, 154f, 86f),
    OCEAN("ocean", "theme_preset_ocean", 205f, 220f, 164f),
    AMBER("amber", "theme_preset_amber", 34f, 52f, 176f),
    LAVENDER("lavender", "theme_preset_lavender", 288f, 304f, 222f),
    GRAPHITE(
        "graphite", "theme_preset_graphite", 250f, 258f, 212f,
        primaryChroma = 0.18f, secondaryChroma = 0.10f, tertiaryChroma = 0.16f,
        neutralChroma = 0.025f, neutral2Chroma = 0.05f
    );

    companion object {
        val DEFAULT = KIOKU
        fun of(id: String?): ThemePreset = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

object AppearanceRules {
    const val KEY_THEME = "theme_preset"
    const val KEY_DYNAMIC = "dynamic_color"
    const val KEY_COLOR_MODE = "color_mode"
    const val KEY_AMOLED = "amoled_dark"

    /** Dynamic Color 需要 Android 12（API 31）的 system_accent / system_neutral 资源。 */
    fun dynamicActive(supported: Boolean, pref: Boolean): Boolean = supported && pref

    fun darkFor(mode: ColorMode, systemDark: Boolean): Boolean = when (mode) {
        ColorMode.SYSTEM -> systemDark
        ColorMode.LIGHT -> false
        ColorMode.DARK -> true
    }

    fun amoledFor(dark: Boolean, pref: Boolean): Boolean = dark && pref
}

/**
 * AMOLED 深色模式的 surface 覆盖值：主背景 / 最低层纯黑，其余容器只保留很轻的层级差，
 * 避免「全黑一锅端」导致卡片 / 行 / 托盘分不清。on* 前景仍沿用原色阶。
 */
object AmoledColors {
    const val SURFACE = 0xFF000000.toInt()
    const val CONTAINER_LOWEST = 0xFF000000.toInt()
    const val CONTAINER_LOW = 0xFF080808.toInt()
    const val CONTAINER = 0xFF0D0D0D.toInt()
    const val CONTAINER_HIGH = 0xFF151515.toInt()
    const val CONTAINER_HIGHEST = 0xFF1D1D1D.toInt()
}
