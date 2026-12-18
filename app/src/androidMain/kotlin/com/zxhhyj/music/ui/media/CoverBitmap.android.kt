package com.zxhhyj.music.ui.media

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil3.Image
import coil3.toBitmap

internal actual fun coilImageToImageBitmap(image: Image): ImageBitmap? =
    runCatching { image.toBitmap().asImageBitmap() }.getOrNull()
