package com.zxhhyj.music.data.media.cache

import com.zxhhyj.music.platform.coverFilesDirPath
import java.io.File

actual fun cacheCoverBytes(
    bytes: ByteArray,
    fileName: String,
    sourceId: String,
    itemKey: String,
): String? {
    if (bytes.isEmpty() || coverFilesDirPath.isBlank()) return null
    val directory = File(coverFilesDirPath)
    if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) return null
    val target = File(directory, coverCacheFileName(fileName, sourceId, itemKey))
    return runCatching {
        if (!target.isFile || target.length() == 0L) target.writeBytes(bytes)
        target.absolutePath
    }.getOrNull()
}
