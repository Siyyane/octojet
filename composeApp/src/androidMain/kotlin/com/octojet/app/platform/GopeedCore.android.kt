package com.octojet.app.platform

import java.io.File

/**
 * Gopeed 原生核心（libgopeed.so）的 JNI 薄封装。
 *
 * 只负责三件事：设置进程环境变量（让 Go 的 net 包用系统 DNS/TLS）、启动本地 REST 服务拿端口、
 * 停止服务。真正的下载调度全部在 Go 侧完成，Kotlin 只是客户端。
 */
object GopeedCore {
    @Volatile
    private var loaded = false

    @Volatile
    private var startError: String? = null

    /** 启动一次 Gopeed 本地 REST 服务，返回端口；失败返回 null 并记下原因 */
    @Synchronized
    fun start(storageDir: String, downloadDir: String): Int? {
        if (runningPort > 0) return runningPort
        if (!ensureLoaded()) return null
        return try {
            // Android 的系统 CA 是目录（每张证书一个文件），Go 的 x509 走 SSL_CERT_DIR；
            // 同时保留 cgo resolver（Android 上 Go 默认优先 cgo），不要强制 netdns=go，
            // 因为 Go 自己的解析器在 Android 上读不到 /etc/resolv.conf。
            runCatching {
                GopeedNative.nativeSetEnv(
                    "SSL_CERT_DIR",
                    "/system/etc/security/cacerts:/data/misc/keychain/certs-added",
                )
            }
            // Go 默认只读 5 个固定位置的 CA 文件；Android 没有这些路径，给它一个可读的
            // 系统证书文件，避免 HTTPS 请求报 "certificate signed by unknown authority"。
            ensureCaBundle()
            GopeedNative.nativeSetEnv("SSL_CERT_FILE", caBundlePath)
            val cfg = buildString {
                append("{\"network\":\"tcp\",\"address\":\"127.0.0.1:0\",\"storage\":\"bolt\",")
                append("\"storageDir\":\"").append(escape(storageDir)).append("\",")
                append("\"refreshInterval\":1000,")
                append("\"whiteDownloadDirs\":[\"").append(escape(downloadDir)).append("\"]")
                append("}")
            }
            val reply = GopeedNative.nativeStart(cfg)
            logToFile("[gopeed] nativeStart -> $reply")
            when {
                reply.startsWith("PORT:") -> {
                    val port = reply.removePrefix("PORT:").trim().toIntOrNull() ?: 0
                    if (port > 0) {
                        runningPort = port
                        startError = null
                        port
                    } else {
                        startError = "invalid port: $reply"
                        null
                    }
                }
                reply.startsWith("ERR:") -> {
                    startError = reply.removePrefix("ERR:")
                    null
                }
                else -> {
                    startError = "unexpected: $reply"
                    null
                }
            }
        } catch (e: Throwable) {
            startError = e.message ?: e.javaClass.simpleName
            logToFile("[gopeed] start failed: ${e.message}")
            null
        }
    }

    @Synchronized
    fun stop() {
        if (runningPort <= 0) return
        runCatching { if (ensureLoaded()) GopeedNative.nativeStop() }
        runningPort = 0
    }

    val port: Int get() = runningPort
    val lastError: String? get() = startError

    private var runningPort = 0

    private fun ensureLoaded(): Boolean {
        if (loaded) return true
        return try {
            System.loadLibrary("gopeedjni")
            loaded = true
            true
        } catch (e: Throwable) {
            startError = "loadLibrary: ${e.message}"
            logToFile("[gopeed] loadLibrary failed: ${e.message}")
            false
        }
    }

    private fun escape(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"")

    /** 把 Android 系统 CA 目录里的证书拼成一个 PEM 文件，供 Go 的 x509 读取 */
    @Volatile
    private var caBundlePath: String = ""

    private fun ensureCaBundle() {
        if (caBundlePath.isNotEmpty() && File(caBundlePath).isFile) return
        runCatching {
            val out = File(storageDirFor(AppContextHolder.appContext.filesDir.absolutePath), "cacert.pem")
            if (!out.isFile || out.length() < 1024) {
                val sb = StringBuilder()
                listOf(
                    "/system/etc/security/cacerts",
                    "/data/misc/keychain/certs-added",
                ).forEach { dir ->
                    File(dir).listFiles()?.filter { it.isFile }?.forEach { f ->
                        runCatching {
                            val text = f.readText(Charsets.ISO_8859_1)
                            if (text.contains("BEGIN CERTIFICATE")) sb.append(text).append('\n')
                        }
                    }
                }
                if (sb.isNotEmpty()) out.writeText(sb.toString(), Charsets.ISO_8859_1)
            }
            if (out.isFile && out.length() > 0) caBundlePath = out.absolutePath
        }.onFailure { logToFile("[gopeed] 生成 CA bundle 失败：${it.message}") }
    }

    /** 核心存储目录：放在应用私有目录，避免权限问题 */
    fun storageDirFor(appFilesDir: String): String {
        val dir = File(appFilesDir, "gopeed-core")
        if (!dir.exists()) dir.mkdirs()
        return dir.absolutePath
    }
}

/** 与 gopeed_jni.c 对应的 native 方法 */
object GopeedNative {
    external fun nativeStart(cfg: String): String
    external fun nativeStop()
    external fun nativeSetEnv(key: String, value: String): Int
}
