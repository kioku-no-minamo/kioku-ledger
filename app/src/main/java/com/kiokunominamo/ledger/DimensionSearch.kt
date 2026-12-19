package com.kiokunominamo.ledger

import android.content.Context
import android.content.res.AssetManager

/**
 * Android 侧的读音表加载器：只在第一次打开维度选择器时读 assets 下的两个 TSV，
 * 之后复用同一个 [DimSearchEngine]（表约 200KB raw，解析一次即可）。
 */
object DimensionSearch {
    @Volatile private var engine: DimSearchEngine? = null

    fun engine(ctx: Context): DimSearchEngine {
        engine?.let { return it }
        synchronized(this) {
            engine?.let { return it }
            val assets = ctx.applicationContext.assets
            // 注意：放在 assets 根目录。aapt2 (Windows) 会把 -A 子目录写成
            // assets/readings\zh.tsv 这样的反斜杠 entry，AssetManager 打不开。
            val zh = readAsset(assets, "dim_zh.tsv")
            val ja = readAsset(assets, "dim_ja.tsv")
            val e = DimSearchEngine(ReadingTables.parse(zh, ja))
            engine = e
            return e
        }
    }

    private fun readAsset(assets: AssetManager, path: String): String =
        try {
            assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: Exception) {
            // 读音表缺失时仍可退化为原文搜索（不崩溃）。
            ""
        }
}
