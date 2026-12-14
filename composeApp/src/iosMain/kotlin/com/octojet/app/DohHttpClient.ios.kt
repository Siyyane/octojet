package com.octojet.app.platform

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.darwin.Darwin

/** iOS 交给 NSURLSession，其内部 DNS 行为与 Android 进程内 resolver 不同 */
actual fun createDohAwareHttpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient =
    HttpClient(Darwin) { config() }
