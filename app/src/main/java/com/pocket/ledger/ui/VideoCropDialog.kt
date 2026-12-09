package com.pocket.ledger.ui

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocket.ledger.ui.theme.Cyan
import com.pocket.ledger.ui.theme.Mist
import com.pocket.ledger.ui.theme.TextDim
import com.pocket.ledger.ui.theme.TextMain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

/**
 * 视频背景裁剪框：在横屏视频上框出一个和手机屏幕同比例的竖框，
 * 拖动移动、按钮缩放，确认后只显示框内区域。
 */
@Composable
fun VideoCropDialog(
    videoPath: String,
    screenAspect: Float,
    initial: List<Float>?,
    onDismiss: () -> Unit,
    onConfirm: (Float, Float, Float, Float) -> Unit,
) {
    val frame by produceState<Triple<Bitmap, Int, Int>?>(initialValue = null, videoPath) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(videoPath)
                val bitmap = retriever.getFrameAtTime(0L)
                    ?: retriever.getFrameAtTime(-1L)
                    ?: return@runCatching null
                val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: bitmap.width
                val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: bitmap.height
                retriever.release()
                Triple(bitmap, w, h)
            }.getOrNull()
        }
    }
    var crop by remember(videoPath) { mutableStateOf<FloatArray?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Mist,
        title = { Text("框选背景区域", color = TextMain) },
        text = {
            Column {
                Text(
                    "横屏视频铺满竖屏会裁掉很多。拖动框选一块区域，只显示框里的画面。",
                    color = TextDim,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.height(10.dp))
                val data = frame
                if (data == null) {
                    Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                        Text("正在读取视频首帧…", color = TextDim, fontSize = 12.sp)
                    }
                } else {
                    CropCanvas(
                        bitmap = data.first,
                        videoWidth = data.second,
                        videoHeight = data.third,
                        screenAspect = screenAspect,
                        initial = initial,
                        onCropChange = { l, t, w, h -> crop = floatArrayOf(l, t, w, h) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = frame != null,
                onClick = {
                    val data = frame ?: return@TextButton
                    val result = crop ?: defaultCrop(data.second, data.third, screenAspect)
                    onConfirm(result[0], result[1], result[2], result[3])
                    onDismiss()
                },
            ) { Text("用这块区域", color = Cyan) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

private fun defaultCrop(videoWidth: Int, videoHeight: Int, screenAspect: Float): FloatArray {
    val width = (screenAspect * videoHeight / videoWidth).coerceIn(0.12f, 1f)
    val height = (width * videoWidth / (screenAspect * videoHeight)).coerceIn(0.12f, 1f)
    return floatArrayOf((1f - width) / 2f, (1f - height) / 2f, width, height)
}

@Composable
private fun CropCanvas(
    bitmap: Bitmap,
    videoWidth: Int,
    videoHeight: Int,
    screenAspect: Float,
    initial: List<Float>?,
    onCropChange: (Float, Float, Float, Float) -> Unit,
) {
    val minW = 0.12f
    fun heightFor(width: Float): Float =
        (width * videoWidth / (screenAspect * videoHeight)).coerceIn(minW, 1f)

    val start = remember(bitmap) {
        val fromSettings = initial?.takeIf { it.size == 4 }
        if (fromSettings != null) {
            floatArrayOf(fromSettings[0], fromSettings[1], fromSettings[2], fromSettings[3])
        } else {
            defaultCrop(videoWidth, videoHeight, screenAspect)
        }
    }
    var cropW by remember(bitmap) { mutableFloatStateOf(start[2].coerceIn(minW, 1f)) }
    var cropH by remember(bitmap) { mutableFloatStateOf(start[3].coerceIn(minW, 1f)) }
    var cropL by remember(bitmap) { mutableFloatStateOf(start[0]) }
    var cropT by remember(bitmap) { mutableFloatStateOf(start[1]) }

    fun clamp() {
        cropW = cropW.coerceIn(minW, 1f)
        cropH = heightFor(cropW).coerceIn(minW, 1f)
        cropL = cropL.coerceIn(0f, (1f - cropW).coerceAtLeast(0f))
        cropT = cropT.coerceIn(0f, (1f - cropH).coerceAtLeast(0f))
    }

    fun push() {
        clamp()
        onCropChange(cropL, cropT, cropW, cropH)
    }

    fun zoom(factor: Float) {
        val centerX = cropL + cropW / 2f
        val centerY = cropT + cropH / 2f
        cropW = (cropW * factor).coerceIn(minW, 1f)
        cropH = heightFor(cropW)
        cropL = centerX - cropW / 2f
        cropT = centerY - cropH / 2f
        push()
    }

    clamp()

    Column {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(360.dp)
                .background(Color.Black),
        ) {
            val boxW = constraints.maxWidth.toFloat()
            val boxH = constraints.maxHeight.toFloat()
            val scale = min(boxW / videoWidth, boxH / videoHeight)
            val dispW = videoWidth * scale
            val dispH = videoHeight * scale
            val offsetX = (boxW - dispW) / 2f
            val offsetY = (boxH - dispH) / 2f

            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().height(360.dp),
            )

            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(360.dp)
                    .pointerInput(bitmap) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            cropL += drag.x / dispW
                            cropT += drag.y / dispH
                            clamp()
                            onCropChange(cropL, cropT, cropW, cropH)
                        }
                    },
            ) {
                val left = offsetX + cropL * dispW
                val top = offsetY + cropT * dispH
                val width = cropW * dispW
                val height = cropH * dispH
                val scrim = Color.Black.copy(alpha = 0.55f)

                drawRect(scrim, Offset(0f, 0f), Size(size.width, top))
                drawRect(scrim, Offset(0f, top + height), Size(size.width, (size.height - top - height).coerceAtLeast(0f)))
                drawRect(scrim, Offset(0f, top), Size(left, height))
                drawRect(scrim, Offset(left + width, top), Size((size.width - left - width).coerceAtLeast(0f), height))

                drawRect(
                    color = Cyan,
                    topLeft = Offset(left, top),
                    size = Size(width, height),
                    style = Stroke(width = 6f),
                )
                listOf(1f / 3f, 2f / 3f).forEach { fraction ->
                    drawLine(
                        color = Color.White.copy(alpha = 0.25f),
                        start = Offset(left + width * fraction, top),
                        end = Offset(left + width * fraction, top + height),
                        strokeWidth = 2f,
                    )
                    drawLine(
                        color = Color.White.copy(alpha = 0.25f),
                        start = Offset(left, top + height * fraction),
                        end = Offset(left + width, top + height * fraction),
                        strokeWidth = 2f,
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            TextButton(onClick = { zoom(1.1f) }) { Text("缩小框", color = Cyan, fontSize = 11.sp) }
            TextButton(onClick = { zoom(0.9f) }) { Text("放大框", color = Cyan, fontSize = 11.sp) }
            TextButton(onClick = {
                cropL = (1f - cropW) / 2f
                cropT = (1f - cropH) / 2f
                push()
            }) { Text("居中", color = TextDim, fontSize = 11.sp) }
        }
    }
}
