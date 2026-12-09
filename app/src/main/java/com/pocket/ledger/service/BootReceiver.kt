package com.pocket.ledger.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.pocket.ledger.LedgerApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 开机后把守护任务与每日提醒重新排上（系统清理过任务队列时兜底） */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        Log.i("BootReceiver", "boot completed, reschedule watchdog & reminder")
        AccessibilityWatchdog.ensureScheduled(context)

        val pending = goAsync()
        val app = context.applicationContext as? LedgerApp
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val settings = app?.settings?.settings?.first()
                if (settings != null && settings.reminderEnabled) {
                    ReminderScheduler.schedule(context, settings.reminderHour, settings.reminderMinute)
                }
            } catch (t: Throwable) {
                Log.w("BootReceiver", "reschedule reminder failed: ${t.message}")
            } finally {
                pending.finish()
            }
        }
    }
}
