package com.pocket.ledger

import com.pocket.ledger.data.db.TransactionEntity
import com.pocket.ledger.data.model.TxSource
import com.pocket.ledger.data.model.TxStatus
import com.pocket.ledger.data.model.TxType
import com.pocket.ledger.ui.viewmodel.AccountState
import com.pocket.ledger.ui.viewmodel.ReportCalculator
import com.pocket.ledger.ui.viewmodel.ReportMode
import com.pocket.ledger.util.Dates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ReportCalculatorTest {

    private fun at(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).atTime(12, 0).atZone(Dates.zone).toInstant().toEpochMilli()

    private fun tx(amount: Double, type: TxType, timestamp: Long, category: String) =
        TransactionEntity(
            amount = amount,
            type = type,
            categoryId = 1,
            categoryName = category,
            timestamp = timestamp,
            status = TxStatus.NORMAL,
            source = TxSource.MANUAL,
        )

    @Test
    fun `年报按月分桶 收支各自累加`() {
        val data = ReportCalculator.build(
            ReportMode.YEAR,
            LocalDate.of(2026, 10, 22),
            listOf(
                tx(100.0, TxType.EXPENSE, at(2026, 1, 5), "餐饮"),
                tx(50.0, TxType.EXPENSE, at(2026, 1, 20), "交通"),
                tx(3000.0, TxType.INCOME, at(2026, 1, 1), "生活费"),
                tx(200.0, TxType.EXPENSE, at(2026, 3, 3), "购物"),
            ),
        )
        assertEquals(12, data.buckets.size)
        assertEquals(150.0, data.buckets[0].expense, 0.001)
        assertEquals(3000.0, data.buckets[0].income, 0.001)
        assertEquals(200.0, data.buckets[2].expense, 0.001)
        assertEquals(0.0, data.buckets[5].expense, 0.001)
        assertEquals(350.0, data.totalExpense, 0.001)
        assertEquals(3000.0, data.totalIncome, 0.001)
        assertEquals(2650.0, data.balance, 0.001)
        assertTrue(data.isYear)
        assertEquals(350.0 / 12.0, data.avgPerMonth, 0.001)
    }

    @Test
    fun `月报按天分桶 并且只算当月`() {
        val anchor = LocalDate.of(2026, 10, 22)
        val data = ReportCalculator.build(
            ReportMode.MONTH,
            anchor,
            listOf(
                tx(30.0, TxType.EXPENSE, at(2026, 10, 1), "餐饮"),
                tx(20.0, TxType.EXPENSE, at(2026, 10, 22), "购物"),
                tx(500.0, TxType.INCOME, at(2026, 10, 15), "红包"),
                tx(999.0, TxType.EXPENSE, at(2026, 9, 30), "其他"),
            ),
        )
        assertEquals(31, data.buckets.size)
        assertEquals(30.0, data.buckets[0].expense, 0.001)
        assertEquals(20.0, data.buckets[21].expense, 0.001)
        assertEquals(50.0, data.totalExpense, 0.001)
        assertEquals(500.0, data.totalIncome, 0.001)
        assertEquals(50.0 / 31.0, data.avgPerDay, 0.0001)
        assertEquals("2026年10月", data.title)
    }

    @Test
    fun `周报固定 7 个桶 从周一开始`() {
        // 2026-10-22 是周四
        val anchor = LocalDate.of(2026, 10, 22)
        val data = ReportCalculator.build(
            ReportMode.WEEK,
            anchor,
            listOf(
                tx(10.0, TxType.EXPENSE, at(2026, 10, 19), "餐饮"), // 周一
                tx(20.0, TxType.EXPENSE, at(2026, 10, 22), "购物"), // 周四
                tx(5.0, TxType.EXPENSE, at(2026, 10, 18), "其他"),  // 上周日，不算
            ),
        )
        assertEquals(7, data.buckets.size)
        assertEquals("周一", data.buckets[0].label)
        assertEquals("周四", data.buckets[3].label)
        assertEquals(10.0, data.buckets[0].expense, 0.001)
        assertEquals(20.0, data.buckets[3].expense, 0.001)
        assertEquals(30.0, data.totalExpense, 0.001)
    }

    @Test
    fun `分类 Top5 只算支出且按金额倒序`() {
        val data = ReportCalculator.build(
            ReportMode.MONTH,
            LocalDate.of(2026, 2, 15),
            listOf(
                tx(10.0, TxType.EXPENSE, at(2026, 2, 1), "餐饮"),
                tx(50.0, TxType.EXPENSE, at(2026, 2, 2), "购物"),
                tx(30.0, TxType.EXPENSE, at(2026, 2, 3), "餐饮"),
                tx(999.0, TxType.INCOME, at(2026, 2, 4), "生活费"),
            ),
        )
        assertEquals(listOf("购物", "餐饮"), data.topCategories.map { it.first })
        assertEquals(50.0, data.topCategories[0].second, 0.001)
        assertEquals(40.0, data.topCategories[1].second, 0.001)
    }

    @Test
    fun `最大单笔只统计窗口内支出`() {
        val data = ReportCalculator.build(
            ReportMode.MONTH,
            LocalDate.of(2026, 6, 15),
            listOf(
                tx(80.0, TxType.EXPENSE, at(2026, 6, 1), "餐饮"),
                tx(300.0, TxType.EXPENSE, at(2026, 6, 2), "购物"),
                tx(5000.0, TxType.INCOME, at(2026, 6, 3), "生活费"),
                tx(9999.0, TxType.EXPENSE, at(2026, 5, 31), "其他"),
            ),
        )
        assertEquals(300.0, data.maxSingle!!.amount, 0.001)
        assertEquals(3, data.activeDays)
    }
}

class AccountStateTest {

    @Test
    fun `账户余额等于期初加收入减支出`() {
        val account = AccountState(opening = 2000.0, totalIncome = 4.98, totalExpense = 22.50)
        assertEquals(1982.48, account.balance, 0.001)
    }

    @Test
    fun `没有期初时余额就是净现金流`() {
        val account = AccountState(opening = 0.0, totalIncome = 4.98, totalExpense = 22.50)
        assertEquals(-17.52, account.balance, 0.001)
    }
}
