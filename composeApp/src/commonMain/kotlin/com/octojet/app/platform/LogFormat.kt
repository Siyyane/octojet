package com.octojet.app.platform

/**
 * 日志格式（三端统一）：
 *
 * ```
 * ===== 2026-12-13 17:18:36 +08:00 =====
 * 17:18:36.254 I app   App() started
 * 17:18:39.110 E dl    Xime-3.6.0-arm64.apk <- gh-proxy.com 失败（1/8）：HTTP 404
 *     at com.octojet.app.platform.KtorDownloadEngine.fetchOnce(...)
 * ```
 *
 * 旧格式是裸毫秒时间戳（`1797152262554 [app] MainActivity.onCreate`），
 * 人眼要换算、粘贴到 issue 里也没人看得懂，所以换成：
 *
 *  - 每行 `HH:mm:ss.SSS`，精确到毫秒且一眼能读；
 *  - 每天（或每次冷启动）打一条分隔线写完整日期与时区，只写一次不刷屏；
 *  - 中间加一列等级：`I` 信息 / `W` 警告 / `E` 错误 / `C` 崩溃；
 *  - 方括号里的 tag 提出来对齐成 4 列，扫一眼就能分辨是下载、界面还是发布。
 */
object LogFormat {

    /** 等级标记，排序上按严重程度 */
    enum class Level(val mark: String) { Info("I"), Warn("W"), Error("E"), Crash("C") }

    /** 拆出原始 tag（不截断）与正文，供等级判定使用 */
    fun splitRaw(message: String): Pair<String, String> {
        val trimmed = message.trimStart()
        if (trimmed.startsWith("[")) {
            val close = trimmed.indexOf(']')
            if (close in 1 until 24) {
                return trimmed.substring(1, close).trim().ifBlank { "app" } to
                    trimmed.substring(close + 1).trimStart()
            }
        }
        return "app" to trimmed
    }

    /**
     * 从 `[tag] 正文` 里拆出 tag 和正文；没有 tag 的按 `app` 归类。
     * tag 超过 4 个字符就截断，保持列对齐。
     */
    fun splitTag(message: String): Pair<String, String> {
        val (tag, body) = splitRaw(message)
        return tag.take(4).padEnd(4) to body
    }

    /** 按内容猜等级：崩溃最高，其次失败/错误，再往后是警告 */
    fun levelOf(tag: String, body: String): Level {
        val t = tag.trim().lowercase()
        val b = body.lowercase()
        return when {
            t == "crash" -> Level.Crash
            b.contains("失败") || b.contains("failed") || b.contains("error") ||
                b.contains("exception") || b.startsWith("at ") -> Level.Error
            b.contains("警告") || b.contains("warn") || b.contains("不符") || b.contains("跳过") -> Level.Warn
            else -> Level.Info
        }
    }

    /** 堆栈行单独缩进，不加时间和等级，保持可读性 */
    fun isStackTrace(body: String): Boolean =
        body.trimStart().startsWith("at ") || body.trimStart().startsWith("Caused by")

    /** 组装一行的正文部分（时间戳由平台层补，因为取时区需要平台 API） */
    fun body(message: String): Pair<Level, String> {
        val (rawTag, rawBody) = splitRaw(message)
        if (isStackTrace(rawBody)) return Level.Error to "    ${rawBody.trimStart()}"
        // 等级用未截断的 tag 判定，否则 CRASH 被截成 CRAS 就认不出来了
        val level = levelOf(rawTag, rawBody)
        // 列宽 4：超长 tag 保留前两位 + "…"，比硬截成 publ 好认
        val tag = if (rawTag.length <= 4) rawTag.padEnd(4) else rawTag.take(3) + "…"
        return level to "$tag $rawBody"
    }
}
