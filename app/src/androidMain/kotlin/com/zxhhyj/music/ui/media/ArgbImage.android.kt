package com.zxhhyj.music.ui.media

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

internal actual fun imageBitmapFromArgb(width: Int, height: Int, pixels: IntArray): ImageBitmap? =
    runCatching {
        Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
    }.getOrNull()
