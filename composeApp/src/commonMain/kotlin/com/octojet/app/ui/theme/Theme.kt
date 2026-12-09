package com.octojet.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.Indication
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---- 品牌色 ----
val AccentLime = Color(0xFFC8F651)   // electric lime
val IceBlue = Color(0xFF7FB2FF)
val WarnYellow = Color(0xFFF5B94A)
val ErrorRed = Color(0xFFF47272)

// ---- 深色面 ----
val DarkBg = Color(0xFF0D1117)
val DarkSurface = Color(0xFF161B22)
val DarkSurfaceVariant = Color(0xFF1C2129)
val DarkOutline = Color(0xFF2E3640)
val DarkText = Color(0xFFE6EDF3)
val DarkMuted = Color(0xFF9AA4AF)

// ---- 浅色面 ----
val LightBg = Color(0xFFF2F5FA)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFEBEFF6)
val LightOutline = Color(0xFFDFE5EE)
val LightText = Color(0xFF1A1D21)
val LightMuted = Color(0xFF5D6878)

/** 主题色盘（16 个，按色相排列） */
val AccentPalette = listOf(
    "青柠" to "#c8f651", "薄荷" to "#4ade80", "翡翠" to "#34d399", "青" to "#22d3ee",
    "天蓝" to "#7fb2ff", "蓝" to "#6366f1", "紫" to "#a78bfa", "品红" to "#e879f9",
    "粉" to "#f472b6", "珊瑚" to "#fb7185", "红" to "#f87171", "橙" to "#fb923c",
    "琥珀" to "#fbbf24", "黄" to "#facc15", "灰" to "#94a3b8", "白" to "#e5e7eb",
)

fun parseHex(hex: String, fallback: Color = AccentLime): Color = runCatching {
    val h = hex.removePrefix("#")
    Color(0xFF000000L or h.toLong(16))
}.getOrElse { fallback }

/** 压暗（用于浅色模式下的主色，保证对比度） */
fun Color.darken(fraction: Float): Color = Color(
    red = red * (1f - fraction),
    green = green * (1f - fraction),
    blue = blue * (1f - fraction),
    alpha = alpha,
)

/** 无涟漪/灰色遮罩：所有点击不再出现灰黑背景（按压反馈改为缩放/透明度） */
private object NoIndicationInstance : androidx.compose.foundation.IndicationInstance {
    override fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.drawIndication() = Unit
}

private object NoIndication : Indication {
    @Composable
    override fun rememberUpdatedInstance(interactionSource: InteractionSource): androidx.compose.foundation.IndicationInstance =
        NoIndicationInstance
}

/** 当前生效的主色（深色=原色，浅色=压暗版），供组件直接取用 */
val LocalAccent = staticCompositionLocalOf { AccentLime }

/** 是否启用增强 Material 材质（阴影 + 高光描边） */
val LocalMaterialEnabled = staticCompositionLocalOf { false }

/** 更紧凑的字号体系 */
private val OctoJetTypography = androidx.compose.material3.Typography(
    titleLarge = androidx.compose.ui.text.TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
    titleMedium = androidx.compose.ui.text.TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
    titleSmall = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
    bodyLarge = androidx.compose.ui.text.TextStyle(fontSize = 13.5.sp, lineHeight = 19.sp),
    bodyMedium = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    bodySmall = androidx.compose.ui.text.TextStyle(fontSize = 11.5.sp, lineHeight = 16.sp),
    labelSmall = androidx.compose.ui.text.TextStyle(fontSize = 10.sp, lineHeight = 14.sp),
)

private val OctoJetShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(22.dp),
)

@Composable
fun OctoJetTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    accentHex: String = "#c8f651",
    materialEnabled: Boolean = false,
    content: @Composable () -> Unit,
) {
    val accent = parseHex(accentHex)
    val primary = if (darkTheme) accent else accent.darken(0.22f)
    val onPrimary = if (darkTheme) Color(0xFF11150A) else Color.White

    val colors = if (darkTheme) darkColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = accent.copy(alpha = 0.16f),
        secondary = IceBlue,
        tertiary = WarnYellow,
        error = ErrorRed,
        background = DarkBg,
        onBackground = DarkText,
        surface = DarkSurface,
        onSurface = DarkText,
        surfaceVariant = DarkSurfaceVariant,
        onSurfaceVariant = DarkMuted,
        outline = DarkOutline,
    ) else lightColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = accent.copy(alpha = 0.18f),
        secondary = IceBlue,
        tertiary = WarnYellow,
        error = ErrorRed,
        background = LightBg,
        onBackground = LightText,
        surface = LightSurface,
        onSurface = LightText,
        surfaceVariant = LightSurfaceVariant,
        onSurfaceVariant = LightMuted,
        outline = LightOutline,
    )

    CompositionLocalProvider(
        LocalAccent provides if (darkTheme) accent else primary,
        LocalIndication provides NoIndication,
        LocalMaterialEnabled provides materialEnabled,
    ) {
        MaterialTheme(
            colorScheme = colors,
            shapes = OctoJetShapes,
            typography = OctoJetTypography,
            content = content,
        )
    }
}
