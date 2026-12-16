package com.octojet.app.data

import com.octojet.app.models.Mirror
import com.octojet.app.models.Platform
import com.russhwolf.settings.Settings
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 应用配置（跨平台，multiplatform-settings 持久化） */
class Settings(private val prefs: Settings) {
    companion object {
        const val KEY_THEME = "theme"
        const val KEY_ACCENT = "accent"
        const val KEY_MATERIAL = "material"
        const val KEY_TOUCH = "touch"
        const val KEY_PLATFORM = "platform"
        const val KEY_GH_TOKEN = "gh_token"
        const val KEY_GL_TOKEN = "gl_token"
        const val KEY_GITEE_TOKEN = "gitee_token"
        const val KEY_MIRRORS = "mirrors"
        const val KEY_THREADS = "threads"
        const val KEY_DOWNLOAD_DIR = "download_dir"
        const val KEY_MIRRORS_SEEDED = "mirrors_seeded"
        const val KEY_BG_IMAGE = "bg_image"
        const val KEY_RECENT_SEARCH = "recent_search"
        const val KEY_USER_LOGIN = "user_login"
        const val KEY_USER_NAME = "user_name"
        const val KEY_STARRED = "user_starred"
        const val KEY_CUSTOM_HUE = "custom_hue"
        const val KEY_CUSTOM_SAT = "custom_sat"
        const val KEY_DOWNLOAD_HISTORY = "download_history"
    }

    var darkMode: Boolean
        get() = prefs.getStringOrNull(KEY_THEME) != "light"
        set(value) = prefs.putString(KEY_THEME, if (value) "dark" else "light")

    var accent: String
        get() = prefs.getStringOrNull(KEY_ACCENT) ?: "#c8f651"
        set(value) = prefs.putString(KEY_ACCENT, value)

    var material: Boolean
        get() = prefs.getBooleanOrNull(KEY_MATERIAL) ?: false
        set(value) = prefs.putBoolean(KEY_MATERIAL, value)

    var touch: String
        get() = prefs.getStringOrNull(KEY_TOUCH) ?: "ripple"
        set(value) = prefs.putString(KEY_TOUCH, value)

    var platform: Platform
        get() = runCatching { Platform.valueOf(prefs.getStringOrNull(KEY_PLATFORM) ?: "") }.getOrElse { Platform.Guest }
        set(value) = prefs.putString(KEY_PLATFORM, value.name)

    var githubToken: String?
        get() = prefs.getStringOrNull(KEY_GH_TOKEN)
        set(value) = putNullable(KEY_GH_TOKEN, value)

    var gitlabToken: String?
        get() = prefs.getStringOrNull(KEY_GL_TOKEN)
        set(value) = putNullable(KEY_GL_TOKEN, value)

    var giteeToken: String?
        get() = prefs.getStringOrNull(KEY_GITEE_TOKEN)
        set(value) = putNullable(KEY_GITEE_TOKEN, value)

    var threads: Int
        get() = prefs.getIntOrNull(KEY_THREADS) ?: 16
        set(value) = prefs.putInt(KEY_THREADS, value)

    /** 自定义背景图本地路径 */
    var bgImage: String?
        get() = prefs.getStringOrNull(KEY_BG_IMAGE)
        set(value) = putNullable(KEY_BG_IMAGE, value)

    /** 自定义色相 0..360 */
    var customHue: Float
        get() = prefs.getFloat(KEY_CUSTOM_HUE, 78f)
        set(value) = prefs.putFloat(KEY_CUSTOM_HUE, value)

    /** 自定义鲜艳度 0..1 */
    var customSat: Float
        get() = prefs.getFloat(KEY_CUSTOM_SAT, 0.78f)
        set(value) = prefs.putFloat(KEY_CUSTOM_SAT, value)

    /** 是否已播种过默认镜像（避免用户清空后又被塞回来） */
    var mirrorsSeeded: Boolean
        get() = prefs.getBooleanOrNull(KEY_MIRRORS_SEEDED) ?: false
        set(value) = prefs.putBoolean(KEY_MIRRORS_SEEDED, value)

    /** 上次登录的账号信息（离线也能显示已登录，联网后自动校准） */
    var cachedLogin: String?
        get() = prefs.getStringOrNull(KEY_USER_LOGIN)
        set(value) = putNullable(KEY_USER_LOGIN, value)

    var cachedName: String?
        get() = prefs.getStringOrNull(KEY_USER_NAME)
        set(value) = putNullable(KEY_USER_NAME, value)

    var cachedStarred: List<com.octojet.app.models.StarredRepo>
        get() = runCatching {
            Json.decodeFromString<List<com.octojet.app.models.StarredRepo>>(
                prefs.getStringOrNull(KEY_STARRED) ?: "[]"
            )
        }.getOrElse { emptyList() }
        // 缓存写失败不能影响主流程（登出时也会走这里）
        set(value) {
            runCatching {
                prefs.putString(KEY_STARRED, Json.encodeToString(value.take(100)))
            }
        }

    /** 最近搜索（最多 20 条，最新在前） */
    var recentSearches: List<String>
        get() = runCatching {
            Json.decodeFromString<List<String>>(prefs.getStringOrNull(KEY_RECENT_SEARCH) ?: "[]")
        }.getOrElse { emptyList() }
        set(value) = prefs.putString(KEY_RECENT_SEARCH, Json.encodeToString(value.take(20)))


    /** 已下载文件记录（最多 100 条，最新在前） */
    var savedDownloads: List<com.octojet.app.models.SavedDownload>
        get() = runCatching {
            Json.decodeFromString<List<com.octojet.app.models.SavedDownload>>(
                prefs.getStringOrNull(KEY_DOWNLOAD_HISTORY) ?: "[]"
            )
        }.getOrElse { emptyList() }
        set(value) {
            runCatching { prefs.putString(KEY_DOWNLOAD_HISTORY, Json.encodeToString(value.take(100))) }
        }

    fun currentToken(): String? = when (platform) {
        Platform.GitHub -> githubToken
        Platform.GitLab -> gitlabToken
        Platform.Gitee -> giteeToken
        Platform.Guest -> null
    }

    fun saveMirrors(list: List<Mirror>) {
        prefs.putString(KEY_MIRRORS, Json.encodeToString(list))
    }

    fun loadMirrors(): List<Mirror> = runCatching {
        Json.decodeFromString<List<Mirror>>(prefs.getStringOrNull(KEY_MIRRORS) ?: "[]")
    }.getOrElse { emptyList() }

    private fun putNullable(key: String, value: String?) {
        if (value == null) prefs.remove(key) else prefs.putString(key, value)
    }
}
