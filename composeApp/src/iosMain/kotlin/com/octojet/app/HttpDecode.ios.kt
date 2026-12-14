package com.octojet.app.platform

/**
 * iOS 端不做自定义解压。
 *
 * NSURLSession 默认就会按 `Accept-Encoding` 协商并在底层解好 br / gzip，
 * 交给 Ktor Darwin 引擎的 body 已经是明文，所以这三个解码器这里都用不到。
 *
 * 全部返回 null 时，[com.octojet.app.state.MirrorState.readText] 会退回原始字节 ——
 * 对 iOS 来说是正确结果，不是降级。
 */
actual fun decodeBrotli(bytes: ByteArray): ByteArray? = null
actual fun decodeGzip(bytes: ByteArray): ByteArray? = null
actual fun decodeDeflate(bytes: ByteArray): ByteArray? = null
