package com.pocket.ledger

import com.pocket.ledger.data.db.TransactionEntity
import com.pocket.ledger.data.model.TxSource
import com.pocket.ledger.data.model.TxStatus
import com.pocket.ledger.data.model.TxType
import com.pocket.ledger.service.capture.CaptureMapper
import com.pocket.ledger.service.capture.ParsedPayment
import com.pocket.ledger.ui.viewmodel.StatsCalculator
import com.pocket.ledger.ui.viewmodel.StatsRange
import com.pocket.ledger.ui.viewmodel.StatsWindows
import com.pocket.ledger.util.Dates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StatsCalculatorTest {

    private fun at(date: LocalDate, hour: Int, minute: Int = 0): Long =
        date.atTime(hour, minute).atZone(Dates.zone).toInstant().toEpochMilli()

    private fun tx(
        amount: Double,
        type: TxType,
        timestamp: Long,
        category: String = "餐饮",
    ) = TransactionEntity(
        amount = amount,
        type = type,
        categoryId = 1L,
        categoryName = category,
        timestamp = timestamp,
        status = TxStatus.NORMAL,
        source = TxSource.MANUAL,
    )

    @Test
    fun `日表 24 个桶 且能判断落点`() {
        val today = LocalDate.now()
        val window = StatsWindows.of(StatsRange.DAY, today, today)
        assertEquals(24, window.buckets)
        assertEquals(0, StatsWindows.bucketIndex(window, at(today, 0, 5)))
        assertEquals(23, StatsWindows.bucketIndex(window, at(today, 23, 59)))
        assertEquals(-1, StatsWindows.bucketIndex(window, at(today.minusDays(1), 12)))
    }

    @Test
    fun `日表 支出按小时归位`() {
        val today = LocalDate.now()
        val window = StatsWindows.of(StatsRange.DAY, today, today)
        val txs = listOf(
            tx(10.0, TxType.EXPENSE, at(today, 9)),
            tx(5.0, TxType.EXPENSE, at(today, 9, 30)),
            tx(7.0, TxType.EXPENSE, at(today, 20)),
        )
        val computed = StatsCalculator.compute(window, txs, 0.0, 0.0)
        assertEquals(22.0, computed.expense, 0.001)
        assertEquals(15.0f, computed.expenseSeries[9], 0.001f)
        assertEquals(7.0f, computed.expenseSeries[20], 0.001f)
        assertEquals(0.0f, computed.expenseSeries[3], 0.001f)
    }

    @Test
    fun `周表 从周一算起 共 7 个桶`() {
        val today = LocalDate.now()
        val window = StatsWindows.of(StatsRange.WEEK, today, today)
        assertEquals(7, window.buckets)
        assertEquals(0, StatsWindows.bucketIndex(window, at(window.anchor, 12)))
        assertEquals(6, StatsWindows.bucketIndex(window, at(window.anchor.plusDays(6), 12)))
        assertEquals(-1, StatsWindows.bucketIndex(window, at(window.anchor.plusDays(7), 12)))
    }

    @Test
    fun `月表桶数等于当月天数`() {
        val window = StatsWindows.of(StatsRange.MONTH, LocalDate.now(), LocalDate.of(2026, 2, 15))
        assertEquals(28, window.buckets)
        assertEquals("2026年2月", window.title)
    }

    @Test
    fun `余额按 生活费收入 减 支出 滚动`() {
        val anchor = LocalDate.of(2026, 11, 1)
        val window = StatsWindows.of(StatsRange.MONTH, anchor, anchor)
        val txs = listOf(
            tx(2000.0, TxType.INCOME, at(anchor, 10), category = "生活费"),
            tx(100.0, TxType.EXPENSE, at(anchor.plusDays(1), 10)),
            tx(50.0, TxType.EXPENSE, at(anchor.plusDays(2), 10)),
        )
        val computed = StatsCalculator.compute(window, txs, 1000.0, 0.0)
        assertEquals(3000f, computed.balanceSeries[0], 0.01f)
        assertEquals(2900f, computed.balanceSeries[1], 0.01f)
        assertEquals(2850f, computed.balanceSeries[2], 0.01f)
        assertEquals(150.0, computed.expense, 0.001)
        assertEquals(2000.0, computed.income, 0.001)
    }

    @Test
    fun `分类合计按金额倒序`() {
        val anchor = LocalDate.of(2026, 11, 1)
        val window = StatsWindows.of(StatsRange.MONTH, anchor, anchor)
        val txs = listOf(
            tx(10.0, TxType.EXPENSE, at(anchor, 9), category = "餐饮"),
            tx(40.0, TxType.EXPENSE, at(anchor, 10), category = "购物"),
            tx(20.0, TxType.EXPENSE, at(anchor, 11), category = "餐饮"),
        )
        val computed = StatsCalculator.compute(window, txs, 0.0, 0.0)
        assertEquals(2, computed.categoryTotals.size)
        assertEquals("购物", computed.categoryTotals[0].first)
        assertEquals(40.0, computed.categoryTotals[0].second, 0.001)
        assertEquals("餐饮", computed.categoryTotals[1].first)
        assertEquals(30.0, computed.categoryTotals[1].second, 0.001)
    }

    @Test
    fun `窗口外的记录不计入合计`() {
        val anchor = LocalDate.of(2026, 11, 1)
        val window = StatsWindows.of(StatsRange.MONTH, anchor, anchor)
        val txs = listOf(
            tx(10.0, TxType.EXPENSE, at(anchor.minusDays(1), 9)),
            tx(5.0, TxType.EXPENSE, at(anchor, 9)),
        )
        val computed = StatsCalculator.compute(window, txs, 0.0, 0.0)
        // 窗口外那条既不计入合计，也不进桶
        assertEquals(5.0, computed.expense, 0.001)
        assertEquals(5.0f, computed.expenseSeries[0], 0.001f)
    }

    @Test
    fun `期初余额会加进结余`() {
        val anchor = LocalDate.of(2026, 11, 1)
        val window = StatsWindows.of(StatsRange.MONTH, anchor, anchor)
        val txs = listOf(
            tx(30.0, TxType.EXPENSE, at(anchor, 9), category = "餐饮"),
        )
        val computed = StatsCalculator.compute(window, txs, 0.0, 0.0, openingBalance = 1000.0)
        assertEquals(970f, computed.balanceSeries.last(), 0.01f)
    }

    @Test
    fun `没有生活费收入时 结余为负但曲线仍然有效`() {
        val anchor = LocalDate.of(2026, 11, 1)
        val window = StatsWindows.of(StatsRange.MONTH, anchor, anchor)
        val txs = listOf(tx(12.5, TxType.EXPENSE, at(anchor, 10)))
        val computed = StatsCalculator.compute(window, txs, 0.0, 0.0)
        assertEquals(0.0, computed.incomeInWindow, 0.001)
        assertFalse(computed.hasIncome)
        assertTrue(computed.balanceSeries.all { it <= 0f })
        assertEquals(-12.5f, computed.balanceSeries.last(), 0.01f)
    }

    @Test
    fun `任何收入都会进结余 不只是生活费`() {
        val anchor = LocalDate.of(2026, 11, 1)
        val window = StatsWindows.of(StatsRange.MONTH, anchor, anchor)
        val txs = listOf(
            tx(100.0, TxType.INCOME, at(anchor, 9), category = "红包"),
            tx(30.0, TxType.EXPENSE, at(anchor.plusDays(1), 9), category = "餐饮"),
        )
        val computed = StatsCalculator.compute(window, txs, 1000.0, 0.0)
        assertTrue(computed.hasIncome)
        assertEquals(100.0, computed.incomeInWindow, 0.001)
        // 期初 1000 + 红包 100 - 支出 30
        assertEquals(1070f, computed.balanceSeries.last(), 0.01f)
    }

    @Test
    fun `有生活费收入时 余额线从正数开始`() {
        val anchor = LocalDate.of(2026, 11, 1)
        val window = StatsWindows.of(StatsRange.MONTH, anchor, anchor)
        val txs = listOf(
            tx(1000.0, TxType.INCOME, at(anchor, 9), category = "生活费"),
            tx(12.5, TxType.EXPENSE, at(anchor.plusDays(2), 9)),
        )
        val computed = StatsCalculator.compute(window, txs, 0.0, 0.0)
        assertEquals(1000.0, computed.incomeInWindow, 0.001)
        assertEquals(987.5f, computed.balanceSeries.last(), 0.01f)
    }

    @Test
    fun `x 轴标签随粒度变化`() {
        val today = LocalDate.now()
        assertEquals(5, StatsWindows.xLabels(StatsWindows.of(StatsRange.DAY, today, today)).size)
        assertEquals(
            listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日"),
            StatsWindows.xLabels(StatsWindows.of(StatsRange.WEEK, today, today)),
        )
        assertTrue(StatsWindows.xLabels(StatsWindows.of(StatsRange.MONTH, today, today)).isNotEmpty())
    }
}

class CaptureMapperTest {

    private fun parsed(
        amount: Double?,
        merchant: String,
        pending: Boolean,
    ) = ParsedPayment(
        amount = amount,
        type = TxType.EXPENSE,
        merchant = merchant,
        categoryName = "餐饮",
        pending = pending,
        reason = if (pending) "未识别商户" else "自动识别",
        rawText = "微信支付 已支付 ¥12.50 收款方: 瑞幸咖啡",
        source = TxSource.AUTO_WECHAT,
    )

    @Test
    fun `商户名写入备注`() {
        val entity = CaptureMapper.toEntity(parsed(12.5, "瑞幸咖啡", false), 1L, "餐饮", 1000L)
        assertEquals("瑞幸咖啡", entity.note)
        assertEquals("瑞幸咖啡", entity.merchant)
        assertEquals(TxStatus.NORMAL, entity.status)
        assertEquals(12.5, entity.amount, 0.001)
    }

    @Test
    fun `PENDING 也把商户留在备注里`() {
        val entity = CaptureMapper.toEntity(parsed(12.5, "瑞幸咖啡", true), 1L, "餐饮", 1000L)
        assertEquals("瑞幸咖啡", entity.note)
        assertEquals(TxStatus.PENDING, entity.status)
    }

    @Test
    fun `没识别出商户时备注为空 不硬塞文案`() {
        val entity = CaptureMapper.toEntity(parsed(8.0, "", true), 1L, "其他", 1000L)
        assertEquals("", entity.note)
        assertEquals("", entity.merchant)
    }

    @Test
    fun `金额为空时按 0 元记录 不崩溃`() {
        val entity = CaptureMapper.toEntity(parsed(null, "", true), 1L, "其他", 1000L)
        assertEquals(0.0, entity.amount, 0.001)
        assertEquals(TxStatus.PENDING, entity.status)
    }
}
