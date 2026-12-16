package com.octojet.app.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.octojet.app.data.GitHubApi
import com.octojet.app.data.Settings
import com.octojet.app.models.DownloadSource
import com.octojet.app.models.DownloadTask
import com.octojet.app.models.Mirror
import com.octojet.app.models.Release
import com.octojet.app.models.ReleaseAsset
import com.octojet.app.models.RepoMeta
import com.octojet.app.models.RepoResult
import com.octojet.app.models.SavedDownload
import com.octojet.app.models.TaskStatus
import com.octojet.app.platform.DownloadEngine
import com.octojet.app.platform.DownloadVerify
import com.octojet.app.platform.deleteFile
import com.octojet.app.platform.listPublicDownloadedFiles
import com.octojet.app.platform.currentTimeMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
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

    /** 下载面板聚焦的任务 id：点「开始加速下载」后自动展开详情 */
    var focusTaskId by mutableStateOf<String?>(null)

    /** 详情卡是否已收起（收起后只留一条紧凑任务条，加速节点列表保持隐藏） */
    var taskPanelCollapsed by mutableStateOf(false)

    /** 点过「开始加速下载」后，首页的加速节点列表保持隐藏 */
    var nodeListHidden by mutableStateOf(false)

    var tasks by mutableStateOf<Map<String, DownloadTask>>(emptyMap())

    /** 已下载并发布到系统下载目录的文件（持久化；重启后仍显示在「已下载文件」里） */
    var savedDownloads by mutableStateOf<List<SavedDownload>>(emptyList())

    /** 最近搜索（持久化，最新在前） */
    var recentSearches by mutableStateOf(settings.recentSearches)

    // 搜索缓存（同 query 秒回）；10 分钟内同一关键字不再打网络
    private val cache = mutableMapOf<String, Pair<List<RepoResult>, Long>>()
    // 仓库详情缓存：同一个仓库再次打开直接命中，省两轮往返
    private val repoCache = mutableMapOf<String, Pair<List<Release>, RepoMeta?>>()
    private var lastQuery: String? = null
    private companion object { const val CACHE_TTL_MS = 10 * 60 * 1000L }
    private var searchJob: Job? = null
    private var searchSeq = 0

    init {
        savedDownloads = settings.savedDownloads
        refreshSavedDownloads()
        scope.launch {
            engine.tasks.collectLatest { m ->
                tasks = m
                syncSavedDownloads(m)
            }
        }
    }

    /** 重新扫描公开下载目录，把其中实际存在的文件同步到列表（补上历史下载与启动前已存在的文件） */
    fun refreshSavedDownloads() {
        runCatching {
            val scanned = listPublicDownloadedFiles()
            val oldByPath = savedDownloads.associateBy { it.publicPath }
            val oldByName = savedDownloads.associateBy { it.filename }
            val merged = scanned.map { f ->
                val prev = oldByPath[f.path] ?: oldByName[f.filename]
                SavedDownload(
                    filename = f.filename,
                    size = f.size.takeIf { it > 0 } ?: prev?.size ?: 0,
                    publicPath = f.path,
                    localPath = prev?.localPath.orEmpty(),
                    mirror = prev?.mirror.orEmpty(),
                    savedAt = prev?.savedAt?.takeIf { it > 0 } ?: f.modifiedAt,
                )
            }.sortedByDescending { it.savedAt }
            savedDownloads = merged
            settings.savedDownloads = merged
        }
    }

    /** 把刚完成且校验通过的任务记入已下载文件列表（按公开路径去重），并写盘 */
    private fun syncSavedDownloads(m: Map<String, DownloadTask>) {
        var list = savedDownloads
        var changed = false
        m.values.filter {
            it.status == TaskStatus.Done && it.verified && it.publicPath.isNotBlank()
        }.sortedBy { it.finishedAt }.forEach { t ->
            if (list.none { it.publicPath == t.publicPath }) {
                list = listOf(
                    SavedDownload(
                        filename = t.filename,
                        size = t.received.takeIf { s -> s > 0 } ?: t.size,
                        publicPath = t.publicPath,
                        localPath = t.path,
                        mirror = t.mirror,
                        savedAt = t.finishedAt.takeIf { v -> v > 0 } ?: currentTimeMillis(),
                    ),
                ) + list
                changed = true
            }
        }
        if (changed) {
            savedDownloads = list.take(100)
            settings.savedDownloads = savedDownloads
        }
    }

    /** 从「已下载文件」删除一条记录，同时删除公开目录里的文件和对应的内存任务 */
    fun removeSaved(record: SavedDownload) {
        if (record.publicPath.isNotBlank()) runCatching { deleteFile(record.publicPath) }
        if (record.localPath.isNotBlank()) runCatching { deleteFile(record.localPath) }
        savedDownloads = savedDownloads.filterNot {
            it.publicPath == record.publicPath && it.filename == record.filename
        }
        settings.savedDownloads = savedDownloads
        tasks.values.firstOrNull {
            it.status == TaskStatus.Done && it.publicPath == record.publicPath
        }?.let { t -> scope.launch { engine.remove(t.id) } }
    }

    fun search() {
        val q = input.trim().take(180)
        if (q.isEmpty()) return

        searchJob?.cancel()
        error = null
        searched = false
        // 同一个关键字继续往下打（例如补字）时保留已有结果，避免列表闪成空白
        val prev = lastQuery
        if (prev == null || !q.startsWith(prev, ignoreCase = true)) repos = emptyList()

        // 直接给 owner/repo 或 GitHub 链接时跳过搜索接口，秒开
        parseRepoSpec(q)?.let { direct ->
            openRepo(direct)
            return
        }

        val cacheKey = q.lowercase()
        val hit = cache[cacheKey]
        if (hit != null && currentTimeMillis() - hit.second < CACHE_TTL_MS) {
            repos = hit.first
            searched = true
            searching = false
            lastQuery = q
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
                lastQuery = q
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
        val key = "${repo.owner}/${repo.repo}".lowercase()
        repoCache[key]?.let { (rel, meta) ->
            releases = rel
            repoMeta = meta
            rel.firstOrNull()?.assets?.firstOrNull()?.let { if (it.url.isNotBlank()) input = it.url }
            return
        }
        scope.launch(Dispatchers.Default) {
            searching = true
            error = null
            try {
                // Release 列表和仓库元信息没有依赖关系：并发取，省掉一轮串行往返
                val relDeferred = async { api.releaseList(repo.owner, repo.repo) }
                val metaDeferred = async { runCatching { api.repoMeta(repo.owner, repo.repo) }.getOrNull() }
                val rel = relDeferred.await()
                val meta = metaDeferred.await()
                releases = rel
                repoMeta = meta
                repoCache[key] = rel to meta
                rel.firstOrNull()?.assets?.firstOrNull()?.let { first ->
                    if (first.url.isNotBlank()) input = first.url
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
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
        nodeListHidden = false
    }

    /**
     * 用指定节点开始下载。
     *
     * 该节点只是「首选」：下载失败（404 / 投递网页 / 结构坏 / 摘要不符）会自动换下一个可用节点，
     * 最后一个兜底是直连 GitHub。这就是「导入链接后任务显示完成、包体却打不开」的正解——
     * 单节点一锤子买卖，坏响应会被当成成品收下。
     */
    fun startWithMirror(asset: ReleaseAsset, mirror: Mirror?) {
        if (asset.url.isBlank()) {
            error = "这条资产没有直链，换一个包体试试"
            return
        }
        val primary = if (mirror == null || mirror.prefix.isBlank()) {
            DownloadSource(asset.url, "直连 GitHub")
        } else {
            DownloadSource(mirrorState.rewrite(mirror.prefix, asset.url), mirror.name)
        }
        val task = DownloadTask(
            id = "t-" + currentTimeMillis().toString(36),
            filename = DownloadVerify.sanitizeName(asset.name.ifBlank { asset.url }),
            url = primary.url,
            mirror = primary.mirror,
            status = TaskStatus.Queued,
            size = asset.size,
            alternatives = mirrorState.fallbackSources(asset.url, excludePrefix = mirror?.prefix ?: "")
                // 首选源自身也要从兜底里剔掉：直连 GitHub 时 primary 就是 asset.url，
                // 不剔会在第一次失败后再用同一个地址重试一遍，白白多等一轮超时
                .filterNot { it.url == primary.url },
            sha256 = asset.sha256,
        )
        pendingAsset = null
        focusTaskId = task.id
        taskPanelCollapsed = false
        nodeListHidden = true
        scope.launch { engine.start(task) }
    }

    /** 在内联面板里换一个设备端的包体 */
    fun pickAsset(asset: ReleaseAsset) { pendingAsset = asset }

    /** 收起下载详情卡：变回一条紧凑任务条，节点列表仍然不显示 */
    fun collapseTaskPanel() { taskPanelCollapsed = true }

    /** 重新展开下载详情卡 */
    fun expandTaskPanel() { taskPanelCollapsed = false }

    fun cancelPick() { pendingAsset = null }

    fun pause(id: String) = scope.launch { engine.pause(id) }
    fun resume(id: String) {
        focusTaskId = id
        taskPanelCollapsed = false
        nodeListHidden = true
        scope.launch { engine.resume(id) }
    }
    fun remove(id: String) {
        val t = tasks[id]
        if (t != null && t.publicPath.isNotBlank()) {
            savedDownloads = savedDownloads.filterNot { it.publicPath == t.publicPath }
            settings.savedDownloads = savedDownloads
        }
        scope.launch { engine.remove(id) }
    }

    /** 搜索缓存条目数（结果缓存 + 最近搜索） */
    val cachedSearchCount: Int get() = cache.size

    fun clearSearchCache() {
        cache.clear()
        repoCache.clear()
        lastQuery = null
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
