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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pocket.ledger.data.db.TransactionEntity
import com.pocket.ledger.data.model.TxType
import com.pocket.ledger.data.model.label
import com.pocket.ledger.ui.components.EmptyState
import com.pocket.ledger.ui.components.GlassCard
import com.pocket.ledger.ui.components.PillTag
import com.pocket.ledger.ui.components.ScreenTopBar
import com.pocket.ledger.ui.theme.Cyan
import com.pocket.ledger.ui.theme.Danger
import com.pocket.ledger.ui.theme.Mint
import com.pocket.ledger.ui.theme.TextDim
import com.pocket.ledger.ui.theme.TextMain
import com.pocket.ledger.ui.theme.Violet
import com.pocket.ledger.ui.util.Emoji
import com.pocket.ledger.ui.viewmodel.PendingViewModel
import com.pocket.ledger.util.Dates
import com.pocket.ledger.util.Money

@Composable
fun PendingScreen(
    onBack: () -> Unit,
    onOpenTx: (Long) -> Unit,
    vm: PendingViewModel = viewModel(),
) {
    val items by vm.pending.collectAsStateWithLifecycle()

    Scaffold(containerColor = Color.Transparent) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ScreenTopBar("待确认账单", onBack = onBack)
            if (items.isEmpty()) {
                EmptyState("没有待确认的账单，自动记账都很顺利 ✨")
            } else {
                Text(
                    "自动抓取时没识别出商户或金额的账单都在这里，点开核对一下就好。",
                    color = TextDim,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items, key = { it.id }) { tx ->
                        PendingCard(
                            tx = tx,
                            onOpen = { onOpenTx(tx.id) },
                            onConfirm = { vm.confirm(tx) },
                            onDelete = { vm.delete(tx) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingCard(
    tx: TransactionEntity,
    onOpen: () -> Unit,
    onConfirm: () -> Unit,
    onDelete: () -> Unit,
) {
    GlassCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Emoji.of(tx.categoryName), fontSize = 20.sp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        tx.merchant.ifBlank { "未知商户" },
                        color = TextMain,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.width(6.dp))
                    PillTag(tx.source.label(), Violet)
                }
                Text(
                    Dates.chineseDateTime(tx.timestamp),
                    color = TextDim,
                    fontSize = 11.sp,
                )
            }
            Text(
                if (tx.type == TxType.INCOME) "+" + Money.yuan(tx.amount) else "-" + Money.yuan(tx.amount),
                color = if (tx.type == TxType.INCOME) Mint else TextMain,
                style = MaterialTheme.typography.titleMedium,
            )
        }
        if (tx.rawText.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text("“${tx.rawText.take(80)}”", color = TextDim.copy(alpha = 0.75f), fontSize = 11.sp)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            ) {
                Text("确认无误", color = Mint, fontSize = 12.sp)
            }
            TextButton(onClick = onDelete, modifier = Modifier.weight(1f)) {
                Text("删掉这条", color = Danger, fontSize = 12.sp)
            }
            TextButton(onClick = onOpen, modifier = Modifier.weight(1f)) {
                Text("去修改", color = Cyan, fontSize = 12.sp)
            }
        }
    }
}
