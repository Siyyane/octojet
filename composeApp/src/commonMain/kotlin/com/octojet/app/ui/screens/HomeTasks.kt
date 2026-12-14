package com.octojet.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.octojet.app.models.DownloadTask
import com.octojet.app.models.TaskStatus
import com.octojet.app.platform.copyToClipboard
import com.octojet.app.platform.hasInstallPermission
import com.octojet.app.platform.openInstallPermissionSettings
import com.octojet.app.state.DownloadState
import com.octojet.app.ui.theme.LocalAccent
import com.octojet.app.ui.widgets.ConfirmCard
import com.octojet.app.ui.widgets.OctoCard
import com.octojet.app.ui.widgets.fmtBytes
import com.octojet.app.ui.widgets.fmtSpeed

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
    OctoCard(minHeight = 0.dp) {
        Column(Modifier.padding(11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    t.filename,
                    modifier = Modifier.weight(1f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (t.status == TaskStatus.Paused) MiniAction("继续", accent) { state.resume(t.id) }
                else MiniAction("暂停", accent) { state.pause(t.id) }
                Spacer(Modifier.width(5.dp))
                MiniAction("删除", MaterialTheme.colorScheme.error) { askDelete = true }
            }
            Spacer(Modifier.height(7.dp))
            val pct = if (t.size > 0) (t.received.toFloat() / t.size) else 0f
            Box(
                Modifier.fillMaxWidth().height(4.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(2.dp)),
            ) {
                Box(
                    Modifier.fillMaxWidth(pct.coerceIn(0f, 1f)).height(4.dp)
                        .background(accent, RoundedCornerShape(2.dp)),
                )
            }
            Spacer(Modifier.height(5.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${fmtBytes(t.received)} / ${fmtBytes(t.size)} · ${fmtSpeed(t.speed)} · ${t.mirror}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(5.dp))
                // 复制的是这次下载真正在走的直链（含节点前缀），粘到别处能直接下
                MiniAction("复制链接", accent) {
                    copyToClipboard(t.url)
                    onCopyLink("已复制下载链接")
                }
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

