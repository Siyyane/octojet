package com.octojet.app.data

import com.octojet.app.models.Platform
import com.octojet.app.models.Release
import com.octojet.app.models.ReleaseAsset
import com.octojet.app.models.RepoMeta
import com.octojet.app.models.RepoResult
import com.octojet.app.models.StarredRepo
import com.octojet.app.models.UserProfile
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** GitHub 解析 / 搜索 / Release / 用户相关 API（Ktor 多平台） */
class GitHubApi(
    private val client: HttpClient,
    private val settings: Settings,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun searchRepos(query: String, limit: Int = 12): List<RepoResult> {
        val raw = query.trim()
        // 中文/日文等非拉丁关键字：仓库名几乎匹配不到，改搜名称+描述+README，并按相关度排序
        val cjk = raw.any { it.code in 0x3040..0x30FF || it.code in 0x4E00..0x9FFF || it.code in 0xAC00..0xD7AF }
        val q = when {
            raw.contains("in:", ignoreCase = true) -> raw
            cjk -> "$raw in:name,description,readme"
            else -> "$raw in:name"
        }
        val resp: String = retrying {
            client.get("https://api.github.com/search/repositories") {
                parameter("q", q)
                parameter("per_page", limit)
                // 中文走相关度（默认排序），拉丁走星标排序
                if (!cjk) parameter("sort", "stars")
                header(HttpHeaders.Accept, "application/vnd.github+json")
                token()?.let { header(HttpHeaders.Authorization, "Bearer $it") }
                timeout {
                    requestTimeoutMillis = 7_000
                    connectTimeoutMillis = 5_000
                }
            }.body()
        }
        val arr = Json.parseToJsonElement(resp).jsonObject["items"]?.jsonArray ?: return emptyList()
        return arr.mapNotNull {
            val o = it.jsonObject
            val full = o["full_name"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val (owner, repo) = full.split("/", limit = 2).let { p -> p[0] to p[1] }
            RepoResult(full, owner, repo)
        }
    }

    suspend fun releaseList(owner: String, repo: String): List<Release> {
        val resp: String = client.get("https://api.github.com/repos/$owner/$repo/releases") {
            parameter("per_page", 12)
            header(HttpHeaders.Accept, "application/vnd.github+json")
            token()?.let { header(HttpHeaders.Authorization, "Bearer $it") }
        }.body()
        val arr = Json.parseToJsonElement(resp).jsonArray
        return arr.map { el ->
            val o = el.jsonObject
            val assets = o["assets"]?.jsonArray?.map { a ->
                val ao = a.jsonObject
                ReleaseAsset(
                    name = ao["name"]?.jsonPrimitive?.content ?: "",
                    size = ao["size"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0,
                    url = ao["browser_download_url"]?.jsonPrimitive?.content ?: "",
                    sha256 = ao["digest"]?.jsonPrimitive?.content
                        ?.takeIf { it.startsWith("sha256:") }
                        ?.removePrefix("sha256:")
                        ?.lowercase(),
                )
            } ?: emptyList()
            Release(
                tag = o["tag_name"]?.jsonPrimitive?.content ?: "",
                name = o["name"]?.jsonPrimitive?.content ?: "",
                publishedAt = o["published_at"]?.jsonPrimitive?.content ?: "",
                prerelease = o["prerelease"]?.jsonPrimitive?.content?.toBoolean() ?: false,
                body = o["body"]?.jsonPrimitive?.content ?: "",
                assets = assets,
            )
        }
    }

    /** 仓库元信息：优先原生 API，限流时退回网页抓取 */
    suspend fun repoMeta(owner: String, repo: String): RepoMeta? {
        return try {
            val resp: String = client.get("https://api.github.com/repos/$owner/$repo") {
                header(HttpHeaders.Accept, "application/vnd.github+json")
                token()?.let { header(HttpHeaders.Authorization, "Bearer $it") }
            }.body()
            val o = Json.parseToJsonElement(resp).jsonObject
            RepoMeta(
                stars = o["stargazers_count"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0,
                forks = o["forks_count"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0,
                openIssues = o["open_issues_count"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0,
                description = o["description"]?.jsonPrimitive?.content ?: "",
                language = o["language"]?.jsonPrimitive?.content ?: "",
                updatedAt = o["updated_at"]?.jsonPrimitive?.content ?: "",
                createdAt = o["created_at"]?.jsonPrimitive?.content ?: "",
                htmlUrl = o["html_url"]?.jsonPrimitive?.content ?: "",
            )
        } catch (e: Exception) {
            scrapeRepoMeta(owner, repo)
        }
    }

    private suspend fun scrapeRepoMeta(owner: String, repo: String): RepoMeta? {
        return try {
            val html: String = client.get("https://github.com/$owner/$repo").body()
            fun grab(pattern: Regex): String =
                pattern.find(html)?.groupValues?.getOrNull(1) ?: ""
            RepoMeta(
                stars = grab(Regex("""([\d.,]+)\s*</span>\s*stars""")).replace(",", "").toLongOrNull() ?: 0,
                forks = 0,
                description = grab(Regex("""<title>[\s\S]*?: ([\s\S]*?)</title>""")).trim(),
                htmlUrl = "https://github.com/$owner/$repo",
            )
        } catch (e: Exception) {
            null
        }
    }

    /** 用户信息 */
    suspend fun userProfile(platform: Platform, token: String): UserProfile? {
        return when (platform) {
            Platform.GitHub -> githubUser(token)
            Platform.GitLab -> gitlabUser(token)
            Platform.Gitee -> giteeUser(token)
            Platform.Guest -> null
        }
    }

    private suspend fun githubUser(token: String): UserProfile? {
        val resp: String = client.get("https://api.github.com/user") {
            header(HttpHeaders.Authorization, "Bearer $token")
            header(HttpHeaders.Accept, "application/vnd.github+json")
        }.body()
        val o = Json.parseToJsonElement(resp).jsonObject
        val login = o["login"]?.jsonPrimitive?.content ?: return null
        return UserProfile(
            login = login,
            name = o["name"]?.jsonPrimitive?.content ?: login,
            publicRepos = o["public_repos"]?.jsonPrimitive?.content?.toIntOrNull(),
            avatarUrl = o["avatar_url"]?.jsonPrimitive?.content ?: "",
        )
    }

    private suspend fun gitlabUser(token: String): UserProfile? {
        val resp: String = client.get("https://gitlab.com/api/v4/user") {
            header("PRIVATE-TOKEN", token)
        }.body()
        val o = Json.parseToJsonElement(resp).jsonObject
        val login = o["username"]?.jsonPrimitive?.content ?: return null
        return UserProfile(login = login, name = o["name"]?.jsonPrimitive?.content ?: login)
    }

    private suspend fun giteeUser(token: String): UserProfile? {
        val resp: String = client.get("https://gitee.com/api/v5/user") {
            parameter("access_token", token)
        }.body()
        val o = Json.parseToJsonElement(resp).jsonObject
        val login = o["login"]?.jsonPrimitive?.content ?: return null
        return UserProfile(
            login = login,
            name = o["name"]?.jsonPrimitive?.content ?: login,
            publicRepos = o["public_repos"]?.jsonPrimitive?.content?.toIntOrNull(),
        )
    }

    /** 星标项目 */
    suspend fun starred(platform: Platform, token: String): List<StarredRepo> {
        return when (platform) {
            Platform.GitHub -> githubStarred(token)
            Platform.Gitee -> giteeStarred(token)
            else -> emptyList()
        }
    }

    private suspend fun githubStarred(token: String): List<StarredRepo> {
        val resp: String = client.get("https://api.github.com/user/starred") {
            parameter("per_page", 30)
            parameter("sort", "updated")
            header(HttpHeaders.Authorization, "Bearer $token")
            header(HttpHeaders.Accept, "application/vnd.github+json")
        }.body()
        val arr = Json.parseToJsonElement(resp).jsonArray
        return arr.mapNotNull {
            val o = it.jsonObject
            val full = o["full_name"]?.jsonPrimitive?.content ?: return@mapNotNull null
            StarredRepo(
                fullName = full,
                stars = o["stargazers_count"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0,
                language = o["language"]?.jsonPrimitive?.content ?: "",
                pushedAt = o["pushed_at"]?.jsonPrimitive?.content ?: "",
            )
        }
    }

    private suspend fun giteeStarred(token: String): List<StarredRepo> {
        val resp: String = client.get("https://gitee.com/api/v5/user/starred") {
            parameter("access_token", token)
            parameter("per_page", 30)
        }.body()
        val arr = Json.parseToJsonElement(resp).jsonArray
        return arr.mapNotNull {
            val o = it.jsonObject
            val full = o["full_name"]?.jsonPrimitive?.content ?: return@mapNotNull null
            StarredRepo(
                fullName = full,
                stars = o["stargazers_count"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0,
                language = o["language"]?.jsonPrimitive?.content ?: "",
            )
        }
    }

    /** 网络抖动很常见：失败一次立刻重试一次，比让用户手动重按快 */
    private suspend fun <T> retrying(times: Int = 2, block: suspend () -> T): T {
        var last: Throwable? = null
        for (i in 0 until times) {
            try {
                return block()
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                last = e
                if (i < times - 1) kotlinx.coroutines.delay(300)
            }
        }
        throw last ?: IllegalStateException("请求失败")
    }

    private fun token(): String? = settings.githubToken?.takeIf { it.isNotBlank() }

    companion object {
        fun create(settings: Settings): GitHubApi {
            val client = HttpClient {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true })
                }
                install(Logging) { level = LogLevel.NONE }
                install(HttpTimeout) {
                    requestTimeoutMillis = 20_000
                    connectTimeoutMillis = 15_000
                }
            }
            return GitHubApi(client, settings)
        }
    }
}
