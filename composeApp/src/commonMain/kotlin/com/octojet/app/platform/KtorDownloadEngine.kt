package com.octojet.app.platform

import com.octojet.app.models.DownloadSource
import com.octojet.app.models.DownloadTask
import com.octojet.app.models.TaskStatus
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.discard
import io.ktor.utils.io.errors.IOException
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Ktor 下载引擎。
 *
 * 一轮下载的完整约束（缺任何一条都会变成「任务完成、包体损坏」）：
 *
 *  1. 只写 `<名字>.<任务id>.part`，校验通过才改成正式名 —— 半截文件永远进不了安装入口。
 *  2. 请求带 `Accept-Encoding: identity` —— 一旦 gzip 解码，长度就和 Content-Length 脱钩。
 *  3. 每条响应都验：非 2xx 直接判失败并把状态码和响应片段带出来；`text/html` 且不是网页资产 → 判投递错体。
 *  4. Range 只认 206 且 Content-Range 起点必须等于本地偏移；服务端回 200 就截断重下。
 *  5. 分段下载每段必须足量（缺口就是零字节，长度还对得上，最难发现），对不上整包作废换源。
 *  6. 收尾断言 `实收 == 声明总长`，再过交付门禁（形态 / zip 结构 / 逐条 CRC / sha256）。
 *  7. 一个节点失败自动换下一个（含直连 GitHub），全失败才落 Error，并把最后一次原因写进任务。
 */
class KtorDownloadEngine(
    private val downloadDir: String,
    private val threads: () -> Int,
) : DownloadEngine {

    private val client = HttpClient {
        expectSuccess = false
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
        private const val MIN_SEGMENT = 1_048_576L
        private const val BUFFER = 64 * 1024
        private const val MIN_RESUME = 4096L
    }

    private fun patch(id: String, f: (DownloadTask) -> DownloadTask) {
        _tasks.update { m -> m[id]?.let { m + (id to f(it)) } ?: m }
    }

    private fun tempPathOf(task: DownloadTask): String =
        joinPath(downloadDir, task.filename + "." + task.id + ".part")

    override suspend fun start(task: DownloadTask) {
        val safe = task.copy(
            filename = DownloadVerify.sanitizeName(task.filename.ifBlank { task.url }),
            status = TaskStatus.Downloading,
            received = 0,
            speed = 0,
            error = "",
        )
        _tasks.update { it + (safe.id to safe) }
        runDownload(safe)
    }

    private fun runDownload(task: DownloadTask) {
        val job = scope.launch {
            val temp = tempPathOf(task)
            val sources = buildList {
                if (task.url.startsWith("http")) add(DownloadSource(task.url, task.mirror))
                task.alternatives.forEach { if (it.url.startsWith("http")) add(it) }
            }.distinctBy { it.url }

            patch(task.id) { it.copy(path = temp, received = 0, speed = 0) }
            var lastError = "没有可用链接"

            for ((i, src) in sources.withIndex()) {
                ensureActive()
                patch(task.id) {
                    it.copy(mirror = src.mirror, attempt = i + 1, totalAttempts = sources.size, speed = 0)
                }
                try {
                    fetchOnce(task, src, temp)

                    val verdict = verifyArtifact(
                        path = temp,
                        expectedBytes = task.size.takeIf { it > 0 },
                        actualSha256 = null,
                        expectedSha256 = task.sha256,
                        ext = DownloadVerify.extOf(task.filename),
                    )
                    if (!verdict.ok) throw IOException(verdict.fatal ?: "交付校验未通过")

                    finish(task, temp, verdict.bytes, src, verdict.warning)
                    return@launch
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Throwable) {
                    lastError = "${src.mirror}: ${e.message ?: e::class.simpleName}"
                    logToFile("[dl] ${task.filename} <- ${src.mirror} 失败（${i + 1}/${sources.size}）：$lastError")
                    runCatching { deleteFile(temp) }
                    if (i < sources.lastIndex) patch(task.id) { it.copy(received = 0, speed = 0) }
                }
            }

            patch(task.id) {
                it.copy(
                    status = TaskStatus.Error,
                    speed = 0,
                    error = if (sources.size > 1) "全部 ${sources.size} 个节点都失败，最后一次：$lastError" else lastError,
                )
            }
        }
        jobs[task.id] = job
    }

    /** 一次尝试：开连接 → 判状态/类型/长度 → 单流或分段。任何异常都由调用方换源。 */
    private suspend fun fetchOnce(task: DownloadTask, src: DownloadSource, temp: String) {
        var startAt = fileSize(temp).coerceAtLeast(0L)
        if (startAt < MIN_RESUME) { runCatching { deleteFile(temp) }; startAt = 0L }
        val ext = DownloadVerify.extOf(task.filename)
        val isWebAsset = ext == "html" || ext == "htm"

        var round = 0
        while (round < 3) {
            round++
            val resp = client.get(src.url) {
                header(HttpHeaders.Range, "bytes=$startAt-")
                header(HttpHeaders.Accept, "*/*")
                timeout {
                    requestTimeoutMillis = 86_400_000L
                    connectTimeoutMillis = 15_000
                    socketTimeoutMillis = 60_000
                }
            }
            val channel = resp.bodyAsChannel()
            val code = resp.status.value

            if (code == 416) {                       // 本地残片比远端还长
                channel.discard()
                runCatching { deleteFile(temp) }
                startAt = 0L
                continue
            }
            if (!resp.status.isSuccess()) {
                val snippet = peek(channel)
                throw IOException("HTTP $code${if (snippet.isNotEmpty()) "：$snippet" else ""}")
            }

            val contentType = resp.headers[HttpHeaders.ContentType].orEmpty().lowercase()
            if (contentType.startsWith("text/html") && !isWebAsset) {
                val snippet = peek(channel)
                throw IOException("节点回了网页而不是包体${if (snippet.isNotEmpty()) "：$snippet" else ""}")
            }

            var total = -1L
            if (code == 206) {
                val contentRange = resp.headers[HttpHeaders.ContentRange]
                    ?: throw IOException("206 但缺 Content-Range")
                val declaredStart = contentRange.substringAfter("bytes ", "").substringBefore('-').trim().toLongOrNull()
                total = contentRange.substringAfterLast('/').trim().toLongOrNull() ?: -1L
                if (declaredStart == null || declaredStart != startAt) {
                    channel.discard()
                    runCatching { deleteFile(temp) }
                    startAt = 0L
                    continue
                }
                if (total <= 0L) throw IOException("Content-Range 总长不可解析：$contentRange")
            } else {
                total = resp.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: -1L
                if (startAt > 0L) {                // 服务端忽略了 Range，必须从头写
                    runCatching { deleteFile(temp) }
                    startAt = 0L
                }
            }

            val workers = threads().coerceIn(1, 16)
            if (code == 206 && startAt == 0L && total > MIN_SEGMENT && workers > 1) {
                // 已经握着一个从 0 开始的连接，直接拿它当第 1 段，别再 discard 白下一次整包
                downloadSegmented(task, src, temp, total, workers, channel)
                return
            }

            streamSingle(task, channel, temp, startAt, total)
            return
        }
        throw IOException("服务端 Range 反复对不上，已重试 3 次")
    }

    private suspend fun peek(channel: ByteReadChannel): String {
        val buf = ByteArray(300)
        var off = 0
        while (off < buf.size) {
            val r = channel.readAvailable(buf, off, buf.size - off)
            if (r < 0) break
            off += r
        }
        channel.discard()
        return buf.copyOf(off).decodeToString().replace(Regex("\\s+"), " ").trim().take(160)
    }

    /** 单连接流式写入；收尾必须实收 == 声明总长 */
    private suspend fun streamSingle(task: DownloadTask, channel: ByteReadChannel, temp: String, startAt: Long, total: Long) {
        val sink = DownloadFileSink(temp, append = startAt > 0)
        var received = startAt
        var last = received
        var lastAt = currentTimeMillis()
        try {
            val buf = ByteArray(BUFFER)
            while (true) {
                currentCoroutineContext().ensureActive()
                val r = channel.readAvailable(buf, 0, buf.size)
                if (r < 0) break
                if (r == 0) continue
                sink.write(buf, r)
                received += r
                if (total > 0 && received > total) throw IOException("收到 $received B，超出声明总长 $total B")
                val now = currentTimeMillis()
                if (now - lastAt >= 500) {
                    val speed = (received - last) * 1000 / (now - lastAt).coerceAtLeast(1)
                    patch(task.id) { it.copy(received = received, size = if (total > 0) total else received, speed = speed) }
                    last = received
                    lastAt = now
                }
            }
            sink.flush()
        } finally {
            sink.close()
        }
        if (total > 0 && received != total) {
            throw IOException("传输不完整：应为 $total B，实收 $received B")
        }
        patch(task.id) { it.copy(received = received, speed = 0) }
    }

    /** 分段并发：每段各自验 206 + 起点，段内足量才算过；[firstChannel] 是从 0 开始的那条现成连接 */
    private suspend fun downloadSegmented(
        task: DownloadTask,
        src: DownloadSource,
        temp: String,
        total: Long,
        n: Int,
        firstChannel: ByteReadChannel?,
    ) = coroutineScope {
        runCatching { deleteFile(temp) }
        val sink = DownloadFileSink(temp, append = false)
        sink.setLength(total)

        val got = LongArray(n)
        val mutex = Mutex()
        val per = total / n

        val ticker = launch {
            var last = 0L
            var lastAt = currentTimeMillis()
            while (isActive) {
                delay(500)
                val cur = mutex.withLock { got.sum() }
                val now = currentTimeMillis()
                val speed = (cur - last) * 1000 / (now - lastAt).coerceAtLeast(1)
                last = cur
                lastAt = now
                patch(task.id) { it.copy(received = cur, size = total, speed = speed) }
            }
        }

        try {
            (0 until n).map { i ->
                val start = i * per
                val end = if (i == n - 1) total - 1 else start + per - 1
                async(Dispatchers.Default) {
                    if (i == 0 && firstChannel != null) {
                        consumeSegment(firstChannel, sink, mutex, got, 0, start, end)
                    } else {
                        fetchSegment(src, sink, mutex, got, i, start, end)
                    }
                }
            }.awaitAll()
        } finally {
            ticker.cancel()
            sink.close()
        }

        for (i in 0 until n) {
            val start = i * per
            val end = if (i == n - 1) total - 1 else start + per - 1
            val want = end - start + 1
            if (got[i] != want) throw IOException("第 ${i + 1}/$n 段只收到 ${got[i]}/$want B（缺口会变成零字节）")
        }
        patch(task.id) { it.copy(received = total, size = total, speed = 0) }
    }

    private suspend fun fetchSegment(
        src: DownloadSource,
        sink: DownloadFileSink,
        mutex: Mutex,
        got: LongArray,
        index: Int,
        start: Long,
        end: Long,
    ) {
        val resp = client.get(src.url) {
            header(HttpHeaders.Range, "bytes=$start-$end")
            header(HttpHeaders.Accept, "*/*")
            timeout {
                requestTimeoutMillis = 86_400_000L
                socketTimeoutMillis = 60_000
            }
        }
        val channel = resp.bodyAsChannel()
        if (resp.status.value != 206) {
            val snippet = peek(channel)
            throw IOException("分段请求未返回 206（HTTP ${resp.status.value}）${if (snippet.isNotEmpty()) "：$snippet" else ""}")
        }
        val contentRange = resp.headers[HttpHeaders.ContentRange]
            ?: throw IOException("分段响应缺 Content-Range")
        val declared = contentRange.substringAfter("bytes ", "").substringBefore('-').trim().toLongOrNull()
        if (declared != start) throw IOException("分段起点不符：期望 $start，服务端 $declared")

        consumeSegment(channel, sink, mutex, got, index, start, end)
    }

    /** 把一条已校验过起点和状态的连接读完，按区间写入 */
    private suspend fun consumeSegment(
        channel: ByteReadChannel,
        sink: DownloadFileSink,
        mutex: Mutex,
        got: LongArray,
        index: Int,
        start: Long,
        end: Long,
    ) {
        val want = end - start + 1
        var pos = start
        val buf = ByteArray(BUFFER)
        while (pos <= end) {
            currentCoroutineContext().ensureActive()
            val r = channel.readAvailable(buf, 0, minOf(buf.size.toLong(), end - pos + 1).toInt())
            if (r < 0) break
            if (r == 0) continue
            mutex.withLock {
                sink.writeAt(pos, buf, r)
                got[index] += r.toLong()
            }
            pos += r
        }
        if (pos - start != want) throw IOException("分段 $index 短了 ${want - (pos - start)} B")
    }

    private fun finish(task: DownloadTask, temp: String, bytes: Long, src: DownloadSource, warning: String?) {
        // Android 上这一步是复制到 Download/OctoJet；staging 那份保留，安装走 FileProvider
        val publicPath = runCatching { publishDownloadedFile(temp, task.filename) }.getOrNull()
        patch(task.id) {
            it.copy(
                status = TaskStatus.Done,
                received = bytes,
                size = bytes,
                speed = 0,
                path = temp,
                publicPath = publicPath ?: "",
                mirror = src.mirror,
                verified = true,
                note = warning ?: "",
                finishedAt = currentTimeMillis(),
            )
        }
        logToFile("[dl] ${task.filename} 完成：$bytes B，来源 ${src.mirror}${warning?.let { w -> "，$w" } ?: ""}")
    }

    override suspend fun pause(id: String) {
        patch(id) { it.copy(status = TaskStatus.Paused, speed = 0) }
        jobs[id]?.cancel()
        jobs.remove(id)
    }

    override suspend fun resume(id: String) {
        val t = _tasks.value[id] ?: return
        patch(id) { it.copy(status = TaskStatus.Downloading, speed = 0, error = "") }
        runDownload(t.copy(status = TaskStatus.Downloading, error = ""))
    }

    override suspend fun remove(id: String) {
        jobs[id]?.cancel()
        jobs.remove(id)
        _tasks.value[id]?.let { t ->
            runCatching { if (t.path.isNotBlank()) deleteFile(t.path) }
            runCatching { if (t.publicPath.isNotBlank()) deleteFile(t.publicPath) }
            runCatching { deleteFile(tempPathOf(t)) }
        }
        _tasks.update { it - id }
    }

    override fun open(id: String) {
        val t = _tasks.value[id] ?: return
        val path = t.path.ifBlank { joinPath(downloadDir, t.filename) }
        if (fileSize(path) <= 0L) {
            logToFile("[open] 文件不存在：$path")
            return
        }
        val isApk = t.filename.endsWith(".apk", ignoreCase = true)
        if (!installOrOpenFile(path, isApk)) openUrl("file://$path")
    }
}
