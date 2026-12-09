package com.octojet.app

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.octojet.app.platform.logToFile

fun main() {
    val prev = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
        runCatching {
            logToFile("[CRASH] ${thread.name}")
            throwable.stackTrace.forEach { logToFile("    at $it") }
        }
        prev?.uncaughtException(thread, throwable)
    }
    logToFile("[app] main() started")
    application {
        Window(onCloseRequest = ::exitApplication, title = "OctoJet") {
            App()
        }
    }
}
