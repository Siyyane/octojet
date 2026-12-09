package com.octojet.app.platform

/** 追加一行日志到应用目录的 octojet.log */
expect fun logToFile(message: String)

/** 当前日志文件大小（字节），读不到返回 0 */
expect fun logFileSize(): Long

/** 记录异常堆栈 */
fun logException(tag: String, throwable: Throwable) {
    logToFile("[$tag] ${throwable.javaClass.name}: ${throwable.message}")
    throwable.stackTrace.take(30).forEach { logToFile("    at $it") }
}
