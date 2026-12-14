package com.octojet.app.platform

import com.octojet.app.models.DownloadSource
import com.octojet.app.models.DownloadTask
import com.octojet.app.models.NetLeg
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
        // 连接池复用交给引擎默认实现（Android 是 OkHttp，本身就有 keep-alive 池），
        // 这里只把跟随重定向打开，保证 trails 里记到的是真实落地地址。
        followRedirects = true
    }

    private val _tasks = MutableStateFlow<Map<String, DownloadTask>>(emptyMap())
    override val tasks: StateFlow<Map<String, DownloadTask>> = _tasks

    private val jobs = mutableMapOf<String, Job>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    companion object {
        private const val MIN_SEGMENT = 1_048_576L
        private const val BUFFER = 64 * 1024
        /** 每段先在内存攒 256 KB 再一次进锁落盘 */
        private const val STAGE = 256 * 1024
        private const val MIN_RESUME = 4096L
        /** 分段太少等于没分段，太多反而互相抢带宽；按 8 MB 一段收敛 */
        private const val TARGET_SEGMENT = 8L * 1024 * 1024
        private const val MAX_SEGMENTS = 16
    }

    /** 主机名解析失败：不是节点本身有问题，是这一刻 DNS 没回，重试同一个源往往就通了 */
    private fun isDnsFailure(e: Throwable): Boolean =
        e.message?.contains("resolve host", ignoreCase = true) == true ||
            e.message?.contains("UnknownHost", ignoreCase = true) == true ||
            e.message?.contains("Name or service not known", ignoreCase = true) == true

    private fun patch(id: String, f: (DownloadTask) -> DownloadTask) {
        _tasks.update { m -> m[id]?.let { m + (id to f(it)) } ?: m }
    }

    /** 追加一条网络轨迹（最多留 40 条，够看清路径又不至于把任务对象撑大） */
    private fun patchTrail(id: String, build: (DownloadTask) -> NetLeg?) {
        _tasks.update { m ->
            val task = m[id] ?: return@update m
            val leg = build(task) ?: return@update m
            m + (id to task.copy(trails = (task.trails + leg).takeLast(40)))
        }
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

            patch(task.id) { it.copy(path = temp, received = 0, speed = 0, trails = emptyList()) }
            var lastError = "没有可用链接"

            for ((i, src) in sources.withIndex()) {
                ensureActive()
                patch(task.id) {
                    it.copy(mirror = src.mirror, attempt = i + 1, totalAttempts = sources.size, speed = 0)
                }
                // 同一源最多试 3 次：DNS 没回、连接被 abort 这类抖动重试一次基本就好，
                // 以前一失败就换下一个节点，13 个节点全挂在同一次 DNS 超时上（见 octojet.log）。
                var attemptNo = 0
                var srcDone = false
                while (attemptNo < 3 && !srcDone) {
                    attemptNo++
                    try {
                        fetchOnce(task, src, temp, attemptNo)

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
                        val retry = attemptNo < 3 && isDnsFailure(e)
                        val tag = if (retry) "，第 $attemptNo 次，DNS 抖动重试" else ""
                        logToFile("[dl] ${task.filename} <- ${src.mirror} 失败（${i + 1}/${sources.size}$tag）：$lastError")
                        runCatching { deleteFile(temp) }
                        if (retry) {
                            delay(400L * attemptNo)
                        } else {
                            if (i < sources.lastIndex) patch(task.id) { it.copy(received = 0, speed = 0) }
                            srcDone = true
                        }
                    }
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
    private suspend fun fetchOnce(task: DownloadTask, src: DownloadSource, temp: String, attemptNo: Int = 1) {
        var startAt = fileSize(temp).coerceAtLeast(0L)
        if (startAt < MIN_RESUME) { runCatching { deleteFile(temp) }; startAt = 0L }
        val ext = DownloadVerify.extOf(task.filename)
        val isWebAsset = ext == "html" || ext == "htm"

        var round = 0
        while (round < 3) {
            round++
            val beganAt = currentTimeMillis()
            val resp = client.get(src.url) {
                header(HttpHeaders.Range, "bytes=$startAt-")
                header(HttpHeaders.Accept, "*/*")
                // 别让节点自作主张压缩：一旦解码，字节数就和 Content-Length 脱钩，校验全乱
                header(HttpHeaders.AcceptEncoding, "identity")
                timeout {
                    requestTimeoutMillis = 86_400_000L
                    connectTimeoutMillis = 15_000
                    socketTimeoutMillis = 60_000
                }
            }
            val channel = resp.bodyAsChannel()
            val code = resp.status.value
            val ct = resp.headers[HttpHeaders.ContentType].orEmpty()
            val landed = resp.call.request.url.toString()

            // 落地地址和请求地址不一致 = 节点中间跳过一次，这条路径要留痕
            if (landed != src.url) {
                patchTrail(task.id) {
                    NetLeg(
                        label = if (attemptNo > 1) "${src.mirror} · 第 $attemptNo 次" else src.mirror,
                        url = src.url,
                        status = code,
                        finalUrl = landed,
                        contentType = ct,
                        elapsedMs = currentTimeMillis() - beganAt,
                    )
                }
            }

            if (code == 416) {                       // 本地残片比远端还长
                channel.discard()
                runCatching { deleteFile(temp) }
                startAt = 0L
                continue
            }
            if (!resp.status.isSuccess()) {
                val snippet = peek(channel)
                patchTrail(task.id) {
                    NetLeg(
                        label = if (attemptNo > 1) "${src.mirror} · 第 $attemptNo 次" else src.mirror,
                        url = src.url,
                        status = code,
                        finalUrl = landed,
                        contentType = ct,
                        elapsedMs = currentTimeMillis() - beganAt,
                        error = "HTTP $code",
                    )
                }
                throw IOException("HTTP $code${if (snippet.isNotEmpty()) "：$snippet" else ""}")
            }

            val contentType = ct.lowercase()
            if (contentType.startsWith("text/html") && !isWebAsset) {
                val snippet = peek(channel)
                patchTrail(task.id) {
                    NetLeg(
                        label = if (attemptNo > 1) "${src.mirror} · 第 $attemptNo 次" else src.mirror,
                        url = src.url,
                        status = code,
                        finalUrl = landed,
                        contentType = ct,
                        elapsedMs = currentTimeMillis() - beganAt,
                        error = "回的是网页不是包体",
                    )
                }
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

            val workers = segmentCount(total)
            patchTrail(task.id) {
                NetLeg(
                    label = if (attemptNo > 1) "${src.mirror} · 第 $attemptNo 次" else src.mirror,
                    url = src.url,
                    status = code,
                    finalUrl = landed,
                    contentType = ct,
                    bytes = total.coerceAtLeast(0L),
                    elapsedMs = currentTimeMillis() - beganAt,
                )
            }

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

    /**
     * 分段数：不是「线程数越大越快」。
     *
     * 16 个连接抢同一条 TLS 会话/同一个节点的出口带宽，握手和慢启动的固定开销比省下的还多；
     * 按 8 MB 一段算，再受用户设置的线程数封顶，小包自动退回单连接。
     */
    private fun segmentCount(total: Long): Int {
        if (total <= MIN_SEGMENT) return 1
        val bySize = (total / TARGET_SEGMENT).toInt().coerceAtLeast(1)
        return minOf(bySize, threads().coerceIn(1, MAX_SEGMENTS), MAX_SEGMENTS)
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
            header(HttpHeaders.AcceptEncoding, "identity")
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

    /**
     * 把一条已校验过起点和状态的连接读完，按区间写入。
     *
     * 每段先在本地攒满 [STAGE] 再一次性进锁写盘：原来每读 64 KB 就抢一次互斥锁 + 一次 seek，
     * 16 段并发时锁上排队的时间比从网络读还长，速度反而被自己的锁拖死。
     */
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
        val stage = ByteArray(STAGE)
        var staged = 0
        var stageAt = start

        suspend fun flushStage() {
            if (staged <= 0) return
            mutex.withLock {
                sink.writeAt(stageAt, stage, staged)
                got[index] += staged.toLong()
            }
            stageAt += staged
            staged = 0
        }

        while (pos <= end) {
            currentCoroutineContext().ensureActive()
            val room = minOf(buf.size.toLong(), end - pos + 1, (STAGE - staged).toLong()).toInt()
            if (room <= 0) { flushStage(); continue }
            val r = channel.readAvailable(buf, 0, room)
            if (r < 0) break
            if (r == 0) continue
            buf.copyInto(stage, staged, 0, r)
            staged += r
            pos += r
        }
        flushStage()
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
                // 成功那一条路径标记成收尾成功体，详情页据此把整条链路串起来
                trails = if (it.trails.isEmpty()) {
                    listOf(NetLeg(label = src.mirror, url = src.url, status = 200, bytes = bytes))
                } else {
                    it.trails.mapIndexed { i, leg ->
                        if (i == it.trails.lastIndex) leg.copy(bytes = bytes, error = "") else leg
                    }
                },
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
