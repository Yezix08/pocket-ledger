package com.pocket.ledger

import com.pocket.ledger.data.model.TxSource
import com.pocket.ledger.data.model.TxType
import com.pocket.ledger.service.capture.PayParser
import com.pocket.ledger.util.Dates
import com.pocket.ledger.util.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PayParserTest {

    // ---------------- 微信 ----------------

    @Test
    fun `微信支出 能读出金额商户并自动分类`() {
        val p = PayParser.parse("微信支付 微信支付凭证 已支付 ¥12.50 收款方: 瑞幸咖啡", TxSource.AUTO_WECHAT)
        assertNotNull(p.amount)
        assertEquals(12.50, p.amount!!, 0.001)
        assertEquals(TxType.EXPENSE, p.type)
        assertEquals("瑞幸咖啡", p.merchant)
        assertFalse(p.pending)
        assertEquals("餐饮", p.categoryName)
    }

    @Test
    fun `微信收入 收款到账识别为收入`() {
        val p = PayParser.parse("微信支付 收款到账 0.01元", TxSource.AUTO_WECHAT)
        assertEquals(0.01, p.amount!!, 0.0001)
        assertEquals(TxType.INCOME, p.type)
    }

    @Test
    fun `微信没有商户信息 也直接入账`() {
        val p = PayParser.parse("微信支付 已支付 ¥8.00", TxSource.AUTO_WECHAT)
        assertEquals(8.0, p.amount!!, 0.001)
        assertFalse(p.pending)
        assertEquals("未识别商户（已自动入账）", p.reason)
    }

    @Test
    fun `微信运动这类通知不算账`() {
        val p = PayParser.parse("微信运动 今天走了 8000 步 点赞排行榜", TxSource.AUTO_WECHAT)
        assertNull(p.amount)
    }

    // ---------------- 支付宝 ----------------

    @Test
    fun `支付宝付款成功`() {
        val p = PayParser.parse("支付宝 你已成功付款15.00元", TxSource.AUTO_ALIPAY)
        assertEquals(15.0, p.amount!!, 0.001)
        assertEquals(TxType.EXPENSE, p.type)
        // 没有商户名也直接入账，通知里可以让用户改
        assertEquals("", p.merchant)
        assertFalse(p.pending)
    }

    @Test
    fun `支付宝带商户`() {
        val p = PayParser.parse("支付宝 支付成功 商户: 盒马鲜生 金额: 88.80元", TxSource.AUTO_ALIPAY)
        assertEquals(88.80, p.amount!!, 0.001)
        assertEquals("盒马鲜生", p.merchant)
        assertEquals("购物", p.categoryName)
        assertFalse(p.pending)
    }

    @Test
    fun `向某人转账能读出对方名字`() {
        val p = PayParser.parse("你已向张三转账 100.00元", TxSource.AUTO_ALIPAY)
        assertEquals(100.0, p.amount!!, 0.001)
        assertEquals("张三", p.merchant)
        assertEquals(TxType.EXPENSE, p.type)
    }

    @Test
    fun `带千分位的金额`() {
        val p = PayParser.parse("支付宝 支付成功 ¥1,234.56 商户: 京东", TxSource.AUTO_ALIPAY)
        assertEquals(1234.56, p.amount!!, 0.001)
    }

    // ---------------- 异常与兜底 ----------------

    @Test
    fun `同时出现余额时 取本笔金额而不是余额`() {
        val p = PayParser.parse("微信支付 已支付 ¥12.50 余额 ¥88.00 商户: 便利店", TxSource.AUTO_WECHAT)
        assertEquals(12.50, p.amount!!, 0.001)
    }

    @Test
    fun `金额没读出来但有强特征 生成0元待确认`() {
        val p = PayParser.parse("微信支付 支付成功 详情见账单", TxSource.AUTO_WECHAT)
        assertEquals(0.0, p.amount!!, 0.0001)
        assertTrue(p.pending)
        assertEquals("金额格式异常", p.reason)
    }

    @Test
    fun `验证码通知不算账`() {
        val p = PayParser.parse("【支付宝】验证码 123456，请勿泄露", TxSource.AUTO_ALIPAY)
        assertNull(p.amount)
    }

    @Test
    fun `空文本不崩`() {
        val p = PayParser.parse("", TxSource.AUTO_ALIPAY)
        assertNull(p.amount)
    }

    @Test
    fun `商户停用词不会被当成商户`() {
        val p = PayParser.parse("微信支付 收款 0.01元", TxSource.AUTO_WECHAT)
        assertEquals("", p.merchant)
    }

    @Test
    fun `收入分类猜生活费`() {
        val p = PayParser.parse("微信支付 收款到账 2000.00元 备注：生活费", TxSource.AUTO_WECHAT)
        assertEquals(TxType.INCOME, p.type)
        assertEquals(2000.0, p.amount!!, 0.001)
        assertEquals("生活费", p.categoryName)
    }

    @Test
    fun `美团外卖归到餐饮`() {
        val p = PayParser.parse("微信支付 已支付 ¥25.00 商户: 美团外卖", TxSource.AUTO_WECHAT)
        assertEquals("餐饮", p.categoryName)
    }

    @Test
    fun `滴滴归到交通`() {
        val p = PayParser.parse("支付宝 支付成功 ¥18.00 商户: 滴滴出行", TxSource.AUTO_ALIPAY)
        assertEquals("交通", p.categoryName)
    }

    @Test
    fun `未知商户归到其他`() {
        val p = PayParser.parse("微信支付 已支付 ¥30.00 商户: 章鱼小丸子", TxSource.AUTO_WECHAT)
        assertEquals("其他", p.categoryName)
    }

    // ---------------- 微信红包 ----------------

    @Test
    fun `微信收红包 识别为收入并归到红包分类`() {
        val p = PayParser.parse("微信红包 你领取了张三的红包，已存入零钱 5.00元", TxSource.AUTO_WECHAT)
        assertEquals(5.00, p.amount!!, 0.001)
        assertEquals(TxType.INCOME, p.type)
        assertEquals("张三", p.merchant)
        assertEquals("红包", p.categoryName)
        assertFalse(p.pending)
    }

    @Test
    fun `微信收红包 没写对方名字 也直接入账`() {
        val p = PayParser.parse("微信红包 红包已存入零钱 12.34元", TxSource.AUTO_WECHAT)
        assertEquals(12.34, p.amount!!, 0.001)
        assertEquals(TxType.INCOME, p.type)
        assertEquals("", p.merchant)
        assertEquals("红包", p.categoryName)
        assertFalse(p.pending)
    }

    @Test
    fun `微信发红包 识别为支出并归到转账`() {
        val p = PayParser.parse("微信支付 你发了一个红包 ¥50.00", TxSource.AUTO_WECHAT)
        assertEquals(50.00, p.amount!!, 0.001)
        assertEquals(TxType.EXPENSE, p.type)
        assertEquals("转账", p.categoryName)
    }

    @Test
    fun `转账备注里写红包 也算转账支出`() {
        val p = PayParser.parse("你已向李四转账 50.00元 备注：红包", TxSource.AUTO_WECHAT)
        assertEquals("李四", p.merchant)
        assertEquals(TxType.EXPENSE, p.type)
        assertEquals("转账", p.categoryName)
    }
}

class MoneyDatesTest {

    @Test
    fun `金额四舍五入消除浮点误差`() {
        assertEquals(0.3, Money.round2(0.1 + 0.2), 0.000001)
        assertEquals(12.35, Money.round2(12.345), 0.000001)
    }

    @Test
    fun `百分比不为负也不爆表`() {
        assertEquals(25, Money.percent(50.0, 200.0))
        assertEquals(0, Money.percent(50.0, 0.0))
        assertEquals(0, Money.percent(-5.0, 100.0))
    }

    @Test
    fun `金额展示带千分位`() {
        assertEquals("1,234.56", Money.fmt(1234.56))
        assertEquals("¥1,234.56", Money.yuan(1234.56))
    }

    @Test
    fun `负数金额把负号放在货币符号前`() {
        assertEquals("-¥12.50", Money.yuan(-12.50))
        assertEquals("¥0.00", Money.yuan(0.0))
    }

    @Test
    fun `月份区间正确`() {
        val now = System.currentTimeMillis()
        val range = Dates.monthRange(now)
        assertTrue(range.first <= now)
        assertTrue(range.last > now)
        // 区间跨越一个自然月
        assertTrue(Dates.monthKeyOf(range.first) == Dates.monthKeyOf(range.last))
    }

    @Test
    fun `月份键格式`() {
        val first = Dates.startOfMonth(2026, 11)
        assertEquals("2026-11", Dates.monthKeyOf(first))
        assertEquals(30, Dates.daysInMonth(2026, 11))
    }

    // ---------------- v1.9.0：不再把通知残渣当商户 ----------------

    @Test
    fun `微信凭证类通知不再产生垃圾商户 也直接入账`() {
        val p = PayParser.parse("微信支付凭证 ¥12.50 已支付", TxSource.AUTO_WECHAT)
        assertEquals(12.50, p.amount!!, 0.001)
        assertEquals("", p.merchant)
        assertFalse(p.pending)
    }

    @Test
    fun `结构性词不会被当成商户`() {
        for (text in listOf(
            "支付成功 金额: ¥10.00",
            "付款金额 ¥18.00 交易成功",
            "收款方 支付凭证",
            "订单号 12345678 支付成功 ¥9.90",
        )) {
            val p = PayParser.parse(text, TxSource.AUTO_ALIPAY)
            assertTrue("不该识别出商户: $text -> ${p.merchant}", p.merchant.isBlank())
        }
    }

    @Test
    fun `明确字段的商户仍然能取到`() {
        assertEquals("盒马鲜生", PayParser.extractMerchant("商户名称：盒马鲜生 金额 88.80元"))
        assertEquals("张三", PayParser.extractMerchant("你已向张三转账 100.00元"))
        assertEquals("瑞幸咖啡", PayParser.extractMerchant("收款方：瑞幸咖啡 支付成功"))
    }

    @Test
    fun `通知特征签名忽略金额和时间但保留结构`() {
        val a = PayParser.signature("微信支付凭证 2026-10-22 21:49 ¥12.50 已支付")
        val b = PayParser.signature("微信支付凭证 2026-10-23 08:10 ¥88.00 已支付")
        assertEquals(a, b)
        assertTrue(a.contains("微信"))
        // 不同商户名会得到不同签名，避免学习记忆串味
        val c = PayParser.signature("收款方：瑞幸咖啡 ¥12.50 支付成功")
        assertTrue(a != c)
    }

    // ---------------- 营销/广告误判（用户真机截图）----------------

    @Test
    fun `微信通知中心的营销消息不算账`() {
        val spam = "[无障碍] 14:46 10月23日 星期五 通知中心 性感小v在线发牌 米糕烧香·后台听视频 " +
            "省流量 原P快乐群 明日辉煌（公子）: 什么叫抽一得三 限时请你吃饭 这波红包只给你，" +
            "0.1元喝奶茶>> 710 哪里多了 [分享视频]"
        val p = PayParser.parse(spam, TxSource.AUTO_WECHAT)
        assertNull(p.amount)
    }

    @Test
    fun `支付宝广告里的 6 元不算账`() {
        for (text in listOf(
            "支付宝扫码领红包，最高6元",
            "付款立减6元，限时活动",
            "6元红包雨来袭，点击领取",
            "满30减6元 优惠券已到账",
        )) {
            val p = PayParser.parse(text, TxSource.AUTO_ALIPAY)
            assertNull("不该被当成账: $text -> ${p.amount}", p.amount)
        }
    }

    @Test
    fun `只有元字没有支付语境不算账`() {
        assertNull(PayParser.parse("奶茶 6元 好喝", TxSource.AUTO_WECHAT).amount)
        assertNull(PayParser.parse("今天花了6元", TxSource.AUTO_WECHAT).amount)
    }

    @Test
    fun `真实支付通知仍然能记账`() {
        val paid = PayParser.parse("微信支付 已支付 ¥12.50 收款方: 瑞幸咖啡", TxSource.AUTO_WECHAT)
        assertEquals(12.50, paid.amount!!, 0.001)
        val redPacket = PayParser.parse("你领取了张三的红包 0.50元", TxSource.AUTO_WECHAT)
        assertEquals(0.50, redPacket.amount!!, 0.001)
        assertEquals(TxType.INCOME, redPacket.type)
        val transfer = PayParser.parse("你已向李四转账 100.00元", TxSource.AUTO_ALIPAY)
        assertEquals(100.0, transfer.amount!!, 0.001)
    }

    // ---------------- 红包 / 转账：通知不带金额也要抓 ----------------

    @Test
    fun `收到红包但通知没金额 记 0 元待确认`() {
        val p = PayParser.parse("你收到一个红包", TxSource.AUTO_WECHAT)
        assertEquals(0.0, p.amount!!, 0.0001)
        assertTrue(p.pending)
        assertEquals("红包金额未识别", p.reason)
    }

    @Test
    fun `领取红包通知没金额 也能记待确认`() {
        val p = PayParser.parse("你领取了张三的红包", TxSource.AUTO_WECHAT)
        assertEquals(0.0, p.amount!!, 0.0001)
        assertTrue(p.pending)
    }

    @Test
    fun `转账到账没金额 记 0 元待确认`() {
        for (text in listOf("你已收款", "转账成功", "你已向张三转账")) {
            val p = PayParser.parse(text, TxSource.AUTO_ALIPAY)
            assertEquals("应当抓到待确认: $text", 0.0, p.amount!!, 0.0001)
            assertTrue(p.pending)
        }
    }

    @Test
    fun `营销里的红包字样不会变成 0 元待确认`() {
        val p = PayParser.parse("这波红包只给你，0.1元喝奶茶", TxSource.AUTO_WECHAT)
        assertNull(p.amount)
    }

    // ---------------- 用户真机截图里的三类文本 ----------------

    @Test
    fun `微信转账预览 已被接收 能记 0 元待确认`() {
        val p = PayParser.parse("大号 [转账] 已被接收", TxSource.AUTO_WECHAT)
        assertEquals(0.0, p.amount!!, 0.0001)
        assertTrue(p.pending)
        assertEquals("转账金额未识别", p.reason)
    }

    @Test
    fun `微信转账预览 请收款 能记 0 元待确认`() {
        val p = PayParser.parse("小号 叶子啊 [转账] 请收款", TxSource.AUTO_WECHAT)
        assertEquals(0.0, p.amount!!, 0.0001)
        assertTrue(p.pending)
    }

    @Test
    fun `微信红包预览 恭喜发财 能记 0 元待确认`() {
        val p = PayParser.parse("大号 [微信红包] 恭喜发财，大吉大利", TxSource.AUTO_WECHAT)
        assertEquals(0.0, p.amount!!, 0.0001)
        assertTrue(p.pending)
        assertEquals("红包金额未识别", p.reason)
    }

    @Test
    fun `普通聊天消息不进忽略日志`() {
        assertFalse(PayParser.looksLikePaymentText("张欣博 预计一个小时是认真的吗"))
        assertTrue(PayParser.looksLikePaymentText("大号 [转账] 已被接收"))
        assertTrue(PayParser.looksLikePaymentText("这波红包只给你 0.1元"))
    }

    // ---------------- 微信转账 / 红包结果页（用户真机截图）----------------

    @Test
    fun `转账确认页不记账 还没付款`() {
        val page = "[无障碍] 17:23 转账给 小号 叶子啊(**轩) 微信号: Yezixuan2wxx " +
            "转账金额 ¥1 添加转账说明 向 小号 叶子啊(**轩)转账 ¥1.00 付款方式 零钱 支付"
        assertNull(PayParser.parse(page, TxSource.AUTO_WECHAT).amount)
    }

    @Test
    fun `待收款页 带金额直接记收入`() {
        val page = "[无障碍] 17:23 待你收款 ¥1.00 转账时间 2026年10月23日 17:23:31 " +
            "1天内未确认，将退还给对方。退还 收款"
        val p = PayParser.parse(page, TxSource.AUTO_WECHAT)
        assertEquals(1.0, p.amount!!, 0.0001)
        assertEquals(TxType.INCOME, p.type)
        assertFalse(p.pending)
    }

    // ---------------- v1.13：地铁码 / 扫码扣费 ----------------

    @Test
    fun `支付宝地铁乘车码扣款自动归交通`() {
        val p = PayParser.parse("支付宝 乘车码 扣款成功 ¥3.00", TxSource.AUTO_ALIPAY)
        assertEquals(3.0, p.amount!!, 0.001)
        assertEquals(TxType.EXPENSE, p.type)
        assertEquals("交通", p.categoryName)
        assertFalse(p.pending)
    }

    @Test
    fun `地铁扣费成功也能记`() {
        val p = PayParser.parse("支付宝 地铁出行 扣费成功 4.00元", TxSource.AUTO_ALIPAY)
        assertEquals(4.0, p.amount!!, 0.001)
        assertEquals("交通", p.categoryName)
        assertFalse(p.pending)
    }

    @Test
    fun `自动扣款 已扣款 都能记`() {
        for (text in listOf(
            "支付宝 自动扣款 ¥12.00 商户: 视频会员",
            "微信支付 已扣款 ¥6.00",
            "支付宝 扣费完成 2.50元",
        )) {
            val p = PayParser.parse(text, TxSource.AUTO_ALIPAY)
            assertEquals("金额没读到: $text", true, (p.amount ?: 0.0) > 0.0)
            assertFalse("不该待确认: $text", p.pending)
        }
    }

    @Test
    fun `扫码支付成功不待确认`() {
        val p = PayParser.parse("支付宝 扫码成功 ¥12.50", TxSource.AUTO_ALIPAY)
        assertEquals(12.50, p.amount!!, 0.001)
        assertFalse(p.pending)
    }

    @Test
    fun `已收款页 带金额抓一笔`() {
        val page = "[无障碍] 17:24 你已收款，资金已存入零钱 ¥1.00 零钱余额 " +
            "转账时间 2026年10月23日 17:23:31 收款时间 2026年10月23日 17:23:49 " +
            "零钱通七日年化0.94% 转入零钱通，能赚又能花 转入 账单详情"
        val p = PayParser.parse(page, TxSource.AUTO_WECHAT)
        assertEquals(1.0, p.amount!!, 0.0001)
        assertEquals(TxType.INCOME, p.type)
    }

    @Test
    fun `发红包填写页和支付页都不记账`() {
        val fill = "[无障碍] 17:24 发红包 金额 ¥1 恭喜发财，大吉大利 红包封面 领封面 ¥1.00 塞钱进红包"
        assertNull(PayParser.parse(fill, TxSource.AUTO_WECHAT).amount)
        val pay = "[无障碍] 17:24 微信红包 ¥1.00 付款方式 零钱 支付"
        assertNull(PayParser.parse(pay, TxSource.AUTO_WECHAT).amount)
    }

    @Test
    fun `拆红包结果页 金额和对方名字都能读出来`() {
        val page = "[无障碍] 17:24 小号 叶子啊 的红包 恭喜发财，大吉大利 1.00 元 " +
            "已存入零钱，可用于发红包 用此表情回复"
        val p = PayParser.parse(page, TxSource.AUTO_WECHAT)
        assertEquals(1.0, p.amount!!, 0.0001)
        assertEquals(TxType.INCOME, p.type)
        assertEquals("小号 叶子啊", p.merchant)
    }

    @Test
    fun `淘宝闪购支付通知能记账`() {
        val p = PayParser.parse("淘宝 支付成功 实付 ¥12.90 淘宝闪购 订单", TxSource.AUTO_OTHER)
        assertEquals(12.90, p.amount!!, 0.001)
        assertEquals(TxType.EXPENSE, p.type)
        assertEquals("购物", p.categoryName)
    }

    @Test
    fun `拼多多支付通知能记账`() {
        val p = PayParser.parse("拼多多 已付款 ¥9.90 订单已支付", TxSource.AUTO_OTHER)
        assertEquals(9.90, p.amount!!, 0.001)
        assertEquals(TxType.EXPENSE, p.type)
        assertEquals("购物", p.categoryName)
    }

    @Test
    fun `已支付通知带了付款方式 仍然要记账`() {
        val p = PayParser.parse("微信支付 已支付 ¥12.50 付款方式：零钱 收款方：瑞幸咖啡", TxSource.AUTO_WECHAT)
        assertEquals(12.50, p.amount!!, 0.001)
        assertEquals("瑞幸咖啡", p.merchant)
        assertFalse(p.pending)
    }

    @Test
    fun `校园卡充值成功 要记账`() {
        val p = PayParser.parse(
            "[无障碍] 充值结果 充值成功 ¥ 50.00 请前往学校消费机消费 支付有福利 完成",
            TxSource.AUTO_ALIPAY,
        )
        assertEquals(50.0, p.amount!!, 0.001)
        assertEquals(TxType.EXPENSE, p.type)
        assertFalse(p.pending)
    }

    @Test
    fun `通知中心摘要不硬判营销 也不误记`() {
        val p = PayParser.parse(
            "[无障碍] 通知中心 交易提醒 你有一笔103.00元的支出，点此查看详情。 全部清除",
            TxSource.AUTO_ALIPAY,
        )
        // 摘要没有终态词，不能凭一句"支出"就入账
        assertNull(p.amount)
    }
}
