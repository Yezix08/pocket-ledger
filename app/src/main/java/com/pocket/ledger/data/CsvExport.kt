package com.pocket.ledger.data

import com.pocket.ledger.data.db.TransactionEntity
import com.pocket.ledger.data.model.label
import com.pocket.ledger.util.Dates
import com.pocket.ledger.util.Money
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 导出 CSV：Excel / 微信 / 支付宝都能打开 */
object CsvExport {

    private val formatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun build(transactions: List<TransactionEntity>, exportedAt: Long = System.currentTimeMillis()): String {
        val sb = StringBuilder()
        sb.append("导出时间,").append(escape(formatTime(exportedAt))).append('\n')
        sb.append("时间,类型,金额,分类,商户,备注,状态,来源\n")
        transactions.forEach { tx ->
            sb.append(
                listOf(
                    formatTime(tx.timestamp),
                    if (tx.type.name == "INCOME") "收入" else "支出",
                    Money.fmt(tx.amount),
                    tx.categoryName,
                    tx.merchant,
                    tx.note,
                    tx.status.label(),
                    tx.source.label(),
                ).joinToString(",", transform = ::escape),
            ).append('\n')
        }
        return sb.toString()
    }

    fun escape(value: String): String = "\"" + value.replace("\"", "\"\"") + "\""

    private fun formatTime(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(formatter)
}
