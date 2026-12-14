package com.octojet.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneIphone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.octojet.app.ReportScrollDepth
import com.octojet.app.models.DownloadTask
import com.octojet.app.models.Mirror
import com.octojet.app.models.MirrorState
import com.octojet.app.models.Release
import com.octojet.app.models.ReleaseAsset
import com.octojet.app.models.TaskStatus
import com.octojet.app.platform.copyToClipboard
import com.octojet.app.platform.readClipboard
import com.octojet.app.state.DownloadStage
import com.octojet.app.state.DownloadState
import com.octojet.app.state.MirrorState as MirrorStore
import com.octojet.app.ui.theme.LocalAccent
import com.octojet.app.ui.widgets.GithubMark
import com.octojet.app.ui.widgets.OctoCard
import com.octojet.app.ui.widgets.HeaderAction
import com.octojet.app.ui.widgets.HeaderActionStyle
import com.octojet.app.ui.widgets.OctoHeader
import com.octojet.app.ui.widgets.OctoSection
import com.octojet.app.ui.widgets.dashedBorder
import com.octojet.app.ui.widgets.fmtBytes
import com.octojet.app.ui.widgets.fmtCount
import com.octojet.app.ui.widgets.fmtSpeed
import androidx.compose.material.icons.filled.Refresh
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    state: DownloadState,
    mirrorStore: MirrorStore,
    darkMode: Boolean,
    onToggleDark: () -> Unit,
    onOpenPalette: () -> Unit,
    onManageNodes: () -> Unit,
    onToast: (String) -> Unit,
) {
    val accent = LocalAccent.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    // 逐级返回信号：详情内部先退平台分类，再退回搜索结果
    var detailBackTick by remember { mutableStateOf(0) }
    fun goBackOneLevel(): Boolean {
        if (state.pendingAsset != null) {
            state.cancelPick()
            return true
        }
        if (state.stage == DownloadStage.Detail) {
            detailBackTick++
            return true
        }
        return false
    }
    com.octojet.app.platform.AppBackHandler(enabled = state.canGoBack) { goBackOneLevel() }

    Column(modifier.fillMaxSize()) {
        OctoHeader(
            showIdentity = false,
            iconBg = accent,
            title = "OctoJet",
            subtitle = "GitHub 加速下载",
            actions = listOf(
                HeaderAction(Icons.Filled.Palette, { onOpenPalette() }, HeaderActionStyle.Accent),
                HeaderAction(if (darkMode) Icons.Filled.DarkMode else Icons.Filled.LightMode, {
                    onToggleDark()
                    onToast(if (darkMode) "已切换到浅色" else "已切换到深色")
                }),
            ),
        ) {
            Text("O", fontWeight = FontWeight.Black, fontSize = 21.sp, color = Color(0xFF11150A))
        }

        Box(
            Modifier
                .fillMaxSize()
                .then(
                    if (state.stage == DownloadStage.Detail) {
                        // 仅详情页：左边缘侧滑返回
                        Modifier.pointerInput(state.stage, state.pendingAsset) {
                            var drag = 0f
                            var fromEdge = false
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    fromEdge = offset.x < 56.dp.toPx()
                                    drag = 0f
                                },
                                onDragEnd = {
                                    if (fromEdge && drag > 96f) goBackOneLevel()
                                    drag = 0f
                                    fromEdge = false
                                },
                                onDragCancel = { drag = 0f; fromEdge = false },
                            ) { _, delta -> if (fromEdge) drag += delta }
                        }
                    } else Modifier
                ),
        ) {
            val pageScroll = rememberScrollState()
            ReportScrollDepth(pageScroll)
            // 从详情退回搜索结果时回到顶部，保证结果网格可见
            androidx.compose.runtime.LaunchedEffect(state.stage) {
                if (state.stage == DownloadStage.Initial && state.repos.isNotEmpty()) {
                    pageScroll.scrollTo(0)
                }
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(pageScroll)
                    .padding(start = 13.dp, end = 13.dp, top = 6.dp),
            ) {
                LinkCard(state, accent, onToast)
                Spacer(Modifier.height(12.dp))

                // 内联搜索结果
                if (state.repos.isNotEmpty() || state.searching || state.error != null) {
                    if (state.stage != DownloadStage.Detail) InlineResults(state)
                }

                // 项目详情（同页内联，不跳屏）
                if (state.stage == DownloadStage.Detail) {
                    RepoDetail(state, accent, detailBackTick, onToast = onToast, onBack = { goBackOneLevel() })
                }

                // 解析卡 + 节点选择（点包体后出现，都在本页）
                if (state.pendingAsset != null) {
                    ParseCard(state, mirrorStore, accent)
                    Spacer(Modifier.height(14.dp))
                    NodeSelector(state, mirrorStore, accent, scope)
                } else {
                    NodesStrip(state, mirrorStore, accent, onManageNodes)
                }

                OctoSection("正在下载")
                if (state.activeTasks.isEmpty()) {
                    OctoCard(minHeight = 54.dp) { EmptyHint("没有进行中的任务") }
                } else {
                    state.activeTasks.forEach { t ->
                        ActiveTaskCard(t, state) { msg -> onToast(msg) }
                        Spacer(Modifier.height(7.dp))
                    }
                }

                OctoSection("下载记录") {
                    if (state.doneTasks.isNotEmpty()) {
                        Text(
                            "保存于 " + com.octojet.app.platform.publicDownloadDirLabel(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (state.doneTasks.isEmpty()) {
                    OctoCard(minHeight = 54.dp) { EmptyHint("暂无历史记录") }
                } else {
                    state.doneTasks.forEach { t ->
                        DoneTaskCard(t, state, onToast)
                        Spacer(Modifier.height(7.dp))
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
                    Icon(
                        Icons.Filled.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        "所有速度、进度与节点状态均来自真实请求。镜像由第三方提供，可能随时失效。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp,
                    )
                }
                Spacer(Modifier.height(com.octojet.app.ui.widgets.ContentBottomInset))
            }
        }
    }
}

/* ==================== 搜索卡 ==================== */

@Composable
internal fun LinkCard(state: DownloadState, accent: Color, onToast: (String) -> Unit) {
    val focused = state.pendingAsset != null || state.input.isNotEmpty()
    OctoCard(minHeight = 0.dp, highlight = focused) {
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            // 标题 + 右上角 复制 / 粘贴 / 搜索（小尺寸）
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("粘贴链接或仓库名", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                Spacer(Modifier.weight(1f))
                // 复制当前输入框里的链接（解析出的资产直链会回填到这里）
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            val text = state.input.trim()
                            if (text.isEmpty()) onToast("输入框是空的") else {
                                copyToClipboard(text)
                                onToast("已复制链接")
                            }
                        }
                        .background(accent.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = accent, modifier = Modifier.size(10.dp))
                    Spacer(Modifier.width(2.dp))
                    Text("复制", fontSize = 10.sp, fontWeight = FontWeight.Medium, color = accent)
                }
                Spacer(Modifier.width(5.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            val c = readClipboard()
                            if (c.isNullOrBlank()) onToast("剪贴板是空的") else {
                                state.input = c.trim()
                                onToast("已粘贴")
                            }
                        }
                        .background(accent.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.ContentPaste, contentDescription = null, tint = accent, modifier = Modifier.size(10.dp))
                    Spacer(Modifier.width(2.dp))
                    Text("粘贴", fontSize = 10.sp, fontWeight = FontWeight.Medium, color = accent)
                }
                Spacer(Modifier.width(5.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { state.search() }
                        .background(accent, RoundedCornerShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = Color(0xFF11150A), modifier = Modifier.size(10.dp))
                    Spacer(Modifier.width(2.dp))
                    Text("搜索", color = Color(0xFF11150A), fontWeight = FontWeight.SemiBold, fontSize = 10.sp)
                }
            }
            Spacer(Modifier.height(9.dp))
            // 输入行 + 右下角 ×
            Row(verticalAlignment = Alignment.Bottom) {
                Box(Modifier.weight(1f).padding(horizontal = 1.dp)) {
                if (state.input.isEmpty()) {
                    Text(
                        "支持链接或项目名，如 cli/cli",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                BasicTextField(
                    value = state.input,
                    onValueChange = { state.input = it },
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = LocalTextStyle.current.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                    ),
                    cursorBrush = SolidColor(accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { state.search() }),
                    singleLine = true,
                )
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier.size(24.dp).clip(CircleShape).clickable { state.clearAll() }
                        .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "清空", modifier = Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/* ==================== 内联搜索结果 ==================== */

@Composable
internal fun InlineResults(state: DownloadState) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("搜索结果", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(5.dp))
        if (state.repos.isNotEmpty()) {
            Text("${state.repos.size} 个", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.size(24.dp).clip(CircleShape).clickable { state.clearResults() }
                .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (state.searching) {
        OctoCard(minHeight = 54.dp) { EmptyHint("搜索中…") }
        return
    }
    if (state.error != null) {
        OctoCard(minHeight = 54.dp) { EmptyHint(state.error ?: "") }
        return
    }
    if (state.searched && state.repos.isEmpty()) {
        OctoCard(minHeight = 54.dp) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "没有找到相关仓库",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "试试粘贴完整链接，或输入 owner/repo",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    state.repos.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (repo in row) {
                RepoCell(repo, Modifier.weight(1f)) { state.openRepo(repo) }
            }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun RepoCell(
    repo: com.octojet.app.models.RepoResult,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val accent = LocalAccent.current
    OctoCard(modifier = modifier, onClick = onClick, minHeight = 74.dp) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(22.dp).background(accent, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                Icon(GithubMark, contentDescription = null, tint = Color(0xFF11150A), modifier = Modifier.size(13.dp))
            }
            Spacer(Modifier.height(6.dp))
            Text(
                repo.fullName,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 12.sp,
            )
        }
    }
}
