package com.pocket.ledger.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pocket.ledger.ui.components.ScreenTopBar
import com.pocket.ledger.ui.components.SegmentedControl
import com.pocket.ledger.ui.theme.Cyan
import com.pocket.ledger.ui.theme.Mist
import com.pocket.ledger.ui.theme.TextDim
import com.pocket.ledger.ui.theme.TextMain
import com.pocket.ledger.ui.viewmodel.HomeViewModel
import com.pocket.ledger.ui.viewmodel.StatsRange
import com.pocket.ledger.util.Money

/** 统计页：分类占比 + 支出趋势 + 余额趋势；首页只留入口 */
@Composable
fun StatsScreen(
    onBack: () -> Unit,
    onOpenReport: () -> Unit,
    vm: HomeViewModel = viewModel(),
) {
    val stats by vm.stats.collectAsStateWithLifecycle()
    val opening by vm.opening.collectAsStateWithLifecycle()
    var showOpeningDialog by remember { mutableStateOf(false) }

    Scaffold(containerColor = Color.Transparent) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            ScreenTopBar(
                title = "统计",
                onBack = onBack,
                actions = {
                    TextButton(onClick = onOpenReport) {
                        Text("报表 ›", color = Cyan, fontSize = 12.sp)
                    }
                },
            )
            SegmentedControl(
                options = StatsRange.entries.map { it.short },
                selectedIndex = StatsRange.entries.indexOf(stats.range),
                onSelect = { index -> vm.setStatsRange(StatsRange.entries[index]) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { PieCard(stats) }
                item { ExpenseTrendCard(stats) }
                item { BalanceTrendCard(stats, opening, onSetOpening = { showOpeningDialog = true }) }
            }
        }
    }

    if (showOpeningDialog) {
        var text by remember { mutableStateOf(if (opening > 0) Money.short(opening) else "") }
        AlertDialog(
            onDismissRequest = { showOpeningDialog = false },
            containerColor = Mist,
            title = { Text("设置期初余额", color = TextMain) },
            text = {
                Column {
                    Text(
                        "余额 = 期初余额 + 收入 − 支出。填你现在手里大概有多少钱。",
                        color = TextDim,
                        fontSize = 11.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = text,
                        onValueChange = { input -> text = input.filter { it.isDigit() || it == '.' } },
                        label = { Text("金额（元）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.setOpeningBalance(text.toDoubleOrNull() ?: 0.0)
                    showOpeningDialog = false
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showOpeningDialog = false }) { Text("取消") } },
        )
    }
}
