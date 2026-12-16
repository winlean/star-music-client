package com.zxhhyj.music.domain.library

import com.zxhhyj.sae.domain.model.song.SongBean

/** 一次搜索的结果。 / Results of one search query. */
data class MediaSearchResults(val songs: List<SongBean>, val albums: List<String>, val artists: List<String>)
