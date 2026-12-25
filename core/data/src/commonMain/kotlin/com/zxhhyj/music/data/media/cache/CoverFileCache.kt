package com.zxhhyj.music.data.media.cache

import com.zxhhyj.music.platform.MAX_FILE_NAME_BYTES
import com.zxhhyj.music.platform.truncateUtf8Bytes
import com.zxhhyj.sae.util.StableHash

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

/**
 * 生成跨平台一致的封面缓存文件名，避免同名冲突并满足单段文件名 UTF-8 字节上限。
 * Build a deterministic cover cache file name shared across platforms.
 */
internal fun coverCacheFileName(
    fileName: String,
    sourceId: String,
    itemKey: String,
): String {
    val rawName = fileName
        .substringBeforeLast('.', fileName)
        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        .ifBlank { "cover" }
    val identity = StableHash.sha256Hex("$sourceId\u0000$itemKey")
    val suffix = "_${identity}.jpg"
    val safeName = truncateUtf8Bytes(rawName, MAX_FILE_NAME_BYTES - "v3_".length - suffix.length)
        .ifEmpty { "cover" }
    return "v3_${safeName}${suffix}"
}
