package com.kiokunominamo.ledger

import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.ByteArrayInputStream
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/** 通用表格：header 已去掉首尾空白；rows 每行与 header 对齐（不足补 ""，多余保留）。preamble 是表头前的原始行（可空）。 */
data class ImportTable(
    val header: List<String>,
    val rows: List<List<String>>,
    val preamble: List<String> = emptyList()
)

/**
 * 表格读取层：把 Sprouts / 支付宝 / 微信 / Minamo 导出的表格读成统一的 [ImportTable]。
 *
 * 这里只做「文件 → 行列字符串」的机械转换，不识别金额、币种等字段语义（xlsx 日期归一除外），
 * 也不依赖 Android API，方便在 JVM 上用 kotlinc 单独测试。
 *
 * 约定：
 * - header 去掉首尾空白；数据单元格一律原样保留（不 trim），由调用方自己处理。
 * - rows 每行补齐到 header 的列数（不足补 ""，多出来的列保留）；整行全空白的行会被跳过。
 * - preamble 是表头之前的原始说明行：CSV 用原分隔符把每行单元格拼回去，xlsx 用 Tab 拼；
 *   空白行也保留；xlsx 里根本没有 `<row>` 的跳号不会补行。
 */
object ImportTableReader {

    // ------------------------------------------------------------------ 解码

    private val GB18030: Charset = Charset.forName("GB18030")

    /**
     * 把导出文件字节解码成文本，结果不含 BOM。
     *
     * UTF-16LE/BE BOM、UTF-8 BOM 直接按 BOM 解码；无 BOM 时先按严格 UTF-8 解码，
     * 失败再按 GB18030（支付宝导出的无 BOM 文件是 GB18030）。两种都不行时退回 UTF-8
     * 替换解码，不抛异常。
     */
    fun decode(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        if (hasPrefix(bytes, 0xEF, 0xBB, 0xBF)) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8).removePrefix("\uFEFF")
        }
        if (hasPrefix(bytes, 0xFF, 0xFE)) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE).removePrefix("\uFEFF")
        }
        if (hasPrefix(bytes, 0xFE, 0xFF)) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE).removePrefix("\uFEFF")
        }
        decodeStrict(bytes, Charsets.UTF_8)?.let { return it.removePrefix("\uFEFF") }
        decodeStrict(bytes, GB18030)?.let { return it.removePrefix("\uFEFF") }
        return String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
    }

    // ------------------------------------------------------------------ 分隔文本

    /**
     * 完整 RFC 4180 分隔文本解析：
     * - 引号字段里可以有分隔符、CR/LF，`""` 还原成一个 `"`；
     * - 行结束符支持 CRLF、LF、CR，引号外的 CRLF 只算一次换行；
     * - 字段内容不 trim；
     * - 文件末尾的空行忽略（中间的空白行保留为一个 `[""]` 记录）；
     * - 没闭合的引号、闭合引号后的多余字符按宽容方式处理，不抛异常。
     */
    fun parseDelimited(text: String, delimiter: Char): List<List<String>> {
        val src = text.removePrefix("\uFEFF")
        val rows = ArrayList<List<String>>()
        val blankLines = ArrayList<Boolean>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var fieldQuoted = false
        var recordStarted = false
        var i = 0
        val n = src.length
        while (i < n) {
            val c = src[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < n && src[i + 1] == '"') {
                        field.append('"')
                        i += 2
                    } else {
                        inQuotes = false
                        i += 1
                    }
                } else {
                    field.append(c)
                    i += 1
                }
                continue
            }
            when (c) {
                delimiter -> {
                    row.add(field.toString())
                    field.setLength(0)
                    fieldQuoted = false
                    recordStarted = true
                    i += 1
                }
                '\r', '\n' -> {
                    if (recordStarted) {
                        row.add(field.toString())
                        rows.add(row)
                        blankLines.add(false)
                    } else {
                        // 真正的空行（连引号/分隔符都没有）：中间的先保留，末尾的稍后统一丢弃。
                        rows.add(listOf(""))
                        blankLines.add(true)
                    }
                    row = ArrayList()
                    field.setLength(0)
                    fieldQuoted = false
                    recordStarted = false
                    i += if (c == '\r' && i + 1 < n && src[i + 1] == '\n') 2 else 1
                }
                '"' -> {
                    if (field.isEmpty() && !fieldQuoted) {
                        inQuotes = true
                        fieldQuoted = true
                        recordStarted = true
                    } else {
                        field.append(c)
                        recordStarted = true
                    }
                    i += 1
                }
                else -> {
                    field.append(c)
                    recordStarted = true
                    i += 1
                }
            }
        }
        if (recordStarted) {
            row.add(field.toString())
            rows.add(row)
            blankLines.add(false)
        }
        var end = rows.size
        while (end > 0 && blankLines[end - 1]) end--
        return if (end == rows.size) rows else ArrayList(rows.subList(0, end))
    }

    // ------------------------------------------------------------------ CSV 读取器

    /** Sprouts：UTF-16LE + BOM、Tab 分隔、19 列。原始数据行通常只有 16 列，缺的 3 列补 ""。 */
    fun readSproutsCsv(bytes: ByteArray): ImportTable {
        val parsed = parseDelimited(decode(bytes), '\t')
        val headerIndex = parsed.indexOfFirst { row -> row.any { it.isNotBlank() } }
        require(headerIndex >= 0) { "Sprouts CSV 为空，找不到表头" }
        return csvTable(parsed, headerIndex, '\t')
    }

    /**
     * 支付宝：GB18030（无 BOM）、逗号 CSV，表头前有 24 行说明。
     * 表头行首列 trim 后为「交易时间」，13 列（最后一列列名为空）。
     * 数据保持原样——订单号/商家订单号尾部的 Tab 不在这里去掉。
     */
    fun readAlipayCsv(bytes: ByteArray): ImportTable {
        val parsed = parseDelimited(decode(bytes), ',')
        val headerIndex = parsed.indexOfFirst { row -> row.firstOrNull()?.trim() == "交易时间" }
        require(headerIndex >= 0) { "支付宝 CSV 中找不到表头（交易时间）" }
        return csvTable(parsed, headerIndex, ',')
    }

    /** Minamo 自己的标准 CSV：UTF-8（通常带 BOM）、逗号 RFC 4180；第一行非空记录是表头。 */
    fun readMinamoCsv(bytes: ByteArray): ImportTable {
        val parsed = parseDelimited(decode(bytes), ',')
        val headerIndex = parsed.indexOfFirst { row -> row.any { it.isNotBlank() } }
        require(headerIndex >= 0) { "Minamo CSV 为空，找不到表头" }
        return csvTable(parsed, headerIndex, ',')
    }

    private fun csvTable(parsed: List<List<String>>, headerIndex: Int, delimiter: Char): ImportTable {
        val header = parsed[headerIndex].map { it.trim() }
        val rows = parsed.subList(headerIndex + 1, parsed.size)
            .filter { row -> row.any { it.isNotBlank() } }
            .map { row -> alignRow(row, header.size) }
        val preamble = parsed.subList(0, headerIndex).map { row -> row.joinToString(delimiter.toString()) }
        return ImportTable(header, rows, preamble)
    }

    private fun alignRow(row: List<String>, width: Int): List<String> =
        if (row.size >= width) row else row + List(width - row.size) { "" }

    // ------------------------------------------------------------------ 微信 xlsx

    /**
     * 微信支付账单 xlsx：读第一个工作表；表头（含「交易时间」「交易类型」）之前的说明行进 preamble。
     *
     * - sharedStrings（含 rich text 多个 `<r><t>` 拼接）、inlineStr、普通数值/字符串、
     *   公式的缓存 `<v>` 值都能读；按单元格 r 引用的列字母放置，跳列/跳行/空行不会错位。
     * - 日期按单元格样式识别（内置日期 numFmtId 或 formatCode 含 y/m/d/h），Excel 序列值
     *   转成 `yyyy-MM-dd HH:mm:ss`：四舍五入到秒，1899-12-30 起点的 1900 日期系统。
     * - 不用 Android 的 XML API：只用 java.util.zip + javax.xml.parsers，JVM 与 Android 都可用。
     */
    fun readWeChatXlsx(bytes: ByteArray): ImportTable {
        val entries = readZipEntries(bytes)
        val sharedStrings = readSharedStrings(zipLookup(entries, "xl/sharedStrings.xml"))
        val dateStyles = readDateStyles(zipLookup(entries, "xl/styles.xml"))
        val sheetBytes = readFirstWorksheet(entries)
            ?: throw IllegalArgumentException("xlsx 中找不到工作表")
        val sheetRows = readSheetRows(sheetBytes, sharedStrings, dateStyles)
        var headerIndex = sheetRows.indexOfFirst { row -> isWeChatHeader(row.cells) }
        if (headerIndex < 0) {
            // 兜底：列被裁得很短的微信表（只剩「交易时间」等）也认得出来。
            headerIndex = sheetRows.indexOfFirst { row ->
                row.cells.firstOrNull { it.isNotBlank() }?.trim() == "交易时间"
            }
        }
        require(headerIndex >= 0) { "微信账单 xlsx 中找不到表头（交易时间 / 交易类型）" }
        val header = sheetRows[headerIndex].cells.map { it.trim() }
        val preamble = sheetRows.subList(0, headerIndex).map { row ->
            row.cells.dropLastWhile { it.isEmpty() }.joinToString("\t")
        }
        val rows = sheetRows.subList(headerIndex + 1, sheetRows.size)
            .filter { row -> row.cells.any { it.isNotBlank() } }
            .map { row -> alignRow(row.cells, header.size) }
        return ImportTable(header, rows, preamble)
    }

    private class RawRow(val number: Int, val cells: List<String>)

    private class Relationship(val id: String, val type: String, val target: String, val external: Boolean)

    private class DateStyles(private val flags: BooleanArray) {
        fun isDate(styleIndex: Int): Boolean = styleIndex in flags.indices && flags[styleIndex]
    }

    private fun isWeChatHeader(cells: List<String>): Boolean {
        val trimmed = cells.map { it.trim() }
        if (trimmed.none { it == "交易时间" }) return false
        return trimmed.any { it == "交易类型" } || trimmed.any { it == "交易单号" } || trimmed.any { it == "收/支" }
    }

    // ---- zip 与小 XML 工具

    private fun readZipEntries(bytes: ByteArray): Map<String, ByteArray> {
        val entries = LinkedHashMap<String, ByteArray>()
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val name = normalizeZipPath(entry.name)
                    if (name.isNotEmpty()) entries[name] = zip.readBytes()
                }
            }
        } catch (e: Exception) {
            throw IllegalArgumentException("不是有效的 xlsx（zip 读取失败：${e.message}）", e)
        }
        require(entries.isNotEmpty()) { "不是有效的 xlsx（zip 里没有文件）" }
        return entries
    }

    private fun normalizeZipPath(path: String): String {
        val parts = ArrayList<String>()
        for (segment in path.replace('\\', '/').split('/')) {
            when (segment) {
                "", "." -> {}
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1)
                else -> parts.add(segment)
            }
        }
        return parts.joinToString("/")
    }

    private fun zipLookup(entries: Map<String, ByteArray>, path: String): ByteArray? {
        val key = normalizeZipPath(path)
        entries[key]?.let { return it }
        for ((name, data) in entries) {
            if (name.equals(key, ignoreCase = true)) return data
        }
        return null
    }

    private fun parseXml(bytes: ByteArray): org.w3c.dom.Document {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        factory.isValidating = false
        trySetFeature(factory, "http://apache.org/xml/features/disallow-doctype-decl", true)
        trySetFeature(factory, "http://xml.org/sax/features/external-general-entities", false)
        trySetFeature(factory, "http://xml.org/sax/features/external-parameter-entities", false)
        trySetFeature(factory, "http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        try {
            factory.isXIncludeAware = false
        } catch (_: Throwable) {
        }
        try {
            factory.isExpandEntityReferences = false
        } catch (_: Throwable) {
        }
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
        try {
            return builder.parse(ByteArrayInputStream(bytes))
        } catch (e: Exception) {
            throw IllegalArgumentException("xlsx 内的 XML 解析失败：${e.message}", e)
        }
    }

    private fun trySetFeature(factory: DocumentBuilderFactory, name: String, value: Boolean) {
        try {
            factory.setFeature(name, value)
        } catch (_: Throwable) {
            // Android 的实现不一定支持全部 JAXP 特性；安全加固是尽力而为，不影响解析。
        }
    }

    private fun localName(element: Element): String = element.nodeName.substringAfterLast(':')

    private fun directChildren(parent: Element): List<Element> {
        val out = ArrayList<Element>()
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child is Element) out.add(child)
        }
        return out
    }

    private fun allElements(root: Element): List<Element> {
        val out = ArrayList<Element>()
        fun visit(element: Element) {
            out.add(element)
            val children = element.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i)
                if (child is Element) visit(child)
            }
        }
        visit(root)
        return out
    }

    private fun firstDescendant(root: Element, name: String): Element? =
        allElements(root).firstOrNull { localName(it) == name }

    private fun relationshipId(sheet: Element): String {
        val direct = sheet.getAttribute("r:id")
        if (direct.isNotEmpty()) return direct
        val attributes = sheet.attributes
        for (i in 0 until attributes.length) {
            val attribute = attributes.item(i)
            val name = attribute.nodeName
            val local = if (name.contains(':')) name.substringAfter(':') else name
            if (local == "id") return attribute.nodeValue ?: ""
        }
        return ""
    }

    // ---- 找第一个 worksheet（workbook → rels → target，逐级兜底）

    private fun readRelationships(bytes: ByteArray): List<Relationship> {
        val root = parseXml(bytes).documentElement ?: return emptyList()
        return allElements(root)
            .filter { localName(it) == "Relationship" }
            .map { element ->
                Relationship(
                    id = element.getAttribute("Id").ifEmpty { element.getAttribute("id") }.trim(),
                    type = element.getAttribute("Type").trim(),
                    target = element.getAttribute("Target").trim(),
                    external = element.getAttribute("TargetMode").trim().equals("External", ignoreCase = true)
                )
            }
    }

    private fun readFirstWorksheet(entries: Map<String, ByteArray>): ByteArray? {
        val relationships = zipLookup(entries, "xl/_rels/workbook.xml.rels")
            ?.let { data -> runCatching { readRelationships(data) }.getOrNull() }
            ?: emptyList()
        val workbook = zipLookup(entries, "xl/workbook.xml")
            ?.let { data -> runCatching { parseXml(data) }.getOrNull() }
        var target: String? = null
        val workbookRoot = workbook?.documentElement
        if (workbookRoot != null) {
            val firstSheet = firstDescendant(workbookRoot, "sheet")
            val relId = firstSheet?.let { relationshipId(it) }.orEmpty()
            target = relationships.firstOrNull { it.id == relId && it.id.isNotEmpty() && !it.external }?.target
        }
        if (target.isNullOrEmpty()) {
            target = relationships.firstOrNull { !it.external && it.type.endsWith("/worksheet") }?.target
        }
        if (!target.isNullOrEmpty()) {
            val candidates = if (target.startsWith("/")) {
                listOf(normalizeZipPath(target))
            } else {
                listOf(normalizeZipPath("xl/$target"), normalizeZipPath(target))
            }
            for (candidate in candidates) zipLookup(entries, candidate)?.let { return it }
        }
        zipLookup(entries, "xl/worksheets/sheet1.xml")?.let { return it }
        return entries.entries
            .filter { it.key.startsWith("xl/worksheets/") && it.key.endsWith(".xml") }
            .minByOrNull { it.key }
            ?.value
    }

    // ---- 单元格、共享字符串、样式、日期

    private fun readSharedStrings(bytes: ByteArray?): List<String> {
        if (bytes == null) return emptyList()
        val root = parseXml(bytes).documentElement ?: return emptyList()
        return allElements(root)
            .filter { localName(it) == "si" }
            .map { richText(it) }
    }

    /** `<si>` / `<is>` 的文本：直接 `<t>` 或 `<r><t>` 依次拼接；`<rPh>` 注音不参与。 */
    private fun richText(container: Element): String {
        val out = StringBuilder()
        for (child in directChildren(container)) {
            when (localName(child)) {
                "t" -> out.append(child.textContent ?: "")
                "r" -> {
                    for (part in directChildren(child)) {
                        if (localName(part) == "t") out.append(part.textContent ?: "")
                    }
                }
            }
        }
        return out.toString()
    }

    private fun readDateStyles(bytes: ByteArray?): DateStyles {
        if (bytes == null) return DateStyles(BooleanArray(0))
        val root = parseXml(bytes).documentElement ?: return DateStyles(BooleanArray(0))
        val customFormats = HashMap<Int, String>()
        // 只认 <numFmts> 里的自定义格式；<dxfs>（条件格式）里也可能有 <numFmt>，不能拿来覆盖。
        val numFmts = firstDescendant(root, "numFmts")
        if (numFmts != null) {
            for (child in directChildren(numFmts)) {
                if (localName(child) != "numFmt") continue
                val id = child.getAttribute("numFmtId").trim().toIntOrNull()
                if (id != null) customFormats[id] = child.getAttribute("formatCode")
            }
        }
        val styleXfs = ArrayList<Element>()
        val cellXfs = ArrayList<Element>()
        for (element in allElements(root)) {
            when (localName(element)) {
                "cellStyleXfs" -> for (child in directChildren(element)) {
                    if (localName(child) == "xf") styleXfs.add(child)
                }
                "cellXfs" -> for (child in directChildren(element)) {
                    if (localName(child) == "xf") cellXfs.add(child)
                }
            }
        }
        val flags = BooleanArray(cellXfs.size)
        for (i in cellXfs.indices) {
            val xf = cellXfs[i]
            var numFmtId = xf.getAttribute("numFmtId").trim().toIntOrNull() ?: 0
            if (numFmtId == 0 && xf.getAttribute("applyNumberFormat").trim() != "1") {
                // 有些导出把日期格式挂在 cellStyleXfs 的基准样式上，cellXf 只留 xfId。
                val xfId = xf.getAttribute("xfId").trim().toIntOrNull()
                if (xfId != null && xfId in styleXfs.indices) {
                    numFmtId = styleXfs[xfId].getAttribute("numFmtId").trim().toIntOrNull() ?: 0
                }
            }
            flags[i] = isDateNumFmt(numFmtId, customFormats[numFmtId])
        }
        return DateStyles(flags)
    }

    /** Excel 内置日期/时间格式编号（14–22、45–47；27–36、50–58 是各地区的内置日期格式）。 */
    private fun isDateNumFmt(id: Int, formatCode: String?): Boolean {
        if (id in 14..22 || id in 45..47 || id in 27..36 || id in 50..58) return true
        return formatCode != null && isDateFormatCode(formatCode)
    }

    /**
     * 判断 formatCode 是不是日期/时间格式：剥掉引号里的字面量、`[...]`（颜色/区域/条件）、
     * 反斜杠/下划线/星号转义后，看有没有 y/m/d/h。这样 `¥#,##0.00`、`0.00" days"` 不会被误判。
     */
    private fun isDateFormatCode(formatCode: String): Boolean {
        val visible = StringBuilder()
        var i = 0
        var quoted = false
        while (i < formatCode.length) {
            val c = formatCode[i]
            if (quoted) {
                if (c == '"') quoted = false
                i += 1
                continue
            }
            when (c) {
                '"' -> {
                    quoted = true
                    i += 1
                }
                '\\', '_', '*' -> i += 2
                '[' -> {
                    var j = i + 1
                    while (j < formatCode.length && formatCode[j] != ']') j += 1
                    i = j + 1
                }
                else -> {
                    visible.append(c.lowercaseChar())
                    i += 1
                }
            }
        }
        for (c in visible) {
            if (c == 'y' || c == 'm' || c == 'd' || c == 'h') return true
        }
        return false
    }

    private fun readSheetRows(sheetBytes: ByteArray, sharedStrings: List<String>, dateStyles: DateStyles): List<RawRow> {
        val root = parseXml(sheetBytes).documentElement ?: return emptyList()
        val sheetData = firstDescendant(root, "sheetData") ?: return emptyList()
        val rows = ArrayList<RawRow>()
        var nextRowNumber = 1
        for (rowElement in directChildren(sheetData)) {
            if (localName(rowElement) != "row") continue
            val number = rowElement.getAttribute("r").trim().toIntOrNull() ?: nextRowNumber
            nextRowNumber = number + 1
            val cells = HashMap<Int, String>()
            var nextColumn = 0
            var maxColumn = -1
            for (cellElement in directChildren(rowElement)) {
                if (localName(cellElement) != "c") continue
                val referenced = columnIndex(cellElement.getAttribute("r"))
                val column = if (referenced >= 0) referenced else nextColumn
                nextColumn = column + 1
                if (column > maxColumn) maxColumn = column
                cells[column] = readCell(cellElement, sharedStrings, dateStyles)
            }
            val values = if (maxColumn < 0) emptyList() else List(maxColumn + 1) { cells[it] ?: "" }
            rows.add(RawRow(number, values))
        }
        rows.sortBy { it.number }
        return rows
    }

    private fun readCell(cell: Element, sharedStrings: List<String>, dateStyles: DateStyles): String {
        val type = cell.getAttribute("t").trim()
        val children = directChildren(cell)
        if (type == "inlineStr") {
            val inline = children.firstOrNull { localName(it) == "is" }
            return if (inline == null) "" else richText(inline)
        }
        val raw = children.firstOrNull { localName(it) == "v" }?.textContent ?: ""
        return when (type) {
            "s" -> raw.trim().toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: ""
            "str", "e", "b" -> raw
            "d" -> isoDateText(raw)
            "", "n" -> {
                if (raw.isBlank()) {
                    ""
                } else {
                    val styleIndex = cell.getAttribute("s").trim().toIntOrNull() ?: 0
                    if (dateStyles.isDate(styleIndex)) excelDateText(raw) ?: raw else raw
                }
            }
            else -> raw
        }
    }

    /** `r="AB12"` → 27（0-based 列号）；没有列字母（或没写 r）返回 -1，交给顺序列。 */
    private fun columnIndex(cellRef: String): Int {
        var column = 0
        var sawLetter = false
        for (ch in cellRef) {
            if (ch == '$') continue
            if (ch in 'A'..'Z') {
                column = column * 26 + (ch - 'A' + 1)
                sawLetter = true
            } else if (ch in 'a'..'z') {
                column = column * 26 + (ch - 'a' + 1)
                sawLetter = true
            } else {
                break
            }
        }
        return if (sawLetter) column - 1 else -1
    }

    private val EXCEL_DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
    private val EXCEL_EPOCH: LocalDate = LocalDate.of(1899, 12, 30)

    /**
     * Excel 序列值（1900 日期系统）→ `yyyy-MM-dd HH:mm:ss`。
     * 以 1899-12-30 为起点（把 1900-02-29 的闰年 bug 算进去），先四舍五入到秒再拆日期/时间。
     * 认不出来（非数字、超范围）返回 null，由调用方保留原始字符串。
     */
    private fun excelDateText(raw: String): String? {
        val serial = raw.trim().toDoubleOrNull() ?: return null
        if (!serial.isFinite()) return null
        val totalSeconds = Math.round(serial * 86400.0)
        return try {
            val date = EXCEL_EPOCH.plusDays(Math.floorDiv(totalSeconds, 86400L))
            val time = LocalTime.ofSecondOfDay(Math.floorMod(totalSeconds, 86400L))
            LocalDateTime.of(date, time).format(EXCEL_DATE_TIME)
        } catch (_: Exception) {
            null
        }
    }

    /** `t="d"` 的 ISO 日期单元格（`2026-12-18T22:13:18`）也归一到同一种格式。 */
    private fun isoDateText(raw: String): String {
        val text = raw.trim()
        if (text.isEmpty()) return ""
        val normalized = text.replace(' ', 'T')
        val parsed = runCatching { OffsetDateTime.parse(normalized).toLocalDateTime() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(normalized) }.getOrNull()
            ?: runCatching { LocalDate.parse(normalized).atStartOfDay() }.getOrNull()
        return parsed?.format(EXCEL_DATE_TIME) ?: raw
    }

    // ---- 编码小工具

    private fun hasPrefix(bytes: ByteArray, vararg prefix: Int): Boolean {
        if (bytes.size < prefix.size) return false
        for (i in prefix.indices) {
            if ((bytes[i].toInt() and 0xFF) != prefix[i]) return false
        }
        return true
    }

    private fun decodeStrict(bytes: ByteArray, charset: Charset): String? {
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }
}
