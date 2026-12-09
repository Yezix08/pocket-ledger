package com.pocket.ledger.data.model

/** 收支类型 */
enum class TxType { INCOME, EXPENSE }

/** 记录状态：NORMAL 已确认；PENDING 自动抓取但信息不全，待用户确认 */
enum class TxStatus { NORMAL, PENDING }

/** 记录来源 */
enum class TxSource { MANUAL, AUTO_WECHAT, AUTO_ALIPAY, AUTO_OTHER }

fun TxType.label(): String = if (this == TxType.INCOME) "收入" else "支出"

fun TxSource.label(): String = when (this) {
    TxSource.MANUAL -> "手动"
    TxSource.AUTO_WECHAT -> "微信"
    TxSource.AUTO_ALIPAY -> "支付宝"
    TxSource.AUTO_OTHER -> "自动"
}

fun TxStatus.label(): String = if (this == TxStatus.PENDING) "待确认" else "已确认"
