package com.octojet.app.platform

/**
 * 交付校验结果。
 *
 * - [fatal] 非空：这份字节不能收，必须删掉换源重下。
 * - [warning] 非空：能收，但要如实标出来（镜像重打包 / 体积与登记值不同）。
 */
data class VerifyResult(
    val fatal: String? = null,
    val warning: String? = null,
    val bytes: Long = 0L,
) {
    val ok: Boolean get() = fatal == null
}

/** 文件字节数；不存在或读不到返回 -1 */
expect fun fileSize(path: String): Long

/** 读文件头部 [n] 字节（不足则读多少算多少） */
expect fun readFileHead(path: String, n: Int): ByteArray

/** 读文件尾部 [n] 字节 */
expect fun readFileTail(path: String, n: Int): ByteArray

/** 整文件 sha256（十六进制小写） */
expect fun sha256OfFile(path: String): String

/**
 * 平台侧交付校验入口。三端都委托 [runArtifactGate]，
 * 差别只在能不能走逐条 CRC（Android / desktop 用 java.util.zip，iOS 只做结构 + 摘要）。
 */
expect fun verifyArtifact(
    path: String,
    expectedBytes: Long?,
    actualSha256: String?,
    expectedSha256: String?,
    ext: String,
): VerifyResult

/**
 * 对已经落盘的下载件做交付校验：
 * 1. 结构：形态嗅探 + zip EOCD 自洽（[DownloadVerify]）
 * 2. 深度：[crcCheck] 逐条 CRC（平台给，能抓到「中间被改写」这种最隐蔽的损坏）
 * 3. 摘要：sha256 由下载循环增量算好传入，避免二次全量读盘
 *
 * 平台侧只需提供字节读取和（可选）CRC 遍历。
 */
fun runArtifactGate(
    path: String,
    expectedBytes: Long?,
    actualSha256: String?,
    expectedSha256: String?,
    ext: String,
    crcCheck: ((String) -> String?)? = null,
): VerifyResult {
    val len = fileSize(path)
    if (len <= 0L) return VerifyResult(fatal = "文件不存在或为空")

    val head = readFileHead(path, DownloadVerify.SNIFF_HEAD)
    val tail = readFileTail(path, DownloadVerify.TAIL)
    DownloadVerify.check(ext, head, tail, len, expectedBytes)?.let { return VerifyResult(fatal = it) }

    if (crcCheck != null && DownloadVerify.requiredKind(ext) == DownloadVerify.Kind.Zip) {
        crcCheck(path)?.let { return VerifyResult(fatal = it) }
    }

    if (!expectedSha256.isNullOrBlank()) {
        val got = actualSha256 ?: sha256OfFile(path)
        if (!got.equals(expectedSha256, ignoreCase = true)) {
            return VerifyResult(fatal = "sha256 不符：期望 $expectedSha256 实得 $got")
        }
    }

    return VerifyResult(warning = DownloadVerify.softCheck(len, expectedBytes), bytes = len)
}
