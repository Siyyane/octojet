package com.octojet.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.octojet.app.platform.AppContextHolder
import com.octojet.app.platform.logToFile

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 全局崩溃捕获：走 logToFile，落到 OctoJet/logs/octojet.log
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                // 崩溃块一次写完：标题 + 异常摘要 + 堆栈，方便整段复制
                val sb = StringBuilder()
                sb.append("[CRASH] ${thread.name} · ${throwable.javaClass.simpleName}: ${throwable.message ?: "-"}")
                throwable.stackTrace.take(40).forEach { sb.append("\n    at $it") }
                throwable.cause?.let { cause ->
                    sb.append("\nCaused by: ${cause.javaClass.simpleName}: ${cause.message ?: "-"}")
                    cause.stackTrace.take(20).forEach { sb.append("\n    at $it") }
                }
                logToFile(sb.toString())
                com.octojet.app.platform.flushLogFileNow()
                runCatching { com.octojet.app.platform.publishLogToPublic() }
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

    override fun onStop() {
        // 退后台前把缓冲里的日志刷盘，避免进程被回收时丢掉最后几行
        com.octojet.app.platform.flushLogFileNow()
        super.onStop()
    }

    override fun onDestroy() {
        com.octojet.app.platform.flushLogFileNow()
        if (com.octojet.app.platform.ActivityHolder.activity === this) {
            com.octojet.app.platform.ActivityHolder.activity = null
        }
        super.onDestroy()
    }
}
