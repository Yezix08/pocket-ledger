package com.pocket.ledger.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.pocket.ledger.data.model.TxSource
import com.pocket.ledger.data.model.TxStatus
import com.pocket.ledger.data.model.TxType

/** 账本：日常 / 旅行 / 装修… */
@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val archived: Boolean = false,
)

/**
 * 一笔流水。
 * amount 一律存正数，方向由 [type] 决定，避免正负号带来的聚合歧义。
 */
@Entity(
    tableName = "transactions",
    indices = [Index("timestamp"), Index("categoryId"), Index("status"), Index("bookId")],
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amount: Double,
    val type: TxType,
    val categoryId: Long,
    /** 分类名快照：分类被改名或删除后，历史账目仍然可读 */
    val categoryName: String,
    val note: String = "",
    val timestamp: Long,
    val status: TxStatus = TxStatus.NORMAL,
    val source: TxSource = TxSource.MANUAL,
    /** 自动抓取识别到的商户名，手动记账为空 */
    val merchant: String = "",
    /** 自动抓取时的原始通知文本，便于用户复核 */
    val rawText: String = "",
    /** 所属账本，默认「日常」 */
    val bookId: Long = 1L,
)

/** 分类：支出与收入各有一套，名字在同类型内唯一（全局共享，不随账本变化） */
@Entity(
    tableName = "categories",
    indices = [Index(value = ["name", "type"], unique = true), Index("type")],
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: TxType,
    val icon: String = "✨",
    val sortOrder: Int = 0,
    val isDefault: Boolean = false,
    /** 用户删除默认分类时不物理删除，避免历史账目失去引用 */
    val archived: Boolean = false,
)

/** 月度预算：一个月一行；多账本时 monthKey 用 "bookId:yyyy-MM" 编码，避免改主键 */
@Entity(tableName = "budgets")
data class BudgetEntity(
    @PrimaryKey val monthKey: String,
    val totalAmount: Double,
    val updateTime: Long,
)

/** 分类聚合结果 */
data class CategorySum(
    val categoryId: Long,
    val categoryName: String,
    val total: Double,
)

/** 日聚合结果 */
data class DaySum(
    val day: String,
    val total: Double,
)

/** 小时聚合结果（日表用），hour 为本地时区的两位小时 "00".."23" */
data class HourSum(
    val hour: String,
    val total: Double,
)

/** 区间内的支出/收入合计（日表、周表、月表共用一个 SQL） */
data class RangeTotals(
    val expense: Double,
    val income: Double,
)

/** 月度汇总（年度报表用），month 形如 "2026-10" */
data class MonthSum(
    val month: String,
    val total: Double,
)

/** 月度收入+支出双列汇总（年度报表用） */
data class MonthTotals(
    val month: String,
    val expense: Double,
    val income: Double,
)
