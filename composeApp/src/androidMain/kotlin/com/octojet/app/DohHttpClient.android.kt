package com.octojet.app.platform

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import okhttp3.ConnectionPool
import okhttp3.Dns
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * 带 DNS 兜底的 Ktor 客户端（Android）。
 *
 * 现场问题：日志里出现「同一时刻测速能解析 29/32 个节点，下载却 32 个全
 * `Unable to resolve host`，连 github.com 都解析不了，而浏览器正常」。
 * 这是应用进程内系统 resolver 失效——Ktor/OkHttp 默认只走系统解析，
 * 于是整次下载从头废到尾，用户看到的就是一条永远 0 B/s 的进度条。
 *
 * 做法：给 OkHttp 挂一个自定义 [Dns]。正常时走系统解析；
 * **只有系统解析抛 [UnknownHostException] 时才**改问 DoH
 * （[DnsResolver]，用 IP 直连，绕开已经坏掉的 resolver）。
 *
 * 为什么不把 URL 里的 host 换成 IP：那样 TLS 的 SNI 会变成 IP，
 * CDN 回源路由与证书校验都不可靠。把兜底放在 DNS 层，
 * URL 始终是域名，SNI / Host / 证书校验全部保真，对上层完全透明。
 */
actual fun createDohAwareHttpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient {
    // 用匿名对象实现：okhttp3.Dns 是 Java 接口，Kotlin 2.0 里 lambda 直接构造不被识别
    val dohDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            // 1) 先走系统解析：绝大多数情况下这里就成功了，DoH 完全不参与
            try {
                val addrs = InetAddress.getAllByName(hostname)
                if (addrs.isNotEmpty()) return addrs.toList()
            } catch (_: UnknownHostException) {
                // 系统解析失败，落到下面走 DoH
            }

            // 2) 系统解析不行才问 DoH。
            //    这段跑在 OkHttp 的 DNS 线程上，用 runBlocking 把 suspend 查询打通；
            //    DnsResolver 内部有 4s 超时，不会把 DNS 线程挂死。
            val ips = runCatching { runBlocking { DnsResolver.resolve(hostname) } }
                .getOrDefault(emptyList())
            if (ips.isEmpty()) {
                throw UnknownHostException("DoH 也解析不出 $hostname")
            }
            logToFile(
                "[dns] $hostname 系统解析失败，DoH(${DnsResolver.lastEndpoint}) -> ${ips.joinToString(",")}",
            )
            return ips.map { InetAddress.getByName(it) }
        }
    }

    return HttpClient(OkHttp) {
        config()
        engine {
            config {
                dns(dohDns)
                // 抢跑时并发连接多，池子留 8 条足够；太久不用的回收掉，避免半开连接堆积
                connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
                retryOnConnectionFailure(true)
            }
        }
    }
}
