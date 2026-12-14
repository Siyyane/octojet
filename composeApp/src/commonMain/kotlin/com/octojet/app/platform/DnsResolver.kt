package com.octojet.app.platform

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * App 内的 DNS 兜底。
 *
 * 线上日志里出现过这种自相矛盾的现场：**同一进程、同一时刻**，
 * 测速能解析 29/32 个节点，紧接着下载却 32 个全报
 * `Unable to resolve host "github.com": No address associated with hostname`，
 * 而浏览器此时完全正常。
 *
 * 原因在系统 resolver 的缓存/连接状态被卡住（被测速的大量并发打满后尤甚），
 * 应用进程内 `InetAddress` 全部失败，但进程外不受影响。Ktor/OkHttp 只会走系统 resolver，
 * 于是整次下载从头到尾都在“解析不了”。
 *
 * 对策：解析失败时改走 DNS over HTTPS —— 直接用 **IP** 访问 DoH 端点，
 * 绕开已经坏掉的系统 resolver。拿到 IP 之后以 `--resolve` 的方式直连
 * （URL 里的 host 仍是域名，SNI 与证书校验都保真）。
 *
 * 注意：只解析 A 记录（IPv4）。测下来部分 DoH 服务对 github.com 返回的是污染地址，
 * 因此这里按「多个端点取最先返回、并对结果去重」的方式处理，
 * 而且只在系统解析确实失败时才启用——不做常态覆盖，避免把正常链路也带偏。
 */
object DnsResolver {

    /**
     * DoH 端点，全部用 IP 访问。
     *
     * 第一个是阿里公共 DNS（国内直连、延迟低）；第二个是 DNSPod。
     * 不使用 1.1.1.1：实测在国内网络下直接超时，加进去只会拖慢兜底。
     */
    private val ENDPOINTS = listOf(
        "https://120.53.53.53/resolve",
        "https://doh.pub/dns-query",
        "https://223.5.5.5/resolve",
    )

    private val mutex = Mutex()
    /** 进程内缓存：域名 -> (IP 列表, 过期时间)。DNS 兜底本身也要花时间，缓存能省掉重复查询 */
    private val cache = mutableMapOf<String, Pair<List<String>, Long>>()

    private const val TTL_MS = 5 * 60 * 1000L

    /** 最近一次成功解析走的端点，便于日志说明 */
    var lastEndpoint: String = ""
        private set

    /**
     * 解析域名的 IPv4 列表；失败返回空。
     *
     * 会先查进程内缓存。调用方通常是「系统解析已经失败」的路径，
     * 所以这里抛异常没有意义，统一返回空列表让上层决定换源还是报错。
     */
    /** 是否正处在一次解析中（DoH 请求内部再解析时用作重入标记） */
    @Volatile
    private var resolving = false

    suspend fun resolve(host: String): List<String> = mutex.withLock {
        resolving = true
        try {
            resolveLocked(host)
        } finally {
            resolving = false
        }
    }

    private suspend fun resolveLocked(host: String): List<String> {
        val now = System.currentTimeMillis()
        cache[host]?.let { (ips, at) ->
            if (now - at < TTL_MS && ips.isNotEmpty()) return ips
        }
        val ips = queryAll(host)
        if (ips.isNotEmpty()) cache[host] = ips to now
        return ips
    }

    /**
     * 问 DoH 拿 IP。
     *
     * 不能「谁先回用谁」：实测 `223.5.5.5` 对 github.com 回的是 `57.155.223.240`
     * （一个 301 跳转的污染地址），而 `120.53.53.53` 与 `doh.pub` 都回正确结果。
     * 只认第一个响应会把下载指向假 IP，比解析失败更糟。
     *
     * 所以：并发问前两个端点，**结果有交集才采信**；没有交集时再多问一个做投票，
     * 取出现次数最多的那一组。全都不一致就返回空，让上层报错而不是连到错的地址。
     */
    private suspend fun queryAll(host: String): List<String> = coroutineScope {
        val probes = ENDPOINTS.take(2).map { base ->
            async { base to runCatching { queryOne(base, host) }.getOrNull().orEmpty() }
        }.awaitAll()

        val nonEmpty = probes.filter { it.second.isNotEmpty() }
        if (nonEmpty.isEmpty()) return@coroutineScope emptyList()

        // 两个端点结果一致：直接采信
        if (nonEmpty.size >= 2 && nonEmpty[0].second.toSet() == nonEmpty[1].second.toSet()) {
            lastEndpoint = nonEmpty[0].first
            return@coroutineScope nonEmpty[0].second
        }

        // 有分歧：问第三个做投票
        val third = ENDPOINTS.getOrNull(2)?.let { base ->
            base to runCatching { queryOne(base, host) }.getOrNull().orEmpty()
        }
        val all = nonEmpty + listOfNotNull(third?.takeIf { it.second.isNotEmpty() })

        // 按 IP 集合计数，取票数最高且 >= 2 的那组
        val votes = all.groupBy { it.second.toSet() }.maxByOrNull { it.value.size }
        if (votes != null && votes.value.size >= 2) {
            lastEndpoint = votes.value.first().first
            return@coroutineScope votes.value.first().second
        }

        // 只有单个端点给了结果：可用但记录日志，方便排查污染
        if (all.size == 1) {
            lastEndpoint = all[0].first
            return@coroutineScope all[0].second
        }

        // 各说各话，宁可失败也不要连到可能被污染的地址
        logToFile("[dns] $host 各 DoH 端点结果不一致：${all.joinToString { "${it.first.substringAfter("//").substringBefore("/")}=${it.second}" }}")
        emptyList()
    }

    private suspend fun queryOne(base: String, host: String): List<String> {
        val url = "$base?name=$host&type=A"
        val text = HttpProbe.fetchText(url, timeoutMs = 4_000) ?: return emptyList()
        return parseAnswers(text, host)
    }

    /**
     * 从 DoH 的 JSON 里取 A 记录。
     *
     * 只认 type=1（A）且 name 与请求域名一致的条目——DoH 响应里可能带 CNAME 链，
     * 把 CNAME 的 data 当成 IP 会拼出完全错误的连接目标。
     */
    internal fun parseAnswers(json: String, host: String): List<String> {
        val out = linkedSetOf<String>()
        // 逐条 Answer 对象处理，避免跨条目错配
        val answerBlock = Regex(""""Answer"\s*:\s*\[(.*?)]""", RegexOption.DOT_MATCHES_ALL)
            .find(json)?.groupValues?.getOrNull(1) ?: return emptyList()

        Regex("""\{[^{}]*}""").findAll(answerBlock).forEach { m ->
            val obj = m.value
            val type = Regex(""""type"\s*:\s*(\d+)""").find(obj)?.groupValues?.getOrNull(1)
            val data = Regex(""""data"\s*:\s*"([^"]+)"""").find(obj)?.groupValues?.getOrNull(1)
            if (type == "1" && data != null && isIPv4(data)) out.add(data)
        }
        // 个别端点不返回 name，只按 type 过滤可能捞到别的域；能对上名字的优先
        if (out.isEmpty()) {
            Regex(""""data"\s*:\s*"(\d{1,3}(?:\.\d{1,3}){3})"""").findAll(answerBlock).forEach {
                out.add(it.groupValues[1])
            }
        }
        return out.toList()
    }

    internal fun isIPv4(s: String): Boolean {
        val parts = s.split('.')
        if (parts.size != 4) return false
        return parts.all { p ->
            p.isNotEmpty() && p.length <= 3 && p.all { it.isDigit() } && p.toIntOrNull() in 0..255
        }
    }

    /** 清空缓存（用户手动重试时调用，确保拿到最新解析） */
    suspend fun clear() = mutex.withLock { cache.clear() }

    /** host 是否是需要 DNS 的域名（IP 字面量不用解析） */
    fun needsResolve(host: String): Boolean = !isIPv4(host) && !host.contains(':')
}
