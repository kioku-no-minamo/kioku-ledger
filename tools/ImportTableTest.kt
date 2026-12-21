package com.kiokunominamo.ledger

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * ImportTable.kt 的纯 JVM 断言：不需要 Gradle / Android，用 `tools/table_parser_test.ps1` 编译执行。
 *
 * - 合成 fixture 覆盖编码、RFC 4180、多行备注、日期样式、rich text、跳列/跳行等边界；
 * - 真实样本只从 %TEMP%\minamo-import-samples 读取，缺文件就跳过；绝不把原始样本复制进仓库。
 */
private var passed = 0
private var failed = 0

private fun section(title: String) {
    println("\n== $title ==")
}

private fun ok(name: String, condition: Boolean, detail: String = "") {
    if (condition) {
        passed++
        println("  PASS  $name")
    } else {
        failed++
        println("  FAIL  $name  $detail")
    }
}

private fun eq(name: String, actual: Any?, expected: Any?) {
    ok(name, actual == expected, "expected=<$expected> actual=<$actual>")
}

private val SPROUTS_HEADER = listOf(
    "Type", "Currency", "Amount", "Currency rate (Relative standard currency)", "Project", "Category",
    "Parent Category", "Account", "Payment account", "Account receivable", "Merchant", "Address",
    "Date time", "Tags", "Author", "Note", "Image 1", "Image 2", "Image 3"
)

private val ALIPAY_HEADER = listOf(
    "交易时间", "交易分类", "交易对方", "对方账号", "商品说明", "收/支", "金额", "收/付款方式",
    "交易状态", "交易订单号", "商家订单号", "备注", ""
)

private val WECHAT_HEADER = listOf(
    "交易时间", "交易类型", "交易对方", "商品", "收/支", "金额(元)", "支付方式", "当前状态",
    "交易单号", "商户单号", "备注"
)

private fun concat(vararg parts: ByteArray): ByteArray {
    val out = ByteArray(parts.sumOf { it.size })
    var at = 0
    for (part in parts) {
        System.arraycopy(part, 0, out, at, part.size)
        at += part.size
    }
    return out
}

private fun utf8Bom(text: String): ByteArray =
    concat(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()), text.toByteArray(Charsets.UTF_8))

private fun utf16leBom(text: String): ByteArray =
    concat(byteArrayOf(0xFF.toByte(), 0xFE.toByte()), text.toByteArray(Charsets.UTF_16LE))

private fun utf16beBom(text: String): ByteArray =
    concat(byteArrayOf(0xFE.toByte(), 0xFF.toByte()), text.toByteArray(Charsets.UTF_16BE))

/** CSV 引号字段（测试里自己拼样本用）。 */
private fun q(value: String): String = "\"" + value.replace("\"", "\"\"") + "\""

private fun zipOf(vararg entries: Pair<String, String>): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        for ((name, text) in entries) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(text.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }
    return out.toByteArray()
}

// ------------------------------------------------------------------ decode

private fun testDecode() {
    section("decode：UTF-16 BOM / UTF-8 BOM / UTF-8 / GB18030")
    val sample = "Type\t金额\n交易时间,备注"
    eq("空字节 → 空串", ImportTableReader.decode(ByteArray(0)), "")
    eq("UTF-16LE BOM", ImportTableReader.decode(utf16leBom(sample)), sample)
    eq("UTF-16BE BOM", ImportTableReader.decode(utf16beBom(sample)), sample)
    eq("UTF-8 BOM", ImportTableReader.decode(utf8Bom(sample)), sample)
    eq("无 BOM 的 UTF-8", ImportTableReader.decode(sample.toByteArray(Charsets.UTF_8)), sample)
    val gbText = "交易时间,交易分类,交易对方,余额宝,收/支,工商银行储蓄卡"
    eq("无 BOM 的 GB18030 回退", ImportTableReader.decode(gbText.toByteArray(Charset.forName("GB18030"))), gbText)
    eq("纯 ASCII", ImportTableReader.decode("a,b\n1,2".toByteArray(Charsets.US_ASCII)), "a,b\n1,2")
    ok(
        "返回值不带 U+FEFF",
        !ImportTableReader.decode(utf8Bom("x")).startsWith("\uFEFF") &&
            !ImportTableReader.decode(utf16leBom("x")).startsWith("\uFEFF") &&
            !ImportTableReader.decode(utf16beBom("x")).startsWith("\uFEFF")
    )
    eq("只有 UTF-16LE BOM → 空串", ImportTableReader.decode(byteArrayOf(0xFF.toByte(), 0xFE.toByte())), "")
}

// ------------------------------------------------------------------ parseDelimited

private fun testParseDelimited() {
    section("parseDelimited：RFC 4180")
    eq(
        "LF 基础",
        ImportTableReader.parseDelimited("a,b,c\n1,2,3\n", ','),
        listOf(listOf("a", "b", "c"), listOf("1", "2", "3"))
    )
    eq(
        "CRLF",
        ImportTableReader.parseDelimited("a,b\r\n1,2\r\n", ','),
        listOf(listOf("a", "b"), listOf("1", "2"))
    )
    eq(
        "CR",
        ImportTableReader.parseDelimited("a,b\r1,2\r", ','),
        listOf(listOf("a", "b"), listOf("1", "2"))
    )
    eq(
        "混合换行，最后一行没有换行",
        ImportTableReader.parseDelimited("a,b\r\n1,2\n3,4\r5,6", ','),
        listOf(listOf("a", "b"), listOf("1", "2"), listOf("3", "4"), listOf("5", "6"))
    )
    eq(
        "引号字段里的分隔符",
        ImportTableReader.parseDelimited("a,\"b,c\",d", ','),
        listOf(listOf("a", "b,c", "d"))
    )
    val hard = "id,text,amount\r\n1,\"hello, \"\"world\"\"\r\nsecond line\",\"-¥1,234\"\r\n2,plain,0\r\n"
    eq(
        "引号内逗号 / CRLF / 双引号转义（且保留字段内 CRLF）",
        ImportTableReader.parseDelimited(hard, ','),
        listOf(
            listOf("id", "text", "amount"),
            listOf("1", "hello, \"world\"\r\nsecond line", "-¥1,234"),
            listOf("2", "plain", "0")
        )
    )
    eq(
        "空字段与末尾分隔符",
        ImportTableReader.parseDelimited("a,,c,\n", ','),
        listOf(listOf("a", "", "c", ""))
    )
    eq("只有分隔符", ImportTableReader.parseDelimited(",", ','), listOf(listOf("", "")))
    eq("末尾空行忽略", ImportTableReader.parseDelimited("a,b\n1,2\n\n\n", ',').size, 2)
    eq("全是空行 → 空表", ImportTableReader.parseDelimited("\n\n", ','), emptyList<List<String>>())
    eq("空文本 → 空表", ImportTableReader.parseDelimited("", ','), emptyList<List<String>>())
    eq(
        "中间空行保留成 [\"\"]",
        ImportTableReader.parseDelimited("a,b\n\n1,2\n", ','),
        listOf(listOf("a", "b"), listOf(""), listOf("1", "2"))
    )
    eq(
        "引号空字段是真实记录，不当作末尾空行",
        ImportTableReader.parseDelimited("\"\"\n\n", ','),
        listOf(listOf(""))
    )
    eq("字段不 trim", ImportTableReader.parseDelimited(" a , b \n", ','), listOf(listOf(" a ", " b ")))
    eq(
        "引号内前后空格保留",
        ImportTableReader.parseDelimited("\" a \",\"\"\n", ','),
        listOf(listOf(" a ", ""))
    )
    eq(
        "Tab 分隔 + 引号内 Tab / 换行",
        ImportTableReader.parseDelimited("a\t\"x\ty\nz\"\t\"q\"\"r\"\n", '\t'),
        listOf(listOf("a", "x\ty\nz", "q\"r"))
    )
    eq(
        "未闭合引号宽容到 EOF",
        ImportTableReader.parseDelimited("a,\"b,c\n", ','),
        listOf(listOf("a", "b,c\n"))
    )
    eq(
        "字段中间的字面引号原样保留",
        ImportTableReader.parseDelimited("a\"b,c", ','),
        listOf(listOf("a\"b", "c"))
    )
    eq(
        "开头的 BOM 被忽略",
        ImportTableReader.parseDelimited("\uFEFFa,b\n", ','),
        listOf(listOf("a", "b"))
    )
    eq(
        "三列全空引号记录",
        ImportTableReader.parseDelimited("\"\",\"\",\"\"\n", ','),
        listOf(listOf("", "", ""))
    )
    eq(
        "单列引号内换行",
        ImportTableReader.parseDelimited("\"x\ny\"\n", ','),
        listOf(listOf("x\ny"))
    )
}

// ------------------------------------------------------------------ 合成 CSV

private fun testSproutsSynthetic() {
    section("readSproutsCsv（合成：UTF-16LE BOM / Tab / 多行备注 / 补列）")
    val note = "备注 \"引号\"\n第二行"
    val row1 = listOf(
        "Expense", "CNY", "-¥12.30", "1.0000", "", "餐饮", "", "Cash", "", "",
        "咖啡店", "", "2026-01-02 03:04", "", "", q(note)
    ).joinToString("\t")
    val row2 = listOf(
        "Expense", "CNY", "-¥1,234", "1.0000", "", "购物", "", "Card", "", "",
        "Store", "", "2026-01-03 04:05", "", "", "note two", "", "", "", "EXTRA"
    ).joinToString("\t")
    val row3 = listOf(
        "Income", "CNY", "+¥88.00", "1.0000", "", "工资", "", "Bank", "", "",
        "", "", "2026-01-04 05:06", "tag1,tag2", "", "note three", "", "", ""
    ).joinToString("\t")
    val text = SPROUTS_HEADER.joinToString("\t") + "\n" + row1 + "\n" + row2 + "\n" + row3 + "\n"
    val t = ImportTableReader.readSproutsCsv(utf16leBom(text))

    eq("header 19 列且原样", t.header, SPROUTS_HEADER)
    eq("preamble 为空", t.preamble, emptyList<String>())
    eq("rows = 3（多行备注没有多出行）", t.rows.size, 3)
    eq("row0 补到 19 列", t.rows[0].size, 19)
    eq("引号 / 换行备注完整还原", t.rows[0][15], note)
    eq("row0 前面列没被多行备注顶歪", t.rows[0].subList(0, 15), listOf(
        "Expense", "CNY", "-¥12.30", "1.0000", "", "餐饮", "", "Cash", "", "",
        "咖啡店", "", "2026-01-02 03:04", "", ""
    ))
    eq("row0 尾部补 3 个空串", t.rows[0].subList(16, 19), listOf("", "", ""))
    eq("row1 多余列保留（20 列）", t.rows[1].size, 20)
    eq("row1 多余列内容", t.rows[1][19], "EXTRA")
    eq("row1 金额里的千分位逗号原样", t.rows[1][2], "-¥1,234")
    eq("row1 日期原样（分钟精度）", t.rows[1][12], "2026-01-03 04:05")
    eq("row2 仍是 19 列", t.rows[2].size, 19)
    eq("row2 标签里的逗号原样", t.rows[2][13], "tag1,tag2")
    eq("row2 金额原样", t.rows[2][2], "+¥88.00")
    eq("row2 空标签/作者/图片列", t.rows[2].subList(16, 19), listOf("", "", ""))
}

private fun testAlipaySynthetic() {
    section("readAlipayCsv（合成：GB18030 无 BOM / 前置说明 / 尾部 Tab）")
    val header = "交易时间,交易分类,交易对方,对方账号,商品说明,收/支,金额,收/付款方式,交易状态,交易订单号,商家订单号,备注,"
    val product = "余额宝,单次\n转入 \"测试\""
    val row1 = listOf(
        "2026-01-02 03:04:05", "投资理财", "余额宝", "acct***@example.com", q(product),
        "不计收支", "9.90", "工商银行储蓄卡(1763)", "交易成功",
        "20260102030405000000000000001\t", "LC20260102030405\t", q("备注,含逗号"), ""
    ).joinToString(",")
    val row2 = listOf(
        "2026-01-01 00:00:00", "转账红包", "甲", "187******23", "转账", "收入", "80.00",
        "账户余额", "交易成功", "20250101000000000000000000002\t", "\t", "", ""
    ).joinToString(",")
    val text = listOf(
        "---- 合成支付宝账单 ----",
        "",
        "说明: 仅供测试",
        header,
        row1,
        "",
        row2
    ).joinToString("\n") + "\n"
    val t = ImportTableReader.readAlipayCsv(text.toByteArray(Charset.forName("GB18030")))

    eq("header 13 列（末列为空列名）", t.header, ALIPAY_HEADER)
    eq("preamble 保留表头前 3 行（含空行）", t.preamble, listOf("---- 合成支付宝账单 ----", "", "说明: 仅供测试"))
    eq("rows = 2（说明/空行/空尾行都跳过）", t.rows.size, 2)
    ok("rows 都是 13 列", t.rows.all { it.size == 13 })
    eq("引号内逗号 / 换行 / 双引号还原", t.rows[0][4], product)
    eq("交易订单号尾部 Tab 保留", t.rows[0][9], "20260102030405000000000000001\t")
    eq("商家订单号尾部 Tab 保留", t.rows[0][10], "LC20260102030405\t")
    eq("备注里的逗号保留", t.rows[0][11], "备注,含逗号")
    eq("末列空串", t.rows[0][12], "")
    eq("第二行交易订单号尾部 Tab 保留", t.rows[1][9], "20250101000000000000000000002\t")
    eq("第二行只有 Tab 的商家订单号原样", t.rows[1][10], "\t")
    eq("第二行备注 / 末列为空", t.rows[1].subList(11, 13), listOf("", ""))
}

private fun testMinamoSynthetic() {
    section("readMinamoCsv（合成：UTF-8 BOM / 逗号 RFC 4180）")
    val note = "多行\n备注,带逗号"
    val text = listOf(
        "Date,Type,Amount,Note,Extra",
        "2026-01-01,支出,12.34," + q(note) + ",x",
        "2026-01-02,收入,56.78," + q("含 \"引号\"") + ",y,z",
        "",
        ""
    ).joinToString("\n")
    val t = ImportTableReader.readMinamoCsv(utf8Bom(text))

    eq("header 原样（trim）", t.header, listOf("Date", "Type", "Amount", "Note", "Extra"))
    eq("preamble 为空", t.preamble, emptyList<String>())
    eq("rows = 2（末尾空行忽略）", t.rows.size, 2)
    eq("row0 = 5 列", t.rows[0].size, 5)
    eq("row0 多行 + 逗号备注", t.rows[0][3], note)
    eq("row0 备注后面的列没歪", t.rows[0][4], "x")
    eq("row1 多余列保留（6 列）", t.rows[1].size, 6)
    eq("row1 双引号还原", t.rows[1][3], "含 \"引号\"")
    eq("row1 后两列", t.rows[1].subList(4, 6), listOf("y", "z"))
}

// ------------------------------------------------------------------ 合成 xlsx

private val XLSX_SHARED = listOf(
    "交易时间", "交易类型", "交易对方", "商品", "收/支", "金额(元)", " 支付方式 ", "当前状态",
    "交易单号", "商户单号", " 备注", "Rich text 备注", "  padded  ", "合成微信账单", "说明行",
    "转账", "零钱", "支付成功",
    "100000000000000000000000000001", "200000000000000000000000000002",
    "商品A", "备注A", "已存入零钱",
    "100000000000000000000000000003", "200000000000000000000000000004",
    "商品B", "备注B", "商户消费", "群收款", "交易对方C", "商品C"
)

private fun xmlEscape(value: String): String = value
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")

private fun syntheticSharedStringsXml(): String = buildString {
    append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
    append("<sst xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" count=\"")
    append(XLSX_SHARED.size).append("\" uniqueCount=\"").append(XLSX_SHARED.size).append("\">")
    for (value in XLSX_SHARED) {
        when (value) {
            // 多段 rich text + 注音：只拼 <r><t>，<rPh> 里的 PHONETIC 不能混进来。
            "Rich text 备注" ->
                append("<si><r><rPr><b/></rPr><t>Rich </t></r><r><t xml:space=\"preserve\">text 备注</t></r><rPh sb=\"0\" eb=\"1\"><t>PHONETIC</t></rPh></si>")
            "  padded  " -> append("<si><t xml:space=\"preserve\">  padded  </t></si>")
            else -> append("<si><t>").append(xmlEscape(value)).append("</t></si>")
        }
    }
    append("</sst>")
}

private fun syntheticStylesXml(): String = """
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <numFmts count="3">
    <numFmt numFmtId="164" formatCode="yyyy-mm-dd hh:mm:ss"/>
    <numFmt numFmtId="165" formatCode="¥#,##0.00"/>
    <numFmt numFmtId="166" formatCode="0.00&quot; days&quot;"/>
  </numFmts>
  <cellStyleXfs count="2">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
    <xf numFmtId="164" fontId="0" fillId="0" borderId="0" applyNumberFormat="1"/>
  </cellStyleXfs>
  <cellXfs count="7">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="164" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>
    <xf numFmtId="22" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>
    <xf numFmtId="165" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>
    <xf numFmtId="166" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>
    <xf numFmtId="14" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="1"/>
  </cellXfs>
</styleSheet>
""".trimIndent()

private fun syntheticWeChatSheetXml(): String = """
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <sheetData>
    <row r="1"><c r="A1" t="s"><v>13</v></c></row>
    <row r="3"><c r="A3" t="s"><v>14</v></c></row>
    <row r="4">
      <c r="A4" t="s"><v>0</v></c><c r="B4" t="s"><v>1</v></c><c r="C4" t="s"><v>2</v></c>
      <c r="D4" t="s"><v>3</v></c><c r="E4" t="s"><v>4</v></c><c r="F4" t="s"><v>5</v></c>
      <c r="G4" t="s"><v>6</v></c><c r="H4" t="s"><v>7</v></c><c r="I4" t="s"><v>8</v></c>
      <c r="J4" t="s"><v>9</v></c><c r="K4" t="s"><v>10</v></c>
    </row>
    <row r="5">
      <c r="A5" s="1"><v>46374.92590277778</v></c>
      <c r="B5" t="s"><v>15</v></c>
      <c r="C5" t="s"><v>16</v></c>
      <c r="D5" t="inlineStr"><is><r><t>商品</t></r><r><t xml:space="preserve"> A</t></r></is></c>
      <c r="E5" t="inlineStr"><is><t>支出</t></is></c>
      <c r="F5" s="3"><v>99.99</v></c>
      <c r="G5" t="s"><v>16</v></c>
      <c r="H5" t="s"><v>17</v></c>
      <c r="I5" t="s"><v>18</v></c>
      <c r="J5" t="s"><v>19</v></c>
      <c r="K5" t="s"><v>11</v></c>
    </row>
    <row r="7">
      <c r="A7" s="2"><v>46374.83274305556</v></c>
      <c r="C7" t="s"><v>27</v></c>
      <c r="F7" s="4"><v>12</v></c>
      <c r="I7" t="s"><v>23</v></c>
      <c r="K7" t="inlineStr"><is><t>备注B</t></is></c>
    </row>
    <row r="8">
      <c r="A8" s="1"><v>46374.92589814815</v></c>
      <c r="B8" t="str"><f>"转账"</f><v>转账</v></c>
      <c r="C8" t="s"><v>12</v></c>
      <c r="D8" t="inlineStr"><is><t>商品C</t></is></c>
      <c r="E8" t="inlineStr"><is><t>支出</t></is></c>
      <c r="F8"><f>40+2</f><v>42</v></c>
      <c r="G8" t="s"><v>16</v></c>
      <c r="H8" t="s"><v>22</v></c>
      <c r="I8" t="s"><v>23</v></c>
      <c r="J8" t="s"><v>24</v></c>
      <c r="K8" t="inlineStr"><is><r><t>多行</t></r><r><t>备注</t></r></is></c>
    </row>
    <row r="9"/>
    <row r="10">
      <c r="K10" t="inlineStr"><is><t>备注C</t></is></c>
      <c r="F10" s="3"><v>20</v></c>
      <c r="A10" s="5"><v>46012.5</v></c>
      <c r="C10" t="s"><v>28</v></c>
    </row>
    <row r="11">
      <c r="A11" s="6"><v>46374.92589583333</v></c>
      <c r="B11" t="s"><v>15</v></c>
      <c r="K11" t="inlineStr"><is><t>继承日期样式</t></is></c>
    </row>
    <row r="12">
      <c t="inlineStr"><is><t>无引用A</t></is></c>
      <c t="s"><v>15</v></c>
      <c t="inlineStr"><is><t>跳过C</t></is></c>
      <c t="inlineStr"><is><t>跳过D</t></is></c>
      <c t="inlineStr"><is><t>跳过E</t></is></c>
      <c><v>7</v></c>
      <c t="inlineStr"><is><t>跳过G</t></is></c>
      <c t="inlineStr"><is><t>跳过H</t></is></c>
      <c t="inlineStr"><is><t>跳过I</t></is></c>
      <c t="inlineStr"><is><t>跳过J</t></is></c>
      <c t="inlineStr"><is><t>无引用K</t></is></c>
    </row>
    <row r="13">
      <c r="A13" t="inlineStr"><is><t>额外列</t></is></c>
      <c r="L13" t="inlineStr"><is><t>EXTRA</t></is></c>
    </row>
    <row r="14">
      <c r="A14" t="d"><v>2026-01-02T03:04:05</v></c>
      <c r="B14" t="s"><v>15</v></c>
    </row>
  </sheetData>
</worksheet>
""".trimIndent()

private fun syntheticDecoySheetXml(): String = """
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>
  <row r="1"><c r="A1" t="inlineStr"><is><t>交易时间</t></is></c><c r="B1" t="inlineStr"><is><t>交易类型</t></is></c></row>
  <row r="2"><c r="A2" t="inlineStr"><is><t>DECOY</t></is></c><c r="B2" t="inlineStr"><is><t>DECOY</t></is></c></row>
</sheetData></worksheet>
""".trimIndent()

private fun syntheticWeChatXlsx(): ByteArray {
    val workbook = """
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="账单" sheetId="1" r:id="rId7"/>
    <sheet name="Decoy" sheetId="2" r:id="rId2"/>
  </sheets>
</workbook>
""".trimIndent()
    val rels = """
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId7" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/first.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId8" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings" Target="sharedStrings.xml"/>
  <Relationship Id="rId9" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>
""".trimIndent()
    val contentTypes = """
<?xml version="1.0" encoding="UTF-8"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/first.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>
""".trimIndent()
    val packageRels = """
<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>
""".trimIndent()
    return zipOf(
        "[Content_Types].xml" to contentTypes,
        "_rels/.rels" to packageRels,
        "xl/workbook.xml" to workbook,
        "xl/_rels/workbook.xml.rels" to rels,
        "xl/sharedStrings.xml" to syntheticSharedStringsXml(),
        "xl/styles.xml" to syntheticStylesXml(),
        "xl/worksheets/first.xml" to syntheticWeChatSheetXml(),
        "xl/worksheets/sheet1.xml" to syntheticDecoySheetXml()
    )
}

private fun testXlsxSynthetic() {
    section("readWeChatXlsx（合成：关系文件 / sharedStrings / inlineStr / 样式日期 / 跳列跳行）")
    val expected = listOf(
        // row 5：自定义日期样式、inlineStr 富文本、rich text sharedString、货币数字
        listOf(
            "2026-12-18 22:13:18", "转账", "零钱", "商品 A", "支出", "99.99", "零钱", "支付成功",
            "100000000000000000000000000001", "200000000000000000000000000002", "Rich text 备注"
        ),
        // row 7：内置 numFmtId=22、跳列（B/D/E/G/H/J 空缺）、字面量含 d 的格式不转日期
        listOf(
            "2026-12-18 19:59:09", "", "商户消费", "", "", "12", "", "",
            "100000000000000000000000000003", "", "备注B"
        ),
        // row 8：+0.6 秒进位、公式缓存值（数字/字符串）、inlineStr 富文本、前后空格保留
        listOf(
            "2026-12-18 22:13:18", "转账", "  padded  ", "商品C", "支出", "42", "零钱", "已存入零钱",
            "100000000000000000000000000003", "200000000000000000000000000004", "多行备注"
        ),
        // row 10：内置 numFmtId=14、单元格 r 引用乱序、style 165（¥）不转日期
        listOf("2025-12-21 12:00:00", "", "群收款", "", "", "20", "", "", "", "", "备注C"),
        // row 11：cellStyleXfs 继承日期样式、+0.4 秒舍去
        listOf("2026-12-18 22:13:17", "转账", "", "", "", "", "", "", "", "", "继承日期样式"),
        // row 12：单元格没有 r 属性时按出现顺序落列
        listOf("无引用A", "转账", "跳过C", "跳过D", "跳过E", "7", "跳过G", "跳过H", "跳过I", "跳过J", "无引用K"),
        // row 13：L 列超出 header，仍保留（12 列）
        listOf("额外列", "", "", "", "", "", "", "", "", "", "", "EXTRA"),
        // row 14：t="d" 的 ISO 日期归一
        listOf("2026-01-02 03:04:05", "转账", "", "", "", "", "", "", "", "", "")
    )
    val t = ImportTableReader.readWeChatXlsx(syntheticWeChatXlsx())

    eq("header 11 列（trim 掉首尾空格）", t.header, WECHAT_HEADER)
    eq("preamble 只含表头前实际存在的 <row>（row 2 跳号不补）", t.preamble, listOf("合成微信账单", "说明行"))
    eq("rows = 8（row 6 跳号、row 9 空行、row 11 跳号都不产生行）", t.rows.size, expected.size)
    expected.forEachIndexed { index, row -> eq("xlsx 数据行 #$index 完全匹配", t.rows[index], row) }
    eq("第 7 行保留 header 之外的 L 列", t.rows[6].size, 12)
    ok("读的是 workbook 第一个 sheet（rels 指向 first.xml，不是 sheet1 的 DECOY）", t.rows.none { it.contains("DECOY") })
    eq("自定义日期样式 → yyyy-MM-dd HH:mm:ss", t.rows[0][0], "2026-12-18 22:13:18")
    eq("内置日期样式 numFmtId=22", t.rows[1][0], "2026-12-18 19:59:09")
    eq("内置日期样式 numFmtId=14", t.rows[3][0], "2025-12-21 12:00:00")
    eq("富文本 sharedStrings 拼接多个 <r><t> 且忽略注音", t.rows[0][10], "Rich text 备注")
    eq("inlineStr 富文本拼接", t.rows[0][3], "商品 A")
    eq("inlineStr 多段富文本", t.rows[2][10], "多行备注")
    eq("非日期 formatCode（引号里的 ' days'）不转日期", t.rows[1][5], "12")
    eq("货币样式数字不转日期，数值原样", t.rows[0][5], "99.99")
    eq("公式的数字缓存值", t.rows[2][5], "42")
    eq("公式的字符串缓存值", t.rows[2][1], "转账")
    eq("四舍五入到秒：+0.6 秒进位", t.rows[2][0], "2026-12-18 22:13:18")
    eq("四舍五入到秒：+0.4 秒舍去", t.rows[4][0], "2026-12-18 22:13:17")
    eq("cellStyleXfs 继承的日期样式", t.rows[4][0], "2026-12-18 22:13:17")
    eq("单元格文本首尾空格不被 trim", t.rows[2][2], "  padded  ")
    eq("t=\"d\" 的 ISO 日期", t.rows[7][0], "2026-01-02 03:04:05")

    section("readWeChatXlsx（合成：无 workbook/rels 时回退 sheet1；坏 zip）")
    val fallbackSheet = """
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>
  <row r="1"><c r="A1" t="inlineStr"><is><t>交易时间</t></is></c><c r="B1" t="inlineStr"><is><t>交易类型</t></is></c></row>
  <row r="3"><c r="A3" t="inlineStr"><is><t>2026-01-01 00:00:00</t></is></c><c r="B3" t="inlineStr"><is><t>红包</t></is></c></row>
</sheetData></worksheet>
""".trimIndent()
    val fallback = ImportTableReader.readWeChatXlsx(zipOf("xl/worksheets/sheet1.xml" to fallbackSheet))
    eq("无 workbook/rels 回退 sheet1 的 header", fallback.header, listOf("交易时间", "交易类型"))
    eq("回退 sheet1 的 rows（row 2 跳号不补空行）", fallback.rows, listOf(listOf("2026-01-01 00:00:00", "红包")))
    eq("回退时 preamble 为空", fallback.preamble, emptyList<String>())
    ok(
        "非 zip 字节被拒绝",
        runCatching { ImportTableReader.readWeChatXlsx("not a zip".toByteArray()) }.exceptionOrNull() is IllegalArgumentException
    )
}

// ------------------------------------------------------------------ 真实样本

private fun sampleDir(): File? {
    val bases = listOfNotNull(System.getenv("TEMP"), System.getenv("TMP"), System.getProperty("java.io.tmpdir")).distinct()
    for (base in bases) {
        val dir = File(base, "minamo-import-samples")
        if (dir.isDirectory) return dir
    }
    return null
}

private fun testRealSprouts(file: File) {
    val t = ImportTableReader.readSproutsCsv(file.readBytes())
    eq("Sprouts header 19 列且原样", t.header, SPROUTS_HEADER)
    eq("Sprouts preamble 为空", t.preamble, emptyList<String>())
    eq("Sprouts 数据 1133 行", t.rows.size, 1133)
    ok("Sprouts 每行都补齐到 19 列", t.rows.all { it.size == 19 })
    eq("Sprouts 含换行的行数 = 146（都来自 Note 列）", t.rows.count { row -> row.any { it.contains('\n') } }, 146)

    val first = t.rows.first()
    eq("Sprouts 首行 Type", first[0], "Expense")
    eq("Sprouts 首行 Amount 原样（-¥20，不补小数）", first[2], "-¥20")
    eq("Sprouts 首行 Date time 原样（分钟精度）", first[12], "2026-12-21 15:32")
    eq("Sprouts 首行 Note", first[15], "DeepSeek API")
    eq("Sprouts 首行后面 3 列补空串", first.subList(16, 19), listOf("", "", ""))

    val last = t.rows.last()
    eq("Sprouts 末行 Amount 千分位原样", last[2], "-¥13,499")
    eq("Sprouts 末行 Date time", last[12], "2026-06-08 13:47")
    eq("Sprouts 末行 19 列", last.size, 19)

    val multi = t.rows[10]
    eq("多行备注行 Amount 原样", multi[2], "-¥91.2")
    eq("多行备注行 Date time 原样", multi[12], "2026-12-20 16:05")
    eq("多行备注行 Merchant 没被顶歪", multi[10], "星巴克")
    eq("多行备注行 Tags 没被顶歪", multi[13], "外卖")
    ok("多行备注行 Author 没被顶歪（12 字符占位符）", multi[14].length == 12)
    ok(
        "多行备注行 Note 完整保留换行（8 行）",
        multi[15].startsWith("星巴克精选套餐一饮一食85折\n") &&
            multi[15].endsWith("\nx1") &&
            multi[15].lines().size == 8
    )
    eq("多行备注行仍是 19 列且后 3 列补空串", multi.subList(16, 19), listOf("", "", ""))
    eq("多行备注行仍是 19 列", multi.size, 19)
}

private fun testRealAlipay(file: File) {
    val t = ImportTableReader.readAlipayCsv(file.readBytes())
    eq("Alipay header 13 列（末列为空列名）", t.header, ALIPAY_HEADER)
    eq("Alipay preamble 24 行", t.preamble.size, 24)
    ok("Alipay preamble 以分隔线开头结尾", t.preamble[0].startsWith("----") && t.preamble[23].startsWith("----"))
    eq("Alipay preamble 保留中间空行", listOf(t.preamble[11], t.preamble[22]), listOf("", ""))
    ok("Alipay preamble 含笔数说明", t.preamble[7] == "共784笔记录")
    eq("Alipay 数据 784 行", t.rows.size, 784)
    ok("Alipay 每行 13 列", t.rows.all { it.size == 13 })
    ok("Alipay 784 行交易订单号都保留尾部 Tab", t.rows.all { it[9].endsWith("\t") })
    ok("Alipay 784 行商家订单号都保留尾部 Tab", t.rows.all { it[10].endsWith("\t") })

    val first = t.rows[0]
    eq("Alipay 首数据时间", first[0], "2025-06-13 18:31:29")
    eq("Alipay 首数据分类", first[1], "投资理财")
    eq("Alipay 首数据商品说明（GB18030 中文）", first[4], "余额宝-单次转入")
    eq("Alipay 首数据金额原样", first[6], "9.90")
    eq("Alipay 首数据状态", first[8], "交易成功")
    ok("Alipay 首数据交易订单号 33 字符且尾部是 Tab", first[9].length == 33 && first[9].endsWith("\t"))
    ok("Alipay 首数据商家订单号 37 字符且尾部是 Tab", first[10].length == 37 && first[10].endsWith("\t"))
    eq("Alipay 首数据备注 / 末列为空", first.subList(11, 13), listOf("", ""))

    val last = t.rows[783]
    eq("Alipay 末数据时间", last[0], "2024-06-14 23:45:27")
    eq("Alipay 末数据类型", last[1], "转账红包")
    eq("Alipay 末数据金额原样", last[6], "80.00")
    eq("Alipay 末数据商家订单号只有 Tab 也原样保留", last[10], "\t")
    eq("Alipay 末数据末两列为空", last.subList(11, 13), listOf("", ""))
}

private fun testRealWeChat(file: File) {
    val t = ImportTableReader.readWeChatXlsx(file.readBytes())
    eq("WeChat header 11 列", t.header, WECHAT_HEADER)
    eq("WeChat preamble 是表头前实际 15 个 <row>（row 6/16 跳号不补）", t.preamble.size, 15)
    eq("WeChat preamble 首行", t.preamble[0], "微信支付账单明细")
    eq("WeChat preamble 含笔数说明", t.preamble[5], "共951笔记录")
    ok("WeChat preamble 非空（15 行说明）", t.preamble.all { it.isNotBlank() })
    eq("WeChat 数据 951 行（sheet 行 19..969）", t.rows.size, 951)
    ok("WeChat 每行 11 列", t.rows.all { it.size == 11 })

    val first = t.rows[0]
    eq("WeChat 首数据日期时间", first[0], "2026-12-18 22:13:18")
    eq("WeChat 首数据交易类型", first[1], "零钱提现")
    eq("WeChat 首数据金额", first[5], "99.99")
    eq("WeChat 首数据支付方式", first[6], "工商银行储蓄卡(1763)")
    eq("WeChat 首数据当前状态", first[7], "提现已到账")
    eq("WeChat 首数据交易单号", first[8], "207261218189910142125668045681")
    eq("WeChat 首数据商户单号", first[9], "/")
    eq("WeChat 首数据备注", first[10], "服务费¥0.10")

    eq("WeChat 第 2 行日期时间（四舍五入）", t.rows[1][0], "2026-12-18 19:59:09")
    eq("WeChat 第 2 行金额", t.rows[1][5], "0.01")
    eq("WeChat 第 3 行日期时间", t.rows[2][0], "2026-12-18 19:59:07")
    eq("WeChat 第 3 行整数金额原样（不补小数）", t.rows[2][5], "100")
    eq("WeChat 第 3 行支付方式", t.rows[2][6], "零钱")

    val last = t.rows.last()
    eq("WeChat 末数据日期时间", last[0], "2025-12-20 23:19:50")
    eq("WeChat 末数据交易类型", last[1], "微信红包")
    eq("WeChat 末数据金额", last[5], "20")
    eq("WeChat 末数据支付方式", last[6], "/")
    eq("WeChat 末数据当前状态", last[7], "已存入零钱")
    eq("WeChat 末数据交易单号", last[8], "1000039801000512206164238773042")
    eq("WeChat 末数据商户单号", last[9], "1000039801202512206164238773042")
    eq("WeChat 末数据备注", last[10], "/")

    val datePattern = Regex("""\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}""")
    ok("WeChat 951 行交易时间都已转成 yyyy-MM-dd HH:mm:ss", t.rows.all { datePattern.matches(it[0]) })
    ok("WeChat 951 行交易单号都非空", t.rows.all { it[8].isNotBlank() })
}

private fun testRealSamples() {
    section("真实样本（%TEMP%\\minamo-import-samples；缺文件则跳过）")
    val dir = sampleDir()
    if (dir == null) {
        println("  SKIP  找不到 minamo-import-samples 目录，跳过真实样本断言")
        return
    }
    val sprouts = File(dir, "sprouts.csv")
    if (sprouts.isFile) testRealSprouts(sprouts) else println("  SKIP  sprouts.csv 不存在")
    val alipay = File(dir, "alipay.csv")
    if (alipay.isFile) testRealAlipay(alipay) else println("  SKIP  alipay.csv 不存在")
    val wechat = File(dir, "wechat.xlsx")
    if (wechat.isFile) testRealWeChat(wechat) else println("  SKIP  wechat.xlsx 不存在")
}

fun main() {
    testDecode()
    testParseDelimited()
    testSproutsSynthetic()
    testAlipaySynthetic()
    testMinamoSynthetic()
    testXlsxSynthetic()
    testRealSamples()
    println("\n$passed passed, $failed failed")
    if (failed > 0) throw IllegalStateException("$failed assertion(s) failed")
}
