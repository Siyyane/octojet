package com.octojet.app.platform

import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

actual fun exportLogToDownloads(): String? = runCatching {
    val docs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
        .firstOrNull() as? String ?: return null
    val src = "$docs/octojet.log"
    if (!NSFileManager.defaultManager.fileExistsAtPath(src)) return null
    src
}.getOrNull()
