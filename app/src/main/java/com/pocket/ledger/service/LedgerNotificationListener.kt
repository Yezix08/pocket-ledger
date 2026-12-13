package com.pocket.ledger.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.content.edit
import com.pocket.ledger.LedgerApp
import com.pocket.ledger.data.model.TxSource
import com.pocket.ledger.service.capture.AutoCapture
import com.pocket.ledger.service.capture.NotificationTextExtractor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 监听微信 / 支付宝的支付通知，交给 [AutoCapture] 解析入库。
 *
 * 注意：Android 13+ 需要在设置里手动给应用"通知使用权"，否则本服务不会被调用。
 */
class LedgerNotificationListener : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "listener created")
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        connected = true
        Log.i(TAG, "listener connected, active=${activeNotifications?.size ?: 0}")
        PermissionDoctor.markConnected(applicationContext)
        // 记住曾经连上过，之后被系统关掉才能提醒
        AccessibilityWatchdog.markNotificationListenerEnabled(applicationContext)
        AccessibilityWatchdog.ensureScheduled(applicationContext)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        connected = false
        Log.w(TAG, "listener disconnected, requesting rebind")
        // 系统短暂断开时主动请求重绑（不需要用户操作）
        runCatching {
            requestRebind(android.content.ComponentName(this, LedgerNotificationListener::class.java))
        }.onFailure { Log.w(TAG, "rebind failed: ${it.message}") }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        val notification = sbn ?: return
        val pkg = notification.packageName ?: return
        val source = when (pkg) {
            PKG_WECHAT -> TxSource.AUTO_WECHAT
            PKG_ALIPAY -> TxSource.AUTO_ALIPAY
            PKG_TAOBAO, PKG_TMALL, PKG_PDD -> TxSource.AUTO_OTHER
            else -> return
        }
        val text = NotificationTextExtractor.extract(notification.notification)
        // 诊断用：连"空文本"也记，证明通知确实到过
        recordRecent(applicationContext, pkg, text.ifBlank { "(无文本)" })
        if (text.isBlank()) return
        Log.d(TAG, "posted from $pkg: $text")

        val app = applicationContext as? LedgerApp ?: return
        scope.launch {
            val enabled = runCatching { app.settings.settings.first().autoCaptureEnabled }.getOrDefault(true)
            if (!enabled) return@launch
            AutoCapture.handle(applicationContext, text, source)
        }
    }

    private fun recordRecent(context: android.content.Context, pkg: String, text: String) {
        runCatching {
            val prefs = context.getSharedPreferences("auto_capture", android.content.Context.MODE_PRIVATE)
            val fmt = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.getDefault())
            val line = "${fmt.format(java.util.Date())}|$pkg|${text.replace("\n", " ").take(120)}"
            val old = prefs.getString("recent_notifications", null).orEmpty()
                .split("\n").filter { it.isNotBlank() }
            prefs.edit { putString("recent_notifications", (listOf(line) + old).take(10).joinToString("\n")) }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?) = Unit

    override fun onDestroy() {
        connected = false
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "LedgerNotifListener"
        const val PKG_WECHAT = "com.tencent.mm"
        const val PKG_ALIPAY = "com.eg.android.AlipayGphone"
        const val PKG_TAOBAO = "com.taobao.taobao"
        const val PKG_TMALL = "com.tmall.wireless"
        const val PKG_PDD = "com.xunmeng.pinduoduo"

        /** 监听服务当前是否真的连着（权限开着不代表服务活着） */
        @Volatile
        var connected: Boolean = false
            private set

        /** 设置页「重连通知监听」：主动请求系统重新绑定，不用去系统设置里反复关开 */
        fun requestRebindNow(context: android.content.Context) {
            runCatching {
                requestRebind(android.content.ComponentName(context, LedgerNotificationListener::class.java))
            }.onFailure { Log.w(TAG, "manual rebind failed: ${it.message}") }
        }
    }
}
