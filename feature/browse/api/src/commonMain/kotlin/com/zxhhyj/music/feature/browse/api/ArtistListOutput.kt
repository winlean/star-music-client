package com.zxhhyj.music.feature.browse.api

/** 歌手列表页向父协调器表达的意图。 / Intents the artist list emits to its parent coordinator. */
sealed interface ArtistListOutput {

    data object OpenArtistSearch : ArtistListOutput

    data class OpenArtist(val name: String) : ArtistListOutput
}
