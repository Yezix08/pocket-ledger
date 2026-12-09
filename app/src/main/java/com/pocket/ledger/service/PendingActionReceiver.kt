package com.pocket.ledger.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.pocket.ledger.LedgerApp
import com.pocket.ledger.data.model.TxStatus
import com.pocket.ledger.service.capture.PendingNotifier
import com.pocket.ledger.util.Money
import com.pocket.ledger.widget.LedgerWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** 通知栏上的按钮：确认待确认账单 / 测试流体云状态切换 */
class PendingActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_CONFIRM -> confirm(context, intent.getLongExtra(EXTRA_TX_ID, -1L))
            ACTION_UNDO -> undo(context, intent.getLongExtra(EXTRA_TX_ID, -1L))
            ACTION_TEST_CONFIRM -> {
                Log.i(TAG, "self test confirmed")
                PendingNotifier.showConfirmed(
                    context,
                    PendingNotifier.TEST_NOTIFY_ID.toLong(),
                    "¥12.50",
                    "测试商户",
                )
            }

            else -> Unit
        }
    }

    private fun confirm(context: Context, txId: Long) {
        if (txId <= 0L) return
        val app = context.applicationContext as? LedgerApp
        if (app == null) {
            Log.w(TAG, "app not ready, ignore confirm for $txId")
            return
        }
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val tx = app.repository.byId(txId)
                if (tx != null && tx.status == TxStatus.PENDING) {
                    app.repository.update(tx.copy(status = TxStatus.NORMAL))
                    // 不立刻撤掉，先原地变成「已确认」，2.5 秒后自动消失
                    PendingNotifier.showConfirmed(
                        context,
                        txId,
                        Money.yuan(tx.amount),
                        tx.merchant.ifBlank { "未知商户" },
                    )
                } else {
                    PendingNotifier.cancel(context, txId)
                }
                LedgerWidget.refresh(context)
                Log.i(TAG, "confirmed pending tx=$txId")
            } catch (t: Throwable) {
                Log.w(TAG, "confirm failed: ${t.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun undo(context: Context, txId: Long) {
        if (txId <= 0L) return
        val app = context.applicationContext as? LedgerApp
        if (app == null) {
            Log.w(TAG, "app not ready, ignore undo for $txId")
            return
        }
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val tx = app.repository.byId(txId)
                if (tx != null) {
                    app.repository.deleteById(txId)
                    PendingNotifier.showUndone(context, txId, Money.yuan(tx.amount), tx.merchant)
                } else {
                    PendingNotifier.cancel(context, txId)
                }
                LedgerWidget.refresh(context)
                Log.i(TAG, "undone tx=$txId")
            } catch (t: Throwable) {
                Log.w(TAG, "undo failed: ${t.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "PendingActionReceiver"
        const val ACTION_CONFIRM = "com.pocket.ledger.action.CONFIRM_PENDING"
        const val ACTION_UNDO = "com.pocket.ledger.action.UNDO_CAPTURE"
        const val ACTION_TEST_CONFIRM = "com.pocket.ledger.action.TEST_CONFIRM"
        const val EXTRA_TX_ID = "tx_id"
    }
}
