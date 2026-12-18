package com.zxhhyj.music.ui.media

import androidx.compose.ui.graphics.ImageBitmap
import coil3.Image

/** 平台把 Coil 已解码封面转成 Compose 位图；不允许转换的平台返回 null。 */
internal expect fun coilImageToImageBitmap(image: Image): ImageBitmap?
