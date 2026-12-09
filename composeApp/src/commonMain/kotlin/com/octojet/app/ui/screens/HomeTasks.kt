package com.octojet.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.octojet.app.state.DownloadState
import com.octojet.app.ui.theme.LocalAccent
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
internal fun ActiveTaskCard(t: DownloadTask, state: DownloadState) {
    val accent = LocalAccent.current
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
                MiniAction("删除", MaterialTheme.colorScheme.error) { state.remove(t.id) }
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
            Text(
                "${fmtBytes(t.received)} / ${fmtBytes(t.size)} · ${fmtSpeed(t.speed)} · ${t.mirror}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun DoneTaskCard(t: DownloadTask, state: DownloadState, onToast: (String) -> Unit) {
    val showConfirm = remember { mutableStateOf(false) }
    OctoCard(modifier = Modifier.longPressable { showConfirm.value = true }, minHeight = 52.dp) {
        Row(Modifier.padding(horizontal = 11.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t.filename, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    fmtBytes(t.received) + " · " + t.mirror,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            MiniAction("打开", LocalAccent.current) { state.open(t.id) }
            Spacer(Modifier.width(5.dp))
            MiniAction("删除", MaterialTheme.colorScheme.error) { state.remove(t.id) }
        }
    }
    if (showConfirm.value) {
        showConfirm.value = false
        state.remove(t.id)
        onToast("已删除：${t.filename}")
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun Modifier.longPressable(onLongPress: () -> Unit): Modifier =
    this.combinedClickable(onClick = {}, onLongClick = onLongPress)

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

