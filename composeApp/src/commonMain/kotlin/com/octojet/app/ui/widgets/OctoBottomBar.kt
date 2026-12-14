package com.octojet.app.ui.widgets

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class BottomTab(val label: String, val icon: ImageVector)

/** 底栏净高度（不含导航条内边距） */
val BottomBarHeight = 56.dp

/**
 * 滚动内容末尾要留的高度：刚好让最后一条内容能滚到悬浮底栏上方。
 *
 * 只在滚动内容末尾留，不在布局层留——后者会变成一条永远填不满的空带，
 * 底栏隐藏时就露出来（就是之前那条红线位置的空条）。
 */
val ContentBottomInset = 108.dp

/**
 * 底部导航：悬浮在内容之上。
 *
 * 两块颜色都由主题色算出来，不写死：
 *  - 底板是从透明到 `surface` 的渐变，随深浅色切换，内容不会从图标底下直接穿出来；
 *  - 选中胶囊用强调色叠加，暗色下透明度更高，避免在深底上糊成一片。
 *
 * 隐藏时底板与图标一起淡出（不是整块滑走），露出下面的内容。
 */
@Composable
fun OctoBottomBar(
    tabs: List<BottomTab>,
    selected: Int,
    onSelect: (Int) -> Unit,
    accent: Color,
    modifier: Modifier = Modifier,
    hidden: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val surface = scheme.surface
    val dark = surface.luminance() < 0.35f
    val safeSelected = selected.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))

    // 隐藏时整体上移一点点并淡出；底板在这个层里，所以一起淡，不会有残影
    val slide by animateDpAsState(
        targetValue = if (hidden) 18.dp else 0.dp,
        animationSpec = tween(durationMillis = if (hidden) 200 else 240),
        label = "barSlide",
    )
    val fade by animateFloatAsState(
        targetValue = if (hidden) 0f else 1f,
        animationSpec = tween(durationMillis = if (hidden) 180 else 220),
        label = "barFade",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationY = slide.toPx()
                alpha = fade
            },
    ) {
        if (tabs.isEmpty()) return@Box

        val sidePad = 14.dp
        Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp)) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = sidePad)
                    .height(44.dp),
            ) {
                val slot = maxWidth / tabs.size
                // 胶囊跟着格子走，但两侧各留 10dp，避免三格时糊成整条
                val capsuleWidth = (slot - 20.dp).coerceIn(44.dp, 110.dp)
                val capsuleX by animateDpAsState(
                    targetValue = slot * safeSelected + (slot - capsuleWidth) / 2,
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 560f),
                    label = "capsuleX",
                )
                val glowAlpha by animateFloatAsState(
                    targetValue = if (dark) 0.16f else 0.10f,
                    animationSpec = spring(stiffness = 500f),
                    label = "glow",
                )

                // 选中格后的柔和光晕
                Box(
                    Modifier
                        .offset(x = capsuleX)
                        .width(capsuleWidth)
                        .height(42.dp)
                        .align(Alignment.CenterStart)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(accent.copy(alpha = glowAlpha), Color.Transparent),
                            ),
                            RoundedCornerShape(14.dp),
                        ),
                )
                // 选中胶囊
                Box(
                    Modifier
                        .offset(x = capsuleX)
                        .width(capsuleWidth)
                        .height(40.dp)
                        .align(Alignment.CenterStart)
                        .clip(RoundedCornerShape(13.dp))
                        .background(accent.copy(alpha = if (dark) 0.16f else 0.12f))
                        .border(
                            1.dp,
                            accent.copy(alpha = if (dark) 0.34f else 0.26f),
                            RoundedCornerShape(13.dp),
                        ),
                )

                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    tabs.forEachIndexed { index, tab ->
                        val active = index == safeSelected
                        val tint = if (active) accent else scheme.onSurfaceVariant
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clip(RoundedCornerShape(13.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { onSelect(index) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                tab.icon,
                                contentDescription = tab.label,
                                tint = tint,
                                modifier = Modifier.size(19.dp),
                            )
                            Text(
                                tab.label,
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                color = tint,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }
}
