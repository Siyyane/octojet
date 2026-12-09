package com.octojet.app.platform

import java.io.File

actual fun exportLogToDownloads(): String? = runCatching {
    val home = System.getProperty("user.home")
    val src = listOf(File(home, "octojet.log")).firstOrNull { it.exists() } ?: return null
    val dir = File(home, "Downloads").apply { if (!exists()) mkdirs() }
    val out = File(dir, "octojet-${System.currentTimeMillis()}.log")
    out.writeBytes(src.readBytes())
    out.absolutePath
}.getOrNull()
