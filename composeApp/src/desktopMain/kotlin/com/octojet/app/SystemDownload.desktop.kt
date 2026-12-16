package com.octojet.app.platform

/** 该平台没有 DownloadManager，统一走内置下载引擎 */
actual fun systemDownloadAvailable(): Boolean = false
actual fun enqueueSystemDownload(url: String, filename: String, mime: String): Long = -1L
actual fun querySystemDownload(id: Long): SystemDownload? = null
actual fun findActiveSystemDownload(filename: String): Long = -1L
actual fun removeFinishedSystemDownload(filename: String) = Unit
actual fun systemDownloadBytes(id: Long): Long = 0L
actual fun takeExistingSystemDownloadFile(filename: String): String = ""
actual fun copySystemDownloadTo(id: Long, destPath: String): Boolean = false
actual fun removeSystemDownload(id: Long) = Unit
