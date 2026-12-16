package com.zxhhyj.music.ui.screen.main

/** 播放条只依赖当前歌曲，展开播放层不改变页面身份。 / The playback bar depends only on the current song; expanding the player does not change page identity. */
internal fun showMiniPlayer(hasCurrentSong: Boolean): Boolean = hasCurrentSong
