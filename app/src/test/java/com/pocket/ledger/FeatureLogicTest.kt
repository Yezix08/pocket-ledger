package com.pocket.ledger

import com.pocket.ledger.data.BillCsvParser
import com.pocket.ledger.data.CsvExport
import com.pocket.ledger.data.db.TransactionEntity
import com.pocket.ledger.data.model.BudgetMath
import com.pocket.ledger.data.model.RecurringRule
import com.pocket.ledger.data.model.RecurringSchedule
import com.pocket.ledger.data.model.TxSource
import com.pocket.ledger.data.model.TxStatus
import com.pocket.ledger.data.model.TxType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BillCsvParserTest {

    private val wechatCsv = """
        微信支付账单明细,,,,,,,,
        微信昵称：[测试],,,,,,,,
        起始时间：[2026-10-01 00:00:00] 终止时间：[2026-10-31 23:59:59],,,,,,,,
        ----------------------微信支付账单明细列表--------------------
        交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注
        2026-10-01 12:00:00,商户消费,"瑞幸咖啡,北京店",生椰拿铁,支出,¥18.50,零钱,支付成功,,,
        2026-10-02 09:30:00,转账,张三,/,收入,12.00,零钱,已存入零钱,,,红包
        2026-10-03 10:00:00,商户消费,超市,牛奶,不计收支,5.00,零钱,已全额退款,,,
    """.trimIndent()

    @Test
    fun `微信账单 跳过不计收支 并解析引号内逗号`() {
        val result = BillCsvParser.parseText(wechatCsv)
        assertEquals(2, result.rows.size)
        assertEquals(1, result.skipped)
        val first = result.rows[0]
        assertEquals("瑞幸咖啡,北京店", first.merchant)
        assertEquals(18.50, first.amount, 0.001)
        assertEquals(TxType.EXPENSE, first.type)
        val second = result.rows[1]
        assertEquals("张三", second.merchant)
        assertEquals(TxType.INCOME, second.type)
        assertEquals("红包", second.note)
    }

    @Test
    fun `GBK 编码的账单也能读`() {
        val gbk = wechatCsv.toByteArray(charset("GBK"))
        val result = BillCsvParser.parse(gbk)
        assertEquals("GBK", result.charset)
        assertEquals(2, result.rows.size)
    }

    @Test
    fun `UTF-8 带 BOM 也能读`() {
        val withBom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + wechatCsv.toByteArray(Charsets.UTF_8)
        val result = BillCsvParser.parse(withBom)
        assertEquals("UTF-8", result.charset)
        assertEquals(2, result.rows.size)
    }

    @Test
    fun `不是账单文件时返回空`() {
        val result = BillCsvParser.parseText("hello,world\n1,2")
        assertTrue(result.rows.isEmpty())
    }
}

class CsvExportTest {

    @Test
    fun `导出会转义引号和逗号`() {
        val tx = TransactionEntity(
            amount = 12.5,
            type = TxType.EXPENSE,
            categoryId = 1,
            categoryName = "餐饮",
            note = "他说\"好吃,下次还来\"",
            timestamp = 1_700_000_000_000,
            status = TxStatus.NORMAL,
            source = TxSource.MANUAL,
        )
        val csv = CsvExport.build(listOf(tx), exportedAt = 1_700_000_000_000)
        assertTrue(csv.contains("\"餐饮\""))
        assertTrue(csv.contains("\"他说\"\"好吃,下次还来\"\"\""))
        assertEquals(3, csv.lines().count { it.isNotBlank() }) // 表头信息 + 列名 + 1 行
    }
}

class RecurringBudgetTest {

    @Test
    fun `周期记账到点才生成 且每月只一次`() {
        val rule = RecurringRule(
            id = "r1",
            amount = 1200.0,
            type = TxType.EXPENSE,
            categoryName = "住房",
            note = "房租",
            dayOfMonth = 5,
        )
        assertFalse(RecurringSchedule.isDue(rule, LocalDate.of(2026, 11, 4)))
        assertTrue(RecurringSchedule.isDue(rule, LocalDate.of(2026, 11, 5)))
        assertFalse(RecurringSchedule.isDue(rule.copy(lastRunMonth = "2026-11"), LocalDate.of(2026, 11, 8)))
    }

    @Test
    fun `31 号规则在 30 天的月份不会崩`() {
        val rule = RecurringRule("r2", 10.0, TxType.EXPENSE, "其他", "", 31)
        val date = LocalDate.of(2026, 4, 30)
        assertEquals(30, LocalDate.of(2026, 4, 30).lengthOfMonth())
        val ts = RecurringSchedule.dueTimestamp(rule, date)
        val back = com.pocket.ledger.util.Dates.localDateOf(ts)
        assertEquals(30, back.dayOfMonth)
    }

    @Test
    fun `预算阈值 80 和 100`() {
        assertEquals(0, BudgetMath.level(0.0, 1000.0))
        assertEquals(0, BudgetMath.level(799.9, 1000.0))
        assertEquals(1, BudgetMath.level(800.0, 1000.0))
        assertEquals(1, BudgetMath.level(999.0, 1000.0))
        assertEquals(2, BudgetMath.level(1000.0, 1000.0))
        assertEquals(0, BudgetMath.level(100.0, 0.0))
    }
}
