package com.kiokunominamo.ledger

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * 中国法定节假日与调休上班日（依据 国办发明电〔2025〕7 号，2026 年安排）。
 *
 * 「按工作日」的周期规则用它判断某天算不算上班日：跳过周末与法定节假日，
 * 但**调休上班日**（周末但要求上班）算工作日。
 *
 * 只内置了 2026 年：放假安排每年 11 月前后由国务院办公厅发布，跨年后需要更新这张表；
 * 没有数据的年份退化为「周一至周五」，不会算错也不会崩溃。
 */
object Holidays {

    /** 放假日期（含调休放假的周末）。 */
    val days2026: Set<LocalDate> = buildSet {
        // 元旦：1/1–1/3
        add(LocalDate.of(2026, 1, 1)); add(LocalDate.of(2026, 1, 2)); add(LocalDate.of(2026, 1, 3))
        // 春节：2/15–2/23
        for (d in 15..23) add(LocalDate.of(2026, 2, d))
        // 清明：4/4–4/6
        add(LocalDate.of(2026, 4, 4)); add(LocalDate.of(2026, 4, 5)); add(LocalDate.of(2026, 4, 6))
        // 劳动节：5/1–5/5
        for (d in 1..5) add(LocalDate.of(2026, 5, d))
        // 端午：6/19–6/21
        add(LocalDate.of(2026, 6, 19)); add(LocalDate.of(2026, 6, 20)); add(LocalDate.of(2026, 6, 21))
        // 中秋：9/25–9/27
        add(LocalDate.of(2026, 9, 25)); add(LocalDate.of(2026, 9, 26)); add(LocalDate.of(2026, 9, 27))
        // 国庆：10/1–10/7
        for (d in 1..7) add(LocalDate.of(2026, 10, d))
    }

    /** 调休上班日（周末但要上班）。 */
    val makeup2026: Set<LocalDate> = setOf(
        LocalDate.of(2026, 1, 4),    // 周日上班
        LocalDate.of(2026, 2, 14),   // 周六上班
        LocalDate.of(2026, 2, 28),   // 周六上班
        LocalDate.of(2026, 5, 9),    // 周六上班
        LocalDate.of(2026, 9, 20),   // 周日上班
        LocalDate.of(2026, 10, 10)   // 周六上班
    )

    private fun holidaySet(year: Int): Set<LocalDate> = if (year == 2026) days2026 else emptySet()

    private fun makeupSet(year: Int): Set<LocalDate> = if (year == 2026) makeup2026 else emptySet()

    /** 是否法定节假日（含调休放假的周末）。 */
    fun isHoliday(d: LocalDate): Boolean = d in holidaySet(d.year)

    /** 是否调休上班日。 */
    fun isMakeupWorkday(d: LocalDate): Boolean = d in makeupSet(d.year)

    /** 是否工作日：调休上班日算；法定节假日不算；其余按周一至周五。 */
    fun isWorkday(d: LocalDate): Boolean = when {
        isMakeupWorkday(d) -> true
        isHoliday(d) -> false
        else -> d.dayOfWeek != DayOfWeek.SATURDAY && d.dayOfWeek != DayOfWeek.SUNDAY
    }

    /** 从 d 起（含）往后第一个工作日。 */
    fun nextWorkday(d: LocalDate): LocalDate {
        var x = d
        var guard = 0
        while (!isWorkday(x) && guard++ < 400) x = x.plusDays(1)
        return x
    }
}
