package com.pocket.ledger.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pocket.ledger.LedgerApp
import com.pocket.ledger.data.db.CategoryEntity
import com.pocket.ledger.data.db.TransactionEntity
import com.pocket.ledger.data.model.TxStatus
import com.pocket.ledger.data.model.TxType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PendingViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as LedgerApp).repository
    private val appContext = app.applicationContext

    val pending: StateFlow<List<TransactionEntity>> =
        repo.transactionsByStatus(TxStatus.PENDING)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun confirm(tx: TransactionEntity) {
        viewModelScope.launch {
            repo.update(tx.copy(status = TxStatus.NORMAL))
            com.pocket.ledger.service.capture.PendingNotifier.cancel(appContext, tx.id)
            com.pocket.ledger.widget.LedgerWidget.refresh(appContext)
        }
    }

    fun delete(tx: TransactionEntity) {
        viewModelScope.launch {
            repo.delete(tx)
            com.pocket.ledger.service.capture.PendingNotifier.cancel(appContext, tx.id)
            com.pocket.ledger.widget.LedgerWidget.refresh(appContext)
        }
    }
}

class CategoriesViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as LedgerApp).repository

    private val _type = MutableStateFlow(TxType.EXPENSE)
    val type: StateFlow<TxType> = _type.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val items: StateFlow<List<CategoryEntity>> = _type
        .flatMapLatest { repo.categoriesByType(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun switchType(value: TxType) {
        _type.value = value
    }

    fun consumeMessage() {
        _message.value = null
    }

    fun add(name: String, icon: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            _message.value = "分类名不能为空"
            return
        }
        viewModelScope.launch {
            val t = _type.value
            val existed = repo.categoryByName(trimmed, t)
            if (existed != null && !existed.archived) {
                _message.value = "已有同名分类"
                return@launch
            }
            val order = repo.categoriesOf(t).size
            repo.addCategory(
                CategoryEntity(
                    name = trimmed.take(8),
                    type = t,
                    icon = if (icon.isBlank()) "✨" else icon,
                    sortOrder = order,
                    isDefault = false,
                ),
            )
            _message.value = "已添加「${trimmed.take(8)}」"
        }
    }

    fun rename(id: Long, name: String, icon: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            _message.value = "分类名不能为空"
            return
        }
        viewModelScope.launch {
            repo.renameCategory(id, trimmed.take(8), if (icon.isBlank()) "✨" else icon)
            _message.value = "已保存"
        }
    }

    fun archive(category: CategoryEntity) {
        viewModelScope.launch {
            repo.archiveCategory(category.id)
            _message.value = "已隐藏「${category.name}」（历史账目不受影响）"
        }
    }
}
