package com.octojet.app.platform

/**
 * 响应体解压。
 *
 * 为什么需要这层：某些站点会**无视** `Accept-Encoding: identity` 照样回
 * `content-encoding: br`（git.hiwiki.org 就是），而 Ktor 2.x 只内置 gzip/deflate。
 * 不解压的话 `bodyAsText()` 会把 brotli 字节当 UTF-8 读，结果是空串或满屏替换字符，
 * 上层的「页面是空的」就是这么来的。
 *
 * 三个解码函数失败时统一返回 null，调用方据此退回原始字节 —— 宁可拿到乱码也别整个失败。
 */
expect fun decodeBrotli(bytes: ByteArray): ByteArray?
expect fun decodeGzip(bytes: ByteArray): ByteArray?
expect fun decodeDeflate(bytes: ByteArray): ByteArray?
