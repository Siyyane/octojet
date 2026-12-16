package com.octojet.app.platform

import com.octojet.app.models.DownloadSource
import com.octojet.app.models.DownloadTask
import com.octojet.app.models.NetLeg
import com.octojet.app.models.TaskStatus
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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random

/**
 * 下载引擎（2026-12 重写）。
 *
 * 目标只有两个：**速度**和**稳定性**。为此定的三条铁律：
 *
 *  1. **段是最小失败单元。** 一个 285MB 的包切成 4MB 一段，哪段断了只重下那 4MB。
 *     旧的写法是「整包一次连接、断了换源从头来」—— 网一抖 200MB 就白下，
 *     这就是之前「下一会停一会又重新开始」的根源。
 *  2. **先测速再选源。** 不是拿到列表就按顺序试；对每个候选源并发拉 256KB 小探针，
 *     按真实吞吐排序，谁快用谁，慢源直接靠后。
 *  3. **绝不 20 秒判死。** 段内 20 秒没字节才重开那一段，全局不做整包换源式的中断。
 *     镜像排队、CDN 回源都会停几十秒，之前 20 秒就掐任务、删文件、换源重来，
 *     把本来能下完的包反复清零。
 *
 * 另外：进度写盘状态（`.state`），App 被杀 / 暂停后重新点下载会**接着下**，
 * 已完成的段不再重下。
 */
class KtorDownloadEngine(
    private val downloadDir: String,
    private val threads: () -> Int,
) : DownloadEngine {

    // 系统 resolver 在进程内挂掉时，OkHttp 的自定义 Dns 会改走 DoH 把域名解出来。
    // URL 仍是域名，SNI 与证书校验不受影响。
    private val client = createDohAwareHttpClient {
        expectSuccess = false
        followRedirects = true
        // 请求里的 timeout {} 只有在装了 HttpTimeout 插件后才生效；
        // 少了这一句，每个请求都会在本地抛「Consider installing ... plugin」，一个字节都发不出去。
        install(HttpTimeout) {
            requestTimeoutMillis = 86_400_000L
            connectTimeoutMillis = 8_000L
            socketTimeoutMillis = 20_000L
        }
    }

    private val _tasks = MutableStateFlow<Map<String, DownloadTask>>(emptyMap())
    override val tasks: StateFlow<Map<String, DownloadTask>> = _tasks

    private val jobs = mutableMapOf<String, Job>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    companion object {
        private const val BUFFER = 64 * 1024

        /** 小于这个值不分段，单连接下完 */
        private const val MIN_SEGMENT = 1_048_576L

        /** 每段目标大小：段越大，单段失败的浪费越大；越小，请求数与握手开销越多 */
        private const val TARGET_SEGMENT = 4L * 1024 * 1024

        private const val MAX_SEGMENTS = 64

        /** 一段最多重试几次（每次可以换一个源） */
        private const val SEGMENT_RETRIES = 6

        /** 探测用的字节数：太小测不准，太大会浪费流量 */
        private const val PROBE_BYTES = 256 * 1024L

        /** 单次探测上限。探测是并发跑的，总耗时 ≈ 这个值，不会像旧版那样挂 231 秒 */
        private const val PROBE_TIMEOUT = 3_500L

        private const val CONNECT_TIMEOUT = 8_000L

        /** 段内「一个字都没进」的容忍时间。只重开这一段，不影响其它段 */
        private const val SEG_SOCKET_TIMEOUT = 20_000L

        /** 整包进度多久没动才当作彻底卡死（兜底，主判定在段内） */
        private const val GLOBAL_STALL = 180_000L

        private const val STATE_SUFFIX = ".state"

        /** 单流下载时多久没字节算断 */
        private const val STREAM_STALL = 60_000L
        private const val STREAM_FIRST_BYTE = 15_000L
    }

    // ───────────────────────────── 小工具 ─────────────────────────────

    private fun patch(id: String, f: (DownloadTask) -> DownloadTask) {
        _tasks.update { m -> m[id]?.let { m + (id to f(it)) } ?: m }
    }

    private fun patchTrail(id: String, build: (DownloadTask) -> NetLeg?) {
        _tasks.update { m ->
            val task = m[id] ?: return@update m
            val leg = build(task) ?: return@update m
            m + (id to task.copy(trails = (task.trails + leg).takeLast(40)))
        }
    }

    /** 可续传的临时文件：名字只跟文件名走，不跟任务 id 走 —— 重启 App 后还能接上 */
    private fun tempPathOf(task: DownloadTask): String =
        joinPath(downloadDir, task.filename + ".part")

    private fun statePathOf(temp: String): String = temp + STATE_SUFFIX

    /** 读续传状态：返回声明的总长，0 表示没有可用的续传 */
    private fun stateTotalOf(statePath: String): Long = runCatching {
        val lines = readTextFile(statePath).split('\n')
        lines.firstOrNull { it.startsWith("total=") }?.substringAfter("=")?.trim()?.toLongOrNull() ?: 0L
    }.getOrDefault(0L)

    /** 已经下完的段（按起点记） */
    private fun doneSegmentsOf(statePath: String): Set<Long> = runCatching {
        readTextFile(statePath).split('\n')
            .filter { it.startsWith("done ") }
            .mapNotNull { it.substringAfter("done ").substringBefore('-').trim().toLongOrNull() }
            .toSet()
    }.getOrDefault(emptySet())

    private fun writeStateHeader(statePath: String, total: Long) {
        runCatching {
            writeTextFile(statePath, "total=$total\n")
        }
    }

    private fun appendDone(statePath: String, start: Long) {
        runCatching { appendTextFile(statePath, "done $start\n") }
    }

    private fun clearDownload(temp: String, statePath: String) {
        runCatching { deleteFile(temp) }
        runCatching { deleteFile(statePath) }
    }

    // ───────────────────────────── 对外入口 ─────────────────────────────

    override suspend fun start(task: DownloadTask) {
        val safe = task.copy(
            filename = DownloadVerify.sanitizeName(task.filename.ifBlank { task.url }),
            status = TaskStatus.Downloading,
            received = 0,
            speed = 0,
            error = "",
        )
        // 同名任务已经在跑：不重复开，改成把它提到前台
        val running = _tasks.value.values.firstOrNull {
            it.id != safe.id && it.filename == safe.filename &&
                (it.status == TaskStatus.Downloading || it.status == TaskStatus.Paused)
        }
        if (running != null) {
            logToFile("[dl] ${safe.filename} 已有同名任务（${running.id}），复用")
            return
        }
        _tasks.update { it + (safe.id to safe) }
        logToFile(
            "[dl] ${safe.filename} 开始：首选 ${safe.mirror}，备用 ${safe.alternatives.size} 个，声明大小 ${safe.size} B",
        )
        runDownload(safe)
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
            runCatching { deleteFile(statePathOf(tempPathOf(t))) }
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

    // ───────────────────────────── 主流程 ─────────────────────────────

    private fun runDownload(task: DownloadTask) {
        jobs.remove(task.id)?.cancel()
        val job = scope.launch {
            try {
                val temp = tempPathOf(task)
                val state = statePathOf(temp)
                val sources = buildList {
                    if (task.url.startsWith("http")) add(DownloadSource(task.url, task.mirror))
                    task.alternatives.forEach { if (it.url.startsWith("http")) add(it) }
                }.distinctBy { it.url }

                patch(task.id) { it.copy(path = temp, received = 0, speed = 0, trails = emptyList()) }
                if (sources.isEmpty()) {
                    patch(task.id) { it.copy(status = TaskStatus.Error, speed = 0, error = "没有可用链接") }
                    return@launch
                }

                var lastError = "没有可用链接"

                // ① 上次留下的续传文件：App 被杀、暂停、断网都能接着下
                val resumeTotal = stateTotalOf(state)
                if (resumeTotal > MIN_SEGMENT && fileSize(temp) == resumeTotal) {
                    logToFile("[dl] ${task.filename} 发现未完成的下载（$resumeTotal B），续传")
                    try {
                        segmentPipeline(task, sources, temp, state, resumeTotal, workersFor(1_000_000L))
                        return@launch
                    } catch (c: CancellationException) {
                        throw c
                    } catch (e: Throwable) {
                        lastError = "续传失败：${e.message ?: e::class.simpleName}"
                        logToFile("[dl] ${task.filename} $lastError，重新开始")
                        clearDownload(temp, state)
                    }
                } else if (resumeTotal > 0L) {
                    // 半截的旧残片：清掉，别让它污染新下载
                    clearDownload(temp, state)
                }

                // ② 测速选源：并发探针，按真实吞吐排序
                val probes = probeAll(task, sources)
                for (p in probes) {
                    logToFile(
                        "[dl] ${task.filename} 测速 ${p.src.mirror}：${p.speed / 1024} KB/s，" +
                            "range=${p.rangeOk} total=${p.total}",
                    )
                }

                // ③ 分段并发：源池按速度排序，段级重试时自动换池里的下一个源
                for (p in probes.filter { it.rangeOk && it.total > MIN_SEGMENT }) {
                    val pool = listOf(p.src) + probes.filter { it.src.url != p.src.url }.map { it.src }
                    try {
                        segmentPipeline(task, pool, temp, state, p.total, workersFor(p.speed))
                        return@launch
                    } catch (c: CancellationException) {
                        throw c
                    } catch (e: Throwable) {
                        lastError = "${p.src.mirror}: ${e.message ?: e::class.simpleName}"
                        logToFile("[dl] ${task.filename} 分段失败（${p.src.mirror}）：$lastError（保留已完成的段）")
                    }
                }

                // ④ 不支持 Range 的源：单连接流式（老路子，但保留）
                for (p in probes) {
                    try {
                        fetchStreamOnce(task, p.src, temp, p.total.takeIf { it > 0 } ?: task.size)
                        return@launch
                    } catch (c: CancellationException) {
                        throw c
                    } catch (e: Throwable) {
                        lastError = "${p.src.mirror}: ${e.message ?: e::class.simpleName}"
                        logToFile("[dl] ${task.filename} 单流失败（${p.src.mirror}）：$lastError")
                        clearDownload(temp, state)
                    }
                }

                // ⑤ 探测全军覆没：按原始顺序直连试，能出一个算一个
                for (src in sources) {
                    try {
                        fetchStreamOnce(task, src, temp, task.size)
                        return@launch
                    } catch (c: CancellationException) {
                        throw c
                    } catch (e: Throwable) {
                        lastError = "${src.mirror}: ${e.message ?: e::class.simpleName}"
                        logToFile("[dl] ${task.filename} 兜底失败（${src.mirror}）：$lastError")
                        clearDownload(temp, state)
                    }
                }

                patch(task.id) {
                    it.copy(
                        status = TaskStatus.Error,
                        speed = 0,
                        error = "全部 ${sources.size} 个源都失败（最后：$lastError）",
                    )
                }
            } catch (c: CancellationException) {
                logToFile("[dl] ${task.filename} 已取消")
                throw c
            } catch (t: Throwable) {
                logToFile("[dl] ${task.filename} 未预期异常：${t::class.simpleName}: ${t.message}")
                patch(task.id) {
                    it.copy(status = TaskStatus.Error, speed = 0, error = "下载异常：${t.message ?: t::class.simpleName}")
                }
            } finally {
                jobs.remove(task.id)
            }
        }
        jobs[task.id] = job
    }

    // ───────────────────────────── 探测 ─────────────────────────────

    private data class Probe(
        val src: DownloadSource,
        val speed: Long,
        val rangeOk: Boolean,
        val total: Long,
    )

    private suspend fun probeAll(task: DownloadTask, sources: List<DownloadSource>): List<Probe> =
        supervisorScope {
            sources.take(12).map { src ->
                async(Dispatchers.Default) { probeOne(src) }
            }.awaitAll().filterNotNull().sortedByDescending { it.speed }
        }

    /**
     * 对一个候选源拉 256KB 小探针，量真实吞吐。
     *
     * 同时确认：是否支持 Range（206）、总长是多少。这两条决定能不能分段。
     * 任何一步失败都返回 null —— 探测失败只表示「这个源本轮不优先」，不表示源废了。
     */
    private suspend fun probeOne(src: DownloadSource): Probe? {
        val began = currentTimeMillis()
        val resp = try {
            client.get(src.url) {
                header(HttpHeaders.Range, "bytes=0-${PROBE_BYTES - 1}")
                header(HttpHeaders.Accept, "*/*")
                header(HttpHeaders.AcceptEncoding, "identity")
                timeout {
                    requestTimeoutMillis = PROBE_TIMEOUT
                    connectTimeoutMillis = 5_000L
                    socketTimeoutMillis = PROBE_TIMEOUT
                }
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Throwable) {
            return null
        }

        val code = resp.status.value
        val channel = resp.bodyAsChannel()
        if (!resp.status.isSuccess()) {
            runCatching { channel.discard() }
            return null
        }
        val ct = resp.headers[HttpHeaders.ContentType].orEmpty().lowercase()
        if (ct.startsWith("text/html")) {
            runCatching { channel.discard() }
            return null
        }

        var total = -1L
        var rangeOk = false
        if (code == 206) {
            val cr = resp.headers[HttpHeaders.ContentRange]
            if (cr != null) {
                val declaredStart = cr.substringAfter("bytes ", "").substringBefore('-').trim().toLongOrNull()
                total = cr.substringAfterLast('/').trim().toLongOrNull() ?: -1L
                rangeOk = declaredStart == 0L && total > 0L
            }
        } else {
            total = resp.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: -1L
        }

        val buf = ByteArray(BUFFER)
        var got = 0L
        val deadline = began + PROBE_TIMEOUT
        try {
            while (got < PROBE_BYTES && currentTimeMillis() < deadline) {
                val r = channel.readAvailable(buf, 0, buf.size)
                if (r < 0) break
                if (r == 0) continue
                got += r
            }
        } catch (e: Throwable) {
            // 读到一半断：已读到的字节仍能反映速度
        } finally {
            runCatching { channel.discard() }
        }

        if (got < 64 * 1024) return null
        val elapsed = (currentTimeMillis() - began).coerceAtLeast(50L)
        return Probe(src, got * 1000L / elapsed, rangeOk, total)
    }

    // ───────────────────────────── 分段环形管道 ─────────────────────────────

    /** 并发数：按探测吞吐 + 用户线程数设置分档。不是越大越快。 */
    private fun workersFor(probeSpeed: Long): Int {
        // 并发数直接跟用户的「下载线程数」设置走（1..16，默认 16）。
        //
        // 之前按 256KB 探测速度分档，实际把并发压到了 3 路：探测值里含 TLS 握手和首字节
        // 等待，会把吞吐低估好几倍（日志里探针 150KB/s，3 路实测总速 2.7MB/s）。
        // 免费镜像多是「单连接限速」，多开几路才是提速的关键；段级重试已经兜住
        // 偶发的 connection abort，探测速度只作为日志参考。
        return threads().coerceIn(1, 32)
    }

    /**
     * 分段下载 + 收尾校验。
     *
     * [total] 必须来自服务端 Content-Range（真实总长），不是 GitHub 的声明值 ——
     * 声明值可能和镜像实际交付的不一致，拿它切段会错位。
     */
    private suspend fun segmentPipeline(
        task: DownloadTask,
        pool: List<DownloadSource>,
        temp: String,
        statePath: String,
        total: Long,
        workers: Int,
    ) {
        // 预分配：没有这一步，多个段同时 writeAt 会把文件撑破
        if (fileSize(temp) != total || fileSize(statePath) <= 0L) {
            val ok = runCatching {
                runCatching { deleteFile(temp) }
                val pre = DownloadFileSink(temp, append = false)
                pre.setLength(total)
                pre.close()
                true
            }.getOrDefault(false)
            if (!ok) throw IOException("无法预分配 $total B（存储空间不足？）")
            writeStateHeader(statePath, total)
        }

        val done = doneSegmentsOf(statePath)
        val pending = buildList {
            var off = 0L
            while (off < total) {
                val end = minOf(total - 1, off + TARGET_SEGMENT - 1)
                if (off !in done) add(Segment(off, end))
                off = end + 1
            }
        }.toMutableList()

        // 已完成的段计入初始进度
        val received = longArrayOf(done.sumOf { start ->
            val end = minOf(total - 1, start + TARGET_SEGMENT - 1)
            end - start + 1
        }.coerceAtMost(total))

        logToFile(
            "[dl] ${task.filename} 分段开始：$total B，${workers} 路并发，" +
                "待下 ${pending.size} 段（已完成 ${done.size} 段）",
        )
        patch(task.id) {
            it.copy(connections = workers, segmentsTotal = pending.size + done.size, segmentsDone = done.size)
        }

        val mutex = Mutex()
        val cursor = intArrayOf(0)

        val ticker = scope.launch {
            var last = received[0]
            var lastAt = currentTimeMillis()
            while (isActive) {
                // 对齐到系统（状态栏时钟）的整秒边界，避免 1s 定时器随处理耗时慢慢漂移
                delay(msToNextSecond())
                val cur = mutex.withLock { received[0] }
                val now = currentTimeMillis()
                val speed = (cur - last) * 1000L / (now - lastAt).coerceAtLeast(1)
                last = cur
                lastAt = now
                patch(task.id) {
                    it.copy(received = cur.coerceAtMost(total), size = total, speed = speed)
                }
                if (now / 1000L % 10L == 0L) {
                    logToFile(
                        "[dl] ${task.filename} 进度 ${(cur * 100 / total.coerceAtLeast(1))}% " +
                            "(${cur}/${total}) 速度 ${speed / 1024} KB/s",
                    )
                }
            }
        }

        // 每个源最近一次失败后的冷却截止时间；0 表示正常
        val cooldown = LongArray(pool.size)

        try {
            supervisorScope {
                List(workers.coerceAtLeast(1)) { worker ->
                    async(Dispatchers.Default) {
                        while (true) {
                            val seg = mutex.withLock {
                                if (cursor[0] >= pending.size) null else pending[cursor[0]++]
                            } ?: break
                            downloadSegmentWithRetry(task, pool, seg, temp, statePath, mutex, received, worker, cooldown)
                        }
                    }
                }.awaitAll()
            }
        } finally {
            ticker.cancel()
        }

        val got = mutex.withLock { received[0] }
        if (got != total) throw IOException("分段未完成：$got/$total B")

        val src = pool.first()
        val verdict = verifyArtifact(
            path = temp,
            expectedBytes = task.size.takeIf { it > 0 },
            actualSha256 = null,
            expectedSha256 = task.sha256,
            ext = DownloadVerify.extOf(task.filename),
        )
        if (!verdict.ok) {
            // 关键：清掉 temp 和 state。否则 done 段全在，下一个源会立刻「完成」→ 又校验不过
            clearDownload(temp, statePath)
            throw IOException(verdict.fatal ?: "交付校验未通过")
        }

        runCatching { deleteFile(statePath) }
        finish(task, temp, total, src, verdict.warning)
    }

    private class Segment(val start: Long, val end: Long) {
        var got: Long = 0L
    }

    /**
     * 一段的重试循环。
     *
     * 失败时换池里的下一个源 —— 但**只重下这一段**。这是整次重写最核心的一条：
     * 旧版一旦失败就删整包、换源、从 0 开始，285MB 的包遇到一次抖动就前功尽弃。
     */
    private suspend fun downloadSegmentWithRetry(
        task: DownloadTask,
        pool: List<DownloadSource>,
        seg: Segment,
        temp: String,
        statePath: String,
        mutex: Mutex,
        received: LongArray,
        preferred: Int,
        cooldown: LongArray,
    ) {
        var attempt = 0
        while (true) {
            // 起始源按 worker 轮询分配：16 路不再全部堆在同一个节点上。
            // 之前的写法第一次一律打 pool[0]，同一 host 16 条长连接，镜像一掐全断。
            val srcIndex = pickSource(pool.size, cooldown, preferred + attempt, currentTimeMillis())
            val src = pool[srcIndex]
            try {
                fetchSegmentRange(src, seg, temp, mutex, received)
                cooldown[srcIndex] = 0L
                appendDone(statePath, seg.start)
                patch(task.id) { it.copy(segmentsDone = it.segmentsDone + 1) }
                return
            } catch (c: CancellationException) {
                throw c
            } catch (e: Throwable) {
                attempt++
                logToFile(
                    "[dl] ${task.filename} 段 ${seg.start}-${seg.end} 第 $attempt 次失败（${src.mirror}）：" +
                        "${e.message ?: e::class.simpleName}",
                )
                if (attempt >= SEGMENT_RETRIES * pool.size.coerceAtLeast(1)) {
                    throw IOException("段 ${seg.start}-${seg.end} 重试 $attempt 次仍失败")
                }
                // 这个源冷却一会儿，后续尝试换别的节点；再加一点随机抖动，
                // 避免 16 个协程在同一毫秒一起去撞已经挂掉的节点
                cooldown[srcIndex] = currentTimeMillis() + minOf(30_000L, 1_500L * attempt)
                delay(250L * attempt + Random.nextLong(0L, 400L))
            }
        }
    }

    /**
     * 选一个源：从 [start] 开始轮转，优先用没在冷却的；全都在冷却就挑最早解冻的那个。
     */
    private fun pickSource(n: Int, cooldown: LongArray, start: Int, now: Long): Int {
        if (n <= 1) return 0
        var best = 0
        var bestUntil = Long.MAX_VALUE
        for (k in 0 until n) {
            val i = ((start % n) + n + k) % n
            val until = cooldown[i]
            if (until <= now) return i
            if (until < bestUntil) {
                bestUntil = until
                best = i
            }
        }
        return best
    }

    /** 距离下一个整秒（系统状态栏时钟的跳秒点）还有多少毫秒 */
    private fun msToNextSecond(): Long {
        val now = currentTimeMillis()
        return (1000L - now % 1000L).coerceIn(1L, 1000L)
    }

    private suspend fun fetchSegmentRange(
        src: DownloadSource,
        seg: Segment,
        temp: String,
        mutex: Mutex,
        received: LongArray,
    ) {
        val from = seg.start + seg.got  // 段内续传
        val resp = client.get(src.url) {
            header(HttpHeaders.Range, "bytes=$from-${seg.end}")
            header(HttpHeaders.Accept, "*/*")
            header(HttpHeaders.AcceptEncoding, "identity")
            timeout {
                requestTimeoutMillis = 86_400_000L
                connectTimeoutMillis = CONNECT_TIMEOUT
                socketTimeoutMillis = SEG_SOCKET_TIMEOUT
            }
        }
        val channel = resp.bodyAsChannel()
        if (resp.status.value != 206) {
            val snippet = peek(channel)
            throw IOException("段请求未返回 206（HTTP ${resp.status.value}）${if (snippet.isNotEmpty()) "：$snippet" else ""}")
        }
        val cr = resp.headers[HttpHeaders.ContentRange] ?: throw IOException("分段响应缺 Content-Range")
        val declaredStart = cr.substringAfter("bytes ", "").substringBefore('-').trim().toLongOrNull()
        if (declaredStart != from) throw IOException("段起点不符：期望 $from，服务端 $declaredStart")

        val sink = DownloadFileSink(temp, append = true)
        try {
            var pos = from
            var lastAt = currentTimeMillis()
            val buf = ByteArray(BUFFER)
            while (pos <= seg.end) {
                currentCoroutineContext().ensureActive()
                val room = minOf(buf.size.toLong(), seg.end - pos + 1).toInt()
                val r = channel.readAvailable(buf, 0, room)
                if (r < 0) break
                if (r == 0) {
                    if (currentTimeMillis() - lastAt > SEG_SOCKET_TIMEOUT) throw IOException("段内 ${SEG_SOCKET_TIMEOUT / 1000}s 无数据")
                    continue
                }
                sink.writeAt(pos, buf, r)
                pos += r
                lastAt = currentTimeMillis()
                mutex.withLock {
                    received[0] += r
                    seg.got += r
                }
            }
            sink.flush()
            if (pos <= seg.end) throw IOException("段短了 ${seg.end - pos + 1} B")
        } finally {
            sink.close()
        }
    }

    // ───────────────────────────── 单流兜底 ─────────────────────────────

    /**
     * 单连接从头下完（不支持 Range 的源，或探测全失败后的兜底）。
     *
     * 保留老逻辑里被验证有效的部分：身份编码、HTML 错误页识别、长度断言。
     */
    private suspend fun fetchStreamOnce(
        task: DownloadTask,
        src: DownloadSource,
        temp: String,
        expectTotal: Long,
    ) {
        runCatching { deleteFile(temp) }
        val began = currentTimeMillis()
        val resp = client.get(src.url) {
            header(HttpHeaders.Accept, "*/*")
            header(HttpHeaders.AcceptEncoding, "identity")
            timeout {
                requestTimeoutMillis = 86_400_000L
                connectTimeoutMillis = CONNECT_TIMEOUT
                socketTimeoutMillis = STREAM_FIRST_BYTE
            }
        }
        val channel = resp.bodyAsChannel()
        val code = resp.status.value
        val ct = resp.headers[HttpHeaders.ContentType].orEmpty().lowercase()
        if (!resp.status.isSuccess()) {
            val snippet = peek(channel)
            throw IOException("HTTP $code${if (snippet.isNotEmpty()) "：$snippet" else ""}")
        }
        if (ct.startsWith("text/html")) {
            val snippet = peek(channel)
            throw IOException("节点回了网页而不是包体${if (snippet.isNotEmpty()) "：$snippet" else ""}")
        }
        val total = resp.headers[HttpHeaders.ContentLength]?.toLongOrNull()
            ?: expectTotal.takeIf { it > 0 } ?: -1L

        val sink = DownloadFileSink(temp, append = false)
        var received = 0L
        var last = 0L
        var lastAt = currentTimeMillis()
        var firstAt = 0L
        try {
            val buf = ByteArray(BUFFER)
            while (true) {
                currentCoroutineContext().ensureActive()
                val r = channel.readAvailable(buf, 0, buf.size)
                if (r < 0) break
                if (r == 0) {
                    val now = currentTimeMillis()
                    if (firstAt == 0L && now - began > STREAM_FIRST_BYTE) throw IOException("${STREAM_FIRST_BYTE / 1000}s 内没收到数据")
                    if (firstAt > 0L && now - lastAt > STREAM_STALL) throw IOException("传输停滞 ${STREAM_STALL / 1000}s")
                    continue
                }
                if (firstAt == 0L) firstAt = currentTimeMillis()
                sink.write(buf, r)
                received += r
                if (total > 0 && received > total) throw IOException("收到 $received B，超出声明总长 $total B")
                val now = currentTimeMillis()
                if (now / 1000L != lastAt / 1000L) {
                    val speed = (received - last) * 1000L / (now - lastAt).coerceAtLeast(1)
                    patch(task.id) { it.copy(received = received, size = if (total > 0) total else received, speed = speed) }
                    last = received
                    lastAt = now
                }
            }
            sink.flush()
        } finally {
            sink.close()
        }

        if (total > 0 && received != total) throw IOException("传输不完整：应为 $total B，实收 $received B")
        val verdict = verifyArtifact(
            path = temp,
            expectedBytes = task.size.takeIf { it > 0 },
            actualSha256 = null,
            expectedSha256 = task.sha256,
            ext = DownloadVerify.extOf(task.filename),
        )
        if (!verdict.ok) {
            clearDownload(temp, statePathOf(temp))
            throw IOException(verdict.fatal ?: "交付校验未通过")
        }
        runCatching { deleteFile(statePathOf(temp)) }
        finish(task, temp, received, src, verdict.warning)
    }

    private suspend fun peek(channel: ByteReadChannel): String {
        val buf = ByteArray(300)
        var off = 0
        while (off < buf.size) {
            val r = channel.readAvailable(buf, off, buf.size - off)
            if (r < 0) break
            off += r
        }
        runCatching { channel.discard() }
        return buf.copyOf(off).decodeToString().replace(Regex("\\s+"), " ").trim().take(160)
    }

    // ───────────────────────────── 收尾 ─────────────────────────────

    private fun finish(task: DownloadTask, temp: String, bytes: Long, src: DownloadSource, warning: String?) {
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
}
