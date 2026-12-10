package com.octojet.app.platform

/**
 * 把下完的临时文件发布到系统下载目录（Android 上落到 Download/OctoJet）。
 * 返回给用户看的路径说明；失败返回 null，调用方保留临时文件即可。
 *
 * 非 Android 平台没有这个概念，直接把临时路径当作最终路径。
 */
expect fun publishDownloadedFile(tempPath: String, displayName: String): String?

/** 用户可见的下载目录（用于界面提示） */
expect fun publicDownloadDirLabel(): String
