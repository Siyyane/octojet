package com.octojet.app.models

import com.octojet.app.platform.currentTimeMillis
import kotlinx.serialization.Serializable

/** 下载任务状态 */
enum class TaskStatus { Queued, Downloading, Paused, Done, Error, Canceled }

/** 镜像节点状态 */
@Serializable
enum class MirrorState { Ok, Down, Unknown, Off }

/** 一个可下载的来源（节点前缀 + 直链，或直连） */
data class DownloadSource(
    val url: String,
    val mirror: String,
)

/**
 * 一次取源的网络轨迹：用来把「这个包到底是怎么拿到的」原样摊给用户看。
 *
 * [url] 是真正发出去的完整请求地址（节点前缀 + 直链），[finalUrl] 是跟随重定向后的落地地址，
 * 两者不同就说明中间被跳过一次，这类节点在换源时优先级要降低。
 */
data class NetLeg(
    val label: String = "",
    val url: String = "",
    val status: Int = 0,
    val finalUrl: String = "",
    val contentType: String = "",
    val bytes: Long = 0,
    val elapsedMs: Long = 0,
    val error: String = "",
)


/** 已发布到系统下载目录的文件记录（跨进程保留，供「已下载文件」界面展示与删除） */
@Serializable
data class SavedDownload(
    val filename: String,
    val size: Long = 0,
    val publicPath: String = "",
    val localPath: String = "",
    val mirror: String = "",
    val savedAt: Long = 0,
)

/** 下载任务 */
data class DownloadTask(
    val id: String,
    val filename: String,
    val url: String,
    val mirror: String = "直连",
    val status: TaskStatus = TaskStatus.Queued,
    /** GitHub 登记的资产大小；用于收尾断言，0 表示未知 */
    val size: Long = 0,
    val received: Long = 0,
    val speed: Long = 0,
    val createdAt: Long = currentTimeMillis(),
    val finishedAt: Long = 0,
    /** 安装 / 打开用的真实路径：应用私有 staging（FileProvider 可读） */
    val path: String = "",
    /** 发布到系统下载目录后的路径（MediaStore content:// 或文件路径），只用于展示与删除 */
    val publicPath: String = "",
    /** 备用来源：当前节点失败后按顺序自动换，最后兜底直连 GitHub */
    val alternatives: List<DownloadSource> = emptyList(),
    /** GitHub 资产 digest（sha256），有就强校验 */
    val sha256: String? = null,
    /** 交付门禁是否通过 */
    val verified: Boolean = false,
    /** 非致命提示，例如「体积与登记值不一致」 */
    val note: String = "",
    /** 失败原因（含状态码 / 校验结论），直接给用户看 */
    val error: String = "",
    /** 第几个源 / 共几个源 */
    val attempt: Int = 0,
    val totalAttempts: Int = 0,
    /** 分段并发路数（0 = 单连接） */
    val connections: Int = 0,
    /** 分段总数 / 已完成段数 */
    val segmentsTotal: Int = 0,
    val segmentsDone: Int = 0,
    /** 本次下载走过的每一条网络路径（换源、分段、重定向都记一条），用于详情页复制 */
    val trails: List<NetLeg> = emptyList(),
)

/** 加速镜像节点 */
@Serializable
data class Mirror(
    val id: String,
    val name: String,
    val prefix: String = "",
    val enabled: Boolean = true,
    val state: MirrorState = MirrorState.Unknown,
    val latencyMs: Long = -1,
) {
    val host: String
        get() = if (prefix.isBlank()) "直接连接 github.com"
        else prefix.replace(Regex("^https?://"), "").trimEnd('/')
}

/** Release 资产 */
@Serializable
data class ReleaseAsset(
    val name: String = "",
    val size: Long = 0,
    val url: String = "",
    /** GitHub 新接口给的 `digest: sha256:...`，老资产为空 */
    val sha256: String? = null,
)

/** 单个 Release */
@Serializable
data class Release(
    val tag: String = "",
    val name: String = "",
    val publishedAt: String = "",
    val prerelease: Boolean = false,
    val body: String = "",
    val assets: List<ReleaseAsset> = emptyList(),
)

/** 仓库搜索结果 */
data class RepoResult(
    val fullName: String,
    val owner: String,
    val repo: String,
)

/** 仓库元信息 */
data class RepoMeta(
    val stars: Long = 0,
    val forks: Long = 0,
    val openIssues: Long = 0,
    val description: String = "",
    val language: String = "",
    val updatedAt: String = "",
    val createdAt: String = "",
    val htmlUrl: String = "",
)

/** 用户资料 */
data class UserProfile(
    val login: String,
    val name: String,
    val publicRepos: Int? = null,
    val avatarUrl: String = "",
)

/** 登录平台 */
enum class Platform(val label: String) {
    GitHub("GitHub"), GitLab("GitLab"), Gitee("Gitee"), Guest("游客")
}

/** 星标项目 */
@Serializable
data class StarredRepo(
    val fullName: String,
    val stars: Long,
    val language: String = "",
    val pushedAt: String = "",
)
