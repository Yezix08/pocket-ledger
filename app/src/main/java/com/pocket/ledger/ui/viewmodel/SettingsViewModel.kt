package com.pocket.ledger.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.core.content.edit
import com.pocket.ledger.BuildConfig
import com.pocket.ledger.LedgerApp
import com.pocket.ledger.data.AppSettings
import com.pocket.ledger.data.BackupExport
import com.pocket.ledger.data.BillFileParser
import com.pocket.ledger.data.RestoreManager
import com.pocket.ledger.data.db.TransactionEntity
import com.pocket.ledger.data.model.RecurringRule
import com.pocket.ledger.data.model.TxSource
import com.pocket.ledger.data.model.TxStatus
import com.pocket.ledger.data.model.TxType
import com.pocket.ledger.service.BudgetAlerter
import com.pocket.ledger.service.capture.PayParser
import com.pocket.ledger.util.Money
import com.pocket.ledger.widget.LedgerWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LastCaptureInfo(val summary: String, val time: Long)

/** 被忽略的通知（诊断用） */
data class IgnoredNotice(val time: Long, val reason: String, val text: String)

/** 数据体检结果 */
data class DataHealth(
    val total: Int,
    val zeroAmount: List<TransactionEntity>,
    val duplicates: List<List<TransactionEntity>>,
    val noMerchant: Int,
) {
    val ok: Boolean get() = zeroAmount.isEmpty() && duplicates.isEmpty()
}

/** 流体云/实时卡片的本机支持情况，设置页自检用 */
data class LiveStatus(
    val android16: Boolean,
    val canPromote: Boolean,
    val notificationsEnabled: Boolean,
    val channelEnabled: Boolean,
) {
    val ready: Boolean get() = android16 && canPromote && notificationsEnabled && channelEnabled
}

class SettingsViewModel(app: Application) : AndroidViewModel(app) {

    private val appRef = app as LedgerApp
    private val store = appRef.settings
    private val repository = appRef.repository

    val settings: StateFlow<AppSettings> = store.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    private val currentBookId: StateFlow<Long> = store.settings
        .map { it.currentBookId }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1L)

    private val _lastCapture = MutableStateFlow<LastCaptureInfo?>(null)
    val lastCapture: StateFlow<LastCaptureInfo?> = _lastCapture.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _restoreResult = MutableStateFlow<String?>(null)
    val restoreResult: StateFlow<String?> = _restoreResult.asStateFlow()

    fun consumeMessage() {
        _message.value = null
    }

    fun consumeRestoreResult() {
        _restoreResult.value = null
    }

    fun refresh() {
        val prefs = getApplication<Application>().getSharedPreferences("auto_capture", Application.MODE_PRIVATE)
        val summary = prefs.getString("last_summary", null)
        val time = prefs.getLong("last_time", 0L)
        _lastCapture.value = if (summary.isNullOrBlank()) null else LastCaptureInfo(summary, time)
    }

    fun ignoredNotices(): List<IgnoredNotice> {
        val prefs = getApplication<Application>().getSharedPreferences("auto_capture", Application.MODE_PRIVATE)
        return prefs.getString("ignored_log", null).orEmpty()
            .split("\n")
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val parts = line.split("|", limit = 3)
                if (parts.size < 3) null
                else IgnoredNotice(parts[0].toLongOrNull() ?: 0L, parts[1], parts[2])
            }
    }

    fun clearIgnored() {
        val prefs = getApplication<Application>().getSharedPreferences("auto_capture", Application.MODE_PRIVATE)
        prefs.edit { remove("ignored_log") }
    }

    fun setBackgroundPath(path: String?) {
        viewModelScope.launch { store.setBackgroundPath(path) }
    }

    fun setBackgroundDim(value: Float) {
        viewModelScope.launch { store.setBackgroundDim(value) }
    }

    fun setBlur(value: Boolean) {
        viewModelScope.launch { store.setBlurBackground(value) }
    }

    fun setAutoCapture(value: Boolean) {
        viewModelScope.launch { store.setAutoCaptureEnabled(value) }
    }

    fun setAutoConfirm(value: Boolean) {
        viewModelScope.launch { store.setAutoConfirm(value) }
    }

    fun setLiveCaptureCard(value: Boolean) {
        viewModelScope.launch { store.setLiveCaptureCard(value) }
    }

    fun setKeepAlive(value: Boolean) {
        viewModelScope.launch {
            store.setKeepAlive(value)
            val app = getApplication<Application>()
            if (value) {
                com.pocket.ledger.service.KeepAliveService.start(app)
            } else {
                com.pocket.ledger.service.KeepAliveService.stop(app)
            }
        }
    }

    fun setSimpleMode(value: Boolean) {
        viewModelScope.launch { store.setSimpleMode(value) }
    }

    fun setVideo(path: String?) {
        viewModelScope.launch { store.setVideo(path) }
    }

    fun setVideoCrop(left: Float, top: Float, width: Float, height: Float) {
        viewModelScope.launch { store.setVideoCrop(left, top, width, height) }
    }

    fun clearVideo() {
        viewModelScope.launch {
            store.setVideo(null)
            store.setVideoCrop(0f, 0f, 1f, 1f)
            com.pocket.ledger.ui.BackgroundStore.clearVideo(getApplication())
        }
    }

    /** 把版本、权限、开关、最近抓取与忽略清单打成文本，分享出去方便排查 */
    fun exportDiagnostics() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val snapshot = runCatching { store.settings.first() }.getOrDefault(com.pocket.ledger.data.AppSettings())
            val text = buildString {
                appendLine("大肥鱼账本 诊断信息")
                appendLine("版本：${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                appendLine("设备：${com.pocket.ledger.service.Survival.deviceSummary()}")
                appendLine("电池优化豁免：${com.pocket.ledger.service.Survival.isBatteryUnrestricted(app)}")
                appendLine("通知使用权：${com.pocket.ledger.service.Survival.isNotificationListenerEnabled(app)}")
                appendLine("通知监听连接：${com.pocket.ledger.service.LedgerNotificationListener.connected}")
                appendLine("无障碍：${com.pocket.ledger.ui.Permissions.isAccessibilityEnabled(app)}")
                appendLine("自动记账：${snapshot.autoCaptureEnabled}")
                appendLine("常驻后台：${snapshot.keepAlive}（运行中=${com.pocket.ledger.service.KeepAliveService.running}）")
                appendLine("实时卡片：${snapshot.liveCaptureCard}")
                appendLine("记账提醒：${snapshot.reminderEnabled} ${snapshot.reminderHour}:${snapshot.reminderMinute}")
                appendLine("最近抓取：${lastCapture.value?.summary ?: "无"}")
                appendLine("最近收到的通知（微信/支付宝，最多 10 条）：")
                val recent = app.getSharedPreferences("auto_capture", android.content.Context.MODE_PRIVATE)
                    .getString("recent_notifications", null).orEmpty()
                if (recent.isBlank()) {
                    appendLine("（无：说明通知根本没到 App，先查监听连接/通知权限）")
                } else {
                    recent.split("\n").filter { it.isNotBlank() }.forEach { appendLine("· $it") }
                }
                append("最近忽略：")
                appendLine()
                val notices = ignoredNotices()
                if (notices.isEmpty()) {
                    appendLine("（无）")
                } else {
                    val fmt = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
                    notices.forEach {
                        appendLine("· ${it.reason} ${fmt.format(java.util.Date(it.time))} ${it.text}")
                    }
                }
            }
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = BackupExport.exportDir(app)
                    dir.mkdirs()
                    val f = java.io.File(dir, "diagnostics-${System.currentTimeMillis()}.txt")
                    f.writeText(text, Charsets.UTF_8)
                    f
                }.getOrNull()
            }
            if (file != null) {
                BackupExport.share(app, file, "text/plain")
            } else {
                _message.value = "诊断导出失败"
            }
        }
    }

    // ---------- 每日提醒 / 数据体检 ----------

    fun setReminder(enabled: Boolean, hour: Int, minute: Int) {
        viewModelScope.launch {
            store.setReminder(enabled, hour, minute)
            val app = getApplication<Application>()
            if (enabled) {
                com.pocket.ledger.service.ReminderScheduler.schedule(app, hour, minute)
                _message.value = "已设置每天 ${"%02d:%02d".format(hour, minute)} 提醒"
            } else {
                com.pocket.ledger.service.ReminderScheduler.cancel(app)
                _message.value = "已关闭记账提醒"
            }
        }
    }

    suspend fun healthCheck(): DataHealth {
        val bookId = runCatching { store.settings.first().currentBookId }.getOrDefault(1L)
        val all = repository.all(bookId)
        val zero = all.filter { it.amount <= 0.0 }
        val duplicates = all.groupBy { "${it.timestamp}|${it.amount}|${it.merchant}" }
            .values
            .filter { it.size > 1 }
            .map { list -> list.sortedBy { it.id } }
        val noMerchant = all.count { it.source != TxSource.MANUAL && it.merchant.isBlank() }
        return DataHealth(all.size, zero, duplicates, noMerchant)
    }

    fun keepAliveRunning(): Boolean = com.pocket.ledger.service.KeepAliveService.running

    fun clearMerchantMemory() {
        viewModelScope.launch {
            store.clearMerchantMemory()
            _message.value = "商户学习记录已清空"
        }
    }

    fun liveStatus(): LiveStatus {
        val app = getApplication<Application>()
        val manager = app.getSystemService(android.app.NotificationManager::class.java)
        val android16 = android.os.Build.VERSION.SDK_INT >= 36
        val canPromote = android16 && runCatching {
            com.pocket.ledger.service.capture.LiveUpdates.canPromote(app)
        }.getOrDefault(false)
        val notificationsEnabled = androidx.core.app.NotificationManagerCompat.from(app).areNotificationsEnabled()
        val channel = manager?.getNotificationChannel(com.pocket.ledger.service.capture.PendingNotifier.CHANNEL_ID)
        val channelEnabled = channel == null || channel.importance != android.app.NotificationManager.IMPORTANCE_NONE
        return LiveStatus(android16, canPromote, notificationsEnabled, channelEnabled)
    }

    /** 发一条测试实时卡：点通知按钮会从「测试」变成「已确认」 */
    fun testLiveCard() {
        val app = getApplication<Application>()
        runCatching {
            com.pocket.ledger.service.capture.PendingNotifier.postSelfTest(app)
            _message.value = "已发一条测试卡，去通知栏看看"
        }.onFailure { _message.value = "测试卡发送失败：${it.message}" }
    }

    fun markGuideSeen() {
        viewModelScope.launch { store.setGuideSeen(true) }
    }

    // ---------- 导出 / 备份 / 导入 / 恢复 ----------

    fun exportCsv() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val bookId = runCatching { store.settings.first().currentBookId }.getOrDefault(1L)
            val file = withContext(Dispatchers.IO) { BackupExport.exportCsv(app, repository, bookId) }
            if (file == null) {
                _message.value = "导出失败，请重试"
            } else {
                _message.value = "已导出 ${file.name}（${file.length() / 1024} KB，当前账本）"
                BackupExport.share(app, file, "text/csv")
            }
        }
    }

    fun backupDatabase() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val file = withContext(Dispatchers.IO) { BackupExport.backupDatabase(app) }
            if (file == null) {
                _message.value = "备份失败，请重试"
            } else {
                _message.value = "已备份 ${file.name}（${file.length() / 1024} KB，全部账本）"
                BackupExport.share(app, file, "application/octet-stream")
            }
        }
    }

    fun restoreDatabase(uri: Uri) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            _message.value = "正在恢复…"
            val result = withContext(Dispatchers.IO) { RestoreManager.restore(app, uri) }
            LedgerWidget.refresh(app)
            _message.value = null
            _restoreResult.value = if (result.ok) {
                "已恢复 ${result.transactions} 笔流水、${result.books} 个账本、${result.categories} 个分类。"
            } else {
                result.message
            }
        }
    }

    fun importBill(uri: Uri) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val bookId = runCatching { store.settings.first().currentBookId }.getOrDefault(1L)
            val bytes = withContext(Dispatchers.IO) {
                runCatching { app.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            }
            if (bytes == null || bytes.isEmpty()) {
                _message.value = "读取文件失败"
                return@launch
            }
            val parsed = withContext(Dispatchers.Default) { BillFileParser.parse(bytes) }
            parsed.error?.let { error ->
                _message.value = error
                return@launch
            }
            if (parsed.rows.isEmpty()) {
                _message.value = "没解析出记录（${parsed.format}）"
                return@launch
            }
            var imported = 0
            var duplicated = 0
            withContext(Dispatchers.IO) {
                parsed.rows.forEach { row ->
                    val merchant = row.merchant.ifBlank { row.item }
                    val amount = Money.round2(row.amount)
                    val exists = repository.countExact(bookId, row.timestamp, amount, merchant) > 0
                    if (exists) {
                        duplicated++
                    } else {
                        val category = repository.ensureCategory(
                            PayParser.guessCategory(merchant, row.type, row.item + " " + row.note),
                            row.type,
                        )
                        repository.add(
                            TransactionEntity(
                                amount = amount,
                                type = row.type,
                                categoryId = category.id,
                                categoryName = category.name,
                                note = if (row.note.isBlank()) row.item else row.note,
                                timestamp = row.timestamp,
                                status = TxStatus.NORMAL,
                                source = TxSource.MANUAL,
                                merchant = merchant,
                                bookId = bookId,
                            ),
                        )
                        imported++
                    }
                }
                BudgetAlerter.checkAfterExpense(app, repository, bookId)
            }
            LedgerWidget.refresh(app)
            _message.value = "导入完成（${parsed.format}）：新增 $imported 笔，跳过重复 $duplicated 笔，忽略 ${parsed.skipped} 行"
        }
    }

    // ---------- 分类预算 / 周期记账 ----------

    fun setCategoryBudget(categoryName: String, amount: Double) {
        viewModelScope.launch {
            val bookId = runCatching { store.settings.first().currentBookId }.getOrDefault(1L)
            store.setCategoryBudget(bookId, categoryName, amount)
        }
    }

    fun addRecurringRule(
        amount: Double,
        type: TxType,
        categoryName: String,
        note: String,
        dayOfMonth: Int,
    ) {
        viewModelScope.launch {
            val bookId = runCatching { store.settings.first().currentBookId }.getOrDefault(1L)
            store.addRecurringRule(
                RecurringRule(
                    id = "",
                    amount = amount,
                    type = type,
                    categoryName = categoryName,
                    note = note,
                    dayOfMonth = dayOfMonth,
                    bookId = bookId,
                ),
            )
        }
    }

    fun removeRecurringRule(id: String) {
        viewModelScope.launch { store.removeRecurringRule(id) }
    }
}
