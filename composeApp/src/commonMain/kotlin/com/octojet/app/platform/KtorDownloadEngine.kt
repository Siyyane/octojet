package com.octojet.app.platform

import com.octojet.app.models.DownloadTask
import com.octojet.app.models.TaskStatus
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Ktor 下载引擎：
 * 1. 先用 `Range: bytes=0-0` 探测是否支持分段 + 拿到真实大小
 * 2. 支持且文件 > 1MB、线程数 > 1 → 分成 N 段并发拉取（各自 seek 写入）
 * 3. 否则退化为单连接流式
 */
class KtorDownloadEngine(
    private val downloadDir: String,
    private val threads: () -> Int,
) : DownloadEngine {

    private val client = HttpClient {
        install(HttpTimeout) {
            requestTimeoutMillis = 86_400_000L
            connectTimeoutMillis = 15_000
            socketTimeoutMillis = 60_000
        }
    }

    private val _tasks = MutableStateFlow<Map<String, DownloadTask>>(emptyMap())
    override val tasks: StateFlow<Map<String, DownloadTask>> = _tasks

    private val jobs = mutableMapOf<String, Job>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    companion object {
        private const val MIN_SEGMENT_SIZE = 1_048_576L // 1 MB
        private const val BUFFER = 64 * 1024
    }

    override suspend fun start(task: DownloadTask) {
        _tasks.update { it + (task.id to task.copy(status = TaskStatus.Downloading, received = 0, speed = 0)) }
        runDownload(task)
    }

    private fun runDownload(task: DownloadTask) {
        val job = scope.launch {
            val path = joinPath(downloadDir, task.filename)
            _tasks.update { m -> m[task.id]?.let { m + (task.id to it.copy(path = path)) } ?: m }
            try {
                val probe = runCatching {
                    client.get(task.url) { header(HttpHeaders.Range, "bytes=0-0") }
                }.getOrNull()

                val contentRange = probe?.headers?.get(HttpHeaders.ContentRange)
                val total = contentRange?.substringAfterLast('/')?.toLongOrNull()
                    ?: task.size

                val supportsRange = probe?.status?.value == 206 && total > 0
                val n = threads().coerceIn(1, 16)

                if (supportsRange && total > MIN_SEGMENT_SIZE && n > 1) {
                    downloadSegmented(task, path, total, n)
                } else {
                    downloadSingle(task, path, total)
                }
            } catch (e: Exception) {
                logToFile("[dl] ${task.filename} failed: ${e::class.simpleName}: ${e.message}")
                e.stackTrace.take(6).forEach { logToFile("    at $it") }
                val paused = _tasks.value[task.id]?.status == TaskStatus.Paused
                if (!paused) {
                    _tasks.update { m ->
                        m[task.id]?.let { m + (task.id to it.copy(status = TaskStatus.Error, speed = 0)) } ?: m
                    }
                }
            } finally {
                jobs.remove(task.id)
            }
        }
        jobs[task.id] = job
    }

    /** 下载完成：把临时文件发布到公开下载目录，并把任务指向最终文件 */
    private fun finish(task: DownloadTask, tempPath: String, received: Long, total: Long) {
        val finalPath = publishDownloadedFile(tempPath, task.filename) ?: tempPath
        _tasks.update { m ->
            m[task.id]?.let {
                m + (task.id to it.copy(
                    status = TaskStatus.Done,
                    received = received,
                    size = if (total > 0) total else received,
                    speed = 0,
                    path = finalPath,
                    finishedAt = currentTimeMillis(),
                ))
            } ?: m
        }
    }


    /** 分段并发下载 */
    private suspend fun downloadSegmented(task: DownloadTask, path: String, total: Long, n: Int) = coroutineScope {
        val sink = DownloadFileSink(path, append = false)
        sink.setLength(total)

        val segBytes = LongArray(n)
        val mutex = Mutex()
        val per = total / n

        // 进度/速度采样
        val ticker = launch {
            var last = 0L
            var lastAt = currentTimeMillis()
            while (isActive) {
                delay(500)
                val cur = mutex.withLock { segBytes.sum() }
                val now = currentTimeMillis()
                val speed = (cur - last) * 1000 / (now - lastAt).coerceAtLeast(1)
                last = cur
                lastAt = now
                _tasks.update { m ->
                    m[task.id]?.let { m + (task.id to it.copy(received = cur, size = total, speed = speed)) } ?: m
                }
            }
        }

        try {
            (0 until n).map { i ->
                val start = i * per
                val end = if (i == n - 1) total - 1 else start + per - 1
                async(Dispatchers.Default) {
                    client.get(task.url) {
                        header(HttpHeaders.Range, "bytes=$start-$end")
                    }.let { resp ->
                        val channel = resp.bodyAsChannel()
                        val buffer = ByteArray(BUFFER)
                        var pos = start
                        while (true) {
                            val r = channel.readAvailable(buffer, 0, buffer.size)
                            if (r == -1) break
                            if (r > 0) {
                                val chunk = if (r == buffer.size) buffer.copyOf() else buffer.copyOfRange(0, r)
                                mutex.withLock {
                                    sink.writeAt(pos, chunk)
                                    segBytes[i] += r.toLong()
                                }
                                pos += r
                            }
                        }
                    }
                }
            }.awaitAll()
        } finally {
            ticker.cancel()
            sink.close()
        }

        finish(task, path, total, total)
    }

    /** 单连接流式（不支持 Range 或小文件） */
    private suspend fun downloadSingle(task: DownloadTask, path: String, total: Long) {
        val sink = DownloadFileSink(path, append = false)
        var bytes = 0L
        var last = 0L
        var lastAt = currentTimeMillis()
        try {
            client.get(task.url).let { resp ->
                val channel = resp.bodyAsChannel()
                val buffer = ByteArray(BUFFER)
                while (true) {
                    val r = channel.readAvailable(buffer, 0, buffer.size)
                    if (r == -1) break
                    if (r > 0) {
                        sink.write(if (r == buffer.size) buffer.copyOf() else buffer.copyOfRange(0, r))
                        bytes += r
                        val now = currentTimeMillis()
                        if (now - lastAt >= 500) {
                            val speed = (bytes - last) * 1000 / (now - lastAt).coerceAtLeast(1)
                            _tasks.update { m ->
                                m[task.id]?.let {
                                    m + (task.id to it.copy(received = bytes, size = if (total > 0) total else bytes, speed = speed))
                                } ?: m
                            }
                            last = bytes
                            lastAt = now
                        }
                    }
                }
            }
        } finally {
            sink.close()
        }
        finish(task, path, bytes, total)
    }

    override suspend fun pause(id: String) {
        _tasks.update { m -> m[id]?.let { m + (id to it.copy(status = TaskStatus.Paused, speed = 0)) } ?: m }
        jobs[id]?.cancel()
        jobs.remove(id)
    }

    override suspend fun resume(id: String) {
        val t = _tasks.value[id] ?: return
        _tasks.update { m -> m + (id to t.copy(status = TaskStatus.Downloading)) }
        runDownload(t.copy(received = 0))
    }

    override suspend fun remove(id: String) {
        jobs[id]?.cancel()
        jobs.remove(id)
        val t = _tasks.value[id]
        if (t != null) runCatching { deleteFile(t.path.ifBlank { joinPath(downloadDir, t.filename) }) }
        _tasks.update { it - id }
    }

    override fun open(id: String) {
        val t = _tasks.value[id] ?: return
        val path = t.path.ifBlank { joinPath(downloadDir, t.filename) }
        val isApk = t.filename.endsWith(".apk", ignoreCase = true)
        if (!installOrOpenFile(path, isApk)) openUrl("file://$path")
    }
}
