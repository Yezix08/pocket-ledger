package com.pocket.ledger.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pocket.ledger.LedgerApp
import com.pocket.ledger.data.db.BookEntity
import com.pocket.ledger.data.db.TransactionEntity
import com.pocket.ledger.data.model.TxType
import com.pocket.ledger.ui.components.ChartSlice
import com.pocket.ledger.ui.theme.ChartPalette
import com.pocket.ledger.util.Dates
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class DayGroup(
    val key: String,
    val label: String,
    val items: List<TransactionEntity>,
    val expense: Double,
    val income: Double,
)

data class HomeUiState(
    val monthLabel: String = "—",
    val isCurrentMonth: Boolean = true,
    val daysInMonth: Int = 30,
    val budget: Double? = null,
    val expense: Double = 0.0,
    val income: Double = 0.0,
    val pendingCount: Int = 0,
    val slices: List<ChartSlice> = emptyList(),
    val dailyExpense: List<Float> = emptyList(),
    val balance: List<Float> = emptyList(),
    val groups: List<DayGroup> = emptyList(),
    val avgPerDay: Double = 0.0,
    val today: Int = 1,
    val bookName: String = "日常",
) {
    val remaining: Double? get() = budget?.let { it - expense }
    val usedPercent: Int
        get() {
            val total = budget ?: return 0
            if (total <= 0.0) return 0
            return ((expense / total) * 100).toInt().coerceIn(0, 999)
        }

    companion object {
        val Empty = HomeUiState()
    }
}

/** 日表 / 周表 / 月表 的展示状态 */
data class StatsUiState(
    val range: StatsRange = StatsRange.MONTH,
    val rangeTitle: String = "本月",
    val expense: Double = 0.0,
    val income: Double = 0.0,
    val slices: List<ChartSlice> = emptyList(),
    val series: List<Float> = emptyList(),
    val balance: List<Float> = emptyList(),
    val xLabels: List<String> = emptyList(),
    val peak: Double = 0.0,
    val endBalance: Double = 0.0,
    val isHourly: Boolean = false,
    /** 期初与窗口内是否有过任何收入；没有时结余为负是正常的 */
    val hasIncome: Boolean = false,
)

/** 账户余额：像钱包一样，期初 + 累计收入 − 累计支出 */
data class AccountState(
    val opening: Double = 0.0,
    val totalIncome: Double = 0.0,
    val totalExpense: Double = 0.0,
) {
    val balance: Double get() = opening + totalIncome - totalExpense
}

class HomeViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as LedgerApp).repository
    private val store = (app as LedgerApp).settings
    private val month = MutableStateFlow(LocalDate.now().withDayOfMonth(1))
    private val statsRange = MutableStateFlow(StatsRange.MONTH)

    val books: StateFlow<List<BookEntity>> = repo.books()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val currentBookId: StateFlow<Long> = store.settings
        .map { it.currentBookId }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1L)

    /** 当前账本的期初余额（用于「余额 = 期初 + 收入 − 支出」） */
    @OptIn(ExperimentalCoroutinesApi::class)
    val opening: StateFlow<Double> = currentBookId
        .flatMapLatest { bookId -> store.settings.map { it.openingFor(bookId) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0.0)

    private fun openingBalance(bookId: Long): kotlinx.coroutines.flow.Flow<Double> =
        store.settings.map { it.openingFor(bookId) }

    /** 账户余额（独立于预算，跨月累计） */
    @OptIn(ExperimentalCoroutinesApi::class)
    val account: StateFlow<AccountState> = currentBookId.flatMapLatest { bookId ->
        combine(
            repo.allIncome(bookId),
            repo.allExpense(bookId),
            store.settings.map { it.openingFor(bookId) },
        ) { income, expense, opening -> AccountState(opening, income, expense) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountState())

    /** 最近几笔的「再记」候选（按 类型+分类+金额+备注 去重） */
    @OptIn(ExperimentalCoroutinesApi::class)
    val recentTemplates: StateFlow<List<TransactionEntity>> = currentBookId
        .flatMapLatest { bookId -> repo.observeRecent(bookId, 20) }
        .map { list ->
            list.distinctBy { "${it.type}|${it.categoryName}|${it.amount}|${it.note}" }.take(5)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 一键再记：把选中的那笔复制到今天 */
    fun quickAdd(tx: TransactionEntity) {
        viewModelScope.launch {
            runCatching {
                val bookId = currentBookId.value
                val entity = tx.copy(
                    id = 0,
                    timestamp = System.currentTimeMillis(),
                    status = com.pocket.ledger.data.model.TxStatus.NORMAL,
                    source = com.pocket.ledger.data.model.TxSource.MANUAL,
                    bookId = bookId,
                )
                repo.add(entity)
                val app = getApplication<android.app.Application>()
                if (entity.type == TxType.EXPENSE) {
                    com.pocket.ledger.service.BudgetAlerter.checkAfterExpense(app, repo, bookId)
                }
                com.pocket.ledger.widget.LedgerWidget.refresh(app)
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<HomeUiState> = combine(currentBookId, month) { bookId, first -> bookId to first }
        .flatMapLatest { (bookId, first) ->
            val start = Dates.fromLocalDate(first)
            val end = Dates.fromLocalDate(first.plusMonths(1))
            combine(
                repo.transactionsBetween(bookId, start, end),
                repo.budget(bookId, Dates.monthKeyOf(first)),
                repo.pendingCount(),
                repo.incomeBefore(bookId, start),
                repo.expenseBefore(bookId, start),
            ) { txs, budget, pending, incomeBefore, spentBefore ->
                buildState(first, txs, budget?.totalAmount, pending, incomeBefore, spentBefore)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState.Empty)

    @OptIn(ExperimentalCoroutinesApi::class)
    val stats: StateFlow<StatsUiState> = combine(statsRange, month, currentBookId) { range, anchor, bookId ->
        Triple(range, anchor, bookId)
    }.flatMapLatest { (range, monthAnchor, bookId) ->
        val window = StatsWindows.of(range, LocalDate.now(), monthAnchor)
        combine(
            repo.transactionsBetween(bookId, window.start, window.end),
            repo.incomeBefore(bookId, window.start),
            repo.expenseBefore(bookId, window.start),
            openingBalance(bookId),
        ) { txs, incomeBefore, spentBefore, opening ->
            val computed = StatsCalculator.compute(window, txs, incomeBefore, spentBefore, opening)
            val top = computed.categoryTotals.take(6)
            val rest = computed.categoryTotals.drop(6).sumOf { it.second }
            val slices = top.mapIndexed { index, pair ->
                ChartSlice(pair.first, pair.second, ChartPalette[index % ChartPalette.size])
            }.toMutableList()
            if (rest > 0.0) slices += ChartSlice("其他分类", rest, ChartPalette.last())
            StatsUiState(
                range = range,
                rangeTitle = window.title,
                expense = computed.expense,
                income = computed.income,
                slices = slices,
                series = computed.expenseSeries,
                balance = computed.balanceSeries,
                xLabels = StatsWindows.xLabels(window),
                peak = computed.peakExpense,
                endBalance = computed.balanceSeries.lastOrNull()?.toDouble() ?: 0.0,
                isHourly = window.kind == BucketKind.HOUR,
                hasIncome = computed.hasIncome,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsUiState())

    fun prevMonth() {
        month.value = month.value.minusMonths(1)
    }

    fun nextMonth() {
        val next = month.value.plusMonths(1)
        val current = LocalDate.now().withDayOfMonth(1)
        if (next.isAfter(current)) return
        month.value = next
    }

    fun jumpToCurrentMonth() {
        month.value = LocalDate.now().withDayOfMonth(1)
    }

    fun switchBook(bookId: Long) {
        viewModelScope.launch {
            store.setCurrentBookId(bookId)
            // 小组件显示的是"当前账本"的余额，切账本后要立刻重算
            com.pocket.ledger.widget.LedgerWidget.refresh(getApplication())
        }
    }

    fun setStatsRange(range: StatsRange) {
        statsRange.value = range
    }

    fun setOpeningBalance(amount: Double) {
        viewModelScope.launch {
            store.setOpeningBalance(currentBookId.value, amount)
            com.pocket.ledger.widget.LedgerWidget.refresh(getApplication())
        }
    }

    fun setBudget(amount: Double) {
        viewModelScope.launch {
            val bookId = currentBookId.value
            repo.setBudget(bookId, Dates.monthKeyOf(month.value), amount)
            val app = getApplication<android.app.Application>()
            com.pocket.ledger.service.BudgetAlerter.checkAfterExpense(app, repo, bookId)
            com.pocket.ledger.widget.LedgerWidget.refresh(app)
        }
    }

    private fun buildState(
        first: LocalDate,
        txs: List<TransactionEntity>,
        budget: Double?,
        pendingCount: Int,
        incomeBefore: Double,
        spentBefore: Double,
    ): HomeUiState {
        val days = first.lengthOfMonth()
        val expensePerDay = DoubleArray(days)
        val incomePerDay = DoubleArray(days)
        var expenseTotal = 0.0
        var incomeTotal = 0.0

        txs.forEach { tx ->
            if (tx.type == TxType.EXPENSE) expenseTotal += tx.amount else incomeTotal += tx.amount
            val d = Dates.localDateOf(tx.timestamp)
            if (d.year == first.year && d.monthValue == first.monthValue) {
                val idx = d.dayOfMonth - 1
                if (idx in 0 until days) {
                    if (tx.type == TxType.EXPENSE) {
                        expensePerDay[idx] += tx.amount
                    } else {
                        incomePerDay[idx] += tx.amount
                    }
                }
            }
        }

        var balance = incomeBefore - spentBefore
        val dailyExpense = ArrayList<Float>(days)
        val balanceSeries = ArrayList<Float>(days)
        for (i in 0 until days) {
            balance = balance + incomePerDay[i] - expensePerDay[i]
            dailyExpense.add(expensePerDay[i].toFloat())
            balanceSeries.add(balance.toFloat())
        }

        val byCategory = txs.filter { it.type == TxType.EXPENSE }
            .groupBy { it.categoryName }
            .map { (name, list) -> name to list.sumOf { it.amount } }
            .sortedByDescending { it.second }
        val top = byCategory.take(6)
        val restSum = byCategory.drop(6).sumOf { it.second }
        val slices = top.mapIndexed { index, pair ->
            ChartSlice(pair.first, pair.second, ChartPalette[index % ChartPalette.size])
        }.toMutableList()
        if (restSum > 0.0) slices += ChartSlice("其他分类", restSum, ChartPalette.last())

        val groups = txs.groupBy { Dates.dateOf(it.timestamp) }
            .entries
            .sortedByDescending { it.key }
            .map { entry ->
                val items = entry.value.sortedByDescending { it.timestamp }
                DayGroup(
                    key = entry.key,
                    label = Dates.relativeDay(items.first().timestamp),
                    items = items,
                    expense = items.filter { it.type == TxType.EXPENSE }.sumOf { it.amount },
                    income = items.filter { it.type == TxType.INCOME }.sumOf { it.amount },
                )
            }

        val today = LocalDate.now()
        val divisor = if (first.year == today.year && first.monthValue == today.monthValue) {
            today.dayOfMonth.coerceAtLeast(1)
        } else {
            days
        }

        return HomeUiState(
            monthLabel = "${first.year}年${first.monthValue}月",
            isCurrentMonth = first.year == today.year && first.monthValue == today.monthValue,
            daysInMonth = days,
            budget = budget,
            expense = expenseTotal,
            income = incomeTotal,
            pendingCount = pendingCount,
            slices = slices,
            dailyExpense = dailyExpense,
            balance = balanceSeries,
            groups = groups,
            avgPerDay = if (divisor > 0) expenseTotal / divisor else 0.0,
            today = today.dayOfMonth,
        )
    }
}
