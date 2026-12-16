package com.zxhhyj.music.domain.library

import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** 专辑详情和参与歌手的显示数据。 / Display data for album details and contributing artists. */
data class AlbumDetailContent(val songs: List<SongBean>, val artists: List<AlbumDetailArtist>)

/** 关联歌手的封面与歌曲数。 / Artwork and track count for a contributing artist. */
data class AlbumDetailArtist(val name: String, val coverUrl: String?, val songCount: Int)

/** 专辑详情页的只读数据与动作契约。 / Read-only data and action contract of album details. */
interface AlbumDetailRepository {

    val catalog: Flow<CatalogLoadState>

    val sources: StateFlow<List<MediaSource>>

    fun content(albumName: String): AlbumDetailContent

    fun songs(albumName: String): List<SongBean>

    fun artistSongs(artistName: String): List<SongBean>

    fun retryLoad()
}
