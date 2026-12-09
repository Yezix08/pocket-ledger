package com.pocket.ledger.service.capture

import com.pocket.ledger.data.db.DefaultData
import com.pocket.ledger.data.model.TxSource
import com.pocket.ledger.data.model.TxType

/**
 * 自动抓取解析结果。
 * amount 为 null 表示"这条通知不是一笔账"，调用方应直接忽略。
 */
data class ParsedPayment(
    val amount: Double?,          // 元，正数；null = 没识别到金额
    val type: TxType,             // 收入 / 支出
    val merchant: String,         // 商户或对方名称，空串表示没识别出
    val categoryName: String,     // 猜测的分类名
    val pending: Boolean,         // 是否要标记为"待确认"
    val reason: String,           // 为什么待确认 / 判定依据
    val rawText: String,          // 原始通知文本
    val source: TxSource,
)

object PayParser {

    /** 金额上限：超过就当异常（待确认） */
    private const val MAX_SANE_AMOUNT = 1_000_000.0

    private val currencyAmount = Regex("""(?:¥|￥)\s*([0-9][0-9,]{0,9}(?:\.[0-9]{1,2})?)""")
    private val yuanSuffix = Regex("""([0-9][0-9,]{0,9}(?:\.[0-9]{1,2})?)\s*元""")
    private val keywordAmount = Regex(
        """(?:金额|付款|收款|支付|消费|转账|扣款|扣费|到账)\s*[:：]?\s*(?:¥|￥)?\s*([0-9][0-9,]{0,9}(?:\.[0-9]{1,2})?)"""
    )

    private val incomeHints = listOf(
        "收款", "已到账", "到账", "收款到账", "转入", "退款", "已退还", "红包已领取",
        "收入", "入账", "收到", "领取了", "收到红包", "收到一个红包", "领取红包",
        "红包已存入", "存入零钱", "红包到账", "已存入零钱",
    )
    private val expenseHints = listOf(
        "付款", "支付成功", "已支付", "消费", "支出", "转账给", "扣款", "已付款", "成功付款",
        "付款成功", "转出", "缴费", "发出红包", "发送红包", "发了一个红包", "发红包",
        "扣费", "已扣费", "充值",
    )

    /** 强特征：哪怕金额没解析出来，也说明这是一笔真账，值得让用户补 */
    private val strongHints = listOf(
        "已支付", "支付成功", "付款成功", "成功付款", "收款到账", "交易成功", "已到账", "扣款成功",
        "扣费成功", "已扣款", "已扣费", "自动扣款", "扣款完成", "扣费完成", "扫码成功",
        "充值成功", "充值到账", "缴费成功",
    )

    /** 交通出行类：支付宝/微信乘车码、地铁公交自动扣费 */
    private val transitHints = listOf(
        "乘车码", "地铁", "公交", "轨道交通", "乘车", "刷码", "扫码乘车", "交通卡", "出行扣费", "地铁扣费",
    )

    /** 明显不是账目的通知，直接忽略 */
    private val noiseHints = listOf(
        "验证码", "登录", "微信运动", "步数", "更新提醒", "隐私政策", "广告",
        "一起听", "语音通话", "视频通话", "正在通话", "领取红包封面", "好友申请",
        "朋友圈", "公众号", "账单查询", "余额宝收益",
    )

    /**
     * 营销 / 广告 / 群消息特征词：出现任意一个就整条忽略。
     * 这类文本常带「0.1元喝奶茶」「最高6元」「限时」「红包只给你」，
     * 金额和"红包"都齐全，但根本不是账。
     */
    private val marketingHints = listOf(
        "广告", "推广", "赞助", "营销", "立减", "满减", "优惠券", "领券", "红包雨",
        "抽奖", "元起", "补贴", "返现", "分享视频",
        "在线发牌", "省流量", "后台听视频", "请你吃饭", "抽一得三", "直播间", "视频号",
        "扫码领取", "扫码领", "领取福利", "点击领", "免费领", "抽一",
    )

    /** 真正的支付终态词：有它才算一笔账 */
    private val terminalHints = listOf(
        "已支付", "支付成功", "付款成功", "成功付款", "收款到账", "交易成功",
        "已到账", "扣款成功", "消费成功", "已付款", "已收款", "付款完成", "支付完成",
        "扣费成功", "已扣款", "已扣费", "自动扣款", "扣款完成", "扣费完成", "扫码成功",
        "充值成功", "充值到账", "缴费成功",
    )

    /** 红包类：合法的红包到账 / 发红包也允许没有终态词 */
    private val redPacketHints = listOf(
        "领取了", "收到红包", "收到一个红包", "红包已存入", "存入零钱", "红包到账",
        "红包已领取", "发了一个红包", "发出红包", "发送红包", "发红包",
        "红包已发出", "已发出红包", "领取红包", "红包已收",
        // 微信聊天里的红包预览（没有金额，只有这句默认祝福）
        "恭喜发财", "大吉大利",
    )

    /** 转账类：有些到账/被收通知只有这些说法，金额在别处 */
    private val transferHints = listOf(
        "转账成功", "已收款", "收款成功", "已转账", "转账到账", "已收到转账",
        // 微信转账页面：待收款 / 已被接收
        "待你收款", "已被接收", "请收款", "待收款", "已被领取", "微信转账",
    )

    /** 支付前的确认/输入页：出现这些就说明还没付，别记 */
    private val prePaymentStrong = listOf("添加转账说明", "塞钱进红包", "请填写金额")
    private val prePaymentWeak = listOf("付款方式", "使用零钱")

    /** 按优先级排列：越具体的越先匹配 */
    private val merchantPatterns = listOf(
        // 微信红包：你领取了「张三」的红包
        Regex("""领取了\s*(.{1,16}?)\s*的红包"""),
        Regex("""(.{1,16}?)\s*发来的红包"""),
        Regex("""来自\s*(.{1,16}?)\s*的红包"""),
        // 微信拆红包结果页：「小号 叶子啊 的红包」（只允许中文/字母，避免把时间、括号吞进来）
        Regex("""([\p{IsHan}A-Za-z·\s]{1,16}?)\s*的红包"""),
        Regex("""收款方\s*[:：]\s*([^\s，,。；;:：]{1,24})"""),
        Regex("""商户(?:名称|全称)?\s*[:：]\s*([^\s，,。；;:：]{1,24})"""),
        Regex("""对方\s*[:：]\s*([^\s，,。；;:：]{1,24})"""),
        Regex("""付款给\s*[:：]?\s*(.{1,24}?)(?:[，,。！!；;\s]|$)"""),
        Regex("""向\s*(.{1,24}?)\s*(?:付款|转账|支付)"""),
        Regex("""在\s*(.{1,24}?)\s*(?:消费|支付|付款)"""),
        Regex("""([\p{IsHan}A-Za-z·\s]{1,16}?)\s*收款"""),
    )

    private val appNameHints = listOf("微信支付", "微信", "支付宝", "Alipay", "WeChat")

    /** 这些词单独出现时不是商户，宁可留空让用户补 */
    private val merchantStopwords = setOf(
        "支付", "付款", "转账", "收款", "消费", "成功", "已支付", "支付成功", "付款成功",
        "交易", "账单", "通知", "零钱", "余额", "银行卡", "花呗", "详情",
        "红包", "一个红包", "发了一个红包", "领取红包", "收到红包",
        // 通知里的结构性词，永远不是商户
        "凭证", "支付凭证", "交易凭证", "金额", "付款金额", "收款金额", "交易金额",
        "订单", "订单号", "商户", "商户名", "收款方", "付款方", "对方", "备注",
        "已付款", "已收款", "交易成功", "当前", "状态", "支付方式", "零钱通",
        // 页面上的"你/我/请/待"这类人称残片，不是商户
        "待你", "请你", "向你", "给你", "给我", "你已", "我已", "你", "我",
    )

    private val merchantNoise = Regex(
        """(?:凭证|通知|详情|支付成功|付款成功|交易成功|已支付|已付款|已收款|成功|完成|金额|订单|状态|方式|零钱通?)""",
    )

    fun parse(rawText: String, source: TxSource): ParsedPayment {
        // 无障碍通道的文本带 "[无障碍] 17:23 " 前缀，先去掉，否则会被当成商户
        val text = normalize(rawText)
            .removePrefix("[无障碍]")
            .trim()
            .replace(Regex("""^\d{1,2}:\d{2}\s*"""), "")
        val empty = ParsedPayment(null, TxType.EXPENSE, "", "", false, "无金额/非支付文本", rawText, source)
        if (text.isBlank()) return empty
        if (noiseHints.any { text.contains(it) }) return empty.copy(reason = "噪声通知")
        // 营销 / 广告 / 群消息：金额再像也不记
        if (marketingHints.any { text.contains(it) }) return empty.copy(reason = "营销/广告文本")
        // 无障碍抓的是整屏文字，聊天/推送会很长；真正的支付结果页很短
        val fromAccessibility = rawText.startsWith("[无障碍]")
        if (fromAccessibility && text.length > 400) return empty.copy(reason = "无障碍文本过长")

        val hasMoneySignal = text.contains("¥") || text.contains("￥") || text.contains("元") ||
            expenseHints.any { text.contains(it) } || incomeHints.any { text.contains(it) }

        val type = guessType(text)
        val merchant = extractMerchant(text)
        val amount = extractAmount(text)

        val strong = terminalHints.any { text.contains(it) }
        val redPacket = text.contains("红包") && redPacketHints.any { text.contains(it) }
        val transfer = transferHints.any { text.contains(it) } ||
            (text.contains("转账") && Regex("""(?:向|给).{1,16}(?:转账|付款)""").containsMatchIn(text))
        val transit = transitHints.any { text.contains(it) }
        val keywordEvidence = keywordAmount.containsMatchIn(text)

        // 支付 / 输入页：输入控件特征词，出现就说明还没付出去
        if (prePaymentStrong.any { text.contains(it) }) {
            return empty.copy(reason = "支付前页面")
        }
        if (prePaymentWeak.any { text.contains(it) } && !strong && !redPacket) {
            return empty.copy(reason = "支付前页面")
        }

        if (amount == null) {
            // 强特征 + 钱味：说明真有一笔账，只是金额没读出来 → 0 元待确认，让用户补
            if (strong && hasMoneySignal) {
                return ParsedPayment(
                    amount = 0.0,
                    type = type,
                    merchant = merchant,
                    categoryName = guessCategory(merchant, type, text),
                    pending = true,
                    reason = "金额格式异常",
                    rawText = rawText,
                    source = source,
                )
            }
            // 红包 / 转账的通知经常不带金额：也记 0 元待确认，别直接漏掉
            if (redPacket || transfer) {
                return ParsedPayment(
                    amount = 0.0,
                    type = type,
                    merchant = merchant,
                    categoryName = guessCategory(merchant, type, text),
                    pending = true,
                    reason = if (redPacket) "红包金额未识别" else "转账金额未识别",
                    rawText = rawText,
                    source = source,
                )
            }
            return empty
        }
        if (!hasMoneySignal) return empty
        // 关键闸门：没有终态词、不是红包/转账、也不是"支付/金额: X"这种明确字段 → 不是账
        if (!strong && !redPacket && !transfer && !keywordEvidence && !transit) {
            return empty.copy(reason = "缺少支付语境")
        }
        if (fromAccessibility && !strong && !redPacket && !transfer && !(transit && keywordEvidence)) {
            return empty.copy(reason = "无障碍文本缺少终态词")
        }

        val suspicious = amount <= 0.0 || amount >= MAX_SANE_AMOUNT
        // 默认直接入账：商户没识别出来也不拦，先记上再让用户从通知里改
        val pending = suspicious
        val reason = when {
            suspicious -> "金额异常"
            transit -> "交通出行自动扣费"
            merchant.isBlank() -> "未识别商户（已自动入账）"
            else -> "自动识别"
        }
        return ParsedPayment(
            amount = amount,
            type = type,
            merchant = merchant,
            categoryName = guessCategory(merchant, type, text),
            pending = pending,
            reason = reason,
            rawText = rawText,
            source = source,
        )
    }

    fun extractAmount(text: String): Double? {
        val candidates = mutableListOf<Pair<Double, Int>>()
        fun collect(regex: Regex) {
            regex.findAll(text).forEach { m ->
                toDouble(m.groupValues[1])?.let { v ->
                    if (v > 0.0) candidates.add(v to m.range.first)
                }
            }
        }
        collect(currencyAmount)
        collect(yuanSuffix)
        if (candidates.isEmpty()) collect(keywordAmount)
        if (candidates.isEmpty()) return null
        // 排除"余额 ¥88.00""优惠 ¥5.00"这类不是本笔金额的数字
        val real = candidates.filterNot { (_, start) -> isNoiseContext(text, start) }
        val pool = if (real.isNotEmpty()) real else candidates
        return pool.maxByOrNull { it.first }?.first
    }

    private val noiseContexts = listOf("余额", "剩余", "可用", "累计", "优惠", "折扣", "减免", "红包", "积分", "总额")

    private fun isNoiseContext(text: String, index: Int): Boolean {
        val from = (index - 8).coerceAtLeast(0)
        val prefix = text.substring(from, index)
        return noiseContexts.any { prefix.contains(it) }
    }

    fun guessType(text: String): TxType {
        val income = incomeHints.count { text.contains(it) }
        val expense = expenseHints.count { text.contains(it) }
        return if (income > expense) TxType.INCOME else TxType.EXPENSE
    }

    /**
     * 只从明确字段里取商户；取不到就返回空串。
     * 绝不把整段通知删删减减当商户（之前那条"退路"会把"凭证/金额"之类的残渣写进备注）。
     */
    fun extractMerchant(text: String): String {
        val normalized = normalize(text)
        for (pattern in merchantPatterns) {
            val m = pattern.find(normalized) ?: continue
            val cleaned = cleanMerchant(m.groupValues[1])
            if (cleaned.isNotBlank()) return cleaned
        }
        return ""
    }

    /** 诊断用：这段文本值不值得进「忽略日志」（聊天废话不记） */
    fun looksLikePaymentText(rawText: String): Boolean {
        val text = normalize(rawText)
        return text.contains("¥") || text.contains("￥") || text.contains("元") ||
            text.contains("红包") || text.contains("转账") || text.contains("收款") ||
            text.contains("支付") || text.contains("付款") || text.contains("金额") ||
            text.contains("扣款") || text.contains("到账")
    }

    /** 归一化后的"通知特征"，用于商户学习记忆：同一类通知签名相同 */
    fun signature(rawText: String): String = normalize(rawText)
        .replace(Regex("""[¥￥]?\s*[0-9][0-9,]*(?:\.[0-9]{1,2})?\s*元?"""), " ")
        .replace(Regex("""\d{1,4}[-/]\d{1,2}[-/]\d{1,2}"""), " ")
        .replace(Regex("""\d{1,2}:\d{2}(?::\d{2})?"""), " ")
        .replace(Regex("""[^\p{IsHan}A-Za-z]+"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
        .take(40)

    fun guessCategory(merchant: String, type: TxType, text: String = ""): String {
        val haystack = "$merchant $text"
        if (type == TxType.INCOME) {
            return when {
                // 微信红包：领取/到账，无论对方叫什么，都归到「红包」
                haystack.contains("红包") -> "红包"
                haystack.contains("生活费") -> "生活费"
                haystack.contains("兼职") || haystack.contains("工资") -> "兼职"
                else -> "其他"
            }
        }
        // 发红包 = 转出去一笔钱
        if (haystack.contains("红包")) return "转账"
        // 地铁/公交/乘车码：直接归交通，不依赖商户名
        if (transitHints.any { haystack.contains(it) }) return "交通"
        for ((keywords, category) in DefaultData.merchantRules) {
            if (keywords.any { merchant.contains(it, ignoreCase = true) }) return category
        }
        return "其他"
    }

    private fun cleanMerchant(raw: String): String {
        var s = raw
        appNameHints.forEach { s = s.replace(it, " ") }
        s = s.replace(Regex("""[¥￥]\s*[0-9][0-9,]*\.?[0-9]{0,2}"""), " ")
            .replace(Regex("""[0-9][0-9,]*\.?[0-9]{0,2}\s*元"""), " ")
            .replace(merchantNoise, " ")
            .replace(Regex("""^[了的地得\s]+"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()

        // 必须是 2~16 个字，且含中文或字母；纯数字/符号/停用词一律不要
        if (s.length !in 2..16) return ""
        if (s.none { it.isLetter() }) return ""
        if (s.all { it.isDigit() || it in ".,，。:：-— " }) return ""
        if (s in merchantStopwords) return ""
        if (merchantStopwords.any { s == it }) return ""
        return s
    }

    private fun toDouble(s: String): Double? = s.replace(",", "").toDoubleOrNull()

    private fun normalize(s: String): String = s
        .replace('\u00A0', ' ')
        .replace("：", ":")
        .replace(Regex("""[ \t\r\n]+"""), " ")
        .trim()
}
