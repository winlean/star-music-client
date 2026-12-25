package com.zxhhyj.music.ui.media

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import coil3.Image
import coil3.toBitmap

/** 使用 Skia 把 Coil Image 转为 Compose ImageBitmap，打通动态封面模糊与 KenBurns 裁切。 */
internal actual fun coilImageToImageBitmap(image: Image): ImageBitmap? =
    runCatching { image.toBitmap().asComposeImageBitmap() }.getOrNull()
