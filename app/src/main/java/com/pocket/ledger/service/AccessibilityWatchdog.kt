package com.pocket.ledger.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.pocket.ledger.R
import com.pocket.ledger.ui.Permissions

/**
 * 无障碍守护。
 *
 * vivo / OriginOS 把「从最近任务划掉」当成近似强制停止：应用被清理时，
 * 系统会直接把无障碍绑定解除（设置里的开关也被关掉）。Android 出于安全
 * 不允许 App 自己把无障碍重新打开，所以这里只能做两件事：
 *  1. 记住"曾经开通过"；
 *  2. 每 15 分钟自检，发现被关掉就发一条通知，点一下直达无障碍设置页。
 */
object AccessibilityWatchdog {

    private const val TAG = "A11yWatchdog"
    private const val JOB_ID = 7401
    private const val CHANNEL_ID = "service_guard"
    private const val CHANNEL_NAME = "服务保护提醒"
    private const val PREFS = "service_guard"
    private const val KEY_WAS_ENABLED = "a11y_was_enabled"
    private const val KEY_ALERTED = "a11y_alerted"
    private const val KEY_NL_WAS_ENABLED = "nl_was_enabled"
    private const val KEY_NL_ALERTED = "nl_alerted"

    fun ensureScheduled(context: Context) {
        runCatching {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            if (scheduler.getPendingJob(JOB_ID) != null) return
            val job = JobInfo.Builder(
                JOB_ID,
                ComponentName(context, AccessibilityWatchdogService::class.java),
            )
                .setPeriodic(15 * 60 * 1000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_NONE)
                .setPersisted(false)
                .build()
            scheduler.schedule(job)
            Log.i(TAG, "watchdog scheduled")
        }.onFailure { Log.w(TAG, "schedule failed: ${it.message}") }
    }

    fun markEnabled(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putBoolean(KEY_WAS_ENABLED, true)
            putBoolean(KEY_ALERTED, false)
        }
    }

    fun check(context: Context) {
        checkAccessibility(context)
        checkNotificationListener(context)
    }

    private fun checkAccessibility(context: Context) {
        runCatching {
            val enabled = Permissions.isAccessibilityEnabled(context)
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val wasEnabled = prefs.getBoolean(KEY_WAS_ENABLED, false)

            if (enabled) {
                if (!wasEnabled) prefs.edit { putBoolean(KEY_WAS_ENABLED, true) }
                if (prefs.getBoolean(KEY_ALERTED, false)) prefs.edit { putBoolean(KEY_ALERTED, false) }
                return
            }
            if (!wasEnabled) return
            if (prefs.getBoolean(KEY_ALERTED, false)) return
            prefs.edit { putBoolean(KEY_ALERTED, true) }
            notifyDisabled(context)
        }.onFailure { Log.w(TAG, "check a11y failed: ${it.message}") }
    }

    /** 通知使用权被系统/用户关掉时也提醒（它是主通道，比无障碍更关键） */
    fun checkNotificationListener(context: Context) {
        runCatching {
            val enabled = Survival.isNotificationListenerEnabled(context)
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val wasEnabled = prefs.getBoolean(KEY_NL_WAS_ENABLED, false)
            if (enabled) {
                if (!wasEnabled) prefs.edit { putBoolean(KEY_NL_WAS_ENABLED, true) }
                if (prefs.getBoolean(KEY_NL_ALERTED, false)) prefs.edit { putBoolean(KEY_NL_ALERTED, false) }
                // 权限开着但服务没连上：Android 14 侧载「受限设置」的典型表现
                if (!LedgerNotificationListener.connected && PermissionDoctor.shouldAlert(context)) {
                    PermissionDoctor.notifyListenerDead(context)
                }
                return
            }
            if (!wasEnabled) return
            if (prefs.getBoolean(KEY_NL_ALERTED, false)) return
            prefs.edit { putBoolean(KEY_NL_ALERTED, true) }
            notifyNotificationAccessDisabled(context)
        }.onFailure { Log.w(TAG, "check nl failed: ${it.message}") }
    }

    fun markNotificationListenerEnabled(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putBoolean(KEY_NL_WAS_ENABLED, true)
            putBoolean(KEY_NL_ALERTED, false)
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun notifyNotificationAccessDisabled(context: Context) {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        ensureChannel(context)
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pi = PendingIntent.getActivity(
            context,
            7402,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_ledger)
            .setContentTitle("通知使用权被关闭了")
            .setContentText("点我重新开启，否则收不到微信/支付宝的支付通知")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .build()
        NotificationManagerCompat.from(context).notify(7402, notification)
        Log.i(TAG, "posted nl disabled notification")
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "无障碍服务被系统关掉时提醒你重新开启"
                },
            )
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun notifyDisabled(context: Context) {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return

        ensureChannel(context)
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pi = PendingIntent.getActivity(
            context,
            7401,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_ledger)
            .setContentTitle("无障碍服务被系统关闭了")
            .setContentText("点我重新开启，否则支付成功页面的兜底记账会失效")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .build()
        NotificationManagerCompat.from(context).notify(7401, notification)
        Log.i(TAG, "posted disabled notification")
    }
}

class AccessibilityWatchdogService : JobService() {

    override fun onStartJob(params: JobParameters?): Boolean {
        AccessibilityWatchdog.check(applicationContext)
        return false
    }

    override fun onStopJob(params: JobParameters?): Boolean = false
}
