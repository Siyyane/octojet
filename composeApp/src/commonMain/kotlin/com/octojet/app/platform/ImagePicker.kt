package com.octojet.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

/** 从系统相册/文件选择器挑一张图，返回复制到应用目录后的本地路径 */
@Composable
expect fun rememberImagePicker(onResult: (String?) -> Unit): () -> Unit

/** 按本地路径解码图片 */
expect fun loadImageBitmap(path: String): ImageBitmap?

/** 按最大边长降采样解码（背景图专用，避免大图拖慢主线程） */
expect fun loadImageBitmapScaled(path: String, maxSize: Int): ImageBitmap?
