package com.octojet.app

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.prefs.Preferences

/** 离屏渲染：深浅两套 × 三个页面，输出 PNG 供设计走查（仅桌面调试，不进 Android 包） */
@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val outDir = File(System.getProperty("octojet.previewDir") ?: "preview")
    outDir.mkdirs()
    val prefs = Preferences.userRoot().node("octojet")
    val w = 1080
    val h = 2340
    val names = listOf("home" to 0, "nodes" to 1, "user" to 2)

    // 先浅色
    prefs.put("theme", "light"); prefs.flush()
    render(outDir, w, h, names, "light")

    // 再深色
    prefs.put("theme", "dark"); prefs.flush()
    render(outDir, w, h, names, "dark")

    // Material 材质开启后的用户页（检查外观卡片是否正常）
    prefs.put("material", "true"); prefs.flush()
    render(outDir, w, h, listOf("user" to 2), "material")
    prefs.put("material", "false"); prefs.flush()

    println("done")
}

@OptIn(ExperimentalComposeUiApi::class)
private fun render(outDir: File, w: Int, h: Int, names: List<Pair<String, Int>>, prefix: String) {
    names.forEach { (name, tab) ->
        val scene = ImageComposeScene(width = w, height = h, density = Density(2.625f)) {
            App(startTab = tab, skipSplash = true)
        }
        val image = scene.render()
        val data = image.encodeToData(EncodedImageFormat.PNG)
        if (data != null) {
            val f = File(outDir, "${prefix}_$name.png")
            f.writeBytes(data.bytes)
            println("rendered -> ${f.absolutePath}")
        }
        scene.close()
    }
}
