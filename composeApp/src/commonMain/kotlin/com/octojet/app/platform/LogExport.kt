package com.octojet.app.platform

/** 把 octojet.log 导出到系统「下载」目录，返回最终路径（失败返回 null） */
expect fun exportLogToDownloads(): String?
