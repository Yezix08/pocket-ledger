package com.pocket.ledger.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.pocket.ledger.ui.components.GlassCard
import com.pocket.ledger.ui.components.ScreenTopBar
import com.pocket.ledger.ui.components.SectionHeader
import com.pocket.ledger.ui.theme.Cyan
import com.pocket.ledger.ui.theme.Danger
import com.pocket.ledger.ui.theme.Mist
import com.pocket.ledger.ui.theme.Sakura
import com.pocket.ledger.ui.theme.TextDim
import com.pocket.ledger.ui.theme.TextMain
import com.pocket.ledger.ui.util.Emoji
import com.pocket.ledger.ui.viewmodel.BudgetViewModel
import com.pocket.ledger.util.Money

@Composable
fun BudgetScreen(
    onBack: () -> Unit,
    vm: BudgetViewModel = viewModel(),
) {
    val budget by vm.budget.collectAsStateWithLifecycle()
    val used by vm.used.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val sums by vm.categorySums.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    var totalText by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<CategoryEntity?>(null) }

    LaunchedEffect(budget) {
        if (totalText.isBlank()) {
            totalText = budget?.let { Money.short(it) } ?: ""
        }
    }

    Scaffold(containerColor = Color.Transparent) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            ScreenTopBar("预算", onBack = onBack)
            GlassCard {
                Text("本月总预算", color = TextDim, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = totalText,
                        onValueChange = { input -> totalText = input.filter { it.isDigit() || it == '.' } },
                        modifier = Modifier.weight(1f),
                        label = { Text("金额（元）") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            totalText.toDoubleOrNull()?.takeIf { it > 0 }?.let { vm.setTotalBudget(it) }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Cyan),
                    ) { Text("保存") }
                }
                Spacer(Modifier.height(10.dp))
                val percent = if (budget != null && budget!! > 0) ((used / budget!!) * 100).toInt() else 0
                Text(
                    "已用 ${Money.yuan(used)}" + (budget?.let { " / ${Money.yuan(it)}（$percent%）" } ?: ""),
                    color = if (percent >= 100) Danger else TextMain,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (budget != null && budget!! > 0) {
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { (used / budget!!).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = if (percent >= 100) Danger else if (percent >= 80) Sakura else Cyan,
                        trackColor = Color.White.copy(alpha = 0.08f),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            SectionHeader("分类预算（每月）")
            Spacer(Modifier.height(6.dp))

            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(categories, key = { it.id }) { category ->
                    val spent = sums.firstOrNull { it.categoryName == category.name }?.total ?: 0.0
                    val limit = settings.categoryBudgets[category.name] ?: 0.0
                    CategoryBudgetRow(category, spent, limit) { editing = category }
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }

    editing?.let { category ->
        CategoryBudgetDialog(
            category = category,
            initial = settings.categoryBudgets[category.name] ?: 0.0,
            onDismiss = { editing = null },
            onSave = { amount ->
                vm.setCategoryBudget(category.name, amount)
                editing = null
            },
        )
    }
}

@Composable
private fun CategoryBudgetRow(
    category: CategoryEntity,
    spent: Double,
    limit: Double,
    onEdit: () -> Unit,
) {
    GlassCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp), elevation = 3.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(category.icon.ifBlank { Emoji.of(category.name) }, fontSize = 16.sp)
            Spacer(Modifier.width(8.dp))
            Text(category.name, color = TextMain, modifier = Modifier.weight(1f))
            Text(
                if (limit > 0) "${Money.yuan(spent)} / ${Money.yuan(limit)}" else "未设置",
                color = if (limit > 0 && spent >= limit) Danger else TextDim,
                fontSize = 11.sp,
            )
            TextButton(onClick = onEdit) { Text("设置", color = Cyan, fontSize = 12.sp) }
        }
        if (limit > 0) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { (spent / limit).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                color = if (spent >= limit) Danger else Sakura,
                trackColor = Color.White.copy(alpha = 0.07f),
            )
        }
    }
}

@Composable
private fun CategoryBudgetDialog(
    category: CategoryEntity,
    initial: Double,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit,
) {
    var text by remember { mutableStateOf(if (initial > 0) Money.short(initial) else "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Mist,
        title = { Text("${category.name} 每月预算", color = TextMain) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { input -> text = input.filter { it.isDigit() || it == '.' } },
                label = { Text("金额（填 0 取消）") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(text.toDoubleOrNull() ?: 0.0) }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
