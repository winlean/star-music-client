package com.zxhhyj.music.data.media

import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.platform.mediaLibrary

/** 通过平台媒体库挂起读取 TagLib 标签、时长、封面和歌词。 / Suspends to read TagLib tags, duration, artwork, and lyrics through the platform media library. */
suspend fun createSongBean(data: String, id: Long?): SongBean? = mediaLibrary.readSong(data, id)
