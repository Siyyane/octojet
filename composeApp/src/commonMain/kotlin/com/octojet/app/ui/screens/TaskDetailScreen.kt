package com.octojet.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.octojet.app.models.DownloadTask
import com.octojet.app.models.TaskStatus
import com.octojet.app.platform.hasInstallPermission
import com.octojet.app.platform.openInstallPermissionSettings
import com.octojet.app.state.DownloadState
import com.octojet.app.ui.widgets.ConfirmCard
import com.octojet.app.ui.widgets.fmtBytes
import com.octojet.app.ui.widgets.fmtSpeed

@Composable
fun TaskDetailScreen(task: DownloadTask, state: DownloadState) {
    var askDelete by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            task.filename,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(task.mirror, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val pct = if (task.size > 0) (task.received.toFloat() / task.size) else 0f
        LinearProgressIndicator(progress = { pct.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(6.dp))
        Text("${fmtBytes(task.received)} / ${fmtBytes(task.size)} · ${fmtSpeed(task.speed)}")
        if (task.totalAttempts > 1) {
            Text(
                "节点 ${task.attempt}/${task.totalAttempts}，失败会自动换下一个",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (task.status == TaskStatus.Error && task.error.isNotBlank()) {
            Text(task.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        } else if (task.note.isNotBlank()) {
            Text(task.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (task.status) {
                TaskStatus.Paused -> TextButton(onClick = { state.resume(task.id) }) { Text("继续") }
                else -> TextButton(onClick = { state.pause(task.id) }) { Text("暂停") }
            }
            if (task.status == TaskStatus.Error) TextButton(onClick = { state.resume(task.id) }) { Text("重试") }
            TextButton(onClick = { askDelete = true }) { Text("删除") }
            if (task.status == TaskStatus.Done) {
                val isApk = task.filename.endsWith(".apk", ignoreCase = true)
                TextButton(onClick = {
                    if (isApk && !hasInstallPermission()) openInstallPermissionSettings()
                    else state.open(task.id)
                }) { Text(if (isApk) "安装" else "打开") }
            }
        }
    }
    if (askDelete) {
        ConfirmCard(
            title = "删除文件？",
            message = "将从 ${com.octojet.app.platform.publicDownloadDirLabel()} 删除「${task.filename}」，此操作不可撤销。",
            confirmLabel = "删除",
            onConfirm = {
                askDelete = false
                state.remove(task.id)
            },
            onDismiss = { askDelete = false },
        )
    }
}
