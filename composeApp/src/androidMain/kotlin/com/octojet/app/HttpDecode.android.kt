package com.octojet.app.platform

import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.InflaterInputStream

actual fun decodeBrotli(bytes: ByteArray): ByteArray? = runCatching {
    val out = ByteArrayOutputStream(bytes.size * 4)
    org.brotli.dec.BrotliInputStream(bytes.inputStream()).use { it.copyTo(out) }
    out.toByteArray()
}.getOrNull()

actual fun decodeGzip(bytes: ByteArray): ByteArray? = runCatching {
    val out = ByteArrayOutputStream(bytes.size * 4)
    GZIPInputStream(bytes.inputStream()).use { it.copyTo(out) }
    out.toByteArray()
}.getOrNull()

actual fun decodeDeflate(bytes: ByteArray): ByteArray? = runCatching {
    val out = ByteArrayOutputStream(bytes.size * 4)
    InflaterInputStream(bytes.inputStream()).use { it.copyTo(out) }
    out.toByteArray()
}.getOrNull()
