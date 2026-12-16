package com.zxhhyj.music.feature.playlist.api

import com.zxhhyj.music.domain.model.playlist.PlayListBean

/** 歌单列表页向父协调器表达的意图。 / Intents the playlist list emits to its parent coordinator. */
sealed interface PlaylistListOutput {

    /** 打开新建歌单对话框。 / Open the create-playlist dialog. */
    data object OpenCreatePlaylist : PlaylistListOutput

    /** 打开指定歌单的菜单 Sheet。 / Open the menu sheet for the given playlist. */
    data class OpenPlaylistMenu(val playList: PlayListBean) : PlaylistListOutput

    /** 打开歌单详情页。 / Open the playlist detail page. */
    data class OpenPlaylistDetail(val id: String) : PlaylistListOutput
}
