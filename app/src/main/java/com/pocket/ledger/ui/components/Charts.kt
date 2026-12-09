package com.pocket.ledger.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocket.ledger.ui.theme.TextDim
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class ChartSlice(val label: String, val value: Double, val color: Color)

/** 环形图：支出占比 */
@Composable
fun DonutChart(
    slices: List<ChartSlice>,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 20.dp,
    center: @Composable BoxScope.() -> Unit = {},
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = strokeWidth.toPx()
            val diameter = min(size.width, size.height) - stroke
            if (diameter <= 0f) return@Canvas
            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            val arcSize = Size(diameter, diameter)
            val total = slices.sumOf { it.value }.toFloat()

            if (total <= 0f) {
                drawArc(
                    color = Color.White.copy(alpha = 0.08f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                return@Canvas
            }

            var start = -90f
            val gap = if (slices.size > 1) 1.6f else 0f
            slices.forEach { slice ->
                val sweep = (slice.value / total * 360f).toFloat()
                drawArc(
                    color = slice.color,
                    startAngle = start + gap / 2f,
                    sweepAngle = max(sweep - gap, 0.8f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Butt),
                )
                start += sweep
            }
        }
        center()
    }
}

private val AXIS_WIDTH = 46.dp

/** 一条序列的取值范围；全相等时人为撑开，避免除以 0 */
fun seriesRange(values: List<Float?>): Pair<Float, Float> {
    val valid = values.filterNotNull()
    if (valid.isEmpty()) return 0f to 1f
    var lo = valid.min()
    var hi = valid.max()
    if (hi - lo < 1e-4f) {
        hi += 1f
        lo -= 1f
    }
    return lo to hi
}

private fun axisLabel(value: Float): String {
    val a = abs(value)
    val body = when {
        a >= 10_000f -> String.format(Locale.US, "%.0fk", a / 1000f)
        a >= 1_000f -> String.format(Locale.US, "%.1fk", a / 1000f)
        a >= 100f -> a.roundToInt().toString()
        a >= 10f -> String.format(Locale.US, "%.0f", a)
        a > 0f -> String.format(Locale.US, "%.1f", a)
        else -> "0"
    }
    return (if (value < 0f) "-¥" else "¥") + body
}

@Composable
private fun AxisColumn(
    range: Pair<Float, Float>,
    color: Color,
    modifier: Modifier,
    alignEnd: Boolean,
) {
    val (lo, hi) = range
    val ticks = listOf(hi, lo + (hi - lo) * 2f / 3f, lo + (hi - lo) / 3f, lo)
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
    ) {
        ticks.forEach { value ->
            Text(
                text = axisLabel(value),
                color = color.copy(alpha = 0.8f),
                fontSize = 9.sp,
                maxLines = 1,
            )
        }
    }
}

/**
 * 双折线 + 左右 Y 轴（金额刻度）。
 * 两条线各自独立归一化，所以左右轴刻度各标各的，颜色与线对应。
 * xLabels 传进来后按等距画在下方，省得调用方再拼一行对不齐的标签。
 */
@Composable
fun DualLineChart(
    primary: List<Float?>,
    secondary: List<Float?>,
    primaryColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier,
    xLabels: List<String> = emptyList(),
    primaryZeroLine: Boolean = false,
) {
    val primaryRange = remember(primary) { seriesRange(primary) }
    val secondaryRange = remember(secondary) { seriesRange(secondary) }
    val showSecondary = secondary.count { it != null } >= 2

    Column(modifier) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
            AxisColumn(primaryRange, primaryColor, Modifier.fillMaxHeight().width(AXIS_WIDTH), alignEnd = true)

            Canvas(Modifier.weight(1f).fillMaxHeight()) {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@Canvas

                val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 8f), 0f)
                val gridColor = Color.White.copy(alpha = 0.07f)
                repeat(4) { i ->
                    val y = h * i / 3f
                    drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f, pathEffect = dash)
                }

                fun yOf(value: Float, lo: Float, hi: Float): Float =
                    h - ((value - lo) / (hi - lo)) * h

                fun drawSeries(values: List<Float?>, range: Pair<Float, Float>, color: Color) {
                    if (values.size < 2) return
                    val (lo, hi) = range
                    fun xOf(index: Int): Float = index.toFloat() / (values.size - 1) * w

                    val path = Path()
                    var started = false
                    values.forEachIndexed { index, v ->
                        if (v == null) return@forEachIndexed
                        val x = xOf(index)
                        val y = yOf(v, lo, hi)
                        if (!started) {
                            path.moveTo(x, y)
                            started = true
                        } else {
                            path.lineTo(x, y)
                        }
                    }
                    if (started) {
                        drawPath(path, color = color, style = Stroke(width = 2.2f.dp.toPx(), cap = StrokeCap.Round))
                    }
                    values.forEachIndexed { index, v ->
                        if (v == null) return@forEachIndexed
                        drawCircle(color, radius = 2.4f.dp.toPx(), center = Offset(xOf(index), yOf(v, lo, hi)))
                    }
                }

                if (primaryZeroLine) {
                    val (plo, phi) = primaryRange
                    if (plo < 0f && phi > 0f) {
                        val y0 = yOf(0f, plo, phi)
                        drawLine(
                            color = Color.White.copy(alpha = 0.18f),
                            start = Offset(0f, y0),
                            end = Offset(w, y0),
                            strokeWidth = 1.2f,
                            pathEffect = dash,
                        )
                    }
                }

                if (showSecondary) {
                    val (slo, shi) = secondaryRange
                    if (slo < 0f && shi > 0f) {
                        val y0 = yOf(0f, slo, shi)
                        drawLine(
                            color = Color.White.copy(alpha = 0.18f),
                            start = Offset(0f, y0),
                            end = Offset(w, y0),
                            strokeWidth = 1.2f,
                            pathEffect = dash,
                        )
                    }
                }

                drawSeries(primary, primaryRange, primaryColor)
                if (showSecondary) drawSeries(secondary, secondaryRange, secondaryColor)
            }

            if (showSecondary) {
                AxisColumn(secondaryRange, secondaryColor, Modifier.fillMaxHeight().width(AXIS_WIDTH), alignEnd = false)
            } else {
                Spacer(Modifier.width(AXIS_WIDTH))
            }
        }

        if (xLabels.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = AXIS_WIDTH, end = AXIS_WIDTH, top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                xLabels.forEach { label ->
                    Text(label, color = TextDim.copy(alpha = 0.8f), fontSize = 9.sp, maxLines = 1)
                }
            }
        }
    }
}

/** 年度报表：12 个月双色柱状图（支出 / 收入） */
@Composable
fun MonthlyBarChart(
    values: List<Pair<Double, Double>>,
    modifier: Modifier = Modifier,
    xLabels: List<String> = emptyList(),
    expenseColor: Color = com.pocket.ledger.ui.theme.Sakura,
    incomeColor: Color = com.pocket.ledger.ui.theme.Mint,
) {
    val maxValue = remember(values) {
        val m = values.maxOfOrNull { max(it.first, it.second) } ?: 0.0
        if (m <= 0.0) 1.0 else m
    }
    Column(modifier) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
            AxisColumn(
                0f to maxValue.toFloat(),
                Color.White.copy(alpha = 0.75f),
                Modifier.fillMaxHeight().width(AXIS_WIDTH),
                alignEnd = true,
            )
            Canvas(Modifier.weight(1f).fillMaxHeight()) {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@Canvas
                val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 8f), 0f)
                repeat(4) { i ->
                    val y = h * i / 3f
                    drawLine(Color.White.copy(alpha = 0.07f), Offset(0f, y), Offset(w, y), 1f, pathEffect = dash)
                }
                val n = values.size.coerceAtLeast(1)
                val group = w / n
                val barWidth = group * 0.28f
                val gap = 1f.dp.toPx()
                values.forEachIndexed { index, pair ->
                    val centerX = index * group + group / 2f
                    val expenseHeight = (pair.first / maxValue * h).toFloat()
                    val incomeHeight = (pair.second / maxValue * h).toFloat()
                    drawRoundRect(
                        color = expenseColor,
                        topLeft = Offset(centerX - barWidth - gap, h - expenseHeight),
                        size = Size(barWidth, expenseHeight),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f.dp.toPx()),
                    )
                    drawRoundRect(
                        color = incomeColor,
                        topLeft = Offset(centerX + gap, h - incomeHeight),
                        size = Size(barWidth, incomeHeight),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f.dp.toPx()),
                    )
                }
            }
            Spacer(Modifier.width(AXIS_WIDTH))
        }
        if (xLabels.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = AXIS_WIDTH, end = AXIS_WIDTH, top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                xLabels.forEach { label ->
                    Text(label, color = TextDim.copy(alpha = 0.8f), fontSize = 9.sp, maxLines = 1)
                }
            }
        }
    }
}
