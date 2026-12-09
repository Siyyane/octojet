package com.octojet.app.platform

import com.octojet.app.models.DownloadTask
import kotlinx.coroutines.flow.StateFlow

/**
 * 下载引擎：单连接流式 + 支持 Range 时自动分段并发
 */
interface DownloadEngine {
    val tasks: StateFlow<Map<String, DownloadTask>>

    suspend fun start(task: DownloadTask)
    suspend fun pause(id: String)
    suspend fun resume(id: String)
    suspend fun remove(id: String)
    fun open(id: String)
}

/** 创建平台下载引擎；[threads] 返回当前线程数配置 */
expect fun createDownloadEngine(downloadDir: String, threads: () -> Int): DownloadEngine
