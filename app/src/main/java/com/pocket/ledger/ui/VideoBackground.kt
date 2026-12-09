package com.pocket.ledger.ui

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/**
 * 全屏视频背景：静音循环，按用户框选的区域裁剪铺满。
 * 前后台自动暂停/恢复；TextureView 用 Matrix 做裁剪，不需要转码。
 */
@Composable
fun VideoBackground(
    path: String,
    cropL: Float,
    cropT: Float,
    cropW: Float,
    cropH: Float,
    modifier: Modifier = Modifier,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var textureView by remember { mutableStateOf<TextureView?>(null) }
    var player by remember(path) { mutableStateOf<MediaPlayer?>(null) }
    var videoWidth by remember(path) { mutableIntStateOf(0) }
    var videoHeight by remember(path) { mutableIntStateOf(0) }

    fun applyCrop(tv: TextureView) {
        if (videoWidth <= 0 || videoHeight <= 0 || tv.width <= 0 || tv.height <= 0) return
        val cw = (cropW.coerceIn(0.05f, 1f) * videoWidth).coerceAtLeast(1f)
        val ch = (cropH.coerceIn(0.05f, 1f) * videoHeight).coerceAtLeast(1f)
        val scale = maxOf(tv.width / cw, tv.height / ch)
        val matrix = Matrix()
        matrix.setScale(scale, scale)
        matrix.postTranslate(-cropL * videoWidth * scale, -cropT * videoHeight * scale)
        tv.setTransform(matrix)
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            TextureView(context).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                        runCatching {
                            player?.release()
                            val mp = MediaPlayer()
                            mp.setDataSource(path)
                            mp.setSurface(Surface(surface))
                            mp.isLooping = true
                            mp.setVolume(0f, 0f)
                            mp.setOnPreparedListener { prepared ->
                                videoWidth = prepared.videoWidth
                                videoHeight = prepared.videoHeight
                                prepared.start()
                                applyCrop(this@apply)
                            }
                            mp.prepareAsync()
                            player = mp
                        }.onFailure {
                            player?.release()
                            player = null
                        }
                    }

                    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                        applyCrop(this@apply)
                    }

                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        player?.release()
                        player = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                }
                textureView = this
            }
        },
        onRelease = {
            player?.release()
            player = null
        },
    )

    // 裁剪框变化时立刻重算
    LaunchedEffect(cropL, cropT, cropW, cropH) {
        textureView?.let { applyCrop(it) }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> player?.let {
                    runCatching { if (!it.isPlaying) it.start() }
                }

                Lifecycle.Event.ON_STOP -> player?.let {
                    runCatching { if (it.isPlaying) it.pause() }
                }

                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}
