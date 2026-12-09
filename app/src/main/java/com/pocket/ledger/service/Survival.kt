package com.pocket.ledger.service

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.net.toUri

/**
 * 后台存活相关的小工具：电池优化、自启动引导、通知使用权状态。
 * 这些设置 Android 不允许 App 直接改，只能查状态 + 跳转，让用户点一下。
 */
object Survival {

    private const val TAG = "Survival"

    fun isBatteryUnrestricted(context: Context): Boolean = runCatching {
        val pm = context.getSystemService(PowerManager::class.java) ?: return false
        pm.isIgnoringBatteryOptimizations(context.packageName)
    }.getOrDefault(false)

    /** 请求加入电池优化白名单（系统弹窗，用户点允许） */
    @android.annotation.SuppressLint("BatteryLife")
    fun requestIgnoreBattery(context: Context) {
        runCatching {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = "package:${context.packageName}".toUri()
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            Log.w(TAG, "request ignore battery failed: ${it.message}")
            openAppDetails(context)
        }
    }

    /** 跳厂商的自启动/后台管理页；找不到就退到应用详情 */
    fun openAutoStart(context: Context) {
        val candidates = listOf(
            // OPPO / ColorOS
            "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
            "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
            "com.oplus.safecenter" to "com.oplus.safecenter.permission.startup.StartupAppListActivity",
            // vivo / iQOO / OriginOS
            "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
            "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
            // 小米 / 华为兜底
            "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
            "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        )
        for ((pkg, cls) in candidates) {
            val intent = Intent().apply {
                component = android.content.ComponentName(pkg, cls)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }
        openAppDetails(context)
    }

    fun openAppDetails(context: Context) {
        runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = "package:${context.packageName}".toUri()
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun isNotificationListenerEnabled(context: Context): Boolean = runCatching {
        val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        val pkg = context.packageName
        val cls = LedgerNotificationListener::class.java.name
        // 逐条解析 "包名/类名"：类名可能写成 ".service.X" 或全名；不能用 contains(包名)
        enabled?.split(':')?.any { entry ->
            if (entry.isBlank()) return@any false
            val entryPkg = entry.substringBefore('/')
            val entryCls = entry.substringAfter('/', "").let {
                if (it.startsWith(".")) pkg + it else it
            }
            entryPkg == pkg && entryCls == cls
        } == true
    }.getOrDefault(false)

    fun openNotificationListenerSettings(context: Context) {
        runCatching {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure { openAppDetails(context) }
    }

    fun deviceSummary(): String = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
}
