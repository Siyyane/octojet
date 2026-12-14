package com.octojet.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PhoneIphone
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.octojet.app.platform.copyToClipboard
import com.octojet.app.models.Mirror
import com.octojet.app.platform.copyToClipboard
import com.octojet.app.models.MirrorState
import com.octojet.app.models.Release
import com.octojet.app.models.ReleaseAsset
import com.octojet.app.state.DownloadState
import com.octojet.app.state.MirrorState as MirrorStore
import com.octojet.app.ui.theme.LocalAccent
import com.octojet.app.ui.widgets.OctoCard
import com.octojet.app.ui.widgets.OctoSection
import com.octojet.app.ui.widgets.fmtBytes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/* ==================== 项目详情（内联） ==================== */

private data class PlatformGroup(val name: String, val icon: ImageVector, val assets: List<ReleaseAsset>)

private fun groupByPlatform(assets: List<ReleaseAsset>): List<PlatformGroup> {
    val android = assets.filter { it.name.endsWith(".apk", true) || it.name.endsWith(".aab", true) }
    val windows = assets.filter { it.name.endsWith(".exe", true) || it.name.endsWith(".msi", true) }
    val mac = assets.filter { it.name.endsWith(".dmg", true) || it.name.endsWith(".pkg", true) }
    val linux = assets.filter {
        it.name.endsWith(".deb", true) || it.name.endsWith(".rpm", true) ||
            it.name.endsWith(".appimage", true) || it.name.endsWith(".tar.gz", true)
    }
    val ios = assets.filter { it.name.endsWith(".ipa", true) }
    val known = (android + windows + mac + linux + ios).toSet()
    val other = assets.filterNot { it in known }
    val groups = mutableListOf<PlatformGroup>()
    if (android.isNotEmpty()) groups += PlatformGroup("Android", Icons.Filled.Android, android)
    if (windows.isNotEmpty()) groups += PlatformGroup("Windows", Icons.Filled.DesktopWindows, windows)
    if (mac.isNotEmpty()) groups += PlatformGroup("macOS", Icons.Filled.PhoneIphone, mac)
    if (linux.isNotEmpty()) groups += PlatformGroup("Linux", Icons.Filled.Terminal, linux)
    if (ios.isNotEmpty()) groups += PlatformGroup("iOS", Icons.Filled.PhoneIphone, ios)
    if (other.isNotEmpty()) groups += PlatformGroup("通用", Icons.Filled.Language, other)
    return groups
}

@Composable
internal fun RepoDetail(
    state: DownloadState,
    accent: Color,
    backTick: Int = 0,
    onToast: (String) -> Unit = {},
    onBack: () -> Unit = {},
) {
    var releaseIndex by remember(state.currentRepo?.fullName) { mutableStateOf(0) }
    val release = state.releases.getOrNull(releaseIndex)
    val groups = release?.let { groupByPlatform(it.assets) } ?: emptyList()
    var selected by remember(state.currentRepo?.fullName) { mutableStateOf(-1) }
    val active = groups.getOrNull(selected)

    // 逐级返回：先退出分类（回到平台网格），再回到搜索结果。
    // handledTick 以仓库名为 key 初始化成当前 tick，避免换了仓库时把旧的返回信号又消费一次。
    var handledTick by remember(state.currentRepo?.fullName) { mutableStateOf(backTick) }
    androidx.compose.runtime.LaunchedEffect(backTick) {
        if (backTick != handledTick) {
            handledTick = backTick
            if (selected != -1) {
                selected = -1
            } else {
                state.back()
            }
        }
    }

    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (active != null) {
            Text(
                active.name,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Row(
                Modifier.clip(RoundedCornerShape(7.dp)).clickable { selected = -1 }.padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${active.assets.size} 个文件 · 点返回",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        } else {
            // 名称过长时占用剩余宽度并省略，右侧统计保持单行不被挤成竖列
            Text(
                state.currentRepo?.fullName ?: "",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "${state.releases.size} 版本 · ${state.releases.sumOf { it.assets.size }} 文件",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
            )
            Spacer(Modifier.width(6.dp))
            // 返回键
            Box(
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable { onBack() }
                    .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回搜索",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }

    if (state.searching) {
        OctoCard(minHeight = 50.dp) { EmptyHint("正在获取 Release…") }
        return
    }
    if (state.releases.isEmpty() || groups.isEmpty()) {
        OctoCard(minHeight = 50.dp) { EmptyHint("该仓库没有可下载的 Release") }
        return
    }

    // 版本选择：小尺寸胶囊卡，展开后变宽成纵列
    if (state.releases.size > 1) {
        var versionsOpen by remember(state.currentRepo?.fullName) { mutableStateOf(false) }
        OctoCard(
            minHeight = 0.dp,
            modifier = Modifier.widthIn(max = if (versionsOpen) 184.dp else 132.dp),
        ) {
            Column(Modifier.padding(horizontal = 7.dp, vertical = 5.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(7.dp))
                        .clickable { versionsOpen = !versionsOpen },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        release?.tag ?: "版本",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        "${state.releases.size} 版",
                        fontSize = 9.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Spacer(Modifier.weight(1f))
                    Icon(
                        if (versionsOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        contentDescription = if (versionsOpen) "收起版本" else "展开版本",
                        tint = accent,
                        modifier = Modifier.size(13.dp),
                    )
                }
                if (versionsOpen) {
                    Spacer(Modifier.height(5.dp))
                    Column(
                        Modifier
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        state.releases.take(20).forEachIndexed { index, rel ->
                            val activeVer = index == releaseIndex
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 1.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .clickable {
                                        releaseIndex = index
                                        selected = -1
                                        versionsOpen = false
                                    }
                                    .background(
                                        if (activeVer) accent.copy(alpha = 0.12f) else Color.Transparent,
                                        RoundedCornerShape(7.dp),
                                    )
                                    .padding(horizontal = 6.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    rel.tag.ifBlank { "v${index + 1}" },
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (activeVer) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (activeVer) accent else MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "${rel.assets.size} 文件",
                                    fontSize = 9.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    if (active == null) {
        // ① 只显示设备端分类
        groups.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                row.forEach { group ->
                    PlatformTile(group, accent, Modifier.weight(1f)) { selected = groups.indexOf(group) }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    } else {
        // ② 点了设备端后：版本信息（更矮）+ 可下载文件
        release?.let { VersionCard(it, accent, compact = true) { selected = -1 } }
        Spacer(Modifier.height(7.dp))
        active.assets.forEach { asset ->
            AssetRow(
                asset = asset,
                accent = accent,
                onCopy = {
                    copyToClipboard(asset.url)
                    onToast("已复制下载链接")
                },
            ) { state.requestDownload(asset) }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun PlatformTile(
    group: PlatformGroup,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    OctoCard(modifier = modifier.aspectRatio(1f), onClick = onClick, minHeight = 0.dp) {
        Column(
            Modifier.fillMaxSize().padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                Modifier.size(28.dp).background(accent.copy(alpha = 0.14f), RoundedCornerShape(9.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(group.icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.height(5.dp))
            Text(group.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text("${group.assets.size} 个", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun VersionCard(release: Release, accent: Color, compact: Boolean = false, onClose: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    OctoCard(minHeight = 0.dp) {
        Column(Modifier.padding(if (compact) 10.dp else 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.background(accent.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(release.tag, style = MaterialTheme.typography.labelSmall, color = accent, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.width(7.dp))
                Text(release.publishedAt.take(10), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Box(Modifier.clip(RoundedCornerShape(7.dp)).clickable { onClose() }.padding(4.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "返回", modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(if (compact) 6.dp else 8.dp))
            Text(
                release.name.ifBlank { release.tag },
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val body = cleanIntro(release.body, "")
            if (body.isNotBlank()) {
                Spacer(Modifier.height(if (compact) 5.dp else 8.dp))
                Text("更新内容", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(3.dp))
                Text(
                    body,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (expanded) 30 else 1,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 16.sp,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    if (expanded) "收起" else "展开全部",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(5.dp)).clickable { expanded = !expanded }.padding(vertical = 2.dp),
                )
            }
        }
    }
}

/** 资产行 */
@Composable
private fun AssetRow(asset: ReleaseAsset, accent: Color, onCopy: () -> Unit, onClick: () -> Unit) {
    OctoCard(onClick = onClick, minHeight = 54.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(30.dp).background(accent.copy(alpha = 0.14f), RoundedCornerShape(9.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Description, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(
                asset.name,
                modifier = Modifier.weight(1f),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(6.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(fmtBytes(asset.size), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(2.dp))
                Box(
                    Modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(5.dp))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    Text(versionOf(asset.name), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // 复制这条资产的 GitHub 直链（不带节点前缀，粘到别处就是原始地址）
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .clickable { onCopy() }
                    .background(accent.copy(alpha = 0.14f), RoundedCornerShape(7.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = "复制链接", tint = accent, modifier = Modifier.size(13.dp))
            }
        }
    }
}

/* ==================== 解析卡 + 节点选择 ==================== */

@Composable
internal fun ParseCard(state: DownloadState, mirrorStore: MirrorStore, accent: Color) {
    val asset = state.pendingAsset ?: return
    val repo = state.currentRepo
    val enabled = mirrorStore.mirrors.filter { it.enabled && it.prefix.isNotBlank() }
    val okCount = enabled.count { it.state == MirrorState.Ok }
    val fastest = enabled.filter { it.state == MirrorState.Ok && it.latencyMs >= 0 }.minOfOrNull { it.latencyMs } ?: -1
    val owner = repo?.owner ?: ""
    val initials = owner.take(2).uppercase()

    OctoCard(minHeight = 0.dp) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(34.dp).background(accent.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(initials, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = accent)
                }
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "${repo?.owner ?: "-"}  /  ${repo?.repo ?: "-"}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Box(
                        Modifier.background(accent.copy(alpha = 0.14f), RoundedCornerShape(5.dp))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    ) {
                        Text(versionOf(asset.name), style = MaterialTheme.typography.labelSmall, color = accent, fontWeight = FontWeight.SemiBold)
                    }
                }
                Box(
                    Modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(7.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text("已解析", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(6.dp))
                Box(Modifier.clip(RoundedCornerShape(7.dp)).clickable { state.cancelPick() }.padding(3.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "取消", modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(9.dp))
            Text(
                "Release 资源 · ${asset.name}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            // 统计三栏
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .padding(vertical = 9.dp),
            ) {
                StatCell("可用镜像", "${okCount}/${enabled.size}", Modifier.weight(1f), accent)
                VerticalDivider()
                StatCell("最快延迟", if (fastest >= 0) "${fastest} ms" else "—", Modifier.weight(1f), accent)
                VerticalDivider()
                StatCell("文件大小", fmtBytes(asset.size), Modifier.weight(1f), accent)
            }
            Spacer(Modifier.height(9.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(5.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text("上游未公布摘要", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    "下载后只能展示本地计算结果",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(11.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(11.dp))
                    .clickable { state.startWithMirror(asset, bestMirror(enabled)) }
                    .background(accent, RoundedCornerShape(11.dp))
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.FileDownload, contentDescription = null, tint = Color(0xFF11150A), modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("开始加速下载", color = Color(0xFF11150A), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }
    }
}

private fun bestMirror(list: List<Mirror>): Mirror? =
    list.filter { it.state == MirrorState.Ok && it.latencyMs >= 0 }.minByOrNull { it.latencyMs }

@Composable
private fun StatCell(label: String, value: String, modifier: Modifier = Modifier, accent: Color) {
    Column(modifier.padding(horizontal = 10.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(3.dp))
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = accent)
    }
}

@Composable
private fun VerticalDivider() {
    Box(Modifier.width(1.dp).height(28.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)))
}

@Composable
internal fun NodeSelector(
    state: DownloadState,
    mirrorStore: MirrorStore,
    accent: Color,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    val asset = state.pendingAsset ?: return
    var chosen by remember(asset.name) { mutableStateOf<String?>(null) } // null = 自动
    val enabled = mirrorStore.mirrors.filter { it.enabled && it.prefix.isNotBlank() }
    val okNodes = enabled.filter { it.state == MirrorState.Ok }
    // 测速后优先只给「可用」节点；还没测过就全部列出
    val shown = if (okNodes.isNotEmpty()) okNodes else enabled
    val best = bestMirror(enabled)

    OctoSection("加速节点", hint = if (okNodes.isNotEmpty()) "${okNodes.size} 个可用" else "点选切换") {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(7.dp))
                .clickable { if (!mirrorStore.probing) scope.launch { mirrorStore.probe() } }
                .padding(horizontal = 5.dp, vertical = 3.dp),
        ) {
            Text(
                if (mirrorStore.probing) "测速中" else "测速",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(3.dp))
            Icon(
                Icons.Filled.Refresh,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(13.dp),
            )
        }
    }
    OctoCard(minHeight = 0.dp) {
        Column(Modifier.padding(8.dp)) {
            RadioRow(
                title = "自动选择",
                subtitle = "按实时延迟挑最快",
                selected = chosen == null,
                accent = accent,
                badge = "推荐",
            ) { chosen = null }
            shown.forEach { m ->
                RadioRow(
                    title = m.name,
                    subtitle = fmtBytes(asset.size),
                    trailing = if (m.state == MirrorState.Ok && m.latencyMs >= 0) "${m.latencyMs} ms" else "未测速",
                    selected = chosen == m.id,
                    accent = accent,
                ) { chosen = m.id }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(11.dp))
                    .clickable {
                        val target = if (chosen == null) best
                        else enabled.firstOrNull { it.id == chosen }
                        state.startWithMirror(asset, target)
                    }
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(11.dp))
                    .padding(vertical = 11.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                Text("用当前选择下载", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun RadioRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    accent: Color,
    trailing: String? = null,
    badge: String? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .then(
                if (selected) Modifier.border(1.dp, accent, RoundedCornerShape(10.dp))
                else Modifier
            )
            .background(
                if (selected) accent.copy(alpha = 0.08f) else Color.Transparent,
                RoundedCornerShape(10.dp),
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(18.dp).clip(CircleShape)
                .then(
                    if (selected) Modifier.background(accent, CircleShape)
                    else Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    androidx.compose.material.icons.Icons.Filled.Check,
                    contentDescription = null,
                    tint = Color(0xFF11150A),
                    modifier = Modifier.size(12.dp),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelSmall, color = accent, fontWeight = FontWeight.Medium)
        }
        if (badge != null) {
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier.background(accent.copy(alpha = 0.16f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(badge, style = MaterialTheme.typography.labelSmall, color = accent, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/* ==================== 节点条 ==================== */

@Composable
internal fun NodesStrip(state: DownloadState, mirrorStore: MirrorStore, accent: Color, onManageNodes: () -> Unit) {
    OctoSection("加速节点", hint = "点选切换") {
        Row(Modifier.clickable { onManageNodes() }, verticalAlignment = Alignment.CenterVertically) {
            Text("管理", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
        }
    }
    // 纵列展示节点（与节点页一致），点击进入节点页管理
    val usable = mirrorStore.mirrors.filter { it.enabled && it.state == MirrorState.Ok }
    val shown = if (usable.isNotEmpty()) usable else mirrorStore.mirrors.filter { it.enabled }
    if (shown.isEmpty()) {
        OctoCard(minHeight = 52.dp) {
            Text(
                "还没有可用节点，去节点页添加",
                Modifier.padding(horizontal = 12.dp, vertical = 15.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    } else {
        shown.take(4).forEach { m ->
            val ok = m.state == MirrorState.Ok
            val color = if (ok) accent else Color(0xFFF5B94A)
            OctoCard(modifier = Modifier.padding(vertical = 2.dp), onClick = onManageNodes, minHeight = 0.dp) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(3.dp).height(28.dp).background(color, RoundedCornerShape(2.dp)))
                    Spacer(Modifier.width(9.dp))
                    Box(
                        Modifier.size(26.dp).background(color.copy(alpha = 0.14f), RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.Public,
                            contentDescription = null,
                            tint = color,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Spacer(Modifier.width(9.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.name, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (ok && m.latencyMs >= 0) "${m.latencyMs}ms · 点此管理" else "点此去测速",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Box(
                        Modifier
                            .background(color.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            if (ok) "可用" else "未测速",
                            style = MaterialTheme.typography.labelSmall,
                            color = color,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

/** 清洗介绍：去掉 URL / Markdown 链接 / 图片，只留文字 */
private fun cleanIntro(desc: String, body: String): String {
    val src = if (desc.isNotBlank()) desc else body
    val mdLink = Regex("""\[([^\]]*)]\([^)]*\)""")
    val url = Regex("""https?://\S+""")
    val image = Regex("""!\[[^\]]*]\([^)]*\)""")
    return src
        .replace(image, "")
        .replace(mdLink, "$1")
        .replace(url, "")
        .lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("<!--") }
        .joinToString("\n")
        .trim()
}

/** 从文件名里抠版本号 */
private fun versionOf(name: String): String {
    val m = Regex("""[_-]v?(\d+(?:\.\d+){1,3})""").find(name)
    return if (m != null) "v" + m.groupValues[1] else "文件"
}
