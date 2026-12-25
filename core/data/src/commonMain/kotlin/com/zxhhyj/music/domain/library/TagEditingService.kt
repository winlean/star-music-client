package com.zxhhyj.music.domain.library

import com.zxhhyj.music.data.media.cache.cacheCoverBytes
import com.zxhhyj.music.data.media.mediaEngine
import com.zxhhyj.sae.domain.model.media.AudioMetadata
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.music.domain.model.media.toSongBean
import com.zxhhyj.sae.domain.model.media.withEmbeddedLyrics
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.domain.model.song.decodeSongKey
import com.zxhhyj.music.domain.model.song.storageKey
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.platform.decodeImageBitmap
import com.zxhhyj.music.platform.encodeImageBitmapToJpeg
import com.zxhhyj.music.platform.mediaLibrary
import com.zxhhyj.sae.data.media.metadata.EmbeddedMetadata
import com.zxhhyj.sae.data.media.metadata.MetadataInput
import com.zxhhyj.sae.data.media.metadata.MetadataPatch
import com.zxhhyj.sae.data.media.metadata.MetadataWriteResult
import com.zxhhyj.sae.data.media.metadata.TagLibMetadataAdapter
import kotlinx.coroutines.CancellationException

/** 标签编辑结果；不支持的格式与失败必须能区分。 / Outcome of a tag edit; unsupported formats are distinct from failures. */
sealed interface TagEditOutcome {
    /** [cachedOnly] 为 true 表示云端歌曲只写入了本地缓存，尚未回传服务器。 / cachedOnly: written to the local cache only, not uploaded. */
    data class Success(
        val item: MediaItem,
        val metadata: EmbeddedMetadata,
        val cachedOnly: Boolean = false,
    ) : TagEditOutcome
    data class Unsupported(val reason: String?) : TagEditOutcome
    data object Unavailable : TagEditOutcome
    data class Failure(val message: String) : TagEditOutcome
}

/**
 * 标签编辑：严格通过官方 TagLib 写实际本地文件，成功后更新索引、当前播放队列与媒体库。
 *
 * 远程条目只修改本地缓存，不回写服务器。不支持的格式明确返回，不降级解析。
 * Remote edits affect only the local cache, not the server. Unsupported formats do not fall back to another parser.
 */
object TagEditingService {

    val available: Boolean get() = TagLibMetadataAdapter.writeAvailable

    /** 判断指定条目在当前平台是否可写标签；只读 URI 本地引用返回 false。 / Whether this song can be tag-edited on the current platform. */
    fun canEdit(song: SongBean): Boolean {
        if (!available) return false
        val (sourceId, itemKey) = decodeSongKey(song.storageKey())
        return sourceId != LOCAL_MEDIA_SOURCE_ID || !itemKey.contains("://")
    }

    /** 从 UI 的 [SongBean] 入口编辑：按稳定 key 找回索引条目后走同一条写入链路。 / Edit from a UI [SongBean]. */
    suspend fun edit(song: SongBean, patch: MetadataPatch): TagEditOutcome {
        val (sourceId, itemKey) = decodeSongKey(song.storageKey())
        val item = mediaEngine.indexedItem(MediaItemRef(sourceId, itemKey))
            ?: return TagEditOutcome.Failure("Song not found in the media index: ${song.storageKey()}")
        return edit(item, patch)
    }

    suspend fun edit(item: MediaItem, patch: MetadataPatch): TagEditOutcome {
        if (!TagLibMetadataAdapter.writeAvailable) return TagEditOutcome.Unavailable
        if (patch.isNoOp) return TagEditOutcome.Failure("No tag fields to edit")
        val current = mediaEngine.indexedItem(item.ref)
            ?: return TagEditOutcome.Failure("Song not found in the media index: ${item.ref.itemKey}")

        val remote = current.ref.sourceId != LOCAL_MEDIA_SOURCE_ID
        if (!remote && current.ref.itemKey.contains("://")) {
            return TagEditOutcome.Unsupported("Local URI files are read-only on this platform")
        }
        val path = if (remote) {
            // 云端歌曲先下载到本地缓存，再在缓存文件上执行 TagLib 写入。
            PlayerManager.ensureCached(current.toSongBean())
                ?: return TagEditOutcome.Failure("Could not download the remote song for tag editing")
        } else {
            current.ref.itemKey
        }
        if (!mediaLibrary.exists(path)) return TagEditOutcome.Failure("File not found: $path")
        val fileName = path.substringAfterLast('/')

        val result = try {
            TagLibMetadataAdapter.write(
                input = MetadataInput(fileName = fileName, path = path),
                patch = patch,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return TagEditOutcome.Failure(e.message ?: "TagLib write failed")
        }

        return when (result) {
            is MetadataWriteResult.Success -> applyResult(current, fileName, patch, result.metadata, cachedOnly = remote)
            is MetadataWriteResult.UnsupportedFormat -> TagEditOutcome.Unsupported(result.reason)
            MetadataWriteResult.Unavailable -> TagEditOutcome.Unavailable
            is MetadataWriteResult.Failure -> TagEditOutcome.Failure(result.message)
        }
    }

    private suspend fun applyResult(
        item: MediaItem,
        fileName: String,
        patch: MetadataPatch,
        metadata: EmbeddedMetadata,
        cachedOnly: Boolean,
    ): TagEditOutcome {
        val updated = try {
            val artworkKey = metadata.coverBytes?.let { persistCover(it, fileName, item) }
            val lyrics = metadata.lyrics
            val size = if (cachedOnly) null else mediaLibrary.fileSize(item.ref.itemKey).takeIf { it > 0 }
            val modified = if (cachedOnly) null else mediaLibrary.lastModified(item.ref.itemKey).takeIf { it > 0 }
            mediaEngine.updateIndexedItem(item.ref) { current ->
                current.copy(
                    name = metadata.title ?: if (patch.title != null && !cachedOnly) {
                        mediaLibrary.fileNameWithoutExtension(current.ref.itemKey)
                    } else {
                        current.name
                    },
                    audio = AudioMetadata(
                        title = if (patch.title != null) metadata.title else metadata.title ?: current.audio?.title,
                        artist = if (patch.artist != null) metadata.artist else metadata.artist ?: current.audio?.artist,
                        album = if (patch.album != null) metadata.album else metadata.album ?: current.audio?.album,
                        genre = if (patch.genre != null) metadata.genre else metadata.genre ?: current.audio?.genre,
                        durationMs = metadata.durationMs ?: current.audio?.durationMs,
                        bitrateKbps = metadata.bitrateKbps ?: current.audio?.bitrateKbps,
                        sampleRateHz = metadata.sampleRateHz ?: current.audio?.sampleRateHz,
                        channels = metadata.channels ?: current.audio?.channels,
                        bitDepth = metadata.bitDepth ?: current.audio?.bitDepth,
                    ),
                    artworkKey = artworkKey ?: current.artworkKey,
                    extraJson = when {
                        lyrics != null -> current.extraJson.withEmbeddedLyrics(lyrics)
                        patch.lyrics != null -> current.extraJson.withEmbeddedLyrics("")
                        else -> current.extraJson
                    },
                    sizeBytes = size ?: current.sizeBytes,
                    modifiedAtEpochMs = modified ?: current.modifiedAtEpochMs,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return TagEditOutcome.Failure(e.message ?: "Tags were written, but the media index could not be updated")
        }
        if (updated != null) PlayerManager.updateItem(updated)
        val indexed = updated ?: mediaEngine.indexedItem(item.ref)
            ?: return TagEditOutcome.Failure("Tags were written, but the song was removed from the media index")
        return TagEditOutcome.Success(indexed, metadata, cachedOnly = cachedOnly)
    }

    private suspend fun persistCover(cover: ByteArray, fileName: String, item: MediaItem): String? {
        val bitmap = decodeImageBitmap(cover) ?: return null
        val jpeg = encodeImageBitmapToJpeg(bitmap, 90) ?: return null
        return cacheCoverBytes(jpeg, fileName, item.ref.sourceId, item.ref.itemKey)
    }

    private val MetadataPatch.isNoOp: Boolean
        get() = title == null && artist == null && album == null && genre == null && lyrics == null &&
            coverBytes == null
}
