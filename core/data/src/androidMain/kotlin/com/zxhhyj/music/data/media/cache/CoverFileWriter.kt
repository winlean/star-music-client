package com.zxhhyj.music.data.media.cache

import com.zxhhyj.music.platform.MAX_FILE_NAME_BYTES
import com.zxhhyj.music.platform.coverFilesDirPath
import com.zxhhyj.music.platform.truncateUtf8Bytes
import com.zxhhyj.sae.util.StableHash
import java.io.File

actual fun cacheCoverBytes(
    bytes: ByteArray,
    fileName: String,
    sourceId: String,
    itemKey: String,
): String? {
    val directory = File(coverFilesDirPath)
    if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) return null
    val rawName = fileName
        .substringBeforeLast('.', fileName)
        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        .ifBlank { "cover" }
    val identity = StableHash.sha256Hex("$sourceId\u0000$itemKey")
    val suffix = "_${identity}.jpg"
    val safeName = truncateUtf8Bytes(rawName, MAX_FILE_NAME_BYTES - "v3_".length - suffix.length)
        .ifEmpty { "cover" }
    val target = File(
        directory,
        "v3_${safeName}${suffix}"
    )
    return runCatching {
        if (!target.isFile || target.length() == 0L) target.writeBytes(bytes)
        target.absolutePath
    }.getOrNull()
}
