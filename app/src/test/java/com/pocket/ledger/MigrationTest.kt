package com.pocket.ledger

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.pocket.ledger.data.db.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * v1（单账本）数据库升级到 v2（多账本）的迁移测试。
 * 手工搭出 v1 的表结构与数据，再用 Room + MIGRATION_1_2 打开，确认：
 * 旧流水归到「日常」、旧预算 key 补上账本前缀、books 表自动有默认账本。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationTest {

    @Test
    fun `v1 迁移到 v2 后旧数据归属日常账本`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "mig_test_${System.currentTimeMillis()}.db"
        val file = context.getDatabasePath(name)
        file.parentFile?.mkdirs()
        file.delete()

        val old = SQLiteDatabase.openOrCreateDatabase(file, null)
        old.execSQL(
            "CREATE TABLE IF NOT EXISTS `transactions` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `amount` REAL NOT NULL, " +
                "`type` TEXT NOT NULL, `categoryId` INTEGER NOT NULL, `categoryName` TEXT NOT NULL, " +
                "`note` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `status` TEXT NOT NULL, " +
                "`source` TEXT NOT NULL, `merchant` TEXT NOT NULL, `rawText` TEXT NOT NULL)",
        )
        old.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_timestamp` ON `transactions` (`timestamp`)")
        old.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_categoryId` ON `transactions` (`categoryId`)")
        old.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_status` ON `transactions` (`status`)")
        old.execSQL(
            "CREATE TABLE IF NOT EXISTS `categories` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `type` TEXT NOT NULL, " +
                "`icon` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `isDefault` INTEGER NOT NULL, `archived` INTEGER NOT NULL)",
        )
        old.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_categories_name_type` ON `categories` (`name`, `type`)")
        old.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_type` ON `categories` (`type`)")
        old.execSQL(
            "CREATE TABLE IF NOT EXISTS `budgets` (" +
                "`monthKey` TEXT NOT NULL, `totalAmount` REAL NOT NULL, `updateTime` INTEGER NOT NULL, " +
                "PRIMARY KEY(`monthKey`))",
        )
        old.execSQL(
            "INSERT INTO transactions " +
                "(amount, type, categoryId, categoryName, note, timestamp, status, source, merchant, rawText) " +
                "VALUES (12.5, 'EXPENSE', 1, '餐饮', '午饭', 1700000000000, 'NORMAL', 'MANUAL', '', '')",
        )
        old.execSQL("INSERT INTO budgets (monthKey, totalAmount, updateTime) VALUES ('2026-10', 1000.0, 0)")
        old.version = 1
        old.close()

        val db = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()

        try {
            val txs = db.transactionDao().allForBackup()
            assertEquals(1, txs.size)
            assertEquals(1L, txs[0].bookId)
            assertEquals(12.5, txs[0].amount, 0.001)

            val budget = db.budgetDao().get("1|2026-10")
            assertNotNull(budget)
            assertEquals(1000.0, budget!!.totalAmount, 0.001)

            val books = db.bookDao().all()
            assertEquals(1, books.size)
            assertEquals("日常", books[0].name)
        } finally {
            db.close()
            file.delete()
            java.io.File(file.path + "-wal").delete()
            java.io.File(file.path + "-shm").delete()
        }
    }
}
