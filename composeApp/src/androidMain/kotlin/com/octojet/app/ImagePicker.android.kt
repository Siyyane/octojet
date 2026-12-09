package com.octojet.app.platform

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import java.io.File
import kotlinx.coroutines.launch

@Composable
actual fun rememberImagePicker(onResult: (String?) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) {
            onResult(null)
        } else {
            // 大图拷贝放到后台线程，回调再切回主线程
            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val path = runCatching {
                    val f = File(ctx.filesDir, "bg_image.dat")
                    ctx.contentResolver.openInputStream(uri)?.use { input ->
                        f.outputStream().use { out -> input.copyTo(out, DEFAULT_BUFFER_SIZE * 8) }
                    }
                    f.absolutePath
                }.getOrNull()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { onResult(path) }
            }
        }
    }
    return { runCatching { launcher.launch("image/*") } }
}

actual fun loadImageBitmap(path: String): ImageBitmap? = runCatching {
    BitmapFactory.decodeFile(path)?.asImageBitmap()
}.getOrNull()

actual fun loadImageBitmapScaled(path: String, maxSize: Int): ImageBitmap? = runCatching {
    // 先只读尺寸，再按 inSampleSize 降采样解码，避免整图进内存
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    while (longest / sample > maxSize.coerceAtLeast(1)) sample *= 2
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
    }
    BitmapFactory.decodeFile(path, opts)?.asImageBitmap()
}.getOrNull()
