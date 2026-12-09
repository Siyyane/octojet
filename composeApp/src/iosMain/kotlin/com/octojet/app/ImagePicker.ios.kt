package com.octojet.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

@Composable
actual fun rememberImagePicker(onResult: (String?) -> Unit): () -> Unit = {
    // iOS 端需在宿主工程接 UIImagePickerController，此处先返回空
    onResult(null)
}

actual fun loadImageBitmap(path: String): ImageBitmap? = null

actual fun loadImageBitmapScaled(path: String, maxSize: Int): ImageBitmap? = null
