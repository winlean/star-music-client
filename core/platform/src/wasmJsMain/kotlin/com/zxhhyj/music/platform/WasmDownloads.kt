package com.zxhhyj.music.platform

/** 浏览器没有可直接写入的用户目录；保存动作应走浏览器自身的下载，而不是伪装成文件写入。 */
actual fun createDownloadTargetFactory(): DownloadTargetFactory? = null


actual fun removeDownloadedFile(location: String): Boolean = false


actual fun downloadedFileExists(location: String): Boolean = false

actual val supportsDownloads: Boolean = false

actual val supportsExternalExport: Boolean = false

actual suspend fun exportDownloadedFile(
    sourceLocation: String,
    suggestedFileName: String,
): ExportFileResult = ExportFileResult.Unsupported
