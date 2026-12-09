package com.octojet.app.platform

import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

actual fun exportLogToDownloads(): String? = runCatching {
    val ctx = AppContextHolder.appContext
    // 优先外部应用目录里的日志（用户可见那份）
    val src = listOfNotNull(
        ctx.getExternalFilesDir(null)?.let { File(it, "octojet.log") },
        File(ctx.filesDir, "octojet.log"),
    ).firstOrNull { it.exists() && it.length() > 0 } ?: return null

    val bytes = src.readBytes()
    val name = "octojet-${System.currentTimeMillis()}.log"

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        resolver.openOutputStream(uri)?.use { it.write(bytes) }
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        "Download/$name"
    } else {
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!dir.exists()) dir.mkdirs()
        val out = File(dir, name)
        out.writeBytes(bytes)
        out.absolutePath
    }
}.getOrNull()
