package com.octojet.app.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.octojet.app.data.GitHubApi
import com.octojet.app.data.Settings
import com.octojet.app.models.Platform
import com.octojet.app.models.StarredRepo
import com.octojet.app.models.UserProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** 用户中心：登录状态 / 资料 / 星标 */
class UserState(
    private val api: GitHubApi,
    private val settings: Settings,
    private val scope: CoroutineScope,
) {
    var profile by mutableStateOf<UserProfile?>(null)
    var starred by mutableStateOf<List<StarredRepo>>(emptyList())
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)

    init {
        // 冷启动先恢复上次的登录态：令牌在 SharedPreferences 里，更新软件也不会丢
        restore()
    }

    /** 用本地缓存的账号信息恢复登录态（不阻塞界面），随后后台校准 */
    fun restore() {
        val token = settings.currentToken()
        if (settings.platform == Platform.Guest || token.isNullOrBlank()) {
            profile = null
            starred = emptyList()
            return
        }
        val cachedLogin = settings.cachedLogin
        if (!cachedLogin.isNullOrBlank()) {
            profile = UserProfile(
                login = cachedLogin,
                name = settings.cachedName?.takeIf { it.isNotBlank() && !it.equals("null", true) } ?: cachedLogin,
            )
            starred = settings.cachedStarred
        }
        refresh()
    }

    /**
     * 展示名。GitHub 的 `name` 允许为 null，接口或缓存里会留下 "null" 字面量，
     * 直接显示就成了截图里那个 null；这里统一回退到 login。
     */
    fun displayName(): String {
        val p = profile ?: return "未登录"
        val name = p.name.trim()
        val login = p.login.trim()
        val usableName = name.takeIf { it.isNotEmpty() && !it.equals("null", true) && !it.equals("undefined", true) }
        return usableName ?: login.takeIf { it.isNotEmpty() && !it.equals("null", true) } ?: "未登录"
    }

    val platform: Platform get() = settings.platform
    val isLoggedIn: Boolean get() = profile != null

    /** 带令牌登录：保存令牌并拉取资料 */
    fun login(p: Platform, token: String) {
        val t = token.trim()
        if (t.isBlank()) {
            error = "请输入访问令牌"
            return
        }
        when (p) {
            Platform.GitHub -> settings.githubToken = t
            Platform.GitLab -> settings.gitlabToken = t
            Platform.Gitee -> settings.giteeToken = t
            Platform.Guest -> {}
        }
        settings.platform = p
        refresh()
    }

    fun refresh() {
        val token = settings.currentToken()
        if (platform == Platform.Guest || token.isNullOrBlank()) {
            profile = null
            starred = emptyList()
            return
        }
        loading = true
        error = null
        scope.launch(Dispatchers.Default) {
            try {
                val p = api.userProfile(platform, token)
                if (p != null) {
                    profile = p
                    settings.cachedLogin = p.login
                    settings.cachedName = p.name
                }
                val st = api.starred(platform, token)
                starred = st
                settings.cachedStarred = st
            } catch (e: Exception) {
                error = e.message ?: "网络请求失败"
            } finally {
                loading = false
            }
        }
    }

    fun logout() {
        // 逐个清理本地登录态：任何一项写失败都不该让界面崩掉
        runCatching {
            settings.githubToken = null
            settings.gitlabToken = null
            settings.giteeToken = null
            settings.platform = Platform.Guest
            settings.cachedLogin = null
            settings.cachedName = null
            settings.cachedStarred = emptyList()
        }
        profile = null
        starred = emptyList()
        error = null
        loading = false
    }
}
