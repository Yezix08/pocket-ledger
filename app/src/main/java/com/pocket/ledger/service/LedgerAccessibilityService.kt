package com.pocket.ledger.service

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.pocket.ledger.LedgerApp
import com.pocket.ledger.data.model.TxSource
import com.pocket.ledger.service.capture.AutoCapture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 兜底通道：当微信/支付宝的通知读不到时，从"支付成功"页面文字里补一笔。
 *
 * 刻意做得很保守：
 * - 只处理微信/支付宝两个包名
 * - 只处理含"支付成功 / 付款成功 / 交易成功"等终态字样的页面
 * - 由 [AutoCapture] 按"同来源 + 同金额 + 2 分钟"去重，避免与通知通道重复记账
 */
class LedgerAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastFireAt = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "accessibility connected")
        // 记住"已经开通过"，之后被系统关掉才能提醒用户
        AccessibilityWatchdog.markEnabled(this)
        AccessibilityWatchdog.ensureScheduled(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        val pkg = e.packageName?.toString() ?: return
        val source = when (pkg) {
            LedgerNotificationListener.PKG_WECHAT -> TxSource.AUTO_WECHAT
            LedgerNotificationListener.PKG_ALIPAY -> TxSource.AUTO_ALIPAY
            LedgerNotificationListener.PKG_TAOBAO,
            LedgerNotificationListener.PKG_TMALL,
            LedgerNotificationListener.PKG_PDD,
            -> TxSource.AUTO_OTHER
            else -> return
        }
        val text = buildText(e)
        if (text.isBlank()) return
        val hasTerminal = TERMINAL_HINTS.any { text.contains(it) }
        val hasMoney = text.contains("¥") || text.contains("￥") || text.contains("元")
        val hasPaymentWord = PAYMENT_WORDS.any { text.contains(it) }
        // 终态词直接放行；转账/红包页往往只有金额 + "收款/转账"字样，也放行（真正的过滤在 PayParser）
        if (!hasTerminal && !(hasMoney && hasPaymentWord)) return

        val now = System.currentTimeMillis()
        if (now - lastFireAt < FIRE_GAP_MS) return
        lastFireAt = now

        val app = applicationContext as? LedgerApp ?: return
        scope.launch {
            val settings = runCatching { app.settings.settings.first() }.getOrNull() ?: return@launch
            if (!settings.autoCaptureEnabled) return@launch
            Log.d(TAG, "accessibility capture: $text")
            // 先尝试给"通知没认出商户"的那笔补上商户；补到了就不用再记一笔
            val enriched = runCatching { AutoCapture.enrichPending(applicationContext, text, source) }
                .getOrDefault(false)
            if (enriched) {
                Log.i(TAG, "enriched pending transaction from page")
                return@launch
            }
            AutoCapture.handle(applicationContext, "[无障碍] $text", source)
        }
    }

    private fun buildText(event: AccessibilityEvent): String {
        val parts = mutableListOf<String>()
        event.text?.forEach { if (!it.isNullOrBlank()) parts += it.toString() }
        event.contentDescription?.takeIf { !it.isNullOrBlank() }?.let { parts += it.toString() }
        // 页面变化时 event.text 往往是空的，退一步去读窗口树
        if (parts.isEmpty()) {
            runCatching {
                val root = rootInActiveWindow ?: return@runCatching
                val queue = ArrayDeque<android.view.accessibility.AccessibilityNodeInfo?>()
                queue.add(root)
                var visited = 0
                while (queue.isNotEmpty() && visited < 80) {
                    val node = queue.removeFirst() ?: continue
                    visited++
                    node.text?.takeIf { it.isNotBlank() }?.let { parts += it.toString() }
                    for (i in 0 until node.childCount) queue.add(node.getChild(i))
                }
            }
        }
        return parts.joinToString(" ").take(600)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "LedgerAccessibility"
        private const val FIRE_GAP_MS = 800L
        private val TERMINAL_HINTS = listOf(
            "支付成功", "付款成功", "交易成功", "已支付", "消费成功", "转账成功",
            // 收红包 / 收转账的页面文字
            "已收款", "收款成功", "红包已领取", "已存入零钱", "已被接收", "已接收", "领取了",
            "待你收款",
        )

        private val PAYMENT_WORDS = listOf("转账", "红包", "收款", "支付", "付款")
    }
}
