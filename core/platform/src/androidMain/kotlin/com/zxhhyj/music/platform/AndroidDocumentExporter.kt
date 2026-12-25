package com.zxhhyj.music.platform

import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import java.io.FileInputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * 宿主 Activity 的文档保存（SAF `ACTION_CREATE_DOCUMENT`）桥接。
 *
 * 在 `MainActivity.onCreate` 中注册、在 `onDestroy` 中注销，供 `exportDownloadedFile` 挂起等待用户选择。
 * 使用固定 registry key 并绑定 LifecycleOwner，在屏幕旋转等配置变更期间保留挂起的导出请求。
 */
object AndroidDocumentExporter {
    private const val EXPORT_REQUEST_KEY = "star_music_document_export"

    private var owner: ComponentActivity? = null
    private var launcher: ActivityResultLauncher<String>? = null
    private var pending: CompletableDeferred<Uri?>? = null

    internal sealed interface PickDestinationResult {
        data class Selected(val uri: Uri) : PickDestinationResult
        data object Cancelled : PickDestinationResult
        data object Unsupported : PickDestinationResult
        data object Busy : PickDestinationResult
    }

    fun register(activity: ComponentActivity) {
        owner = activity
        // 使用 */* 避免部分 DocumentsProvider 强行改写 .flac/.opus 等音频扩展名。
        launcher = activity.activityResultRegistry.register(
            EXPORT_REQUEST_KEY,
            activity,
            ActivityResultContracts.CreateDocument("*/*"),
        ) { uri ->
            val current = pending
            pending = null
            current?.complete(uri)
        }
    }

    fun unregister(activity: ComponentActivity) {
        if (owner !== activity) return
        owner = null
        launcher = null
        // 配置变更（如旋转屏幕）会重建 Activity 并复用同一 registry key，不可提前按取消完成请求。
        if (!activity.isChangingConfigurations) {
            val current = pending
            pending = null
            current?.complete(null)
        }
    }

    internal suspend fun pickDestination(suggestedFileName: String): PickDestinationResult =
        withContext(Dispatchers.Main.immediate) {
            val activeLauncher = launcher ?: return@withContext PickDestinationResult.Unsupported
            if (pending != null) return@withContext PickDestinationResult.Busy
            val deferred = CompletableDeferred<Uri?>()
            pending = deferred
            try {
                activeLauncher.launch(suggestedFileName.ifBlank { "audio" })
            } catch (error: Throwable) {
                pending = null
                throw error
            }
            val selected = try {
                deferred.await()
            } finally {
                if (pending === deferred) pending = null
            }
            if (selected != null) PickDestinationResult.Selected(selected) else PickDestinationResult.Cancelled
        }

    internal fun hasLauncher(): Boolean = launcher != null

    internal suspend fun copyToUri(source: File, destination: Uri): String? = withContext(Dispatchers.IO) {
        val context = AndroidPlatform.application
        val resolver = context.contentResolver
        var copied = false
        try {
            val output = resolver.openOutputStream(destination, "wt")
                ?: throw java.io.IOException("Unable to open output stream for $destination")
            output.use { out ->
                FileInputStream(source).use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
            }
            copied = true
        } finally {
            if (!copied) {
                runCatching {
                    val deleted = DocumentsContract.isDocumentUri(context, destination) &&
                        DocumentsContract.deleteDocument(resolver, destination)
                    if (!deleted) resolver.delete(destination, null, null)
                }
            }
        }
        runCatching {
            resolver.query(destination, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }
}
