package com.pocket.ledger.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pocket.ledger.LedgerApp
import com.pocket.ledger.data.db.CategoryEntity
import com.pocket.ledger.data.db.TransactionEntity
import com.pocket.ledger.data.model.TxSource
import com.pocket.ledger.data.model.TxStatus
import com.pocket.ledger.data.model.TxType
import com.pocket.ledger.service.capture.PendingNotifier
import com.pocket.ledger.util.Dates
import com.pocket.ledger.util.Money
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate

data class EditUiState(
    val loading: Boolean = true,
    val isEdit: Boolean = false,
    val amountText: String = "",
    val type: TxType = TxType.EXPENSE,
    val categories: List<CategoryEntity> = emptyList(),
    val selectedCategoryId: Long = 0L,
    val note: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val status: TxStatus = TxStatus.NORMAL,
    val source: TxSource = TxSource.MANUAL,
    val merchant: String = "",
    val rawText: String = "",
    val saved: Boolean = false,
    val error: String? = null,
)

class EditViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as LedgerApp).repository
    private val store = (app as LedgerApp).settings
    private val appContext = app.applicationContext

    private val _uiState = MutableStateFlow(EditUiState())
    val uiState: StateFlow<EditUiState> = _uiState.asStateFlow()

    private var editing: TransactionEntity? = null

    /**
     * 已经加载过哪个 txId。
     * 必须是可空 Long：新增记账的 txId 是 -1，如果初始值也用 -1，
     * load(-1) 会在入口直接 return，loading 永远为 true（v1.0 的"卡在载入中"）。
     */
    private var loadedId: Long? = null

    /** txId <= 0 表示新增 */
    fun load(txId: Long) {
        if (loadedId == txId) return
        loadedId = txId
        viewModelScope.launch {
            try {
                if (txId <= 0) {
                    val cats = repo.categoriesOf(TxType.EXPENSE)
                    _uiState.value = EditUiState(
                        loading = false,
                        isEdit = false,
                        categories = cats,
                        selectedCategoryId = cats.firstOrNull()?.id ?: 0L,
                        timestamp = System.currentTimeMillis(),
                    )
                    return@launch
                }
                val tx = repo.byId(txId)
                if (tx == null) {
                    _uiState.value = EditUiState(loading = false, error = "记录不存在")
                    return@launch
                }
                editing = tx
                val cats = repo.categoriesOf(tx.type)
                _uiState.value = EditUiState(
                    loading = false,
                    isEdit = true,
                    amountText = Money.short(tx.amount).replace(",", ""),
                    type = tx.type,
                    categories = cats,
                    selectedCategoryId = tx.categoryId,
                    note = tx.note,
                    timestamp = tx.timestamp,
                    status = tx.status,
                    source = tx.source,
                    merchant = tx.merchant,
                    rawText = tx.rawText,
                )
            } catch (t: Throwable) {
                // 无论如何都要退出 loading，绝不能让界面卡在"载入中"
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    error = "载入失败：${t.message ?: t.javaClass.simpleName}",
                )
            }
        }
    }

    fun setAmount(text: String) {
        val filtered = text.filter { it.isDigit() || it == '.' }
        if (filtered.count { it == '.' } > 1) return
        if (filtered.length > 12) return
        _uiState.value = _uiState.value.copy(amountText = filtered, error = null)
    }

    fun appendAmount(ch: Char) {
        val cur = _uiState.value.amountText
        when (ch) {
            '.' -> if (!cur.contains('.')) setAmount(if (cur.isEmpty()) "0." else "$cur.")
            else -> setAmount(cur + ch)
        }
    }

    fun backspaceAmount() {
        val cur = _uiState.value.amountText
        if (cur.isNotEmpty()) setAmount(cur.dropLast(1))
    }

    fun setType(type: TxType) {
        if (_uiState.value.type == type) return
        _uiState.value = _uiState.value.copy(type = type, categories = emptyList(), selectedCategoryId = 0L)
        viewModelScope.launch {
            val cats = repo.categoriesOf(type)
            _uiState.value = _uiState.value.copy(
                categories = cats,
                selectedCategoryId = cats.firstOrNull()?.id ?: 0L,
            )
        }
    }

    fun selectCategory(id: Long) {
        _uiState.value = _uiState.value.copy(selectedCategoryId = id)
    }

    fun setNote(note: String) {
        _uiState.value = _uiState.value.copy(note = note.take(80))
    }

    fun setTimestamp(millis: Long) {
        _uiState.value = _uiState.value.copy(timestamp = millis)
    }

    fun setDate(year: Int, month: Int, day: Int) {
        val old = Dates.localDateTimeOf(_uiState.value.timestamp)
        val newMillis = LocalDate.of(year, month, day)
            .atTime(old.hour, old.minute)
            .atZone(Dates.zone)
            .toInstant()
            .toEpochMilli()
        _uiState.value = _uiState.value.copy(timestamp = newMillis)
    }

    fun save() {
        val s = _uiState.value
        val amount = s.amountText.toDoubleOrNull()
        if (amount == null || amount <= 0.0) {
            _uiState.value = s.copy(error = "金额要大于 0 哦")
            return
        }
        val category = s.categories.firstOrNull { it.id == s.selectedCategoryId }
            ?: s.categories.firstOrNull()
        if (category == null) {
            _uiState.value = s.copy(error = "还没有分类，先去添加一个")
            return
        }
        viewModelScope.launch {
            val base = editing
            val bookId = when {
                base != null -> base.bookId
                else -> runCatching { store.settings.first().currentBookId }.getOrDefault(1L)
            }
            val entity = if (base == null) {
                TransactionEntity(
                    amount = Money.round2(amount),
                    type = s.type,
                    categoryId = category.id,
                    categoryName = category.name,
                    note = s.note,
                    timestamp = s.timestamp,
                    status = TxStatus.NORMAL,
                    source = TxSource.MANUAL,
                    bookId = bookId,
                )
            } else {
                base.copy(
                    amount = Money.round2(amount),
                    type = s.type,
                    categoryId = category.id,
                    categoryName = category.name,
                    note = s.note,
                    timestamp = s.timestamp,
                    // 打开并保存过，等于用户确认过了
                    status = TxStatus.NORMAL,
                )
            }
            runCatching {
                if (base == null) repo.add(entity) else repo.update(entity)
            }.onSuccess {
                // 需求 4：PENDING → NORMAL 后取消对应的流体云 / 实时通知
                if (base != null && base.status == TxStatus.PENDING) {
                    PendingNotifier.cancel(appContext, base.id)
                }
                if (entity.type == TxType.EXPENSE) {
                    com.pocket.ledger.service.BudgetAlerter.checkAfterExpense(appContext, repo, bookId)
                }
                // 用户改过/补过商户后，记住"这类通知 → 这个商户"，下次自动填
                if (entity.source != TxSource.MANUAL && entity.rawText.isNotBlank() && entity.merchant.isNotBlank()) {
                    runCatching {
                        store.rememberMerchant(
                            com.pocket.ledger.service.capture.PayParser.signature(entity.rawText),
                            entity.merchant,
                        )
                    }
                }
                com.pocket.ledger.widget.LedgerWidget.refresh(appContext)
                _uiState.value = _uiState.value.copy(saved = true)
            }.onFailure { t ->
                _uiState.value = _uiState.value.copy(error = "保存失败：${t.message ?: "未知错误"}")
            }
        }
    }

    fun confirmPending() {
        val base = editing ?: return
        viewModelScope.launch {
            repo.update(base.copy(status = TxStatus.NORMAL))
            PendingNotifier.cancel(appContext, base.id)
            _uiState.value = _uiState.value.copy(status = TxStatus.NORMAL, saved = true)
        }
    }

    fun delete() {
        val base = editing ?: return
        viewModelScope.launch {
            repo.delete(base)
            PendingNotifier.cancel(appContext, base.id)
            com.pocket.ledger.widget.LedgerWidget.refresh(appContext)
            _uiState.value = _uiState.value.copy(saved = true)
        }
    }

    fun consumeSaved() {
        _uiState.value = _uiState.value.copy(saved = false)
    }
}
