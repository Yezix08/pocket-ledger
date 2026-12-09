package com.pocket.ledger.service

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import com.pocket.ledger.MainActivity
import com.pocket.ledger.R
import java.util.Calendar

/** 每日记账提醒：用不精确闹钟（不需要精确闹钟权限），重启后由 BootReceiver 重排 */
object ReminderScheduler {

    private const val REQUEST = 7001
    private const val CHANNEL_ID = "daily_reminder"
    private const val NOTIFY_ID = 7001

    fun schedule(context: Context, hour: Int, minute: Int) {
        runCatching {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val pi = pendingIntent(context)
            am.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                nextTriggerAt(hour, minute),
                AlarmManager.INTERVAL_DAY,
                pi,
            )
        }
    }

    fun cancel(context: Context) {
        runCatching {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val pi = pendingIntent(context)
            am.cancel(pi)
            pi.cancel()
        }
    }

    fun nextTriggerAt(hour: Int, minute: Int): Long {
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        return calendar.timeInMillis
    }

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST,
            Intent(context, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    @android.annotation.SuppressLint("MissingPermission")
    fun notifyNow(context: Context) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        runCatching {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "记账提醒", NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = "每天到点提醒你记一笔"
                    },
                )
            }
            val pi = PendingIntent.getActivity(
                context,
                NOTIFY_ID,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_ledger)
                .setContentTitle("今天记了吗？")
                .setContentText("花了几秒记一笔，月底才知道钱都去哪儿了")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_REMINDER)
                .build()
            NotificationManagerCompat.from(context).notify(NOTIFY_ID, notification)
        }
    }
}

/** 闹钟触发：发提醒，然后由 setInexactRepeating 自己排下一天 */
class ReminderReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ReminderScheduler.notifyNow(context)
    }
}
