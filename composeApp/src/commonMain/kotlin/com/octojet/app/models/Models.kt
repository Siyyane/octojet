package com.octojet.app.models

import com.octojet.app.platform.currentTimeMillis
import kotlinx.serialization.Serializable

/** 下载任务状态 */
enum class TaskStatus { Queued, Downloading, Paused, Done, Error, Canceled }

/** 镜像节点状态 */
@Serializable
enum class MirrorState { Ok, Down, Unknown, Off }

/** 下载任务 */
data class DownloadTask(
    val id: String,
    val filename: String,
    val url: String,
    val mirror: String = "直连",
    val status: TaskStatus = TaskStatus.Queued,
    val size: Long = 0,
    val received: Long = 0,
    val speed: Long = 0,
    val createdAt: Long = currentTimeMillis(),
    val finishedAt: Long = 0,
    /** 打开 / 删除用的真实路径：下载中是临时文件，完成后换成公开下载目录里的文件 */
    val path: String = "",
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
