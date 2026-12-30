package com.zxhhyj.music.ui.screen.play

import androidx.compose.runtime.State
import com.zxhhyj.music.domain.playback.lyrics.LyricsDocument
import com.zxhhyj.sae.domain.model.song.SongBean

internal data class PlaybackSnapshot(
    val song: SongBean?,
    val queue: List<SongBean>,
    val index: Int,
    val progress: State<Int>,
    val duration: Int,
    val paused: Boolean,
    val lyrics: LyricsDocument?,
)

internal data class PlaybackSongKey(val sourceId: String?, val data: String)

internal val SongBean.playbackKey get() = PlaybackSongKey(sourceId, data)
