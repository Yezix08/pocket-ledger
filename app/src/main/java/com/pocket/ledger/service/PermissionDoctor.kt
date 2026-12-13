package com.pocket.ledger.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import com.pocket.ledger.R
import java.util.concurrent.TimeUnit

/**
 * 权限体检与「监听掉线」提醒。
 *
 * 关键事实：Android 14 对侧载 APK 有 Restricted settings，系统可能显示
 * 「通知使用权已开」，但 NotificationListenerService 并没有真正连上。
 * 没有公开 API 能读/直接打开「允许受限制的设置」，只能把用户送到应用信息页，
 * 让他点右上角 ⋮。这里负责：状态判断 + 各设置页跳转 + 掉线通知。
 */
object PermissionDoctor {

    private const val CHANNEL_ID = "capture_guard"
    private const val CHANNEL_NAME = "抓账守护"
    private const val ALERT_ID = 9201
    private const val PREFS = "auto_capture"
    private const val KEY_LAST_ALERT = "capture_guard_last_alert"
    private const val ALERT_INTERVAL_MS = 30 * 60 * 1000L

    /** 权限开着、但监听服务没连上：最像「受限设置」的状态 */
    fun looksRestricted(context: Context): Boolean =
        Survival.isNotificationListenerEnabled(context) && !LedgerNotificationListener.connected

    /** 上次真正连上监听的时间；0 表示从没连上 */
    fun lastConnectedAt(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong("nl_last_connected", 0L)

    fun markConnected(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit { putLong("nl_last_connected", System.currentTimeMillis()) }
    }

    fun openAppDetails(context: Context) {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    "package:${context.packageName}".toUri(),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    fun openNotificationAccess(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { openAppDetails(context) }
    }

    /**
     * 直达本 App 的「通知监听详情页」。
     * 在这里切换开关，系统才会弹出「受限设置 / 允许来自未知来源」的授权提示；
     * 很多 vivo 机型的应用信息页没有右上角 ⋮，这是唯一能触发系统弹窗的官方入口。
     */
    fun openNotificationListenerDetail(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).apply {
                putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    ComponentName(context, LedgerNotificationListener::class.java),
                )
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }
        openNotificationAccess(context)
    }

    fun openAccessibility(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { openAppDetails(context) }
    }

    /** vivo / iQOO 自启动页；失败退应用详情 */
    fun openVivoAutoStart(context: Context): Boolean {
        val candidates = listOf(
            "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
            "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
        )
        for ((pkg, cls) in candidates) {
            val ok = runCatching {
                context.startActivity(
                    Intent().setComponent(ComponentName(pkg, cls))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.isSuccess
            if (ok) return true
        }
        openAppDetails(context)
        return false
    }

    /** 监听掉线时发高优先级通知；30 分钟内不重复刷 */
    @android.annotation.SuppressLint("MissingPermission")
    fun notifyListenerDead(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong(KEY_LAST_ALERT, 0L) < ALERT_INTERVAL_MS) return

        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "通知监听掉线时提醒重新授权"
                    setShowBadge(true)
                },
            )
        }

        val pi = PendingIntent.getActivity(
            context,
            ALERT_ID,
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                "package:${context.packageName}".toUri(),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_ledger)
            .setContentTitle("自动记账监听没连上")
            .setContentText("点此打开应用信息，右上角 ⋮ → 允许受限制的设置，再回 App 重连")
            .setStyle(
                Notification.BigTextStyle().bigText(
                    "通知使用权显示已开，但监听服务没有连上。\n" +
                        "1. 点本通知打开应用信息；\n" +
                        "2. 点右上角 ⋮ → 允许受限制的设置；\n" +
                        "3. 回 App → 设置 → 后台存活 → 重连通知监听。",
                ),
            )
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .build()

        NotificationManagerCompat.from(context).notify(ALERT_ID, notification)
        prefs.edit { putLong(KEY_LAST_ALERT, now) }
    }

    /** 供看门狗判断：掉线超过 graceMs 才报，避免刚启动误报 */
    fun shouldAlert(context: Context, graceMs: Long = TimeUnit.MINUTES.toMillis(5)): Boolean {
        if (!looksRestricted(context)) return false
        val last = lastConnectedAt(context)
        return last == 0L || System.currentTimeMillis() - last > graceMs
    }
}
