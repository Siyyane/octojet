package com.octojet.app.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.octojet.app.data.GitHubApi
import com.octojet.app.data.Settings
import com.octojet.app.models.DownloadTask
import com.octojet.app.models.Mirror
import com.octojet.app.models.Release
import com.octojet.app.models.ReleaseAsset
import com.octojet.app.models.RepoMeta
import com.octojet.app.models.RepoResult
import com.octojet.app.models.TaskStatus
import com.octojet.app.platform.DownloadEngine
import com.octojet.app.platform.currentTimeMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** 页面层级：搜索/结果页 ↔ 项目详情（都在同一屏内联） */
enum class DownloadStage { Initial, Detail }

/** 下载页状态机 */
class DownloadState(
    private val api: GitHubApi,
    private val settings: Settings,
    private val mirrorState: MirrorState,
    val engine: DownloadEngine,
    private val scope: CoroutineScope,
) {
    var input by mutableStateOf("")
    var stage by mutableStateOf(DownloadStage.Initial)

    var searching by mutableStateOf(false)
    var searched by mutableStateOf(false)
    var repos by mutableStateOf<List<RepoResult>>(emptyList())
    var releases by mutableStateOf<List<Release>>(emptyList())
    var repoMeta by mutableStateOf<RepoMeta?>(null)
    var error by mutableStateOf<String?>(null)
    var currentRepo by mutableStateOf<RepoResult?>(null)

    /** 待选节点的资产（点下载后先选节点） */
    var pendingAsset by mutableStateOf<ReleaseAsset?>(null)

    var tasks by mutableStateOf<Map<String, DownloadTask>>(emptyMap())

    /** 最近搜索（持久化，最新在前） */
    var recentSearches by mutableStateOf(settings.recentSearches)

    // 搜索缓存（同 query 秒回）
    private val cache = mutableMapOf<String, Pair<List<RepoResult>, Long>>()
    private var searchJob: Job? = null
    private var searchSeq = 0

    init {
        scope.launch { engine.tasks.collectLatest { tasks = it } }
    }

    fun search() {
        val q = input.trim().take(180)
        if (q.isEmpty()) return

        searchJob?.cancel()
        error = null
        searched = false
        repos = emptyList()

        // 直接给 owner/repo 或 GitHub 链接时跳过搜索接口，秒开
        parseRepoSpec(q)?.let { direct ->
            openRepo(direct)
            return
        }

        val cacheKey = q.lowercase()
        val hit = cache[cacheKey]
        if (hit != null && currentTimeMillis() - hit.second < 300_000) {
            repos = hit.first
            searched = true
            searching = false
            return
        }

        // 记录最近搜索（去重、最新在前）
        recentSearches = (listOf(q) + recentSearches.filterNot { it.equals(q, true) }).take(20)
        settings.recentSearches = recentSearches

        val seq = ++searchSeq
        searching = true
        searchJob = scope.launch(Dispatchers.Default) {
            try {
                val list = api.searchRepos(q, limit = 12)
                if (seq != searchSeq) return@launch
                repos = list
                searched = true
                cache[cacheKey] = list to currentTimeMillis()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                if (seq != searchSeq) return@launch
                error = e.message ?: "搜索失败，请检查网络后重试"
                searched = true
            } finally {
                if (seq == searchSeq) searching = false
            }
        }
    }

    /** 解析 owner/repo 或 GitHub 链接 */
    private fun parseRepoSpec(raw: String): RepoResult? {
        val text = raw.trim().removeSuffix(".git")
        val urlLike = Regex("""(?:https?://)?(?:www\.)?github\.com/([A-Za-z0-9._-]+)/([A-Za-z0-9._-]+)""")
            .find(text)
        if (urlLike != null) {
            val owner = urlLike.groupValues[1]
            val repo = urlLike.groupValues[2]
            if (owner.isNotBlank() && repo.isNotBlank()) return RepoResult("$owner/$repo", owner, repo)
        }
        val plain = Regex("""^([A-Za-z0-9._-]+)/([A-Za-z0-9._-]+)$""").find(text)
        if (plain != null) {
            val owner = plain.groupValues[1]
            val repo = plain.groupValues[2]
            return RepoResult("$owner/$repo", owner, repo)
        }
        return null
    }

    fun openRepo(repo: RepoResult) {
        currentRepo = repo
        stage = DownloadStage.Detail
        // 自动把仓库地址回填到粘贴栏
        input = "https://github.com/${repo.owner}/${repo.repo}"
        scope.launch(Dispatchers.Default) {
            searching = true
            error = null
            try {
                releases = api.releaseList(repo.owner, repo.repo)
                repoMeta = api.repoMeta(repo.owner, repo.repo)
                // 获取到包体后，回填首个资产直链
                releases.firstOrNull()?.assets?.firstOrNull()?.let { first ->
                    if (first.url.isNotBlank()) input = first.url
                }
            } catch (e: Exception) {
                error = e.message ?: "获取 Release 失败"
            } finally {
                searching = false
            }
        }
    }

    /** 逐级返回：详情 → 搜索结果 → 初始 */
    fun back(): Boolean = when (stage) {
        DownloadStage.Detail -> {
            stage = DownloadStage.Initial
            releases = emptyList()
            repoMeta = null
            currentRepo = null
            pendingAsset = null
            error = null
            true
        }
        DownloadStage.Initial -> false
    }

    /** 是否还有可返回的上层（用于系统返回键 / 侧滑） */
    val canGoBack: Boolean
        get() = stage == DownloadStage.Detail || pendingAsset != null

    /** 请求下载某资产：先选节点 */
    fun requestDownload(asset: ReleaseAsset) {
        if (asset.url.isBlank()) return
        pendingAsset = asset
    }

    /** 用指定节点开始下载 */
    fun startWithMirror(asset: ReleaseAsset, mirror: Mirror?) {
        val url = when {
            mirror == null || mirror.prefix.isBlank() -> asset.url
            else -> mirror.prefix + asset.url
        }
        val task = DownloadTask(
            id = "t-" + currentTimeMillis().toString(36),
            filename = asset.name,
            url = url,
            mirror = mirror?.name ?: "直连",
            status = TaskStatus.Queued,
            size = asset.size,
        )
        pendingAsset = null
        scope.launch { engine.start(task) }
    }

    /** 在内联面板里换一个设备端的包体 */
    fun pickAsset(asset: ReleaseAsset) { pendingAsset = asset }

    fun cancelPick() { pendingAsset = null }

    fun pause(id: String) = scope.launch { engine.pause(id) }
    fun resume(id: String) = scope.launch { engine.resume(id) }
    fun remove(id: String) = scope.launch { engine.remove(id) }

    /** 搜索缓存条目数（结果缓存 + 最近搜索） */
    val cachedSearchCount: Int get() = cache.size

    fun clearSearchCache() {
        cache.clear()
        repos = emptyList()
        searched = false
        error = null
    }

    fun clearRecentSearches() {
        recentSearches = emptyList()
        settings.recentSearches = emptyList()
    }
    fun open(id: String) = engine.open(id)

    /** 只清空搜索结果（保留输入框内容） */
    fun clearResults() {
        repos = emptyList()
        error = null
        searched = false
    }

    fun clearAll() {
        input = ""
        repos = emptyList()
        releases = emptyList()
        repoMeta = null
        currentRepo = null
        error = null
        stage = DownloadStage.Initial
    }

    val activeTasks: List<DownloadTask>
        get() = tasks.values.filter {
            it.status == TaskStatus.Downloading || it.status == TaskStatus.Queued || it.status == TaskStatus.Paused
        }.sortedByDescending { it.createdAt }

    val doneTasks: List<DownloadTask>
        get() = tasks.values.filter {
            it.status == TaskStatus.Done || it.status == TaskStatus.Error || it.status == TaskStatus.Canceled
        }.sortedByDescending { it.createdAt }
}
