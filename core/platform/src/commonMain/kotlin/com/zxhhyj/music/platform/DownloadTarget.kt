package com.zxhhyj.music.platform

import kotlinx.io.Sink

/**
 * 显式下载的落盘目标。
 *
 * 与播放缓存分开：缓存是可随时清理的临时副本，下载是用户主动保存、带独立目录与状态的副本。
 * The destination of an explicit download. Unlike the playback cache (a temporary copy that can be
 * cleared at any time), this is a user-requested copy with its own directory and state.
 */
interface DownloadTarget {
    /** 用户可见的位置（绝对路径或平台等价描述）。 */
    val location: String

    /** 传输层写入字节的 sink；调用方负责 close。 */
    val sink: Sink

    /**
     * 成功时校验并原子提交临时文件到最终位置；失败时只清理临时文件，
     * 不触碰任何已存在的最终文件。校验失败应抛 [DownloadIntegrityException]。
     */
    suspend fun finish(success: Boolean)
}

/** 临时文件完整性校验失败（例如落盘字节数与预期不符）。 */
class DownloadIntegrityException(message: String) : Exception(message)

/** 设备空间不足；由目标实现抛出，下载服务翻译成稳定错误码。 */
class InsufficientSpaceException(message: String) : Exception(message)

fun interface DownloadTargetFactory {
    /**
     * 打开一个下载目标；平台不支持用户目录写入时返回 null。
     * 返回前应确认剩余空间，不够就抛 [InsufficientSpaceException]。
     */
    suspend fun open(fileName: String, expectedBytes: Long): DownloadTarget?
}

/** 平台提供「保存到用户目录」的能力；不支持的平台返回 null 工厂。 */
expect fun createDownloadTargetFactory(): DownloadTargetFactory?

/** 单段文件名（不含目录）在常见文件系统上的 UTF-8 字节上限。 */
const val MAX_FILE_NAME_BYTES: Int = 255

/**
 * 按 UTF-8 字节数截断文件名片段，不切断代理对。
 * Truncate a file-name fragment by UTF-8 byte length without splitting surrogate pairs.
 */
fun truncateUtf8Bytes(value: String, maxBytes: Int): String {
    if (maxBytes <= 0) return ""
    if (value.encodeToByteArray().size <= maxBytes) return value
    val result = StringBuilder()
    var used = 0
    var index = 0
    while (index < value.length) {
        val high = value[index]
        val low = value.getOrNull(index + 1)
        val chars = if (high.isHighSurrogate() && low != null && low.isLowSurrogate()) 2 else 1
        val piece = value.substring(index, index + chars)
        val bytes = piece.encodeToByteArray().size
        if (used + bytes > maxBytes) break
        result.append(piece)
        used += bytes
        index += chars
    }
    return result.toString()
}


/** 删除一个已下载文件；不支持的平台返回 false，由界面给出提示。 / Remove a downloaded file; platforms without user-directory access return false. */
expect fun removeDownloadedFile(location: String): Boolean


/** 主动下载的本地文件是否仍存在。 / Whether an explicitly downloaded local file still exists. */
expect fun downloadedFileExists(location: String): Boolean
