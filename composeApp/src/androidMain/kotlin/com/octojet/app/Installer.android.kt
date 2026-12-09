package com.octojet.app.platform

import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

actual fun installOrOpenFile(path: String, isApk: Boolean): Boolean = runCatching {
    val ctx = AppContextHolder.appContext
    val file = File(path)
    if (!file.exists()) return false

    if (isApk) {
        val uri: Uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(intent)
    } else {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, ctx.contentResolver.getType(uri) ?: "*/*")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(intent)
    }
    true
}.getOrElse { false }
