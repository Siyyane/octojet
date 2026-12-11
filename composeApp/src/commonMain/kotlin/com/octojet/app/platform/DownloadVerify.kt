package com.octojet.app.platform

/**
 * 下载件交付门禁（纯逻辑，无平台依赖，两头都能直接编译测试）。
 *
 * 背景：镜像会以各种姿势交回「不是包体」的东西——
 *  - 200 + 一小段 HTML/JSON 错误页（最常见，几十字节）
 *  - 200 + 重定向说明页
 *  - Range 请求被忽略，回 200 全量（分段下载时把整包写到每段起点 → 内容错位）
 *
 * 所以「下载完成」不等于「包体可用」。这里只回答一个问题：这堆字节能不能当成品收下。
 */
object DownloadVerify {

    /** 响应体形态 */
    enum class Kind { Empty, Zip, Elf, Gzip, Tar, Png, Jpg, Pdf, Html, Json, Text, Binary }

    /** 体积小于这个值一定是错误响应，实际资产没有这么小的 */
    const val MIN_BYTES = 1024L

    /** 体积断言阈值：超过这个差额才算「不是同一个包」 */
    const val SIZE_TOLERANCE = 0L

    const val SNIFF_HEAD = 512
    const val TAIL = 66_000

    fun sniff(head: ByteArray): Kind {
        if (head.isEmpty()) return Kind.Empty
        fun at(i: Int): Int = if (i < head.size) head[i].toInt() and 0xff else -1

        // PK\3\4 本地头 / PK\5\6 空档 / PK\7\8 数据描述符
        if (at(0) == 0x50 && at(1) == 0x4b) {
            if (at(2) == 0x03 && at(3) == 0x04) return Kind.Zip
            if (at(2) == 0x05 && at(3) == 0x06) return Kind.Zip
            if (at(2) == 0x07 && at(3) == 0x08) return Kind.Zip
        }
        if (at(0) == 0x7f && at(1) == 0x45 && at(2) == 0x4c && at(3) == 0x46) return Kind.Elf
        if (at(0) == 0x1f && at(1) == 0x8b) return Kind.Gzip
        if (at(0) == 0x89 && at(1) == 0x50 && at(2) == 0x4e && at(3) == 0x47) return Kind.Png
        if (at(0) == 0xff && at(1) == 0xd8) return Kind.Jpg
        if (at(0) == 0x25 && at(1) == 0x50 && at(2) == 0x44 && at(3) == 0x46) return Kind.Pdf
        if (head.size > 262 && at(257) == 0x75 && at(258) == 0x73 && at(259) == 0x74 && at(260) == 0x61 && at(261) == 0x72) return Kind.Tar

        val text = head.decodeToString()
            .dropWhile { it == '\uFEFF' || it == ' ' || it == '\t' || it == '\r' || it == '\n' }
            .lowercase()
        if (text.startsWith("<!doctype") || text.startsWith("<html") || text.startsWith("<?xml") ||
            text.startsWith("<head") || text.startsWith("<body") || text.startsWith("<script")
        ) return Kind.Html
        if (text.startsWith("{") || text.startsWith("[")) return Kind.Json

        var printable = 0
        for (b in head) {
            val v = b.toInt() and 0xff
            if (v == 9 || v == 10 || v == 13 || v in 32..126 || v >= 0x80) printable++
        }
        return if (printable * 100 / head.size >= 95) Kind.Text else Kind.Binary
    }

    /** 扩展名期望的形态，null 表示不限 */
    fun requiredKind(ext: String): Kind? = when (ext.lowercase()) {
        "apk", "zip", "jar", "xapk", "aab", "whl", "docx", "xlsx", "pptx", "epub" -> Kind.Zip
        "png" -> Kind.Png
        "jpg", "jpeg" -> Kind.Jpg
        "pdf" -> Kind.Pdf
        "gz", "tgz" -> Kind.Gzip
        "tar" -> Kind.Tar
        "elf", "so" -> Kind.Elf
        else -> null
    }

    /**
     * 判定一个刚下完的文件能不能收下。
     *
     * @return 致命问题（必须换源重下）或 null。体积与登记值不符但结构完好时走 [softCheck]。
     */
    fun check(ext: String, head: ByteArray, tail: ByteArray, fileLen: Long, expectedBytes: Long?): String? {
        if (fileLen <= 0L) return "文件是空的（0 B）"

        val kind = sniff(head)
        val want = requiredKind(ext)
        val snippet = if (fileLen < 4096L) describe(head, fileLen) else ""

        if (want == null) {
            // 非二进制期望（.txt/.md/.json/.yml…）：只拦「错误页」形态，别误杀真正的小文本资产
            if (kind == Kind.Html && ext != "html" && ext != "htm") return "服务端返回的是网页，不是资产$snippet"
            if (kind == Kind.Json && ext != "json") return "服务端返回的是 JSON，多半是节点的报错响应$snippet"
            return null
        }

        if (fileLen < MIN_BYTES) return "服务端只回了 $fileLen B，不是包体$snippet"

        when (kind) {
            Kind.Html -> return "服务端返回的是网页，不是包体（节点的报错页或重定向页）$snippet"
            Kind.Json -> return "服务端返回的是 JSON，多半是节点的限流/报错响应$snippet"
            Kind.Text -> return "服务端返回的是纯文本，不是包体$snippet"
            Kind.Empty -> return "响应体为空"
            Kind.Binary -> return "服务端返回的二进制不是 .$ext 该有的形态"
            else -> Unit
        }

        if (want != kind) return "类型不符：.$ext 期望 ${want.name.lowercase()}，实得 ${kind.name.lowercase()}"

        if (kind == Kind.Zip) checkCentralDirectory(tail, fileLen)?.let { return it }

        return null
    }

    /** 把前几百字节压成一行，方便直接把「节点到底回了什么」写进错误里 */
    fun describe(head: ByteArray, fileLen: Long): String {
        if (head.isEmpty()) return ""
        val text = head.decodeToString()
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(120)
        if (text.isEmpty()) return ""
        return "（前 $fileLen B：$text）"
    }

    /**
     * 非致命问题：体积和 GitHub 登记值不一致。
     * 结构完好但大小不同，通常是镜像给了重打包件；能装，但要标出来。
     */
    fun softCheck(fileLen: Long, expectedBytes: Long?): String? {
        if (expectedBytes == null || expectedBytes <= 0L) return null
        val diff = expectedBytes - fileLen
        if (diff > SIZE_TOLERANCE || diff < -SIZE_TOLERANCE) {
            return "体积和 GitHub 登记值不一致（登记 $expectedBytes B，实得 $fileLen B），可能是镜像重打包件"
        }
        return null
    }

    /** zip 尾结构自洽：EOCD 必须在末尾，且中央目录偏移/长度/注释长度能对上文件长度 */
    fun checkCentralDirectory(tail: ByteArray, fileLen: Long): String? {
        val eocd = lastIndexOf(tail, byteArrayOf(0x50, 0x4b, 0x05, 0x06))
        if (eocd < 0) return "找不到 EOCD，包体被截断"
        if (tail.size - eocd < 22) return "EOCD 不完整，包体被截断"

        val entries = le16(tail, eocd + 10)
        val cdSize = le32(tail, eocd + 12)
        val cdOff = le32(tail, eocd + 16)
        val comment = le16(tail, eocd + 20)
        if (entries == 0) return "中央目录为空，不是有效压缩包"
        if (comment > 65_535) return "EOCD 注释长度异常：$comment"

        val declared = cdOff + cdSize + 22L + comment
        if (declared != fileLen) return "结构不自洽：按目录记录应是 $declared B，实际 $fileLen B（少了 ${declared - fileLen} B 或多了 ${fileLen - declared} B）"
        if (cdOff <= 0L || cdOff >= fileLen) return "中央目录偏移越界：$cdOff"
        return null
    }

    fun lastIndexOf(hay: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || hay.size < needle.size) return -1
        outer@ for (i in hay.size - needle.size downTo 0) {
            for (j in needle.indices) if (hay[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }

    fun le16(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8)

    fun le32(b: ByteArray, o: Int): Long =
        (b[o].toLong() and 0xff) or
            ((b[o + 1].toLong() and 0xff) shl 8) or
            ((b[o + 2].toLong() and 0xff) shl 16) or
            ((b[o + 3].toLong() and 0xff) shl 24)

    /** 从路径取小写扩展名，无扩展名返回空串 */
    fun extOf(name: String): String {
        val base = name.substringAfterLast('/')
        val dot = base.lastIndexOf('.')
        return if (dot in 1 until base.length - 1) base.substring(dot + 1).lowercase() else ""
    }

    /** 文件名清洗：去掉 URL 里的 query、非法字符，避免落盘时被系统改写 */
    fun sanitizeName(raw: String): String {
        val base = raw.substringBefore('?').substringBefore('#').substringAfterLast('/')
        val cleaned = base.map { c ->
            when {
                c.isLetterOrDigit() -> c
                c in "-_." -> c
                else -> '_'
            }
        }.joinToString("").trim('.', '_')
        return if (cleaned.isEmpty()) "download.bin" else cleaned.take(120)
    }
}
