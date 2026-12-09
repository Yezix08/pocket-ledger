package com.pocket.ledger.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pocket.ledger.data.model.TxType
import com.pocket.ledger.ui.components.EmptyState
import com.pocket.ledger.ui.components.ScreenTopBar
import com.pocket.ledger.ui.components.SegmentedControl
import com.pocket.ledger.ui.theme.Cyan
import com.pocket.ledger.ui.theme.TextDim
import com.pocket.ledger.ui.viewmodel.SearchViewModel

@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenTx: (Long) -> Unit,
    vm: SearchViewModel = viewModel(),
) {
    val keyword by vm.keyword.collectAsStateWithLifecycle()
    val type by vm.typeFilter.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()

    Scaffold(containerColor = Color.Transparent) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            ScreenTopBar("搜索明细", onBack = onBack)
            OutlinedTextField(
                value = keyword,
                onValueChange = vm::setKeyword,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("商户 / 备注 / 分类", color = TextDim.copy(alpha = 0.6f)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextDim) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Cyan,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.15f),
                ),
            )
            Spacer(Modifier.height(10.dp))
            SegmentedControl(
                options = listOf("全部", "支出", "收入"),
                selectedIndex = when (type) {
                    null -> 0
                    TxType.EXPENSE -> 1
                    TxType.INCOME -> 2
                },
                onSelect = { index ->
                    vm.setType(
                        when (index) {
                            0 -> null
                            1 -> TxType.EXPENSE
                            else -> TxType.INCOME
                        },
                    )
                },
            )
            Spacer(Modifier.height(8.dp))
            Text("共 ${results.size} 条", color = TextDim, fontSize = 11.sp)
            Spacer(Modifier.height(4.dp))
            LazyColumn(Modifier.fillMaxSize()) {
                items(results, key = { it.id }) { tx ->
                    TxRow(tx) { onOpenTx(tx.id) }
                    Spacer(Modifier.height(10.dp))
                }
                if (results.isEmpty()) {
                    item { EmptyState("没有匹配的账目") }
                }
            }
        }
    }
}
