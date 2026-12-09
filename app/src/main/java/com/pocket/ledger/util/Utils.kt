package com.pocket.ledger.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Money {
    private val plain = DecimalFormat("#,##0.00")
    private val compact = DecimalFormat("#,##0.##")

    /** 1,234.56 */
    fun fmt(value: Double): String = plain.format(safe(value))

    /** ¥1,234.56；负数写成 -¥12.50（货币符号在数字前，而不是 ¥-12.50） */
    fun yuan(value: Double): String {
        val v = safe(value)
        return if (v < 0.0) "-¥" + fmt(-v) else "¥" + fmt(v)
    }

    /** 不带 ¥ 的紧凑格式，去掉多余的 .00 */
    fun short(value: Double): String = compact.format(safe(value))

    fun signed(value: Double, isIncome: Boolean): String =
        (if (isIncome) "+" else "-") + yuan(value)

    /** 四舍五入到分，消除浮点误差 */
    fun round2(value: Double): Double =
        BigDecimal.valueOf(safe(value)).setScale(2, RoundingMode.HALF_UP).toDouble()

    /** 预算百分比，返回 0..999 的整数，便于展示 */
    fun percent(used: Double, total: Double): Int {
        if (total <= 0.0) return 0
        return ((used / total) * 100).toInt().coerceIn(0, 999)
    }

    private fun safe(v: Double) = if (v.isNaN() || v.isInfinite()) 0.0 else v
}

object Dates {
    val zone: ZoneId get() = ZoneId.systemDefault()

    fun now(): Long = System.currentTimeMillis()

    fun startOfMonth(year: Int, month: Int): Long =
        LocalDate.of(year, month, 1).atStartOfDay(zone).toInstant().toEpochMilli()

    fun startOfNextMonth(year: Int, month: Int): Long {
        val first = LocalDate.of(year, month, 1).plusMonths(1)
        return first.atStartOfDay(zone).toInstant().toEpochMilli()
    }

    /** "2026-11" */
    fun monthKeyOf(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(zone).format(DateTimeFormatter.ofPattern("yyyy-MM"))

    fun monthKeyOf(date: LocalDate): String = date.format(DateTimeFormatter.ofPattern("yyyy-MM"))

    fun yearOf(millis: Long): Int = Instant.ofEpochMilli(millis).atZone(zone).year

    fun monthOf(millis: Long): Int = Instant.ofEpochMilli(millis).atZone(zone).monthValue

    fun monthRange(millis: Long): LongRange {
        val year = yearOf(millis)
        val month = monthOf(millis)
        return startOfMonth(year, month) until startOfNextMonth(year, month)
    }

    fun of(year: Int, month: Int): LocalDate = LocalDate.of(year, month, 1)

    fun daysInMonth(year: Int, month: Int): Int = LocalDate.of(year, month, 1).lengthOfMonth()

    /** 2026-11-05 */
    fun dateOf(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(zone).format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))

    /** 11-05 */
    fun dayMonth(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(zone).format(DateTimeFormatter.ofPattern("MM-dd"))

    /** 11月5日 20:31 */
    fun chineseDateTime(millis: Long): String {
        val dt = Instant.ofEpochMilli(millis).atZone(zone)
        return "${dt.monthValue}月${dt.dayOfMonth}日 ${String.format(Locale.CHINA, "%02d", dt.hour)}:${String.format(Locale.CHINA, "%02d", dt.minute)}"
    }

    /** 今天 / 昨天 / 11-05 */
    fun relativeDay(millis: Long): String {
        val target = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
        val today = LocalDate.now(zone)
        return when (target) {
            today -> "今天"
            today.minusDays(1) -> "昨天"
            else -> target.format(DateTimeFormatter.ofPattern("MM-dd"))
        }
    }

    fun timeOf(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))

    fun fromLocalDate(date: LocalDate): Long = date.atStartOfDay(zone).toInstant().toEpochMilli()

    fun localDateOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    fun localDateTimeOf(millis: Long): LocalDateTime = Instant.ofEpochMilli(millis).atZone(zone).toLocalDateTime()
}
