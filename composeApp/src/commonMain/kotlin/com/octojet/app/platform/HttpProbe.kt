package com.octojet.app.platform

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.utils.io.readAvailable

/**
 * 极简文本抓取，专供 [DnsResolver] 这类「基础设施级」调用使用。
 *
 * 不复用下载引擎的 client：那个 client 带着下载专用的大超时和重定向策略，
 * 用来问 DNS 既慢又会被自己的重试逻辑绕进去。这里另开一个一次性客户端，
 * 问完即关，行为可预期。
 */
internal object HttpProbe {

    /**
     * 取一段文本；失败返回 null。
     *
     * 刻意做成「一次性」：DoH 调用量很小（只在系统解析失败时发生），
     * 每次新建客户端换来的是确定性的超时与清理，不会有连接池残留。
     */
    suspend fun fetchText(url: String, timeoutMs: Long = 4_000): String? = runCatching {
        // 用普通客户端：DoH 端点都是 IP 字面量，本来不需要解析；
        // 而若走自定义 Dns，问 doh.pub 时会重入 DnsResolver 的同一把锁 —— Mutex 不可重入，会死锁。
        val client = HttpClient {
            expectSuccess = false
            followRedirects = true
            install(HttpTimeout) {
                requestTimeoutMillis = timeoutMs
                connectTimeoutMillis = timeoutMs
                socketTimeoutMillis = timeoutMs
            }
        }
        try {
            val resp = client.get(url) {
                header(HttpHeaders.Accept, "application/dns-json, application/json")
                header(HttpHeaders.AcceptEncoding, "identity")
            }
            if (resp.status.value !in 200..299) return@runCatching null
            val bytes = readAll(resp.bodyAsChannel())
            bytes.decodeToString()
        } finally {
            runCatching { client.close() }
        }
    }.getOrNull()

    private suspend fun readAll(channel: io.ktor.utils.io.ByteReadChannel): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0
        while (total < 256 * 1024) {
            val r = channel.readAvailable(buf, 0, buf.size)
            if (r < 0) break
            if (r == 0) continue
            out.write(buf, 0, r)
            total += r
        }
        return out.toByteArray()
    }
}
