package com.zxhhyj.music.domain.library

import com.zxhhyj.music.data.media.mediaEngine
import com.zxhhyj.music.platform.decodeImageBitmap
import com.zxhhyj.music.platform.encodeImageBitmapToJpeg
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.sae.data.media.metadata.EmbeddedMetadata
import com.zxhhyj.sae.data.media.metadata.MetadataInput
import com.zxhhyj.sae.data.media.metadata.TagLibMetadataAdapter
import kotlinx.coroutines.CancellationException
import com.zxhhyj.sae.data.media.cache.CachedMediaFile
import com.zxhhyj.music.data.media.cache.cacheCoverBytes
import com.zxhhyj.sae.domain.model.media.AudioMetadata
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.embeddedLyricsOrNull
import com.zxhhyj.sae.domain.model.media.withEmbeddedLyrics


/**
 * 远程文件缓存完成后的标签回填。
 *
 * 文件型来源浏览时只能拿到文件名，标题、歌手、专辑、时长、歌词和封面都要等音频
 * 真正下载到本地后才能读到。这里在缓存完成后读取标签与内嵌封面，写回索引和当前播放队列；
 * 列表与播放条随即从文件名切换到真实元数据。
 * Backfill metadata after a remote file is cached. File-based sources only expose file names while
 * Backfill metadata after a remote file is cached. File-based sources only expose file names while
 * browsing; title, artist, album, duration, lyrics and artwork become readable once the audio is
 * downloaded locally. This reads tags and embedded artwork, then updates the index and the playback
 * queue so lists and the player bar switch from file names to real metadata.
 */
object RemoteMetadata {

    /** 返回是否真的更新了条目；无标签、无变化或未索引时返回 false。/ Return whether the item changed; false when untagged, unchanged or unindexed. */
    suspend fun applyCachedFile(
        filePath: String,
        fileName: String,
        sourceId: String,
        itemKey: String,
    ): Boolean = applyCachedFiles(
        listOf(CachedMediaFile(fileName = fileName, filePath = filePath, sourceId = sourceId, itemKey = itemKey))
    ) > 0

    /**
     * 批量回填已缓存文件，返回成功提交的条目数。     * Backfills several cached files and returns the number of committed changes.
     */
    suspend fun applyCachedFiles(files: List<CachedMediaFile>): Int {
        var changed = 0
        for (file in files) {
            if (file.sourceId == LOCAL_MEDIA_SOURCE_ID) continue
            val tags = try {
                TagLibMetadataAdapter.read(MetadataInput(fileName = file.fileName, path = file.filePath))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                continue
            } ?: continue

            val ref = MediaItemRef(file.sourceId, file.itemKey)
            val existing = mediaEngine.indexedItem(ref) ?: continue

            // 已有封面就保留，不因为文件标签里换了一张图而覆盖索引。/ Keep an existing cover; a different embedded image must not replace it.
            val artworkKey = if (existing.artworkKey == null) {
                tags.coverBytes?.let { cover ->
                    persistCover(cover, file.fileName, file.sourceId, file.itemKey)
                }
            } else {
                null
            }

            val updated = ignoreFailure {
                mediaEngine.updateIndexedItem(ref) { current -> current.mergeTagMetadata(tags, artworkKey) }
            } ?: continue
            PlayerManager.updateItem(updated)
            changed += 1
        }
        return changed
    }

    private suspend fun persistCover(
        cover: ByteArray,
        fileName: String,
        sourceId: String,
        itemKey: String,
    ): String? = ignoreFailure {
        val bitmap = decodeImageBitmap(cover) ?: return@ignoreFailure null
        val jpeg = encodeImageBitmapToJpeg(bitmap, 90) ?: return@ignoreFailure null
        cacheCoverBytes(jpeg, fileName, sourceId, itemKey)
    }
}

/**
 * 把标签合并进条目。
 *
 * 已有值优先（服务端元数据、本地扫描结果比文件标签更可信），只补缺失字段；
 * 文件型来源的 `audio` 为空，会被标签完整填充。歌词只在条目还没有内联歌词时写入。 * Merge tags into an item. Existing values win (server metadata and local scans are more trusted
 * than file tags) and only missing fields are filled; file-based sources have no `audio`, so tags
 * fill it completely. Lyrics are written only when the item has no embedded lyrics yet.
 */
fun MediaItem.mergeTagMetadata(
    tags: EmbeddedMetadata,
    artworkKey: String? = null,
): MediaItem {
    // 旧版本文件型 provider 把文件名写进 audio.title，等于 name 的标题一律视为占位，让标签覆盖它。
    // Older file-based providers wrote the file name into audio.title; a title equal to name is a placeholder and tags may replace it.
    val existingTitle = audio?.title?.takeUnless { it == name }
    val mergedAudio = AudioMetadata(
        title = existingTitle ?: tags.title ?: audio?.title,
        artist = audio?.artist ?: tags.artist,
        album = audio?.album ?: tags.album,
        genre = audio?.genre ?: tags.genre,
        durationMs = audio?.durationMs ?: tags.durationMs,
        bitrateKbps = audio?.bitrateKbps ?: tags.bitrateKbps,
        sampleRateHz = audio?.sampleRateHz ?: tags.sampleRateHz,
        channels = audio?.channels ?: tags.channels,
        bitDepth = audio?.bitDepth ?: tags.bitDepth,
    ).takeUnless { it == AudioMetadata() }

    val lyrics = tags.lyrics?.takeIf { it.isNotBlank() }
    val mergedExtras = if (lyrics != null && extraJson.embeddedLyricsOrNull() == null) {
        extraJson.withEmbeddedLyrics(lyrics)
    } else {
        extraJson
    }

    return copy(
        audio = mergedAudio,
        artworkKey = this.artworkKey ?: artworkKey,
        extraJson = mergedExtras,
    )
}

/** 回填是尽力而为；取消异常必须继续向上传递。/ Backfill is best-effort, but cancellation still propagates. */
private suspend fun <T> ignoreFailure(block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}
