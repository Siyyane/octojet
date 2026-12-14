package com.octojet.app.platform

import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.File

/**
 * 日志文件固定为 `.log`。
 *
 * 以前导出走 `MIME_TYPE = text/plain`，系统的下载管理器（以及浏览器/文件管理器再转存时）
 * 会按 MIME 补一个 `.txt`，于是用户手里拿到的是 `octojet.log (12).txt`——
 * 命名字面上叫 log，落地却是 txt，粘到 issue 里也要多解释一句。
 * 现在统一：DISPLAY_NAME 带 `.log`，MIME 也报 `.log` 对应的类型，
 * 系统就没理由再改后缀。
 */
internal object LogMime {
    private val mime: String by lazy {
        // 老系统上 MimeTypeMap 可能不认识 log，兜底用 application/octet-stream（不带扩展名替换）
        MimeTypeMap.getSingleton().getMimeTypeFromExtension("log")?.takeIf { it.isNotBlank() }
            ?: "text/x-log"
    }

    fun of(): String = mime
}

/** 导出到公开目录时的文件名：octojet-20261214-2333.log */
internal fun logExportName(stamp: Long = System.currentTimeMillis()): String {
    val f = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US)
    return "octojet-${f.format(java.util.Date(stamp))}.log"
}

actual fun exportLogToDownloads(): String? = runCatching {
    val ctx = AppContextHolder.appContext
    // 优先外部应用目录里的日志（用户可见那份）
    // 主日志在 Download/OctoJet/.logs（29+ 落在应用外部专属 Download 下），兜底在私有 logs/
    val src = listOfNotNull(
        ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.let { File(it, "OctoJet/logs/octojet.log") },
        File(ctx.filesDir, "logs/octojet.log"),
        ctx.getExternalFilesDir(null)?.let { File(it, "octojet.log") },
        File(ctx.filesDir, "octojet.log"),
    ).firstOrNull { it.exists() && it.length() > 0 } ?: return null

    val bytes = src.readBytes()
    val name = logExportName()

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, LogMime.of())
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/OctoJet/logs")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        try {
            resolver.openOutputStream(uri, "w")?.use { it.write(bytes) }
                ?: throw IllegalStateException("无法写入日志副本")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        "Download/OctoJet/logs/$name"
    } else {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "OctoJet/logs")
        if (!dir.exists()) dir.mkdirs()
        val out = File(dir, name)
        out.writeBytes(bytes)
        out.absolutePath
    }
}.onFailure { logToFile("[log] 导出失败：${it.message}") }.getOrNull()
