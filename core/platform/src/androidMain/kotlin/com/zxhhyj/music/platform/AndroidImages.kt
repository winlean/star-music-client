package com.zxhhyj.music.platform

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream
import java.io.File

actual fun platformReadFileBytes(path: String): ByteArray? =
    runCatching { File(path).readBytes() }.getOrNull()

actual fun decodeImageBitmap(bytes: ByteArray): ImageBitmap? = runCatching {
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
}.getOrNull()

actual fun encodeImageBitmapToJpeg(image: ImageBitmap, quality: Int): ByteArray? = runCatching {
    ByteArrayOutputStream().use { output ->
        val compressed = image.asAndroidBitmap().compress(
            Bitmap.CompressFormat.JPEG,
            quality.coerceIn(0, 100),
            output
        )
        if (compressed) output.toByteArray() else null
    }
}.getOrNull()
