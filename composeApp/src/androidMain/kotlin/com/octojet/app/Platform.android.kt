package com.octojet.app.platform

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import com.russhwolf.settings.Settings
import com.russhwolf.settings.SharedPreferencesSettings
import java.io.File
import java.io.RandomAccessFile

object AppContextHolder {
    lateinit var appContext: Context
}

/** 当前 Activity，用于控制状态栏/导航栏图标明暗 */
object ActivityHolder {
    var activity: android.app.Activity? = null
}

actual fun setSystemBarsAppearance(dark: Boolean) {
    val activity = ActivityHolder.activity ?: return
    runCatching {
        val controller = androidx.core.view.WindowCompat.getInsetsController(
            activity.window,
            activity.window.decorView,
        )
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }
}

actual fun setStatusBarHidden(hidden: Boolean) {
    val activity = ActivityHolder.activity ?: return
    activity.runOnUiThread {
        runCatching {
            val controller = androidx.core.view.WindowCompat.getInsetsController(
                activity.window,
                activity.window.decorView,
            )
            controller.systemBarsBehavior =
                androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (hidden) controller.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
            else controller.show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        }
    }
}

actual fun createPlatformSettings(): Settings = SharedPreferencesSettings(
    AppContextHolder.appContext.getSharedPreferences("octojet_prefs", Context.MODE_PRIVATE)
)

actual fun currentTimeMillis(): Long = System.currentTimeMillis()

actual fun openUrl(url: String) {
    val ctx = AppContextHolder.appContext
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { ctx.startActivity(intent) }
}

actual fun copyToClipboard(text: String) {
    val ctx = AppContextHolder.appContext
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("octojet", text))
}

actual fun readClipboard(): String? {
    val ctx = AppContextHolder.appContext
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    return cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()
}

actual fun appVersionName(): String = runCatching {
    AppContextHolder.appContext.packageManager
        .getPackageInfo(AppContextHolder.appContext.packageName, 0).versionName
}.getOrElse { "1.0" }

actual fun downloadDirFor(): String {
    // 下载先写应用私有 staging；成功后再通过 MediaStore 发布到公开 Download/OctoJet。
    val ctx = AppContextHolder.appContext
    val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: File(ctx.filesDir, "downloads"), "staging")
    if (!dir.exists()) dir.mkdirs()
    return dir.absolutePath
}

actual fun publicDownloadDirLabel(): String = "/storage/emulated/0/Download/OctoJet/downloads"

actual fun publishDownloadedFile(tempPath: String, displayName: String): String? = runCatching {
    val ctx = AppContextHolder.appContext
    val source = File(tempPath)
    if (!source.isFile) return null
    val resolver = ctx.contentResolver
    if (android.os.Build.VERSION.SDK_INT < 29) {
        val publicDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "OctoJet/downloads")
        if (!publicDir.exists() && !publicDir.mkdirs()) throw IllegalStateException("无法创建 Download/OctoJet/downloads")
        val target = File(publicDir, displayName)
        source.copyTo(target, overwrite = true)
        android.media.MediaScannerConnection.scanFile(ctx, arrayOf(target.absolutePath), arrayOf(mimeTypeFor(displayName)), null)
        return target.absolutePath
    }
    val collection = android.provider.MediaStore.Downloads.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
    val values = android.content.ContentValues().apply {
        put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, displayName)
        put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mimeTypeFor(displayName))
        put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/OctoJet/downloads")
        put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = resolver.insert(collection, values) ?: return null
    try {
        resolver.openOutputStream(uri, "w")?.use { output -> source.inputStream().use { it.copyTo(output) } }
            ?: throw IllegalStateException("无法创建下载文件")
        val ready = android.content.ContentValues().apply { put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0) }
        resolver.update(uri, ready, null, null)
        uri.toString()
    } catch (e: Exception) {
        runCatching { resolver.delete(uri, null, null) }
        throw e
    }
}.onFailure { logToFile("[publish] failed: ${it.message}") }.getOrNull()

private fun mimeTypeFor(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "apk" -> "application/vnd.android.package-archive"
    "zip" -> "application/zip"
    "tar" -> "application/x-tar"
    "gz" -> "application/gzip"
    else -> "application/octet-stream"
}

actual fun createDownloadEngine(downloadDir: String, threads: () -> Int): DownloadEngine =
    KtorDownloadEngine(downloadDir, threads)

actual class DownloadFileSink actual constructor(path: String, append: Boolean) {
    private val file = File(path)
    private val raf = RandomAccessFile(file, "rw").apply {
        if (append) seek(length()) else setLength(0)
    }
    actual fun write(bytes: ByteArray) { raf.write(bytes) }
    actual fun write(bytes: ByteArray, length: Int) { raf.write(bytes, 0, length) }
    actual fun writeAt(offset: Long, bytes: ByteArray) {
        raf.seek(offset)
        raf.write(bytes)
    }
    actual fun writeAt(offset: Long, bytes: ByteArray, length: Int) {
        raf.seek(offset)
        raf.write(bytes, 0, length)
    }
    actual fun setLength(size: Long) { raf.setLength(size) }
    actual fun flush() { raf.fd.sync() }
    actual fun close() { raf.close() }
}

actual fun joinPath(dir: String, name: String): String = File(dir, name).absolutePath
actual fun deleteFile(path: String) {
    runCatching {
        if (path.startsWith("content://")) {
            AppContextHolder.appContext.contentResolver.delete(Uri.parse(path), null, null)
        } else {
            File(path).delete()
        }
    }
}

/**
 * 日志目录：`Download/OctoJet/logs/`。
 *
 * 和下载件（`Download/OctoJet/downloads/`）同级但分开：清理下载不会连带删掉日志，
 * 用户想反馈问题时又能在文件管理器里直接找到、直接发出去。
 *
 * 29+ 的公开目录要走 MediaStore，日志是应用自己写的纯文本，用「应用专属外部目录下的
 * 同名可见目录」避免每次写一行都要过一遍 ContentResolver；同时在真正公开的日志目录里
 * 留一份软链式发布（见 [publishLogToPublic]），保证文件管理器能看到。
 */
private fun logDir(): File? = runCatching {
    val ctx = AppContextHolder.appContext
    val base = File(ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: ctx.filesDir, "OctoJet/logs")
    if (!base.exists()) base.mkdirs()
    if (base.canWrite()) base else null
}.getOrNull()

/** 把私有日志镜像到公开的 Download/OctoJet/logs，返回公开路径 */
actual fun publishLogToPublic(): String? = runCatching {
    val src = logDir()?.let { File(it, "octojet.log") } ?: return null
    if (!src.exists() || src.length() <= 0) return null
    val bytes = src.readBytes()
    val ctx = AppContextHolder.appContext
    if (android.os.Build.VERSION.SDK_INT >= 29) {
        val collection = android.provider.MediaStore.Downloads.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "octojet.log")
            // 别报 text/plain：系统会按 MIME 补 .txt，用户拿到的就是 octojet.log.txt
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, LogMime.of())
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/OctoJet/logs")
            put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = ctx.contentResolver
        // 同名文件先删再写，避免每次积一堆副本
        runCatching {
            resolver.delete(
                collection,
                "${android.provider.MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${android.provider.MediaStore.MediaColumns.RELATIVE_PATH}=?",
                arrayOf("octojet.log", "Download/OctoJet/logs/"),
            )
        }
        val uri = resolver.insert(collection, values) ?: return null
        resolver.openOutputStream(uri, "w")?.use { it.write(bytes) }
        values.clear()
        values.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        "/storage/emulated/0/Download/OctoJet/logs/octojet.log"
    } else {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "OctoJet/logs")
        if (!dir.exists() && !dir.mkdirs()) return null
        val target = File(dir, "octojet.log")
        target.writeBytes(bytes)
        target.absolutePath
    }
}.getOrNull()

/**
 * 老版本把日志写在 `files/octojet.log`；升级后追加到新目录并删掉旧的，
 * 免得同一个 App 出现两份日志、还占着空间。
 */
actual fun migrateLegacyLog() {
    runCatching {
        val ctx = AppContextHolder.appContext
        val legacy = listOfNotNull(
            ctx.getExternalFilesDir(null)?.let { File(it, "octojet.log") },
            File(ctx.filesDir, "octojet.log"),
        )
        val target = logDir()?.let { File(it, "octojet.log") } ?: return@runCatching
        legacy.forEach { old ->
            if (old.exists() && old.length() > 0 && old.absolutePath != target.absolutePath) {
                runCatching { target.appendBytes(old.readBytes()) }
                runCatching { old.delete() }
            }
        }
    }
}

actual fun logFileSize(): Long = runCatching {
    listOfNotNull(logDir()?.let { File(it, "octojet.log") }, File(AppContextHolder.appContext.filesDir, "logs/octojet.log"))
        .firstOrNull { it.exists() }
        ?.length() ?: 0L
}.getOrDefault(0L)

/** 每天打一条日期分隔线：只有当天第一次写日志、或文件被轮转后才补 */
private var lastDateHeader: String = ""

private fun dateHeader(now: java.util.Date): String =
    java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", java.util.Locale.US).format(now)

private fun clockOf(now: java.util.Date): String =
    java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US).format(now)

/** 距上次同步公开副本的时间，避免每行日志都走一次 MediaStore */
private var lastPublishAt: Long = 0L

actual fun logToFile(message: String) {
    runCatching {
        val ctx = AppContextHolder.appContext
        val now = java.util.Date()
        val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(now)

        val (level, text) = LogFormat.body(message)
        val line = "${clockOf(now)} ${level.mark} $text"

        // 主路径：应用外部目录下 OctoJet/logs/octojet.log
        logDir()?.let { dir ->
            val f = File(dir, "octojet.log")
            val rotated = f.length() > 240 * 1024
            if (rotated) f.delete()
            val needHeader = rotated || day != lastDateHeader || !f.exists() || f.length() == 0L
            if (needHeader) {
                lastDateHeader = day
                f.appendText("\n===== ${dateHeader(now)} =====\n")
            }
            f.appendText(line + "\n")
        }
        // 兜底：应用内部私有目录，主路径不可写时也不丢日志
        runCatching {
            val internal = File(ctx.filesDir, "logs").apply { if (!exists()) mkdirs() }
            val f = File(internal, "octojet.log")
            if (f.length() > 240 * 1024) f.delete()
            val needHeader = day != lastDateHeader || !f.exists() || f.length() == 0L
            if (needHeader) f.appendText("\n===== ${dateHeader(now)} =====\n")
            f.appendText(line + "\n")
        }

        // 公开副本原来只在启动时同步一次，用户导出的日志永远缺最近这一段
        // （排查下载卡死时最关键的就是那几行）。这里按 3 秒节流刷新一份，
        // 既能让用户随时拿到最新日志，又不会每行都去敲 MediaStore。
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastPublishAt > 3_000L) {
            lastPublishAt = nowMs
            runCatching { publishLogToPublic() }
        }
    }
}
