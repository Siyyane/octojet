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
 *
 * 落地目录放在应用自己的外部私有目录（`files/Download/sysdl/`），不直接写公共
 * Download：公共目录里上一次留下的同名文件会让入队立刻返回
 * ERROR_FILE_ALREADY_EXISTS，而走私有目录能直接按 File 读，不依赖 contentResolver
 * 的分区存储授权（真实机型上 `getUriForDownloadedFile` 经常给 null）。
 * 校验通过后再由 publishDownloadedFile 发布到 Download/OctoJet。
 */
private fun dm(): DownloadManager =
    AppContextHolder.appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

/** 系统下载器的落地目录 */
private fun sysDir(): File {
    val ctx = AppContextHolder.appContext
    val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: ctx.filesDir, "sysdl")
    if (!dir.exists()) dir.mkdirs()
    return dir
}

/** ROM（ColorOS / MIUI 等）下载中给目标文件加的临时后缀 */
private val TEMP_SUFFIXES = listOf(".oplusdownload", ".part", ".tmp", ".download", ".crdownload")

actual fun systemDownloadAvailable(): Boolean = runCatching {
    dm() != null
}.getOrDefault(false)

actual fun enqueueSystemDownload(url: String, filename: String, mime: String): Long = runCatching {
    val req = DownloadManager.Request(Uri.parse(url)).apply {
        setTitle(filename)
        setDescription("OctoJet 下载")
        setMimeType(if (mime.isBlank()) "application/octet-stream" else mime)
        // 落到应用外部私有目录下的 sysdl/；系统自己处理，不需要存储权限
        setDestinationInExternalFilesDir(
            AppContextHolder.appContext,
            Environment.DIRECTORY_DOWNLOADS,
            "sysdl/$filename",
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
        val reported = long(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR).coerceAtLeast(0L)
        val path = resolveLocalPath(id, str(DownloadManager.COLUMN_LOCAL_URI), str(DownloadManager.COLUMN_TITLE))

        // 进度兜底：ColorOS 这类定制 ROM 的 BYTES_DOWNLOADED_SO_FAR 会长时间停在 0
        // 或干脆不更新，只看它就会把「正在写盘」误判成「停滞」。文件实际大小是硬证据。
        val onDisk = if (path.isNotBlank()) File(path).length() else 0L

        SystemDownload(
            status = status,
            received = maxOf(reported, onDisk),
            total = long(DownloadManager.COLUMN_TOTAL_SIZE_BYTES).coerceAtLeast(0L),
            localUri = str(DownloadManager.COLUMN_LOCAL_URI),
            reason = if (status == DownloadManager.STATUS_FAILED) reasonText(reasonCode) else "",
            localPath = path,
        )
    }
}.getOrNull()

/**
 * 找到系统真正写着的那个文件。
 *
 * 下载中 ROM 常把内容先写进 `<目标>.oplusdownload` 之类的临时名，完成才改名回去，
 * 所以登记的路径可能不存在，得按后缀和前缀补齐。
 */
private fun resolveLocalPath(id: Long, localUri: String, title: String): String {
    val registered = localUri.removePrefix("file://")
    if (registered.isNotBlank() && File(registered).isFile) return registered

    if (registered.isNotBlank()) {
        for (suffix in TEMP_SUFFIXES) {
            val f = File(registered + suffix)
            if (f.isFile) return f.absolutePath
        }
        val named = File(registered)
        named.parentFile?.listFiles()?.firstOrNull { it.name.startsWith(named.name) }
            ?.let { return it.absolutePath }
    }

    // 还没登记路径（入队初期）：按标题在 sysdl 里找，完成/临时名都认
    if (title.isNotBlank()) {
        val exact = File(sysDir(), title)
        if (exact.isFile) return exact.absolutePath
        for (suffix in TEMP_SUFFIXES) {
            val f = File(sysDir(), title + suffix)
            if (f.isFile) return f.absolutePath
        }
        sysDir().listFiles()?.firstOrNull { it.name.startsWith(title) }?.let { return it.absolutePath }
    }

    // 已经下载完但只给了 content:// 的情况，交给 getUriForDownloadedFile 的去向
    runCatching { dm().getUriForDownloadedFile(id) }.getOrNull()?.let { uri ->
        if (uri.scheme == "file") return uri.path ?: ""
    }
    return registered
}

actual fun findActiveSystemDownload(filename: String): Long = runCatching {
    dm().query(DownloadManager.Query())?.use { c ->
        if (!c.moveToFirst()) return@use -1L
        val idCol = c.getColumnIndex(DownloadManager.COLUMN_ID)
        val statusCol = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
        val titleCol = c.getColumnIndex(DownloadManager.COLUMN_TITLE)
        while (c.moveToNext()) {
            val status = if (statusCol >= 0) c.getInt(statusCol) else -1
            if (status != DownloadManager.STATUS_PENDING &&
                status != DownloadManager.STATUS_RUNNING &&
                status != DownloadManager.STATUS_PAUSED
            ) continue
            val title = if (titleCol >= 0) c.getString(titleCol) ?: "" else ""
            if (title != filename) continue
            val id = if (idCol >= 0) c.getLong(idCol) else -1L
            if (id > 0) return@use id
        }
        -1L
    } ?: -1L
}.getOrDefault(-1L)

actual fun removeFinishedSystemDownload(filename: String) {
    runCatching {
        val ids = mutableListOf<Long>()
        dm().query(DownloadManager.Query())?.use { c ->
            if (!c.moveToFirst()) return@use
            val idCol = c.getColumnIndex(DownloadManager.COLUMN_ID)
            val statusCol = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
            val titleCol = c.getColumnIndex(DownloadManager.COLUMN_TITLE)
            while (c.moveToNext()) {
                val status = if (statusCol >= 0) c.getInt(statusCol) else -1
                if (status != DownloadManager.STATUS_SUCCESSFUL &&
                    status != DownloadManager.STATUS_FAILED
                ) continue
                val title = if (titleCol >= 0) c.getString(titleCol) ?: "" else ""
                if (title != filename) continue
                if (idCol >= 0) ids += c.getLong(idCol)
            }
        }
        ids.forEach { runCatching { dm().remove(it) } }
    }
    // 系统任务清掉了，磁盘上若还留着同名残留也一并清掉，否则新任务写同名目的地会失败
    runCatching {
        val target = File(sysDir(), filename)
        if (target.isFile) target.delete()
        for (suffix in TEMP_SUFFIXES) {
            val f = File(sysDir(), filename + suffix)
            if (f.isFile) f.delete()
        }
    }
}

actual fun systemDownloadBytes(id: Long): Long = runCatching {
    val st = querySystemDownload(id) ?: return 0L
    st.received
}.getOrDefault(0L)

/**
 * 认领 sysdl 里已经下完的同名文件。
 *
 * 只认正式文件名：ROM 下载中用的是 `.oplusdownload` 这类临时名，完成才改名，
 * 所以正式名存在基本就等于下完了。再拿字节数兜一层，避免 0 字节残件被当成成品。
 */
actual fun takeExistingSystemDownloadFile(filename: String): String = runCatching {
    val f = File(sysDir(), filename)
    if (f.isFile && f.length() > 0L) f.absolutePath else ""
}.getOrDefault("")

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
    val dest = File(destPath)
    dest.parentFile?.mkdirs()

    // ① 首选：直接按文件路径复制（私有外部目录，不需要任何授权）
    val st = querySystemDownload(id)
    val direct = st?.localPath.orEmpty()
    if (direct.isNotBlank() && File(direct).isFile) {
        File(direct).inputStream().use { input ->
            dest.outputStream().use { out -> input.copyTo(out, 256 * 1024) }
        }
        if (dest.length() > 0) return true
    }

    // ② 退回系统给的 content:// 句柄
    val uri: Uri = dm().getUriForDownloadedFile(id) ?: return false
    ctx.contentResolver.openInputStream(uri)?.use { input ->
        dest.outputStream().use { out -> input.copyTo(out, 256 * 1024) }
    } ?: return false
    dest.length() > 0
}.getOrDefault(false)

actual fun removeSystemDownload(id: Long) {
    runCatching { dm().remove(id) }
}
