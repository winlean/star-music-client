package com.zxhhyj.music.data.media.cache

/**
 * 浏览器端不落盘封面：没有可写入的缓存目录，返回 null 让调用方退回内存缓存。
 */
actual fun cacheCoverBytes(
    bytes: ByteArray,
    fileName: String,
    sourceId: String,
    itemKey: String,
): String? = null
