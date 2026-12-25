package com.zxhhyj.music.platform

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import java.io.InputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Android 云盘上传单选文件句柄；通过 `ContentResolver.openInputStream` 流式读取。 */
interface AndroidUploadFileHandle : AutoCloseable {
    val fileName: String
    val sizeBytes: Long
    suspend fun read(buffer: ByteArray): Int
    override fun close()
}

sealed interface AndroidUploadPickResult {
    data class Selected(val file: AndroidUploadFileHandle) : AndroidUploadPickResult
    data object Cancelled : AndroidUploadPickResult
    data class Failure(val message: String? = null) : AndroidUploadPickResult
}

internal sealed interface AndroidPathPickResult {
    data class Selected(val uris: List<Uri>) : AndroidPathPickResult
    data object Cancelled : AndroidPathPickResult
    data object Unsupported : AndroidPathPickResult
    data object Busy : AndroidPathPickResult
}

/**
 * 宿主 Activity 的 SAF 文档/目录选择桥接（与 [AndroidDocumentExporter] 对齐）。
 * 使用固定 registry key 并在配置变更期间保留挂起请求，避免旋转屏幕误报取消。
 */
object AndroidDocumentPicker {
    private const val PICK_FILES_KEY = "star_music_pick_audio_files"
    private const val PICK_DIRECTORY_KEY = "star_music_pick_audio_directory"
    private const val PICK_CLOUD_UPLOAD_KEY = "star_music_pick_cloud_upload"

    // 本地导入须与 PlaybackFormats 对齐（不含 video/mp4）；云盘上传单独保留 video/mp4。
    private val LOCAL_AUDIO_MIME_TYPES = arrayOf("audio/*", "application/ogg")
    private val CLOUD_UPLOAD_MIME_TYPES = arrayOf("audio/*", "video/mp4")

    private var owner: ComponentActivity? = null
    private var filesLauncher: ActivityResultLauncher<Array<String>>? = null
    private var dirLauncher: ActivityResultLauncher<Uri?>? = null
    private var uploadLauncher: ActivityResultLauncher<Array<String>>? = null

    private var pendingFiles: CompletableDeferred<List<Uri>>? = null
    private var pendingDir: CompletableDeferred<Uri?>? = null
    private var pendingUpload: CompletableDeferred<Uri?>? = null

    fun register(activity: ComponentActivity) {
        owner = activity
        filesLauncher = activity.activityResultRegistry.register(
            PICK_FILES_KEY,
            activity,
            ActivityResultContracts.OpenMultipleDocuments(),
        ) { uris ->
            val current = pendingFiles
            pendingFiles = null
            current?.complete(uris)
        }
        dirLauncher = activity.activityResultRegistry.register(
            PICK_DIRECTORY_KEY,
            activity,
            ActivityResultContracts.OpenDocumentTree(),
        ) { uri ->
            val current = pendingDir
            pendingDir = null
            current?.complete(uri)
        }
        uploadLauncher = activity.activityResultRegistry.register(
            PICK_CLOUD_UPLOAD_KEY,
            activity,
            ActivityResultContracts.OpenDocument(),
        ) { uri ->
            val current = pendingUpload
            pendingUpload = null
            current?.complete(uri)
        }
    }

    fun unregister(activity: ComponentActivity) {
        if (owner !== activity) return
        owner = null
        filesLauncher = null
        dirLauncher = null
        uploadLauncher = null
        if (!activity.isChangingConfigurations) {
            pendingFiles?.complete(emptyList())
            pendingFiles = null
            pendingDir?.complete(null)
            pendingDir = null
            pendingUpload?.complete(null)
            pendingUpload = null
        }
    }

    internal suspend fun pickAudioFiles(): AndroidPathPickResult = withContext(Dispatchers.Main.immediate) {
        val launcher = filesLauncher ?: return@withContext AndroidPathPickResult.Unsupported
        if (pendingFiles != null) return@withContext AndroidPathPickResult.Busy
        val deferred = CompletableDeferred<List<Uri>>()
        pendingFiles = deferred
        try {
            launcher.launch(LOCAL_AUDIO_MIME_TYPES)
        } catch (error: Throwable) {
            pendingFiles = null
            throw error
        }
        val selected = try {
            deferred.await()
        } finally {
            if (pendingFiles === deferred) pendingFiles = null
        }
        if (selected.isEmpty()) {
            AndroidPathPickResult.Cancelled
        } else {
            selected.forEach(::persistReadGrantQuietly)
            AndroidPathPickResult.Selected(selected)
        }
    }

    internal suspend fun pickDirectory(): AndroidPathPickResult = withContext(Dispatchers.Main.immediate) {
        val launcher = dirLauncher ?: return@withContext AndroidPathPickResult.Unsupported
        if (pendingDir != null) return@withContext AndroidPathPickResult.Busy
        val deferred = CompletableDeferred<Uri?>()
        pendingDir = deferred
        try {
            launcher.launch(null)
        } catch (error: Throwable) {
            pendingDir = null
            throw error
        }
        val selected = try {
            deferred.await()
        } finally {
            if (pendingDir === deferred) pendingDir = null
        }
        if (selected == null) {
            AndroidPathPickResult.Cancelled
        } else {
            persistReadGrantQuietly(selected)
            AndroidPathPickResult.Selected(listOf(selected))
        }
    }

    /** 云盘上传专用：单选音频文件且不持久化目录授权。 */
    suspend fun pickSingleAudioForUpload(): AndroidUploadPickResult {
        val selected = withContext(Dispatchers.Main.immediate) {
            val launcher = uploadLauncher ?: return@withContext null to "Document picker is unavailable"
            if (pendingUpload != null) return@withContext null to "Another picker request is active"
            val deferred = CompletableDeferred<Uri?>()
            pendingUpload = deferred
            try {
                launcher.launch(CLOUD_UPLOAD_MIME_TYPES)
            } catch (error: Throwable) {
                pendingUpload = null
                return@withContext null to (error.message ?: "Unable to open document picker")
            }
            val uri = try {
                deferred.await()
            } finally {
                if (pendingUpload === deferred) pendingUpload = null
            }
            uri to null
        }
        val error = selected.second
        if (error != null) return AndroidUploadPickResult.Failure(error)
        val uri = selected.first ?: return AndroidUploadPickResult.Cancelled
        return withContext(Dispatchers.IO) {
            openUploadHandle(uri)
        }
    }

    private fun openUploadHandle(uri: Uri): AndroidUploadPickResult {
        val resolver = AndroidPlatform.application.contentResolver
        var displayName: String? = null
        var size = -1L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                    displayName = cursor.getString(nameIndex)?.takeIf { it.isNotBlank() }
                }
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    size = cursor.getLong(sizeIndex)
                }
            }
        }
        if (size <= 0L) {
            size = runCatching {
                resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
            }.getOrDefault(-1L)
        }
        val stream = try {
            resolver.openInputStream(uri)
                ?: return AndroidUploadPickResult.Failure("Unable to open selected file")
        } catch (error: Exception) {
            return AndroidUploadPickResult.Failure(error.message)
        }
        val name = displayName ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        return AndroidUploadPickResult.Selected(AndroidStreamUploadHandle(name, size.coerceAtLeast(0L), stream))
    }

    private fun persistReadGrantQuietly(uri: Uri) {
        if (!uri.scheme.equals("content", ignoreCase = true)) return
        runCatching {
            AndroidPlatform.application.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }
}

private class AndroidStreamUploadHandle(
    override val fileName: String,
    override val sizeBytes: Long,
    private val stream: InputStream,
) : AndroidUploadFileHandle {
    override suspend fun read(buffer: ByteArray): Int = withContext(Dispatchers.IO) {
        stream.read(buffer)
    }

    override fun close() {
        runCatching { stream.close() }
    }
}
