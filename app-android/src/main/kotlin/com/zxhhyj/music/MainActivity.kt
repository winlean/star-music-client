package com.zxhhyj.music

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import com.zxhhyj.music.app.AppInitializer
import com.zxhhyj.music.app.StarMusicAppContent
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.platform.AndroidDocumentExporter
import com.zxhhyj.music.platform.AndroidDocumentPicker
import com.zxhhyj.music.platform.PlatformLog
import com.zxhhyj.music.platform.enableMusicEdgeToEdge
import com.zxhhyj.music.platform.mediaLibrary
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.playback_error_unsupported_format
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.sae.domain.playback.PlaybackFormats
import com.zxhhyj.sae.util.StableHash
import com.zxhhyj.music.ui.component.MusicToast
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString

/** Android 窗口承载已装配的根界面。 / The Android window hosts the assembled root UI. */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableMusicEdgeToEdge()
        AndroidDocumentExporter.register(this)
        AndroidDocumentPicker.register(this)
        setContent { StarMusicAppContent() }
        if (savedInstanceState == null) {
            handleViewIntent(intent)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleViewIntent(intent)
    }

    override fun onDestroy() {
        AndroidDocumentPicker.unregister(this)
        AndroidDocumentExporter.unregister(this)
        super.onDestroy()
    }

    override fun onStop() {
        super.onStop()
        // 退到后台时把待写数据落盘，降低进程被回收时丢失最后一次修改的概率。
        // Flush pending writes when backgrounded so process death does not lose the last edit.
        AppInitializer.flushPendingWritesAsync()
    }

    /** 仅临时播放外部传入的 file:// / content:// 音频，不写入本地媒体库索引。 */
    private fun handleViewIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        val scheme = uri.scheme?.lowercase()
        if (scheme != "content" && scheme != "file") return
        val fallbackMime = intent.type
        lifecycleScope.launch {
            try {
                AppInitializer.awaitPlaybackReady()
                val song = withContext(Dispatchers.IO) {
                    resolveExternalAudioSong(uri, fallbackMime)
                }
                if (song == null) {
                    MusicToast.failure(getString(Res.string.playback_error_unsupported_format))
                    return@launch
                }
                PlayerManager.play(listOf(song), 0)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                PlatformLog.e("MainActivity", "Failed to open external audio: $uri", error)
            }
        }
    }

    private suspend fun resolveExternalAudioSong(uri: Uri, fallbackMime: String?): SongBean? {
        val displayName = queryDisplayName(uri) ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        val mimeType = runCatching { contentResolver.getType(uri) }.getOrNull() ?: fallbackMime
        val extension = resolveAudioExtension(displayName, mimeType) ?: return null

        val directFile = if (uri.scheme.equals("file", ignoreCase = true)) {
            uri.path?.let(::File)?.takeIf { it.isFile && it.canRead() && PlaybackFormats.supportsFileName(it.name) }
        } else {
            null
        }
        val playFile = directFile ?: copyExternalUriToCache(uri, extension) ?: return null
        val loaded = try {
            mediaLibrary.readSong(playFile.absolutePath, id = null)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
        if (loaded != null) return loaded

        val title = displayName.substringBeforeLast('.').ifBlank { playFile.nameWithoutExtension.ifBlank { "Audio" } }
        return SongBean(
            coverUrl = null,
            albumName = null,
            artistName = null,
            duration = null,
            data = playFile.absolutePath,
            dateModified = playFile.lastModified(),
            songName = title,
            size = playFile.length(),
            id = null,
            bitrate = null,
            samplingRate = null,
            lyric = null,
            channels = 0,
            encoder = null,
            genre = null,
            bitDepth = null,
        )
    }

    private fun queryDisplayName(uri: Uri): String? {
        if (!uri.scheme.equals("content", ignoreCase = true)) return null
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index)?.takeIf { it.isNotBlank() } else null
            }
        }.getOrNull()
    }

    private fun resolveAudioExtension(displayName: String, mimeType: String?): String? {
        val candidate = displayName
            .substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('.', missingDelimiterValue = "")
            .lowercase()
        if (candidate.isNotEmpty() && PlaybackFormats.supportsFileName("track.$candidate")) {
            return candidate
        }
        val normalizedMime = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        val mapped = when (normalizedMime) {
            "audio/mpeg", "audio/mp3", "audio/mpeg3", "audio/x-mpeg", "audio/x-mp3" -> "mp3"
            "audio/mp4", "audio/x-m4a", "audio/m4a", "audio/mp4a-latm" -> "m4a"
            "audio/aac", "audio/aacp", "audio/vnd.dlna.adts" -> "aac"
            "audio/flac", "audio/x-flac" -> "flac"
            "audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave" -> "wav"
            "audio/ogg", "application/ogg", "audio/vorbis", "audio/x-vorbis+ogg" -> "ogg"
            "audio/opus" -> "opus"
            "audio/aiff", "audio/x-aiff" -> "aiff"
            "audio/x-matroska", "audio/matroska" -> "mka"
            else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(normalizedMime)?.lowercase()
        }
        return mapped?.takeIf { PlaybackFormats.supportsFileName("track.$it") }
    }

    private suspend fun copyExternalUriToCache(uri: Uri, extension: String): File? {
        val dir = File(cacheDir, "external-open")
        dir.mkdirs()
        val hash = StableHash.sha256Hex(uri.toString().encodeToByteArray())
        val target = File(dir, "open_$hash.$extension")
        val temp = File(dir, ".open_$hash.tmp")
        val cutoff = System.currentTimeMillis() - EXTERNAL_CACHE_TTL_MS
        dir.listFiles()?.forEach { file ->
            if (file.absolutePath != target.absolutePath && file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
        try {
            val input = contentResolver.openInputStream(uri) ?: return null
            input.use { stream ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = stream.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
            if (temp.length() <= 0L) {
                temp.delete()
                return null
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            return target
        } catch (cancelled: CancellationException) {
            runCatching { temp.delete() }
            throw cancelled
        } catch (error: Exception) {
            runCatching { temp.delete() }
            throw error
        }
    }

    private companion object {
        const val EXTERNAL_CACHE_TTL_MS: Long = 24L * 60L * 60L * 1000L
    }
}
