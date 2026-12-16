package com.octojet.app.platform

import com.octojet.app.models.DownloadSource
import com.octojet.app.models.DownloadTask
import com.octojet.app.models.TaskStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Android 端下载引擎：内置 Gopeed 原生核心（libgopeed.so）负责真正的下载调度。
 *
 * Kotlin 侧只做三件事：
 *  1. 通过本地 REST API（127.0.0.1:随机端口）创建/暂停/继续/删除任务；
 *  2. 轮询任务进度，折算成界面需要的 received / speed / size；
 *  3. Gopeed 报错时换下一个源重试，完成后做交付校验并发布到系统下载目录。
 */
class GopeedDownloadEngine(
    private val downloadDir: String,
    private val threads: () -> Int,
) : DownloadEngine {

    private val _tasks = MutableStateFlow<Map<String, DownloadTask>>(emptyMap())
    override val tasks: StateFlow<Map<String, DownloadTask>> = _tasks

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = mutableMapOf<String, Job>()

    /** 平台任务 id -> Gopeed 任务 id */
    private val remoteIds = mutableMapOf<String, String>()

    /** 当前尝试到第几个源（用于换源重试） */
    private val sourceIndex = mutableMapOf<String, Int>()

    private val baseUrl: String get() = "http://127.0.0.1:${GopeedCore.port}"

    init {
        // 核心会把上次进程遗留的任务从 bbolt 读回来（暂停态）。它们的文件还在 staging 里，
        // 若不清掉，新任务遇到同名文件会被 Gopeed 自动改名成「xxx (1).apk」，
        // 而这边仍按原名校验 → 永远 sha256 不符、换源重下。
        // 界面任务本身不跨进程持久化，这里直接清空核心任务列表并连带删除残留文件。
        runCatching { purgeAllRemoteTasks() }
    }

    // ───────────────────────────── 小工具 ─────────────────────────────

    /** 删掉 staging 里与 [filename] 同名以及 Gopeed 自动改名产生的「stem (N).ext」残留 */
    private fun deleteStagingVariants(filename: String) {
        runCatching {
            val dir = File(downloadDir)
            val dot = filename.lastIndexOf('.')
            val stem = if (dot > 0) filename.substring(0, dot) else filename
            val ext = if (dot > 0) filename.substring(dot) else ""
            val re = Regex("^" + Regex.escape(stem) + "( \\(\\d+\\))*" + Regex.escape(ext) + "$")
            dir.listFiles()?.forEach { f ->
                if (f.isFile && re.matches(f.name)) runCatching { f.delete() }
            }
        }
    }

    private fun remoteOpts(remote: JSONObject?): Pair<String, String> {
        val opts = remote?.optJSONObject("meta")?.optJSONObject("opts")
        return (opts?.optString("path", "").orEmpty()) to (opts?.optString("name", "").orEmpty())
    }

    /** Gopeed 任务实际落盘路径（自动改名后 opts.name 会变成「xxx (1).apk」） */
    private fun remoteFilePath(remote: JSONObject?, fallback: String): String {
        val (path, name) = remoteOpts(remote)
        return if (path.isNotBlank() && name.isNotBlank()) joinPath(path, name) else fallback
    }

    private fun listRemoteTasks(): List<JSONObject> = runCatching {
        val resp = request("GET", "/api/v1/tasks")
        val arr = resp.opt("data") as? JSONArray ?: return emptyList()
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }.getOrDefault(emptyList())

    private fun purgeAllRemoteTasks() {
        listRemoteTasks().forEach { t ->
            val id = t.optString("id", "")
            if (id.isNotBlank()) deleteRemote(id)
        }
    }

    /** 只清掉写同一文件名（含 (1)/(2) 变体）的遗留任务，避免 Gopeed 自动改名 */
    private fun purgeRemoteTasksFor(filename: String) {
        val dot = filename.lastIndexOf('.')
        val stem = if (dot > 0) filename.substring(0, dot) else filename
        val ext = if (dot > 0) filename.substring(dot) else ""
        val re = Regex("^" + Regex.escape(stem) + "( \\(\\d+\\))*" + Regex.escape(ext) + "$")
        listRemoteTasks().forEach { t ->
            val (_, name) = remoteOpts(t)
            val id = t.optString("id", "")
            if (id.isNotBlank() && name.isNotBlank() && re.matches(name)) deleteRemote(id)
        }
    }

    private fun patch(id: String, f: (DownloadTask) -> DownloadTask) {
        _tasks.update { m -> m[id]?.let { m + (id to f(it)) } ?: m }
    }

    private fun sourcesOf(task: DownloadTask): List<DownloadSource> = buildList {
        if (task.url.startsWith("http")) add(DownloadSource(task.url, task.mirror))
        task.alternatives.forEach { if (it.url.startsWith("http")) add(it) }
    }.distinctBy { it.url }

    private fun localPathOf(filename: String): String = joinPath(downloadDir, filename)

    // ───────────────────────────── REST ─────────────────────────────

    private fun request(method: String, path: String, body: String? = null): JSONObject {
        val conn = (URL(baseUrl + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 5000
            readTimeout = 8000
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
        }
        // 不调用 disconnect()：保持本机 127.0.0.1 的 keep-alive 连接复用，
        // 避免每秒轮询都新建一次 socket（省掉握手与系统唤醒开销）。
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (text.isBlank()) return JSONObject().put("code", if (code in 200..299) 0 else code)
        return JSONObject(text)
    }

    private fun createRemoteTask(task: DownloadTask, source: DownloadSource): String? {
        // 先清掉上一次失败留下的同名文件，否则 Gopeed 会自动改名为「xxx (1).apk」。
        // 同时清掉同名变体和仍指向该文件的核心遗留任务，确保新任务落盘名就是 task.filename。
        purgeRemoteTasksFor(task.filename)
        deleteStagingVariants(task.filename)

        val conns = threads().coerceIn(1, 32)
        val body = JSONObject().apply {
            put("req", JSONObject().apply {
                put("url", source.url)
                put("extra", JSONObject().apply {
                    put("method", "GET")
                    put("header", JSONObject().apply { put("Accept-Encoding", "identity") })
                })
            })
            put("opts", JSONObject().apply {
                put("name", task.filename)
                put("path", downloadDir)
                put("extra", JSONObject().apply { put("connections", conns) })
            })
        }
        val resp = request("POST", "/api/v1/tasks", body.toString())
        val code = resp.optInt("code", -1)
        val data = resp.opt("data")
        if (code != 0 || data == null || data == JSONObject.NULL) {
            val msg = resp.optString("msg", "create task failed")
            throw IllegalStateException("Gopeed 创建任务失败：$msg")
        }
        return data.toString()
    }

    private fun remoteTask(rid: String): JSONObject? {
        return try {
            val resp = request("GET", "/api/v1/tasks/$rid")
            if (resp.optInt("code", -1) != 0) null
            else resp.opt("data")?.takeIf { it is JSONObject } as? JSONObject
        } catch (e: Throwable) {
            null
        }
    }

    private fun pauseRemote(rid: String) {
        runCatching { request("PUT", "/api/v1/tasks/$rid/pause") }
    }

    private fun continueRemote(rid: String) {
        runCatching { request("PUT", "/api/v1/tasks/$rid/continue") }
    }

    private fun deleteRemote(rid: String) {
        runCatching { request("DELETE", "/api/v1/tasks/$rid?force=true") }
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
        val running = _tasks.value.values.firstOrNull {
            it.id != safe.id && it.filename == safe.filename &&
                (it.status == TaskStatus.Downloading || it.status == TaskStatus.Paused)
        }
        if (running != null) {
            logToFile("[gopeed] ${safe.filename} 已有同名任务（${running.id}），复用")
            return
        }
        _tasks.update { it + (safe.id to safe) }
        sourceIndex[safe.id] = 0
        logToFile(
            "[gopeed] ${safe.filename} 开始：首选 ${safe.mirror}，备用 ${safe.alternatives.size} 个，声明大小 ${safe.size} B",
        )
        launchRunner(safe.id)
    }

    override suspend fun pause(id: String) {
        jobs[id]?.cancel()
        jobs.remove(id)
        remoteIds[id]?.let { pauseRemote(it) }
        patch(id) { it.copy(status = TaskStatus.Paused, speed = 0) }
        logToFile("[gopeed] ${_tasks.value[id]?.filename} 暂停")
    }

    override suspend fun resume(id: String) {
        val t = _tasks.value[id] ?: return
        val rid = remoteIds[id]
        if (rid != null && remoteTask(rid) != null) {
            patch(id) { it.copy(status = TaskStatus.Downloading, speed = 0, error = "") }
            continueRemote(rid)
            launchRunner(id)
        } else {
            // 没有可恢复的 Gopeed 任务：从头开始（源索引保留，继续从当前源试）
            patch(id) { it.copy(status = TaskStatus.Downloading, speed = 0, error = "") }
            launchRunner(id)
        }
        logToFile("[gopeed] ${t.filename} 继续")
    }

    override suspend fun remove(id: String) {
        jobs.remove(id)?.cancel()
        remoteIds.remove(id)?.let { deleteRemote(it) }
        _tasks.value[id]?.let { t ->
            runCatching { deleteFile(localPathOf(t.filename)) }
            runCatching { if (t.path.isNotBlank()) deleteFile(t.path) }
            runCatching { if (t.publicPath.isNotBlank()) deleteFile(t.publicPath) }
        }
        sourceIndex.remove(id)
        _tasks.update { it - id }
    }

    override fun open(id: String) {
        val t = _tasks.value[id] ?: return
        val path = t.path.ifBlank { localPathOf(t.filename) }
        if (fileSize(path) <= 0L) {
            logToFile("[gopeed] open: 文件不存在：$path")
            return
        }
        val isApk = t.filename.endsWith(".apk", ignoreCase = true)
        if (!installOrOpenFile(path, isApk)) openUrl("file://$path")
    }

    // ───────────────────────────── 运行与换源 ─────────────────────────────

    private fun launchRunner(id: String) {
        jobs.remove(id)?.cancel()
        val job = scope.launch {
            try {
                runTask(id)
            } catch (c: CancellationException) {
                throw c
            } catch (e: Throwable) {
                logToFile("[gopeed] 任务异常：${e.javaClass.simpleName}: ${e.message}")
                patch(id) { it.copy(status = TaskStatus.Error, speed = 0, error = "下载异常：${e.message ?: e.javaClass.simpleName}") }
            } finally {
                jobs.remove(id)
            }
        }
        jobs[id] = job
    }

    private suspend fun runTask(id: String) {
        val base = _tasks.value[id] ?: return
        val sources = sourcesOf(base)
        if (sources.isEmpty()) {
            patch(id) { it.copy(status = TaskStatus.Error, speed = 0, error = "没有可用链接") }
            return
        }
        var idx = sourceIndex[id] ?: 0
        var lastError = "没有可用链接"

        while (idx < sources.size) {
            currentCoroutineContext().ensureActive()
            val task = _tasks.value[id] ?: return
            val src = sources[idx]
            // 先记下当前正在用的源；只有失败后才 +1，暂停/恢复时仍用同一个源
            sourceIndex[id] = idx

            // 已存在的 Gopeed 任务（可能是恢复）：直接接着跑
            var rid = remoteIds[id]?.takeIf { remoteTask(it) != null }
            val reused = rid != null
            if (rid == null) {
                val created = try {
                    createRemoteTask(task, src)
                } catch (e: Throwable) {
                    lastError = "${src.mirror}: ${e.message}"
                    logToFile("[gopeed] ${task.filename} 创建失败（${src.mirror}）：$lastError")
                    null
                }
                if (created == null) {
                    idx++
                    sourceIndex[id] = idx
                    continue
                }
                rid = created
                remoteIds[id] = created
            }

            patch(id) {
                it.copy(
                    status = TaskStatus.Downloading,
                    received = if (reused) it.received else 0,
                    speed = 0,
                    size = it.size,
                    attempt = idx,
                    totalAttempts = sources.size,
                    mirror = src.mirror,
                    error = "",
                )
            }
            logToFile("[gopeed] ${task.filename} 第 $idx/${sources.size} 个源：${src.mirror}")

            val outcome = watch(id, rid, task, src)
            when (outcome) {
                WatchOutcome.DONE -> return
                WatchOutcome.PAUSED -> return
                WatchOutcome.FAILED -> {
                    lastError = _tasks.value[id]?.error?.ifBlank { lastError } ?: lastError
                    // 彻底删掉这次失败的 Gopeed 任务和残留文件（含 (1) 这类改名变体），换下一个源
                    remoteIds.remove(id)
                    deleteRemote(rid)
                    deleteStagingVariants(task.filename)
                    idx++
                    sourceIndex[id] = idx
                }
            }
        }

        patch(id) {
            it.copy(
                status = TaskStatus.Error,
                speed = 0,
                error = "全部 ${sources.size} 个源都失败（最后：$lastError）",
            )
        }
    }

    private enum class WatchOutcome { DONE, PAUSED, FAILED }

    /** 轮询一个 Gopeed 任务直到完成、失败或用户暂停 */
    private suspend fun watch(id: String, rid: String, task: DownloadTask, src: DownloadSource): WatchOutcome {
        val fallbackTemp = localPathOf(task.filename)
        var lastReceived = 0L
        var lastAt = currentTimeMillis()
        var speed = 0L
        var lastStatus = ""

        while (true) {
            currentCoroutineContext().ensureActive()
            if (_tasks.value[id]?.status == TaskStatus.Paused) return WatchOutcome.PAUSED

            val remote = remoteTask(rid)
            if (remote == null) {
                patch(id) { it.copy(error = "${src.mirror}: Gopeed 任务不存在") }
                return WatchOutcome.FAILED
            }

            val status = remote.optString("status", "")
            val progress = remote.optJSONObject("progress")
            val downloaded = progress?.optLong("downloaded", 0L) ?: 0L
            val meta = remote.optJSONObject("meta")
            val res = meta?.optJSONObject("res")
            val total = res?.optLong("size", 0L) ?: 0L
            val now = currentTimeMillis()
            if (status != lastStatus) {
                lastStatus = status
                logToFile("[gopeed] ${task.filename} 状态 -> $status (${src.mirror})")
            }

            val effectiveTotal = total.takeIf { it > 0 } ?: task.size
            if (now - lastAt >= 900L) {
                speed = ((downloaded - lastReceived).coerceAtLeast(0L)) * 1000L / (now - lastAt).coerceAtLeast(1L)
                lastReceived = downloaded
                lastAt = now
            }

            if (status == "done") {
                // 以 Gopeed 实际落盘路径为准：若它因重名自动改成「xxx (1).apk」，
                // 也必须校验真正下载出来的那个文件，而不是旧的同名文件。
                val temp = remoteFilePath(remote, fallbackTemp)
                patch(id) {
                    it.copy(
                        received = effectiveTotal.takeIf { s -> s > 0 } ?: downloaded,
                        size = effectiveTotal.takeIf { s -> s > 0 } ?: downloaded,
                        speed = 0,
                    )
                }
                return finishVerified(id, task, src, temp)
            }
            if (status == "error") {
                val msg = remote.optString("error", "").ifBlank { "Gopeed 报错" }
                patch(id) { it.copy(error = "${src.mirror}: $msg", speed = 0) }
                return WatchOutcome.FAILED
            }
            if (status == "pause") {
                patch(id) { it.copy(status = TaskStatus.Paused, speed = 0) }
                return WatchOutcome.PAUSED
            }

            patch(id) {
                it.copy(
                    status = TaskStatus.Downloading,
                    received = downloaded.coerceAtLeast(0L),
                    size = effectiveTotal.takeIf { s -> s > 0 } ?: downloaded,
                    speed = speed,
                )
            }
            // 对齐系统时钟的整秒边界再查：和 Gopeed 的 1s 刷新对拍，避免无意义的高频唤醒
            // 息屏时界面没人看，降到 2 秒一次，把 CPU 唤醒频率减半
            if (screenInteractive()) delay(msToNextSecond()) else delay(2000L)
        }
    }

    /** 下载完成后做交付校验；不合格就删掉并返回 FAILED 让外层换源 */
    private suspend fun finishVerified(id: String, task: DownloadTask, src: DownloadSource, temp: String): WatchOutcome {
        val verdict = try {
            verifyArtifact(
                path = temp,
                expectedBytes = task.size.takeIf { it > 0 },
                actualSha256 = null,
                expectedSha256 = task.sha256,
                ext = DownloadVerify.extOf(task.filename),
            )
        } catch (e: Throwable) {
            VerifyResult(fatal = "校验异常：${e.message ?: e.javaClass.simpleName}", bytes = 0L)
        }
        if (!verdict.ok) {
            logToFile("[gopeed] ${task.filename} 校验失败：${verdict.fatal}（${src.mirror}），换下一个源")
            patch(id) { it.copy(error = verdict.fatal ?: "交付校验未通过", speed = 0) }
            return WatchOutcome.FAILED
        }

        val bytes = fileSize(temp)
        val publicPath = runCatching { publishDownloadedFile(temp, task.filename) }.getOrNull()
        remoteIds.remove(id)
        patch(id) {
            it.copy(
                status = TaskStatus.Done,
                received = bytes,
                size = bytes,
                speed = 0,
                path = temp,
                publicPath = publicPath ?: "",
                mirror = src.mirror,
                verified = true,
                note = verdict.warning ?: "",
                error = "",
                finishedAt = currentTimeMillis(),
            )
        }
        logToFile("[gopeed] ${task.filename} 完成：$bytes B，来源 ${src.mirror}${verdict.warning?.let { w -> "，$w" } ?: ""}")
        return WatchOutcome.DONE
    }

    /** 距离下一个整秒（状态栏时钟跳秒点）还有多少毫秒 */
    private fun msToNextSecond(): Long {
        val now = currentTimeMillis()
        return (1000L - now % 1000L).coerceIn(1L, 1000L)
    }

    /** 屏幕是否亮着（息屏后降低轮询频率，省电） */
    private fun screenInteractive(): Boolean = runCatching {
        val ctx = AppContextHolder.appContext
        val pm = ctx.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
        pm.isInteractive
    }.getOrDefault(true)
}
