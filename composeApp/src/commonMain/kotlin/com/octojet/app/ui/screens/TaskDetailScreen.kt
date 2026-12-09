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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.octojet.app.models.DownloadTask
import com.octojet.app.models.TaskStatus
import com.octojet.app.state.DownloadState
import com.octojet.app.ui.widgets.fmtBytes
import com.octojet.app.ui.widgets.fmtSpeed

@Composable
fun TaskDetailScreen(task: DownloadTask, state: DownloadState) {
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (task.status) {
                TaskStatus.Paused -> TextButton(onClick = { state.resume(task.id) }) { Text("继续") }
                else -> TextButton(onClick = { state.pause(task.id) }) { Text("暂停") }
            }
            TextButton(onClick = { state.remove(task.id) }) { Text("删除") }
            if (task.status == TaskStatus.Done) TextButton(onClick = { state.open(task.id) }) { Text("打开") }
        }
    }
}
