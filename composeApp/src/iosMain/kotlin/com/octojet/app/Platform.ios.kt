package com.octojet.app.platform

import com.russhwolf.settings.AppleSettings
import com.russhwolf.settings.Settings
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSURL
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask
import platform.UIKit.UIApplication
import platform.UIKit.UIPasteboard

actual fun createPlatformSettings(): Settings = AppleSettings(NSUserDefaults.standardUserDefaults)

@OptIn(ExperimentalForeignApi::class)
actual fun currentTimeMillis(): Long =
    (NSDate().timeIntervalSince1970 * 1000).toLong()

actual fun openUrl(url: String) {
    val nsUrl = NSURL.URLWithString(url) ?: return
    UIApplication.sharedApplication.openURL(nsUrl)
}

actual fun copyToClipboard(text: String) {
    UIPasteboard.generalPasteboard.string = text
}

actual fun readClipboard(): String? = UIPasteboard.generalPasteboard.string

actual fun appVersionName(): String =
    (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String) ?: "1.0"

actual fun setSystemBarsAppearance(dark: Boolean) = Unit
actual fun setStatusBarHidden(hidden: Boolean) = Unit

actual fun downloadDirFor(): String {
    val docs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
        .firstOrNull() as? String ?: ""
    val dir = docs + "/downloads"
    NSFileManager.defaultManager.createDirectoryAtPath(
        dir, withIntermediateDirectories = true, attributes = null, error = null
    )
    return dir
}

actual fun createDownloadEngine(downloadDir: String, threads: () -> Int): DownloadEngine =
    KtorDownloadEngine(downloadDir, threads)

@OptIn(ExperimentalForeignApi::class)
actual class DownloadFileSink actual constructor(path: String, append: Boolean) {
    private val handle: NSFileHandle

    init {
        val fm = NSFileManager.defaultManager
        if (!append || !fm.fileExistsAtPath(path)) {
            fm.createFileAtPath(path, contents = null, attributes = null)
        }
        handle = NSFileHandle.fileHandleForWritingAtPath(path)!!
        if (append) handle.seekToEndOfFile() else handle.truncateFileAtOffset(0)
    }

    actual fun write(bytes: ByteArray) = write(bytes, bytes.size)

    actual fun write(bytes: ByteArray, length: Int) {
        if (length <= 0) return
        val data = bytes.usePinned { pinned ->
            NSData.dataWithBytes(pinned.addressOf(0), length.toULong())
        }
        handle.writeData(data)
    }

    actual fun writeAt(offset: Long, bytes: ByteArray) = writeAt(offset, bytes, bytes.size)

    actual fun writeAt(offset: Long, bytes: ByteArray, length: Int) {
        handle.seekToFileOffset(offset.toULong())
        write(bytes, length)
    }

    actual fun setLength(size: Long) {
        handle.truncateFileAtOffset(size.toULong())
    }

    actual fun flush() {
        handle.synchronizeFile()
    }

    actual fun close() { handle.closeFile() }
}

actual fun joinPath(dir: String, name: String): String = "$dir/$name"
actual fun deleteFile(path: String) {
    runCatching { NSFileManager.defaultManager.removeItemAtPath(path, error = null) }
}

actual fun copyFileTo(src: String, dest: String): Boolean = runCatching {
    val fm = NSFileManager.defaultManager
    if (!fm.fileExistsAtPath(src)) return false
    if (fm.fileExistsAtPath(dest)) fm.removeItemAtPath(dest, error = null)
    fm.copyItemAtPath(src, toPath = dest, error = null)
}.getOrDefault(false)

actual fun migrateLegacyLog() = Unit

actual fun publishLogToPublic(): String? = null

actual fun logFileSize(): Long = 0L

actual fun logToFile(message: String) {
    runCatching {
        val docs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
            .firstOrNull() as? String ?: ""
        val path = docs + "/octojet.log"
        val fh = NSFileHandle.fileHandleForWritingAtPath(path) ?: NSFileHandle.fileHandleForWritingAtPath(path)
        if (fh != null) {
            fh.seekToEndOfFile()
            // 与 Android / 桌面同一套：可读时间 + 等级 + tag
            val fmt = NSDateFormatter().apply {
                dateFormat = "HH:mm:ss.SSS"
                setTimeZone(NSTimeZone.defaultTimeZone)
            }
            val (level, text) = LogFormat.body(message)
            val line = "${fmt.stringFromDate(NSDate())} ${level.mark} $text\n"
            line.encodeToByteArray().usePinned { pinned ->
                fh.writeData(NSData.dataWithBytes(pinned.addressOf(0), line.length.toULong()))
            }
            fh.closeFile()
        }
    }
}

actual fun listPublicDownloadedFiles(): List<PublicDownloadedFile> = emptyList()

actual fun publicDownloadDirLabel(): String = "App 文稿/downloads"

/** iOS 沙箱里没有公共下载目录，临时文件就是最终文件 */
actual fun publishDownloadedFile(tempPath: String, displayName: String): String? = tempPath

actual fun readTextFile(path: String): String = runCatching {
    NSString.stringWithContentsOfFile(path, encoding = NSUTF8StringEncoding, error = null) ?: ""
}.getOrDefault("")

actual fun writeTextFile(path: String, text: String) {
    runCatching {
        (text as NSString).writeToFile(path, atomically = true, encoding = NSUTF8StringEncoding, error = null)
    }
}

actual fun appendTextFile(path: String, text: String) {
    runCatching {
        val old = readTextFile(path)
        writeTextFile(path, old + text)
    }
}
