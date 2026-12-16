package com.octojet.app.platform

import com.russhwolf.settings.PreferencesSettings
import com.russhwolf.settings.Settings
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.io.File
import java.io.RandomAccessFile
import java.net.URI
import java.util.prefs.Preferences

actual fun createPlatformSettings(): Settings = PreferencesSettings(Preferences.userRoot().node("octojet"))

actual fun currentTimeMillis(): Long = System.currentTimeMillis()

actual fun openUrl(url: String) {
    runCatching { Desktop.getDesktop().browse(URI(url)) }
}

actual fun copyToClipboard(text: String) {
    Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
}

actual fun readClipboard(): String? = runCatching {
    Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as? String
}.getOrNull()

actual fun appVersionName(): String = "1.0"

actual fun setSystemBarsAppearance(dark: Boolean) = Unit
actual fun setStatusBarHidden(hidden: Boolean) = Unit

actual fun downloadDirFor(): String {
    val dir = File(System.getProperty("user.home"), "Downloads")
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
actual fun deleteFile(path: String) { runCatching { File(path).delete() } }

actual fun copyFileTo(src: String, dest: String): Boolean = runCatching {
    val s = File(src)
    if (!s.isFile) return false
    val d = File(dest)
    d.parentFile?.mkdirs()
    s.copyTo(d, overwrite = true)
    d.length() > 0
}.getOrDefault(false)

actual fun migrateLegacyLog() = Unit

actual fun publishLogToPublic(): String? = runCatching {
    val src = File(System.getProperty("user.home"), "octojet.log")
    if (!src.exists()) return null
    val dir = File(System.getProperty("user.home"), "Download/OctoJet/logs").apply { mkdirs() }
    val target = File(dir, "octojet.log")
    src.copyTo(target, overwrite = true)
    target.absolutePath
}.getOrNull()

actual fun logFileSize(): Long = runCatching {
    File(System.getProperty("user.home"), "octojet.log").length()
}.getOrDefault(0L)

private var lastDateHeader: String = ""

actual fun logToFile(message: String) {
    runCatching {
        val f = File(System.getProperty("user.home"), "octojet.log")
        val now = java.util.Date()
        val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(now)
        val (level, text) = LogFormat.body(message)
        val rotated = f.length() > 240 * 1024
        if (rotated) f.delete()
        if (rotated || day != lastDateHeader || !f.exists() || f.length() == 0L) {
            lastDateHeader = day
            f.appendText("\n===== ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", java.util.Locale.US).format(now)} =====\n")
        }
        val clock = java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US).format(now)
        f.appendText("$clock ${level.mark} $text\n")
    }
}

actual fun listPublicDownloadedFiles(): List<PublicDownloadedFile> = runCatching {
    val dir = File(System.getProperty("user.home"), "Downloads")
    dir.listFiles()?.filter { it.isFile }?.map {
        PublicDownloadedFile(it.name, it.length(), it.absolutePath, it.lastModified())
    }?.sortedByDescending { it.modifiedAt } ?: emptyList()
}.getOrDefault(emptyList())

actual fun publicDownloadDirLabel(): String =
    File(System.getProperty("user.home"), "Downloads").absolutePath

/** 桌面端没有 MediaStore：下载目录本身就是最终目录，不需要搬运 */
actual fun publishDownloadedFile(tempPath: String, displayName: String): String? {
    val dir = File(System.getProperty("user.home"), "Downloads")
    if (!dir.exists()) dir.mkdirs()
    val source = File(tempPath)
    val target = File(dir, displayName)
    if (source.absoluteFile == target.absoluteFile) return target.absolutePath
    return runCatching {
        source.copyTo(target, overwrite = true)
        target.absolutePath
    }.getOrNull()
}

actual fun readTextFile(path: String): String = runCatching {
    val f = File(path)
    if (f.isFile) f.readText() else ""
}.getOrDefault("")

actual fun writeTextFile(path: String, text: String) {
    runCatching {
        val f = File(path)
        f.parentFile?.mkdirs()
        f.writeText(text)
    }
}

actual fun appendTextFile(path: String, text: String) {
    runCatching {
        val f = File(path)
        f.parentFile?.mkdirs()
        f.appendText(text)
    }
}
