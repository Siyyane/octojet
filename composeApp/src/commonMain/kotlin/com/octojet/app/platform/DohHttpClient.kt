package com.octojet.app.platform

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig

/**
 * 创建带 DNS 兜底的 Ktor 客户端。
 *
 * Android 端会挂上自定义 [okhttp3.Dns]：系统解析失败时改走 DoH。
 * 其余平台退回普通客户端（桌面 / iOS 的解析环境与此问题无关，保持原样最省）。
 */
expect fun createDohAwareHttpClient(config: HttpClientConfig<*>.() -> Unit = {}): HttpClient
