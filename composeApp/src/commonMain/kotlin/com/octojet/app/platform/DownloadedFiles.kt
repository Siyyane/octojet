package com.octojet.app.platform

/** 已发布到系统下载目录（Download/OctoJet/downloads）的一个文件 */
data class PublicDownloadedFile(
    val filename: String,
    val size: Long,
    val path: String,
    val modifiedAt: Long = 0L,
)

/** 扫描公开下载目录里的文件，供「已下载文件」管理界面展示（重启后也能看到历史文件） */
expect fun listPublicDownloadedFiles(): List<PublicDownloadedFile>
