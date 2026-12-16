package com.octojet.app

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.octojet.app.data.GitHubApi
import com.octojet.app.data.Settings
import com.octojet.app.models.DownloadTask
import com.octojet.app.models.TaskStatus
import com.octojet.app.platform.DownloadEngine
import com.octojet.app.platform.createPlatformSettings
import com.octojet.app.state.DownloadState
import com.octojet.app.state.MirrorState
import com.octojet.app.ui.screens.TaskPanel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.skia.EncodedImageFormat

private class FakeEngine : DownloadEngine {
    override val tasks: StateFlow<Map<String, DownloadTask>> = MutableStateFlow(emptyMap())
    override suspend fun start(task: DownloadTask) {}
    override suspend fun pause(id: String) {}
    override suspend fun resume(id: String) {}
    override suspend fun remove(id: String) {}
    override fun open(id: String) {}
}

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val settings = Settings(createPlatformSettings())
    val api = GitHubApi.create(settings)
    val mirror = MirrorState(settings)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val state = DownloadState(api, settings, mirror, FakeEngine(), scope)

    val task0 = DownloadTask(
        id = "t1", filename = "x.apk", url = "https://example.invalid/x.apk", mirror = "m",
        status = TaskStatus.Downloading, size = 1000, received = 100, speed = 50,
        connections = 3, segmentsTotal = 5, segmentsDone = 1,
    )
    val holder = mutableStateOf(task0)
    val scene = ImageComposeScene(width = 1080, height = 900, density = Density(2.625f)) {
        TaskPanel(holder.value, state, {}, {})
    }
    val img1 = scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes
    holder.value = task0.copy(received = 500, speed = 200)
    val img2 = scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes
    holder.value = task0.copy(received = 900, speed = 300)
    val img3 = scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes
    fun h(b: ByteArray) = b.size.toString() + ":" + (b.fold(17) { a, x -> a * 31 + x }.toUInt())
    val h1 = h(img1); val h2 = h(img2); val h3 = h(img3)
    println("UI_PROGRESS_TEST $h1 | $h2 | $h3")
    println(if (h1 != h2 && h2 != h3) "UI_PROGRESS_TEST_PASS" else "UI_PROGRESS_TEST_FAIL")
    scene.close()
    kotlin.system.exitProcess(0)
}
