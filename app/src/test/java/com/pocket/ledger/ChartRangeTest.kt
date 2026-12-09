package com.pocket.ledger

import com.pocket.ledger.ui.components.seriesRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartRangeTest {

    @Test
    fun `空序列返回 0 到 1 不会除零`() {
        assertEquals(0f to 1f, seriesRange(emptyList()))
        assertEquals(0f to 1f, seriesRange(listOf(null, null)))
    }

    @Test
    fun `全相等的序列会被撑开 避免被拉成满屏跳变`() {
        val range = seriesRange(listOf(5f, 5f, 5f))
        assertTrue(range.second - range.first >= 1f)
    }

    @Test
    fun `负数余额的区间包含负下界`() {
        val range = seriesRange(listOf(0f, -12.5f))
        assertEquals(-12.5f, range.first, 0.001f)
        assertEquals(0f, range.second, 0.001f)
    }

    @Test
    fun `正常区间取最小最大`() {
        val range = seriesRange(listOf(0f, 12.5f, 3f))
        assertEquals(0f, range.first, 0.001f)
        assertEquals(12.5f, range.second, 0.001f)
    }
}
