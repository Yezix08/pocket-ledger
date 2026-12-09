package com.pocket.ledger.service.capture

import android.app.Notification
import android.os.Build

/** 从通知里把能读到的文本都拼出来 */
object NotificationTextExtractor {

    fun extract(notification: Notification?): String {
        if (notification == null) return ""
        val extras = notification.extras ?: return ""
        val parts = mutableListOf<String>()

        fun add(key: String) {
            val v = extras.getCharSequence(key)?.toString()
            if (!v.isNullOrBlank()) parts += v
        }

        add(Notification.EXTRA_TITLE)
        add(Notification.EXTRA_TEXT)
        add(Notification.EXTRA_BIG_TEXT)
        add(Notification.EXTRA_SUB_TEXT)
        add(Notification.EXTRA_INFO_TEXT)
        add(Notification.EXTRA_SUMMARY_TEXT)
        add(Notification.EXTRA_CONVERSATION_TITLE)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            lines?.forEach { line -> if (!line.isNullOrBlank()) parts += line.toString() }
        }
        return parts.joinToString(" ")
    }
}
