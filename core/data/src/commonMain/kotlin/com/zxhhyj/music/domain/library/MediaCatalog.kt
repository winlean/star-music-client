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
        if (keyword.isEmpty()) {
            return MediaSearchResults(songs, albums.filterNotNull(), artists.filterNotNull())
        }
        val tokens = keyword.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val songsByRelevance = searchDocuments.mapNotNull { document ->
            var total = 0
            for (token in tokens) {
                val score = document.matchScore(token)
                if (score == 0) return@mapNotNull null
                total += score
            }
            document.song to total
        }.sortedByDescending { it.second }.map { it.first }
        val matchingAlbums = albums.filterNotNull().mapNotNull { name ->
            val document = NameSearchDocument(name)
            var total = 0
            for (token in tokens) {
                val score = document.matchScore(token)
                if (score == 0) return@mapNotNull null
                total += score
            }
            document.name to total
        }.sortedByDescending { it.second }.map { it.first }
        val matchingArtists = artists.filterNotNull().mapNotNull { name ->
            val document = NameSearchDocument(name)
            var total = 0
            for (token in tokens) {
                val score = document.matchScore(token)
                if (score == 0) return@mapNotNull null
                total += score
            }
            document.name to total
        }.sortedByDescending { it.second }.map { it.first }
        return MediaSearchResults(
            songs = songsByRelevance,
            albums = matchingAlbums,
            artists = matchingArtists,
        )
    }

    /**
     * 搜索用的小写文本 + 拼音全文 + 拼音首字母；只在首次非空搜索时构建一次。
     * Lowercase search text, full pinyin and pinyin initials; built once on the first non-blank search.
     */
    private val searchDocuments: List<SongSearchDocument> by lazy { songs.map(::SongSearchDocument) }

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
                .map { song ->
                    // Compute each key once, retaining the original string ordering and stable ties.
                    song to when (sort) {
                        SongSortEnum.SONG_NAME -> pinyinOf(song.songName)
                        SongSortEnum.SONG_DURATION -> song.duration?.toString().orEmpty()
                        SongSortEnum.SINGER_NAME -> pinyinOf(song.artistName.orEmpty())
                        SongSortEnum.DATE_MODIFIED -> song.dateModified.toString()
                    }
                }
                .sortedBy { it.second }
                .map { it.first }
                .toList()
            return MediaCatalog(
                sources.toList(), if (descending) ordered.asReversed() else ordered,
                liveHiddenSongs, byRef.toMap(), bySource.toMap(),
            )
        }
    }
}

/**
 * 搜索匹配打分：标题 > 歌手 > 专辑，拼音与拼音首字母排在对应字面匹配之后。
 * Search scoring: title > artist > album; pinyin and pinyin initials rank below the literal field match.
 */
private class SongSearchDocument(val song: SongBean) {
    private val title = song.songName.lowercase()
    private val titlePinyin = pinyinOf(song.songName).lowercase()
    private val titleInitials = pinyinInitials(song.songName)
    private val artist = song.artistName.orEmpty().lowercase()
    private val artistPinyin = pinyinOf(song.artistName.orEmpty()).lowercase()
    private val artistInitials = pinyinInitials(song.artistName.orEmpty())
    private val album = song.albumName.orEmpty().lowercase()
    private val albumPinyin = pinyinOf(song.albumName.orEmpty()).lowercase()
    private val albumInitials = pinyinInitials(song.albumName.orEmpty())

    fun matchScore(token: String): Int = maxOf(
        title.fieldScore(token, 100, 80, 60),
        titlePinyin.fieldScore(token, 90, 70, 50),
        titleInitials.fieldScore(token, 85, 65, 45),
        artist.fieldScore(token, 55, 40, 25),
        artistPinyin.fieldScore(token, 50, 35, 20),
        artistInitials.fieldScore(token, 48, 33, 18),
        album.fieldScore(token, 40, 25, 10),
        albumPinyin.fieldScore(token, 35, 22, 8),
        albumInitials.fieldScore(token, 33, 20, 6),
    )
}

/** 专辑 / 歌手名称的搜索打分。 / Search scoring for an album or artist name. */
private class NameSearchDocument(val name: String) {
    private val lower = name.lowercase()
    private val pinyin = pinyinOf(name).lowercase()
    private val initials = pinyinInitials(name)

    fun matchScore(token: String): Int = maxOf(
        lower.fieldScore(token, 100, 80, 60),
        pinyin.fieldScore(token, 90, 70, 50),
        initials.fieldScore(token, 85, 65, 45),
    )
}

private fun String.fieldScore(token: String, exact: Int, prefix: Int, contains: Int): Int = when {
    isEmpty() -> 0
    this == token -> exact
    startsWith(token) -> prefix
    contains(token) -> contains
    else -> 0
}

/** 逐字取拼音首字母；非汉字保留原字符。 / First letter of each syllable; non-Han characters are kept. */
private fun pinyinInitials(text: String): String = buildString {
    for (char in text) {
        val syllable = pinyinOf(char)
        if (syllable.isNotEmpty()) append(syllable.first())
    }
}.lowercase()
