package com.pocket.ledger.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.pocket.ledger.data.BackupExport
import com.pocket.ledger.ui.viewmodel.ReportData
import com.pocket.ledger.util.Money
import java.io.File
import java.io.FileOutputStream

/** 把报表画成一张长图，走系统分享（纯本地，不联网） */
@android.annotation.SuppressLint("UseKtx")
object ReportShare {

    private const val WIDTH = 1080
    private const val HEIGHT = 1720

    fun share(context: Context, data: ReportData) {
        runCatching {
            val bitmap = render(data)
            val dir = BackupExport.exportDir(context)
            dir.mkdirs()
            val file = File(dir, "report-${System.currentTimeMillis()}.png")
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            BackupExport.share(context, file, "image/png")
        }
    }

    private fun render(data: ReportData): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.parseColor("#14121C"))

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        var y = 110f

        paint.typeface = Typeface.DEFAULT_BOLD
        paint.color = Color.parseColor("#7BD5FF")
        paint.textSize = 46f
        canvas.drawText("大肥鱼账本 · ${data.title} 报表", 72f, y, paint)
        y += 46f
        paint.typeface = Typeface.DEFAULT
        paint.color = Color.parseColor("#8C86A8")
        paint.textSize = 26f
        canvas.drawText("共 ${data.activeDays} 天有记录 · 纯本地记账，数据不出手机", 72f, y, paint)

        // 三格汇总
        y += 70f
        drawMetric(canvas, paint, 72f, y, "支出", Money.yuan(data.totalExpense), "#FF7AA2")
        drawMetric(canvas, paint, 400f, y, "收入", Money.yuan(data.totalIncome), "#7BE3B0")
        drawMetric(canvas, paint, 728f, y, "结余", Money.yuan(data.balance), "#C9A7FF")

        // 柱状图
        val chartTop = y + 110f
        val chartBottom = chartTop + 380f
        val chartLeft = 72f
        val chartRight = WIDTH - 72f
        drawBars(canvas, paint, data, chartLeft, chartTop, chartRight, chartBottom)

        // 分类 Top5
        var listY = chartBottom + 110f
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.color = Color.parseColor("#F2EEFF")
        paint.textSize = 34f
        canvas.drawText("支出分类 Top 5", chartLeft, listY, paint)
        listY += 52f
        paint.typeface = Typeface.DEFAULT
        paint.textSize = 30f
        if (data.topCategories.isEmpty()) {
            paint.color = Color.parseColor("#8C86A8")
            canvas.drawText("这段时间还没有支出", chartLeft, listY, paint)
        } else {
            data.topCategories.forEachIndexed { index, pair ->
                paint.color = Color.parseColor("#8C86A8")
                canvas.drawText("${index + 1}", chartLeft, listY, paint)
                paint.color = Color.parseColor("#F2EEFF")
                canvas.drawText(pair.first, chartLeft + 46f, listY, paint)
                paint.color = Color.parseColor("#FF7AA2")
                val amount = Money.yuan(pair.second)
                canvas.drawText(amount, chartRight - paint.measureText(amount), listY, paint)
                listY += 46f
            }
        }

        // 最大单笔
        listY += 20f
        paint.color = Color.parseColor("#8C86A8")
        paint.textSize = 26f
        val maxText = data.maxSingle?.let {
            "最大单笔：${Money.yuan(it.amount)} · ${it.categoryName}"
        } ?: "最大单笔：无"
        canvas.drawText(maxText, chartLeft, listY, paint)

        paint.color = Color.parseColor("#565070")
        paint.textSize = 22f
        canvas.drawText("大肥鱼账本 · 自制纯本地记账", chartLeft, HEIGHT - 50f, paint)
        return bitmap
    }

    private fun drawMetric(canvas: Canvas, paint: Paint, x: Float, y: Float, label: String, value: String, color: String) {
        paint.color = Color.parseColor("#8C86A8")
        paint.textSize = 24f
        canvas.drawText(label, x, y, paint)
        paint.color = Color.parseColor(color)
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textSize = 40f
        canvas.drawText(value, x, y + 48f, paint)
        paint.typeface = Typeface.DEFAULT
    }

    private fun drawBars(
        canvas: Canvas,
        paint: Paint,
        data: ReportData,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ) {
        val buckets = data.buckets
        val maxValue = buckets.maxOfOrNull { maxOf(it.expense, it.income) } ?: 0.0
        val safeMax = if (maxValue <= 0.0) 1.0 else maxValue
        val chartHeight = bottom - top

        paint.color = Color.parseColor("#2A2640")
        canvas.drawRect(left, bottom, right, bottom + 2f, paint)

        val count = buckets.size.coerceAtLeast(1)
        val groupWidth = (right - left) / count
        val barWidth = (groupWidth * 0.28f).coerceAtLeast(2f)

        buckets.forEachIndexed { index, bucket ->
            val centerX = left + index * groupWidth + groupWidth / 2f
            val expenseHeight = (bucket.expense / safeMax * chartHeight).toFloat()
            val incomeHeight = (bucket.income / safeMax * chartHeight).toFloat()
            paint.color = Color.parseColor("#FF7AA2")
            canvas.drawRect(
                RectF(centerX - barWidth - 1f, bottom - expenseHeight, centerX - 1f, bottom),
                paint,
            )
            paint.color = Color.parseColor("#7BE3B0")
            canvas.drawRect(
                RectF(centerX + 1f, bottom - incomeHeight, centerX + barWidth + 1f, bottom),
                paint,
            )
            // 只画少量 X 标签，避免挤在一起
            val label = bucket.label
            if (label.isNotBlank() && (count <= 12 || index % 5 == 0)) {
                paint.color = Color.parseColor("#8C86A8")
                paint.textSize = 20f
                val width = paint.measureText(label)
                canvas.drawText(label, centerX - width / 2f, bottom + 32f, paint)
            }
        }

        paint.color = Color.parseColor("#8C86A8")
        paint.textSize = 22f
        canvas.drawText("峰值 ${Money.yuan(maxValue)}", left, top - 24f, paint)
    }
}
