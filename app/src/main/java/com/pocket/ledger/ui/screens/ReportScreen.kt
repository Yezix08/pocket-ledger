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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pocket.ledger.ui.ReportShare
import com.pocket.ledger.ui.components.Dot
import com.pocket.ledger.ui.components.EmptyState
import com.pocket.ledger.ui.components.GlassCard
import com.pocket.ledger.ui.components.MonthlyBarChart
import com.pocket.ledger.ui.components.ScreenTopBar
import com.pocket.ledger.ui.components.SectionHeader
import com.pocket.ledger.ui.components.SegmentedControl
import com.pocket.ledger.ui.theme.Cyan
import com.pocket.ledger.ui.theme.Danger
import com.pocket.ledger.ui.theme.Mint
import com.pocket.ledger.ui.theme.Sakura
import com.pocket.ledger.ui.theme.TextDim
import com.pocket.ledger.ui.theme.TextMain
import com.pocket.ledger.ui.viewmodel.ReportMode
import com.pocket.ledger.ui.viewmodel.ReportViewModel
import com.pocket.ledger.util.Dates
import com.pocket.ledger.util.Money

@Composable
fun ReportScreen(
    onBack: () -> Unit,
    vm: ReportViewModel = viewModel(),
) {
    val mode by vm.modeFlow.collectAsStateWithLifecycle()
    val report by vm.report.collectAsStateWithLifecycle()
    val canNext = vm.canGoNext()

    Scaffold(containerColor = Color.Transparent) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            ScreenTopBar("报表", onBack = onBack)

            SegmentedControl(
                options = ReportMode.entries.map { it.short },
                selectedIndex = ReportMode.entries.indexOf(mode),
                onSelect = { index -> vm.setMode(ReportMode.entries[index]) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = vm::prev) {
                    Icon(Icons.Default.KeyboardArrowLeft, contentDescription = "往前", tint = TextDim)
                }
                Text(
                    report?.title ?: mode.title,
                    color = TextMain,
                    style = MaterialTheme.typography.titleLarge,
                )
                IconButton(onClick = vm::next, enabled = canNext) {
                    Icon(
                        Icons.Default.KeyboardArrowRight,
                        contentDescription = "往后",
                        tint = if (canNext) TextDim else TextDim.copy(alpha = 0.3f),
                    )
                }
                Spacer(Modifier.weight(1f))
                val context = LocalContext.current
                TextButton(
                    onClick = { report?.let { ReportShare.share(context, it) } },
                    enabled = report != null,
                ) {
                    Text("分享长图", color = Cyan, fontSize = 11.sp)
                }
                Text(
                    "共 ${report?.activeDays ?: 0} 天有记录",
                    color = TextDim,
                    fontSize = 11.sp,
                )
            }

            val data = report
            if (data == null) {
                EmptyState("加载中…")
                return@Column
            }

            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    GlassCard {
                        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            Column {
                                Text("支出", color = TextDim, fontSize = 11.sp)
                                Text(Money.yuan(data.totalExpense), color = Sakura, style = MaterialTheme.typography.titleMedium)
                            }
                            Column {
                                Text("收入", color = TextDim, fontSize = 11.sp)
                                Text(Money.yuan(data.totalIncome), color = Mint, style = MaterialTheme.typography.titleMedium)
                            }
                            Column {
                                Text("净额", color = TextDim, fontSize = 11.sp)
                                Text(
                                    Money.yuan(data.balance),
                                    color = if (data.balance < 0) Danger else Cyan,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text("日均支出 ${Money.yuan(data.avgPerDay)}", color = TextDim, fontSize = 11.sp)
                            if (data.isYear) {
                                Text("月均支出 ${Money.yuan(data.avgPerMonth)}", color = TextDim, fontSize = 11.sp)
                            }
                        }
                    }
                }
                item {
                    GlassCard {
                        SectionHeader(if (data.isYear) "每月收支" else "每日收支")
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Dot(Sakura, 7.dp)
                            Spacer(Modifier.width(4.dp))
                            Text("支出", color = TextDim, fontSize = 11.sp)
                            Spacer(Modifier.width(14.dp))
                            Dot(Mint, 7.dp)
                            Spacer(Modifier.width(4.dp))
                            Text("收入", color = TextDim, fontSize = 11.sp)
                        }
                        Spacer(Modifier.height(6.dp))
                        if (data.totalExpense <= 0.0 && data.totalIncome <= 0.0) {
                            EmptyState("这段时间还没有记录")
                        } else {
                            MonthlyBarChart(
                                values = data.buckets.map { it.expense to it.income },
                                modifier = Modifier.fillMaxWidth().height(190.dp),
                                xLabels = data.buckets.map { it.label },
                            )
                        }
                    }
                }
                item {
                    GlassCard {
                        SectionHeader("支出分类 Top 5")
                        Spacer(Modifier.height(8.dp))
                        if (data.topCategories.isEmpty()) {
                            EmptyState("还没有支出")
                        } else {
                            data.topCategories.forEachIndexed { index, pair ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(vertical = 3.dp),
                                ) {
                                    Text("${index + 1}", color = TextDim, fontSize = 11.sp, modifier = Modifier.width(18.dp))
                                    Text(pair.first, color = TextMain, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                    Text(Money.yuan(pair.second), color = Sakura, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
                item {
                    GlassCard {
                        SectionHeader("最大单笔支出")
                        Spacer(Modifier.height(6.dp))
                        val max = data.maxSingle
                        if (max == null) {
                            Text("还没有支出记录", color = TextDim, fontSize = 12.sp)
                        } else {
                            Text(Money.yuan(max.amount), color = TextMain, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${max.categoryName} · ${Dates.chineseDateTime(max.timestamp)}" +
                                    if (max.note.isNotBlank()) " · ${max.note.take(20)}" else "",
                                color = TextDim,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
