package com.kiokunominamo.ledger

import java.util.Locale

/**
 * 纯 Sprouts 兼容导出（3.92）：只写 Sprouts 的 19 列，不再混入 Entry ID / Base amount /
 * Base currency 等 Minamo 私有列；扩展名 `.csv`，实际仍是 Sprouts 自己的方言：
 * UTF-16LE + BOM、Tab 分隔、金额带货币符号、退款 = 正数 Expense、折扣 = Transfer + Discount。
 *
 * 这不是无损备份：拆分类 / 多腿凭证、notInBudget、逐腿标签 / 维度等 Sprouts 模型
 * 表达不了的信息会按既有约定退化；需要无损请用 Minamo CSV 包。
 */
object SproutsExport {

    val HEADER = arrayOf(
        "Type", "Currency", "Amount", "Currency rate (Relative standard currency)",
        "Project", "Category", "Parent Category", "Account", "Payment account",
        "Account receivable", "Merchant", "Address", "Date time", "Tags", "Author",
        "Note", "Image 1", "Image 2", "Image 3"
    )

    fun write(rows: List<VoucherRow>, currencySymbol: String, currencyCode: String): ByteArray {
        val sb = StringBuilder()
        sb.append(HEADER.joinToString("\t")).append('\n')
        for (r in rows.sortedWith(compareBy({ it.date }, { it.entryId }))) {
            val foreign = r.currency.isNotEmpty() && !r.currency.equals(currencyCode, ignoreCase = true)
            val code = if (foreign) r.currency else currencyCode
            val sign = if (r.amountMinor < 0) "-" else ""
            val amount = sign + (if (foreign) Currencies.symbol(code) else currencySymbol) +
                String.format(Locale.US, "%.2f", Math.abs(r.amountMinor) / 100.0)
            val rate = if (foreign) {
                String.format(Locale.US, "%.4f", r.rateMicro / 1_000_000.0)
            } else "1.0000"
            val cells = arrayOf(
                r.type.replaceFirstChar { it.uppercase() }, code, amount, rate,
                r.project, r.category, "",
                r.account, r.payAccount, r.receivable,
                r.merchant, "",
                r.date + " " + r.time.ifEmpty { "00:00" },
                r.tags.joinToString(Vouchers.TAG_SEP), "",
                r.note, "", "", ""
            )
            sb.append(cells.joinToString("\t") { esc(it) }).append('\n')
        }
        val body = sb.toString().toByteArray(Charsets.UTF_16LE)
        val out = ByteArray(body.size + 2)
        out[0] = 0xFF.toByte(); out[1] = 0xFE.toByte()
        System.arraycopy(body, 0, out, 2, body.size)
        return out
    }

    private fun esc(v: String): String =
        if (v.any { it == '\t' || it == '\n' || it == '\r' || it == '"' }) {
            "\"" + v.replace("\"", "\"\"") + "\""
        } else v
}
