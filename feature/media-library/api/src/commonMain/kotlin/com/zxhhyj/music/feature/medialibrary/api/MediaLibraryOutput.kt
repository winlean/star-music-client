package com.zxhhyj.music.feature.medialibrary.api

import com.zxhhyj.sae.domain.model.song.SongBean

/**
 * 媒体库页面向父协调器表达的用户意图；页面本身不直接操作导航或浮层。
 * User intents the media-library page emits to its parent coordinator; the page never drives navigation or overlays.
 *
 * 密封层次让新增意图必须由协调器穷尽处理。
 * The sealed hierarchy forces the coordinator to handle every intent exhaustively.
 */
sealed interface MediaLibraryOutput {

    /** 打开搜索页。/ Open the search page. */
    data object OpenSearch : MediaLibraryOutput

    /** 打开歌单列表。/ Open the playlist list. */
    data object OpenPlaylists : MediaLibraryOutput

    /** 打开专辑列表。/ Open the album list. */
    data object OpenAlbums : MediaLibraryOutput

    /** 打开歌手列表。/ Open the artist list. */
    data object OpenSingers : MediaLibraryOutput

    data class OpenAlbum(val name: String) : MediaLibraryOutput
    data class OpenArtist(val name: String) : MediaLibraryOutput
    data object OpenHomeLayout : MediaLibraryOutput

    /** 打开媒体库设置。/ Open media-library settings. */
    data object OpenLibrarySettings : MediaLibraryOutput

    /** 打开媒体库底部菜单。/ Open the media-library bottom menu. */
    data object OpenLibraryMenu : MediaLibraryOutput

    /** 请求确认删除给定歌曲。/ Ask for confirmation before deleting the given songs. */
    data class RequestDeleteSongs(val songs: List<SongBean>) : MediaLibraryOutput
}

