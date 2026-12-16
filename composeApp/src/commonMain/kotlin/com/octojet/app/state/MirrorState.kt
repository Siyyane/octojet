package com.octojet.app.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.octojet.app.data.Settings
import com.octojet.app.models.DownloadSource
import com.octojet.app.models.Mirror
import com.octojet.app.models.MirrorState
import com.octojet.app.platform.currentTimeMillis
import com.octojet.app.platform.logToFile
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.utils.io.discard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import com.octojet.app.platform.decodeBrotli
import com.octojet.app.platform.decodeGzip
import com.octojet.app.platform.decodeDeflate
import io.ktor.utils.io.readAvailable

/**
 * 抓取结果。
 *
 * 以前只返回一个 Int，界面只能显示「没抓到镜像地址」——
 * 页面打不开、页面 404、页面里真没有地址、抓到了但实测全不通，四种情况被压成同一句话，
 * 用户没法判断是地址填错了还是节点烂了。现在把这四种分开。
 */
data class CrawlOutcome(
    val added: Int,
    val found: Int,
    val message: String,
    val ok: Boolean,
)

/** 镜像节点管理 */
class MirrorState(private val settings: Settings) {
    var mirrors by mutableStateOf(settings.loadMirrors())
    var threads by mutableStateOf(settings.threads)
    var probing by mutableStateOf(false)
    var crawling by mutableStateOf(false)

    /** 测速进度：已完成 / 总数，用于界面上给一条真实进度 */
    var probeDone by mutableStateOf(0)
    var probeTotal by mutableStateOf(0)

    init {
        // 首次启动播种默认镜像（用户清空后不再塞回）
        if (!settings.mirrorsSeeded) {
            mirrors = defaultMirrors()
            settings.saveMirrors(mirrors)
            settings.mirrorsSeeded = true
        }
    }

    fun toggle(id: String) {
        mirrors = mirrors.map { if (it.id == id) it.copy(enabled = !it.enabled) else it }
        persist()
    }

    fun remove(id: String) {
        mirrors = mirrors.filterNot { it.id == id }
        persist()
    }

    /** 多选删除 */
    fun removeMany(ids: Set<String>) {
        if (ids.isEmpty()) return
        mirrors = mirrors.filterNot { it.id in ids }
        persist()
    }

    /* ================= 从网页抓取 ================= */

    /**
     * 从网页抓取镜像地址并导入。
     *
     * 这里踩过两个坑，都在日志里留了案发记录：
     *
     *  1. **闪退**。`SSLPeerUnverifiedException: Hostname www.gitclone.com not verified`
     *     不是我们的协程抛的，是 Ktor 自己那条读 body 的协程抛的：
     *     拿到响应后如果直接 `return` 不读 body，或者读一半就 `client.close()`，
     *     悬挂的读协程会在连接被掐时把异常抛到主线程 → 全局 handler 记一条 CRASH → App 没了。
     *     所以现在：每条响应都读完整（或显式 discard），客户端只在全部收尾后再关。
     *
     *  2. **无结果**。旧逻辑要求候选 host 含 gh/proxy 等字样、路径必须为空、还得实测通过，
     *     任一条不满足就整体返回 0。现在：候选放宽（含 plain text / 裸域名），
     *     实测不过也按「未测速」导入，让用户自己点一次测速，而不是干脆什么都不给。
     */
    suspend fun crawl(url: String): CrawlOutcome = withContext(Dispatchers.Default) {
        if (crawling) return@withContext CrawlOutcome(0, 0, "正在抓取，稍等", false)
        val target = normalizePageUrl(url)
            ?: return@withContext CrawlOutcome(0, 0, "地址无效，例如 https://gh-proxy.com", false)

        val client = runCatching { crawlerClient() }.getOrNull()
            ?: return@withContext CrawlOutcome(0, 0, "网络组件初始化失败，重启 App 再试", false)

        crawling = true
        val startedAt = currentTimeMillis()
        try {
            val page = runCatching { fetchPage(client, target) }.getOrElse { e ->
                if (e is CancellationException) throw e
                logToFile("[node] 抓取 $target 失败：${e::class.simpleName}: ${e.message}")
                return@withContext CrawlOutcome(0, 0, "页面打不开：${shortReason(e)}", false)
            }
            val (code, html) = page
            if (code == 0) {
                return@withContext CrawlOutcome(0, 0, "页面打不开：没有响应", false)
            }
            if (code >= 400) {
                logToFile("[node] 抓取 $target 失败：HTTP $code")
                return@withContext CrawlOutcome(0, 0, "页面返回 HTTP $code，换个地址试试", false)
            }
            if (html.isBlank()) {
                return@withContext CrawlOutcome(0, 0, "页面是空的，没有可解析内容", false)
            }

            val pageHost = hostOf(target) ?: ""
            val known = mirrors.map { it.prefix.trim().trimEnd('/') }.toSet()
            val candidates = extractCandidates(html, pageHost, known)
            if (candidates.isEmpty()) {
                logToFile("[node] 抓取 $target：页面里没找到镜像地址（${html.length} 字符）")
                return@withContext CrawlOutcome(0, 0, "页面里没找到镜像地址，试试镜像列表页", false)
            }

            val verified = verifyNodes(client, candidates)
            val toImport = if (verified.isEmpty()) candidates else verified
            val added = addBatch(toImport.joinToString("\n"))
            val unverified = verified.isEmpty()
            logToFile(
                "[node] 抓取 $target：候选 ${candidates.size}，实测通过 ${verified.size}，" +
                    "导入 $added（${currentTimeMillis() - startedAt}ms）",
            )
            CrawlOutcome(
                added = added,
                found = candidates.size,
                message = when {
                    added <= 0 -> "候选都在列表里了，没有新节点"
                    unverified -> "抓到 $added 个地址，实测都不通，已按「未测速」导入"
                    else -> "抓取到 $added 个可用镜像，待测速"
                },
                ok = added > 0,
            )        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            // 兜到底：抓取是纯附加功能，任何异常都不该让界面或无底洞地崩
            logToFile("[node] 抓取异常：${t::class.simpleName}: ${t.message}")
            CrawlOutcome(0, 0, "抓取出错：${shortReason(t)}", false)
        } finally {
            crawling = false
            runCatching { client.close() }
        }
    }

    /** 抓取用的客户端：不自动跟随跳转，由我们自己逐跳读 body，避免悬挂的读协程 */
    private fun crawlerClient(): HttpClient = com.octojet.app.platform.createDohAwareHttpClient {
        expectSuccess = false
        followRedirects = false
        install(HttpTimeout) {
            requestTimeoutMillis = 12_000
            connectTimeoutMillis = 6_000
            socketTimeoutMillis = 12_000
        }
    }

    /**
     * 取页面正文：手工跟最多 4 跳。
     *
     * 每跳都 `bodyAsText()` 把正文读干净——Ktor 的响应 body 是独立协程写的，
     * 拿到响应却不读，连接一断它就把异常抛到调用线程；这里读干净再走下一跳，链路始终干净。
     */
    private suspend fun fetchPage(client: HttpClient, url: String): Pair<Int, String> {
        var current = url
        var hops = 0
        var lastError: Throwable? = null
        while (hops < 4) {
            hops++
            val resp = try {
                client.get(current) {
                    header(HttpHeaders.Accept, "text/html,application/xhtml+xml,*/*;q=0.8")
                    header(HttpHeaders.UserAgent, "Mozilla/5.0 (Linux; Android 14) OctoJet/1.0")
                    header(HttpHeaders.AcceptEncoding, "identity")
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                lastError = e
                // 证书只签了 www./裸域其中一边时（gitclone.com 就是），换另一种写法重试一次
                val alt = altHostFor(current, e.message)
                if (alt != null && alt != current) {
                    current = alt
                    continue
                }
                throw e
            }
            val code = resp.status.value
            // 必须自己按 Content-Encoding 解。
            // Ktor 2.x 只认识 gzip / deflate，而 git.hiwiki.org 这类站点会**无视**
            // Accept-Encoding: identity 照样回 content-encoding: br。此时 bodyAsText()
            // 拿到的是未解压的 brotli 字节，按 UTF-8 解出来就是一串替换字符或空串，
            // 于是界面显示「页面是空的，没有可解析内容」。
            val body = runCatching { readText(resp) }.getOrElse { e ->
                if (e is CancellationException) throw e
                lastError = e
                ""
            }
            if (code in 300..399) {
                val loc = resp.headers[HttpHeaders.Location]
                if (!loc.isNullOrBlank()) {
                    current = absolutize(current, loc)
                    continue
                }
            }
            return code to body
        }
        lastError?.let { throw it }
        return 0 to ""
    }

    /**
     * 读响应正文并按 `Content-Encoding` 解码。
     *
     * 先拿原始字节，再交给平台层解 gzip / deflate / br。
     * 不直接 `bodyAsText()` 的原因见 [fetchPage] 里那段说明：
     * 服务端可能无视 `identity` 强行回 brotli，而 Ktor 2.x 只会解 gzip，
     * 未解压的字节按 UTF-8 读出来就是空串 —— 界面于是显示「页面是空的」。
     */
    private suspend fun readText(resp: io.ktor.client.statement.HttpResponse): String {
        val encoding = resp.headers[HttpHeaders.ContentEncoding].orEmpty().lowercase().trim()
        val raw = readAllBytes(resp.bodyAsChannel())
        if (raw.isEmpty()) return ""

        val byHeader = when {
            encoding.contains("br") -> decodeBrotli(raw)
            encoding.contains("gzip") -> decodeGzip(raw)
            encoding.contains("deflate") -> decodeDeflate(raw)
            else -> null
        }
        // 兜底：没声明编码（或声明了但我们没解出来）时，按字节头再猜一次
        val decoded = byHeader ?: guessAndDecode(raw)
        return decoded.decodeToString()
    }

    /** 把 channel 读干净：Ktor 的 body 由独立协程投递，不读完连接没法复用 */
    private suspend fun readAllBytes(channel: io.ktor.utils.io.ByteReadChannel): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val r = channel.readAvailable(buf, 0, buf.size)
            if (r < 0) break
            if (r == 0) continue
            out.write(buf, 0, r)
        }
        return out.toByteArray()
    }

    /** 无声明编码时的补救：gzip 有固定魔数 1f 8b；其余不是明文 `<` 就试 brotli */
    private fun guessAndDecode(raw: ByteArray): ByteArray {
        if (raw.size < 4) return raw
        if (raw[0] == 0x1f.toByte() && raw[1] == 0x8b.toByte()) {
            decodeGzip(raw)?.let { return it }
        }
        // 明文 HTML 开头是 '<'；不是就当压缩流再试一把
        if (raw[0] != '<'.code.toByte()) {
            decodeBrotli(raw)?.let { return it }
        }
        return raw
    }

    /** 候选提取：网页里的绝对 URL + 裸域名（镜像列表很多是纯文本/代码块里贴的） */
    private fun extractCandidates(html: String, pageHost: String, known: Set<String>): List<String> {
        // HTML 里 JSON 常见 `https:\/\/`，实体里常见 `&amp;`，先还原再解析
        val text = html.replace("\\/", "/").replace("&amp;", "&")

        val found = linkedMapOf<String, String>()

        // ① 结构化清单优先：Nuxt / Next 这类站点把节点表放在 window.__NUXT__ 之类的 JS 对象里，
        //    纯文本正则能扫到域名但会被整页导航链接淹没。先精确取这批，命中就不再往下扫。
        structuredNodeHosts(text).forEach { host ->
            val norm = normalizePrefix("https://$host") ?: return@forEach
            found.putIfAbsent(host, norm)
        }
        if (found.isNotEmpty()) {
            return found.entries
                .filter { it.key.substringBefore(':') != pageHost }
                .filter { it.value.trimEnd('/') !in known }
                .map { it.value }
                .distinct()
                .take(MAX_CRAWL_CANDIDATES)
        }

        Regex("""https?://[A-Za-z0-9.\-]+(?::\d{2,5})?[^\s"'<>()\[\]{}\\|^`]*""").findAll(text).forEach { m ->
            val norm = normalizePrefix(m.value) ?: return@forEach
            val host = norm.removePrefix("https://").removePrefix("http://").trimEnd('/')
            if (looksLikeMirror(host)) found.putIfAbsent(host, norm)
        }

        Regex(
            """(?<![A-Za-z0-9.\-])((?:[A-Za-z0-9](?:[A-Za-z0-9\-]*[A-Za-z0-9])?\.)+""" +
                """(?:com|net|org|io|top|cc|dev|cn|me|xyz|site|link|info|app|fun|tk|ml|ga))(?![\w-])""",
        ).findAll(text).forEach { m ->
            val host = m.value.lowercase()
            if (looksLikeMirror(host)) {
                val norm = normalizePrefix("https://$host") ?: return@forEach
                found.putIfAbsent(host, norm)
            }
        }

        return found.entries
            .filter { it.key.substringBefore(':') != pageHost }
            .filter { it.value.trimEnd('/') !in known }
            .map { it.value }
            .distinct()
            .take(MAX_CRAWL_CANDIDATES)
    }

    /**
     * 从页面里找「节点清单」这类结构化数组。
     *
     * git.hiwiki.org 的镜像页就是 Nuxt：节点整批放在
     * `config.public.proxyNodeKeys:["ghproxy.imciel.com","gh.ddlc.top",...]`
     * 里，一共 66 条。
     *
     * 这里**不套** [looksLikeMirror] 的命名启发式：那份启发式是为「从任意网页里瞎扫」准备的，
     * 而结构化清单是站点自己维护的，`tvv.tw`、`cdn.akaere.online`、`g.z321.cc.cd` 这些
     * 名字里既没有 gh 也没有 proxy 的站点恰恰都是能用的，套上去会白白砍掉一半可用节点。
     * 只排除明确的非加速器域名和页面自身域名。
     */
    private fun structuredNodeHosts(text: String): List<String> {
        // 先找语义明确的字段名；找不到再退到通用的 nodes
        val specific = Regex(
            """(?:proxyNodeKeys|nodeKeys|mirrorKeys|proxyNodes|mirrorNodes|proxyList|mirrorList)\s*:\s*\[([^\]]{10,40000})]""",
            RegexOption.IGNORE_CASE,
        )
        val generic = Regex("""\bnodes\s*:\s*\[([^\]]{10,40000})]""", RegexOption.IGNORE_CASE)

        val body = specific.find(text)?.groupValues?.getOrNull(1)
            ?: generic.find(text)?.groupValues?.getOrNull(1)
            ?: return emptyList()

        val hosts = Regex(
            """"([A-Za-z0-9](?:[A-Za-z0-9.\-]*[A-Za-z0-9])?\.[A-Za-z]{2,}(?::\d{1,5})?)"""",
        ).findAll(body)
            .map { it.groupValues[1].lowercase() }
            .distinct()
            .toList()

        // 通用 nodes 数组可能混进别的东西，这时才做一次域名形态校验
        return hosts.filter { h ->
            val bare = h.substringBefore(':').trimEnd('.')
            bare.length >= 4 && bare.contains('.') &&
                NON_MIRROR_HOSTS.none { bare == it || bare.endsWith(".$it") }
        }
    }

    /** 并发实测：只留真能取出 GitHub 内容的；一个挂了不影响别人 */
    private suspend fun verifyNodes(client: HttpClient, nodes: List<String>): List<String> = supervisorScope {
        nodes.map { node ->
            async(Dispatchers.Default) {
                runCatching { verifyOne(client, node) }.getOrNull()
            }
        }.awaitAll().filterNotNull()
    }

    /** 实测一个节点，成功返回可用的前缀（可能是换过 host 写法的那个） */
    private suspend fun verifyOne(client: HttpClient, node: String): String? {
        suspend fun attempt(prefix: String): Boolean {
            val resp = try {
                client.get(rewrite(prefix, PROBE_ASSET)) {
                    header(HttpHeaders.Range, "bytes=0-0")
                    header(HttpHeaders.Accept, "*/*")
                    header(HttpHeaders.AcceptEncoding, "identity")
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                throw e
            }
            return try {
                resp.status.value in 200..399 &&
                    !resp.headers[HttpHeaders.ContentType].orEmpty().lowercase().startsWith("text/html")
            } finally {
                // 无论如何都把 body 排空：留下没读完的响应，连接被掐时异常会抛到别的线程
                runCatching { resp.bodyAsChannel().discard() }
            }
        }

        try {
            if (attempt(node)) return normalizePrefix(node)
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            // 证书只签了另一种 host 写法：换过去再试一次
            val alt = altHostFor(node, e.message)?.let { normalizePrefix(it) } ?: return null
            return runCatching { if (attempt(alt)) alt else null }.getOrNull()
        }
        return null
    }

    /* ================= 探测 ================= */

    /**
     * 探测各节点：可用→Ok（绿），失败→Down（黄），停用→Off（红）；带延迟毫秒。
     *
     * 探的是一段 1 字节的真实 Range 请求而不是首页——很多加速器首页是 200 的静态页，
     * 能不能下文件和首页通不通完全是两件事。
     */
    suspend fun probe(target: String = PROBE_ASSET) {
        if (probing) return
        probing = true
        probeDone = 0
        probeTotal = 0
        val client = runCatching {
            com.octojet.app.platform.createDohAwareHttpClient {
                expectSuccess = false
                // 跟随跳转开着：gitclone 那类站点经常 302 到另一种 host 写法，
                // 不跟就把「重定向本身是通的」误判成 Down。
                followRedirects = true
                install(HttpTimeout) {
                    requestTimeoutMillis = FIRST_PASS_TIMEOUT
                    connectTimeoutMillis = FIRST_PASS_CONNECT
                    socketTimeoutMillis = FIRST_PASS_TIMEOUT
                }
            }
        }.getOrNull()
        if (client == null) {
            probing = false
            return
        }
        try {
            val snapshot = mirrors.filter { it.enabled && it.prefix.isNotBlank() }
            probeTotal = snapshot.size
            // 两轮测速：
            //   第一轮短超时（2.2s）大并发跑一遍，快速筛出明显不通的；
            //   剩下没通过的再用长超时复测一次——节点多的时候（hiwiki 一次 66 个），
            //   全用 8s 超时会让整个测速拖到十几秒，全用短超时又会冤枉慢节点。
            val first = supervisorScope {
                snapshot.map { m ->
                    async(Dispatchers.Default) {
                        val r = measure(client, m, target, connectMs = FIRST_PASS_CONNECT, requestMs = FIRST_PASS_TIMEOUT)
                        probeDone += 1
                        m.id to r
                    }
                }.awaitAll().toMap()
            }

            val retryIds = first.filterValues { it.first != MirrorState.Ok }.keys
            val second = if (retryIds.isEmpty()) emptyMap() else supervisorScope {
                retryIds.mapNotNull { id -> snapshot.firstOrNull { it.id == id } }.map { m ->
                    async(Dispatchers.Default) {
                        val r = measure(client, m, target, connectMs = RETRY_CONNECT, requestMs = RETRY_TIMEOUT)
                        probeDone += 1
                        m.id to r
                    }
                }.awaitAll().toMap()
            }

            // 先各自测完再一次性写回：原来每测完一个就整体 map + persist 一次，
            // N 个节点等于 N 次重组 + N 次写盘，节点多了明显卡
            val results = first + second.filterValues { it.first == MirrorState.Ok }

            mirrors = mirrors.map { m ->
                val hit = results[m.id]
                when {
                    !m.enabled -> m.copy(state = MirrorState.Off)
                    hit == null -> m
                    else -> m.copy(state = hit.first, latencyMs = hit.second)
                }
            }.sortedWith(displayOrder)
            persist()
            logToFile(
                "[node] 测速完成：可用 ${mirrors.count { it.enabled && it.state == MirrorState.Ok }}/${mirrors.size}" +
                    "（首轮 ${first.size}，复测 ${second.size}）",
            )
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            logToFile("[node] 测速异常：${t::class.simpleName}: ${t.message}")
        } finally {
            probing = false
            runCatching { client.close() }
        }
    }

    /**
     * 列表显示顺序：可用在前、延迟升序；停用的垫底。
     *
     * 节点一多（66 个），列表原本按插入顺序排，能用的和挂掉的混在一起，
     * 用户得自己一行行看状态点。现在测完自动把能用的顶上来。
     */
    private val displayOrder: Comparator<Mirror> = compareBy(
        { !it.enabled },
        { it.state != MirrorState.Ok },
        { if (it.state == MirrorState.Ok && it.latencyMs >= 0) it.latencyMs else Long.MAX_VALUE },
        { it.name },
    )

    /**
     * 单个节点测速，永不抛异常：5xx、网页、超时都算 Down。
     *
     * 判定比「HTTP 通不通」严一档，因为加速器很爱在状态码上撒谎：
     *  - 2xx/3xx 且 `Content-Type` 是 zip/octet-stream/二进制 → Ok；
     *  - 回了 `text/html` → Down（这是节点的报错页，下去也是拿到一坨 HTML）；
     *  - 203/403/429 这类「限流但站点活着」单独记为 Down 并保留延迟，方便用户看出是被限了。
     */
    private suspend fun measure(
        client: HttpClient,
        m: Mirror,
        target: String,
        connectMs: Long,
        requestMs: Long,
    ): Pair<MirrorState, Long> {
        val started = currentTimeMillis()
        val st = runCatching {
            val resp = client.get(rewrite(m.prefix, target)) {
                header(HttpHeaders.Range, "bytes=0-0")
                header(HttpHeaders.Accept, "*/*")
                header(HttpHeaders.AcceptEncoding, "identity")
                header(HttpHeaders.UserAgent, PROBE_UA)
                timeout {
                    requestTimeoutMillis = requestMs
                    connectTimeoutMillis = connectMs
                    socketTimeoutMillis = requestMs
                }
            }
            val ct = resp.headers[HttpHeaders.ContentType].orEmpty().lowercase()
            val code = resp.status.value
            runCatching { resp.bodyAsChannel().discard() }
            if (code in 200..399 && !ct.startsWith("text/html")) MirrorState.Ok else MirrorState.Down
        }.getOrElse { MirrorState.Down }
        return st to (currentTimeMillis() - started)
    }

    fun add(name: String, prefix: String) {
        val normalized = normalizePrefix(prefix) ?: return
        val m = Mirror(
            id = "m-" + currentTimeMillis().toString(36),
            name = name.ifBlank { normalized.removePrefix("https://").trimEnd('/') },
            prefix = normalized,
            state = MirrorState.Unknown,
        )
        mirrors = mirrors + m
        persist()
    }

    fun update(id: String, name: String, prefix: String) {
        val normalized = normalizePrefix(prefix) ?: return
        mirrors = mirrors.map { if (it.id == id) it.copy(name = name, prefix = normalized) else it }
        persist()
    }

    /** 批量导入：每行一个前缀（支持 # 注释、去重、自动命名） */
    fun addBatch(text: String): Int {
        val existing = mirrors.map { it.prefix.trim().trimEnd('/') }.toSet()
        val incoming = text.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { normalizePrefix(it) }
            .filter { it.trimEnd('/') !in existing }
            .distinct()
        if (incoming.isEmpty()) return 0
        val added = incoming.mapIndexed { i, prefix ->
            Mirror(
                id = "m-" + currentTimeMillis().toString(36) + "-" + i,
                name = prefix.removePrefix("https://").removePrefix("http://").trimEnd('/'),
                prefix = prefix,
                state = MirrorState.Unknown,
            )
        }
        mirrors = mirrors + added
        persist()
        return added.size
    }

    fun changeThreads(n: Int) {
        threads = n.coerceIn(1, 32)
        settings.threads = threads
    }

    /** 把 GitHub 直链替换成可用镜像前缀（前缀本身已归一化，只拼 scheme://host/ + 完整直链） */
    fun acceleratedUrl(url: String): String {
        if (!url.contains("github.com")) return url
        val ok = mirrors.filter { it.enabled && it.state == MirrorState.Ok && it.prefix.isNotBlank() }
        if (ok.isEmpty()) return url
        return rewrite(ok.first().prefix, url)
    }

    /**
     * 套前缀。加速器认的形态是 `https://节点/完整 GitHub 直链`。
     * 以前是直接 `prefix + url`：一旦前缀带着爬来的路径（例如 `https://gh-proxy.com/go/xxx/`），
     * 拼出来就是 `https://gh-proxy.com/go/xxx/https://github.com/...`，节点只会回一段几十字节的错误页，
     * 于是「下载完成」的是一坨 HTML——这正是包体损坏的来源。
     */
    fun rewrite(prefix: String, url: String): String {
        val normalized = normalizePrefix(prefix) ?: return url
        return normalized.trimEnd('/') + "/" + url
    }

    /**
     * 兜底来源：可用节点按延迟升序，末尾追加直连 GitHub。
     *
     * 关键改动：**只取排名前 [MAX_FALLBACK_SOURCES] 个**。
     *
     * 原来把 32 个节点全塞进候选，下载器就得挨个试——截图里「全部 32 个节点都失败」
     * 以及长时间 0 B/s，根因就是候选太多 + 串行试错。
     * 实测同一时刻能用的节点通常只有个位数，把测速过的前几名交给下载器足够，
     * 真全挂了再让用户点「重试」（会重新走一遍测速）。
     */
    fun fallbackSources(url: String, excludePrefix: String): List<DownloadSource> {
        val excluded = excludePrefix.trimEnd('/')
        val ranked = mirrors
            .filter { it.enabled && it.prefix.isNotBlank() && it.prefix.trimEnd('/') != excluded }
            .sortedWith(
                compareBy(
                    { it.state != MirrorState.Ok },
                    { if (it.latencyMs >= 0) it.latencyMs else Long.MAX_VALUE },
                ),
            )
            .map { DownloadSource(rewrite(it.prefix, url), it.name) }
            // 同一 host 只留一条：日志里 gh-proxy.com 被重复收过两次，等于同一个节点白占两个尝试位
            .distinctBy { it.url.substringAfter("://").substringBefore("/") }
            .take(MAX_FALLBACK_SOURCES)
        return ranked + DownloadSource(url, "直连 GitHub")
    }

    /**
     * 前缀归一：只保留 `https://host[:port]/`。
     *
     * 主流加速器都是「根路径 + 完整直链」，带路径的前缀基本都是爬站时误抓的跳转地址，
     * 保留下来只会让每次下载都拿到错误页。识别不了的直接丢弃。
     */
    fun normalizePrefix(raw: String): String? {
        val text = raw.trim().replace(Regex("\\s+"), "")
        if (text.isEmpty() || text.startsWith("#")) return null
        val withScheme = when {
            text.startsWith("https://") || text.startsWith("http://") -> text
            text.contains("://") -> return null
            else -> "https://$text"
        }
        val trimmed = withScheme.substringBefore('?').substringBefore('#')
        val match = Regex("""^(https?)://([A-Za-z0-9.\-]+(?::\d{1,5})?)(/.*)?$""").find(trimmed) ?: return null
        val scheme = match.groupValues[1].lowercase()
        val host = match.groupValues[2].lowercase()
        if (host.isBlank() || !host.contains('.')) return null
        return "$scheme://$host/"
    }

    private fun persist() = settings.saveMirrors(mirrors)

    companion object {
        const val PROBE_ASSET = "https://github.com/octocat/Hello-World/archive/refs/heads/master.zip"

        /** 推荐的镜像源页面：git.hiwiki.org 的镜像列表，节点放在结构化清单里，一次可抓 60+ 个 */
        const val HIWIKI_MIRRORS = "https://git.hiwiki.org/zh-CN/mirrors"

        private const val MAX_CRAWL_CANDIDATES = 80

        /** 一次下载最多带几个备用源：够覆盖常见失效，也不会把队列拖长 */
        private const val MAX_FALLBACK_SOURCES = 8

        /** 第一轮：快筛。6 万个节点级并发也就这个量级，2 秒足够握手 */
        private const val FIRST_PASS_TIMEOUT = 2_500L
        private const val FIRST_PASS_CONNECT = 1_800L

        /** 第二轮：只复测首轮没过的，给慢节点一次机会 */
        private const val RETRY_TIMEOUT = 7_000L
        private const val RETRY_CONNECT = 4_500L

        private const val PROBE_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36"

        /** 镜像站命名特征：host 里带这些片段才当候选，避免把整页的统计/字体域名全收进来 */
        private val MIRROR_HINTS = listOf(
            "gh", "proxy", "mirror", "git", "fast", "hub", "ghp",
            "accel", "speed", "clone", "download", "jsd", "node",
        )

        /** 明确不是加速器的域名：收进来只会拼出 `https://github.com/https://github.com/...` */
        private val NON_MIRROR_HOSTS = listOf(
            "github.com", "githubusercontent.com", "githubassets.com", "github.io",
            "gitee.com", "gitlab.com", "google.com", "gstatic.com", "googleapis.com",
            "cloudflare.com", "jsdelivr.net", "unpkg.com", "w3.org", "schema.org",
            "twitter.com", "x.com", "facebook.com", "youtube.com", "npmjs.com",
            "maven.org", "aliyun.com", "plesk.com", "wordpress.org",
        )

        private fun looksLikeMirror(host: String): Boolean {
            val h = host.lowercase().substringBefore(':').trimEnd('.')
            if (h.length < 4 || !h.contains('.')) return false
            if (NON_MIRROR_HOSTS.any { h == it || h.endsWith(".$it") }) return false
            return MIRROR_HINTS.any { h.contains(it) }
        }

        /** 输入页面地址：补 scheme，去空白，允许直接贴域名 */
        fun normalizePageUrl(raw: String): String? {
            val text = raw.trim().replace(Regex("\\s+"), "")
            if (text.isEmpty()) return null
            val withScheme = when {
                text.startsWith("http://") || text.startsWith("https://") -> text
                text.contains("://") -> return null
                else -> "https://$text"
            }
            val host = withScheme.substringAfter("://").substringBefore('/').substringBefore('?')
            if (host.isBlank() || !host.contains('.')) return null
            return withScheme
        }

        private fun hostOf(url: String): String? =
            url.substringAfter("://", "").substringBefore('/').substringBefore(':').takeIf { it.isNotBlank() }

        /** 相对跳转地址补全 */
        private fun absolutize(base: String, location: String): String {
            val loc = location.trim()
            return when {
                loc.startsWith("http://") || loc.startsWith("https://") -> loc
                loc.startsWith("//") -> base.substringBefore("://") + ":" + loc
                loc.startsWith("/") -> base.substringBefore("://") + "://" + base.substringAfter("://").substringBefore("/") + loc
                else -> {
                    val dir = base.substringBeforeLast('/', base)
                    "$dir/$loc"
                }
            }
        }

        /**
         * 证书 host 与请求 host 不一致时，推导出一个能通过校验的写法。
         *
         * 报错长这样：
         * `Hostname www.gitclone.com not verified: ... DN: CN=gitclone.com subjectAltNames: [gitclone.com]`
         * 于是把 www 去掉（或补上）再试一次，比让整个抓取失败划算。
         */
        private fun altHostFor(url: String, message: String?): String? {
            val m = Regex("""^(https?)://([^/]+)(.*)$""").find(url) ?: return null
            val scheme = m.groupValues[1]
            val hostPort = m.groupValues[2]
            val rest = m.groupValues[3]
            val host = hostPort.substringBefore(':')
            val port = hostPort.substringAfter(':', "").let { if (it.isNotEmpty()) ":$it" else "" }

            val certHosts = buildList {
                val sans = Regex("""subjectAltNames:\s*\[([^\]]*)]""").find(message.orEmpty())?.groupValues?.getOrNull(1)
                sans?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() && !it.startsWith("*") }?.let { addAll(it) }
                Regex("""CN=([^,\s]+)""").find(message.orEmpty())?.groupValues?.getOrNull(1)?.let { add(it) }
            }
            certHosts.firstOrNull { it.equals(host, true).not() && it.isNotBlank() }?.let {
                return "$scheme://$it$port$rest"
            }

            val swapped = if (host.startsWith("www.")) host.removePrefix("www.") else "www.$host"
            return "$scheme://$swapped$port$rest"
        }

        private fun shortReason(t: Throwable): String {
            val msg = t.message.orEmpty().replace(Regex("\\s+"), " ").trim()
            val name = t::class.simpleName ?: "错误"
            return when {
                msg.isEmpty() -> name
                msg.contains("not verified", true) || msg.contains("Hostname", true) ->
                    "证书与域名不匹配（$name），试试站点首页或其他镜像页"
                msg.contains("timeout", true) || msg.contains("timed out", true) -> "连接超时"
                msg.contains("resolve", true) || msg.contains("UnknownHost", true) -> "域名解析失败"
                msg.contains("Unable to", true) && msg.contains("connect", true) -> "连不上服务器"
                else -> msg.take(60)
            }
        }

        fun defaultMirrors(): List<Mirror> = listOf(
            Mirror(id = "m-ghproxy", name = "ghproxy.net", prefix = "https://ghproxy.net/", enabled = true),
            Mirror(id = "m-ghfast", name = "ghfast.top", prefix = "https://ghfast.top/", enabled = true),
            Mirror(id = "m-fastgit", name = "fastgit.cc", prefix = "https://fastgit.cc/", enabled = true),
            Mirror(id = "m-ghproxycom", name = "gh-proxy.com", prefix = "https://gh-proxy.com/", enabled = true),
            Mirror(id = "m-monlor", name = "gh.monlor.com", prefix = "https://gh.monlor.com/", enabled = true),
            Mirror(id = "m-ghpci", name = "ghp.ci", prefix = "https://ghp.ci/", enabled = true),
            Mirror(id = "m-direct", name = "直接连接 github.com", prefix = "", enabled = false),
        )
    }
}
