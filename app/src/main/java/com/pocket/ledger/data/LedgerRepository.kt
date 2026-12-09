package com.pocket.ledger.data

import com.pocket.ledger.data.db.BookDao
import com.pocket.ledger.data.db.BookEntity
import com.pocket.ledger.data.db.BudgetDao
import com.pocket.ledger.data.db.BudgetEntity
import com.pocket.ledger.data.db.CategoryDao
import com.pocket.ledger.data.db.CategoryEntity
import com.pocket.ledger.data.db.CategorySum
import com.pocket.ledger.data.db.DaySum
import com.pocket.ledger.data.db.HourSum
import com.pocket.ledger.data.db.MonthSum
import com.pocket.ledger.data.db.MonthTotals
import com.pocket.ledger.data.db.RangeTotals
import com.pocket.ledger.data.db.TransactionDao
import com.pocket.ledger.data.db.TransactionEntity
import com.pocket.ledger.data.model.TxStatus
import com.pocket.ledger.data.model.TxType
import kotlinx.coroutines.flow.Flow

class LedgerRepository(
    private val txDao: TransactionDao,
    private val catDao: CategoryDao,
    private val budgetDao: BudgetDao,
    private val bookDao: BookDao,
) {

    // ---------- 账本 ----------
    fun books(): Flow<List<BookEntity>> = bookDao.observeActive()

    suspend fun bookById(id: Long): BookEntity? = bookDao.byId(id)

    suspend fun addBook(name: String): Long = bookDao.insert(BookEntity(name = name))

    suspend fun renameBook(id: Long, name: String) = bookDao.rename(id, name)

    suspend fun archiveBook(id: Long) = bookDao.archive(id)

    suspend fun bookTxCount(bookId: Long): Int = bookDao.txCount(bookId)

    suspend fun bookCount(): Int = bookDao.count()

    // ---------- 流水 ----------
    fun transactions(bookId: Long): Flow<List<TransactionEntity>> = txDao.observeAll(bookId)

    fun transactionsBetween(bookId: Long, start: Long, end: Long): Flow<List<TransactionEntity>> =
        txDao.observeBetween(bookId, start, end)

    fun transactionsByStatus(status: TxStatus): Flow<List<TransactionEntity>> =
        txDao.observeByStatus(status)

    fun pendingCount(): Flow<Int> = txDao.observeCountByStatus(TxStatus.PENDING)

    fun sum(bookId: Long, type: TxType, start: Long, end: Long): Flow<Double> =
        txDao.observeSum(bookId, type, start, end)

    fun categorySums(bookId: Long, type: TxType, start: Long, end: Long): Flow<List<CategorySum>> =
        txDao.observeCategorySums(bookId, type, start, end)

    fun dailySums(bookId: Long, type: TxType, start: Long, end: Long): Flow<List<DaySum>> =
        txDao.observeDailySums(bookId, type, start, end)

    fun hourlySums(bookId: Long, type: TxType, start: Long, end: Long): Flow<List<HourSum>> =
        txDao.observeHourlySums(bookId, type, start, end)

    fun totals(bookId: Long, start: Long, end: Long): Flow<RangeTotals> =
        txDao.observeTotals(bookId, start, end)

    /** 报表：按月的收入/支出双列 */
    fun monthlyTotals(bookId: Long, start: Long, end: Long): Flow<List<MonthTotals>> =
        txDao.observeMonthlyTotals(bookId, start, end)

    fun monthlySums(bookId: Long, type: TxType, start: Long, end: Long): Flow<List<MonthSum>> =
        txDao.observeMonthlySums(bookId, type, start, end)

    fun observeById(id: Long): Flow<TransactionEntity?> = txDao.observeById(id)

    suspend fun byId(id: Long): TransactionEntity? = txDao.byId(id)

    suspend fun add(transaction: TransactionEntity): Long = txDao.insert(transaction)

    suspend fun update(transaction: TransactionEntity) = txDao.update(transaction)

    suspend fun delete(transaction: TransactionEntity) = txDao.delete(transaction)

    suspend fun deleteById(id: Long) = txDao.deleteById(id)

    suspend fun countRecent(bookId: Long, source: com.pocket.ledger.data.model.TxSource, amount: Double, since: Long): Int =
        txDao.countRecent(bookId, source, amount, since)

    suspend fun countRecentText(
        bookId: Long,
        source: com.pocket.ledger.data.model.TxSource,
        amount: Double,
        rawText: String,
        since: Long,
    ): Int = txDao.countRecentText(bookId, source, amount, rawText, since)

    suspend fun recent(bookId: Long, limit: Int): List<TransactionEntity> = txDao.recent(bookId, limit)

    fun observeRecent(bookId: Long, limit: Int): Flow<List<TransactionEntity>> =
        txDao.observeRecent(bookId, limit)

    fun livingIncomeBefore(bookId: Long, start: Long): Flow<Double> =
        txDao.observeLivingIncomeBefore(bookId, start)

    fun expenseBefore(bookId: Long, start: Long): Flow<Double> =
        txDao.observeExpenseBefore(bookId, start)

    fun incomeBefore(bookId: Long, start: Long): Flow<Double> = txDao.observeIncomeBefore(bookId, start)

    fun allIncome(bookId: Long): Flow<Double> = txDao.observeAllIncome(bookId)

    fun allExpense(bookId: Long): Flow<Double> = txDao.observeAllExpense(bookId)

    suspend fun all(bookId: Long): List<TransactionEntity> = txDao.all(bookId)

    suspend fun allForBackup(): List<TransactionEntity> = txDao.allForBackup()

    suspend fun sumBetween(bookId: Long, type: TxType, start: Long, end: Long): Double =
        txDao.sumBetween(bookId, type, start, end)

    fun search(bookId: Long, keyword: String, typeFilter: TxType?): Flow<List<TransactionEntity>> =
        txDao.search(bookId, keyword, typeFilter?.name ?: "ALL")

    suspend fun countExact(bookId: Long, timestamp: Long, amount: Double, merchant: String): Int =
        txDao.countExact(bookId, timestamp, amount, merchant)

    // ---------- 分类（全局共享） ----------
    fun categories(): Flow<List<CategoryEntity>> = catDao.observeActive()

    fun categoriesByType(type: TxType): Flow<List<CategoryEntity>> = catDao.observeByType(type)

    suspend fun categoriesOf(type: TxType): List<CategoryEntity> = catDao.byType(type)

    suspend fun categoryByName(name: String, type: TxType): CategoryEntity? = catDao.byName(name, type)

    suspend fun categoryById(id: Long): CategoryEntity? = catDao.byId(id)

    suspend fun ensureCategory(name: String, type: TxType, icon: String = "✨"): CategoryEntity {
        catDao.byName(name, type)?.let { existing ->
            if (!existing.archived) return existing
            val revived = existing.copy(archived = false)
            catDao.update(revived)
            return revived
        }
        val order = catDao.byType(type).size
        val created = CategoryEntity(name = name, type = type, icon = icon, sortOrder = order, isDefault = false)
        val id = catDao.insert(created)
        return catDao.byName(name, type) ?: created.copy(id = if (id > 0) id else 0)
    }

    suspend fun addCategory(category: CategoryEntity): Long = catDao.insert(category)

    suspend fun updateCategory(category: CategoryEntity) = catDao.update(category)

    suspend fun archiveCategory(id: Long) = catDao.archive(id)

    suspend fun renameCategory(id: Long, name: String, icon: String) = catDao.rename(id, name, icon)

    suspend fun categoryCount(): Int = catDao.count()

    // ---------- 预算（按账本拆开，key = "bookId|yyyy-MM"） ----------
    fun budget(bookId: Long, monthKey: String): Flow<BudgetEntity?> =
        budgetDao.observe(budgetKey(bookId, monthKey))

    suspend fun budgetOf(bookId: Long, monthKey: String): BudgetEntity? =
        budgetDao.get(budgetKey(bookId, monthKey))

    suspend fun setBudget(bookId: Long, monthKey: String, amount: Double) {
        budgetDao.upsert(
            BudgetEntity(
                monthKey = budgetKey(bookId, monthKey),
                totalAmount = amount,
                updateTime = System.currentTimeMillis(),
            ),
        )
    }

    private fun budgetKey(bookId: Long, monthKey: String): String = "$bookId|$monthKey"
}
