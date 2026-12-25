package com.zxhhyj.music.platform

import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.io.buffered
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.Path

/**
 * Android 的显式下载目录：应用外部私有目录下的 `downloads/`。
 *
 * 先写入同目录的独立临时文件，成功时校验大小后原子移动到最终位置；
 * 失败/取消只删除临时文件，不触碰任何已有最终文件。
 */
actual fun createDownloadTargetFactory(): DownloadTargetFactory? = FileDownloadTargetFactory {
    AndroidPlatform.application.getExternalFilesDir(DOWNLOAD_CACHE_DIR_NAME)
        ?: File(AndroidPlatform.application.filesDir, DOWNLOAD_CACHE_DIR_NAME)
}

internal class FileDownloadTargetFactory(
    private val rootProvider: () -> File,
) : DownloadTargetFactory {
    override suspend fun open(fileName: String, expectedBytes: Long): DownloadTarget {
        val root = rootProvider()
        root.mkdirs()
        val usable = root.usableSpace
        if (expectedBytes > 0 && usable in 1 until expectedBytes) {
            throw InsufficientSpaceException("not enough space: need $expectedBytes, usable $usable")
        }
        val sanitized = fileName
            .replace(Regex("[^A-Za-z0-9._\\-\\u4e00-\\u9fa5]"), "_")
            .ifBlank { "audio" }
        val safeName = truncateUtf8Bytes(sanitized, MAX_FILE_NAME_BYTES).ifBlank { "audio" }
        val finalFile = File(root, safeName)
        val randomSuffix = UUID.randomUUID().toString()
        val tempName = truncateUtf8Bytes(
            safeName,
            MAX_FILE_NAME_BYTES - randomSuffix.length - 7,
        ).ifBlank { "audio" }
        val tempFile = File(root, ".$tempName.$randomSuffix.part")
        val tempPath = Path(tempFile.absolutePath)
        val sink = SystemFileSystem.sink(tempPath, false).buffered()
        return object : DownloadTarget {
            override val location: String = finalFile.absolutePath
            override val sink = sink

            override suspend fun finish(success: Boolean) {
                runCatching { sink.close() }
                if (!success) {
                    runCatching { SystemFileSystem.delete(tempPath, mustExist = false) }
                    return
                }
                val actual = tempFile.length()
                if (expectedBytes > 0 && actual != expectedBytes) {
                    runCatching { SystemFileSystem.delete(tempPath, mustExist = false) }
                    throw DownloadIntegrityException(
                        "size mismatch: expected $expectedBytes, got $actual",
                    )
                }
                if (!tempFile.exists()) {
                    throw DownloadIntegrityException("temporary file missing before commit")
                }
                try {
                    Files.move(
                        tempFile.toPath(),
                        finalFile.toPath(),
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(tempFile.toPath(), finalFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
                } catch (error: IOException) {
                    runCatching { tempFile.delete() }
                    throw error
                }
            }
        }
    }
}


actual fun removeDownloadedFile(location: String): Boolean =
    runCatching { File(location).delete() }.getOrDefault(false)


actual fun downloadedFileExists(location: String): Boolean =
    runCatching { location.isNotBlank() && java.io.File(location).isFile }.getOrDefault(false)

actual val supportsDownloads: Boolean = true

actual val supportsExternalExport: Boolean = true

actual suspend fun exportDownloadedFile(
    sourceLocation: String,
    suggestedFileName: String,
): ExportFileResult {
    val source = File(sourceLocation)
    if (!source.isFile) return ExportFileResult.Failed("Source file missing")
    if (!AndroidDocumentExporter.hasLauncher()) return ExportFileResult.Unsupported
    val targetUri = try {
        when (val pick = AndroidDocumentExporter.pickDestination(suggestedFileName)) {
            is AndroidDocumentExporter.PickDestinationResult.Selected -> pick.uri
            AndroidDocumentExporter.PickDestinationResult.Cancelled -> return ExportFileResult.Cancelled
            AndroidDocumentExporter.PickDestinationResult.Unsupported -> return ExportFileResult.Unsupported
            AndroidDocumentExporter.PickDestinationResult.Busy -> return ExportFileResult.Failed("Export already in progress")
        }
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        return ExportFileResult.Failed(error.message)
    }

    return try {
        val displayName = AndroidDocumentExporter.copyToUri(source, targetUri)
        ExportFileResult.Saved(displayName?.takeIf { it.isNotBlank() } ?: suggestedFileName)
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        ExportFileResult.Failed(error.message)
    }
}
