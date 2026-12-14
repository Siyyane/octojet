package com.octojet.app.platform

import android.app.DownloadManager
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import java.io.File

/**
 * 用 Android 的 DownloadManager 下载。
 *
 * 它是系统服务，独立进程，自己的 DNS / TLS / 连接池 / 重定向处理，
 * 行为和我们平时用的浏览器一致。应用进程里的网络状态再乱，也不影响它。
 */
private fun dm(): DownloadManager =
    AppContextHolder.appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

actual fun systemDownloadAvailable(): Boolean = runCatching {
    dm() != null
}.getOrDefault(false)

actual fun enqueueSystemDownload(url: String, filename: String, mime: String): Long = runCatching {
    val req = DownloadManager.Request(Uri.parse(url)).apply {
        setTitle(filename)
        setDescription("OctoJet 下载")
        setMimeType(if (mime.isBlank()) "application/octet-stream" else mime)
        // 落到公共下载目录下的应用子目录；DownloadManager 自己处理分区存储，
        // 不需要我们申请存储权限
        setDestinationInExternalPublicDir(
            Environment.DIRECTORY_DOWNLOADS,
            "OctoJet/downloads/$filename",
        )
        // 允许在计费网络与漫游下继续（用户主动点的下载）
        setAllowedOverMetered(true)
        setAllowedOverRoaming(true)
        // 通知栏可见，用户能看到系统自己在下载
        setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
    }
    dm().enqueue(req)
}.getOrDefault(-1L)

actual fun querySystemDownload(id: Long): SystemDownload? = runCatching {
    val cursor: Cursor = dm().query(DownloadManager.Query().setFilterById(id)) ?: return null
    cursor.use { c ->
        if (!c.moveToFirst()) return null
        fun int(col: String) = c.getColumnIndex(col).let { if (it >= 0) c.getInt(it) else -1 }
        fun long(col: String) = c.getColumnIndex(col).let { if (it >= 0) c.getLong(it) else -1L }
        fun str(col: String): String =
            c.getColumnIndex(col).let { if (it >= 0) c.getString(it) ?: "" else "" }

        val status = int(DownloadManager.COLUMN_STATUS)
        val reasonCode = int(DownloadManager.COLUMN_REASON)
        SystemDownload(
            status = status,
            received = long(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR).coerceAtLeast(0L),
            total = long(DownloadManager.COLUMN_TOTAL_SIZE_BYTES).coerceAtLeast(0L),
            localUri = str(DownloadManager.COLUMN_LOCAL_URI),
            reason = if (status == DownloadManager.STATUS_FAILED) reasonText(reasonCode) else "",
        )
    }
}.getOrNull()

/** 失败原因转人话，方便直接展示给用户 */
private fun reasonText(code: Int): String = when (code) {
    DownloadManager.ERROR_CANNOT_RESUME -> "断点无法续传"
    DownloadManager.ERROR_DEVICE_NOT_FOUND -> "存储不可用"
    DownloadManager.ERROR_FILE_ALREADY_EXISTS -> "文件已存在"
    DownloadManager.ERROR_FILE_ERROR -> "文件写入失败"
    DownloadManager.ERROR_HTTP_DATA_ERROR -> "HTTP 数据错误"
    DownloadManager.ERROR_INSUFFICIENT_SPACE -> "存储空间不足"
    DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "重定向次数过多"
    DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> "未处理的 HTTP 状态码"
    DownloadManager.ERROR_UNKNOWN -> "未知错误"
    else -> "错误码 $code"
}

actual fun copySystemDownloadTo(id: Long, destPath: String): Boolean = runCatching {
    val ctx = AppContextHolder.appContext
    val uri: Uri = dm().getUriForDownloadedFile(id) ?: return false
    val dest = File(destPath)
    dest.parentFile?.mkdirs()
    ctx.contentResolver.openInputStream(uri)?.use { input ->
        dest.outputStream().use { out -> input.copyTo(out, 256 * 1024) }
    } ?: return false
    dest.length() > 0
}.getOrDefault(false)

actual fun removeSystemDownload(id: Long) {
    runCatching { dm().remove(id) }
}
