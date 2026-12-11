package com.octojet.app.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.octojet.app.data.Settings
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import com.octojet.app.platform.currentTimeMillis
import com.octojet.app.models.DownloadSource
import com.octojet.app.models.Mirror
import com.octojet.app.platform.currentTimeMillis
import com.octojet.app.models.MirrorState

/** 镜像节点管理 */
class MirrorState(private val settings: Settings) {
    var mirrors by mutableStateOf(settings.loadMirrors())
    var threads by mutableStateOf(settings.threads)
    var probing by mutableStateOf(false)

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

    /** 从网页抓取镜像地址并导入，返回新增数量 */
    suspend fun crawl(url: String): Int = withContext(Dispatchers.Default) {
        val target = if (url.startsWith("http")) url else "https://$url"
        val client = HttpClient {
            install(HttpTimeout) {
                requestTimeoutMillis = 15000
                connectTimeoutMillis = 8000
            }
        }
        try {
            val html = client.get(target).bodyAsText()
            val regex = Regex("""https?://[A-Za-z0-9.\-]+(/[A-Za-z0-9._\-/]*)?/?""")
            val found = regex.findAll(html)
                .map { it.value }
                .filter { it.length in 12..64 }
                .map { it.trimEnd('/') + "/" }
                .filter { u ->
                    val host = u.removePrefix("https://").removePrefix("http://").substringBefore("/")
                    listOf("gh", "proxy", "mirror", "git", "fast", "hub", "ghp").any { host.contains(it, true) }
                }
                .distinct()
                .take(30)
                .joinToString("\n")
            addBatch(found)
        } catch (e: Exception) {
            0
        } finally {
            client.close()
        }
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

    /** 探测各节点：可用→Ok（绿），失败→Down（黄），停用→Off（红）；带延迟毫秒 */
    suspend fun probe(target: String = "https://github.com/") = coroutineScope {
        probing = true
        val client = HttpClient {
            install(HttpTimeout) {
                requestTimeoutMillis = 8000
                connectTimeoutMillis = 5000
            }
        }
        try {
            // 先各自测完再一次性写回：原来每测完一个就整体 map + persist 一次，
            // N 个节点等于 N 次重组 + N 次写盘，节点多了明显卡
            val results = mirrors.filter { it.enabled && it.prefix.isNotBlank() }.map { m ->
                async(Dispatchers.Default) {
                    val started = currentTimeMillis()
                    val st = runCatching {
                        val resp = client.get(rewrite(m.prefix, target))
                        // 只要拿到 HTTP 响应（除 5xx）就算节点可达
                        if (resp.status.value < 500) MirrorState.Ok else MirrorState.Down
                    }.getOrElse { MirrorState.Down }
                    m.id to (st to (currentTimeMillis() - started))
                }
            }.awaitAll().toMap()

            mirrors = mirrors.map { m ->
                val hit = results[m.id]
                when {
                    !m.enabled -> m.copy(state = MirrorState.Off)
                    hit == null -> m
                    else -> m.copy(state = hit.first, latencyMs = hit.second)
                }
            }
            persist()
        } finally {
            probing = false
            client.close()
        }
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

    fun changeThreads(n: Int) {
        threads = n.coerceIn(1, 16)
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

    /** 兜底来源：可用节点按延迟升序，末尾追加直连 GitHub */
    fun fallbackSources(url: String, excludePrefix: String): List<DownloadSource> {
        val excluded = excludePrefix.trimEnd('/')
        val ranked = mirrors
            .filter { it.enabled && it.prefix.isNotBlank() && it.prefix.trimEnd('/') != excluded }
            .sortedWith(compareBy({ it.state != MirrorState.Ok }, { if (it.latencyMs < 0) Long.MAX_VALUE else it.latencyMs }))
            .map { DownloadSource(rewrite(it.prefix, url), it.name) }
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
