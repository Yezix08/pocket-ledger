package com.pocket.ledger.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.RemoteViews
import com.pocket.ledger.LedgerApp
import com.pocket.ledger.MainActivity
import com.pocket.ledger.R
import com.pocket.ledger.data.model.TxType
import com.pocket.ledger.util.Dates
import com.pocket.ledger.util.Money
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 桌面小组件：本月剩余预算 / 已用 / 今日支出 */
class LedgerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                LedgerWidget.render(context, appWidgetManager, appWidgetIds)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

object LedgerWidget {

    private const val TAG = "LedgerWidget"

    fun refresh(context: Context) {
        runCatching {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, LedgerWidgetProvider::class.java))
            if (ids.isEmpty()) return
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                render(context, manager, ids)
            }
        }.onFailure { Log.w(TAG, "refresh failed: ${it.message}") }
    }

    suspend fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val app = context.applicationContext as? LedgerApp ?: return
        val settings = app.settings.settings.first()
        val bookId = settings.currentBookId
        val now = System.currentTimeMillis()
        val monthKey = Dates.monthKeyOf(now)
        val range = Dates.monthRange(now)
        val used = app.repository.sumBetween(bookId, TxType.EXPENSE, range.first, range.last + 1)
        val budget = app.repository.budgetOf(bookId, monthKey)?.totalAmount
        val todayStart = Dates.fromLocalDate(Dates.localDateOf(now))
        val todayEnd = Dates.fromLocalDate(Dates.localDateOf(now).plusDays(1))
        val today = app.repository.sumBetween(bookId, TxType.EXPENSE, todayStart, todayEnd)
        val balance = settings.openingFor(bookId) +
            app.repository.allIncome(bookId).first() -
            app.repository.allExpense(bookId).first()

        val views = RemoteViews(context.packageName, R.layout.widget_ledger)
        views.setTextViewText(R.id.widget_title, context.getString(R.string.widget_title_default))
        views.setTextViewText(R.id.widget_remain, Money.yuan(balance))
        if (budget != null && budget > 0) {
            val remain = (budget - used).coerceAtLeast(0.0)
            views.setTextViewText(R.id.widget_sub, "预算剩 ${Money.yuan(remain)} · 已用 ${Money.yuan(used)}")
        } else {
            views.setTextViewText(R.id.widget_sub, "本月已用 ${Money.yuan(used)}")
        }
        views.setTextViewText(R.id.widget_today, "今日 ${Money.yuan(today)}")

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        views.setOnClickPendingIntent(R.id.widget_root, pi)

        ids.forEach { id -> manager.updateAppWidget(id, views) }
    }
}
