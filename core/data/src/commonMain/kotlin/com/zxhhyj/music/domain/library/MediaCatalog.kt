package com.zxhhyj.music.domain.library

import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemKind
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.music.domain.model.media.toSongBean
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.domain.model.song.decodeSongKey
import com.zxhhyj.music.domain.model.song.storageKey
import com.zxhhyj.music.domain.settings.SongSortEnum
import com.zxhhyj.music.platform.pinyinOf

/** 曲库读取状态；与扫描结果和页面状态分开。/ Catalog read state, separate from scan outcomes and page state. */
sealed interface MediaCatalogState {
    data object Loading : MediaCatalogState
    data class Ready(val catalog: MediaCatalog) : MediaCatalogState
    data class Failed(val cause: Throwable) : MediaCatalogState
}



/** 对同一份已提交索引的各类查询，读操作不修改缓存。/ Queries over one committed index, with no cache mutation on reads. */
class MediaCatalog private constructor(
    val sources: List<MediaSource>,
    val songs: List<SongBean>,
    val hiddenSongs: List<SongBean>,
    private val byRef: Map<MediaItemRef, SongBean>,
    private val bySource: Map<String, List<SongBean>>,
) {
    private val sourcesById = sources.associateBy(MediaSource::id)
    val albums: List<String?> = songs.map { it.albumName }.distinct()
    val artists: List<String?> = songs.map { it.artistName }.distinct()
    private val byAlbum = songs.filterNot { it.albumName.isNullOrBlank() }.groupBy { it.albumName!! }
    private val byArtist = songs.filterNot { it.artistName.isNullOrBlank() }.groupBy { it.artistName!! }

    fun album(name: String): List<SongBean> = byAlbum[name].orEmpty()
    fun artist(name: String): List<SongBean> = byArtist[name].orEmpty()
    fun source(id: String): MediaSource? = sourcesById[id]
    fun sourceSongs(id: String): List<SongBean> = bySource[id].orEmpty()
    fun song(ref: MediaItemRef): SongBean? = byRef[ref]
    fun playableSong(ref: MediaItemRef): SongBean? = song(ref).takeIf { sourcesById[ref.sourceId]?.enabled == true }

    fun references(keys: List<String>): List<MediaReference> = keys.map { key ->
        val (sourceId, itemKey) = decodeSongKey(key)
        val source = sourcesById[sourceId]
        val song = byRef[MediaItemRef(sourceId, itemKey)]
        when {
            source == null -> MediaReference.Unavailable(key, UnavailableReason.SourceMissing)
            !source.enabled -> MediaReference.Unavailable(key, UnavailableReason.SourceDisabled)
            song == null -> MediaReference.Unavailable(key, UnavailableReason.ItemMissing)
            else -> MediaReference.Available(key, song)
        }
    }

    fun resolveReferences(keys: List<String>): List<SongBean> = references(keys).mapNotNull {
        (it as? MediaReference.Available)?.song
    }

    fun search(query: String): MediaSearchResults {
        val keyword = query.trim()
        return MediaSearchResults(
            songs = songs.filter { song ->
                keyword.isEmpty() || song.songName.contains(keyword, ignoreCase = true) ||
                    song.artistName?.contains(keyword, ignoreCase = true) == true ||
                    song.albumName?.contains(keyword, ignoreCase = true) == true
            },
            albums = albums.filterNotNull().filter { it.contains(keyword, ignoreCase = true) },
            artists = artists.filterNotNull().filter { it.contains(keyword, ignoreCase = true) },
        )
    }

    companion object {
        val Empty = MediaCatalog(emptyList(), emptyList(), emptyList(), emptyMap(), emptyMap())

        fun build(
            sources: List<MediaSource>,
            items: Map<String, List<MediaItem>>,
            hiddenSongs: List<SongBean>,
            sort: SongSortEnum,
            descending: Boolean,
            excludeShortSongs: Boolean,
        ): MediaCatalog {
            val byRef = linkedMapOf<MediaItemRef, SongBean>()
            val bySource = linkedMapOf<String, List<SongBean>>()
            val visibleSongs = mutableListOf<SongBean>()
            for (source in sources) {
                val songs = mutableListOf<SongBean>()
                for (item in items[source.id].orEmpty()) {
                    if (item.ref.sourceId != source.id || item.kind != MediaItemKind.AUDIO || item.ref in byRef) continue
                    val song = item.toSongBean()
                    byRef[item.ref] = song
                    songs += song
                    if (!source.enabled || (excludeShortSongs && (item.audio?.durationMs ?: Long.MAX_VALUE) < 60_000L)) continue
                    visibleSongs += song
                }
                bySource[source.id] = songs.toList()
            }
            val liveHiddenSongs = hiddenSongs.distinctBy(SongBean::storageKey).map { song ->
                byRef[MediaItemRef(song.sourceId ?: LOCAL_MEDIA_SOURCE_ID, song.data)] ?: song
            }
            val hiddenKeys = hiddenSongs.mapTo(hashSetOf(), SongBean::storageKey)
            val ordered = visibleSongs.asSequence()
                .filterNot { it.storageKey() in hiddenKeys }
                .sortedBy { song ->
                    // 保留旧排序，便于按位置迁移播放记忆。/ Preserve legacy ordering for positional playback-memory migration.
                    when (sort) {
                        SongSortEnum.SONG_NAME -> pinyinOf(song.songName)
                        SongSortEnum.SONG_DURATION -> song.duration?.toString().orEmpty()
                        SongSortEnum.SINGER_NAME -> pinyinOf(song.artistName.orEmpty())
                        SongSortEnum.DATE_MODIFIED -> song.dateModified.toString()
                    }
                }.toList()
            return MediaCatalog(
                sources.toList(), if (descending) ordered.asReversed() else ordered,
                liveHiddenSongs, byRef.toMap(), bySource.toMap(),
            )
        }
    }
}
