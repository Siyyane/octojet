package com.octojet.app

import com.octojet.app.models.DownloadTask
import com.octojet.app.models.TaskStatus
import com.octojet.app.platform.createDownloadEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.io.File
import java.security.MessageDigest

private fun sha256(f: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    f.inputStream().use { input ->
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            md.update(buf, 0, n)
        }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
}

/** 桌面端下载引擎冒烟测试（对本机 Range 服务器验证分段并发） */
fun runEngineSmokeTest(): Unit = runBlocking {
    val dir = "/root/workspace/octojet-kmp/tmp-dl"
    File(dir).mkdirs()
    File(dir, "local_test.bin").delete()

    val threads = System.getenv("SMOKE_THREADS")?.toIntOrNull() ?: 4
    val engine = createDownloadEngine(dir) { threads }
    val task = DownloadTask(
        id = "smoke-1",
        filename = "local_test.bin",
        url = System.getenv("SMOKE_URL") ?: "http://127.0.0.1:8899/file.bin",
        mirror = "local",
        status = TaskStatus.Queued,
    )

    val started = System.currentTimeMillis()
    engine.start(task)

    var lastLog = 0L
    while (true) {
        val t = engine.tasks.value[task.id]
        val now = System.currentTimeMillis()
        if (t != null && now - lastLog > 200) {
            println("progress: ${t.received}/${t.size} speed=${t.speed}B/s status=${t.status}")
            lastLog = now
        }
        if (t == null || t.status == TaskStatus.Done || t.status == TaskStatus.Error) {
            val elapsed = (now - started) / 1000.0
            val f = File(dir, "local_test.bin.part")
            val src = File("/root/workspace/octojet-kmp/tmp-srv/file.bin")
            val ok = t?.status == TaskStatus.Done &&
                f.length() == src.length() &&
                sha256(f) == sha256(src)
            println("final: status=${t?.status} received=${t?.received} elapsed=${elapsed}s")
            println("file: len=${f.length()} srcLen=${src.length()} hashMatch=${f.exists() && sha256(f) == sha256(src)}")
            println(if (ok) "SMOKE_TEST_PASS threads=$threads" else "SMOKE_TEST_FAIL threads=$threads")
            break
        }
        delay(300)
    }
    kotlin.system.exitProcess(0)
}
