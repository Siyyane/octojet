package com.octojet.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.octojet.app.models.DownloadTask
import com.octojet.app.models.TaskStatus
import com.octojet.app.platform.apkPackageName
import com.octojet.app.platform.copyToClipboard
import com.octojet.app.platform.currentTimeMillis
import com.octojet.app.platform.isPackageInstalled
import com.octojet.app.platform.uninstallPackage
import com.octojet.app.platform.hasInstallPermission
import com.octojet.app.platform.openInstallPermissionSettings
import com.octojet.app.state.DownloadState
import com.octojet.app.ui.theme.LocalAccent
import com.octojet.app.ui.widgets.ConfirmCard
import com.octojet.app.ui.widgets.OctoCard
import com.octojet.app.ui.widgets.fmtBytes
import com.octojet.app.ui.widgets.fmtSpeed
import kotlinx.coroutines.delay

/* ==================== 任务卡片 ==================== */

@Composable
internal fun EmptyHint(text: String) {
    Text(
        text,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 14.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun ActiveTaskCard(t: DownloadTask, state: DownloadState, onCopyLink: (String) -> Unit = {}) {
    val accent = LocalAccent.current
    var askDelete by remember { mutableStateOf(false) }
    val pct = if (t.size > 0) (t.received.toFloat() / t.size).coerceIn(0f, 1f) else 0f
    OctoCard(minHeight = 0.dp, highlight = t.status == TaskStatus.Downloading) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        t.filename,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "${fmtBytes(t.received)} / ${fmtBytes(t.size)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    "${(pct * 100).toInt()}%",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                )
            }
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier.fillMaxWidth().height(5.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(3.dp)),
            ) {
                Box(
                    Modifier.fillMaxWidth(pct).height(5.dp)
                        .background(accent, RoundedCornerShape(3.dp)),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    fmtSpeed(t.speed),
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    " · ${t.mirror}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(5.dp))
                if (t.status == TaskStatus.Paused) MiniAction("继续", accent) { state.resume(t.id) }
                else MiniAction("暂停", accent) { state.pause(t.id) }
                Spacer(Modifier.width(5.dp))
                MiniAction("复制链接", accent) {
                    copyToClipboard(t.url)
                    onCopyLink("已复制下载链接")
                }
                Spacer(Modifier.width(5.dp))
                MiniAction("删除", MaterialTheme.colorScheme.error) { askDelete = true }
            }
        }
    }
    if (askDelete) {
        ConfirmCard(
            title = "删除任务？",
            message = "「${t.filename}」还未下载完成，删除后会同时清理已下载的部分。",
            confirmLabel = "删除",
            onConfirm = {
                askDelete = false
                state.remove(t.id)
            },
            onDismiss = { askDelete = false },
        )
    }
}

@Composable
internal fun DoneTaskCard(t: DownloadTask, state: DownloadState, onToast: (String) -> Unit) {
    var askDelete by remember { mutableStateOf(false) }
    val isApk = t.filename.endsWith(".apk", ignoreCase = true)
    OctoCard(minHeight = 52.dp) {
        Row(Modifier.padding(horizontal = 11.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t.filename, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val shownBytes = if (t.received > 0) t.received else t.size
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        fmtBytes(shownBytes) + " · " + t.mirror,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (t.verified) {
                        Spacer(Modifier.width(5.dp))
                        Text("已校验", style = MaterialTheme.typography.labelSmall, color = LocalAccent.current)
                    }
                    // 复制下载链接：想用别的工具续传、或分享给朋友时直接粘
                    Spacer(Modifier.width(5.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .clickable {
                                copyToClipboard(t.url)
                                onToast("已复制下载链接")
                            }
                            .padding(horizontal = 2.dp, vertical = 1.dp),
                    ) {
                        Text(
                            "复制链接",
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalAccent.current,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                if (t.status == TaskStatus.Error && t.error.isNotBlank()) {
                    Text(
                        t.error,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else if (t.note.isNotBlank()) {
                    Text(
                        t.note,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (t.status == TaskStatus.Error) {
                MiniAction("重试", LocalAccent.current) { state.resume(t.id) }
            } else {
                MiniAction(
                    if (t.status == TaskStatus.Done) (if (isApk) "安装" else "打开") else "打开",
                    LocalAccent.current,
                ) { openDownloaded(t, state, isApk, onToast) }
            }
            Spacer(Modifier.width(5.dp))
            MiniAction("删除", MaterialTheme.colorScheme.error) { askDelete = true }
        }
    }
    if (askDelete) {
        ConfirmCard(
            title = "删除文件？",
            message = "将从 Download/OctoJet 删除「${t.filename}」，此操作不可撤销。",
            confirmLabel = "删除",
            onConfirm = {
                askDelete = false
                state.remove(t.id)
                onToast("已删除：${t.filename}")
            },
            onDismiss = { askDelete = false },
        )
    }
}

/** 打开或安装已下载的文件；APK 首次安装会先引导去开启「安装未知应用」 */
internal fun openDownloaded(t: DownloadTask, state: DownloadState, isApk: Boolean, onToast: (String) -> Unit) {
    if (t.status != TaskStatus.Done) {
        onToast(if (t.status == TaskStatus.Error) "这份文件没下成功，点「重试」换节点重新下" else "文件还没下载完成")
        return
    }
    if (!t.verified) {
        onToast("这份文件没过交付校验：${t.note.ifBlank { "结构/长度不符" }}")
    }
    if (isApk && !hasInstallPermission()) {
        onToast("请允许 OctoJet 安装应用后重试")
        openInstallPermissionSettings()
        return
    }
    state.open(t.id)
}

@Composable
internal fun MiniAction(text: String, color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .background(color.copy(alpha = 0.13f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.Medium)
    }
}

/* ==================== 下载任务栏（展开） ==================== */

/**
 * 点「开始加速下载」后在节点列表原位展开的任务栏。
 *
 * 展开后把「一句话进度」换成能直接判断状况的细节：
 * 百分比、已下载/总大小、当前速度、剩余时间、已用时间、并发路数、分段进度、来源节点。
 */
@Composable
internal fun TaskPanel(
    t: DownloadTask,
    state: DownloadState,
    onToast: (String) -> Unit,
    onCollapse: () -> Unit,
) {
    val accent = LocalAccent.current
    val scheme = MaterialTheme.colorScheme
    var askDelete by remember { mutableStateOf(false) }
    val done = t.status == TaskStatus.Done
    val failed = t.status == TaskStatus.Error
    val paused = t.status == TaskStatus.Paused
    val isApk = t.filename.endsWith(".apk", ignoreCase = true)
    val pct = if (t.size > 0) (t.received.toFloat() / t.size).coerceIn(0f, 1f) else 0f
    val statusText = when (t.status) {
        TaskStatus.Downloading -> "下载中"
        TaskStatus.Queued -> "排队中"
        TaskStatus.Paused -> "已暂停"
        TaskStatus.Done -> "已完成"
        TaskStatus.Error -> "下载失败"
        TaskStatus.Canceled -> "已取消"
    }
    val statusColor = when {
        failed -> scheme.error
        paused -> Color(0xFFF5B94A)
        done -> accent
        else -> accent
    }
    val eta = when {
        done || failed -> "—"
        t.speed > 0 && t.size > t.received -> formatRemaining((t.size - t.received) / t.speed)
        else -> "—"
    }
    val elapsedSec = (((if (done && t.finishedAt > 0) t.finishedAt else currentTimeMillis()) - t.createdAt) / 1000).coerceAtLeast(0)
    val elapsed = formatElapsed(elapsedSec)
    val statusIcon = when {
        done -> Icons.Filled.CheckCircle
        failed -> Icons.Filled.ErrorOutline
        paused -> Icons.Filled.Pause
        else -> Icons.Filled.FileDownload
    }

    // 下载完的 APK：读出包名并每 1.5 秒查一次是否已安装（用户从安装器回来后卡片会自动变）
    val apkPkg = remember(t.path, done) {
        if (done && isApk && t.path.isNotBlank()) apkPackageName(t.path) else null
    }
    var installed by remember(t.path) { mutableStateOf(false) }
    LaunchedEffect(done, apkPkg) {
        if (done && apkPkg != null) {
            // 安装完的包很少马上变化：1.5s 查几次后逐步退避到 5s，避免常驻轮询耗电
            var wait = 1500L
            var checks = 0
            while (true) {
                installed = isPackageInstalled(apkPkg)
                if (installed) break // 已安装就没有再查的必要
                delay(wait)
                checks++
                if (checks >= 4) wait = 5000L
            }
        } else {
            installed = false
        }
    }

    OctoCard(minHeight = 0.dp, highlight = !done && !failed) {
        Column(Modifier.padding(14.dp)) {
            // 头部：图标 + 文件名 / 状态 + 大百分比 + 收起
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(34.dp).background(statusColor.copy(alpha = 0.15f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        statusIcon,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        t.filename,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(6.dp).background(statusColor, CircleShape))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            fontWeight = FontWeight.Medium,
                        )
                        if (t.connections > 0) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "${t.connections} 路并发",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Text(
                    "${(pct * 100).toInt()}%",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (done) accent else scheme.onSurface,
                )
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier.size(26.dp).clip(CircleShape).clickable { onCollapse() }
                        .background(scheme.surfaceVariant, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.KeyboardArrowUp,
                        contentDescription = "收起任务栏",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Box(
                Modifier.fillMaxWidth().height(7.dp)
                    .background(scheme.surfaceVariant, RoundedCornerShape(4.dp)),
            ) {
                Box(
                    Modifier.fillMaxWidth(pct).height(7.dp)
                        .background(if (failed) scheme.error else accent, RoundedCornerShape(4.dp)),
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TaskInfo("已下载", "${fmtBytes(t.received)} / ${fmtBytes(t.size)}", Modifier.weight(1f))
                TaskInfo("速度", if (done || failed) "—" else fmtSpeed(t.speed), Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TaskInfo("剩余", eta, Modifier.weight(1f))
                TaskInfo("用时", elapsed, Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TaskInfo("节点", t.mirror.ifBlank { "—" }, Modifier.weight(1f))
                TaskInfo(
                    "分段",
                    when {
                        t.segmentsTotal > 0 -> "${t.segmentsDone}/${t.segmentsTotal} 段"
                        t.connections > 0 -> "${t.connections} 路"
                        else -> "单连接"
                    },
                    Modifier.weight(1f),
                )
            }

            if (failed && t.error.isNotBlank()) {
                Spacer(Modifier.height(9.dp))
                Text(
                    t.error,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.error,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            } else if (done && t.verified) {
                Spacer(Modifier.height(9.dp))
                Text(
                    "已通过校验" + if (t.note.isNotBlank()) " · ${t.note}" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else if (t.note.isNotBlank()) {
                Spacer(Modifier.height(9.dp))
                Text(
                    t.note,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                if (!done) {
                    if (paused) {
                        TaskAction("继续", accent, true) { state.resume(t.id) }
                    } else if (!failed) {
                        TaskAction("暂停", accent, false) { state.pause(t.id) }
                    }
                }
                if (failed) TaskAction("重试", accent, true) { state.resume(t.id) }
                if (done) {
                    if (isApk) {
                        if (installed) {
                            TaskAction("打开", accent, false) { openDownloaded(t, state, true, onToast) }
                        } else {
                            TaskAction("安装", accent, true) { openDownloaded(t, state, true, onToast) }
                        }
                    } else {
                        TaskAction("打开", accent, true) { openDownloaded(t, state, false, onToast) }
                    }
                }
                TaskAction("复制链接", accent, false) {
                    copyToClipboard(t.url)
                    onToast("已复制下载链接")
                }
                Spacer(Modifier.weight(1f))
                TaskAction("删除", scheme.error, false) { askDelete = true }
            }
        }
    }
    if (askDelete) {
        ConfirmCard(
            title = "删除任务？",
            message = "「${t.filename}」会被移除，已下载的临时文件一并清理。",
            confirmLabel = "删除",
            onConfirm = {
                askDelete = false
                state.remove(t.id)
            },
            onDismiss = { askDelete = false },
        )
    }
}

@Composable
private fun TaskInfo(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            .padding(horizontal = 9.dp, vertical = 7.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            value,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TaskAction(text: String, color: Color, filled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(9.dp))
            .clickable { onClick() }
            .background(if (filled) color else color.copy(alpha = 0.13f), RoundedCornerShape(9.dp))
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (filled) Color(0xFF11150A) else color,
        )
    }
}

private fun formatRemaining(sec: Long): String = when {
    sec >= 3600 -> "${sec / 3600} 时 ${(sec % 3600) / 60} 分"
    sec >= 60 -> "${sec / 60} 分 ${sec % 60} 秒"
    else -> "$sec 秒"
}

private fun formatElapsed(sec: Long): String = when {
    sec >= 3600 -> "${sec / 3600} 时 ${(sec % 3600) / 60} 分"
    sec >= 60 -> "${sec / 60} 分 ${sec % 60} 秒"
    else -> "$sec 秒"
}

/* ==================== 收起后的任务条 ==================== */

/** 详情卡收起后留下的紧凑条：点一下重新展开，节点列表仍然不显示 */
@Composable
internal fun CollapsedTaskBar(t: DownloadTask, onExpand: () -> Unit) {
    val accent = LocalAccent.current
    val scheme = MaterialTheme.colorScheme
    val pct = if (t.size > 0) (t.received.toFloat() / t.size).coerceIn(0f, 1f) else 0f
    val statusText = when (t.status) {
        TaskStatus.Downloading -> "下载中"
        TaskStatus.Queued -> "排队中"
        TaskStatus.Paused -> "已暂停"
        TaskStatus.Done -> "已完成"
        TaskStatus.Error -> "下载失败"
        TaskStatus.Canceled -> "已取消"
    }
    val statusColor = when {
        t.status == TaskStatus.Error -> scheme.error
        t.status == TaskStatus.Paused -> Color(0xFFF5B94A)
        else -> accent
    }
    OctoCard(minHeight = 0.dp, onClick = onExpand) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(28.dp).background(statusColor.copy(alpha = 0.15f), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.FileDownload,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        t.filename,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "$statusText · ${fmtBytes(t.received)} / ${fmtBytes(t.size)}" +
                            if (t.status == TaskStatus.Downloading) " · ${fmtSpeed(t.speed)}" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    "${(pct * 100).toInt()}%",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = statusColor,
                )
                Spacer(Modifier.width(2.dp))
                Icon(
                    Icons.Filled.KeyboardArrowDown,
                    contentDescription = "展开详情",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(Modifier.height(7.dp))
            Box(
                Modifier.fillMaxWidth().height(4.dp)
                    .background(scheme.surfaceVariant, RoundedCornerShape(2.dp)),
            ) {
                Box(
                    Modifier.fillMaxWidth(pct).height(4.dp)
                        .background(if (t.status == TaskStatus.Error) scheme.error else accent, RoundedCornerShape(2.dp)),
                )
            }
        }
    }
}
