package com.pocket.ledger.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pocket.ledger.data.db.CategoryEntity
import com.pocket.ledger.data.model.RecurringRule
import com.pocket.ledger.data.model.TxType
import com.pocket.ledger.ui.components.EmptyState
import com.pocket.ledger.ui.components.GlassCard
import com.pocket.ledger.ui.components.PillTag
import com.pocket.ledger.ui.components.ScreenTopBar
import com.pocket.ledger.ui.components.SegmentedControl
import com.pocket.ledger.ui.theme.Cyan
import com.pocket.ledger.ui.theme.Danger
import com.pocket.ledger.ui.theme.Ink
import com.pocket.ledger.ui.theme.Mint
import com.pocket.ledger.ui.theme.Mist
import com.pocket.ledger.ui.theme.Sakura
import com.pocket.ledger.ui.theme.TextDim
import com.pocket.ledger.ui.theme.TextMain
import com.pocket.ledger.ui.util.Emoji
import com.pocket.ledger.ui.viewmodel.RecurringViewModel
import com.pocket.ledger.util.Money

@Composable
fun RecurringScreen(
    onBack: () -> Unit,
    vm: RecurringViewModel = viewModel(),
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            FloatingActionButton(onClick = { showAdd = true }, containerColor = Cyan, contentColor = Ink) {
                Icon(Icons.Default.Add, contentDescription = "新增周期记账")
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            ScreenTopBar("周期记账", onBack = onBack)
            Text(
                "每月到点自动记一笔（房租、话费、会员费…）；本月生成过就不会重复。",
                color = TextDim,
                fontSize = 11.sp,
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 90.dp)) {
                items(settings.recurringRules, key = { it.id }) { rule ->
                    RuleRow(rule) { vm.remove(rule.id) }
                    Spacer(Modifier.height(10.dp))
                }
                if (settings.recurringRules.isEmpty()) {
                    item { EmptyState("还没有周期记账，点右下角加一条") }
                }
            }
        }
    }

    if (showAdd) {
        AddRecurringDialog(
            categories = categories,
            onDismiss = { showAdd = false },
            onSave = { amount, type, categoryName, note, day ->
                vm.add(amount, type, categoryName, note, day)
                showAdd = false
            },
        )
    }
}

@Composable
private fun RuleRow(rule: RecurringRule, onDelete: () -> Unit) {
    GlassCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp), elevation = 3.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Emoji.of(rule.categoryName), fontSize = 18.sp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        Money.yuan(rule.amount),
                        color = if (rule.type == TxType.INCOME) Mint else TextMain,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.width(6.dp))
                    PillTag("每月 ${rule.dayOfMonth} 号", Cyan)
                }
                Text(
                    rule.categoryName + if (rule.note.isNotBlank()) " · ${rule.note}" else "",
                    color = TextDim,
                    fontSize = 11.sp,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "删除", tint = Danger.copy(alpha = 0.85f))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddRecurringDialog(
    categories: List<CategoryEntity>,
    onDismiss: () -> Unit,
    onSave: (Double, TxType, String, String, Int) -> Unit,
) {
    var amountText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var dayText by remember { mutableStateOf("1") }
    var type by remember { mutableStateOf(TxType.EXPENSE) }
    val options = categories.filter { it.type == type }
    var selected by remember { mutableStateOf(options.firstOrNull()?.name ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Mist,
        title = { Text("新增周期记账", color = TextMain) },
        text = {
            Column {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { input -> amountText = input.filter { it.isDigit() || it == '.' } },
                    label = { Text("金额（元）") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Spacer(Modifier.height(8.dp))
                SegmentedControl(
                    options = listOf("支出", "收入"),
                    selectedIndex = if (type == TxType.EXPENSE) 0 else 1,
                    onSelect = { index ->
                        type = if (index == 0) TxType.EXPENSE else TxType.INCOME
                        selected = categories.firstOrNull { it.type == type }?.name ?: ""
                    },
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    options.forEach { category ->
                        val isSelected = category.name == selected
                        Text(
                            category.name,
                            color = if (isSelected) TextMain else TextDim,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { selected = category.name }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("每月", color = TextDim, fontSize = 12.sp)
                    OutlinedTextField(
                        value = dayText,
                        onValueChange = { input -> dayText = input.filter { it.isDigit() }.take(2) },
                        modifier = Modifier.width(72.dp).padding(horizontal = 6.dp),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    Text("号（1–28）", color = TextDim, fontSize = 12.sp)
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(30) },
                    label = { Text("备注（可选）") },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val amount = amountText.toDoubleOrNull() ?: 0.0
                    val day = dayText.toIntOrNull() ?: 1
                    if (amount > 0 && selected.isNotBlank() && day in 1..28) {
                        onSave(amount, type, selected, note, day)
                    }
                },
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
