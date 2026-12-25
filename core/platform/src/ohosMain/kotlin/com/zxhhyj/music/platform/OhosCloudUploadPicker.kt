package com.zxhhyj.music.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.RawSource
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/** HarmonyOS 云盘上传单选文件句柄；通过打开 `/proc/self/fd/<fd>` 流式读取，不将整首音频载入内存。 */
interface OhosUploadFileHandle : AutoCloseable {
    val fileName: String
    val sizeBytes: Long
    suspend fun read(buffer: ByteArray): Int
    override fun close()
}

sealed interface OhosUploadPickResult {
    data class Selected(val file: OhosUploadFileHandle) : OhosUploadPickResult
    data object Cancelled : OhosUploadPickResult
    data class Failure(val message: String? = null) : OhosUploadPickResult
}

object OhosCloudUploadPicker {
    suspend fun pickSingleAudio(suffixes: List<String>): OhosUploadPickResult {
        val reply = OhosLocalMedia.pickSingleAudioForUpload(suffixes)
            ?: return OhosUploadPickResult.Failure("Document picker is unavailable")
        return when {
            OhosLocalMedia.isCancelled(reply) -> OhosUploadPickResult.Cancelled
            OhosLocalMedia.isSelected(reply) && reply.paths.isNotEmpty() -> {
                val uri = reply.paths.first()
                openHandle(uri)
            }
            else -> OhosUploadPickResult.Failure(reply.message)
        }
    }

    private suspend fun openHandle(uri: String): OhosUploadPickResult {
        val entry = OhosLocalMedia.expand(listOf(uri)).entries.firstOrNull()
        val fdPath = OhosLocalMedia.openPath(uri)
            ?: return OhosUploadPickResult.Failure("Unable to open selected file")
        val path = Path(fdPath)
        val rawSource: RawSource = try {
            // 立即打开内核 fd，避免 30s 租约到期后读流中断。
            SystemFileSystem.source(path)
        } catch (error: Exception) {
            return OhosUploadPickResult.Failure(error.message)
        }
        val size = entry?.sizeBytes?.takeIf { it > 0L }
            ?: runCatching { SystemFileSystem.metadataOrNull(path)?.size ?: 0L }.getOrDefault(0L)
        val name = entry?.name?.takeIf { it.isNotBlank() }
            ?: uri.substringBefore('?').substringAfterLast('/')
        return OhosUploadPickResult.Selected(OhosRawSourceUploadHandle(name, size, rawSource))
    }
}

private class OhosRawSourceUploadHandle(
    override val fileName: String,
    override val sizeBytes: Long,
    private val source: RawSource,
) : OhosUploadFileHandle {
    private val staging = kotlinx.io.Buffer()

    override suspend fun read(buffer: ByteArray): Int = withContext(Dispatchers.Default) {
        if (staging.size == 0L) {
            val loaded = source.readAtMostTo(staging, buffer.size.toLong())
            if (loaded <= 0L) return@withContext -1
        }
        val available = minOf(staging.size, buffer.size.toLong()).toInt()
        staging.readAtMostTo(buffer, 0, available)
    }

    override fun close() {
        runCatching { staging.clear() }
        runCatching { source.close() }
    }
}
