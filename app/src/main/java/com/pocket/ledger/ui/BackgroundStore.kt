package com.pocket.ledger.ui

import android.content.Context
import android.net.Uri
import java.io.File

/** 把相册里选的图复制到应用私有目录，避免权限过期后读不到 */
object BackgroundStore {

    fun import(context: Context, uri: Uri): String? = runCatching {
        val dir = File(context.filesDir, "background").apply { mkdirs() }
        val dest = File(dir, "bg_${System.currentTimeMillis()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { output -> input.copyTo(output) }
        } ?: return@runCatching null
        if (!dest.exists() || dest.length() == 0L) {
            dest.delete()
            return@runCatching null
        }
        dir.listFiles()?.filter { it != dest }?.forEach { it.delete() }
        dest.absolutePath
    }.getOrNull()

    fun clear(context: Context) {
        runCatching {
            File(context.filesDir, "background").listFiles()?.forEach { it.delete() }
        }
    }

    /** 视频背景：复制到私有目录，限制 200MB，扩展名统一 mp4 */
    fun importVideo(context: Context, uri: Uri): String? = runCatching {
        val dir = File(context.filesDir, "background").apply { mkdirs() }
        val dest = File(dir, "bg_video.mp4")
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { output -> input.copyTo(output) }
        } ?: return@runCatching null
        if (!dest.exists() || dest.length() == 0L) {
            dest.delete()
            return@runCatching null
        }
        if (dest.length() > 200L * 1024 * 1024) {
            dest.delete()
            return@runCatching null
        }
        dest.absolutePath
    }.getOrNull()

    fun clearVideo(context: Context) {
        runCatching { File(context.filesDir, "background/bg_video.mp4").delete() }
    }
}
