package com.pocket.ledger.service.capture

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import com.pocket.ledger.R

/**
 * Android 16（API 36）Live Updates / 流体云。
 *
 * 实测确认过的真实 API（不是猜的，来源：platforms/android-36/android.jar）：
 * - Notification.ProgressStyle：setProgress / setProgressIndeterminate / setStyledByProgress / setProgressPoints
 * - Notification.Builder#setShortCriticalText(String)
 * - NotificationManager#canPostPromotedNotifications()
 * - Notification.FLAG_PROMOTED_ONGOING
 * - Build.VERSION_CODES.BAKLAVA == 36
 *
 * 单独放一个 @RequiresApi(36) 类里，老系统只会在 SDK_INT 判断处跳过，
 * 不会因为校验未知类而在旧机上抛 VerifyError。
 */
@RequiresApi(Build.VERSION_CODES.BAKLAVA)
internal object LiveUpdates {

    /**
     * 构建"实时活动"通知：进度样式 + 短关键文本（金额）。
     * 是否真的被系统升级成流体云由 ColorOS 决定，我们可以用 [canPromote] 查询。
     */
    fun build(
        context: Context,
        channelId: String,
        title: String,
        text: String,
        criticalText: String,
        contentIntent: PendingIntent,
        action: Notification.Action? = null,
        timeoutMs: Long? = null,
        secondaryAction: Notification.Action? = null,
    ): Notification {
        val progressStyle = Notification.ProgressStyle()
            .setProgressIndeterminate(true)
            .setStyledByProgress(false)

        val builder = Notification.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_ledger)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentIntent)
            .setStyle(progressStyle)
            .setShortCriticalText(criticalText)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
        if (timeoutMs != null) builder.setTimeoutAfter(timeoutMs)
        if (action != null) builder.addAction(action)
        if (secondaryAction != null) builder.addAction(secondaryAction)

        val notification = builder.build()
        // 关键：不带这个 flag，系统不会把它当成 promoted（流体云）通知，只会是普通常驻通知
        notification.flags = notification.flags or Notification.FLAG_PROMOTED_ONGOING
        return notification
    }

    /** 当前系统/机型是否允许我们发"提升为常驻"的通知 */
    fun canPromote(context: Context): Boolean {
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        return manager?.canPostPromotedNotifications() ?: false
    }
}
