package com.pocket.ledger.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocket.ledger.BuildConfig
import com.pocket.ledger.data.Changelog
import com.pocket.ledger.data.ChangelogEntry
import com.pocket.ledger.ui.components.GlassCard
import com.pocket.ledger.ui.components.PillTag
import com.pocket.ledger.ui.components.ScreenTopBar
import com.pocket.ledger.ui.theme.Cyan
import com.pocket.ledger.ui.theme.Mint
import com.pocket.ledger.ui.theme.TextDim
import com.pocket.ledger.ui.theme.TextMain
import com.pocket.ledger.ui.theme.Violet

@Composable
fun ChangelogScreen(onBack: () -> Unit) {
    Scaffold(containerColor = Color.Transparent) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            ScreenTopBar("更新记录", onBack = onBack)
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(Changelog.entries, key = { it.version }) { entry ->
                    ChangelogCard(entry, isCurrent = entry.version == BuildConfig.VERSION_NAME)
                }
            }
        }
    }
}

@Composable
private fun ChangelogCard(entry: ChangelogEntry, isCurrent: Boolean) {
    GlassCard(elevation = 3.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("v${entry.version}", color = TextMain, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(8.dp))
            Text(entry.date, color = TextDim, fontSize = 11.sp)
            Spacer(Modifier.width(8.dp))
            if (isCurrent) PillTag("当前", Cyan)
        }
        if (entry.added.isNotEmpty()) Section("新增", Cyan, entry.added)
        if (entry.fixed.isNotEmpty()) Section("修复", Mint, entry.fixed)
        if (entry.changed.isNotEmpty()) Section("变更", Violet, entry.changed)
    }
}

@Composable
private fun Section(title: String, color: Color, items: List<String>) {
    Spacer(Modifier.height(8.dp))
    Text(title, color = color, fontSize = 11.sp)
    Spacer(Modifier.height(2.dp))
    items.forEach { item ->
        Row {
            Text("•", color = color.copy(alpha = 0.8f), fontSize = 11.sp)
            Spacer(Modifier.width(4.dp))
            Text(item, color = TextDim, fontSize = 11.sp, lineHeight = 16.sp)
        }
    }
}
