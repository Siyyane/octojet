package com.octojet.app.platform

/**
 * 系统下载器（Android DownloadManager）。
 *
 * 为什么用它：浏览器能秒开下载、App 里却干等，差别不在节点也不在协议，
 * 而在**进程**。DownloadManager 跑在系统进程里，有自己的 DNS、TLS 与会话，
 * 完全不受应用进程里那套网络状态影响（真机上出现过「同一刻测速能解析、
 * 下载全解析失败、浏览器却正常」）。把它当成一台内置浏览器来用，是唯一
 * 能真正复现浏览器行为的路子。
 *
 * 交给系统之后，App 的角色只有一个：**观察**。
 * 不停任务、不删文件、不重开——系统下载器自己会重试、会续传；
 * 我们一插手动掉任务，已经下到的字节就全废了，表现就是「下一会停一会又重下」。
 *
 * 状态值与 `android.app.DownloadManager` 的 STATUS_* 对齐：
 * 1 等待 / 2 下载中 / 4 暂停 / 8 成功 / 16 失败。
 */
data class SystemDownload(
    val status: Int,
    val received: Long,
    val total: Long,
    /** 完成后的本地 uri（content://），失败时为空 */
    val localUri: String,
    /** 失败原因 */
    val reason: String,
    /** 系统登记的落地文件绝对路径（下载中可能是 ROM 的临时文件） */
    val localPath: String = "",
)

const val SYS_DL_PENDING = 1
const val SYS_DL_RUNNING = 2
const val SYS_DL_PAUSED = 4
const val SYS_DL_SUCCESS = 8
const val SYS_DL_FAILED = 16

/** 当前平台有没有系统下载器可用 */
expect fun systemDownloadAvailable(): Boolean

/** 入队，返回系统下载 id；失败返回 -1 */
expect fun enqueueSystemDownload(url: String, filename: String, mime: String): Long

/** 查询进度与结果 */
expect fun querySystemDownload(id: Long): SystemDownload?

/**
 * 按文件名找「还在跑」的系统下载任务（等待 / 下载中 / 暂停），找不到返回 -1。
 *
 * 有了它，同一个包的重试就是**接着下**：重新入队会把已下载的字节清零重写，
 * 这是「下一会停一会又重新开始」的直接原因。
 */
expect fun findActiveSystemDownload(filename: String): Long

/** 清掉这个文件名下已经结束（成功/失败）的系统任务，避免占用同名目的地 */
expect fun removeFinishedSystemDownload(filename: String)

/**
 * 系统下载器目录里是否已经躺着一个下完的同名文件，有就返回绝对路径，没有返回空。
 *
 * 场景：App 被系统回收 / 用户杀掉进程时，系统下载器还在跑并且会跑完。
 * 下次点同一个包时认领这份现成的，不要从头再下一遍 285MB。
 */
expect fun takeExistingSystemDownloadFile(filename: String): String

/** 落地文件当前字节数（读不到返回 0）；给进度做兜底，不依赖系统上报 */
expect fun systemDownloadBytes(id: Long): Long

/** 把下载完成的文件复制到指定路径，供校验与安装使用 */
expect fun copySystemDownloadTo(id: Long, destPath: String): Boolean

/** 从系统下载列表里移除（清理用） */
expect fun removeSystemDownload(id: Long)
