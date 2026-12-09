package com.pocket.ledger.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.Room
import com.pocket.ledger.LedgerApp
import com.pocket.ledger.data.db.AppDatabase
import com.pocket.ledger.data.db.BookEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 备份恢复：逻辑恢复（读出来 → 清空 → 写回），不替换数据库文件、不杀进程。
 * 好处：恢复完界面自动刷新，不用重启；坏处：备份必须是同一 DB 版本。
 */
object RestoreManager {

    data class Result(
        val ok: Boolean,
        val message: String,
        val transactions: Int = 0,
        val categories: Int = 0,
        val books: Int = 0,
        val budgets: Int = 0,
    )

    suspend fun restore(context: Context, uri: Uri): Result = withContext(Dispatchers.IO) {
        val app = context.applicationContext as? LedgerApp
            ?: return@withContext Result(false, "应用未初始化")
        val tempName = "restore_tmp_${System.currentTimeMillis()}.db"
        val tempFile = context.getDatabasePath(tempName)
        try {
            tempFile.parentFile?.mkdirs()
            context.contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { output -> input.copyTo(output) }
            } ?: return@withContext Result(false, "读取备份文件失败")
            if (!tempFile.exists() || tempFile.length() < 1024) {
                return@withContext Result(false, "备份文件为空或不是数据库")
            }

            val version = runCatching {
                SQLiteDatabase.openDatabase(tempFile.path, null, SQLiteDatabase.OPEN_READONLY).use { it.version }
            }.getOrElse { return@withContext Result(false, "不是有效的 SQLite 数据库") }

            if (version != AppDatabase.VERSION) {
                return@withContext Result(
                    false,
                    "备份是 v$version 版本，当前 App 需要 v${AppDatabase.VERSION}，无法恢复",
                )
            }

            val integrity = runCatching {
                SQLiteDatabase.openDatabase(tempFile.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                    db.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else "unknown"
                    }
                }
            }.getOrElse { "error" }
            if (integrity != "ok") {
                return@withContext Result(false, "备份文件损坏（integrity_check: $integrity）")
            }

            // 读出备份里的数据
            val backup = Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, tempName).build()
            val books = backup.bookDao().all()
            val categories = backup.categoryDao().all()
            val transactions = backup.transactionDao().allForBackup()
            val budgets = backup.budgetDao().all()
            backup.close()

            // 先给当前数据留一份后悔药
            BackupExport.backupDatabase(context)

            val db = AppDatabase.get(context)
            db.clearAllTables()
            if (books.isEmpty()) {
                db.bookDao().insert(BookEntity(id = 1, name = "日常"))
            } else {
                db.bookDao().insertAll(books)
            }
            db.categoryDao().insertAll(categories)
            db.transactionDao().insertAll(transactions)
            db.budgetDao().upsertAll(budgets)

            val activeBook = books.firstOrNull { !it.archived }?.id ?: books.firstOrNull()?.id ?: 1L
            app.settings.setCurrentBookId(activeBook)

            Result(
                ok = true,
                message = "恢复完成",
                transactions = transactions.size,
                categories = categories.size,
                books = books.size,
                budgets = budgets.size,
            )
        } catch (t: Throwable) {
            Result(false, "恢复失败：${t.message ?: t.javaClass.simpleName}")
        } finally {
            runCatching { File(tempFile.path + "-wal").delete() }
            runCatching { File(tempFile.path + "-shm").delete() }
            runCatching { tempFile.delete() }
        }
    }
}
