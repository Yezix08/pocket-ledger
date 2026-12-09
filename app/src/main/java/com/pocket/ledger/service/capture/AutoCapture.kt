package com.pocket.ledger.service.capture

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
import androidx.core.net.toUri
import com.pocket.ledger.LedgerApp
import com.pocket.ledger.MainActivity
import com.pocket.ledger.R
import com.pocket.ledger.data.model.TxSource
import com.pocket.ledger.data.model.TxStatus
import com.pocket.ledger.data.model.label
import com.pocket.ledger.util.Dates
import com.pocket.ledger.util.Money
import com.pocket.ledger.widget.LedgerWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 自动抓取的总入口：解析通知文本 → 去重 → 落库 → 需要时发"待确认"提醒。
 * 通知监听服务和无障碍服务都走这里，保证两条通道的行为一致。
 */
object AutoCapture {

    private const val TAG = "AutoCapture"
    private const val DEDUPE_WINDOW_MS = 120_000L // 2 分钟内同来源同金额视为同一笔
    private const val ENRICH_WINDOW_MS = 180_000L // 3 分钟内允许无障碍补商户
    private const val A11Y_DEDUPE_MS = 5_000L // 无障碍同一页面反复触发时，5 秒内只记一次

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val recentKeys = object : LinkedHashMap<String, Long>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > 16
    }

    /** 无障碍通道专用：页面签名 + 金额，防止同一页被读两次记两笔 */
    private val recentA11y = object : LinkedHashMap<String, Long>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > 16
    }

    data class Outcome(
        val insertedId: Long = -1,
        val pending: Boolean = false,
        val ignoredReason: String? = null,
    )

    fun submit(context: Context, rawText: String, source: TxSource) {
        scope.launch { handle(context.applicationContext, rawText, source) }
    }

    suspend fun handle(context: Context, rawText: String, source: TxSource): Outcome =
        withContext(Dispatchers.IO) {
            try {
                val app = context.applicationContext as? LedgerApp ?: return@withContext Outcome(ignoredReason = "app 未初始化")
                val settings = runCatching { app.settings.settings.first() }.getOrNull()
                var parsed = PayParser.parse(rawText, source)
                val amount = parsed.amount ?: run {
                    // 只记"像账"的文本，免得聊天废话把诊断日志刷满
                    if (PayParser.looksLikePaymentText(rawText)) {
                        recordIgnored(context, rawText, parsed.reason)
                    }
                    return@withContext Outcome(ignoredReason = parsed.reason)
                }

                // 通知里读不到商户时，查用户之前手动补过的"通知特征 → 商户"
                if (parsed.merchant.isBlank() && settings != null) {
                    val remembered = settings.merchantMemory[PayParser.signature(rawText)]
                    if (!remembered.isNullOrBlank()) {
                        parsed = parsed.copy(
                            merchant = remembered,
                            categoryName = PayParser.guessCategory(remembered, parsed.type, rawText),
                            reason = "学习记忆",
                        )
                    }
                }

                // 默认抓到就入账；用户关掉「自动入账」后，金额>0 的记录也进待确认
                if (settings != null && !settings.autoConfirm && (parsed.amount ?: 0.0) > 0.0) {
                    parsed = parsed.copy(pending = true, reason = "待确认（自动入账已关闭）")
                }

                val bookId = settings?.currentBookId ?: 1L

                val key = "${source.name}|$amount|$bookId|${PayParser.signature(rawText)}"
                val now = System.currentTimeMillis()
                synchronized(recentKeys) {
                    val last = recentKeys[key]
                    if (last != null && now - last < DEDUPE_WINDOW_MS) {
                        recordIgnored(context, rawText, "重复通知")
                        return@withContext Outcome(ignoredReason = "重复通知")
                    }
                    recentKeys[key] = now
                }
                // 无障碍页面文本带时间前缀，同页两次事件文本不同；用"签名+金额"做 5 秒短窗判重
                if (rawText.startsWith("[无障碍]")) {
                    val a11yKey = "${source.name}|$amount|$bookId|${PayParser.signature(rawText)}"
                    synchronized(recentA11y) {
                        val last = recentA11y[a11yKey]
                        if (last != null && now - last < A11Y_DEDUPE_MS) {
                            recordIgnored(context, rawText, "同页面重复")
                            return@withContext Outcome(ignoredReason = "同页面重复")
                        }
                        recentA11y[a11yKey] = now
                    }
                }
                // 同金额但通知原文不同 = 另一笔（连续两笔 1 元转账）；原文相同才算重复
                val dbHits = app.repository.countRecentText(
                    bookId,
                    source,
                    amount,
                    rawText,
                    now - DEDUPE_WINDOW_MS,
                )
                if (dbHits > 0) {
                    recordIgnored(context, rawText, "已存在相同金额记录")
                    return@withContext Outcome(ignoredReason = "已存在相同金额记录")
                }

                val category = app.repository.ensureCategory(parsed.categoryName, parsed.type)
                val entity = CaptureMapper.toEntity(parsed, category.id, category.name, now, bookId)
                val id = app.repository.add(entity)
                if (entity.type == com.pocket.ledger.data.model.TxType.EXPENSE) {
                    com.pocket.ledger.service.BudgetAlerter.checkAfterExpense(context, app.repository, bookId)
                }
                com.pocket.ledger.widget.LedgerWidget.refresh(context)
                Log.i(
                    TAG,
                    "captured id=$id amount=$amount type=${parsed.type} pending=${parsed.pending} " +
                        "merchant=${parsed.merchant} reason=${parsed.reason}",
                )

                if (parsed.pending) {
                    // 0 元待确认（红包/转账预览）不弹实时卡，避免群聊预览刷屏；只进待确认列表
                    if (amount > 0.0) PendingNotifier.notifyPending(context, id, entity)
                } else if (settings?.liveCaptureCard != false) {
                    PendingNotifier.notifyCaptured(context, entity)
                }
                recordLastCapture(context, now, entity, parsed.reason)
                Outcome(insertedId = id, pending = parsed.pending)
            } catch (t: Throwable) {
                Log.e(TAG, "auto capture failed", t)
                Outcome(ignoredReason = "异常: ${t.message}")
            }
        }

    /**
     * 无障碍补商户：支付结果页通常有「收款方 / 商户名 / 付款给」。
     * 只在 3 分钟内、同来源、商户为空的 PENDING 记录上回填，避免改错。
     */
    suspend fun enrichPending(context: Context, pageText: String, source: TxSource): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val app = context.applicationContext as? LedgerApp ?: return@runCatching false
                val settings = app.settings.settings.first()
                val merchant = PayParser.extractMerchant(pageText)
                if (merchant.isBlank()) return@runCatching false

                val now = System.currentTimeMillis()
                val hit = app.repository.recent(settings.currentBookId, 20).firstOrNull { tx ->
                    tx.merchant.isBlank() && tx.source == source &&
                        now - tx.timestamp in 0..ENRICH_WINDOW_MS
                } ?: return@runCatching false

                val category = app.repository.ensureCategory(
                    PayParser.guessCategory(merchant, hit.type, ""),
                    hit.type,
                )
                val updated = hit.copy(
                    merchant = merchant,
                    note = merchant.take(80),
                    categoryId = category.id,
                    categoryName = category.name,
                    // 0 元记录仍然留在待确认，等用户补金额
                    status = if (hit.amount > 0.0) TxStatus.NORMAL else TxStatus.PENDING,
                )
                app.repository.update(updated)
                PendingNotifier.cancel(context, hit.id)
                if (settings.liveCaptureCard) PendingNotifier.notifyCaptured(context, updated)
                LedgerWidget.refresh(context)
                Log.i(TAG, "enriched tx=${hit.id} merchant=$merchant")
                true
            }.getOrDefault(false)
        }

    /** 最近被忽略的通知（诊断用）：time|reason|文本，最多 15 条 */
    private fun recordIgnored(context: Context, rawText: String, reason: String) {
        runCatching {
            val prefs = context.getSharedPreferences("auto_capture", Context.MODE_PRIVATE)
            val old = prefs.getString("ignored_log", null).orEmpty()
                .split("\n")
                .filter { it.isNotBlank() }
            val entry = "${System.currentTimeMillis()}|$reason|" +
                rawText.replace("\n", " ").take(180)
            val merged = (listOf(entry) + old).take(15)
            prefs.edit { putString("ignored_log", merged.joinToString("\n")) }
        }
    }

    private fun recordLastCapture(context: Context, at: Long, entity: com.pocket.ledger.data.db.TransactionEntity, reason: String) {
        runCatching {
            context.getSharedPreferences("auto_capture", Context.MODE_PRIVATE).edit {
                putLong("last_time", at)
                putString("last_summary", "${Dates.chineseDateTime(at)} ${entity.merchant.ifBlank { "未知商户" }} ${Money.yuan(entity.amount)} （$reason）")
            }
        }
    }
}

/**
 * 待确认账单提醒。
 * Android 16（API 36）上走 Live Updates / 流体云（ProgressStyle + 短关键文本），
 * 低版本退回普通高优先级通知。
 */
object PendingNotifier {

    private const val TAG = "PendingNotifier"

    /** 新 channel：重要性 HIGH，且是 v1.1 新建的，不受老 channel(DEFAULT) 影响 */
    const val CHANNEL_ID = "pending_live"
    private const val CHANNEL_NAME = "待确认账单（实时）"
    private const val GROUP = "pocket_ledger_pending"

    /** 「已记一笔」短卡的通知 id 偏移，避免和待确认的 txId 撞 */
    private const val CAPTURED_NOTIFY_BASE = 500_000
    const val TEST_NOTIFY_ID = 990_001
    private const val CAPTURE_CARD_MS = 8_000L
    private const val CONFIRM_CARD_MS = 2_500L
    private const val TEST_CARD_MS = 20_000L

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH).apply {
                description = "自动抓取到信息不全的账单时，用实时通知提醒你确认"
                enableVibration(true)
                enableLights(true)
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                setShowBadge(true)
            }
            manager.createNotificationChannel(channel)
            Log.i(TAG, "channel created: $CHANNEL_ID")
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    fun notifyPending(context: Context, txId: Long, entity: com.pocket.ledger.data.db.TransactionEntity) {
        // 权限已在 canPost() 里显式检查，外层还有 runCatching 兜底
        if (!canPost(context)) return
        runCatching {
            ensureChannel(context)

            val merchant = entity.merchant.ifBlank { "未知商户" }
            val direction = if (entity.type == com.pocket.ledger.data.model.TxType.EXPENSE) "支出" else "收入"
            val amountText = Money.yuan(entity.amount)
            val title = "待确认账单"
            val text = "$merchant · $direction $amountText"

            val contentIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_OPEN_PENDING, true)
                data = "pocketledger://pending/$txId".toUri()
            }
            val pi = PendingIntent.getActivity(
                context,
                txId.toInt(),
                contentIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            // 通知上的「确认入账」按钮，不用打开 App 就能确认
            val confirmIntent = Intent(context, com.pocket.ledger.service.PendingActionReceiver::class.java).apply {
                action = com.pocket.ledger.service.PendingActionReceiver.ACTION_CONFIRM
                putExtra(com.pocket.ledger.service.PendingActionReceiver.EXTRA_TX_ID, txId)
            }
            val confirmPi = PendingIntent.getBroadcast(
                context,
                (txId * 10 + 1).toInt(),
                confirmIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val confirmAction = Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(context, R.drawable.ic_stat_ledger),
                "确认入账",
                confirmPi,
            ).build()

            val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                if (LiveUpdates.canPromote(context)) {
                    Log.i(TAG, "promoted notifications allowed, posting as Live Update")
                } else {
                    Log.i(TAG, "promoted notifications not allowed, posting as progress notification")
                }
                runCatching {
                    LiveUpdates.build(context, CHANNEL_ID, title, text, amountText, pi, confirmAction)
                }.getOrElse { error ->
                    Log.w(TAG, "live update build failed, fallback: ${error.message}")
                    buildPlain(context, title, text, pi, confirmAction)
                }
            } else {
                buildPlain(context, title, text, pi, confirmAction)
            }

            NotificationManagerCompat.from(context).notify(txId.toInt(), notification)
        }.onFailure { Log.w(TAG, "notify failed: ${it.message}") }
    }

    private fun buildPlain(
        context: Context,
        title: String,
        text: String,
        contentIntent: PendingIntent,
        action: Notification.Action?,
        timeoutMs: Long? = null,
        secondaryAction: Notification.Action? = null,
    ): Notification {
        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_ledger)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentIntent)
            .setOngoing(timeoutMs == null)
            .setAutoCancel(timeoutMs != null)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setShowWhen(true)
            .setGroup(GROUP)
        if (timeoutMs != null) builder.setTimeoutAfter(timeoutMs)
        builder.setStyle(Notification.BigTextStyle().bigText("$title\n$text" + if (timeoutMs == null) "\n点开补充商户或分类" else ""))
        if (action != null) builder.addAction(action)
        if (secondaryAction != null) builder.addAction(secondaryAction)
        return builder.build()
    }

    /** 撤销后原地变「已撤销」，2 秒消失 */
    @android.annotation.SuppressLint("MissingPermission")
    fun showUndone(context: Context, txId: Long, amountText: String, merchant: String) {
        if (!canPost(context)) return
        runCatching {
            ensureChannel(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                txId.toInt(),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val title = "已撤销"
            val text = "${merchant.ifBlank { "未知商户" }} · $amountText"
            val notification = buildPlain(context, title, text, pi, null, CONFIRM_CARD_MS)
            NotificationManagerCompat.from(context).notify((CAPTURED_NOTIFY_BASE + txId).toInt(), notification)
        }.onFailure { Log.w(TAG, "undone card failed: ${it.message}") }
    }

    /** 抓取成功（信息完整）时发一条短实时卡片，几秒后自己消失 */
    @android.annotation.SuppressLint("MissingPermission")
    fun notifyCaptured(context: Context, entity: com.pocket.ledger.data.db.TransactionEntity) {
        if (!canPost(context)) return
        runCatching {
            ensureChannel(context)
            val amountText = Money.yuan(entity.amount)
            val merchant = entity.merchant.ifBlank { "未知商户" }
            val title = "已自动记账"
            val text = "${entity.categoryName} · $merchant"
            val notifyId = CAPTURED_NOTIFY_BASE + entity.id.toInt()

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_OPEN_TX_ID, entity.id)
                data = "pocketledger://tx/${entity.id}".toUri()
            }
            val pi = PendingIntent.getActivity(
                context,
                notifyId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val editAction = Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(context, R.drawable.ic_stat_ledger),
                "改一下",
                pi,
            ).build()

            // 一键撤销：误判的账不用打开 App 就能删掉
            val undoIntent = Intent(context, com.pocket.ledger.service.PendingActionReceiver::class.java).apply {
                action = com.pocket.ledger.service.PendingActionReceiver.ACTION_UNDO
                putExtra(com.pocket.ledger.service.PendingActionReceiver.EXTRA_TX_ID, entity.id)
            }
            val undoPi = PendingIntent.getBroadcast(
                context,
                (notifyId * 10 + 2),
                undoIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val undoAction = Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(context, R.drawable.ic_stat_ledger),
                "撤销",
                undoPi,
            ).build()

            val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                runCatching {
                    LiveUpdates.build(
                        context,
                        CHANNEL_ID,
                        title,
                        "$text · $amountText",
                        amountText,
                        pi,
                        editAction,
                        timeoutMs = CAPTURE_CARD_MS,
                        secondaryAction = undoAction,
                    )
                }.getOrElse { buildPlain(context, title, "$text · $amountText", pi, editAction, CAPTURE_CARD_MS, undoAction) }
            } else {
                buildPlain(context, title, "$text · $amountText", pi, editAction, CAPTURE_CARD_MS, undoAction)
            }
            NotificationManagerCompat.from(context).notify(notifyId, notification)
        }.onFailure { Log.w(TAG, "captured card failed: ${it.message}") }
    }

    /** 确认后把同一条通知原地更新成「已确认」，2.5 秒后自动消失（让用户看到状态变化） */
    @android.annotation.SuppressLint("MissingPermission")
    fun showConfirmed(context: Context, txId: Long, amountText: String, merchant: String) {
        if (!canPost(context)) return
        runCatching {
            ensureChannel(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                txId.toInt(),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val title = "已确认"
            val text = "${merchant.ifBlank { "未知商户" }} · $amountText"
            val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                runCatching {
                    LiveUpdates.build(context, CHANNEL_ID, title, text, amountText, pi, null, CONFIRM_CARD_MS)
                }.getOrElse { buildPlain(context, title, text, pi, null, CONFIRM_CARD_MS) }
            } else {
                buildPlain(context, title, text, pi, null, CONFIRM_CARD_MS)
            }
            NotificationManagerCompat.from(context).notify(txId.toInt(), notification)
        }.onFailure { Log.w(TAG, "confirm card failed: ${it.message}") }
    }

    /** 设置页的「发一条测试卡」：点通知上的按钮会变成「已确认」，用来验证流体云支不支持 */
    @android.annotation.SuppressLint("MissingPermission")
    fun postSelfTest(context: Context) {
        if (!canPost(context)) return
        runCatching {
            ensureChannel(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                TEST_NOTIFY_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val confirmIntent = Intent(context, com.pocket.ledger.service.PendingActionReceiver::class.java).apply {
                action = com.pocket.ledger.service.PendingActionReceiver.ACTION_TEST_CONFIRM
            }
            val confirmPi = PendingIntent.getBroadcast(
                context,
                TEST_NOTIFY_ID + 1,
                confirmIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val action = Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(context, R.drawable.ic_stat_ledger),
                "点一下确认",
                confirmPi,
            ).build()
            val title = "流体云测试"
            val text = "点下面的「点一下确认」看状态变化"
            val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                runCatching {
                    LiveUpdates.build(context, CHANNEL_ID, title, text, "¥12.50", pi, action, TEST_CARD_MS)
                }.getOrElse { buildPlain(context, title, text, pi, action, TEST_CARD_MS) }
            } else {
                buildPlain(context, title, text, pi, action, TEST_CARD_MS)
            }
            NotificationManagerCompat.from(context).notify(TEST_NOTIFY_ID, notification)
        }.onFailure { Log.w(TAG, "self test failed: ${it.message}") }
    }

    /** 用户把 PENDING 改成 NORMAL / 删掉记录后，取消对应的实时通知 */
    fun cancel(context: Context, txId: Long) {
        if (txId <= 0L) return
        runCatching {
            NotificationManagerCompat.from(context).cancel(txId.toInt())
            Log.i(TAG, "cancelled notification for tx=$txId")
        }.onFailure { Log.w(TAG, "cancel failed: ${it.message}") }
    }

    private fun canPost(context: Context): Boolean {
        val runtimeGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        return runtimeGranted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
}
