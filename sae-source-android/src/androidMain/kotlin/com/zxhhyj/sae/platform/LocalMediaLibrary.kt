package com.zxhhyj.sae.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.provider.MediaStore
import com.zxhhyj.sae.data.media.provider.LocalStoreCapability
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.sae.domain.playback.PlaybackFormats
import com.zxhhyj.sae.data.media.metadata.MetadataReader
import com.zxhhyj.sae.data.media.metadata.MetadataBackendUnavailableException
import com.zxhhyj.sae.data.media.metadata.MetadataInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Android MediaStore discovery and metadata reads through an injected reader.
 */
class LocalMediaLibrary(
    private val context: Context,
    private val metadataReader: MetadataReader,
    private val coverCacheDirectory: () -> File = { File(context.cacheDir, "cover") },
) : MediaLibrary {
    override val localStoreCapabilities: Set<LocalStoreCapability> = LocalStoreProfiles.android

    /** 分块并行读取 MediaStore 歌曲，解析失败不提交空快照。 / Reads MediaStore songs in bounded parallel batches without committing an empty snapshot on metadata failure. */
    override suspend fun scanSongs(): List<SongBean> = withContext(Dispatchers.Default) {
        val resolver = context.contentResolver

        // 音乐库标记 + 能力表 MIME；路径扩展名还会在游标读取时按同一张表过滤。
        val selectionBuilder = StringBuilder("${MediaStore.Audio.Media.IS_MUSIC}!=0")
        PlaybackFormats.supportedMimeTypes.forEach { mime ->
            selectionBuilder.append(" or ${MediaStore.Audio.Media.MIME_TYPE}='$mime'")
        }

        val cursorMap = LinkedHashMap<String, Long>()
        val cursor = resolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            null,
            selectionBuilder.toString(),
            null,
            null,
        ) ?: throw IOException("MediaStore audio query returned no cursor")
        cursor.use {
            val dataIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            val idIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            while (cursor.moveToNext()) {
                currentCoroutineContext().ensureActive()
                val data = cursor.getString(dataIndex) ?: throw IOException("MediaStore did not provide a readable audio path")
                if (!PlaybackFormats.supportsFileName(data)) continue
                cursorMap[data] = cursor.getLong(idIndex)
            }
        }

        val parallelism = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
        val songs = mutableListOf<SongBean>()
        cursorMap.entries.toList().chunked(parallelism).forEach { chunk ->
            coroutineScope {
                val batch = chunk.map { (data, id) ->
                    async(Dispatchers.Default) {
                        readSong(data, id) ?: throw IOException("Unable to read audio metadata: ${File(data).name}")
                    }
                }
                songs += batch.awaitAll()
            }
        }
        songs
    }

    /** 通过文件路径读取 TagLib 标签，避免把整首歌曲读进 JVM 内存。 / Reads TagLib metadata from a path without loading an entire track into JVM memory. */
    override suspend fun readSong(path: String, id: Long?): SongBean? = withContext(Dispatchers.IO) {
        try {
            val songFile = File(path)
            if (!songFile.isFile) return@withContext null
            val tags = metadataReader.read(MetadataInput(fileName = songFile.name, path = songFile.absolutePath))
                ?: return@withContext null
            currentCoroutineContext().ensureActive()

            val songName = tags.title ?: songFile.nameWithoutExtension
            val lyric = tags.lyrics

            SongBean(
                coverUrl = extractCover(tags.coverBytes, songName)?.path,
                albumName = tags.album,
                artistName = tags.artist,
                duration = tags.durationMs?.div(1000),
                data = path,
                dateModified = songFile.lastModified(),
                songName = songName,
                size = songFile.length(),
                id = id,
                bitrate = tags.bitrateKbps,
                samplingRate = tags.sampleRateHz,
                lyric = lyric,
                channels = tags.channels ?: 0,
                encoder = tags.encoder,
                genre = tags.genre,
                bitDepth = tags.bitDepth,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: MetadataBackendUnavailableException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /**
     * 把内嵌封面解码、转成 JPEG 落到注入的封面目录，返回文件；失败返回 null。
     */
    private fun extractCover(coverBytes: ByteArray?, songName: String): File? {
        if (coverBytes == null || coverBytes.isEmpty()) return null
        return runCatching {
            val bitmap = BitmapFactory.decodeByteArray(coverBytes, 0, coverBytes.size)
                ?: return null
            val dir = coverCacheDirectory()
            if (!dir.exists()) {
                dir.mkdirs()
            }
            val coverFile = File(dir, "$songName.jpg")
            FileOutputStream(coverFile).use { output ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 100, output)
            }
            coverFile
        }.getOrNull()
    }

    override fun readTextFile(path: String): String? =
        runCatching { File(path).readText() }.getOrNull()

    override fun writeFile(path: String, bytes: ByteArray): Boolean = runCatching {
        val file = File(path)
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        true
    }.getOrDefault(false)

    /**
     * 删除文件。
     *
     * PLATFORM: MediaStore delete-request best effort —— `MediaStore.createDeleteRequest` 需要
     * 一个 Activity 来接收 `IntentSender` 回调，平台契约里拿不到 Activity，
     * 因此这里只做 `File.delete()`；成功后由调用方（DeleteSongDialog）同步内存里的媒体库状态。
     */
    override fun deleteFile(path: String): Boolean {
        return runCatching { File(path).delete() }.getOrDefault(false)
    }

    override fun exists(path: String): Boolean = runCatching { File(path).exists() }.getOrDefault(false)

    override fun fileSize(path: String): Long =
        runCatching { File(path).length() }.getOrDefault(0L)

    override fun lastModified(path: String): Long =
        runCatching { File(path).lastModified() }.getOrDefault(0L)

    override fun parentPath(path: String): String? = runCatching { File(path).parent }.getOrNull()

    override fun fileNameWithoutExtension(path: String): String =
        runCatching { File(path).nameWithoutExtension }.getOrDefault("")
}
