package com.pocket.ledger.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.pocket.ledger.data.AppSettings
import com.pocket.ledger.ui.theme.Ink
import java.io.File

/**
 * 全屏背景：默认是一层深夜紫渐变 + 两团柔光；
 * 用户设了壁纸就铺壁纸，并按设置压暗 / 模糊。
 */
@Composable
fun AppBackground(settings: AppSettings) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Ink, Color(0xFF151027), Ink))),
    ) {
        val videoFile = settings.videoPath?.let { File(it) }?.takeIf { it.exists() }
        when {
            // 简洁模式：纯色深底，省电、字最清楚
            settings.simpleMode -> {
                Box(Modifier.fillMaxSize().background(Color(0xFF111019)))
            }

            // 动态视频背景（按裁剪框铺满）
            videoFile != null -> {
                VideoBackground(
                    path = videoFile.absolutePath,
                    cropL = settings.videoCropL,
                    cropT = settings.videoCropT,
                    cropW = settings.videoCropW,
                    cropH = settings.videoCropH,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = settings.backgroundDim.coerceIn(0f, 0.85f))))
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.42f),
                                0.42f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.32f),
                            ),
                        ),
                )
            }

            else -> {
                val path = settings.backgroundPath
                val file = path?.let { File(it) }
                if (file != null && file.exists()) {
                    AsyncImage(
                        model = file,
                        contentDescription = "背景图",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (settings.blurBackground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    Modifier.blur(16.dp)
                                } else {
                                    Modifier
                                },
                            ),
                    )
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = settings.backgroundDim.coerceIn(0f, 0.85f))))
                    // 顶部再压一层，保证状态栏和标题可读
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.42f),
                                    0.42f to Color.Transparent,
                                    1f to Color.Black.copy(alpha = 0.32f),
                                ),
                            ),
                    )
                } else {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(Color(0xFF2D6B8A).copy(alpha = 0.34f), Color.Transparent),
                                    radius = 900f,
                                ),
                            ),
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(Color(0xFF8A2D6B).copy(alpha = 0.26f), Color.Transparent),
                                    radius = 1100f,
                                ),
                            ),
                    )
                }
            }
        }
    }
}
