package com.zxhhyj.music.ui.media

import androidx.compose.ui.graphics.ImageBitmap
import coil3.Image

/** 浏览器端沿用 AsyncImage 降级，不迁移像素级后处理。 */
internal actual fun coilImageToImageBitmap(image: Image): ImageBitmap? = null
