package com.octojet.app.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.octojet.app.state.AppState
import com.octojet.app.ui.theme.AccentPalette
import com.octojet.app.ui.theme.parseHex

/** 主题色浮层（下载页 / 节点页 / 用户页共用） */
@Composable
fun ColorSheet(appState: AppState, onDone: () -> Unit) {
    var showCustom by remember { mutableStateOf(false) }
    val accent = com.octojet.app.ui.theme.LocalAccent.current
    val current = parseHex(appState.accent)

    BottomSheetPanel(
        title = "主题色",
        onDismiss = onDone,
        footer = { SheetPrimaryButton("完成", onDone) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).background(current, RoundedCornerShape(15.dp)))
            Spacer(Modifier.width(14.dp))
            Column {
                Text("主题色", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    appState.accent.uppercase(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)))
        Spacer(Modifier.height(16.dp))

        AccentPalette.chunked(8).forEach { row ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                row.forEach { (_, hex) ->
                    val c = parseHex(hex)
                    val selected = appState.accent.equals(hex, ignoreCase = true)
                    Box(
                        Modifier
                            .size(38.dp)
                            .background(MaterialTheme.colorScheme.surface, CircleShape)
                            .border(
                                if (selected) 2.dp else 1.dp,
                                if (selected) com.octojet.app.ui.theme.LocalAccent.current
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                CircleShape,
                            )
                            .padding(if (selected) 3.dp else 2.dp)
                            .background(c, CircleShape)
                            .clickable {
                                val (h, sv) = colorToHueSat(c)
                                appState.applyCustomColor(hex, h, sv)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = "当前主题色",
                                tint = if (c.luminance() > 0.55f) Color(0xFF11150A) else Color.White,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(13.dp))
                .clickable { showCustom = !showCustom }
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(13.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(13.dp))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(30.dp).background(current, CircleShape))
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text("自定义颜色", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("点此调色", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }

        if (showCustom) {
            Spacer(Modifier.height(10.dp))
            ColorPickerPanel(
                palette = AccentPalette,
                selectedHex = appState.accent,
                accent = accent,
            ) { hex ->
                val (h, sv) = colorToHueSat(parseHex(hex))
                appState.applyCustomColor(hex, h, sv)
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) {
                SheetGhostButton("跟随系统", {
                    val (h, sv) = colorToHueSat(parseHex("#c8f651"))
                    appState.applyCustomColor("#c8f651", h, sv)
                })
            }
            Box(Modifier.weight(1f)) {
                SheetGhostButton("恢复默认", {
                    val (h, sv) = colorToHueSat(parseHex("#c8f651"))
                    appState.applyCustomColor("#c8f651", h, sv)
                })
            }
        }
    }
}
