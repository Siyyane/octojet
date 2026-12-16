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
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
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
import com.octojet.app.state.MirrorState.Companion.HIWIKI_MIRRORS
import com.octojet.app.ui.theme.ErrorRed
import com.octojet.app.ui.theme.LocalAccent
import com.octojet.app.ui.widgets.BottomSheetPanel
import com.octojet.app.ui.widgets.BottomBarHeight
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import com.octojet.app.ui.widgets.FloatingTopSheetPanel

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
                subtitle = when {
                    store.probing -> if (store.probeTotal > 0) "测速中 ${store.probeDone}/${store.probeTotal}" else "探测中…"
                    else -> "${store.mirrors.count { it.enabled && it.state == MirrorState.Ok }}/${store.mirrors.size} 可用" +
                        if (store.mirrors.isNotEmpty()) " · 可长按多选" else ""
                },
                actions = listOf(
                    HeaderAction(Icons.Filled.Palette, { onOpenPalette() }, HeaderActionStyle.Accent),
                    HeaderAction(if (darkMode) Icons.Filled.DarkMode else Icons.Filled.LightMode, {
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
                // 多通道下载
                OctoCard {
                    Column(Modifier.padding(13.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("多通道下载", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(
                                    "${store.threads} 路并发 · 上限 32 通道",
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
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            listOf(1, 8, 16, 32).forEach { n ->
                                val on = store.threads == n
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(
                                            if (on) accent.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant,
                                            RoundedCornerShape(9.dp),
                                        )
                                        .border(
                                            1.dp,
                                            if (on) accent.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                                            RoundedCornerShape(9.dp),
                                        )
                                        .clickable { store.changeThreads(n) }
                                        .padding(horizontal = 11.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        if (n == 1) "单通道" else "$n 通道",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (on) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(9.dp))
                        Text(
                            "同一个文件用多条连接并发拉取；只有上游支持 Range 且文件大于 1 MB 才会分段，否则自动退化为单通道。",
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
                        Column(Modifier.padding(14.dp)) {
                            Text(
                                "还没有镜像",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "点右上角 + 添加，或在导入浮层里点「用推荐源」一次抓取 60+ 个节点",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 16.sp,
                            )
                        }
                    }
                } else {
                    // 分组：可用 / 待测 / 不可用。原来是一长条混排，66 个节点要自己一行行找哪个能用
                    val okList = store.mirrors
                        .filter { it.enabled && it.state == MirrorState.Ok }
                        .sortedBy { if (it.latencyMs >= 0) it.latencyMs else Long.MAX_VALUE }
                    val pending = store.mirrors.filter { it.enabled && it.state == MirrorState.Unknown }
                    val badList = store.mirrors.filter { !it.enabled || it.state == MirrorState.Down }

                    NodeGroup(
                        title = "可用", hint = "按延迟排序", list = okList,
                        store = store, selecting = selecting, selected = selected,
                        onToggleSelect = { id ->
                            selected = if (id in selected) selected - id else selected + id
                            if (selected.isEmpty()) selecting = false
                        },
                        onSelectStart = { id -> selecting = true; selected = selected + id },
                    )
                    NodeGroup(
                        title = "待测速", hint = null, list = pending,
                        store = store, selecting = selecting, selected = selected,
                        onToggleSelect = { id ->
                            selected = if (id in selected) selected - id else selected + id
                            if (selected.isEmpty()) selecting = false
                        },
                        onSelectStart = { id -> selecting = true; selected = selected + id },
                    )
                    NodeGroup(
                        title = "不可用 / 已停用", hint = null, list = badList,
                        store = store, selecting = selecting, selected = selected,
                        onToggleSelect = { id ->
                            selected = if (id in selected) selected - id else selected + id
                            if (selected.isEmpty()) selecting = false
                        },
                        onSelectStart = { id -> selecting = true; selected = selected + id },
                    )
                }
                Spacer(Modifier.height(com.octojet.app.ui.widgets.ContentBottomInset))
            }
        }

        // 多选操作条：悬浮胶囊，居中贴在底栏上方，不占满整行
        if (selecting) {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = BottomBarHeight + 18.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(26.dp))
                    .padding(start = 6.dp, end = 7.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .clickable {
                            selecting = false
                            selected = emptySet()
                        }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "取消多选",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("取消", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    "已选 ${selected.size} 项",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(
                    Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .clickable {
                            store.removeMany(selected)
                            onToast("已删除 ${selected.size} 个节点")
                            selected = emptySet()
                            selecting = false
                        }
                        .background(ErrorRed.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.DeleteOutline,
                        contentDescription = "删除所选",
                        tint = ErrorRed,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(4.dp))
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

/**
 * 导入节点浮层。
 *
 * 两个交互问题在这一版修掉：
 *
 *  1. **输入框只有文字那一小块能点**。原来 BasicTextField 的 modifier 只给了 `fillMaxWidth()`，
 *     点击落在 118dp 盒子里的空白处不会把焦点给它，光标也不出现，键盘自然不弹。
 *     现在整个框都是 `clickable` → `focusRequester.requestFocus()`，点哪儿都能进输入态。
 *  2. **没有一键清除**。多行粘贴进来要手删很麻烦，输入框右下角给一个清除键（只在有内容时出现）。
 *
 * 另外从底部抽屉换成 [FloatingTopSheetPanel]：键盘弹起时抽屉会整体上推、高度乱跳，
 * 悬浮框固定高度、内容内部滚动，输入时视野稳定。
 */
@Composable
private fun AddNodesSheet(store: MirrorStore, accent: Color, onDone: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var crawlUrl by remember { mutableStateOf("") }
    var crawling by remember { mutableStateOf(false) }
    var crawlNote by remember { mutableStateOf<String?>(null) }
    var crawlBad by remember { mutableStateOf(false) }

    val lineCount = text.lines().count { it.trim().isNotEmpty() }

    FloatingTopSheetPanel(
        title = "导入镜像节点",
        subtitle = "一行一个地址；只填一行就是添加单个节点。",
        onDismiss = { onDone("已取消") },
        heightFraction = 0.68f,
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
        // 整框可点：点空白也进输入态
        FullTapTextField(
            value = text,
            onValueChange = { text = it },
            hint = "https://gh-proxy.com/\nhttps://ghfast.top/",
            accent = accent,
            heightDp = 84,
            onClear = { text = "" },
            clearable = text.isNotEmpty(),
        )
        Spacer(Modifier.height(6.dp))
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
                    .padding(horizontal = 9.dp, vertical = 5.dp),
            ) {
                Text("粘贴", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        // 直接抓，不往输入框里塞地址：
                        // 之前是把 hiwiki 链接填进抓取框让用户再点一次「抓取」，
                        // 但那个链接很长、又容易误改，还占着输入位看着像必须填的东西。
                        if (crawling) return@clickable
                        crawling = true
                        crawlNote = null
                        scope.launch {
                            val r = store.crawl(HIWIKI_MIRRORS)
                            crawling = false
                            crawlNote = r.message
                            crawlBad = !r.ok
                        }
                    }
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                    .padding(horizontal = 9.dp, vertical = 5.dp),
            ) {
                Text(
                    if (crawling) "抓取中…" else "推荐源",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)))
        Spacer(Modifier.height(9.dp))

        Text("或从网页抓取", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                FullTapTextField(
                    value = crawlUrl,
                    onValueChange = { crawlUrl = it; crawlNote = null },
                    hint = "填镜像站地址",
                    accent = accent,
                    heightDp = 42,
                    singleLine = true,
                    onClear = { crawlUrl = ""; crawlNote = null },
                    clearable = crawlUrl.isNotEmpty(),
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        if (crawlUrl.isBlank() || crawling) return@clickable
                        crawling = true
                        crawlNote = null
                        scope.launch {
                            // 抓取全程在 IO 侧跑，返回结构化结果；不再用「成功/失败」两种结果盖住原因
                            val r = store.crawl(crawlUrl.trim())
                            crawling = false
                            crawlNote = r.message
                            crawlBad = !r.ok
                            // 导入成功也不关浮层：让用户亲眼看到抓到了几个，再决定要不要接着导
                        }
                    }
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                    .padding(horizontal = 13.dp, vertical = 11.dp),
            ) {
                Text(if (crawling) "抓取中" else "抓取", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
            }
        }
        val note = crawlNote
        if (note != null) {
            Spacer(Modifier.height(7.dp))
            Text(
                note,
                style = MaterialTheme.typography.labelSmall,
                color = if (crawlBad) UntestedAmber else accent,
                lineHeight = 16.sp,
            )
        }
        Spacer(Modifier.height(6.dp))
        SheetNote("不填也能直接点「一键抓取推荐源」；导入后点「测速」判定可用性。")
    }
}

/**
 * 整框可点的文本输入。
 *
 * [BasicTextField] 只在自己的文字区域内响应点击，四周 padding 落空就不聚焦，
 * 所以外面包一层 `clickable` 显式 `requestFocus()`；焦点初到时也需要它才会拉起输入法。
 * 右下角清除键只在 [clearable] 为真时出现，点它不会顺带把焦点抢走。
 */
@Composable
private fun FullTapTextField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    accent: Color,
    heightDp: Int,
    singleLine: Boolean = false,
    clearable: Boolean = false,
    onClear: (() -> Unit)? = null,
) {
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }

    Box(
        Modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f), RoundedCornerShape(12.dp))
            .border(
                1.dp,
                if (focused) accent.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                RoundedCornerShape(12.dp),
            )
            .clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {
                focusRequester.requestFocus()
                keyboard?.show()
            }
            .padding(start = 12.dp, end = if (clearable) 40.dp else 12.dp, top = 10.dp, bottom = 10.dp),
    ) {
        if (value.isEmpty()) {
            Text(
                hint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (singleLine) Modifier else Modifier.fillMaxHeight())
                .focusRequester(focusRequester)
                .onFocusChanged { focused = it.isFocused },
            textStyle = LocalTextStyle.current.copy(
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = if (singleLine) 13.sp else 12.5.sp,
                lineHeight = 18.sp,
            ),
            cursorBrush = SolidColor(accent),
            singleLine = singleLine,
        )
        if (clearable && onClear != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(24.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    .clickable { onClear() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "清除",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

/* ================= 分组标题 + 列表 ================= */

/**
 * 一个状态分组。
 *
 * 分组用独立 @Composable 而不是在列表里写局部 fun：
 * 局部函数拿不到 @Composable 上下文，里面不能调用 Text/MirrorCard。
 */
@Composable
private fun NodeGroup(
    title: String,
    hint: String?,
    list: List<Mirror>,
    store: MirrorStore,
    selecting: Boolean,
    selected: Set<String>,
    onToggleSelect: (String) -> Unit,
    onSelectStart: (String) -> Unit,
) {
    if (list.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            "· ${list.size}" + (hint?.let { " · $it" } ?: ""),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        )
    }
    list.forEach { m ->
        MirrorCard(
            m = m,
            store = store,
            selecting = selecting,
            selected = m.id in selected,
            onLongPress = { onSelectStart(m.id) },
            onToggleSelect = { onToggleSelect(m.id) },
        )
        Spacer(Modifier.height(5.dp))
    }
}

/* ================= 节点卡片 ================= */

/**
 * 节点卡片：一行放下全部信息，操作收进右侧紧凑区。
 *
 * 上一版右侧同时挤了「状态胶囊 + 编辑 + 删除 + 开关」四个元素，
 * 在 360dp 宽的屏上把域名挤成三四个字符，长域名全是省略号。
 * 现在：
 *  - 状态改用左侧竖条 + 小圆点表达，不再占一个胶囊位；
 *  - 域名占满剩余宽度，延迟紧跟其后；
 *  - 右侧只留开关，编辑/删除通过长按多选后的批量条处理。
 *
 * 行高固定 44dp（24dp 图标 + 上下 10dp），比原来靠 IntrinsicSize 撑出来的更矮更齐。
 */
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
        m.state == MirrorState.Down -> ErrorRed.copy(alpha = 0.75f)
        else -> UntestedAmber
    }
    val iconTint = if (m.enabled) stripe else MaterialTheme.colorScheme.onSurfaceVariant
    val nameColor = if (m.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .then(if (selected) Modifier.border(1.5.dp, accent, RoundedCornerShape(14.dp)) else Modifier),
    ) {
        OctoCard(minHeight = 0.dp) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .combinedClickable(
                        onClick = { if (selecting) onToggleSelect() },
                        onLongClick = onLongPress,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 左侧状态竖条：替代原来的胶囊，不占横向空间
                Box(Modifier.width(3.dp).fillMaxHeight().background(stripe))

                // 图标 / 勾选框
                Box(
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .size(22.dp)
                        .background(if (selected) accent else stripe.copy(alpha = 0.14f), RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selecting) {
                        if (selected) {
                            Icon(Icons.Filled.Check, contentDescription = null, tint = Color(0xFF11150A), modifier = Modifier.size(14.dp))
                        } else {
                            Box(Modifier.size(11.dp).border(1.5.dp, stripe.copy(alpha = 0.7f), RoundedCornerShape(3.dp)))
                        }
                    } else {
                        Icon(Icons.Filled.Public, contentDescription = null, tint = iconTint, modifier = Modifier.size(13.dp))
                    }
                }

                Spacer(Modifier.width(9.dp))

                // 域名：占满剩余宽度，长域名优先显示尾部（以省略号收头）
                Text(
                    m.name,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = nameColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                // 延迟 / 状态文字：很短，跟在域名后面
                Text(
                    when {
                        !m.enabled -> "停用"
                        m.state == MirrorState.Ok && m.latencyMs >= 0 -> "${m.latencyMs}ms"
                        m.state == MirrorState.Down -> "失败"
                        else -> "未测"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        !m.enabled -> ErrorRed.copy(alpha = 0.8f)
                        m.state == MirrorState.Ok -> OkGreen.copy(alpha = 0.9f)
                        m.state == MirrorState.Down -> ErrorRed.copy(alpha = 0.8f)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    },
                    modifier = Modifier.padding(start = 8.dp),
                )

                // 右侧只留开关：编辑/删除走长按多选
                if (!selecting) {
                    Spacer(Modifier.width(2.dp))
                    Switch(
                        checked = m.enabled,
                        onCheckedChange = { store.toggle(m.id) },
                        modifier = Modifier.scale(0.55f).width(34.dp),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF11150A),
                            checkedTrackColor = accent,
                            uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    )
                } else {
                    Spacer(Modifier.width(10.dp))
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
