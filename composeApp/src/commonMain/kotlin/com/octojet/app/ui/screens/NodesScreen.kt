package com.octojet.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.octojet.app.ReportScrollDepth
import com.octojet.app.models.Mirror
import com.octojet.app.models.MirrorState
import com.octojet.app.state.MirrorState as MirrorStore
import com.octojet.app.ui.theme.ErrorRed
import com.octojet.app.ui.theme.LocalAccent
import com.octojet.app.ui.widgets.BottomSheetPanel
import com.octojet.app.ui.widgets.OctoCard
import com.octojet.app.ui.widgets.HeaderAction
import com.octojet.app.ui.widgets.HeaderActionStyle
import com.octojet.app.ui.widgets.OctoHeader
import com.octojet.app.ui.widgets.SegmentedBar
import com.octojet.app.ui.widgets.SheetGhostButton
import com.octojet.app.ui.widgets.SheetNote
import com.octojet.app.ui.widgets.SheetPrimaryButton
import com.octojet.app.ui.widgets.dashedBorder
import kotlinx.coroutines.launch

private val NodeBlue = Color(0xFF4C8DF6)
private val OkGreen = Color(0xFF4ADE80)
private val UntestedAmber = Color(0xFFF5B94A)

@Composable
fun NodesScreen(
    modifier: Modifier = Modifier,
    store: MirrorStore,
    darkMode: Boolean,
    onToggleDark: () -> Unit,
    onOpenPalette: () -> Unit,
    onToast: (String) -> Unit,
) {
    val accent = LocalAccent.current
    val scope = rememberCoroutineScope()
    var showAdd by remember { mutableStateOf(false) }

    // 首次进入且都未测速时自动探测
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (store.mirrors.isNotEmpty() && store.mirrors.all { it.state == MirrorState.Unknown }) {
            store.probe()
        }
    }

    // 多选状态
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            OctoHeader(
                showIdentity = false,
                iconBg = NodeBlue,
                title = "加速镜像",
                subtitle = if (store.probing) "探测中…" else "${store.mirrors.count { it.enabled && it.state == MirrorState.Ok }}/${store.mirrors.size} 可用" + if (store.mirrors.isNotEmpty()) " · 可长按多选" else "",
                actions = listOf(
                    HeaderAction(Icons.Filled.Palette, { onOpenPalette() }, HeaderActionStyle.Accent),
                    HeaderAction(Icons.Filled.DarkMode, {
                        onToggleDark()
                        onToast(if (darkMode) "已切换到浅色" else "已切换到深色")
                    }),
                    HeaderAction(Icons.Filled.Add, { showAdd = true }, HeaderActionStyle.Primary),
                ),
            ) {
                Icon(Icons.Filled.Public, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
            }

            val pageScroll = rememberScrollState()
            ReportScrollDepth(pageScroll)
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(pageScroll)
                    .padding(start = 14.dp, end = 14.dp, top = 6.dp),
            ) {
                // 线程数
                OctoCard {
                    Column(Modifier.padding(13.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("下载线程数", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(
                                    "大文件分几段并发拉取",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Stepper(
                                value = store.threads,
                                onMinus = { store.changeThreads(store.threads - 1) },
                                onPlus = { store.changeThreads(store.threads + 1) },
                            )
                        }
                        Spacer(Modifier.height(9.dp))
                        Text(
                            "只有上游支持 Range 且文件大于 1 MB 才会分段；否则自动退化为单线程。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp,
                        )
                    }
                }

                Row(
                    Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("镜像列表", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .clickable {
                                if (store.probing) return@clickable
                                scope.launch {
                                    store.probe()
                                    onToast("测速完成")
                                }
                            }
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                    ) {
                        Text(
                            if (store.probing) "测速中" else "测速",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Filled.Refresh, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                    }
                }

                if (store.mirrors.isEmpty()) {
                    OctoCard {
                        Text(
                            "还没有镜像，点右上角 + 添加或批量导入",
                            Modifier.padding(14.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    store.mirrors.forEach { m ->
                        MirrorCard(
                            m = m,
                            store = store,
                            selecting = selecting,
                            selected = m.id in selected,
                            onLongPress = {
                                selecting = true
                                selected = selected + m.id
                            },
                            onToggleSelect = {
                                selected = if (m.id in selected) selected - m.id else selected + m.id
                                if (selected.isEmpty()) selecting = false
                            },
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                }
                Spacer(Modifier.height(90.dp))
            }
        }

        // 多选操作条
        if (selecting) {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.clip(RoundedCornerShape(9.dp)).clickable {
                        selecting = false
                        selected = emptySet()
                    }.padding(horizontal = 8.dp, vertical = 5.dp),
                ) {
                    Text("取消", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.weight(1f))
                Text("已选 ${selected.size} 项", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .clickable {
                            store.removeMany(selected)
                            onToast("已删除 ${selected.size} 个节点")
                            selected = emptySet()
                            selecting = false
                        }
                        .background(ErrorRed.copy(alpha = 0.16f), RoundedCornerShape(9.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text("删除", style = MaterialTheme.typography.bodySmall, color = ErrorRed, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (showAdd) {
            AddNodesSheet(store, accent) { showAdd = false; onToast(it) }
        }
    }
}

/* ================= 添加节点浮层 ================= */

@Composable
private fun AddNodesSheet(store: MirrorStore, accent: Color, onDone: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var crawlUrl by remember { mutableStateOf("") }
    var crawling by remember { mutableStateOf(false) }

    val lineCount = text.lines().count { it.trim().isNotEmpty() }

    BottomSheetPanel(
        title = "导入镜像节点",
        subtitle = "一行一个地址；只填一行就是添加单个节点。",
        onDismiss = { onDone("已取消") },
        footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SheetGhostButton("取消", { onDone("已取消") }, Modifier.weight(1f))
                Box(Modifier.weight(1.6f)) {
                    SheetPrimaryButton(
                        if (lineCount > 1) "导入 $lineCount 个" else "添加节点",
                        {
                            if (text.isBlank()) {
                                onDone("请先填入镜像地址")
                            } else if (lineCount == 1) {
                                val v = text.trim()
                                val prefix = (if (v.startsWith("http")) v else "https://$v").trimEnd('/') + "/"
                                store.add(
                                    prefix.removePrefix("https://").removePrefix("http://").trimEnd('/'),
                                    prefix,
                                )
                                onDone("已添加，待测速")
                            } else {
                                val n = store.addBatch(text)
                                onDone(if (n > 0) "已导入 $n 个节点，待测速" else "没有可导入的新节点")
                            }
                        },
                        enabled = text.isNotBlank(),
                    )
                }
            }
        },
    ) {
        // 输入框（单个 / 批量共用）
        Box(
            Modifier
                .fillMaxWidth()
                .height(118.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f), RoundedCornerShape(12.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (text.isEmpty()) {
                Text(
                    "https://gh-proxy.com/\nhttps://ghfast.top/\ngh.monlor.com",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp,
                )
            }
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                textStyle = LocalTextStyle.current.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                ),
                cursorBrush = SolidColor(accent),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (lineCount == 0) "未填写" else "已识别 $lineCount 个地址",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        val clip = com.octojet.app.platform.readClipboard()
                        if (!clip.isNullOrBlank()) text = clip
                        onDone(if (clip.isNullOrBlank()) "剪贴板是空的" else "已粘贴")
                    }
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text("从剪贴板粘贴", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
            }
        }

        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)))
        Spacer(Modifier.height(12.dp))

        Text("或从网页抓取", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                SheetInput(crawlUrl, { crawlUrl = it }, "镜像源网站地址", accent, 44)
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        if (crawlUrl.isBlank() || crawling) return@clickable
                        crawling = true
                        scope.launch {
                            val n = store.crawl(crawlUrl.trim())
                            crawling = false
                            onDone(if (n > 0) "抓取到 $n 个镜像，待测速" else "没抓到镜像地址")
                        }
                    }
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text(if (crawling) "抓取中" else "抓取", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
            }
        }
        Spacer(Modifier.height(8.dp))
        SheetNote("会自动补全 https:// 前缀并去重；导入后处于「未测速」，点「测速」判定可用性。")
    }
}

@Composable
private fun SheetInput(value: String, onChange: (String) -> Unit, hint: String, accent: Color, heightDp: Int) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), RoundedCornerShape(11.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), RoundedCornerShape(11.dp))
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        if (value.isEmpty()) {
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 18.sp)
        }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            textStyle = LocalTextStyle.current.copy(color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, lineHeight = 18.sp),
            cursorBrush = SolidColor(accent),
        )
    }
}

/* ================= 节点卡片 ================= */

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MirrorCard(
    m: Mirror,
    store: MirrorStore,
    selecting: Boolean,
    selected: Boolean,
    onLongPress: () -> Unit,
    onToggleSelect: () -> Unit,
) {
    val accent = LocalAccent.current
    val stripe = when {
        !m.enabled -> ErrorRed
        m.state == MirrorState.Ok -> OkGreen
        else -> UntestedAmber
    }
    val tagText = when {
        !m.enabled -> "已停用"
        m.state == MirrorState.Ok -> "可用"
        m.state == MirrorState.Down -> "不可用"
        else -> "未探测"
    }
    val iconTint = if (m.enabled) stripe else MaterialTheme.colorScheme.onSurfaceVariant
    val nameColor = if (m.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .then(
                if (selected) Modifier.border(1.5.dp, accent, RoundedCornerShape(18.dp)) else Modifier
            ),
    ) {
        OctoCard(minHeight = 0.dp) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .clip(RoundedCornerShape(18.dp))
                    .combinedClickable(
                        onClick = { if (selecting) onToggleSelect() },
                        onLongClick = onLongPress,
                    ),
            ) {
                Box(Modifier.width(4.dp).fillMaxHeight().background(stripe))
                Row(
                    modifier = Modifier.weight(1f).padding(start = 9.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 左图标：多选态显示勾选框
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .background(if (selected) accent else stripe.copy(alpha = 0.14f), RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selecting) {
                            if (selected) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = Color(0xFF11150A), modifier = Modifier.size(15.dp))
                            } else {
                                Box(Modifier.size(13.dp).border(1.5.dp, stripe.copy(alpha = 0.7f), RoundedCornerShape(4.dp)))
                            }
                        } else {
                            Icon(Icons.Filled.Public, contentDescription = null, tint = iconTint, modifier = Modifier.size(15.dp))
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            m.name,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = nameColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            if (m.state == MirrorState.Ok && m.latencyMs >= 0) "${m.latencyMs}ms" else "—",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    StatusDot(tagText, stripe)
                    if (!selecting) {
                        Spacer(Modifier.width(4.dp))
                        Box(Modifier.clip(RoundedCornerShape(6.dp)).clickable { }.padding(3.dp)) {
                            Icon(Icons.Filled.Edit, contentDescription = "编辑", tint = NodeBlue.copy(alpha = 0.75f), modifier = Modifier.size(14.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Box(Modifier.clip(RoundedCornerShape(6.dp)).clickable { store.remove(m.id) }.padding(3.dp)) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "删除", tint = ErrorRed.copy(alpha = 0.85f), modifier = Modifier.size(15.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Switch(
                            checked = m.enabled,
                            onCheckedChange = { store.toggle(m.id) },
                            modifier = Modifier.scale(0.62f),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color(0xFF11150A),
                                checkedTrackColor = accent,
                                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusDot(text: String, color: Color) {
    Box(
        Modifier
            .background(color.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Stepper(value: Int, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(10.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.clip(RoundedCornerShape(10.dp)).clickable { onMinus() }.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text("−", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.width(1.dp).height(20.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)))
        Text(value.toString(), modifier = Modifier.padding(horizontal = 12.dp), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Box(Modifier.width(1.dp).height(20.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)))
        Box(Modifier.clip(RoundedCornerShape(10.dp)).clickable { onPlus() }.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text("+", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
