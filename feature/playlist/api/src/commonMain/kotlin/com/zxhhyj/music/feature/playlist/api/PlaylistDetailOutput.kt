package com.zxhhyj.music.feature.playlist.api

import com.zxhhyj.music.domain.model.playlist.PlayListBean

/** 歌单详情页向父协调器表达的意图。 / Intents playlist details emit to the parent coordinator. */
sealed interface PlaylistDetailOutput {

    data class OpenMenu(val playList: PlayListBean) : PlaylistDetailOutput

    /** 歌单已不存在，退回歌单列表。 / The playlist no longer exists; return to the playlist list. */
    data object BackToPlaylistList : PlaylistDetailOutput
}
