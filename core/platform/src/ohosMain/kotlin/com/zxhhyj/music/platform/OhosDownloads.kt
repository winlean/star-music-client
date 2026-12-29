package com.zxhhyj.music.platform

import kotlin.random.Random
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val OHOS_DOWNLOADS_ROOT: String = "/data/storage/el2/base/files/$DOWNLOAD_CACHE_DIR_NAME"

/**
 * HarmonyOS 显式下载目录：应用内部沙箱 `/data/storage/el2/base/files/downloads-v1`。
 *
 * 与临时播放缓存（playback-v1）隔离；先写入同目录临时文件，成功校验大小后原子重命名，
 * 失败或取消只清理临时文件，不覆盖已有文件。
 * 当前 ohosArm64 klib 未暴露 `statvfs`，不做写前剩余空间预检；写入失败时按 I/O 错误清理临时文件。
 */
actual fun createDownloadTargetFactory(): DownloadTargetFactory? = OhosDownloadTargetFactory(OHOS_DOWNLOADS_ROOT)

internal class OhosDownloadTargetFactory(
    private val rootDir: String,
) : DownloadTargetFactory {
    override suspend fun open(fileName: String, expectedBytes: Long): DownloadTarget {
        val rootPath = Path(rootDir)
        SystemFileSystem.createDirectories(rootPath, mustCreate = false)
        val sanitized = fileName
            .replace(Regex("[^A-Za-z0-9._\\-\\u4e00-\\u9fa5]"), "_")
            .ifBlank { "audio" }
        val safeName = truncateUtf8Bytes(sanitized, MAX_FILE_NAME_BYTES).ifBlank { "audio" }
        val finalPath = Path(rootPath, safeName)
        val randomSuffix = Random.nextLong().toULong().toString(16).padStart(16, '0')
        val tempBase = truncateUtf8Bytes(
            safeName,
            MAX_FILE_NAME_BYTES - randomSuffix.length - 7,
        ).ifBlank { "audio" }
        val tempPath = Path(rootPath, ".$tempBase.$randomSuffix.part")
        val sink = SystemFileSystem.sink(tempPath, append = false).buffered()
        return object : DownloadTarget {
            override val location: String = finalPath.toString()
            override val sink = sink

            override suspend fun finish(success: Boolean) {
                runCatching { sink.close() }
                if (!success) {
                    runCatching { SystemFileSystem.delete(tempPath, mustExist = false) }
                    return
                }
                val metadata = SystemFileSystem.metadataOrNull(tempPath)
                    ?: throw DownloadIntegrityException("temporary file missing before commit")
                if (expectedBytes > 0L && metadata.size != expectedBytes) {
                    runCatching { SystemFileSystem.delete(tempPath, mustExist = false) }
                    throw DownloadIntegrityException(
                        "size mismatch: expected $expectedBytes, got ${metadata.size}",
                    )
                }
                try {
                    SystemFileSystem.atomicMove(tempPath, finalPath)
                } catch (error: IOException) {
                    runCatching { SystemFileSystem.delete(tempPath, mustExist = false) }
                    throw error
                }
            }
        }
    }
}

actual fun removeDownloadedFile(location: String): Boolean = runCatching {
    if (location.isBlank()) return@runCatching false
    val path = Path(location)
    if (SystemFileSystem.metadataOrNull(path)?.isRegularFile != true) return@runCatching false
    SystemFileSystem.delete(path, mustExist = false)
    SystemFileSystem.metadataOrNull(path) == null
}.getOrDefault(false)

actual fun downloadedFileExists(location: String): Boolean = runCatching {
    location.isNotBlank() && SystemFileSystem.metadataOrNull(Path(location))?.isRegularFile == true
}.getOrDefault(false)

actual val supportsDownloads: Boolean = true

actual val supportsExternalExport: Boolean = true

private val exportJson = Json { ignoreUnknownKeys = true; encodeDefaults = false }

@Serializable
private data class OhosExportRequest(
    val op: String,
    val sourcePath: String,
    val fileName: String,
)

@Serializable
private data class OhosExportReply(
    val status: String,
    val path: String? = null,
    val message: String? = null,
)

actual suspend fun exportDownloadedFile(
    sourceLocation: String,
    suggestedFileName: String,
): ExportFileResult {
    if (!downloadedFileExists(sourceLocation)) {
        return ExportFileResult.Failed("Source file missing")
    }
    val raw = OhosMediaBridge.call(
        exportJson.encodeToString(
            OhosExportRequest(
                op = "export",
                sourcePath = sourceLocation,
                fileName = suggestedFileName.ifBlank { "audio" },
            ),
        ),
        timeoutMs = 30 * 60_000L,
    ) ?: return ExportFileResult.Unsupported
    val reply = runCatching { exportJson.decodeFromString<OhosExportReply>(raw) }.getOrNull()
        ?: return ExportFileResult.Failed("Invalid export reply")
    return when (reply.status) {
        "saved" -> ExportFileResult.Saved(reply.path?.takeIf { it.isNotBlank() } ?: suggestedFileName)
        "cancelled" -> ExportFileResult.Cancelled
        "unsupported" -> ExportFileResult.Unsupported
        else -> ExportFileResult.Failed(reply.message)
    }
}
