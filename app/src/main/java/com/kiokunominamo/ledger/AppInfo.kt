package com.kiokunominamo.ledger

import android.content.Context

object AppInfo {
    /** 兜底版本号；真实值从 AndroidManifest 读取，避免两处写死不一致。 */
    val FALLBACK_VERSION = "3.91"

    fun versionName(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: FALLBACK_VERSION
    } catch (e: Exception) {
        FALLBACK_VERSION
    }

    const val AUTHOR = "kioku-no-minamo"
    /** 品牌日文署名；About 用专用 Mincho 子集（5 字）渲染，见 tools/subset_minamo_mincho.py。 */
    const val BRAND_JP = "記憶の水面"
}
