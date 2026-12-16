package com.zxhhyj.music.platform

import androidx.compose.ui.graphics.ImageBitmap

/**
 * 同步读取文件字节（封面等）；平台不支持文件系统时返回 null。
 */
expect fun platformReadFileBytes(path: String): ByteArray?

/**
 * 把编码后的图片字节解码成 Compose 位图（jpeg/png/webp）。
 */
expect fun decodeImageBitmap(bytes: ByteArray): ImageBitmap?

/**
 * 把 Compose 位图编码为 JPEG 字节（封面缓存用），不支持时返回 null。
 */
expect fun encodeImageBitmapToJpeg(image: ImageBitmap, quality: Int): ByteArray?
