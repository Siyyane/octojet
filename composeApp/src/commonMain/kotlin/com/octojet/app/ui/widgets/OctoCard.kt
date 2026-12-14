package com.octojet.app.ui.widgets

import androidx.compose.ui.draw.drawBehind
import com.octojet.app.ui.theme.LocalAccent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import com.octojet.app.ui.theme.LocalMaterialEnabled
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** 标准卡片：18dp 圆角 + 1px 描边 + surface 底色 + 统一最小高度 + 按压缩放反馈 */
@Composable
fun OctoCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    minHeight: androidx.compose.ui.unit.Dp = 64.dp,
    /** 聚焦高亮：描边换成主题色，且不再叠第二层描边 */
    highlight: Boolean = false,
    content: @Composable () -> Unit,
) {
    val material = LocalMaterialEnabled.current
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(16.dp)
    val density = LocalDensity.current
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.35f
    val elevationPx = with(density) { (if (dark) 9.dp else if (material) 26.dp else 11.dp).toPx() }
    val cornerPx = with(density) { 16.dp.toPx() }
    val glowStrength = when {
        dark -> if (material) 0.18f else 0.16f
        material -> 0.13f
        else -> 0.09f
    }

    // 按下时的轻微缩放（只有可点击卡片才有）
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (onClick != null && pressed) 0.972f else 1f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 1100f),
        label = "cardScale",
    )

    var m = modifier
        .fillMaxWidth()
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            this.shape = shape
            clip = false
            if (material) {
                shadowElevation = elevationPx
                if (dark) {
                    ambientShadowColor = accent.copy(alpha = 0.30f)
                    spotShadowColor = accent.copy(alpha = 0.26f)
                } else {
                    // 浅色下叠两层中性柔影：贴地一层紧、扩散一层淡，做出明显的浮起感
                    ambientShadowColor = Color(0x3A172033)
                    spotShadowColor = Color(0x4A101A2B)
                }
            }
        }
        .defaultMinSize(minHeight = minHeight)
        .background(MaterialTheme.colorScheme.surface, shape)
        .drawBehind {
            // 左上角主光晕（径向渐变，像被 accent 光打亮）
            drawRoundRect(
                brush = androidx.compose.ui.graphics.Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = glowStrength),
                        accent.copy(alpha = glowStrength * 0.32f),
                        androidx.compose.ui.graphics.Color.Transparent,
                    ),
                    center = androidx.compose.ui.geometry.Offset(size.width * 0.06f, 0f),
                    radius = size.width * 0.78f,
                ),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerPx),
            )
            // 右下角补一层弱光，避免只有单侧发亮显得偏
            drawRoundRect(
                brush = androidx.compose.ui.graphics.Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = glowStrength * 0.24f),
                        androidx.compose.ui.graphics.Color.Transparent,
                    ),
                    center = androidx.compose.ui.geometry.Offset(size.width, size.height),
                    radius = size.width * 0.55f,
                ),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerPx),
            )
            if (!dark) {
                // 顶部玻璃高光：材质开启时更亮更长，形成聚光边
                drawRoundRect(
                    brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                        colors = listOf(
                            androidx.compose.ui.graphics.Color.White.copy(alpha = if (material) 0.95f else 0.55f),
                            androidx.compose.ui.graphics.Color.White.copy(
                                alpha = if (material) 0.42f else 0.06f,
                            ),
                            androidx.compose.ui.graphics.Color.Transparent,
                        ),
                        endY = size.height * if (material) 0.78f else 0.35f,
                    ),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerPx),
                )
                // 材质开启时再压一层冷调雾面：浅色纯白卡片会显得「薄」，
                // 这一层从左上到右下给一点极淡的蓝灰过渡，观感更像玻璃而不是纸
                if (material) {
                    drawRoundRect(
                        brush = androidx.compose.ui.graphics.Brush.linearGradient(
                            colors = listOf(
                                androidx.compose.ui.graphics.Color(0xFFF7FAFF).copy(alpha = 0.55f),
                                androidx.compose.ui.graphics.Color(0xFFEEF3FC).copy(alpha = 0.30f),
                                androidx.compose.ui.graphics.Color(0xFFE8EEF9).copy(alpha = 0.18f),
                            ),
                            start = androidx.compose.ui.geometry.Offset(size.width * 0.1f, 0f),
                            end = androidx.compose.ui.geometry.Offset(size.width * 0.8f, size.height),
                        ),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerPx),
                    )
                }
                // 底部反光：材质开启时多一道极淡的底缘，做出厚度感
                if (material) {
                    drawRoundRect(
                        brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                            colors = listOf(
                                androidx.compose.ui.graphics.Color.Transparent,
                                androidx.compose.ui.graphics.Color.White.copy(alpha = 0.35f),
                            ),
                            startY = size.height * 0.88f,
                        ),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerPx),
                    )
                }
                // 内描边：1px 白色内衬，材质开启时更清晰
                drawRoundRect(
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = if (material) 0.9f else 0.5f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerPx - with(density) { 1.5.dp.toPx() }),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = with(density) { if (material) 2.5.dp.toPx() else 1.5.dp.toPx() },
                    ),
                    topLeft = androidx.compose.ui.geometry.Offset(
                        with(density) { 1.5.dp.toPx() },
                        with(density) { 1.5.dp.toPx() },
                    ),
                    size = androidx.compose.ui.geometry.Size(
                        size.width - with(density) { 3.dp.toPx() },
                        size.height - with(density) { 3.dp.toPx() },
                    ),
                )
            }
        }
        .border(
            when {
                highlight -> 1.5.dp
                material && !dark -> 1.5.dp
                else -> 1.dp
            },
            when {
                highlight -> accent
                material && !dark -> MaterialTheme.colorScheme.outline.copy(alpha = 0.85f)
                material && !dark -> MaterialTheme.colorScheme.outline.copy(alpha = 0.85f)
                material -> Color.White.copy(alpha = 0.14f)
                dark -> accent.copy(alpha = 0.22f)
                else -> accent.copy(alpha = 0.16f)
            },
            shape,
        )
    if (onClick != null) {
        m = m.clickable(indication = null, interactionSource = interaction) { onClick() }
    }
    Box(m) { content() }
}

/** 统一高度的行卡片（图标行专用） */
@Composable
fun OctoRowCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) = OctoCard(modifier = modifier, minHeight = 58.dp) { content() }

/** 分区标题（左标题 + 右侧可选 hint/action） */
@Composable
fun OctoSection(
    title: String,
    hint: String? = null,
    action: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        if (hint != null) {
            Spacer(Modifier.width(6.dp))
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.weight(1f))
        action?.invoke()
    }
}

/** 图标行：左侧彩色图标块 + 标题/副标题 + 尾部 */
@Composable
fun OctoRow(
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { onClick() }
                } else Modifier
            )
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(32.dp).background(iconBg, RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing?.invoke()
    }
}

/** 虚线圆角边框（用于搜索条、图片占位等） */
fun Modifier.dashedBorder(
    color: Color,
    cornerRadius: androidx.compose.ui.unit.Dp,
    strokeWidth: androidx.compose.ui.unit.Dp = 1.dp,
): Modifier = this.drawWithCache {
    val cr = androidx.compose.ui.geometry.CornerRadius(cornerRadius.toPx())
    val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
        width = strokeWidth.toPx(),
        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
            floatArrayOf(7.dp.toPx(), 5.dp.toPx()), 0f,
        ),
    )
    onDrawBehind {
        drawRoundRect(color = color, cornerRadius = cr, style = stroke)
    }
}

/** 行间分隔线（从文字列开始，不贴卡片边缘） */
@Composable
fun OctoDivider() {
    Box(
        Modifier
            .padding(start = 57.dp)
            .fillMaxWidth()
            .size(width = 0.dp, height = 1.dp)
            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
    )
}
