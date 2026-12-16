package com.zxhhyj.music.data.media.cache

/**
 * 平台封面落盘；不支持的平台返回 null。
 *
 * 封面缓存服务于列表与播放页的图片加载（Coil），不属于播放后端，所以这个契约留在 `:core`
 * 的 commonMain，各平台 actual 在各自的 `CoverFileWriter.kt`。
 * Persist cover bytes; unsupported platforms return null. Cover caching serves list and player-page
 * image loading (Coil) rather than the playback backend, so the contract stays in `:core`'s commonMain
 * and each platform implements it in its own `CoverFileWriter.kt`.
 */
expect fun cacheCoverBytes(
    bytes: ByteArray,
    fileName: String,
    sourceId: String,
    itemKey: String,
): String?
