package com.pocket.ledger.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pocket.ledger.ui.components.ScreenTopBar
import com.pocket.ledger.ui.theme.Cyan
import com.pocket.ledger.ui.theme.Sakura
import com.pocket.ledger.ui.theme.TextDim
import com.pocket.ledger.ui.theme.TextMain
import com.pocket.ledger.ui.viewmodel.CalendarViewModel
import com.pocket.ledger.util.Dates
import com.pocket.ledger.util.Money
import java.time.LocalDate

@Composable
fun CalendarScreen(
    onBack: () -> Unit,
    onOpenTx: (Long) -> Unit,
    vm: CalendarViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val today = LocalDate.now()

    Scaffold(containerColor = Color.Transparent) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            ScreenTopBar("日历", onBack = onBack)

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = vm::prevMonth) {
                    Icon(Icons.Default.KeyboardArrowLeft, contentDescription = "上个月", tint = TextDim)
                }
                Text(state.monthLabel, color = TextMain, style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = vm::nextMonth, enabled = !state.isCurrentMonth) {
                    Icon(
                        Icons.Default.KeyboardArrowRight,
                        contentDescription = "下个月",
                        tint = if (!state.isCurrentMonth) TextDim else TextDim.copy(alpha = 0.3f),
                    )
                }
                Spacer(Modifier.weight(1f))
                Text("支出越高底色越深", color = TextDim, fontSize = 10.sp)
            }

            Row(Modifier.fillMaxWidth()) {
                listOf("一", "二", "三", "四", "五", "六", "日").forEach { label ->
                    Text(
                        label,
                        modifier = Modifier.weight(1f),
                        color = TextDim,
                        fontSize = 11.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))

            val cells = buildList<Int?> {
                repeat(state.firstDayOffset) { add(null) }
                for (day in 1..state.daysInMonth) add(day)
                while (size % 7 != 0) add(null)
            }
            val maxExpense = state.expenseByDay.values.maxOrNull() ?: 0.0

            Column {
                cells.chunked(7).forEach { week ->
                    Row(Modifier.fillMaxWidth()) {
                        week.forEach { day ->
                            Box(Modifier.weight(1f).padding(2.dp)) {
                                if (day != null) {
                                    val expense = state.expenseByDay[day] ?: 0.0
                                    val intensity = if (maxExpense > 0) (expense / maxExpense).coerceIn(0.0, 1.0) else 0.0
                                    val isToday = state.monthLabel == "${today.year}年${today.monthValue}月" && day == today.dayOfMonth
                                    DayCell(
                                        day = day,
                                        expense = expense,
                                        selected = state.selectedDay == day,
                                        isToday = isToday,
                                        intensity = intensity,
                                        onClick = { vm.selectDay(day) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.08f), modifier = Modifier.padding(vertical = 8.dp))

            val selected = state.selectedDay
            if (selected == null) {
                Text("点某一天查看当天明细", color = TextDim, fontSize = 12.sp)
            } else {
                Text(
                    "${state.monthLabel}${selected}日 · ${state.selectedItems.size} 笔",
                    color = TextDim,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.height(6.dp))
                LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 20.dp)) {
                    items(state.selectedItems, key = { it.id }) { tx ->
                        TxRow(tx) { onOpenTx(tx.id) }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    day: Int,
    expense: Double,
    selected: Boolean,
    isToday: Boolean,
    intensity: Double,
    onClick: () -> Unit,
) {
    val bg = when {
        selected -> Cyan.copy(alpha = 0.28f)
        expense > 0 -> Sakura.copy(alpha = (0.08 + intensity * 0.22).toFloat())
        else -> Color.Transparent
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .then(
                if (isToday) Modifier.background(Cyan.copy(alpha = 0.06f)) else Modifier,
            )
            .clickable { onClick() }
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "$day",
            color = if (isToday) Cyan else TextMain,
            fontSize = 12.sp,
            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
        )
        if (expense > 0) {
            Text(
                Money.short(expense),
                color = Sakura,
                fontSize = 8.sp,
                maxLines = 1,
            )
        } else {
            Spacer(Modifier.height(10.dp))
        }
    }
}
