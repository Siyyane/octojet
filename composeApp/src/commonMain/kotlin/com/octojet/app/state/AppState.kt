package com.octojet.app.state

import com.octojet.app.data.Settings
import com.octojet.app.models.Platform
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** 全局外观状态：主题 / 主题色 / Material / 触摸反馈 */
class AppState(private val settings: Settings) {
    var darkMode by mutableStateOf(settings.darkMode)
    var accent by mutableStateOf(settings.accent)
    var material by mutableStateOf(settings.material)
    var touch by mutableStateOf(settings.touch)
    var platform by mutableStateOf(settings.platform)
    var bgImage by mutableStateOf(settings.bgImage)
    var customHue by mutableStateOf(settings.customHue)
    var customSat by mutableStateOf(settings.customSat)

    fun changeBgImage(path: String?) {
        bgImage = path
        settings.bgImage = path
    }

    fun applyCustomColor(hex: String, hue: Float, sat: Float) {
        customHue = hue
        customSat = sat
        settings.customHue = hue
        settings.customSat = sat
        changeAccent(hex)
    }

    fun toggleDark() {
        darkMode = !darkMode
        settings.darkMode = darkMode
    }

    fun changeAccent(hex: String) {
        accent = hex
        settings.accent = hex
    }

    fun changeMaterial(on: Boolean) {
        material = on
        settings.material = on
    }

    fun changeTouch(mode: String) {
        touch = mode
        settings.touch = mode
    }

    fun changePlatform(p: Platform) {
        platform = p
        settings.platform = p
    }
}
