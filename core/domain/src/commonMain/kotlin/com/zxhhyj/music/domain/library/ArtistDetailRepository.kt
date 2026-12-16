package com.zxhhyj.music.domain.library

import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** 歌手详情和参与专辑的显示数据。 / Display data for artist details and contributing albums. */
data class ArtistDetailContent(val songs: List<SongBean>, val albums: List<ArtistDetailAlbum>)

/** 关联专辑的封面与歌曲数。 / Artwork and track count for a contributing album. */
data class ArtistDetailAlbum(val name: String, val coverUrl: String?, val songCount: Int)

/** 歌手详情页的只读数据与动作契约。 / Read-only data and action contract of artist details. */
interface ArtistDetailRepository {

    val catalog: Flow<CatalogLoadState>

    val sources: StateFlow<List<MediaSource>>

    fun content(artistName: String): ArtistDetailContent

    fun songs(artistName: String): List<SongBean>

    fun albumSongs(albumName: String): List<SongBean>

    fun retryLoad()
}
