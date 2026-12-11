package com.octojet.app.platform

/**
 * 纯 Kotlin 的 SHA-256（common 层，三端行为一致）。
 *
 * 下载里要用它做两件事：边下边算（流式，不额外占内存）、以及与 GitHub 资产 digest 对照。
 * 用平台实现会让 iOS 端缺失或口径不一，所以自带一份。
 */
object Sha256 {

    private val K = intArrayOf(
        1116352408, 1899447441, -1245643825, -373957723, 961987163, 1508970993, -1841331548, -1424204075,
        -670586216, 310598401, 607225278, 1426881987, 1925078388, -2132889090, -1680079193, -1046744716,
        -459576895, -272742522, 264347078, 604807628, 770255983, 1249150122, 1555081692, 1996064986,
        -1740746414, -1473132947, -1341970488, -1084653625, -958395405, -710438585, 113926993, 338241895,
        666307205, 773529912, 1294757372, 1396182291, 1695183700, 1986661051, -2117940946, -1838011259,
        -1564481375, -1474664885, -1035236496, -949202525, -778901479, -694614492, -200395387, 275423344,
        430227734, 506948616, 659060556, 883997877, 958139571, 1322822218, 1537002063, 1747873779,
        1955562222, 2024104815, -2067236844, -1933114872, -1866530822, -1538233109, -1090935817, -965641998,
    )

    private val HEX = "0123456789abcdef".toCharArray()

    fun of(bytes: ByteArray): String = Digester().apply { update(bytes) }.hex()

    fun hex(bytes: ByteArray): String {
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xff
            out[i * 2] = HEX[v ushr 4]
            out[i * 2 + 1] = HEX[v and 0x0f]
        }
        return out.concatToString()
    }

    /** 流式哈希：下载循环里每读一块 update 一次，结束时 hex() */
    class Digester {
        private val h = intArrayOf(
            1779033703, -1150833019, 1013904242, -1521486534,
            1359893119, -1694144372, 528734635, 1541459225,
        )
        private val block = ByteArray(64)
        private val w = IntArray(64)
        private var blockLen = 0
        private var totalBytes = 0L
        private var done = false

        fun update(data: ByteArray, offset: Int = 0, length: Int = data.size - offset) {
            if (done) error("digest already finalized")
            var i = offset
            var remaining = length
            totalBytes += remaining
            if (blockLen > 0) {
                val take = minOf(64 - blockLen, remaining)
                data.copyInto(block, blockLen, i, i + take)
                blockLen += take
                i += take
                remaining -= take
                if (blockLen == 64) {
                    compress(block, 0)
                    blockLen = 0
                }
            }
            while (remaining >= 64) {
                compress(data, i)
                i += 64
                remaining -= 64
            }
            if (remaining > 0) {
                data.copyInto(block, blockLen, i, i + remaining)
                blockLen += remaining
            }
        }

        fun digest(): ByteArray {
            if (done) error("digest already finalized")
            done = true
            val bitLen = totalBytes * 8
            val padLen = if (blockLen < 56) 56 - blockLen else 120 - blockLen
            val pad = ByteArray(padLen + 8)
            pad[0] = 0x80.toByte()
            for (i in 0 until 8) pad[padLen + 7 - i] = ((bitLen ushr (8 * i)) and 0xff).toByte()
            pushRaw(pad)
            val out = ByteArray(32)
            for (i in 0 until 8) {
                out[i * 4] = (h[i] ushr 24).toByte()
                out[i * 4 + 1] = (h[i] ushr 16).toByte()
                out[i * 4 + 2] = (h[i] ushr 8).toByte()
                out[i * 4 + 3] = h[i].toByte()
            }
            return out
        }

        fun hex(): String = Sha256.hex(digest())

        private fun pushRaw(data: ByteArray) {
            var i = 0
            var remaining = data.size
            while (remaining >= 64) {
                compress(data, i); i += 64; remaining -= 64
            }
            if (remaining > 0) {
                data.copyInto(block, blockLen, i, i + remaining)
                blockLen += remaining
                if (blockLen == 64) { compress(block, 0); blockLen = 0 }
            }
        }

        private fun compress(src: ByteArray, off: Int) {
            for (t in 0 until 16) {
                val b = off + t * 4
                w[t] = ((src[b].toInt() and 0xff) shl 24) or
                    ((src[b + 1].toInt() and 0xff) shl 16) or
                    ((src[b + 2].toInt() and 0xff) shl 8) or
                    (src[b + 3].toInt() and 0xff)
            }
            for (t in 16 until 64) {
                val x = w[t - 15]
                val y = w[t - 2]
                val s0 = x.rotateRight(7) xor x.rotateRight(18) xor (x ushr 3)
                val s1 = y.rotateRight(17) xor y.rotateRight(19) xor (y ushr 10)
                w[t] = w[t - 16] + s0 + w[t - 7] + s1
            }
            var a = h[0]; var b = h[1]; var c = h[2]; var d = h[3]
            var e = h[4]; var f = h[5]; var g = h[6]; var hh = h[7]
            for (t in 0 until 64) {
                val s1 = e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)
                val ch = (e and f) xor (e.inv() and g)
                val t1 = hh + s1 + ch + K[t] + w[t]
                val s0 = a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)
                val maj = (a and b) xor (a and c) xor (b and c)
                val t2 = s0 + maj
                hh = g; g = f; f = e
                e = d + t1
                d = c; c = b; b = a
                a = t1 + t2
            }
            h[0] += a; h[1] += b; h[2] += c; h[3] += d
            h[4] += e; h[5] += f; h[6] += g; h[7] += hh
        }
    }
}
