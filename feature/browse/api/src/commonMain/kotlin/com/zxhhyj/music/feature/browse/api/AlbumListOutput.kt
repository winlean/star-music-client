package com.zxhhyj.music.feature.browse.api

/** 专辑列表页向父协调器表达的意图。 / Intents the album list emits to its parent coordinator. */
sealed interface AlbumListOutput {

    data object OpenAlbumSearch : AlbumListOutput

    data class OpenAlbum(val name: String) : AlbumListOutput
}
