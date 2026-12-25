package com.zxhhyj.music.data.media.cache

import com.zxhhyj.music.platform.coverFilesDirPath
import kotlin.random.Random
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

actual fun cacheCoverBytes(
    bytes: ByteArray,
    fileName: String,
    sourceId: String,
    itemKey: String,
): String? {
    if (bytes.isEmpty() || coverFilesDirPath.isBlank()) return null
    val directory = Path(coverFilesDirPath)
    return runCatching {
        SystemFileSystem.createDirectories(directory, mustCreate = false)
        if (SystemFileSystem.metadataOrNull(directory)?.isDirectory != true) return@runCatching null
        val target = Path(directory, coverCacheFileName(fileName, sourceId, itemKey))
        val existing = SystemFileSystem.metadataOrNull(target)
        if (existing?.isRegularFile != true || existing.size == 0L) {
            val randomSuffix = Random.nextLong().toULong().toString(16).padStart(16, '0')
            val temp = Path(directory, ".cover-$randomSuffix.tmp")
            try {
                SystemFileSystem.sink(temp, append = false).buffered().use { sink -> sink.write(bytes) }
                SystemFileSystem.atomicMove(temp, target)
            } catch (error: Throwable) {
                runCatching { SystemFileSystem.delete(temp, mustExist = false) }
                throw error
            }
        }
        target.toString()
    }.getOrNull()
}
