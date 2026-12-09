package com.pocket.ledger.data.model

import com.pocket.ledger.util.Dates
import java.time.LocalDate

/** 周期记账规则：每月固定日子自动记一笔 */
data class RecurringRule(
    val id: String,
    val amount: Double,
    val type: TxType,
    val categoryName: String,
    val note: String,
    val dayOfMonth: Int,
    /** 上次生成是哪个月（yyyy-MM），用来保证每月只生成一次 */
    val lastRunMonth: String = "",
    /** 记到哪个账本，默认「日常」 */
    val bookId: Long = 1L,
)

object RecurringSchedule {

    /** 本月是否该生成：没生成过 && 今天已过（或正好是）约定日 */
    fun isDue(rule: RecurringRule, today: LocalDate): Boolean {
        val monthKey = Dates.monthKeyOf(today)
        if (rule.lastRunMonth == monthKey) return false
        val day = rule.dayOfMonth.coerceIn(1, 28)
        return today.dayOfMonth >= day
    }

    /** 生成时间：本月约定日的 09:00 */
    fun dueTimestamp(rule: RecurringRule, today: LocalDate): Long {
        val day = rule.dayOfMonth.coerceIn(1, today.lengthOfMonth())
        return today.withDayOfMonth(day)
            .atTime(9, 0)
            .atZone(Dates.zone)
            .toInstant()
            .toEpochMilli()
    }
}

/** 预算阈值：0=安全，1=到 80%，2=超支 */
object BudgetMath {
    fun level(used: Double, budget: Double): Int = when {
        budget <= 0.0 -> 0
        used >= budget -> 2
        used >= budget * 0.8 -> 1
        else -> 0
    }
}
