package com.zxhhyj.music.ui.media

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

internal actual fun imageBitmapFromArgb(width: Int, height: Int, pixels: IntArray): ImageBitmap? =
    runCatching {
        val bytes = ByteArray(width * height * 4)
        for (index in pixels.indices) {
            val pixel = pixels[index]
            bytes[index * 4] = (pixel and 0xFF).toByte()
            bytes[index * 4 + 1] = (pixel ushr 8 and 0xFF).toByte()
            bytes[index * 4 + 2] = (pixel ushr 16 and 0xFF).toByte()
            bytes[index * 4 + 3] = (pixel ushr 24 and 0xFF).toByte()
        }
        Image.makeRaster(
            ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL),
            bytes,
            width * 4,
        ).toComposeImageBitmap()
    }.getOrNull()
