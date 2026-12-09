package com.pocket.ledger.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pocket.ledger.LedgerApp
import com.pocket.ledger.data.db.TransactionEntity
import com.pocket.ledger.data.model.TxType
import com.pocket.ledger.util.Dates
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

enum class ReportMode(val title: String, val short: String) {
    WEEK("本周", "周"),
    MONTH("本月", "月"),
    YEAR("本年", "年"),
}

data class ReportBucket(val label: String, val expense: Double, val income: Double)

data class ReportData(
    val title: String,
    val buckets: List<ReportBucket>,
    val totalExpense: Double,
    val totalIncome: Double,
    val topCategories: List<Pair<String, Double>>,
    val maxSingle: TransactionEntity?,
    val activeDays: Int,
    val days: Int,
    val isYear: Boolean,
) {
    val balance: Double get() = totalIncome - totalExpense
    val avgPerDay: Double get() = if (days > 0) totalExpense / days else 0.0
    val avgPerMonth: Double get() = if (isYear) totalExpense / 12.0 else 0.0
}

/** 周报 / 月报 / 年报共用的纯计算，可单测 */
object ReportCalculator {

    private val weekdayLabels = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    fun windowStart(mode: ReportMode, anchor: LocalDate): LocalDate = when (mode) {
        ReportMode.WEEK -> anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        ReportMode.MONTH -> anchor.withDayOfMonth(1)
        ReportMode.YEAR -> LocalDate.of(anchor.year, 1, 1)
    }

    fun windowEnd(mode: ReportMode, start: LocalDate): LocalDate = when (mode) {
        ReportMode.WEEK -> start.plusDays(7)
        ReportMode.MONTH -> start.plusMonths(1)
        ReportMode.YEAR -> start.plusYears(1)
    }

    fun build(mode: ReportMode, anchor: LocalDate, txs: List<TransactionEntity>): ReportData {
        val start = windowStart(mode, anchor)
        val end = windowEnd(mode, start)
        val startMs = Dates.fromLocalDate(start)
        val endMs = Dates.fromLocalDate(end)
        val inWindow = txs.filter { it.timestamp >= startMs && it.timestamp < endMs }
        val days = ChronoUnit.DAYS.between(start, end).toInt()

        val buckets = when (mode) {
            ReportMode.YEAR -> {
                (1..12).map { month ->
                    val list = inWindow.filter { Dates.localDateOf(it.timestamp).monthValue == month }
                    ReportBucket("$month", sumOf(list, TxType.EXPENSE), sumOf(list, TxType.INCOME))
                }
            }

            else -> {
                val byDate = inWindow.groupBy { Dates.dateOf(it.timestamp) }
                (0 until days).map { index ->
                    val date = start.plusDays(index.toLong())
                    val list = byDate[date.toString()].orEmpty()
                    val label = if (mode == ReportMode.WEEK) {
                        weekdayLabels[index % 7]
                    } else {
                        // 月报 30 多根柱子，只隔几个标一个，避免标签挤在一起
                        if (index == 0 || (index + 1) % 5 == 0 || index == days - 1) "${index + 1}" else ""
                    }
                    ReportBucket(label, sumOf(list, TxType.EXPENSE), sumOf(list, TxType.INCOME))
                }
            }
        }

        val title = when (mode) {
            ReportMode.WEEK -> "本周"
            ReportMode.MONTH -> "${start.year}年${start.monthValue}月"
            ReportMode.YEAR -> "${start.year}年"
        }

        val expenses = inWindow.filter { it.type == TxType.EXPENSE }
        val top = expenses.groupBy { it.categoryName }
            .map { (name, list) -> name to list.sumOf { it.amount } }
            .sortedByDescending { it.second }
            .take(5)
        val maxSingle = expenses.maxByOrNull { it.amount }
        val activeDays = inWindow.map { Dates.dateOf(it.timestamp) }.distinct().size

        return ReportData(
            title = title,
            buckets = buckets,
            totalExpense = buckets.sumOf { it.expense },
            totalIncome = buckets.sumOf { it.income },
            topCategories = top,
            maxSingle = maxSingle,
            activeDays = activeDays,
            days = days,
            isYear = mode == ReportMode.YEAR,
        )
    }

    private fun sumOf(list: List<TransactionEntity>, type: TxType): Double =
        list.filter { it.type == type }.sumOf { it.amount }
}

class ReportViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as LedgerApp).repository
    private val store = (app as LedgerApp).settings

    private val mode = MutableStateFlow(ReportMode.MONTH)
    val modeFlow: StateFlow<ReportMode> = mode.asStateFlow()

    private val anchor = MutableStateFlow(LocalDate.now())
    val anchorFlow: StateFlow<LocalDate> = anchor.asStateFlow()

    val currentBookId: StateFlow<Long> = store.settings
        .map { it.currentBookId }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1L)

    @OptIn(ExperimentalCoroutinesApi::class)
    val report: StateFlow<ReportData?> = combine(mode, anchor, currentBookId) { m, a, b -> Triple(m, a, b) }
        .flatMapLatest { (m, a, bookId) ->
            val start = Dates.fromLocalDate(ReportCalculator.windowStart(m, a))
            val end = Dates.fromLocalDate(
                ReportCalculator.windowEnd(m, ReportCalculator.windowStart(m, a)),
            )
            repo.transactionsBetween(bookId, start, end)
                .map { txs -> ReportCalculator.build(m, a, txs) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setMode(newMode: ReportMode) {
        if (mode.value == newMode) return
        mode.value = newMode
        anchor.value = LocalDate.now()
    }

    fun prev() {
        anchor.value = when (mode.value) {
            ReportMode.WEEK -> anchor.value.minusWeeks(1)
            ReportMode.MONTH -> anchor.value.minusMonths(1)
            ReportMode.YEAR -> anchor.value.minusYears(1)
        }
    }

    fun next() {
        val candidate = when (mode.value) {
            ReportMode.WEEK -> anchor.value.plusWeeks(1)
            ReportMode.MONTH -> anchor.value.plusMonths(1)
            ReportMode.YEAR -> anchor.value.plusYears(1)
        }
        if (ReportCalculator.windowStart(mode.value, candidate).isAfter(LocalDate.now())) return
        anchor.value = candidate
    }

    fun canGoNext(): Boolean {
        val candidate = when (mode.value) {
            ReportMode.WEEK -> anchor.value.plusWeeks(1)
            ReportMode.MONTH -> anchor.value.plusMonths(1)
            ReportMode.YEAR -> anchor.value.plusYears(1)
        }
        return !ReportCalculator.windowStart(mode.value, candidate).isAfter(LocalDate.now())
    }
}

data class CalendarUiState(
    val monthLabel: String = "—",
    val firstDayOffset: Int = 0,
    val daysInMonth: Int = 30,
    val expenseByDay: Map<Int, Double> = emptyMap(),
    val incomeByDay: Map<Int, Double> = emptyMap(),
    val selectedDay: Int? = null,
    val selectedItems: List<TransactionEntity> = emptyList(),
    val isCurrentMonth: Boolean = true,
)

class CalendarViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as LedgerApp).repository
    private val store = (app as LedgerApp).settings

    private val month = MutableStateFlow(LocalDate.now().withDayOfMonth(1))
    private val selected = MutableStateFlow<Int?>(null)

    val currentBookId: StateFlow<Long> = store.settings
        .map { it.currentBookId }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1L)

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<CalendarUiState> = combine(
        month,
        selected,
        currentBookId,
    ) { m, sel, bookId -> Triple(m, sel, bookId) }
        .flatMapLatest { (m, sel, bookId) ->
            val start = Dates.fromLocalDate(m)
            val end = Dates.fromLocalDate(m.plusMonths(1))
            repo.transactionsBetween(bookId, start, end).map { txs ->
                val expense = txs.filter { it.type == TxType.EXPENSE }
                    .groupBy { Dates.localDateOf(it.timestamp).dayOfMonth }
                    .mapValues { (_, list) -> list.sumOf { it.amount } }
                val income = txs.filter { it.type == TxType.INCOME }
                    .groupBy { Dates.localDateOf(it.timestamp).dayOfMonth }
                    .mapValues { (_, list) -> list.sumOf { it.amount } }
                val dayItems = if (sel == null) emptyList() else txs
                    .filter { Dates.localDateOf(it.timestamp).dayOfMonth == sel }
                    .sortedByDescending { it.timestamp }
                CalendarUiState(
                    monthLabel = "${m.year}年${m.monthValue}月",
                    firstDayOffset = m.dayOfWeek.value - 1,
                    daysInMonth = m.lengthOfMonth(),
                    expenseByDay = expense,
                    incomeByDay = income,
                    selectedDay = sel,
                    selectedItems = dayItems,
                    isCurrentMonth = m.year == LocalDate.now().year && m.monthValue == LocalDate.now().monthValue,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarUiState())

    fun prevMonth() {
        month.value = month.value.minusMonths(1)
        selected.value = null
    }

    fun nextMonth() {
        val next = month.value.plusMonths(1)
        if (next.isAfter(LocalDate.now().withDayOfMonth(1))) return
        month.value = next
        selected.value = null
    }

    fun selectDay(day: Int) {
        selected.value = if (selected.value == day) null else day
    }
}
