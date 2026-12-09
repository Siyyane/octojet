package com.octojet.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.octojet.app.platform.AppContextHolder
import com.octojet.app.platform.logToFile
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 全局崩溃捕获：写 octojet.log，便于排查
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val dir = getExternalFilesDir(null) ?: filesDir
                val f = File(dir, "octojet.log")
                f.appendText("${System.currentTimeMillis()} [CRASH] ${thread.name}\n")
                throwable.stackTrace.forEach { f.appendText("    at $it\n") }
                f.appendText("\n")
                // 内部兜底
                runCatching { File(filesDir, "octojet.log").appendText("${System.currentTimeMillis()} [CRASH] ${thread.name}\n") }
            }
            prev?.uncaughtException(thread, throwable)
        }

        // 全屏：内容延伸到状态栏/导航栏后面，顶部不再有色差
        com.octojet.app.platform.AppContextHolder.appContext = applicationContext
        com.octojet.app.platform.ActivityHolder.activity = this
        runCatching {
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            // 刘海屏/挖孔屏：内容延伸到安全区，配合调用的 insets padding
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                window.attributes.layoutInDisplayCutoutMode =
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                window.isStatusBarContrastEnforced = false
                window.isNavigationBarContrastEnforced = false
            }
        }
        logToFile("[app] MainActivity.onCreate")
        setContent { App() }
    }

    override fun onDestroy() {
        if (com.octojet.app.platform.ActivityHolder.activity === this) {
            com.octojet.app.platform.ActivityHolder.activity = null
        }
        super.onDestroy()
    }
}
