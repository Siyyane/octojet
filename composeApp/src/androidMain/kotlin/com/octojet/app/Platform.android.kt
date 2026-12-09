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
    val ctx = AppContextHolder.appContext
    val dir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        ?: File(ctx.filesDir, "downloads")
    if (!dir.exists()) dir.mkdirs()
    return dir.absolutePath
}

actual fun createDownloadEngine(downloadDir: String, threads: () -> Int): DownloadEngine =
    KtorDownloadEngine(downloadDir, threads)

actual class DownloadFileSink actual constructor(path: String, append: Boolean) {
    private val raf = RandomAccessFile(File(path), "rw").apply {
        if (append) seek(length()) else setLength(0)
    }
    actual fun write(bytes: ByteArray) { raf.write(bytes) }
    actual fun writeAt(offset: Long, bytes: ByteArray) {
        raf.seek(offset)
        raf.write(bytes)
    }
    actual fun setLength(size: Long) { raf.setLength(size) }
    actual fun close() { raf.close() }
}

actual fun joinPath(dir: String, name: String): String = File(dir, name).absolutePath
actual fun deleteFile(path: String) { runCatching { File(path).delete() } }

actual fun logFileSize(): Long = runCatching {
    val ctx = AppContextHolder.appContext
    val dir = ctx.getExternalFilesDir(null) ?: ctx.filesDir
    File(dir, "octojet.log").length()
}.getOrDefault(0L)

actual fun logToFile(message: String) {
    runCatching {
        val ctx = AppContextHolder.appContext
        // 主路径：外部应用专属目录（Android/data/<pkg>/files/，文件管理器可访问）
        val dir = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        val f = File(dir, "octojet.log")
        if (f.length() > 240 * 1024) f.delete()
        f.appendText("${System.currentTimeMillis()} $message\n")
        // 内部兜底一份
        runCatching { File(ctx.filesDir, "octojet.log").appendText("${System.currentTimeMillis()} $message\n") }
    }
}
