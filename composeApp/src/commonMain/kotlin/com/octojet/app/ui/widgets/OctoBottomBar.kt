package com.octojet.app.ui.widgets

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class BottomTab(val label: String, val icon: ImageVector)

/** Bottom navigation with a softly animated, glass-like selection capsule. */
@Composable
fun OctoBottomBar(
    tabs: List<BottomTab>,
    selected: Int,
    onSelect: (Int) -> Unit,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val surface = MaterialTheme.colorScheme.surface
    val outline = MaterialTheme.colorScheme.outline
    val dark = surface.luminance() < 0.35f
    val safeSelected = selected.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(surface.copy(alpha = 0.94f), surface),
                ),
            ),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(outline.copy(alpha = if (dark) 0.72f else 0.58f)),
        )
        if (tabs.isNotEmpty()) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxWidth().height(58.dp),
            ) {
                val slot = maxWidth / tabs.size
                val capsuleWidth = (slot - 12.dp).coerceAtLeast(44.dp)
                val capsuleX by animateDpAsState(
                    targetValue = slot * safeSelected + (slot - capsuleWidth) / 2,
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
                    label = "bottomBarCapsuleX",
                )
                val glowAlpha by animateFloatAsState(
                    targetValue = if (dark) 0.20f else 0.12f,
                    animationSpec = spring(stiffness = 500f),
                    label = "bottomBarGlow",
                )

                // Soft accent halo, contained behind the moving capsule.
                Box(
                    Modifier
                        .offset(x = capsuleX)
                        .width(capsuleWidth)
                        .height(48.dp)
                        .align(Alignment.CenterStart)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(accent.copy(alpha = glowAlpha), Color.Transparent),
                                radius = with(androidx.compose.ui.platform.LocalDensity.current) { 54.dp.toPx() },
                            ),
                            RoundedCornerShape(16.dp),
                        ),
                )
                Box(
                    Modifier
                        .offset(x = capsuleX)
                        .width(capsuleWidth)
                        .height(46.dp)
                        .align(Alignment.CenterStart)
                        .clip(RoundedCornerShape(15.dp))
                        .background(accent.copy(alpha = if (dark) 0.18f else 0.14f))
                        .border(
                            1.dp,
                            accent.copy(alpha = if (dark) 0.36f else 0.30f),
                            RoundedCornerShape(15.dp),
                        ),
                )

                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEachIndexed { index, tab ->
                        val active = index == safeSelected
                        val tint = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(58.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { onSelect(index) }
                                .padding(vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                tab.icon,
                                contentDescription = tab.label,
                                tint = tint,
                                modifier = Modifier.size(if (active) 20.dp else 19.dp),
                            )
                            Text(
                                tab.label,
                                fontSize = 10.5.sp,
                                lineHeight = 13.sp,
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
