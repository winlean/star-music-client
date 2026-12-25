package com.zxhhyj.sae.data.media

import com.zxhhyj.sae.data.media.provider.LocalStoreCapability
import com.zxhhyj.sae.data.media.provider.local.LocalMediaStore
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.embeddedLyricsOrNull
import com.zxhhyj.sae.domain.model.media.toMediaItem
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.sae.platform.MediaImportRollback
import com.zxhhyj.sae.platform.MediaLibrary

/** Normalizes a platform SAE media library to provider items without consulting app singletons. */
class MediaLibraryLocalMediaStore(
    private val library: MediaLibrary,
    private val sourceId: String = LOCAL_MEDIA_SOURCE_ID,
) : LocalMediaStore {
    override val capabilities: Set<LocalStoreCapability> get() = library.localStoreCapabilities

    override suspend fun scan(): List<MediaItem> = library.scanSongs().map { it.toLocalItem() }

    override suspend fun scan(previousItems: Map<String, MediaItem>, fullRescan: Boolean): List<MediaItem> {
        val previousSongs = if (fullRescan || previousItems.isEmpty()) {
            emptyMap()
        } else {
            previousItems.mapValues { (_, item) -> item.toPreviousSongBean() }
        }
        return library.scanSongs(previousSongs, fullRescan).map { it.toLocalItem() }
    }

    override suspend fun read(itemKey: String): MediaItem? =
        library.readSong(itemKey, id = null)?.toLocalItem()

    override suspend fun importFiles(paths: List<String>): List<MediaItem> =
        library.readImportSongs(paths).map { it.toLocalItem() }

    override suspend fun addDirectoryRoots(paths: List<String>): MediaImportRollback =
        library.addImportPaths(paths)

    override fun parentKey(itemKey: String): String? = library.parentPath(itemKey)

    override suspend fun resolvePlaybackUri(itemKey: String): String? = library.resolvePlaybackUri(itemKey)

    override fun readText(itemKey: String): String? {
        requireCapability(LocalStoreCapability.READ_TEXT)
        return library.readTextFile(itemKey)
    }

    override fun delete(itemKey: String): Boolean {
        requireCapability(LocalStoreCapability.DELETE)
        return library.deleteFile(itemKey)
    }

    private fun requireCapability(capability: LocalStoreCapability) {
        if (capability !in capabilities) throw UnsupportedOperationException("$capability is not supported by this store")
    }

    private fun SongBean.toLocalItem(): MediaItem = toMediaItem(
        sourceId = this@MediaLibraryLocalMediaStore.sourceId,
        parentKey = library.parentPath(data),
    )

    private fun MediaItem.toPreviousSongBean(): SongBean = SongBean(
        coverUrl = artworkKey,
        albumName = audio?.album,
        artistName = audio?.artist,
        duration = audio?.durationMs?.div(1000L),
        data = ref.itemKey,
        dateModified = modifiedAtEpochMs,
        songName = audio?.title ?: name,
        size = sizeBytes,
        id = null,
        bitrate = audio?.bitrateKbps,
        samplingRate = audio?.sampleRateHz,
        lyric = extraJson.embeddedLyricsOrNull(),
        channels = audio?.channels ?: 0,
        encoder = null,
        genre = audio?.genre,
        bitDepth = audio?.bitDepth,
        sourceId = ref.sourceId,
        mimeType = mimeType,
    )
}
