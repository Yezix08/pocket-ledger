package com.pocket.ledger.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.pocket.ledger.data.model.TxStatus
import com.pocket.ledger.data.model.TxType
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {

    @Insert
    suspend fun insert(item: TransactionEntity): Long

    @Insert
    suspend fun insertAll(items: List<TransactionEntity>): List<Long>

    @Update
    suspend fun update(item: TransactionEntity)

    @Delete
    suspend fun delete(item: TransactionEntity)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun byId(id: Long): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE id = :id")
    fun observeById(id: Long): Flow<TransactionEntity?>

    /** 某账本的全部记录，按时间倒序 */
    @Query("SELECT * FROM transactions WHERE bookId = :bookId ORDER BY timestamp DESC")
    fun observeAll(bookId: Long): Flow<List<TransactionEntity>>

    /** 某账本、某个时间区间（毫秒，左闭右开）内的记录 */
    @Query(
        "SELECT * FROM transactions WHERE bookId = :bookId " +
            "AND timestamp >= :start AND timestamp < :end ORDER BY timestamp DESC"
    )
    fun observeBetween(bookId: Long, start: Long, end: Long): Flow<List<TransactionEntity>>

    /** 全部待确认记录（跨账本，自动抓取可能来自任意账本） */
    @Query("SELECT * FROM transactions WHERE status = :status ORDER BY timestamp DESC")
    fun observeByStatus(status: TxStatus = TxStatus.PENDING): Flow<List<TransactionEntity>>

    @Query("SELECT COUNT(*) FROM transactions WHERE status = :status")
    fun observeCountByStatus(status: TxStatus): Flow<Int>

    /** 区间内某方向的合计 */
    @Query(
        "SELECT COALESCE(SUM(amount), 0.0) FROM transactions " +
            "WHERE bookId = :bookId AND type = :type AND timestamp >= :start AND timestamp < :end"
    )
    fun observeSum(bookId: Long, type: TxType, start: Long, end: Long): Flow<Double>

    /** 区间内按分类聚合（用于饼图） */
    @Query(
        "SELECT categoryId, categoryName, SUM(amount) AS total FROM transactions " +
            "WHERE bookId = :bookId AND type = :type AND timestamp >= :start AND timestamp < :end " +
            "GROUP BY categoryId ORDER BY total DESC"
    )
    fun observeCategorySums(bookId: Long, type: TxType, start: Long, end: Long): Flow<List<CategorySum>>

    /** 区间内按天聚合（用于折线图）。day 为本地时区的 yyyy-MM-dd */
    @Query(
        "SELECT strftime('%Y-%m-%d', timestamp / 1000, 'unixepoch', 'localtime') AS day, " +
            "SUM(amount) AS total FROM transactions " +
            "WHERE bookId = :bookId AND type = :type AND timestamp >= :start AND timestamp < :end " +
            "GROUP BY day ORDER BY day ASC"
    )
    fun observeDailySums(bookId: Long, type: TxType, start: Long, end: Long): Flow<List<DaySum>>

    /** 用于去重：最近一段时间内是否已有相同金额+来源的记录 */
    @Query(
        "SELECT COUNT(*) FROM transactions WHERE bookId = :bookId AND source = :source " +
            "AND amount = :amount AND timestamp >= :since"
    )
    suspend fun countRecent(bookId: Long, source: com.pocket.ledger.data.model.TxSource, amount: Double, since: Long): Int

    /** 更精确的去重：同金额但通知原文不同（比如连续两笔 1 元转账）不算重复 */
    @Query(
        "SELECT COUNT(*) FROM transactions WHERE bookId = :bookId AND source = :source " +
            "AND amount = :amount AND rawText = :rawText AND timestamp >= :since"
    )
    suspend fun countRecentText(
        bookId: Long,
        source: com.pocket.ledger.data.model.TxSource,
        amount: Double,
        rawText: String,
        since: Long,
    ): Int

    @Query("SELECT * FROM transactions WHERE bookId = :bookId ORDER BY timestamp DESC LIMIT :limit")
    suspend fun recent(bookId: Long, limit: Int): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE bookId = :bookId ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(bookId: Long, limit: Int): Flow<List<TransactionEntity>>

    /** 区间之前累计的「生活费」收入（保留兼容） */
    @Query(
        "SELECT COALESCE(SUM(amount), 0.0) FROM transactions " +
            "WHERE bookId = :bookId AND type = 'INCOME' AND categoryName LIKE '%生活费%' AND timestamp < :start"
    )
    fun observeLivingIncomeBefore(bookId: Long, start: Long): Flow<Double>

    /** 区间之前累计的支出 */
    @Query(
        "SELECT COALESCE(SUM(amount), 0.0) FROM transactions " +
            "WHERE bookId = :bookId AND type = 'EXPENSE' AND timestamp < :start"
    )
    fun observeExpenseBefore(bookId: Long, start: Long): Flow<Double>

    /** 区间之前的全部收入（含红包、兼职等，结余曲线用） */
    @Query(
        "SELECT COALESCE(SUM(amount), 0.0) FROM transactions " +
            "WHERE bookId = :bookId AND type = 'INCOME' AND timestamp < :start"
    )
    fun observeIncomeBefore(bookId: Long, start: Long): Flow<Double>

    /** 全历史累计收入（账户余额 = 期初 + 收入 − 支出） */
    @Query("SELECT COALESCE(SUM(amount), 0.0) FROM transactions WHERE bookId = :bookId AND type = 'INCOME'")
    fun observeAllIncome(bookId: Long): Flow<Double>

    @Query("SELECT COALESCE(SUM(amount), 0.0) FROM transactions WHERE bookId = :bookId AND type = 'EXPENSE'")
    fun observeAllExpense(bookId: Long): Flow<Double>

    // ---------- 统计：日 / 周 / 月三种区间 ----------

    @Query(
        "SELECT " +
            "COALESCE(SUM(CASE WHEN type = 'EXPENSE' THEN amount ELSE 0 END), 0.0) AS expense, " +
            "COALESCE(SUM(CASE WHEN type = 'INCOME' THEN amount ELSE 0 END), 0.0) AS income " +
            "FROM transactions WHERE bookId = :bookId AND timestamp >= :start AND timestamp < :end"
    )
    fun observeTotals(bookId: Long, start: Long, end: Long): Flow<RangeTotals>

    /** 日表：按小时聚合（0-23） */
    @Query(
        "SELECT strftime('%H', timestamp / 1000, 'unixepoch', 'localtime') AS hour, " +
            "SUM(amount) AS total FROM transactions " +
            "WHERE bookId = :bookId AND type = :type AND timestamp >= :start AND timestamp < :end " +
            "GROUP BY hour ORDER BY hour ASC"
    )
    fun observeHourlySums(bookId: Long, type: TxType, start: Long, end: Long): Flow<List<HourSum>>

    // ---------- v1.3：搜索 / 统计 / 导入去重 ----------

    @Query("SELECT * FROM transactions WHERE bookId = :bookId ORDER BY timestamp DESC")
    suspend fun all(bookId: Long): List<TransactionEntity>

    /** 导出/备份用：不管账本，全部拿出来 */
    @Query("SELECT * FROM transactions ORDER BY timestamp DESC")
    suspend fun allForBackup(): List<TransactionEntity>

    @Query(
        "SELECT COALESCE(SUM(amount), 0.0) FROM transactions " +
            "WHERE bookId = :bookId AND type = :type AND timestamp >= :start AND timestamp < :end"
    )
    suspend fun sumBetween(bookId: Long, type: TxType, start: Long, end: Long): Double

    /** 关键词搜备注/商户/分类；type 传 "ALL" 表示不限收支 */
    @Query(
        "SELECT * FROM transactions WHERE bookId = :bookId AND " +
            "(:kw = '' OR note LIKE '%' || :kw || '%' OR merchant LIKE '%' || :kw || '%' " +
            "OR categoryName LIKE '%' || :kw || '%') " +
            "AND (:type = 'ALL' OR type = :type) " +
            "ORDER BY timestamp DESC LIMIT 500"
    )
    fun search(bookId: Long, kw: String, type: String): Flow<List<TransactionEntity>>

    /** 导入账单时按 时间+金额+商户 去重 */
    @Query(
        "SELECT COUNT(*) FROM transactions WHERE bookId = :bookId " +
            "AND timestamp = :ts AND amount = :amount AND merchant = :merchant"
    )
    suspend fun countExact(bookId: Long, ts: Long, amount: Double, merchant: String): Int

    // ---------- v1.7 报表：按月聚合 ----------

    @Query(
        "SELECT strftime('%Y-%m', timestamp / 1000, 'unixepoch', 'localtime') AS month, " +
            "SUM(amount) AS total FROM transactions " +
            "WHERE bookId = :bookId AND type = :type AND timestamp >= :start AND timestamp < :end " +
            "GROUP BY month ORDER BY month ASC"
    )
    fun observeMonthlySums(bookId: Long, type: TxType, start: Long, end: Long): Flow<List<MonthSum>>

    @Query(
        "SELECT strftime('%Y-%m', timestamp / 1000, 'unixepoch', 'localtime') AS month, " +
            "COALESCE(SUM(CASE WHEN type = 'EXPENSE' THEN amount ELSE 0 END), 0.0) AS expense, " +
            "COALESCE(SUM(CASE WHEN type = 'INCOME' THEN amount ELSE 0 END), 0.0) AS income " +
            "FROM transactions WHERE bookId = :bookId AND timestamp >= :start AND timestamp < :end " +
            "GROUP BY month ORDER BY month ASC"
    )
    fun observeMonthlyTotals(bookId: Long, start: Long, end: Long): Flow<List<MonthTotals>>
}
