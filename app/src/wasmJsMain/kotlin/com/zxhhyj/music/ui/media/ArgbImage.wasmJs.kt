package com.zxhhyj.music.ui.media

import androidx.compose.ui.graphics.ImageBitmap

/** 浏览器端暂不支持从 ARGB 像素直接构建 ImageBitmap（需要 Canvas 中转）。 */
internal actual fun imageBitmapFromArgb(width: Int, height: Int, pixels: IntArray): ImageBitmap? = null
