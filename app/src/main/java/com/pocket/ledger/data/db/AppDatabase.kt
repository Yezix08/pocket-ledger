package com.pocket.ledger.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.pocket.ledger.data.model.TxType

@Database(
    entities = [TransactionEntity::class, CategoryEntity::class, BudgetEntity::class, BookEntity::class],
    version = 2,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun transactionDao(): TransactionDao
    abstract fun categoryDao(): CategoryDao
    abstract fun budgetDao(): BudgetDao
    abstract fun bookDao(): BookDao

    companion object {
        private const val DB_NAME = "ledger.db"

        const val VERSION = 2

        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DB_NAME,
                )
                    .addMigrations(MIGRATION_1_2)
                    .addCallback(SeedCallback())
                    .build()
                    .also { instance = it }
            }

        /** 测试用：换一个进程内的实例（Restore 之后需要拿最新库） */
        fun current(): AppDatabase? = instance

        /**
         * v1 → v2：多账本。
         * 旧数据全部归到 id=1 的「日常」账本；分类保持全局共享，所以分类表不动。
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS books (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "name TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL, " +
                        "archived INTEGER NOT NULL DEFAULT 0)",
                )
                db.execSQL(
                    "INSERT OR IGNORE INTO books (id, name, createdAt, archived) " +
                        "VALUES (1, '日常', ${System.currentTimeMillis()}, 0)",
                )
                db.execSQL("ALTER TABLE transactions ADD COLUMN bookId INTEGER NOT NULL DEFAULT 1")
                // 预算旧 key 是 "2026-10"，统一补成 "1|2026-10"（默认账本）
                db.execSQL("UPDATE budgets SET monthKey = '1|' || monthKey WHERE instr(monthKey, '|') = 0")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_transactions_bookId ON transactions (bookId)",
                )
            }
        }
    }
}

/** 首次建库时写入默认分类 + 默认账本 */
class SeedCallback : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        super.onCreate(db)
        db.execSQL(
            "INSERT OR IGNORE INTO books (id, name, createdAt, archived) VALUES (1, '日常', ${System.currentTimeMillis()}, 0)",
        )
        DefaultData.categories.forEachIndexed { index, seed ->
            db.execSQL(
                "INSERT OR IGNORE INTO categories (name, type, icon, sortOrder, isDefault, archived) VALUES (?, ?, ?, ?, 1, 0)",
                arrayOf(seed.name, seed.type.name, seed.icon, index),
            )
        }
    }
}

data class CategorySeed(val name: String, val type: TxType, val icon: String)

object DefaultData {
    val categories: List<CategorySeed> = listOf(
        // 支出
        CategorySeed("餐饮", TxType.EXPENSE, "🍜"),
        CategorySeed("交通", TxType.EXPENSE, "🚇"),
        CategorySeed("购物", TxType.EXPENSE, "🛍️"),
        CategorySeed("学习", TxType.EXPENSE, "📚"),
        CategorySeed("娱乐", TxType.EXPENSE, "🎮"),
        CategorySeed("转账", TxType.EXPENSE, "💸"),
        CategorySeed("其他", TxType.EXPENSE, "✨"),
        // 收入
        CategorySeed("生活费", TxType.INCOME, "🎁"),
        CategorySeed("兼职", TxType.INCOME, "💼"),
        CategorySeed("红包", TxType.INCOME, "🧧"),
        CategorySeed("其他", TxType.INCOME, "✨"),
    )

    /** 自动抓取时把商户名粗略映射到默认分类，命中不了就归"其他" */
    val merchantRules: List<Pair<List<String>, String>> = listOf(
        listOf("饭", "餐", "食", "面", "粥", "粉", "茶", "咖啡", "奶茶", "麦当劳", "肯德基", "星巴克", "美团", "饿了么", "外卖") to "餐饮",
        listOf("地铁", "公交", "打车", "滴滴", "高德", "铁路", "12306", "加油", "停车") to "交通",
        listOf("淘宝", "天猫", "京东", "拼多多", "超市", "商场", "便利店", "唯品会", "盒马") to "购物",
        listOf("书店", "教育", "课程", "网课", "文具", "学费", "考试") to "学习",
        listOf("电影", "游戏", "Steam", "网吧", "KTV", "会员", "视频", "音乐") to "娱乐",
        listOf("转账", "红包") to "转账",
    )
}
