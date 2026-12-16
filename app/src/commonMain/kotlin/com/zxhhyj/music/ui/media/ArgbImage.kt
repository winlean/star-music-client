package com.zxhhyj.music.ui.media

import androidx.compose.ui.graphics.ImageBitmap

/** 用 ARGB 像素创建 ImageBitmap；平台不支持时返回 null。 / Build an ImageBitmap from ARGB pixels; null when unsupported. */
internal expect fun imageBitmapFromArgb(width: Int, height: Int, pixels: IntArray): ImageBitmap?
