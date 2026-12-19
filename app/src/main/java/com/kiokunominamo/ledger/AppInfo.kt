package com.kiokunominamo.ledger

import android.content.Context

object AppInfo {
    /** 兜底版本号；真实值从 AndroidManifest 读取，避免两处写死不一致。 */
    val FALLBACK_VERSION = "3.72"

    fun versionName(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: FALLBACK_VERSION
    } catch (e: Exception) {
        FALLBACK_VERSION
    }

    const val AUTHOR = "kioku-no-minamo"
}
