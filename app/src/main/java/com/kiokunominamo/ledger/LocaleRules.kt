package com.kiokunominamo.ledger

/**
 * 界面语言的纯逻辑：显式偏好优先；跟随系统时支持中文 / English / 日本語 / Español。
 * 拉丁语是应用内彩蛋，不随系统语言启用。Android 的 `Locale.getDefault()` 包装在调用方。
 */
internal fun resolveLanguage(pref: String?, systemLanguage: String): String {
    if (!pref.isNullOrEmpty()) return pref
    return when {
        systemLanguage.startsWith("zh") -> "zh"
        systemLanguage == "ja" -> "ja"
        systemLanguage.startsWith("es") -> "es"
        else -> "en"
    }
}
