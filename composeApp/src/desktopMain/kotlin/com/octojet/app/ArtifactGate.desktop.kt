package com.octojet.app.platform

import java.io.File
import java.io.RandomAccessFile
import java.util.zip.ZipFile

actual fun fileSize(path: String): Long = runCatching {
    val f = File(path)
    if (f.isFile) f.length() else -1L
}.getOrDefault(-1L)

actual fun readFileHead(path: String, n: Int): ByteArray = runCatching {
    val f = File(path)
    if (!f.isFile) return@runCatching ByteArray(0)
    val want = minOf(n.toLong(), f.length()).toInt()
    val buf = ByteArray(want)
    f.inputStream().use { s ->
        var off = 0
        while (off < want) {
            val r = s.read(buf, off, want - off)
            if (r < 0) break
            off += r
        }
        if (off == want) buf else buf.copyOf(off)
    }
}.getOrDefault(ByteArray(0))

actual fun readFileTail(path: String, n: Int): ByteArray = runCatching {
    val f = File(path)
    if (!f.isFile) return@runCatching ByteArray(0)
    val len = f.length()
    val take = minOf(n.toLong(), len).toInt()
    if (take <= 0) return@runCatching ByteArray(0)
    val buf = ByteArray(take)
    RandomAccessFile(f, "r").use { raf ->
        raf.seek(len - take)
        raf.readFully(buf)
    }
    buf
}.getOrDefault(ByteArray(0))

actual fun sha256OfFile(path: String): String = runCatching {
    val md = Sha256.Digester()
    File(path).inputStream().use { s ->
        val buf = ByteArray(1 shl 16)
        while (true) {
            val r = s.read(buf)
            if (r < 0) break
            md.update(buf, 0, r)
        }
    }
    md.hex()
}.getOrDefault("")

actual fun verifyArtifact(
    path: String,
    expectedBytes: Long?,
    actualSha256: String?,
    expectedSha256: String?,
    ext: String,
): VerifyResult = runArtifactGate(path, expectedBytes, actualSha256, expectedSha256, ext) { p -> zipCrcProblem(p) }

/** 逐条读完整个 zip，CRC 由 ZipFile 顺带校验：专抓「长度对、内容被改写」 */
private fun zipCrcProblem(path: String): String? = runCatching {
    ZipFile(File(path)).use { z ->
        val entries = z.entries()
        while (entries.hasMoreElements()) {
            val e = entries.nextElement()
            z.getInputStream(e).use { s ->
                val buf = ByteArray(1 shl 16)
                while (s.read(buf) >= 0) { /* 读到底 */ }
            }
        }
    }
    null
}.getOrElse { "条目 CRC 校验失败（内容被改写）：${it.javaClass.simpleName} ${it.message ?: ""}" }
