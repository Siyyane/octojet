package com.octojet.app.platform

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.cio.CIO

/** 桌面端没有进程内 resolver 失效的问题，直接返回普通客户端 */
actual fun createDohAwareHttpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient =
    HttpClient(CIO) { config() }
