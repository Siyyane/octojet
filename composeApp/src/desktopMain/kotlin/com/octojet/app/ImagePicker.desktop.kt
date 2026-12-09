package com.octojet.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

@Composable
actual fun rememberImagePicker(onResult: (String?) -> Unit): () -> Unit = remember(onResult) {
    {
        val chooser = JFileChooser().apply {
            fileFilter = FileNameExtensionFilter("图片", "png", "jpg", "jpeg", "webp", "bmp")
        }
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
            onResult(chooser.selectedFile?.absolutePath)
        } else {
            onResult(null)
        }
    }
}

actual fun loadImageBitmap(path: String): ImageBitmap? = runCatching {
    val bytes = File(path).readBytes()
    Image.makeFromEncoded(bytes).toComposeImageBitmap()
}.getOrNull()

actual fun loadImageBitmapScaled(path: String, maxSize: Int): ImageBitmap? = loadImageBitmap(path)
