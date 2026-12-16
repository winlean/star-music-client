package com.zxhhyj.music.feature.browse.api

/** 专辑详情页向父协调器表达的意图。 / Intents album details emit to the parent coordinator. */
sealed interface AlbumDetailOutput {

    data class OpenArtist(val name: String) : AlbumDetailOutput
}
