package com.octojet.app.platform

/** 跨平台文件写入（追加 / 覆盖 / 随机定位） */
expect class DownloadFileSink(path: String, append: Boolean) {
    fun write(bytes: ByteArray)

    /** 只写前 [length] 字节（避免每块都 copyOf 分配） */
    fun write(bytes: ByteArray, length: Int)

    /** 从指定偏移写入（分段并发下载用） */
    fun writeAt(offset: Long, bytes: ByteArray)

    fun writeAt(offset: Long, bytes: ByteArray, length: Int)

    /** 预分配文件大小 */
    fun setLength(size: Long)

    /** 落盘（close 前显式排空缓冲） */
    fun flush()

    fun close()
}

/** 拼接下载目录与文件名 */
expect fun joinPath(dir: String, name: String): String

/** 删除文件 */
expect fun deleteFile(path: String)

/** 复制文件（覆盖目标），成功返回 true。认领系统下载器留下的成品时用。 */
expect fun copyFileTo(src: String, dest: String): Boolean

/** 读整个文本文件；不存在返回空串 */
expect fun readTextFile(path: String): String

/** 覆盖写一个文本文件 */
expect fun writeTextFile(path: String, text: String)

/** 追加一行文本 */
expect fun appendTextFile(path: String, text: String)
