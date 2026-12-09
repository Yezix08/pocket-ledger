package com.pocket.ledger.data

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/**
 * 账单文件入口：按文件头判断是 CSV / XLSX / ZIP / 旧版 XLS。
 * - xlsx 本质是 zip，自己解出 sheet xml 解析，不引第三方库（APK 不涨）。
 * - 支付宝/微信发的是「zip 里装 csv」，用户直接选 zip 也能导，省得他解压。
 */
object BillFileParser {

    fun parse(bytes: ByteArray): BillCsvParser.Result = when {
        isZip(bytes) -> parseZip(bytes)
        isOldXls(bytes) -> BillCsvParser.Result(
            rows = emptyList(),
            skipped = 0,
            charset = "",
            format = "XLS",
            error = "这是旧版 .xls 格式，请在 WPS / Excel 里另存为 .xlsx 或 CSV 再导入",
        )

        else -> BillCsvParser.parse(bytes)
    }

    private fun isZip(bytes: ByteArray): Boolean =
        bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() &&
            (bytes[2].toInt() == 3 || bytes[2].toInt() == 5 || bytes[2].toInt() == 7)

    private fun isOldXls(bytes: ByteArray): Boolean =
        bytes.size > 8 &&
            bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte() &&
            bytes[2] == 0x11.toByte() && bytes[3] == 0xE0.toByte() &&
            bytes[4] == 0xA1.toByte() && bytes[5] == 0xB1.toByte() &&
            bytes[6] == 0x1A.toByte() && bytes[7] == 0xE1.toByte()

    private fun parseZip(bytes: ByteArray): BillCsvParser.Result {
        val entries = readZipEntries(bytes)
        if (entries.isEmpty()) {
            return BillCsvParser.Result(emptyList(), 0, "", format = "ZIP", error = "压缩包是空的或格式不认识")
        }

        // 1) 压缩包里直接是 xlsx
        entries.entries.firstOrNull { it.key.endsWith(".xlsx", ignoreCase = true) }?.let { (_, value) ->
            return parseXlsx(value).copy(format = "XLSX(压缩包)")
        }

        // 2) 压缩包本身就是 xlsx（有 xl/ 或 [Content_Types].xml）
        if (entries.containsKey("[Content_Types].xml") || entries.keys.any { it.startsWith("xl/") }) {
            return parseXlsx(bytes)
        }

        // 3) 压缩包里是 csv（支付宝/微信的标准形态）
        entries.entries.firstOrNull { it.key.endsWith(".csv", ignoreCase = true) }?.let { (_, value) ->
            return BillCsvParser.parse(value).copy(format = "CSV(压缩包)")
        }

        return BillCsvParser.Result(
            emptyList(),
            0,
            "",
            format = "ZIP",
            error = "压缩包里没找到 CSV 或 Excel 文件",
        )
    }

    private fun parseXlsx(bytes: ByteArray): BillCsvParser.Result {
        val entries = readZipEntries(bytes)
        val shared = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) }.orEmpty()
        val sheetName = entries.keys
            .filter { Regex("""xl/worksheets/sheet\d+\.xml""").matches(it) }
            .minByOrNull { it }
            ?: return BillCsvParser.Result(emptyList(), 0, "", format = "XLSX", error = "Excel 里没找到工作表")

        val rows = parseSheet(entries[sheetName]!!, shared)
        return BillCsvParser.parseRows(rows).copy(format = "XLSX", charset = "XLSX")
    }

    // ---------- zip ----------

    private fun readZipEntries(bytes: ByteArray): Map<String, ByteArray> {
        val map = mutableMapOf<String, ByteArray>()
        runCatching {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name
                    val wanted = !entry.isDirectory &&
                        (name.endsWith(".xml") || name.endsWith(".csv", true) || name.endsWith(".xlsx", true))
                    if (wanted) {
                        val out = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val read = zis.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > MAX_ENTRY_BYTES) break
                            out.write(buffer, 0, read)
                        }
                        map[name] = out.toByteArray()
                    }
                    entry = zis.nextEntry
                }
            }
        }
        return map
    }

    private const val MAX_ENTRY_BYTES = 30 * 1024 * 1024

    // ---------- xlsx ----------

    /** 共享字符串表：<si> 里可能有多段 <t>（富文本），拼起来 */
    private fun parseSharedStrings(xml: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xml), "UTF-8")
        var event = parser.eventType
        var inSi = false
        var inText = false
        var buffer: StringBuilder? = null
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "si" -> {
                        inSi = true
                        buffer = StringBuilder()
                    }

                    "t" -> if (inSi) inText = true
                }

                XmlPullParser.TEXT -> if (inSi && inText) buffer?.append(parser.text)

                XmlPullParser.END_TAG -> when (parser.name) {
                    "t" -> inText = false
                    "si" -> {
                        buffer?.let { list += it.toString() }
                        buffer = null
                        inSi = false
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseSheet(xml: ByteArray, shared: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xml), "UTF-8")
        var event = parser.eventType

        var current: MutableMap<Int, String>? = null
        var nextColumn = 0
        var cellColumn = -1
        var cellType = ""
        var buffer = StringBuilder()
        var inValue = false

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> {
                        current = linkedMapOf()
                        nextColumn = 0
                    }

                    "c" -> {
                        cellType = parser.getAttributeValue(null, "t").orEmpty()
                        val ref = parser.getAttributeValue(null, "r")
                        cellColumn = ref?.let { columnOf(it) } ?: nextColumn
                        nextColumn = cellColumn + 1
                        buffer = StringBuilder()
                        inValue = false
                    }

                    "v", "t" -> inValue = true
                }

                XmlPullParser.TEXT -> if (inValue) buffer.append(parser.text)

                XmlPullParser.END_TAG -> when (parser.name) {
                    "v", "t" -> inValue = false
                    "c" -> {
                        val raw = buffer.toString().trim()
                        val text = if (cellType == "s") {
                            raw.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
                        } else {
                            raw
                        }
                        current?.put(cellColumn, text)
                    }

                    "row" -> {
                        current?.let { map ->
                            val last = map.keys.maxOrNull() ?: -1
                            rows += (0..last).map { map[it].orEmpty() }
                        }
                        current = null
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    /** "AB12" → 27（0 基） */
    private fun columnOf(ref: String): Int {
        var value = 0
        var sawLetter = false
        for (char in ref) {
            val upper = char.uppercaseChar()
            if (upper in 'A'..'Z') {
                sawLetter = true
                value = value * 26 + (upper - 'A' + 1)
            } else if (char.isDigit()) {
                break
            }
        }
        return if (sawLetter) value - 1 else 0
    }
}
