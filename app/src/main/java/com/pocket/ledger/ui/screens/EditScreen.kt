package com.pocket.ledger.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pocket.ledger.data.model.TxSource
import com.pocket.ledger.data.model.TxStatus
import com.pocket.ledger.data.model.TxType
import com.pocket.ledger.data.model.label
import com.pocket.ledger.ui.components.Dot
import com.pocket.ledger.ui.components.GlassCard
import com.pocket.ledger.ui.components.PillTag
import com.pocket.ledger.ui.theme.Cyan
import com.pocket.ledger.ui.theme.Danger
import com.pocket.ledger.ui.theme.Ink
import com.pocket.ledger.ui.theme.Mint
import com.pocket.ledger.ui.theme.Mist
import com.pocket.ledger.ui.theme.Sakura
import com.pocket.ledger.ui.theme.TextDim
import com.pocket.ledger.ui.theme.TextMain
import com.pocket.ledger.ui.util.Emoji
import com.pocket.ledger.ui.viewmodel.EditUiState
import com.pocket.ledger.ui.viewmodel.EditViewModel
import com.pocket.ledger.util.Dates
import com.pocket.ledger.util.Money

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditScreen(
    txId: Long,
    onBack: () -> Unit,
    vm: EditViewModel = viewModel(),
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    var showDelete by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(txId) { vm.load(txId) }
    LaunchedEffect(state.saved) {
        if (state.saved) {
            vm.consumeSaved()
            onBack()
        }
    }

    Scaffold(containerColor = Color.Transparent) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 顶部
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "返回", tint = TextMain)
                }
                Text(
                    if (state.isEdit) "账单详情" else "记一笔",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextMain,
                )
                Spacer(Modifier.weight(1f))
                if (state.isEdit) {
                    IconButton(onClick = { showDelete = true }) {
                        Icon(Icons.Default.Delete, contentDescription = "删除", tint = Danger)
                    }
                }
            }

            if (state.loading) {
                Text("载入中…", color = TextDim, modifier = Modifier.padding(20.dp))
                return@Column
            }

            // 金额
            GlassCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                Text("金额（元）", color = TextDim, style = MaterialTheme.typography.labelSmall)
                OutlinedTextField(
                    value = state.amountText,
                    onValueChange = vm::setAmount,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.displaySmall,
                    placeholder = { Text("0.00", color = TextDim.copy(alpha = 0.5f), fontSize = 34.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Cyan,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.15f),
                        focusedTextColor = TextMain,
                        unfocusedTextColor = TextMain,
                    ),
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TypeTab("支出", state.type == TxType.EXPENSE, Sakura, Modifier.weight(1f)) {
                        vm.setType(TxType.EXPENSE)
                    }
                    TypeTab("收入", state.type == TxType.INCOME, Mint, Modifier.weight(1f)) {
                        vm.setType(TxType.INCOME)
                    }
                }
            }

            // 自动抓取信息
            if (state.source != TxSource.MANUAL) {
                GlassCard(
                    fill = Color(0xFF2A1A3A).copy(alpha = 0.7f),
                    borderColor = com.pocket.ledger.ui.theme.Violet.copy(alpha = 0.35f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PillTag(state.source.label() + "自动记账", com.pocket.ledger.ui.theme.Violet)
                        Spacer(Modifier.width(8.dp))
                        if (state.status == TxStatus.PENDING) PillTag("待确认", Danger)
                        Spacer(Modifier.weight(1f))
                        Text(Dates.chineseDateTime(state.timestamp), color = TextDim, fontSize = 11.sp)
                    }
                    if (state.merchant.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text("商户：${state.merchant}", color = TextMain, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (state.rawText.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "原始通知：${state.rawText.take(120)}",
                            color = TextDim.copy(alpha = 0.8f),
                            fontSize = 11.sp,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("核对一下金额和分类，保存后即视为确认。", color = TextDim, fontSize = 11.sp)
                }
            }

            // 分类
            Column {
                Text("分类", color = TextDim, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.categories.forEach { category ->
                        val selected = category.id == state.selectedCategoryId
                        val accent = if (state.type == TxType.INCOME) Mint else Cyan
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (selected) accent.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f),
                                )
                                .border(
                                    1.dp,
                                    if (selected) accent.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.08f),
                                    RoundedCornerShape(14.dp),
                                )
                                .clickable { vm.selectCategory(category.id) }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(category.icon.ifBlank { Emoji.of(category.name) }, fontSize = 14.sp)
                            Spacer(Modifier.width(5.dp))
                            Text(
                                category.name,
                                color = if (selected) TextMain else TextDim,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }

            // 备注
            OutlinedTextField(
                value = state.note,
                onValueChange = vm::setNote,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("备注（可选）") },
                placeholder = { Text("和谁、买了什么…", color = TextDim.copy(alpha = 0.5f)) },
                minLines = 1,
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Cyan,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.15f),
                    focusedTextColor = TextMain,
                    unfocusedTextColor = TextMain,
                ),
            )

            // 时间
            GlassCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("时间", color = TextDim, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.weight(1f))
                    Text(
                        Dates.chineseDateTime(state.timestamp),
                        color = Cyan,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                val dt = Dates.localDateTimeOf(state.timestamp)
                                DatePickerDialog(
                                    context,
                                    { _, year, month, day -> vm.setDate(year, month + 1, day) },
                                    dt.year,
                                    dt.monthValue - 1,
                                    dt.dayOfMonth,
                                ).show()
                            }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "改时间",
                        color = TextDim,
                        fontSize = 11.sp,
                        modifier = Modifier.clickable {
                            val dt = Dates.localDateTimeOf(state.timestamp)
                            TimePickerDialog(
                                context,
                                { _, hour, minute ->
                                    val d = Dates.localDateOf(state.timestamp)
                                    vm.setTimestamp(
                                        d.atTime(hour, minute).atZone(Dates.zone).toInstant().toEpochMilli(),
                                    )
                                },
                                dt.hour,
                                dt.minute,
                                true,
                            ).show()
                        },
                    )
                }
            }

            state.error?.let { Text(it, color = Danger, style = MaterialTheme.typography.bodyMedium) }

            Button(
                onClick = vm::save,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Ink),
            ) {
                Text("保存", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            if (state.isEdit && state.status == TxStatus.PENDING) {
                TextButton(onClick = vm::confirmPending, modifier = Modifier.fillMaxWidth()) {
                    Text("金额和分类都没问题，直接确认 ", color = Mint, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            containerColor = Mist,
            title = { Text("删除这笔账？", color = TextMain) },
            text = { Text("删掉之后可以在首页重新记一笔。", color = TextDim) },
            confirmButton = {
                TextButton(onClick = {
                    showDelete = false
                    vm.delete()
                }) { Text("删除", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { showDelete = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun TypeTab(label: String, selected: Boolean, accent: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) accent.copy(alpha = 0.18f) else Color.Transparent)
            .clickable { onClick() }
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(if (selected) accent else TextDim.copy(alpha = 0.5f), 7.dp)
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                color = if (selected) TextMain else TextDim,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}
