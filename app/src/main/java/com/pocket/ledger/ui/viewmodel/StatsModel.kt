package com.pocket.ledger.ui.viewmodel

import com.pocket.ledger.data.db.TransactionEntity
import com.pocket.ledger.data.model.TxType
import com.pocket.ledger.util.Dates
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

enum class StatsRange(val label: String, val short: String) {
    DAY("日表", "日"),
    WEEK("周表", "周"),
    MONTH("月表", "月"),
}

enum class BucketKind { HOUR, DAY }

/** 一个统计窗口：日表=今天 24 小时；周表=本周一~周日；月表=当月每天 */
data class StatsWindow(
    val range: StatsRange,
    val anchor: LocalDate,
    val start: Long,
    val end: Long,
    val buckets: Int,
    val kind: BucketKind,
    val title: String,
)

data class StatsComputation(
    val expense: Double,
    val income: Double,
    /** 每个桶的支出金额 */
    val expenseSeries: List<Float>,
    /** 每个桶结束时点的累计结余（全部收入 − 全部支出） */
    val balanceSeries: List<Float>,
    /** 分类合计（已按金额倒序） */
    val categoryTotals: List<Pair<String, Double>>,
    val peakExpense: Double,
    /** 窗口内收入合计 */
    val incomeInWindow: Double,
    /** 期初 + 窗口内是否有过任何收入；没有时结余为负是正常的 */
    val hasIncome: Boolean,
)

object StatsWindows {

    fun of(range: StatsRange, today: LocalDate, monthAnchor: LocalDate): StatsWindow = when (range) {
        StatsRange.DAY -> {
            val start = Dates.fromLocalDate(today)
            val end = Dates.fromLocalDate(today.plusDays(1))
            StatsWindow(range, today, start, end, 24, BucketKind.HOUR, "今天")
        }

        StatsRange.WEEK -> {
            val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val start = Dates.fromLocalDate(monday)
            val end = Dates.fromLocalDate(monday.plusDays(7))
            StatsWindow(range, monday, start, end, 7, BucketKind.DAY, "本周")
        }

        StatsRange.MONTH -> {
            val first = LocalDate.of(monthAnchor.year, monthAnchor.monthValue, 1)
            val start = Dates.fromLocalDate(first)
            val end = Dates.fromLocalDate(first.plusMonths(1))
            StatsWindow(
                range = range,
                anchor = first,
                start = start,
                end = end,
                buckets = first.lengthOfMonth(),
                kind = BucketKind.DAY,
                title = "${first.year}年${first.monthValue}月",
            )
        }
    }

    /** 时间戳落进第几个桶；不在窗口内返回 -1 */
    fun bucketIndex(window: StatsWindow, millis: Long): Int {
        if (millis < window.start || millis >= window.end) return -1
        return when (window.kind) {
            BucketKind.HOUR -> Dates.localDateTimeOf(millis).hour
            BucketKind.DAY -> ChronoUnit.DAYS.between(window.anchor, Dates.localDateOf(millis)).toInt()
        }
    }

    fun xLabels(window: StatsWindow): List<String> = when (window.kind) {
        BucketKind.HOUR -> listOf("0时", "6时", "12时", "18时", "23时")
        BucketKind.DAY -> if (window.range == StatsRange.WEEK) {
            listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
        } else {
            listOf("1", "5", "10", "15", "20", "25", window.buckets.toString())
        }
    }
}

object StatsCalculator {

    fun compute(
        window: StatsWindow,
        txs: List<TransactionEntity>,
        incomeBefore: Double,
        spentBefore: Double,
        openingBalance: Double = 0.0,
    ): StatsComputation {
        val expensePerBucket = DoubleArray(window.buckets)
        val incomePerBucket = DoubleArray(window.buckets)
        var expenseTotal = 0.0
        var incomeTotal = 0.0

        txs.forEach { tx ->
            val index = StatsWindows.bucketIndex(window, tx.timestamp)
            if (index !in 0 until window.buckets) return@forEach
            if (tx.type == TxType.EXPENSE) {
                expenseTotal += tx.amount
                expensePerBucket[index] += tx.amount
            } else {
                incomeTotal += tx.amount
                incomePerBucket[index] += tx.amount
            }
        }

        // 余额 = 期初余额 + 期初前的净收入 + 窗口内逐桶净收入
        var balance = openingBalance + incomeBefore - spentBefore
        val expenseSeries = ArrayList<Float>(window.buckets)
        val balanceSeries = ArrayList<Float>(window.buckets)
        for (i in 0 until window.buckets) {
            balance = balance + incomePerBucket[i] - expensePerBucket[i]
            expenseSeries.add(expensePerBucket[i].toFloat())
            balanceSeries.add(balance.toFloat())
        }

        val categoryTotals = txs.filter { it.type == TxType.EXPENSE }
            .groupBy { it.categoryName }
            .map { (name, list) -> name to list.sumOf { it.amount } }
            .sortedByDescending { it.second }

        return StatsComputation(
            expense = expenseTotal,
            income = incomeTotal,
            expenseSeries = expenseSeries,
            balanceSeries = balanceSeries,
            categoryTotals = categoryTotals,
            peakExpense = expenseSeries.maxOrNull()?.toDouble() ?: 0.0,
            incomeInWindow = incomeTotal,
            hasIncome = incomeBefore > 0.0 || incomeTotal > 0.0,
        )
    }
}
