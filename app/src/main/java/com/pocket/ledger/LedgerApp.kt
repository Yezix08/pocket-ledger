package com.pocket.ledger

import android.app.Application
import android.util.Log
import com.pocket.ledger.data.LedgerRepository
import com.pocket.ledger.data.SettingsStore
import com.pocket.ledger.data.db.AppDatabase
import com.pocket.ledger.data.db.TransactionEntity
import com.pocket.ledger.data.model.RecurringSchedule
import com.pocket.ledger.data.model.TxSource
import com.pocket.ledger.data.model.TxStatus
import com.pocket.ledger.service.BudgetAlerter
import com.pocket.ledger.service.capture.PendingNotifier
import com.pocket.ledger.util.Dates
import com.pocket.ledger.util.Money
import com.pocket.ledger.widget.LedgerWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate

class LedgerApp : Application() {

    val database: AppDatabase by lazy { AppDatabase.get(this) }

    val repository: LedgerRepository by lazy {
        LedgerRepository(
            database.transactionDao(),
            database.categoryDao(),
            database.budgetDao(),
            database.bookDao(),
        )
    }

    val settings: SettingsStore by lazy { SettingsStore(this) }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        instance = this
        PendingNotifier.ensureChannel(this)
        com.pocket.ledger.service.AccessibilityWatchdog.ensureScheduled(this)
        com.pocket.ledger.service.AccessibilityWatchdog.check(this)
        generateRecurringTransactions()
        LedgerWidget.refresh(this)
        // 用户上次开了「常驻后台」就恢复前台服务；记账提醒也补排一次
        scope.launch {
            runCatching {
                val current = settings.settings.first()
                if (current.keepAlive) {
                    com.pocket.ledger.service.KeepAliveService.start(this@LedgerApp)
                }
                if (current.reminderEnabled) {
                    com.pocket.ledger.service.ReminderScheduler.schedule(
                        this@LedgerApp,
                        current.reminderHour,
                        current.reminderMinute,
                    )
                }
            }
        }
    }

    /** 周期记账：本月到点且没生成过，就补一笔 */
    private fun generateRecurringTransactions() {
        scope.launch {
            runCatching {
                val current = settings.settings.first()
                if (current.recurringRules.isEmpty()) return@runCatching
                val today = LocalDate.now()
                var added = false
                current.recurringRules.forEach { rule ->
                    if (!RecurringSchedule.isDue(rule, today)) return@forEach
                    val category = repository.ensureCategory(rule.categoryName.ifBlank { "其他" }, rule.type)
                    repository.add(
                        TransactionEntity(
                            amount = Money.round2(rule.amount),
                            type = rule.type,
                            categoryId = category.id,
                            categoryName = category.name,
                            note = rule.note.ifBlank { "周期记账" },
                            timestamp = RecurringSchedule.dueTimestamp(rule, today),
                            status = TxStatus.NORMAL,
                            source = TxSource.MANUAL,
                            bookId = rule.bookId,
                        ),
                    )
                    settings.markRecurringRan(rule.id, Dates.monthKeyOf(today))
                    added = true
                    BudgetAlerter.checkAfterExpense(this@LedgerApp, repository, rule.bookId)
                }
                if (added) {
                    LedgerWidget.refresh(this@LedgerApp)
                }
            }.onFailure { Log.w("LedgerApp", "recurring failed: ${it.message}") }
        }
    }

    companion object {
        lateinit var instance: LedgerApp
            private set
    }
}
