package com.pocket.ledger.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.pocket.ledger.MainActivity
import com.pocket.ledger.R
import com.pocket.ledger.data.LedgerRepository
import com.pocket.ledger.data.model.BudgetMath
import com.pocket.ledger.data.model.TxType
import com.pocket.ledger.util.Dates
import com.pocket.ledger.util.Money

/** 预算提醒：本月支出到 80% 或超支时提醒一次（每月每档只提醒一次） */
object BudgetAlerter {

    private const val TAG = "BudgetAlerter"
    const val CHANNEL_ID = "budget_alert"

    suspend fun checkAfterExpense(context: Context, repo: LedgerRepository, bookId: Long) {
        runCatching {
            val now = System.currentTimeMillis()
            val monthKey = Dates.monthKeyOf(now)
            val budget = repo.budgetOf(bookId, monthKey)?.totalAmount ?: return
            if (budget <= 0.0) return
            val range = Dates.monthRange(now)
            val used = repo.sumBetween(bookId, TxType.EXPENSE, range.first, range.last + 1)
            val level = BudgetMath.level(used, budget)
            if (level <= 0) return

            val prefs = context.getSharedPreferences("budget_alert", Context.MODE_PRIVATE)
            val key = "level_${bookId}_$monthKey"
            if (prefs.getInt(key, 0) >= level) return
            prefs.edit { putInt(key, level) }

            notifyBudget(context, used, budget, level, "$bookId-$monthKey")
        }.onFailure { Log.w(TAG, "budget alert failed: ${it.message}") }
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "预算提醒", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "本月支出达到预算 80% 或超支时提醒"
                },
            )
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun notifyBudget(context: Context, used: Double, budget: Double, level: Int, monthKey: String) {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!granted || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return

        ensureChannel(context)
        val percent = ((used / budget) * 100).toInt().coerceIn(0, 999)
        val title = if (level >= 2) "本月预算已超支" else "本月预算用到 $percent%"
        val text = if (level >= 2) {
            "已支出 ${Money.yuan(used)}，超出预算 ${Money.yuan(used - budget)}"
        } else {
            "已支出 ${Money.yuan(used)} / ${Money.yuan(budget)}（$percent%）"
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            monthKey.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_ledger)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .build()
        NotificationManagerCompat.from(context).notify(("budget_$monthKey").hashCode(), notification)
    }
}
