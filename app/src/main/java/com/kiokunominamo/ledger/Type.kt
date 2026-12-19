package com.kiokunominamo.ledger

/**
 * M3 的 15 个排版角色。字段：字号 / 行高 / 是否 Medium(500) / 字距（sp）。
 *
 * 历史遗留：旧代码里散落了 21 种字号（9/11.5/12.5/13.5/14.5/15.5…）。
 * `snap()` 把它们吸附到最近的 role，从而一次性收敛，不必逐个改调用点。
 */
enum class TypeRole(val size: Float, val line: Float, val medium: Boolean, val letter: Float) {
    DisplayLarge(57f, 64f, false, -0.25f),
    DisplayMedium(45f, 52f, false, 0f),
    DisplaySmall(36f, 44f, false, 0f),
    HeadlineLarge(32f, 40f, false, 0f),
    HeadlineMedium(28f, 36f, false, 0f),
    HeadlineSmall(24f, 32f, false, 0f),
    TitleLarge(22f, 28f, false, 0f),
    TitleMedium(16f, 24f, true, 0.15f),
    TitleSmall(14f, 20f, true, 0.1f),
    BodyLarge(16f, 24f, false, 0.5f),
    BodyMedium(14f, 20f, false, 0.25f),
    BodySmall(12f, 16f, false, 0.4f),
    LabelLarge(14f, 20f, true, 0.1f),
    LabelMedium(12f, 16f, true, 0.5f),
    LabelSmall(11f, 16f, true, 0.5f);

    /**
     * M3 Expressive 的 emphasized 字重（3.57 起 `heavy = true` 走这个规则，而不是一律 700）。
     *
     * 因为 `txt()` 历史上接收的是 Float 字号（`snap()` 会把 14sp 的 LabelLarge 吸成
     * BodyMedium、16sp 的 TitleMedium 吸成 BodyLarge，丢掉角色 identity），这里按
     * 字号阈值判断：**≥22sp（Display / Headline / TitleLarge）→ 500**；
     * **<22sp（TitleMedium / TitleSmall / Label* / 强调数字）→ 700**。
     * Body 的 emphasized（500）用 `medium = true` 表达（M3E 的 body emphasized 正好是 500）。
     *
     * 参考 M3E emphasized roles；本地字体只有 400 / 500 / 700 三档。
     */
    fun emphasizedWeight(): Int = if (size >= 22f) 500 else 700

    companion object {
        fun snap(sizeSp: Float): TypeRole = when {
            sizeSp < 11.25f -> LabelSmall      // 9, 11
            sizeSp < 13.2f -> BodySmall        // 11.5, 12, 12.5, 13
            sizeSp < 15.2f -> BodyMedium       // 13.5, 14, 14.5, 15
            sizeSp < 17f -> BodyLarge          // 15.5, 16
            sizeSp < 23f -> TitleLarge         // 18, 19, 20, 21, 22
            sizeSp < 26f -> HeadlineSmall      // 25
            sizeSp < 30f -> HeadlineMedium     // 28
            sizeSp < 34f -> HeadlineLarge      // 32, 33
            else -> DisplaySmall               // 36+
        }
    }
}
