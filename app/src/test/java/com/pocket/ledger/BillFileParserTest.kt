package com.pocket.ledger

import com.pocket.ledger.data.BillFileParser
import com.pocket.ledger.data.model.TxType
import com.pocket.ledger.util.Dates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 账单文件入口测试：CSV / 裸 xlsx / zip 里装 csv / zip 里装 xlsx / 旧版 xls。
 * xlsx 解析用 android.util.Xml，所以跑在 Robolectric 里。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BillFileParserTest {

    private val header = listOf("交易时间", "交易对方", "商品", "收/支", "金额", "备注")

    private fun zipOf(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content)
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun zipOfText(entries: Map<String, String>): ByteArray =
        zipOf(entries.mapValues { it.value.toByteArray(Charsets.UTF_8) })

    private fun buildXlsx(shared: List<String>, sheetRows: String): ByteArray {
        val sharedXml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?><sst count="${shared.size}">""")
            shared.forEach { append("<si><t>").append(it).append("</t></si>") }
            append("</sst>")
        }
        val sheetXml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?><worksheet><sheetData>""")
            append(sheetRows)
            append("</sheetData></worksheet>")
        }
        return zipOfText(
            mapOf(
                "[Content_Types].xml" to "<?xml version=\"1.0\" encoding=\"UTF-8\"?>",
                "xl/sharedStrings.xml" to sharedXml,
                "xl/worksheets/sheet1.xml" to sheetXml,
            ),
        )
    }

    private fun headerRowXml(): String = buildString {
        append("<row r=\"1\">")
        header.forEachIndexed { index, _ ->
            append("<c r=\"${'A' + index}1\" t=\"s\"><v>$index</v></c>")
        }
        append("</row>")
    }

    @Test
    fun `裸 xlsx 能解析出支出行 数字日期也能转`() {
        val shared = header + listOf("张三", "午饭", "支出")
        val rows = headerRowXml() + buildString {
            append("<row r=\"2\">")
            append("<c r=\"A2\"><v>45292.5</v></c>") // 2024-01-01 12:00（Excel 日期序列）
            append("<c r=\"B2\" t=\"s\"><v>6</v></c>")
            append("<c r=\"C2\" t=\"s\"><v>7</v></c>")
            append("<c r=\"D2\" t=\"s\"><v>8</v></c>")
            append("<c r=\"E2\"><v>18.5</v></c>")
            append("<c r=\"F2\" t=\"inlineStr\"><is><t>午饭</t></is></c>")
            append("</row>")
        }
        val result = BillFileParser.parse(buildXlsx(shared, rows))

        assertNull(result.error)
        assertEquals("XLSX", result.format)
        assertEquals(1, result.rows.size)
        val row = result.rows[0]
        assertEquals(TxType.EXPENSE, row.type)
        assertEquals(18.5, row.amount, 0.001)
        assertEquals("张三", row.merchant)
        val expected = LocalDateTime.of(2024, 1, 1, 12, 0)
            .atZone(Dates.zone).toInstant().toEpochMilli()
        assertEquals(expected, row.timestamp)
    }

    @Test
    fun `zip 里装 csv 能直接导入`() {
        val csv = """
            支付宝交易记录明细查询
            交易时间,交易对方,商品,收/支,金额,备注
            2024-01-01 12:00:00,张三,午饭,支出,18.50,备注
        """.trimIndent()
        val result = BillFileParser.parse(zipOfText(mapOf("alipay_record.csv" to csv)))

        assertNull(result.error)
        assertEquals("CSV(压缩包)", result.format)
        assertEquals(1, result.rows.size)
        assertEquals(18.5, result.rows[0].amount, 0.001)
    }

    @Test
    fun `zip 里装 xlsx 也能导入`() {
        val sheetRows = headerRowXml() + buildString {
            append("<row r=\"2\">")
            append("<c r=\"A2\" t=\"inlineStr\"><is><t>2024-01-02 08:30:00</t></is></c>")
            append("<c r=\"B2\" t=\"inlineStr\"><is><t>面馆</t></is></c>")
            append("<c r=\"C2\" t=\"inlineStr\"><is><t>早饭</t></is></c>")
            append("<c r=\"D2\" t=\"inlineStr\"><is><t>支出</t></is></c>")
            append("<c r=\"E2\"><v>9.9</v></c>")
            append("<c r=\"F2\" t=\"inlineStr\"><is><t>微信</t></is></c>")
            append("</row>")
        }
        val xlsxBytes = buildXlsx(header, sheetRows)
        val result = BillFileParser.parse(zipOf(mapOf("账单.xlsx" to xlsxBytes)))

        assertNull(result.error)
        assertEquals("XLSX(压缩包)", result.format)
        assertEquals(1, result.rows.size)
        assertEquals(9.9, result.rows[0].amount, 0.001)
        assertEquals("面馆", result.rows[0].merchant)
        assertEquals("微信", result.rows[0].note)
    }

    @Test
    fun `旧版 xls 给出明确提示`() {
        val bytes = byteArrayOf(
            0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(),
            0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte(),
        ) + ByteArray(64)
        val result = BillFileParser.parse(bytes)
        assertNotNull(result.error)
        assertTrue(result.error!!.contains("xls"))
        assertTrue(result.rows.isEmpty())
    }

    @Test
    fun `普通 csv 仍然走原路径`() {
        val csv = """
            说明第一行
            交易时间,交易对方,商品,收/支,金额,备注
            2024-03-05 09:00:00,便利店,饮料,支出,5.50,
            2024-03-06 10:00:00,公司,工资,收入,3000,三月
        """.trimIndent()
        val result = BillFileParser.parse(csv.toByteArray(Charsets.UTF_8))
        assertNull(result.error)
        assertEquals("CSV", result.format)
        assertEquals(2, result.rows.size)
        assertEquals(TxType.INCOME, result.rows[1].type)
        assertEquals(3000.0, result.rows[1].amount, 0.001)
    }
}
