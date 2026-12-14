package com.octojet.app.ui.widgets

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import com.octojet.app.ui.theme.LocalAccent
import com.octojet.app.ui.theme.LocalMaterialEnabled
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.octojet.app.ui.theme.LocalAccent

/** 统一底部浮层：拖动条 + 标题 + 说明 + 可滚动内容 + 底部按钮 */
@Composable
fun BottomSheetPanel(
    title: String,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable { onDismiss() }
            .imePadding(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = if (imeVisible) 10.dp else 0.dp)
                .clip(
                    if (imeVisible) RoundedCornerShape(22.dp)
                    else RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
                )
                .background(MaterialTheme.colorScheme.surface)
                .clickable(enabled = false) {}
                .padding(horizontal = 18.dp),
        ) {
            // 拖动条
            Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .width(46.dp)
                        .height(4.dp)
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), RoundedCornerShape(2.dp)),
                )
            }
            Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 19.sp,
                )
            }
            Spacer(Modifier.height(14.dp))
            Column(Modifier.verticalScroll(rememberScrollState()).weight(1f, fill = false)) {
                content()
            }
            footer?.let {
                Spacer(Modifier.height(14.dp))
                it()
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * 悬浮卡片浮层。
 *
 * 高度有两种模式：
 *  - [wrapContent] = true（默认）：**按内容自适应**。内容多高卡片就多高，
 *    只受 [maxHeightFraction] 封顶，超出才在内部滚动。
 *    之前是固定 `height(maxSheet)`，内容只有一半时下半截全是空白 ——
 *    导入节点那个浮层就是「标题 + 两行输入 + 一行说明」却占了 74% 屏高。
 *  - [wrapContent] = false：固定高度，适合内容本身很长、需要稳定版式的面板。
 *
 * 键盘弹起时只整体抬升、不改高度，避免底部闪动。
 */
@Composable
fun FloatingTopSheetPanel(
    title: String,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    footer: (@Composable () -> Unit)? = null,
    topReserve: androidx.compose.ui.unit.Dp = 64.dp,
    heightFraction: Float = 0.82f,
    wrapContent: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val topInset = with(density) { WindowInsets.safeDrawing.getTop(density).toDp() }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f))
                .clickable { onDismiss() },
        )
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            // 上限：既不顶到状态栏，也不超过屏高的一定比例
            val maxSheet = (maxHeight * heightFraction)
                .coerceAtMost(maxHeight - topInset - 12.dp)
                // 自适应模式下下限放到很小：内容就两行时不该被撑到 280dp
                .coerceAtLeast(if (wrapContent) 140.dp else 280.dp)

            // 键盘高度：只做整体抬升，不改卡片高度（避免底部闪动）
            val imeBottomPx = WindowInsets.ime.getBottom(density)
            val imeDp = with(density) { imeBottomPx.toDp() }
            val liftTarget = imeDp.coerceAtMost(maxHeight * 0.45f)
            val lift by androidx.compose.animation.core.animateDpAsState(
                targetValue = liftTarget,
                animationSpec = androidx.compose.animation.core.tween(220),
                label = "sheetLift",
            )
            // 自适应模式贴着上方放：高度随内容变时顶边不动，读起来不跳。
            // 固定高度模式沿用居中（长内容居中更平衡）。
            val baseTop = if (wrapContent) {
                topInset + topReserve.coerceAtMost(36.dp)
            } else {
                ((maxHeight - maxSheet) / 2).coerceAtLeast(topInset + 8.dp)
            }
            val finalTop = (baseTop - lift).coerceAtLeast(topInset + 8.dp)

            Column(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp)
                    .padding(top = finalTop)
                    .then(
                        if (wrapContent) Modifier.heightIn(max = maxSheet)
                        else Modifier.height(maxSheet)
                    )
                    .graphicsLayer {
                        shadowElevation = 26.dp.toPx()
                        shape = RoundedCornerShape(24.dp)
                        clip = true
                        ambientShadowColor = Color(0x33101828)
                        spotShadowColor = Color(0x40101828)
                    }
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .then(
                        // 浅色下给浮层加一层顶部亮边 + 冷调雾面，跟卡片材质语言一致
                        if (LocalMaterialEnabled.current && MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
                            Modifier.drawBehind {
                                drawRoundRect(
                                    brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = 0.9f),
                                            Color.White.copy(alpha = 0.25f),
                                            Color.Transparent,
                                        ),
                                        endY = size.height * 0.3f,
                                    ),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(24.dp.toPx()),
                                )
                            }
                        } else Modifier
                    )
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                        RoundedCornerShape(24.dp),
                    )
                    .clickable(enabled = false) {}
                    .padding(horizontal = 18.dp),
            ) {
                Box(
                    Modifier.fillMaxWidth().padding(top = 9.dp, bottom = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .width(42.dp)
                            .height(4.dp)
                            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), RoundedCornerShape(2.dp)),
                    )
                }
                Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                if (subtitle != null) {
                    Spacer(Modifier.height(5.dp))
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 19.sp,
                    )
                }
                Spacer(Modifier.height(if (wrapContent) 10.dp else 12.dp))
                // 关键：weight(1f, fill = false)
                //  - weight 让超高内容在 heightIn 上限内被压缩并触发滚动；
                //  - fill = false 让内容不足时按实际高度收，不会撑满整张卡片。
                // 只用 heightIn 而无 weight 时，内容超过上限会直接溢出卡片底部。
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    content()
                }
                footer?.let {
                    Spacer(Modifier.height(10.dp))
                    it()
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

/** 主按钮（青柠实心） */
@Composable
fun SheetPrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val accent = LocalAccent.current
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .clickable(enabled = enabled) { onClick() }
            .background(if (enabled) accent else accent.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color(0xFF11150A), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

/** 次按钮（描边） */
@Composable
fun SheetGhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
        )
    }
}

/** 虚线描边按钮 */
@Composable
fun SheetDashedButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .dashedBorder(MaterialTheme.colorScheme.outline, 12.dp)
            .padding(vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** 分段切换条（浮层顶部用） */
@Composable
fun SegmentedBar(
    options: List<Pair<String, Int>>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    icons: List<androidx.compose.ui.graphics.vector.ImageVector?> = emptyList(),
) {
    Row(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(13.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (label, index) ->
            val active = index == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelect(index) }
                    .background(if (active) MaterialTheme.colorScheme.surface else Color.Transparent, RoundedCornerShape(10.dp))
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val icon = icons.getOrNull(index)
                    if (icon != null) {
                        androidx.compose.material3.Icon(
                            icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.width(16.dp).height(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        label,
                        fontSize = 14.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 提示文案（带 ⓘ） */
@Composable
fun SheetNote(text: String) {
    Row(Modifier.padding(vertical = 4.dp)) {
        androidx.compose.material3.Icon(
            Icons.Filled.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(15.dp).height(15.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = 17.sp,
        )
    }
}
