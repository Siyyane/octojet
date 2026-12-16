package com.octojet.app.ui.screens

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

import androidx.compose.animation.core.tween

import androidx.compose.animation.slideOutVertically

import androidx.compose.animation.slideInVertically

import androidx.compose.animation.scaleOut

import androidx.compose.animation.scaleIn

import androidx.compose.animation.fadeOut

import androidx.compose.animation.fadeIn

import androidx.compose.animation.AnimatedVisibility

import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Lock
import com.octojet.app.ReportScrollDepth
import com.octojet.app.ui.widgets.BottomSheetPanel
import com.octojet.app.ui.widgets.ConfirmCard
import com.octojet.app.ui.widgets.FloatingTopSheetPanel
import com.octojet.app.ui.widgets.GithubMark
import com.octojet.app.ui.widgets.SegmentedBar
import com.octojet.app.ui.widgets.SheetDashedButton
import com.octojet.app.ui.widgets.SheetGhostButton
import com.octojet.app.ui.widgets.SheetNote
import com.octojet.app.ui.widgets.SheetPrimaryButton
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.octojet.app.models.Platform
import com.octojet.app.platform.rememberBackgroundBitmap
import com.octojet.app.platform.rememberImagePicker
import com.octojet.app.state.AppState
import com.octojet.app.state.UserState
import com.octojet.app.ui.theme.AccentPalette
import com.octojet.app.ui.theme.LocalAccent
import com.octojet.app.ui.theme.parseHex
import com.octojet.app.ui.widgets.ColorPickerPanel
import com.octojet.app.ui.widgets.OctoCard
import com.octojet.app.ui.widgets.OctoDivider
import com.octojet.app.ui.widgets.HeaderAction
import com.octojet.app.ui.widgets.HeaderActionStyle
import com.octojet.app.ui.widgets.OctoHeader
import com.octojet.app.ui.widgets.OctoRow
import com.octojet.app.ui.widgets.OctoSection
import com.octojet.app.resources.Res
import com.octojet.app.resources.donate_qr
import org.jetbrains.compose.resources.painterResource

private val UserCyan = Color(0xFF22D3EE)

/** 各平台「生成个人访问令牌」页面；GitHub 会预勾 read:user 并预填用途 */
private fun tokenPageFor(p: Platform): String = when (p) {
    Platform.GitHub -> "https://github.com/settings/tokens/new?scopes=read:user&description=OctoJet%20%E7%99%BB%E5%BD%95"
    Platform.GitLab -> "https://gitlab.com/-/user_settings/personal_access_tokens"
    Platform.Gitee -> "https://gitee.com/profile/personal_access_tokens"
    Platform.Guest -> "https://github.com/settings/tokens"
}

/** 项目主页与发布页 */
private const val PROJECT_URL = "https://github.com/Siyyane/octojet"
private const val RELEASE_URL = "https://github.com/Siyyane/octojet/releases/latest"
private val Amber = Color(0xFFF5B94A)
private val Green = Color(0xFF4ADE80)
private val Blue = Color(0xFF7FB2FF)
private val Orange = Color(0xFFFB923C)
private val Red = Color(0xFFF47272)

@Composable
fun UserScreen(
    modifier: Modifier = Modifier,
    userState: UserState,
    appState: AppState,
    downloadState: com.octojet.app.state.DownloadState,
    darkMode: Boolean,
    onToggleDark: () -> Unit,
    onOpenPalette: () -> Unit,
    onManageNodes: () -> Unit,
    onOpenRepo: (com.octojet.app.models.RepoResult) -> Unit,
    onRunSearch: (String) -> Unit,
    onToast: (String) -> Unit,
) {
    val savedFiles = downloadState.savedDownloads
    val accent = LocalAccent.current
    var showLogin by remember { mutableStateOf(false) }
    var showFeedback by remember { mutableStateOf(false) }
    var showDonate by remember { mutableStateOf(false) }
    var showBackground by remember { mutableStateOf(false) }
    var openStarred by remember { mutableStateOf(false) }
    var openDownloads by remember { mutableStateOf(false) }
    var showRecentSearch by remember { mutableStateOf(false) }
    var showDataCache by remember { mutableStateOf(false) }

    val pickImage = rememberImagePicker { path ->
        if (path == null) onToast("已取消选择") else {
            appState.changeBgImage(path)
            onToast("背景图片已更新")
        }
    }

    Box(modifier.fillMaxSize()) {
        Column {
            OctoHeader(
                showIdentity = false,
                iconBg = UserCyan,
                title = "用户",
                subtitle = "本地账号",
                actions = listOf(
                    HeaderAction(Icons.Filled.Palette, { onOpenPalette() }, HeaderActionStyle.Accent),
                    HeaderAction(if (darkMode) Icons.Filled.DarkMode else Icons.Filled.LightMode, {
                        onToggleDark()
                        onToast(if (darkMode) "已切换到浅色" else "已切换到深色")
                    }),
                ),
            ) {
                Icon(Icons.Filled.PersonOutline, contentDescription = null, tint = Color(0xFF06222A), modifier = Modifier.size(24.dp))
            }

            val pageScroll = rememberScrollState()
            ReportScrollDepth(pageScroll)
            // fillMaxSize 让滚动区铺满：内容不满一屏时底部也不会露出一条背景色带，
            // 与节点页、下载页的观感保持一致
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(pageScroll)
                    .padding(start = 14.dp, end = 14.dp, top = 6.dp),
            ) {
                // 资料卡
                OctoCard(minHeight = 0.dp) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier.size(56.dp).background(UserCyan, RoundedCornerShape(16.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    if (userState.isLoggedIn) (userState.profile?.login?.take(1)?.uppercase() ?: "U") else "0",
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF06222A),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    userState.displayName(),
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    if (userState.isLoggedIn) "已同步星标项目" else "登录后可同步星标项目",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(13.dp))
                                .clickable {
                                    if (userState.isLoggedIn) {
                                        userState.logout()
                                        onToast("已退出登录")
                                    } else {
                                        showLogin = true
                                        com.octojet.app.platform.setStatusBarHidden(false)
                                    }
                                }
                                .background(if (userState.isLoggedIn) MaterialTheme.colorScheme.surfaceVariant else accent, RoundedCornerShape(13.dp))
                                .padding(vertical = 13.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.AccountCircle,
                                contentDescription = null,
                                tint = if (userState.isLoggedIn) MaterialTheme.colorScheme.onSurface else Color(0xFF11150A),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                if (userState.isLoggedIn) "退出登录" else "登录账号",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = if (userState.isLoggedIn) MaterialTheme.colorScheme.onSurface else Color(0xFF11150A),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard(
                        if (userState.isLoggedIn) userState.starred.size.toString() else "—",
                        "星标项目",
                        Modifier.weight(1f),
                        Icons.Filled.Star,
                        Color(0xFFF5B94A),
                    ) { openStarred = true }
                    StatCard(
                        savedFiles.size.toString(),
                        "已下载文件",
                        Modifier.weight(1f),
                        Icons.Filled.FileDownload,
                        Green,
                    ) { openDownloads = true }
                }

                OctoSection("我的内容")
                OctoCard {
                    Column {
                        OctoRow(
                            Icons.Filled.Star, Amber, Amber.copy(alpha = 0.14f),
                            "星标项目",
                            if (userState.starred.isEmpty()) "登录后同步" else "${userState.starred.size} 个项目 · 点此管理",
                            onClick = { openStarred = true },
                        ) { Chevron() }
                        OctoDivider()
                        OctoRow(
                            Icons.Filled.FileDownload, Green, Green.copy(alpha = 0.14f),
                            "已下载文件",
                            if (savedFiles.isEmpty()) "暂无下载记录" else "${savedFiles.size} 个文件 · 点此管理",
                            onClick = { openDownloads = true },
                        ) { Chevron() }
                        OctoDivider()
                        OctoRow(Icons.Filled.Public, Blue, Blue.copy(alpha = 0.14f), "节点管理", "镜像开关、测速与批量导入", onClick = { onManageNodes() }) { Chevron() }
                        OctoDivider()
                        OctoRow(
                            Icons.Filled.History, Blue, Blue.copy(alpha = 0.14f),
                            "最近搜索",
                            if (downloadState.recentSearches.isEmpty()) "暂无记录" else "${downloadState.recentSearches.size} 条记录 · 点此查看",
                            onClick = { showRecentSearch = true },
                        ) { Chevron() }
                    }
                }

                OctoSection("外观")
                OctoCard {
                    Column {
                        OctoRow(
                            Icons.Filled.Palette, Green, Green.copy(alpha = 0.14f),
                            "主题色", "强调色与按钮配色",
                            onClick = { onOpenPalette() },
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(18.dp).background(accent, CircleShape))
                                Spacer(Modifier.width(6.dp))
                                Chevron()
                            }
                        }


                        OctoDivider()
                        // 背景图片（相册授权）
                        OctoRow(
                            Icons.Filled.Image, Green, Green.copy(alpha = 0.14f),
                            "背景图片",
                            if (appState.bgImage != null) "已设置" else "未设置",
                            onClick = { showBackground = true },
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val bmp = rememberBackgroundBitmap(appState.bgImage, 180).value
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = null,
                                        modifier = Modifier.size(width = 44.dp, height = 28.dp).clip(RoundedCornerShape(7.dp)),
                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    )
                                } else {
                                    Box(Modifier.size(width = 44.dp, height = 28.dp).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(7.dp)))
                                }
                                if (appState.bgImage != null) {
                                    Spacer(Modifier.width(6.dp))
                                    Box(
                                        Modifier.clip(RoundedCornerShape(7.dp)).clickable {
                                            appState.changeBgImage(null)
                                            onToast("已清除背景")
                                        }.padding(4.dp),
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = "清除", modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Spacer(Modifier.width(4.dp))
                                Chevron()
                            }
                        }
                        OctoDivider()
                        OctoRow(Icons.Filled.GridView, Green, Green.copy(alpha = 0.14f), "Material 材质", if (appState.material) "增强材质（阴影+高光）" else "标准卡片") {
                            Switch(
                                checked = appState.material,
                                onCheckedChange = { appState.changeMaterial(it) },
                                modifier = Modifier.scale(0.78f),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color(0xFF11150A),
                                    checkedTrackColor = accent,
                                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                                ),
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }

                OctoSection("关于")
                OctoCard {
                    Column {
                        OctoRow(
                            Icons.Filled.Link, Blue, Blue.copy(alpha = 0.14f),
                            "项目地址",
                            "github.com/Siyyane/octojet",
                            onClick = {
                                com.octojet.app.platform.openUrl(PROJECT_URL)
                                onToast("已在浏览器打开项目主页")
                            },
                        ) { Chevron() }
                        OctoDivider()
                        OctoRow(
                            Icons.Filled.FileDownload, Green, Green.copy(alpha = 0.14f),
                            "最新版本",
                            "在 GitHub 上查看 Releases",
                            onClick = {
                                com.octojet.app.platform.openUrl(RELEASE_URL)
                                onToast("已在浏览器打开 Releases")
                            },
                        ) { Chevron() }
                        OctoDivider()
                        OctoRow(Icons.Filled.HelpOutline, Blue, Blue.copy(alpha = 0.14f), "帮助与反馈", "如何反馈、日志在哪", onClick = { showFeedback = true }) { Chevron() }
                        OctoDivider()
                        OctoRow(Icons.Filled.Storage, Blue, Blue.copy(alpha = 0.14f), "数据与缓存", "搜索缓存、最近搜索、日志", onClick = { showDataCache = true }) { Chevron() }
                        OctoDivider()
                        OctoRow(Icons.Filled.Sync, Green, Green.copy(alpha = 0.14f), "检查更新", "当前 v" + com.octojet.app.platform.appVersionName(), onClick = { onToast("已是最新版本") }) { Chevron() }
                        OctoDivider()
                        OctoRow(Icons.Filled.FavoriteBorder, Red, Red.copy(alpha = 0.14f), "捐赠支持", "请开发者喝杯咖啡", onClick = { showDonate = true }) { Chevron() }
                    }
                }

                Spacer(Modifier.height(com.octojet.app.ui.widgets.ContentBottomInset))
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("OctoJet · GitHub 加速下载", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(3.dp))
                    Text("v" + com.octojet.app.platform.appVersionName(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(20.dp))
            }
        }

        if (showBackground) {
            BackgroundSheet(
                path = appState.bgImage,
                onPick = { pickImage() },
                onClear = { appState.changeBgImage(null); onToast("已清除背景") },
                onClose = { showBackground = false },
            )
        }
        if (showLogin) {
            LoginSheet(userState, accent) { ok ->
                showLogin = false
                com.octojet.app.platform.setStatusBarHidden(false)
                onToast(if (ok) "登录成功" else "已取消")
            }
        }
        if (openStarred) {
            StarredSheet(
                items = userState.starred,
                loggedIn = userState.isLoggedIn,
                onOpen = { full ->
                    val parts = full.split("/", limit = 2)
                    if (parts.size == 2) {
                        openStarred = false
                        onOpenRepo(com.octojet.app.models.RepoResult(full, parts[0], parts[1]))
                    }
                },
                onClose = { openStarred = false },
                onToast = onToast,
            )
        }
        if (openDownloads) {
            LaunchedEffect(Unit) { downloadState.refreshSavedDownloads() }
            DownloadsSheet(
                files = savedFiles,
                onRemove = { downloadState.removeSaved(it) },
                onClose = { openDownloads = false },
                onToast = onToast,
            )
        }
        if (showRecentSearch) {
            RecentSearchSheet(
                items = downloadState.recentSearches,
                onPick = { q ->
                    showRecentSearch = false
                    onRunSearch(q)
                },
                onClear = {
                    downloadState.clearRecentSearches()
                    onToast("已清空最近搜索")
                },
                onClose = { showRecentSearch = false },
            )
        }
        if (showDataCache) {
            DataCacheSheet(
                cacheCount = downloadState.cachedSearchCount,
                recentCount = downloadState.recentSearches.size,
                logSize = com.octojet.app.platform.logFileSize(),
                onClearCache = {
                    downloadState.clearSearchCache()
                    onToast("已清空搜索缓存")
                },
                onClearRecent = {
                    downloadState.clearRecentSearches()
                    onToast("已清空最近搜索")
                },
                onClose = { showDataCache = false },
            )
        }
        if (showFeedback) FeedbackSheet { showFeedback = false }
        if (showDonate) DonateSheet { showDonate = false }
    }
}

/* ============ 自定义背景浮层 ============ */
@Composable
private fun BackgroundSheet(
    path: String?,
    onPick: () -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit,
) {
    val accent = LocalAccent.current
    val bmp = rememberBackgroundBitmap(path, 1000).value

    BottomSheetPanel(
        title = "自定义背景",
        subtitle = "背景只保存在本机，建议选择对比度低的图片。",
        onDismiss = onClose,
        footer = { SheetGhostButton("关闭", onClose) },
    ) {
        // 预览区
        Box(
            Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Filled.Image,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(40.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("还没有背景图片", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        SheetPrimaryButton(if (bmp != null) "更换图片" else "+ 选择图片", onPick)
        if (bmp != null) {
            Spacer(Modifier.height(8.dp))
            SheetGhostButton("移除背景", onClear)
        }
        Spacer(Modifier.height(10.dp))
        SheetNote("建议使用低对比度的图片，文字会更清晰。图片只保存在本机。")
    }
}

/* ============ 登录浮层 ============ */
@Composable
private fun LoginSheet(userState: UserState, accent: Color, onDone: (Boolean) -> Unit) {
    var platform by remember { mutableStateOf(Platform.GitHub) }
    var token by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    var closeResult by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(Unit) { visible = true }
    androidx.compose.runtime.LaunchedEffect(closing) {
        if (closing) {
            delay(190)
            onDone(closeResult)
        }
    }
    fun close(result: Boolean) {
        if (!closing) {
            closeResult = result
            closing = true
        }
    }

    AnimatedVisibility(
        visible = visible && !closing,
        enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.94f, animationSpec = tween(220)) + slideInVertically(tween(220)) { it / 18 },
        exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.97f, animationSpec = tween(150)) + slideOutVertically(tween(150)) { it / 24 },
    ) {
    FloatingTopSheetPanel(
        title = "登录账号",
        topReserve = 32.dp,
        heightFraction = 0.4f,
        subtitle = "选择平台后粘贴令牌，只保存在本机。",
        onDismiss = { close(false) },
        footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { SheetGhostButton("取消", { close(false) }) }
                Box(Modifier.weight(1.6f)) {
                    SheetPrimaryButton(
                        if (userState.loading) "登录中…" else "登录",
                        {
                            if (token.isNotBlank()) {
                                userState.login(platform, token)
                                close(true)
                            }
                        },
                        enabled = token.isNotBlank() && !userState.loading,
                    )
                }
            }
        },
    ) {
        SegmentedBar(
            options = listOf("GitHub" to 0, "GitLab" to 1, "Gitee" to 2, "游客" to 3),
            selected = when (platform) {
                Platform.GitHub -> 0
                Platform.GitLab -> 1
                Platform.Gitee -> 2
                Platform.Guest -> 3
            },
            onSelect = {
                platform = when (it) {
                    0 -> Platform.GitHub
                    1 -> Platform.GitLab
                    2 -> Platform.Gitee
                    else -> Platform.Guest
                }
            },
            icons = listOf(GithubMark, null, null, null),
        )
        Spacer(Modifier.height(11.dp))

        if (platform != Platform.Guest) {
            // 令牌输入框：内嵌「粘贴 / 显示」，省掉单独一行
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                    .padding(start = 11.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (token.isEmpty()) {
                        Text(
                            when (platform) {
                                Platform.GitHub -> "ghp_xxxxxxxxxxxxxxxx"
                                Platform.GitLab -> "glpat-xxxxxxxxxxxx"
                                else -> "粘贴访问令牌"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    BasicTextField(
                        value = token,
                        onValueChange = { token = it },
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = LocalTextStyle.current.copy(color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp),
                        cursorBrush = SolidColor(accent),
                        singleLine = true,
                        visualTransformation = if (visible) androidx.compose.ui.text.input.VisualTransformation.None
                        else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    )
                }
                Spacer(Modifier.width(4.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            val c = com.octojet.app.platform.readClipboard()
                            if (!c.isNullOrBlank()) token = c.trim()
                        }
                        .padding(horizontal = 7.dp, vertical = 6.dp),
                ) {
                    Icon(
                        Icons.Filled.ContentPaste,
                        contentDescription = "粘贴",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { visible = !visible }
                        .background(accent.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 7.dp, vertical = 5.dp),
                ) {
                    Text(
                        if (visible) "隐藏" else "显示",
                        fontSize = 10.5.sp,
                        color = accent,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(Modifier.height(7.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (token.isEmpty()) "未填写" else "已填写 ${token.length} 位",
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .clickable {
                            com.octojet.app.platform.openUrl(tokenPageFor(platform))
                        }
                        .padding(horizontal = 2.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "获取令牌 ↗",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = accent,
                    )
                }
            }
        } else {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(accent.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(
                    "游客模式只浏览公开仓库，不同步星标，随时可切回账号。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp,
                )
            }
        }
    }
    }
}


/* ============ 星标项目管理 ============ */
@Composable
private fun StarredSheet(
    items: List<com.octojet.app.models.StarredRepo>,
    loggedIn: Boolean,
    onOpen: (String) -> Unit,
    onClose: () -> Unit,
    onToast: (String) -> Unit,
) {
    val accent = LocalAccent.current
    FloatingTopSheetPanel(
        title = "星标项目",
        subtitle = if (loggedIn) "${items.size} 个项目 · 点项目名直接打开下载页" else "登录后可从 GitHub 同步星标",
        heightFraction = 0.55f,
        onDismiss = onClose,
        footer = { SheetGhostButton("关闭", onClose) },
    ) {
        if (items.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (loggedIn) "还没有星标项目" else "未登录",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items.forEach { repo ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .clickable { onOpen(repo.fullName) }
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(11.dp))
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = null,
                        tint = Amber,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(9.dp))
                    Column(Modifier.weight(1f)) {
                        Text(repo.fullName, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(
                                repo.language.takeIf { it.isNotBlank() },
                                "★ ${repo.stars}",
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onOpen(repo.fullName) }
                            .background(accent.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                    ) {
                        Text("打开", fontSize = 11.sp, color = accent, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/* ============ 下载文件管理 ============ */
@Composable
private fun DownloadsSheet(
    files: List<com.octojet.app.models.SavedDownload>,
    onRemove: (com.octojet.app.models.SavedDownload) -> Unit,
    onClose: () -> Unit,
    onToast: (String) -> Unit,
) {
    val accent = LocalAccent.current
    var pendingDelete by remember { mutableStateOf<com.octojet.app.models.SavedDownload?>(null) }
    FloatingTopSheetPanel(
        title = "已下载文件",
        subtitle = if (files.isEmpty()) "还没有下载完成的文件"
        else "${files.size} 个文件 · 保存于 ${com.octojet.app.platform.publicDownloadDirLabel()}",
        heightFraction = 0.55f,
        onDismiss = onClose,
        footer = { SheetGhostButton("关闭", onClose) },
    ) {
        if (files.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("暂无下载文件", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            files.forEach { f ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(11.dp))
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(f.filename, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            com.octojet.app.ui.widgets.fmtBytes(f.size) +
                                if (f.mirror.isNotBlank()) " · ${f.mirror}" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    val isApk = f.filename.endsWith(".apk", ignoreCase = true)
                    val path = f.publicPath.ifBlank { f.localPath }
                    var pkg by remember(f.publicPath) { mutableStateOf<String?>(null) }
                    var installed by remember(f.publicPath) { mutableStateOf(false) }
                    LaunchedEffect(f.publicPath, isApk) {
                        if (isApk && path.isNotBlank()) {
                            pkg = withContext(Dispatchers.IO) {
                                com.octojet.app.platform.apkPackageName(path)
                            }
                        }
                    }
                    LaunchedEffect(pkg) {
                        val p = pkg
                        if (p == null) {
                            installed = false
                        } else {
                            while (true) {
                                installed = com.octojet.app.platform.isPackageInstalled(p)
                                if (installed) break
                                delay(2000)
                            }
                        }
                    }
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                if (path.isBlank()) {
                                    onToast("文件不存在或已被删除")
                                } else if (isApk && !com.octojet.app.platform.hasInstallPermission()) {
                                    onToast("请允许 OctoJet 安装应用后重试")
                                    com.octojet.app.platform.openInstallPermissionSettings()
                                } else if (!com.octojet.app.platform.installOrOpenFile(path, isApk)) {
                                    onToast("文件不存在或已被删除")
                                }
                            }
                            .background(accent.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                    ) {
                        Text(
                            if (isApk && !installed) "安装" else "打开",
                            fontSize = 11.sp,
                            color = accent,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (isApk && installed && pkg != null) {
                        Spacer(Modifier.width(5.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    if (com.octojet.app.platform.uninstallPackage(pkg!!)) {
                                        onToast("已打开系统卸载确认")
                                        installed = false
                                    } else {
                                        onToast("卸载失败")
                                    }
                                }
                                .background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                        ) {
                            Text("卸载", fontSize = 11.sp, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(Modifier.width(5.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { pendingDelete = f }
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                    ) {
                        Text("删除", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    pendingDelete?.let { f ->
        ConfirmCard(
            title = "删除文件？",
            message = "将从 ${com.octojet.app.platform.publicDownloadDirLabel()} 删除「${f.filename}」，此操作不可撤销。",
            confirmLabel = "删除",
            onConfirm = {
                pendingDelete = null
                onRemove(f)
                onToast("已删除：${f.filename}")
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

/* ============ 最近搜索 ============ */
@Composable
private fun RecentSearchSheet(
    items: List<String>,
    onPick: (String) -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit,
) {
    val accent = LocalAccent.current
    FloatingTopSheetPanel(
        title = "最近搜索",
        subtitle = if (items.isEmpty()) "还没有搜索记录" else "${items.size} 条 · 点一下重新搜索",
        heightFraction = 0.5f,
        onDismiss = onClose,
        footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { SheetGhostButton("关闭", onClose) }
                Box(Modifier.weight(1f)) {
                    SheetGhostButton(if (items.isEmpty()) "无记录" else "清空记录", { if (items.isNotEmpty()) onClear() })
                }
            }
        },
    ) {
        if (items.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("搜索过的关键词会出现在这里", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            items.forEach { q ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .clickable { onPick(q) }
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(11.dp))
                        .padding(horizontal = 11.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.History, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(9.dp))
                    Text(q, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

/* ============ 数据与缓存 ============ */
@Composable
private fun DataCacheSheet(
    cacheCount: Int,
    recentCount: Int,
    logSize: Long,
    onClearCache: () -> Unit,
    onClearRecent: () -> Unit,
    onClose: () -> Unit,
) {
    val accent = LocalAccent.current
    FloatingTopSheetPanel(
        title = "数据与缓存",
        subtitle = "缓存只保存在本机，清空不影响账号登录。",
        heightFraction = 0.5f,
        onDismiss = onClose,
        footer = { SheetGhostButton("关闭", onClose) },
    ) {
        StatLine("搜索缓存", "${cacheCount} 组结果")
        Spacer(Modifier.height(8.dp))
        StatLine("最近搜索", "${recentCount} 条记录")
        Spacer(Modifier.height(8.dp))
        StatLine("运行日志", com.octojet.app.ui.widgets.fmtBytes(logSize))
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) {
                SheetGhostButton("清空搜索缓存", onClearCache)
            }
            Box(Modifier.weight(1f)) {
                SheetGhostButton("清空最近搜索", onClearRecent)
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .background(accent.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                "登录状态、主题色、节点配置不会被这两个按钮清除。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatLine(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(11.dp))
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.weight(1f))
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/* ============ 反馈浮层 ============ */
@Composable
private fun FeedbackSheet(onClose: () -> Unit) {
    BottomSheetPanel(
        title = "帮助与反馈",
        subtitle = "按下面三步反馈，问题定位会快很多",
        onDismiss = onClose,
        footer = { SheetGhostButton("关闭", onClose) },
    ) {
        StepItem("1", "说明现象", "在哪个页面、点了什么、期望结果 vs 实际结果，越具体越好")
        StepItem("2", "附上日志", "文件管理器打开 Android/data/com.octojet.app/files/octojet.log，把整个文件发来")
        StepItem("3", "发送邮件", "收件人 Siyyane9527@gmail.com，标题写「OctoJet 反馈 + 版本号」")
        Spacer(Modifier.height(10.dp))
        LogExportCard()
        Spacer(Modifier.height(10.dp))
        SheetNote("崩溃日志会自动记录；即使 App 打不开，日志也写在 Android/data/com.octojet.app/files/ 里。")
    }
}

/** 日志导出卡：一键把 octojet.log 存到系统下载目录 */
@Composable
private fun LogExportCard() {
    val accent = LocalAccent.current
    var exported by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(32.dp).background(accent.copy(alpha = 0.16f), RoundedCornerShape(9.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Storage, contentDescription = null, tint = accent, modifier = Modifier.size(17.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("导出日志文件", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "保存到手机 Download 目录，方便直接发邮件",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable {
                    val path = com.octojet.app.platform.exportLogToDownloads()
                    exported = path
                    failed = path == null
                }
                .background(accent, RoundedCornerShape(10.dp))
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.FileDownload, contentDescription = null, tint = Color(0xFF11150A), modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
            Text("保存到 Download", color = Color(0xFF11150A), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }
        val msg = exported
        if (msg != null || failed) {
            Spacer(Modifier.height(7.dp))
            Text(
                if (failed) "没有找到日志文件（可能还没产生）" else "已保存：$msg",
                style = MaterialTheme.typography.labelSmall,
                color = if (failed) Color(0xFFF5B94A) else accent,
                lineHeight = 15.sp,
            )
        }
    }
}

@Composable
private fun StepItem(index: String, title: String, detail: String) {
    Row(Modifier.padding(vertical = 6.dp)) {
        Box(
            Modifier.size(20.dp).background(LocalAccent.current.copy(alpha = 0.18f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(index, style = MaterialTheme.typography.labelSmall, color = LocalAccent.current, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(9.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 16.sp)
        }
    }
}

/* ============ 捐赠浮层 ============ */
@Composable
private fun DonateSheet(onClose: () -> Unit) {
    BottomSheetPanel(
        title = "捐赠支持",
        subtitle = "扫码请开发者喝杯咖啡，感谢支持",
        onDismiss = onClose,
        footer = { SheetGhostButton("关闭", onClose) },
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Image(
                painter = painterResource(Res.drawable.donate_qr),
                contentDescription = "捐赠二维码",
                modifier = Modifier.size(232.dp).clip(RoundedCornerShape(14.dp)),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "长按二维码可保存或转发",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Chevron() {
    Icon(
        Icons.Filled.ChevronRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
        modifier = Modifier.size(18.dp),
    )
}

@Composable
private fun StatCard(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    iconColor: Color = Green,
    onClick: (() -> Unit)? = null,
) {
    OctoCard(modifier = modifier, minHeight = 0.dp, onClick = onClick) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(7.dp))
                }
                Text(value, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(3.dp))
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
