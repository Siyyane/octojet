package com.octojet.app.ui.widgets

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.octojet.app.ui.theme.LocalAccent

/** 顶栏按钮的三种视觉：普通 / 主题色强调 / 主操作（实心） */
enum class HeaderActionStyle { Normal, Accent, Primary }

data class HeaderAction(
    val icon: ImageVector,
    val onClick: () -> Unit,
    val style: HeaderActionStyle = HeaderActionStyle.Normal,
)

/** 页面顶栏：左侧图标块 + 标题/副标题，右侧若干圆角图标按钮 */
@Composable
fun OctoHeader(
    iconBg: Color,
    title: String,
    subtitle: String,
    actions: List<HeaderAction> = emptyList(),
    showIdentity: Boolean = true,
    iconContent: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = 14.dp,
                end = 14.dp,
                top = if (showIdentity) 10.dp else 4.dp,
                bottom = if (showIdentity) 10.dp else 4.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!showIdentity) {
            // 紧凑条：标题压进同一行（不加高度），右侧只放操作按钮。
            // 之前这里只留按钮、不留标题，整条看着是空的，还平白吃掉一段竖向空间。
            Row(
                Modifier.weight(1f).padding(start = 2.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        "·",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 5.dp),
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                actions.forEach { HeaderActionButton(it) }
            }
            return@Row
        }
        // 左侧圆角图标块（带同色柔光）
        Box(
            modifier = Modifier
                .size(40.dp)
                .graphicsLayer {
                    shadowElevation = 14.dp.toPx()
                    shape = RoundedCornerShape(14.dp)
                    clip = false
                    ambientShadowColor = iconBg.copy(alpha = 0.55f)
                    spotShadowColor = iconBg.copy(alpha = 0.45f)
                }
                .background(
                    Brush.linearGradient(
                        listOf(iconBg, iconBg.copy(alpha = 0.82f)),
                    ),
                    RoundedCornerShape(14.dp),
                )
                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            iconContent()
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            actions.forEach { action ->
                HeaderActionButton(action)
            }
        }
    }
}

@Composable
private fun HeaderActionButton(action: HeaderAction, size: androidx.compose.ui.unit.Dp = 32.dp) {
    val accent = LocalAccent.current
    val surface = MaterialTheme.colorScheme.surface
    val dark = surface.luminance() < 0.35f
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 1200f),
        label = "headerActionScale",
    )

    val shape = RoundedCornerShape(11.dp)
    val bg = when (action.style) {
        HeaderActionStyle.Primary -> Brush.linearGradient(
            listOf(accent, accent.copy(alpha = 0.78f)),
        )
        HeaderActionStyle.Accent -> Brush.linearGradient(
            listOf(accent.copy(alpha = 0.16f), accent.copy(alpha = 0.08f)),
        )
        HeaderActionStyle.Normal -> Brush.linearGradient(
            listOf(
                if (dark) surface.copy(alpha = 0.95f) else Color.White,
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (dark) 0.9f else 0.7f),
            ),
        )
    }
    val borderColor = when (action.style) {
        HeaderActionStyle.Primary -> Color.White.copy(alpha = 0.20f)
        HeaderActionStyle.Accent -> accent.copy(alpha = if (dark) 0.42f else 0.32f)
        HeaderActionStyle.Normal -> if (dark) Color.White.copy(alpha = 0.10f)
        else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
    }
    val tint = when (action.style) {
        HeaderActionStyle.Primary -> if (accent.luminance() > 0.55f) Color(0xFF11150A) else Color.White
        HeaderActionStyle.Accent -> accent
        HeaderActionStyle.Normal -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.shape = shape
                clip = false
                if (!dark) {
                    shadowElevation = 5.dp.toPx()
                    ambientShadowColor = Color(0x24101828)
                    spotShadowColor = Color(0x30101828)
                }
            }
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, borderColor, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
            ) { action.onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            action.icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
    }
}
