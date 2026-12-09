package com.octojet.app.ui.widgets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.octojet.app.ui.theme.AccentPalette
import com.octojet.app.ui.theme.parseHex
import kotlin.math.abs
import kotlin.math.min

/** 色相 + 鲜艳度生成颜色 */
fun hueSatToHex(hue: Float, sat: Float, value: Float = 1f): String {
    val c = hsToColor(hue, sat, value)
    val r = (c.red * 255).toInt().coerceIn(0, 255)
    val g = (c.green * 255).toInt().coerceIn(0, 255)
    val b = (c.blue * 255).toInt().coerceIn(0, 255)
    return "#%02x%02x%02x".format(r, g, b)
}

/** 从颜色反推色相与鲜艳度 */
fun colorToHueSat(c: Color): Pair<Float, Float> {
    val max = maxOf(c.red, c.green, c.blue)
    val min = minOf(c.red, c.green, c.blue)
    val d = max - min
    val hue = when {
        d == 0f -> 0f
        max == c.red -> 60f * (((c.green - c.blue) / d) % 6f)
        max == c.green -> 60f * (((c.blue - c.red) / d) + 2f)
        else -> 60f * (((c.red - c.green) / d) + 4f)
    }
    val h = ((hue % 360f) + 360f) % 360f
    val sat = if (max == 0f) 0f else d / max
    return h to sat
}

fun hsToColor(hue: Float, sat: Float, value: Float = 1f): Color {
    val h = ((hue % 360f) + 360f) % 360f
    val s = sat.coerceIn(0f, 1f)
    val v = value.coerceIn(0f, 1f)
    val c = v * s
    val x = c * (1 - abs((h / 60f) % 2 - 1))
    val m = v - c
    val (r1, g1, b1) = when {
        h < 60 -> Triple(c, x, 0f)
        h < 120 -> Triple(x, c, 0f)
        h < 180 -> Triple(0f, c, x)
        h < 240 -> Triple(0f, x, c)
        h < 300 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(r1 + m, g1 + m, b1 + m)
}

/** 风格化预设 + 色相/鲜艳度滑杆的自定义取色器 */
@Composable
fun ColorPickerPanel(
    palette: List<Pair<String, String>>,
    selectedHex: String,
    accent: Color,
    onColorChange: (String) -> Unit,
) {
    // 滑杆自己持有状态，只有「外部改色」时才同步，避免互相重置
    var hue by remember { mutableStateOf(0f) }
    var sat by remember { mutableStateOf(1f) }
    var lastEmitted by remember { mutableStateOf("") }

    LaunchedEffect(selectedHex) {
        if (!selectedHex.equals(lastEmitted, ignoreCase = true)) {
            val (h, sv) = colorToHueSat(parseHex(selectedHex))
            hue = h
            sat = sv
        }
    }

    fun emit(h: Float, s: Float) {
        val hex = hueSatToHex(h, s)
        lastEmitted = hex
        onColorChange(hex)
    }

    Column(Modifier.fillMaxWidth()) {
        // 预设色
        palette.chunked(8).forEach { row ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                row.forEach { (_, hex) ->
                    val c = parseHex(hex)
                    val selected = selectedHex.equals(hex, ignoreCase = true)
                    Box(
                        Modifier
                            .size(36.dp)
                            .background(c, CircleShape)
                            .then(
                                if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                else Modifier.border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), CircleShape),
                            )
                            .clickable { onColorChange(hex) },
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("自定义", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(16.dp).background(hsToColor(hue, sat), CircleShape))
            Spacer(Modifier.width(6.dp))
            Text(
                hueSatToHex(hue, sat).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))

        // 色相
        GradientSlider(
            value = (hue / 360f).coerceIn(0f, 1f),
            brush = Brush.horizontalGradient((0..12).map { i -> hsToColor(i * 30f, 0.95f) }),
        ) { v ->
            hue = v * 360f
            emit(hue, sat)
        }
        Spacer(Modifier.height(10.dp))
        // 鲜艳度
        GradientSlider(
            value = sat.coerceIn(0f, 1f),
            brush = Brush.horizontalGradient(
                listOf(hsToColor(hue, 0.05f), hsToColor(hue, 0.5f), hsToColor(hue, 1f)),
            ),
        ) { v ->
            sat = v
            emit(hue, sat)
        }
    }
}

@Composable
private fun GradientSlider(
    value: Float,
    brush: Brush,
    onValue: (Float) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onValue((offset.x / size.width.toFloat()).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {},
                ) { change, _ ->
                    onValue((change.position.x / size.width.toFloat()).coerceIn(0f, 1f))
                }
            },
    ) {
        Canvas(Modifier.fillMaxWidth().height(12.dp).padding(vertical = 0.dp).align(Alignment.CenterStart)) {
            drawRoundRect(
                brush = brush,
                topLeft = Offset(0f, 0f),
                size = Size(size.width, size.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
            )
        }
        val x = (value.coerceIn(0f, 1f))
        Canvas(Modifier.fillMaxWidth().height(30.dp)) {
            val cx = size.width * x
            drawCircle(Color.White, radius = 9.dp.toPx(), center = Offset(cx, size.height / 2))
            drawCircle(Color.Black.copy(alpha = 0.25f), radius = 9.dp.toPx(), center = Offset(cx, size.height / 2), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
        }
    }
}
