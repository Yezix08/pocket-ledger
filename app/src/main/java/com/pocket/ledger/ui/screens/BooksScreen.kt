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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.pocket.ledger.data.db.BookEntity
import com.pocket.ledger.ui.components.EmptyState
import com.pocket.ledger.ui.components.GlassCard
import com.pocket.ledger.ui.components.PillTag
import com.pocket.ledger.ui.components.ScreenTopBar
import com.pocket.ledger.ui.theme.Cyan
import com.pocket.ledger.ui.theme.Danger
import com.pocket.ledger.ui.theme.Ink
import com.pocket.ledger.ui.theme.Mist
import com.pocket.ledger.ui.theme.TextDim
import com.pocket.ledger.ui.theme.TextMain
import com.pocket.ledger.ui.viewmodel.BookViewModel

@Composable
fun BooksScreen(
    onBack: () -> Unit,
    vm: BookViewModel = viewModel(),
) {
    val books by vm.books.collectAsStateWithLifecycle()
    val current by vm.currentBookId.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<BookEntity?>(null) }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            FloatingActionButton(onClick = { showAdd = true }, containerColor = Cyan, contentColor = Ink) {
                Icon(Icons.Default.Add, contentDescription = "新建账本")
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            ScreenTopBar("账本管理", onBack = onBack)
            Text(
                "「日常」是默认账本，不能删除；切换账本后，首页、统计、日历、报表都只看这个账本。",
                color = TextDim,
                fontSize = 11.sp,
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 90.dp)) {
                items(books, key = { it.id }) { book ->
                    GlassCard(
                        onClick = { vm.switchTo(book.id) },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        elevation = 3.dp,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        book.name,
                                        color = TextMain,
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    if (book.id == current) PillTag("当前", Cyan)
                                    if (book.id == 1L) PillTag("默认", TextDim)
                                }
                                Text(
                                    if (book.id == current) "点其他账本可切换" else "点这里切换到该账本",
                                    color = TextDim,
                                    fontSize = 11.sp,
                                )
                            }
                            IconButton(onClick = { editing = book }) {
                                Icon(Icons.Default.Edit, contentDescription = "重命名", tint = TextDim, modifier = Modifier.size(18.dp))
                            }
                            if (book.id != 1L) {
                                IconButton(onClick = { vm.archive(book.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "归档", tint = Danger.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                if (books.isEmpty()) {
                    item { EmptyState("还没有账本") }
                }
            }
        }
    }

    if (showAdd) {
        BookNameDialog(
            title = "新建账本",
            initial = "",
            onDismiss = { showAdd = false },
            onSave = { name ->
                vm.add(name)
                showAdd = false
            },
        )
    }
    editing?.let { book ->
        BookNameDialog(
            title = "重命名账本",
            initial = book.name,
            onDismiss = { editing = null },
            onSave = { name ->
                vm.rename(book.id, name)
                editing = null
            },
        )
    }
}

@Composable
private fun BookNameDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Mist,
        title = { Text(title, color = TextMain) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(10) },
                label = { Text("账本名（最多 10 个字）") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
            )
        },
        confirmButton = {
            TextButton(onClick = { if (text.isNotBlank()) onSave(text.trim()) }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
