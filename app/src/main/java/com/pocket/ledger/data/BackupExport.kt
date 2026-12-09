package com.pocket.ledger.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.pocket.ledger.data.db.AppDatabase
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** 导出 CSV / 备份数据库 / 分享文件 */
object BackupExport {

    private val stamp: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

    suspend fun exportCsv(context: Context, repo: LedgerRepository, bookId: Long): File? = runCatching {
        val dir = exportDir(context)
        dir.mkdirs()
        val file = File(dir, "ledger-${LocalDateTime.now().format(stamp)}.csv")
        file.writeText(CsvExport.build(repo.all(bookId)), Charsets.UTF_8)
        file
    }.getOrNull()

    /** 先把 WAL 合并回主库再复制，避免备份到一半的数据 */
    fun backupDatabase(context: Context): File? = runCatching {
        val db = AppDatabase.get(context)
        db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
        val src = context.getDatabasePath("ledger.db")
        if (!src.exists()) return@runCatching null
        val dir = backupDir(context)
        dir.mkdirs()
        val dest = File(dir, "ledger-${LocalDateTime.now().format(stamp)}.db")
        src.copyTo(dest, overwrite = true)
        dest
    }.getOrNull()

    fun share(context: Context, file: File, mime: String) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(
                Intent.createChooser(intent, "导出到").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    fun exportDir(context: Context): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "exports")

    fun backupDir(context: Context): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "backups")
}
