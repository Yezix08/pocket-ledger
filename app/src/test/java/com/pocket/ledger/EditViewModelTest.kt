package com.pocket.ledger

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.pocket.ledger.ui.viewmodel.EditViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 回归测试：v1.0 的「手动记一笔卡在载入中」。
 *
 * 根因：loadedId 初始值是 -1L，而新增记账的 txId 也是 -1，
 * load(-1) 在入口直接 return，loading 永远为 true。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EditViewModelTest {

    private fun awaitLoaded(vm: EditViewModel) {
        val deadline = System.currentTimeMillis() + 8_000
        while (vm.uiState.value.loading && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    @Test
    fun `新增记账不会卡在载入中`() {
        val app = ApplicationProvider.getApplicationContext<LedgerApp>()
        val vm = EditViewModel(app)

        vm.load(-1L)
        awaitLoaded(vm)

        assertFalse("新增记账仍然在 loading 状态", vm.uiState.value.loading)
        assertFalse(vm.uiState.value.isEdit)
        assertTrue("分类列表应该已经加载出来", vm.uiState.value.categories.isNotEmpty())
    }

    @Test
    fun `重复 load 同一个 txId 不会重置已填内容`() {
        val app = ApplicationProvider.getApplicationContext<LedgerApp>()
        val vm = EditViewModel(app)

        vm.load(-1L)
        awaitLoaded(vm)
        vm.setAmount("12.5")

        vm.load(-1L)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("12.5", vm.uiState.value.amountText)
    }
}
