package com.pocket.ledger.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pocket.ledger.data.db.CategoryEntity
import com.pocket.ledger.data.model.TxType
import com.pocket.ledger.ui.components.GlassCard
import com.pocket.ledger.ui.components.PillTag
import com.pocket.ledger.ui.components.ScreenTopBar
import com.pocket.ledger.ui.theme.Cyan
import com.pocket.ledger.ui.theme.Danger
import com.pocket.ledger.ui.theme.Ink
import com.pocket.ledger.ui.theme.Mint
import com.pocket.ledger.ui.theme.Sakura
import com.pocket.ledger.ui.theme.TextDim
import com.pocket.ledger.ui.theme.TextMain
import com.pocket.ledger.ui.util.Emoji
import com.pocket.ledger.ui.viewmodel.CategoriesViewModel

@Composable
fun CategoryScreen(
    onBack: () -> Unit,
    vm: CategoriesViewModel = viewModel(),
) {
    val type by vm.type.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CategoryEntity?>(null) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.consumeMessage()
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAdd = true }, containerColor = Cyan, contentColor = Ink) {
                Icon(Icons.Default.Add, contentDescription = "新增分类")
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ScreenTopBar("分类管理", onBack = onBack)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(14.dp))
                    .padding(4.dp),
            ) {
                TypeButton("支出分类", type == TxType.EXPENSE, Sakura, Modifier.weight(1f)) {
                    vm.switchType(TxType.EXPENSE)
                }
                TypeButton("收入分类", type == TxType.INCOME, Mint, Modifier.weight(1f)) {
                    vm.switchType(TxType.INCOME)
                }
            }
            Text(
                "点右侧铅笔改名；垃圾桶只是把分类从选择列表里收起来，历史账目不会变。",
                color = TextDim,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
            )
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items, key = { it.id }) { category ->
                    GlassCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(category.icon.ifBlank { Emoji.of(category.name) }, fontSize = 18.sp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                category.name,
                                color = TextMain,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            if (category.isDefault) PillTag("默认", Cyan)
                            IconButton(onClick = { editing = category }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Default.Edit, contentDescription = "改名", tint = TextDim, modifier = Modifier.size(17.dp))
                            }
                            IconButton(onClick = { vm.archive(category) }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "隐藏", tint = Danger.copy(alpha = 0.8f), modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        CategoryDialog(
            title = "新增${if (type == TxType.EXPENSE) "支出" else "收入"}分类",
            initialName = "",
            initialIcon = "✨",
            onDismiss = { showAdd = false },
            onSave = { name, icon ->
                vm.add(name, icon)
                showAdd = false
            },
        )
    }
    editing?.let { category ->
        CategoryDialog(
            title = "修改分类",
            initialName = category.name,
            initialIcon = category.icon,
            onDismiss = { editing = null },
            onSave = { name, icon ->
                vm.rename(category.id, name, icon)
                editing = null
            },
        )
    }
}

@Composable
private fun TypeButton(label: String, selected: Boolean, accent: Color, modifier: Modifier, onClick: () -> Unit) {
    androidx.compose.foundation.layout.Box(
        modifier = modifier
            .background(if (selected) accent.copy(alpha = 0.18f) else Color.Transparent, RoundedCornerShape(11.dp))
            .clickable { onClick() }
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) TextMain else TextDim,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

private fun Modifier.androidClickable(onClick: () -> Unit): Modifier =
    this.clickable { onClick() }

@Composable
private fun CategoryDialog(
    title: String,
    initialName: String,
    initialIcon: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var icon by remember { mutableStateOf(initialIcon) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = com.pocket.ledger.ui.theme.Mist,
        title = { Text(title, color = TextMain) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(8) },
                    label = { Text("分类名（最多 8 个字）") },
                    singleLine = true,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = icon,
                    onValueChange = { icon = it.take(2) },
                    label = { Text("图标 emoji（可选）") },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { if (name.isNotBlank()) onSave(name, icon) }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
