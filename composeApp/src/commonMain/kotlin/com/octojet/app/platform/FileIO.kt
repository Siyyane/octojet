package com.octojet.app.platform

/** 跨平台文件写入（追加 / 覆盖 / 随机定位） */
expect class DownloadFileSink(path: String, append: Boolean) {
    fun write(bytes: ByteArray)
    /** 从指定偏移写入（分段并发下载用） */
    fun writeAt(offset: Long, bytes: ByteArray)
    /** 预分配文件大小 */
    fun setLength(size: Long)
    fun close()
}

/** 拼接下载目录与文件名 */
expect fun joinPath(dir: String, name: String): String

/** 删除文件 */
expect fun deleteFile(path: String)
