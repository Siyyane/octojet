package com.octojet.app.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSFileHandle
import platform.posix.memcpy

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toBytes(): ByteArray {
    val len = length.toInt()
    if (len <= 0) return ByteArray(0)
    val out = ByteArray(len)
    out.usePinned { pinned -> memcpy(pinned.addressOf(0), bytes, length) }
    return out
}

private fun readRange(path: String, offset: ULong, count: Int): ByteArray {
    if (count <= 0) return ByteArray(0)
    val fh = NSFileHandle.fileHandleForReadingAtPath(path) ?: return ByteArray(0)
    return try {
        fh.seekToFileOffset(offset)
        fh.readDataOfLength(count.toULong()).toBytes()
    } catch (t: Throwable) {
        ByteArray(0)
    } finally {
        fh.closeFile()
    }
}

private fun fileLength(path: String): Long {
    val fh = NSFileHandle.fileHandleForReadingAtPath(path) ?: return -1L
    return try {
        fh.seekToEndOfFile().toLong()
    } catch (t: Throwable) {
        -1L
    } finally {
        fh.closeFile()
    }
}

actual fun fileSize(path: String): Long = fileLength(path)

actual fun readFileHead(path: String, n: Int): ByteArray {
    val len = fileLength(path)
    if (len <= 0L) return ByteArray(0)
    return readRange(path, 0u, minOf(n.toLong(), len).toInt())
}

actual fun readFileTail(path: String, n: Int): ByteArray {
    val len = fileLength(path)
    if (len <= 0L) return ByteArray(0)
    val take = minOf(n.toLong(), len).toInt()
    return readRange(path, (len - take).toULong(), take)
}

actual fun sha256OfFile(path: String): String {
    val len = fileLength(path)
    if (len <= 0L) return ""
    val md = Sha256.Digester()
    var offset = 0L
    val chunk = 1 shl 16
    while (offset < len) {
        val n = minOf(chunk.toLong(), len - offset).toInt()
        val bytes = readRange(path, offset.toULong(), n)
        if (bytes.isEmpty()) break
        md.update(bytes)
        offset += bytes.size
    }
    return md.hex()
}

/** iOS 端没有 java.util.zip，结构 + 摘要够用；逐条 CRC 由 Android / desktop 承担 */
actual fun verifyArtifact(
    path: String,
    expectedBytes: Long?,
    actualSha256: String?,
    expectedSha256: String?,
    ext: String,
): VerifyResult = runArtifactGate(path, expectedBytes, actualSha256, expectedSha256, ext, crcCheck = null)
