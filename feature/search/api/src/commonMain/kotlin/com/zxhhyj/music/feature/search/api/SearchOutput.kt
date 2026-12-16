package com.zxhhyj.music.feature.search.api

/** 搜索页向父协调器表达的意图。 / Intents the search page emits to the parent coordinator. */
sealed interface SearchOutput {

    data class OpenAlbum(val name: String) : SearchOutput

    data class OpenArtist(val name: String) : SearchOutput
}
