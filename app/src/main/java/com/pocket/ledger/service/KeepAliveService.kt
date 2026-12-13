package com.pocket.ledger.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.pocket.ledger.MainActivity
import com.pocket.ledger.R

/**
 * 可选的「常驻后台」前台服务：只挂一条静音通知，把进程优先级抬起来，
 * 降低通知监听/无障碍被系统清理的概率。用户可在设置里随时关。
 */
class KeepAliveService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val guard = object : Runnable {
        override fun run() {
            runCatching {
                if (PermissionDoctor.shouldAlert(this@KeepAliveService, graceMs = 2 * 60 * 1000L)) {
                    PermissionDoctor.notifyListenerDead(this@KeepAliveService)
                }
            }
            handler.postDelayed(this, 60_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        running = true
        startForegroundCompat()
        handler.postDelayed(guard, 60_000L)
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(guard)
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "后台常驻", NotificationManager.IMPORTANCE_MIN).apply {
                    description = "常驻一条静音通知，降低自动记账被系统清理的概率"
                    setShowBadge(false)
                },
            )
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_ledger)
            .setContentTitle("自动记账运行中")
            .setContentText("常驻后台，保证抓账与守护不被清理")
            .setContentIntent(pi)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFY_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFY_ID, notification)
        }
    }

    companion object {
        private const val CHANNEL_ID = "keep_alive"
        private const val NOTIFY_ID = 9100

        /** 设置页用来显示「运行中/未运行」 */
        @Volatile
        var running: Boolean = false
            private set

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, KeepAliveService::class.java),
                )
            }
        }

        @android.annotation.SuppressLint("ImplicitSamInstance")
        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, KeepAliveService::class.java))
            }
        }
    }
}
