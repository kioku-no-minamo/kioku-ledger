package com.kiokunominamo.ledger

import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.NumberFormat
import java.util.Locale

/**
 * 金额格式化：**唯一的显示出口**，按 locale 决定小数分隔符、千分位、符号位置。
 *
 * 之前是 `DecimalFormat("#,##0.00")`：分隔符其实跟着默认 locale 变，符号却写死前置，
 * 于是德语设备上会出现「¥1.957,53」这种既不像中文也不像德语的混搭。
 *
 * 这里用 JDK 的货币格式化器拿**位置/间距/分组规则**，只把自己的符号与 2 位小数换进去
 * （我们永远按「分」存，不能跟随 JPY 之类 0 位小数的 locale）。
 *
 * 放在独立文件里、不依赖 Android，是为了让 `tools/LedgerTest.kt` 能在 JVM 上直接断言
 * 多语言输出。
 */
object Money {

    /**
     * [decimals] 是这个币种的显示小数位：JPY / KRW 是 0 位。
     *
     * 内部一律按「分」（1/100）存，所以 JPY 的 1234 分显示成 `JP¥12`；
     * 这一点是有意的——同一套整数存储，显示层才管小数位。
     */
    fun format(minor: Long, symbol: String, locale: Locale, decimals: Int = 2): String {
        val nf = NumberFormat.getCurrencyInstance(locale) as DecimalFormat
        nf.decimalFormatSymbols = nf.decimalFormatSymbols.apply { currencySymbol = symbol }
        nf.minimumFractionDigits = decimals
        nf.maximumFractionDigits = decimals
        return nf.format(BigDecimal.valueOf(minor).movePointLeft(2))
    }

    /** 不带符号的数字部分，用于「+ −」之外需要纯数字的地方（如预算进度）。 */
    fun number(minor: Long, locale: Locale): String {
        val nf = NumberFormat.getNumberInstance(locale) as DecimalFormat
        nf.minimumFractionDigits = 2
        nf.maximumFractionDigits = 2
        return nf.format(BigDecimal.valueOf(minor).movePointLeft(2))
    }
}
