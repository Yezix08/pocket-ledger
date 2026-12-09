package com.pocket.ledger.service.capture

import com.pocket.ledger.data.db.TransactionEntity
import com.pocket.ledger.data.model.TxStatus
import com.pocket.ledger.util.Money

/**
 * 解析结果 → 数据库实体。
 * 单独抽出来是为了能在 JVM 单测里验证"商户名进备注"这类映射规则。
 */
object CaptureMapper {

    fun toEntity(
        parsed: ParsedPayment,
        categoryId: Long,
        categoryName: String,
        now: Long,
        bookId: Long = 1L,
    ): TransactionEntity {
        val merchant = parsed.merchant.trim()
        return TransactionEntity(
            amount = Money.round2(parsed.amount ?: 0.0),
            type = parsed.type,
            categoryId = categoryId,
            categoryName = categoryName,
            // 需求 2：自动抓取时把商户名直接写进备注，用户拿到手就能看懂这笔是什么
            // PENDING（信息不全）时同样写入，方便事后确认
            note = merchant.take(80),
            timestamp = now,
            status = if (parsed.pending) TxStatus.PENDING else TxStatus.NORMAL,
            source = parsed.source,
            merchant = merchant,
            rawText = parsed.rawText,
            bookId = bookId,
        )
    }
}
