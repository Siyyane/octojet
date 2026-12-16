package com.octojet.app.platform

import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

actual fun installOrOpenFile(path: String, isApk: Boolean): Boolean = runCatching {
    val ctx = AppContextHolder.appContext
    val uri: Uri = if (path.startsWith("content://")) {
        Uri.parse(path)
    } else {
        val file = File(path)
        if (!file.exists()) return false
        FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
    }
    val type = if (isApk) "application/vnd.android.package-archive" else (ctx.contentResolver.getType(uri) ?: "*/*")
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, type)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    ctx.startActivity(intent)
    true
}.getOrElse {
    logToFile("[open] ${it::class.simpleName}: ${it.message}")
    false
}

/** 是否已允许安装未知来源应用（Android 8+ 需要单独授权） */
actual fun hasInstallPermission(): Boolean = runCatching {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
        AppContextHolder.appContext.packageManager.canRequestPackageInstalls()
    } else true
}.getOrDefault(true)

/** 跳到本应用的「安装未知应用」授权页 */
actual fun openInstallPermissionSettings(): Boolean = runCatching {
    val ctx = AppContextHolder.appContext
    val intent = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
        Intent(
            android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${ctx.packageName}"),
        )
    } else {
        Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)
    }
    ctx.startActivity(intent.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
    true
}.getOrElse { false }

/** 读 APK 内的应用包名（用 getPackageArchiveInfo，不受包可见性限制；支持 content://） */
actual fun apkPackageName(path: String): String? = runCatching {
    val ctx = AppContextHolder.appContext
    val file = if (path.startsWith("content://")) {
        val cached = File(ctx.cacheDir, "apkprobe-${path.hashCode()}.apk")
        if (!cached.exists() || cached.length() <= 0L) {
            ctx.contentResolver.openInputStream(Uri.parse(path))?.use { input ->
                cached.outputStream().use { out -> input.copyTo(out) }
            } ?: return@runCatching null
        }
        cached
    } else {
        File(path)
    }
    ctx.packageManager.getPackageArchiveInfo(file.absolutePath, 0)?.packageName
}.getOrNull()

actual fun isPackageInstalled(pkg: String): Boolean = runCatching {
    AppContextHolder.appContext.packageManager.getApplicationInfo(pkg, 0)
    true
}.getOrDefault(false)

/** 打开系统卸载界面（由用户确认，不静默卸载） */
actual fun uninstallPackage(pkg: String): Boolean = runCatching {
    val ctx = AppContextHolder.appContext
    val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    ctx.startActivity(intent)
    true
}.getOrDefault(false)
