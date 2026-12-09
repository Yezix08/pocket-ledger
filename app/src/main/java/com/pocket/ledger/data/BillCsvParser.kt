package com.pocket.ledger.data

import com.pocket.ledger.data.model.TxType
import com.pocket.ledger.util.Dates
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * 微信 / 支付宝账单的表格解析（CSV 与 Excel 共用）。
 *
 * 两家文件的共同点：前面有几行说明、真正表头里含「交易时间」和「金额」、
 * 表头里有「收/支」，GBK 编码（部分新版是 UTF-8），字段可能带引号与逗号。
 * 这里只取需要的列，其它列忽略，不做平台强绑定。
 */
object BillCsvParser {

    data class Row(
        val timestamp: Long,
        val amount: Double,
        val type: TxType,
        val merchant: String,
        val item: String,
        val note: String,
    )

    data class Result(
        val rows: List<Row>,
        val skipped: Int,
        val charset: String,
        /** CSV / XLSX / ZIP 等，仅用于提示 */
        val format: String = "CSV",
        /** 非空表示这文件没法导入，直接展示给用户 */
        val error: String? = null,
    )

    private val timeFormats = listOf(
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.S"),
        DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss"),
    )

    fun decode(bytes: ByteArray): Pair<String, String> {
        val stripped = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            bytes.copyOfRange(3, bytes.size)
        } else {
            bytes
        }
        val utf8 = runCatching {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(stripped))
                .toString()
        }.getOrNull()
        if (utf8 != null) return utf8 to "UTF-8"
        return String(stripped, charset("GBK")) to "GBK"
    }

    fun parse(bytes: ByteArray): Result {
        val (text, charsetName) = decode(bytes)
        val result = parseText(text)
        return result.copy(charset = charsetName, format = "CSV")
    }

    fun parseText(text: String): Result {
        val lines = text.split("\r\n", "\n")
        val cells = lines.map { splitCsvLine(it) }
        return parseRows(cells)
    }

    /** 表格行 → 账单行：CSV 先按行拆单元格，Excel 直接给单元格矩阵 */
    fun parseRows(rows: List<List<String>>): Result {
        val headerIndex = rows.indexOfFirst { cells ->
            cells.any { it.contains("交易时间") } && cells.any { it.contains("金额") }
        }
        if (headerIndex < 0) {
            return Result(emptyList(), 0, "UTF-8", error = "没找到「交易时间 / 金额」表头，可能不是账单文件")
        }

        val header = rows[headerIndex]
        fun columnIndex(vararg keys: String): Int =
            header.indexOfFirst { h -> keys.any { key -> h.contains(key) } }

        val iTime = columnIndex("交易时间")
        val iMerchant = columnIndex("交易对方")
        val iItem = columnIndex("商品", "商品说明")
        val iDirection = columnIndex("收/支")
        val iAmount = columnIndex("金额")
        val iNote = columnIndex("备注")

        if (iTime < 0 || iAmount < 0) {
            return Result(emptyList(), 0, "UTF-8", error = "账单缺少「交易时间」或「金额」列")
        }

        val parsed = mutableListOf<Row>()
        var skipped = 0
        for (lineIndex in headerIndex + 1 until rows.size) {
            val cells = rows[lineIndex]
            if (cells.all { it.isBlank() }) continue
            if (cells.firstOrNull()?.startsWith("---") == true) continue
            if (cells.size <= maxOf(iTime, iAmount)) {
                skipped++
                continue
            }
            val direction = cells.getOrNull(iDirection)?.trim().orEmpty()
            val type = when (direction) {
                "收入" -> TxType.INCOME
                "支出" -> TxType.EXPENSE
                else -> {
                    skipped++
                    continue
                }
            }
            val timestamp = parseTime(cells[iTime])
            if (timestamp == null) {
                skipped++
                continue
            }
            val amount = parseAmount(cells[iAmount])
            if (amount == null || amount <= 0.0) {
                skipped++
                continue
            }
            parsed += Row(
                timestamp = timestamp,
                amount = amount,
                type = type,
                merchant = cells.getOrNull(iMerchant)?.trim().orEmpty(),
                item = cells.getOrNull(iItem)?.trim().orEmpty(),
                note = cells.getOrNull(iNote)?.trim().orEmpty(),
            )
        }
        return Result(parsed, skipped, "UTF-8")
    }

    /** 极简 CSV 行解析：支持双引号包裹、字段内逗号、"" 转义 */
    fun splitCsvLine(line: String): List<String> {
        val cells = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                inQuotes && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> {
                    sb.append('"')
                    i++
                }

                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> {
                    cells.add(sb.toString().trim())
                    sb.clear()
                }

                else -> sb.append(c)
            }
            i++
        }
        cells.add(sb.toString().trim())
        return cells
    }

    /** 兼容 "¥18.50" / "￥18.50" / "18.50" / GBK 解码后货币符号变问号 / Excel 数值单元格 */
    fun parseAmount(raw: String): Double? {
        val match = Regex("""[0-9][0-9,]*(?:\.[0-9]{1,5})?""").find(raw) ?: return null
        return match.value.replace(",", "").toDoubleOrNull()
    }

    fun parseTime(raw: String): Long? {
        val value = raw.trim()
        for (formatter in timeFormats) {
            runCatching { LocalDateTime.parse(value, formatter) }
                .getOrNull()
                ?.let { return it.atZone(Dates.zone).toInstant().toEpochMilli() }
        }
        // Excel 有时把日期存成数字序列（1899-12-30 起的天数，带小数表示时间）
        val serial = value.toDoubleOrNull()
        if (serial != null && serial > 1.0 && serial < 200000.0) {
            val whole = floor(serial).toLong()
            val fraction = serial - whole
            val dateTime = LocalDateTime.of(1899, 12, 30, 0, 0)
                .plusDays(whole)
                .plusSeconds((fraction * 86400.0).roundToLong())
            return dateTime.atZone(Dates.zone).toInstant().toEpochMilli()
        }
        return null
    }
}
