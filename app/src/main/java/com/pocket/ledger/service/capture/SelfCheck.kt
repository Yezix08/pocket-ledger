package com.pocket.ledger.service.capture

import com.pocket.ledger.data.model.TxSource
import com.pocket.ledger.data.model.TxType

/**
 * 手机上可直接点的解析自检：用几条真实格式的通知文本跑一遍解析器，
 * 不改数据库、不发通知，只告诉你"这台手机上的识别逻辑是通的"。
 */
object SelfCheck {

    data class Case(
        val title: String,
        val text: String,
        val source: TxSource,
        val expectAmount: Double?,
        val expectMerchant: String?,
        val expectType: TxType?,
    )

    data class Result(
        val title: String,
        val passed: Boolean,
        val detail: String,
    )

    private val cases = listOf(
        Case(
            title = "微信 · 支出（带商户）",
            text = "微信支付 微信支付凭证 已支付 ¥12.50 收款方: 瑞幸咖啡",
            source = TxSource.AUTO_WECHAT,
            expectAmount = 12.50,
            expectMerchant = "瑞幸咖啡",
            expectType = TxType.EXPENSE,
        ),
        Case(
            title = "支付宝 · 付款成功",
            text = "支付宝 你已成功付款15.00元",
            source = TxSource.AUTO_ALIPAY,
            expectAmount = 15.00,
            expectMerchant = "",
            expectType = TxType.EXPENSE,
        ),
        Case(
            title = "微信 · 收入到账",
            text = "微信支付 收款到账 2000.00元 备注：生活费",
            source = TxSource.AUTO_WECHAT,
            expectAmount = 2000.00,
            expectMerchant = null,
            expectType = TxType.INCOME,
        ),
        Case(
            title = "支付宝 · 千分位 + 余额干扰",
            text = "支付宝 支付成功 ¥1,234.56 余额 ¥88.00 商户: 京东",
            source = TxSource.AUTO_ALIPAY,
            expectAmount = 1234.56,
            expectMerchant = "京东",
            expectType = TxType.EXPENSE,
        ),
        Case(
            title = "微信 · 收红包",
            text = "微信红包 你领取了张三的红包，已存入零钱 5.00元",
            source = TxSource.AUTO_WECHAT,
            expectAmount = 5.00,
            expectMerchant = "张三",
            expectType = TxType.INCOME,
        ),
        Case(
            title = "微信运动 · 不该记账",
            text = "微信运动 今天走了 8000 步 点赞排行榜",
            source = TxSource.AUTO_WECHAT,
            expectAmount = null,
            expectMerchant = null,
            expectType = null,
        ),
    )

    fun run(): List<Result> = cases.map { case ->
        val parsed = runCatching { PayParser.parse(case.text, case.source) }
            .getOrElse { return@map Result(case.title, false, "解析抛异常：${it.message}") }
        val amountOk = when (val expect = case.expectAmount) {
            null -> parsed.amount == null
            else -> parsed.amount != null && kotlin.math.abs(parsed.amount - expect) < 0.005
        }
        val merchantOk = when (val expect = case.expectMerchant) {
            null -> true
            else -> parsed.merchant == expect
        }
        val typeOk = case.expectType == null || parsed.type == case.expectType
        val pass = amountOk && merchantOk && typeOk
        val detail = if (pass) {
            val amountText = parsed.amount?.let { "¥$it" } ?: "不记账"
            "$amountText · ${parsed.merchant.ifBlank { "无商户" }} · ${if (parsed.pending) "待确认" else "直接入账"}"
        } else {
            "期望 ${case.expectAmount ?: "不记账"} / ${case.expectMerchant ?: "-"}，实际 ${parsed.amount} / ${parsed.merchant.ifBlank { "空" }}"
        }
        Result(case.title, pass, detail)
    }
}
