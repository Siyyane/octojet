package com.octojet.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap

/**
 * 后台解码背景图。
 * 解码放在 Default 线程并按 [maxSize] 降采样，避免大图在组合阶段同步解码造成的卡顿。
 */
@Composable
fun rememberBackgroundBitmap(path: String?, maxSize: Int = 1440): State<ImageBitmap?> =
    produceState<ImageBitmap?>(initialValue = null, path, maxSize) {
        value = if (path == null) {
            null
        } else {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                runCatching { loadImageBitmapScaled(path, maxSize) }.getOrNull()
            }
        }
    }
