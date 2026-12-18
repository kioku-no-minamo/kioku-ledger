package com.kiokunominamo.ledger

import java.util.Locale

/**
 * 一个币种：ISO 代码 + 显示符号 + 小数位。
 *
 * **只从这个固定清单里选**，不接受用户自定义符号：符号一旦能乱填，CSV 导出、
 * Sprouts 的 `Currency` 列、账户余额都会出现认不出来的值，后面全是补丁。
 */
data class Currency(val iso: String, val symbol: String, val decimals: Int)

object Currencies {

    /**
     * 支持的币种清单。JPY / KRW 是 0 位小数（内部仍然按「分」存，显示时才取舍）。
     *
     * JPY 的符号用 `JP¥` 而不是 `¥`：跟 CNY 的 `¥` 撞在一起时，一眼分不出是哪国的钱。
     */
    val ALL = listOf(
        Currency("CNY", "¥", 2),
        Currency("USD", "$", 2),
        Currency("JPY", "JP¥", 0),
        Currency("EUR", "€", 2),
        Currency("GBP", "£", 2),
        Currency("HKD", "HK$", 2),
        Currency("SGD", "S$", 2),
        Currency("TWD", "NT$", 2),
        Currency("KRW", "₩", 0)
    )

    /** 认不出来的 ISO 一律按本位币处理，不抛错（老包/手改文件都可能有脏值）。 */
    fun of(iso: String): Currency =
        ALL.firstOrNull { it.iso.equals(iso.trim(), ignoreCase = true) } ?: ALL[0]

    fun symbol(iso: String): String = of(iso).symbol

    /**
     * 符号 → ISO；认不出来返回 null。
     *
     * `JP¥ / HK$ / S$ / NT$` 是多字符符号，别拿首字符去猜：JP¥ 与 ¥ 只差一个前缀，
     * 认错了就是把日元记成人民币。
     */
    fun isoOfSymbol(symbol: String): String? =
        ALL.firstOrNull { it.symbol == symbol.trim() }?.iso

    fun decimals(iso: String): Int = of(iso).decimals

    /** 清单里的顺序下标，给单选列表用。 */
    fun indexOf(iso: String): Int = ALL.indexOfFirst { it.iso.equals(iso, ignoreCase = true) }

    /**
     * 按币种格式化金额（小数位跟随币种）。
     *
     * locale 必须由调用方给：这个文件要能在**纯逻辑测试**里编译（不能依赖 L），
     * UI 侧统一传 `L.moneyLocale()`。
     */
    fun format(minor: Long, iso: String, locale: Locale): String =
        Money.format(minor, symbol(iso), locale, decimals(iso))
}
