package com.pocket.ledger.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pocket.ledger.LedgerApp
import com.pocket.ledger.data.AppSettings
import com.pocket.ledger.data.db.BookEntity
import com.pocket.ledger.data.db.CategoryEntity
import com.pocket.ledger.data.db.CategorySum
import com.pocket.ledger.data.db.TransactionEntity
import com.pocket.ledger.data.model.RecurringRule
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
import kotlinx.coroutines.launch

class SearchViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as LedgerApp).repository
    private val store = (app as LedgerApp).settings

    private val _keyword = MutableStateFlow("")
    val keyword: StateFlow<String> = _keyword.asStateFlow()

    private val _type = MutableStateFlow<TxType?>(null)
    val typeFilter: StateFlow<TxType?> = _type.asStateFlow()

    private val currentBookId: StateFlow<Long> = store.settings
        .map { it.currentBookId }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1L)

    @OptIn(ExperimentalCoroutinesApi::class)
    val results: StateFlow<List<TransactionEntity>> =
        combine(_keyword, _type, currentBookId) { keyword, type, bookId -> Triple(keyword, type, bookId) }
            .flatMapLatest { (keyword, type, bookId) -> repo.search(bookId, keyword.trim(), type) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setKeyword(value: String) {
        _keyword.value = value
    }

    fun setType(value: TxType?) {
        _type.value = value
    }
}

class BudgetViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as LedgerApp).repository
    private val store = (app as LedgerApp).settings

    private val now = System.currentTimeMillis()
    private val monthKey = Dates.monthKeyOf(now)
    private val range = Dates.monthRange(now)
    private val start = range.first
    private val end = range.last + 1

    val settings: StateFlow<AppSettings> = store.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    val currentBookId: StateFlow<Long> = store.settings
        .map { it.currentBookId }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1L)

    @OptIn(ExperimentalCoroutinesApi::class)
    val budget: StateFlow<Double?> = currentBookId
        .flatMapLatest { bookId -> repo.budget(bookId, monthKey) }
        .map { it?.totalAmount }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val used: StateFlow<Double> = currentBookId
        .flatMapLatest { bookId -> repo.sum(bookId, TxType.EXPENSE, start, end) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0.0)

    val categories: StateFlow<List<CategoryEntity>> = repo.categoriesByType(TxType.EXPENSE)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val categorySums: StateFlow<List<CategorySum>> = currentBookId
        .flatMapLatest { bookId -> repo.categorySums(bookId, TxType.EXPENSE, start, end) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setTotalBudget(amount: Double) {
        viewModelScope.launch {
            repo.setBudget(currentBookId.value, monthKey, amount)
        }
    }

    fun setCategoryBudget(name: String, amount: Double) {
        viewModelScope.launch {
            store.setCategoryBudget(currentBookId.value, name, amount)
        }
    }
}

class RecurringViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as LedgerApp).repository
    private val store = (app as LedgerApp).settings

    val settings: StateFlow<AppSettings> = store.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    val categories: StateFlow<List<CategoryEntity>> = repo.categories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val currentBookId: StateFlow<Long> = store.settings
        .map { it.currentBookId }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1L)

    fun add(amount: Double, type: TxType, categoryName: String, note: String, dayOfMonth: Int) {
        viewModelScope.launch {
            store.addRecurringRule(
                RecurringRule(
                    id = "",
                    amount = amount,
                    type = type,
                    categoryName = categoryName,
                    note = note,
                    dayOfMonth = dayOfMonth,
                    bookId = currentBookId.value,
                ),
            )
        }
    }

    fun remove(id: String) {
        viewModelScope.launch { store.removeRecurringRule(id) }
    }
}

class BookViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as LedgerApp).repository
    private val store = (app as LedgerApp).settings

    val books: StateFlow<List<BookEntity>> = repo.books()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val currentBookId: StateFlow<Long> = store.settings
        .map { it.currentBookId }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1L)

    fun switchTo(bookId: Long) {
        viewModelScope.launch { store.setCurrentBookId(bookId) }
    }

    fun add(name: String) {
        val trimmed = name.trim().take(10)
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val id = repo.addBook(trimmed)
            if (id > 0) store.setCurrentBookId(id)
        }
    }

    fun rename(bookId: Long, name: String) {
        val trimmed = name.trim().take(10)
        if (trimmed.isEmpty()) return
        viewModelScope.launch { repo.renameBook(bookId, trimmed) }
    }

    fun archive(bookId: Long) {
        if (bookId <= 1L) return
        viewModelScope.launch {
            repo.archiveBook(bookId)
            if (currentBookId.value == bookId) store.setCurrentBookId(1L)
        }
    }
}
