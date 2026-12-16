package com.zxhhyj.music.feature.browse.api

/** 歌手详情页向父协调器表达的意图。 / Intents artist details emit to the parent coordinator. */
sealed interface ArtistDetailOutput {

    data class OpenAlbum(val name: String) : ArtistDetailOutput
}
