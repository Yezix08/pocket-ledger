package com.pocket.ledger.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pocket.ledger.data.db.TransactionEntity
import com.pocket.ledger.data.model.TxSource
import com.pocket.ledger.data.model.TxStatus
import com.pocket.ledger.data.model.TxType
import com.pocket.ledger.data.model.label
import com.pocket.ledger.ui.components.AmountText
import com.pocket.ledger.ui.components.ChartSlice
import com.pocket.ledger.ui.components.DonutChart
import com.pocket.ledger.ui.components.Dot
import com.pocket.ledger.ui.components.DualLineChart
import com.pocket.ledger.ui.components.EmptyState
import com.pocket.ledger.ui.components.GlassCard
import com.pocket.ledger.ui.components.LabelValue
import com.pocket.ledger.ui.components.PillTag
import com.pocket.ledger.ui.components.SectionHeader
import com.pocket.ledger.ui.components.SegmentedControl
import com.pocket.ledger.ui.theme.Cyan
import com.pocket.ledger.ui.theme.Danger
import com.pocket.ledger.ui.theme.Mint
import com.pocket.ledger.ui.theme.Mist
import com.pocket.ledger.ui.theme.Mist as SurfaceMist
import com.pocket.ledger.ui.theme.Sakura
import com.pocket.ledger.ui.theme.TextDim
import com.pocket.ledger.ui.theme.TextMain
import com.pocket.ledger.ui.theme.Violet
import com.pocket.ledger.ui.util.Emoji
import com.pocket.ledger.ui.viewmodel.AccountState
import com.pocket.ledger.ui.viewmodel.DayGroup
import com.pocket.ledger.ui.viewmodel.HomeUiState
import com.pocket.ledger.ui.viewmodel.HomeViewModel
import com.pocket.ledger.ui.viewmodel.StatsRange
import com.pocket.ledger.ui.viewmodel.StatsUiState
import com.pocket.ledger.util.Dates
import com.pocket.ledger.util.Money

@Composable
fun HomeScreen(
    onAdd: () -> Unit,
    onOpenTx: (Long) -> Unit,
    onOpenPending: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenStats: () -> Unit,
    vm: HomeViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val books by vm.books.collectAsStateWithLifecycle()
    val currentBookId by vm.currentBookId.collectAsStateWithLifecycle()
    val opening by vm.opening.collectAsStateWithLifecycle()
    val account by vm.account.collectAsStateWithLifecycle()
    val templates by vm.recentTemplates.collectAsStateWithLifecycle()
    val currentBookName = books.firstOrNull { it.id == currentBookId }?.name ?: "日常"
    var showBudgetDialog by remember { mutableStateOf(false) }
    var showBookPicker by remember { mutableStateOf(false) }
    var showOpeningDialog by remember { mutableStateOf(false) }
    var showQuickAdd by remember { mutableStateOf(false) }
    // 明细折叠：默认只展开最近一天，其余点开
    var expandedDays by remember { mutableStateOf(setOf<String>()) }
    var collapsedDays by remember { mutableStateOf(setOf<String>()) }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (templates.isNotEmpty()) {
                    FloatingActionButton(
                        onClick = { showQuickAdd = true },
                        containerColor = Mist,
                        contentColor = Cyan,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "再记一笔", modifier = Modifier.size(20.dp))
                    }
                }
                ExtendedFloatingActionButton(
                    onClick = onAdd,
                    containerColor = Cyan,
                    contentColor = com.pocket.ledger.ui.theme.Ink,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("记一笔", fontWeight = FontWeight.SemiBold) },
                )
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                MonthHeader(
                    state = state,
                    bookName = currentBookName,
                    onPrev = vm::prevMonth,
                    onNext = vm::nextMonth,
                    onSettings = onOpenSettings,
                    onSearch = onOpenSearch,
                    onCalendar = onOpenCalendar,
                    onSwitchBook = { showBookPicker = true },
                )
            }
            item {
                OverviewCard(
                    account = account,
                    state = state,
                    onEditOpening = { showOpeningDialog = true },
                    onEditBudget = { showBudgetDialog = true },
                )
            }
            if (state.pendingCount > 0) {
                item { PendingBanner(state.pendingCount, onOpenPending) }
            }
            item { QuickStats(state) }
            item {
                SectionHeader(
                    title = "明细",
                    modifier = Modifier.padding(top = 4.dp),
                    trailing = "分类管理",
                    onTrailingClick = onOpenCategories,
                )
            }
            if (state.groups.isEmpty()) {
                item { EmptyState("这一月还没有记账，点右下角记一笔吧") }
            } else {
                val latestKey = state.groups.first().key
                state.groups.forEach { group ->
                    val key = group.key
                    val open = key in expandedDays || (key == latestKey && key !in collapsedDays)
                    item(key = "h_$key") {
                        DayHeader(group, open) {
                            if (open) {
                                collapsedDays = collapsedDays + key
                                expandedDays = expandedDays - key
                            } else {
                                expandedDays = expandedDays + key
                                collapsedDays = collapsedDays - key
                            }
                        }
                    }
                    if (open) {
                        items(group.items, key = { it.id }) { tx ->
                            TxRow(tx, onClick = { onOpenTx(tx.id) })
                        }
                    }
                }
            }
            item { StatsEntryCard(onOpenStats) }
        }
    }

    if (showQuickAdd) {
        AlertDialog(
            onDismissRequest = { showQuickAdd = false },
            containerColor = Mist,
            title = { Text("再记一笔", color = TextMain) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("点一条就直接记到今天", color = TextDim, fontSize = 11.sp)
                    Spacer(Modifier.height(6.dp))
                    templates.forEach { tx ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    vm.quickAdd(tx)
                                    showQuickAdd = false
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${Emoji.of(tx.categoryName)} ${tx.categoryName} · " +
                                        if (tx.type == TxType.EXPENSE) "支出" else "收入",
                                    color = TextMain,
                                    fontSize = 13.sp,
                                )
                                Text(
                                    if (tx.note.isBlank()) "无备注" else tx.note,
                                    color = TextDim,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                )
                            }
                            Text(
                                Money.yuan(tx.amount),
                                color = if (tx.type == TxType.EXPENSE) Sakura else Mint,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showQuickAdd = false }) { Text("关闭") } },
        )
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
                        "余额 = 期初余额 + 收入 − 支出。\n" +
                            "填你现在手里大概有多少钱（比如这学期的生活费），之后这条线才是「还剩多少」。",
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

    if (showBookPicker) {
        AlertDialog(
            onDismissRequest = { showBookPicker = false },
            containerColor = Mist,
            title = { Text("切换账本", color = TextMain) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    books.forEach { book ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    vm.switchBook(book.id)
                                    showBookPicker = false
                                }
                                .padding(vertical = 8.dp, horizontal = 6.dp),
                        ) {
                            Text(book.name, color = TextMain, modifier = Modifier.weight(1f))
                            if (book.id == currentBookId) PillTag("当前", Cyan)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showBookPicker = false }) { Text("关闭") } },
        )
    }

    if (showBudgetDialog) {
        BudgetDialog(
            monthLabel = state.monthLabel,
            initial = state.budget,
            onDismiss = { showBudgetDialog = false },
            onSave = { amount ->
                vm.setBudget(amount)
                showBudgetDialog = false
            },
        )
    }
}

@Composable
private fun MonthHeader(
    state: HomeUiState,
    bookName: String,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSettings: () -> Unit,
    onSearch: () -> Unit,
    onCalendar: () -> Unit,
    onSwitchBook: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column {
            Text(
                "账本：$bookName ▾",
                color = Cyan,
                fontSize = 11.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onSwitchBook() }
                    .padding(vertical = 2.dp, horizontal = 2.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onPrev, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.KeyboardArrowLeft, contentDescription = "上个月", tint = TextDim)
                }
                Text(
                    state.monthLabel,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextMain,
                )
                IconButton(onClick = onNext, enabled = !state.isCurrentMonth, modifier = Modifier.size(30.dp)) {
                    Icon(
                        Icons.Default.KeyboardArrowRight,
                        contentDescription = "下个月",
                        tint = if (state.isCurrentMonth) TextDim.copy(alpha = 0.3f) else TextDim,
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onSearch) {
            Icon(Icons.Default.Search, contentDescription = "搜索", tint = TextDim)
        }
        IconButton(onClick = onCalendar) {
            Icon(Icons.Default.DateRange, contentDescription = "日历", tint = TextDim)
        }
        IconButton(onClick = onSettings) {
            Icon(Icons.Default.Settings, contentDescription = "设置", tint = TextDim)
        }
    }
}

@Composable
private fun OverviewCard(
    account: AccountState,
    state: HomeUiState,
    onEditOpening: () -> Unit,
    onEditBudget: () -> Unit,
) {
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier
                    .weight(1.05f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onEditOpening() }
                    .padding(vertical = 2.dp),
            ) {
                Text("账户余额", color = TextDim, fontSize = 11.sp)
                Text(
                    Money.yuan(account.balance),
                    color = if (account.balance < 0) Danger else TextMain,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text("期初 ${Money.yuan(account.opening)}", color = TextDim, fontSize = 10.sp)
            }
            Box(
                Modifier
                    .padding(horizontal = 14.dp)
                    .size(width = 1.dp, height = 56.dp)
                    .background(Color.White.copy(alpha = 0.10f)),
            )
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onEditBudget() }
                    .padding(vertical = 2.dp),
            ) {
                Text("本月预算", color = TextDim, fontSize = 11.sp)
                Text(
                    state.budget?.let { Money.yuan(it) } ?: "未设置",
                    color = TextMain,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                val remaining = state.remaining
                Text(
                    if (remaining != null) {
                        "已用 ${Money.yuan(state.expense)} · 剩 ${Money.yuan(remaining.coerceAtLeast(0.0))}"
                    } else {
                        "点我设置"
                    },
                    color = if (remaining != null && remaining < 0) Danger else Mint,
                    fontSize = 10.sp,
                )
            }
        }
    }
}

@Composable
private fun StatsEntryCard(onClick: () -> Unit) {
    GlassCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("统计与报表", color = TextMain, style = MaterialTheme.typography.titleMedium)
                Text(
                    "分类占比、支出/余额趋势、周报月报年报",
                    color = TextDim,
                    fontSize = 11.sp,
                )
            }
            Text("进入 ›", color = Cyan, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun BudgetCard(state: HomeUiState, onClick: () -> Unit) {
    val remaining = state.remaining
    val percent = state.usedPercent
    val barColor = when {
        percent >= 100 -> Danger
        percent >= 80 -> Sakura
        else -> Cyan
    }
    GlassCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("本月剩余预算", color = TextDim, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.weight(1f))
            Text(
                if (state.budget == null) "点我设置" else "已用 $percent%",
                color = if (percent >= 100) Danger else TextDim,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Spacer(Modifier.height(6.dp))
        if (remaining != null) {
            Text(
                Money.yuan(remaining.coerceAtLeast(0.0)),
                style = MaterialTheme.typography.displaySmall,
                color = if (remaining < 0) Danger else TextMain,
                fontWeight = FontWeight.Bold,
            )
            if (remaining < 0) {
                Text("已超支 ${Money.yuan(-remaining)}", color = Danger, style = MaterialTheme.typography.labelSmall)
            }
        } else {
            Text("—", style = MaterialTheme.typography.displaySmall, color = TextDim)
            Text("还没有设置预算，点这张卡片填一个", color = TextDim, style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = { (percent / 100f).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
            color = barColor,
            trackColor = Color.White.copy(alpha = 0.08f),
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            LabelValue("总预算", state.budget?.let { Money.yuan(it) } ?: "未设置", TextMain)
            LabelValue("已支出", Money.yuan(state.expense), Sakura)
            LabelValue("已收入", Money.yuan(state.income), Mint)
        }
    }
}

@Composable
private fun PendingBanner(count: Int, onClick: () -> Unit) {
    GlassCard(
        onClick = onClick,
        fill = Color(0xFF3A1220).copy(alpha = 0.72f),
        borderColor = Danger.copy(alpha = 0.45f),
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Warning, contentDescription = null, tint = Danger)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("有 $count 笔待确认的账单", color = TextMain, style = MaterialTheme.typography.titleMedium)
                Text("自动抓取时信息不全，点我补齐商户/分类", color = TextDim, style = MaterialTheme.typography.labelSmall)
            }
            Text("去确认 ›", color = Danger, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun QuickStats(state: HomeUiState) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatChip("本月支出", Money.yuan(state.expense), Sakura, Modifier.weight(1f))
        StatChip("本月收入", Money.yuan(state.income), Mint, Modifier.weight(1f))
        StatChip("日均支出", Money.yuan(state.avgPerDay), Cyan, Modifier.weight(1f))
    }
}

@Composable
private fun StatChip(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    GlassCard(modifier = modifier, contentPadding = PaddingValues(12.dp), corner = 18.dp) {
        Text(label, color = TextDim, style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.height(4.dp))
        Text(value, color = color, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun StatsHeader(range: StatsRange, onSelect: (StatsRange) -> Unit, onOpenReport: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
    ) {
        Box(
            Modifier
                .size(width = 3.dp, height = 14.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Cyan),
        )
        Spacer(Modifier.width(8.dp))
        Text("统计", style = MaterialTheme.typography.titleMedium, color = TextMain)
        Spacer(Modifier.weight(1f))
        Text(
            "报表 ›",
            color = Cyan,
            fontSize = 11.sp,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { onOpenReport() }
                .padding(horizontal = 6.dp, vertical = 3.dp),
        )
        Spacer(Modifier.width(4.dp))
        SegmentedControl(
            options = StatsRange.entries.map { it.short },
            selectedIndex = StatsRange.entries.indexOf(range),
            onSelect = { index -> onSelect(StatsRange.entries[index]) },
            modifier = Modifier.width(150.dp),
        )
    }
}

@Composable
fun PieCard(stats: StatsUiState) {    GlassCard {
        SectionHeader("支出占比 · ${stats.rangeTitle}")
        Spacer(Modifier.height(10.dp))
        if (stats.slices.isEmpty()) {
            EmptyState("${stats.rangeTitle}还没有支出记录")
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DonutChart(slices = stats.slices, modifier = Modifier.size(136.dp)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("支出", color = TextDim, fontSize = 10.sp)
                        Text(Money.yuan(stats.expense), color = TextMain, style = MaterialTheme.typography.titleMedium)
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    stats.slices.take(7).forEach { slice -> LegendRow(slice, stats.expense) }
                }
            }
        }
    }
}

@Composable
private fun LegendRow(slice: ChartSlice, total: Double) {
    val percent = if (total > 0) (slice.value / total * 100).toInt() else 0
    Row(verticalAlignment = Alignment.CenterVertically) {
        Dot(slice.color)
        Spacer(Modifier.width(6.dp))
        Text(slice.label, color = TextDim, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        Text("$percent%", color = slice.color, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun ExpenseTrendCard(stats: StatsUiState) {
    GlassCard {
        SectionHeader("支出趋势 · ${stats.rangeTitle}")
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(Cyan, 7.dp)
            Spacer(Modifier.width(4.dp))
            Text(
                if (stats.isHourly) "每小时支出" else "每日支出",
                color = TextDim,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Spacer(Modifier.height(6.dp))
        if (stats.series.isEmpty()) {
            EmptyState("还没有数据")
        } else {
            DualLineChart(
                primary = stats.series,
                secondary = emptyList(),
                primaryColor = Cyan,
                secondaryColor = Violet,
                modifier = Modifier.fillMaxWidth().height(168.dp),
                xLabels = stats.xLabels,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "${if (stats.isHourly) "单小时" else "单日"}最高 ${Money.yuan(stats.peak)}",
                color = Cyan,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@Composable
fun BalanceTrendCard(stats: StatsUiState, opening: Double, onSetOpening: () -> Unit) {
    GlassCard {
        SectionHeader("账户余额 · ${stats.rangeTitle}")
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(Violet, 7.dp)
            Spacer(Modifier.width(4.dp))
            Text(
                "余额 = 期初 + 收入 − 支出",
                color = TextDim,
                style = MaterialTheme.typography.labelSmall,
            )
            Spacer(Modifier.weight(1f))
            Text(
                "期初 ${Money.yuan(opening)} · 设置",
                color = Cyan,
                fontSize = 11.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onSetOpening() }
                    .padding(horizontal = 6.dp, vertical = 3.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        if (stats.balance.isEmpty()) {
            EmptyState("还没有数据")
        } else {
            DualLineChart(
                primary = stats.balance,
                secondary = emptyList(),
                primaryColor = Violet,
                secondaryColor = Cyan,
                modifier = Modifier.fillMaxWidth().height(168.dp),
                xLabels = stats.xLabels,
                primaryZeroLine = true,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    "期末 ${Money.yuan(stats.endBalance)}",
                    color = if (stats.endBalance < 0) Danger else Violet,
                    style = MaterialTheme.typography.labelSmall,
                )
                if (opening == 0.0 && !stats.hasIncome) {
                    Text(
                        "还没设期初余额，负数只是净支出",
                        color = TextDim,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun DayHeader(group: DayGroup, expanded: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onToggle() }
            .padding(top = 4.dp, bottom = 2.dp, start = 2.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (expanded) "▾" else "▸", color = TextDim, fontSize = 11.sp)
        Spacer(Modifier.width(4.dp))
        Text(group.label, color = TextDim, style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.width(8.dp))
        Text(group.key.substring(5), color = TextDim.copy(alpha = 0.5f), fontSize = 10.sp)
        Spacer(Modifier.weight(1f))
        if (group.expense > 0) {
            Text("支出 ${Money.yuan(group.expense)}", color = Sakura, fontSize = 11.sp)
        }
        if (group.income > 0) {
            Spacer(Modifier.width(8.dp))
            Text("收入 ${Money.yuan(group.income)}", color = Mint, fontSize = 11.sp)
        }
        Spacer(Modifier.width(8.dp))
        Text("${group.items.size} 笔", color = TextDim.copy(alpha = 0.7f), fontSize = 10.sp)
    }
}

@Composable
fun TxRow(tx: TransactionEntity, onClick: () -> Unit) {
    GlassCard(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        corner = 18.dp,
        elevation = 3.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.07f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(Emoji.of(tx.categoryName), fontSize = 18.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tx.categoryName, color = TextMain, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.width(6.dp))
                    if (tx.status == TxStatus.PENDING) PillTag("待确认", Danger)
                    if (tx.source != TxSource.MANUAL) {
                        Spacer(Modifier.width(4.dp))
                        PillTag(tx.source.label(), Violet)
                    }
                }
                val subtitle = when {
                    tx.note.isNotBlank() -> tx.note
                    tx.merchant.isNotBlank() -> tx.merchant
                    else -> "手动记账"
                }
                Text(
                    "$subtitle · ${Dates.timeOf(tx.timestamp)}",
                    color = TextDim,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            AmountText(
                text = Money.signed(tx.amount, tx.type == TxType.INCOME),
                color = if (tx.type == TxType.INCOME) Mint else TextMain,
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

@Composable
private fun BudgetDialog(
    monthLabel: String,
    initial: Double?,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit,
) {
    var text by remember { mutableStateOf(initial?.let { Money.short(it) } ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceMist,
        title = { Text("设置 $monthLabel 预算", color = TextMain) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { input -> text = input.filter { it.isDigit() || it == '.' } },
                label = { Text("预算金额（元）") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val value = text.toDoubleOrNull()
                if (value != null && value > 0) onSave(value)
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
