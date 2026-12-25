package com.zxhhyj.music.ui.screen.play

import androidx.compose.runtime.State
import androidx.compose.ui.unit.dp
import com.zxhhyj.sae.domain.model.song.SongBean

internal object PlaybackGeometry {
    val artworkMaxSize = 384.dp
    const val artworkHeightFraction = 0.48f
}

internal data class PlaybackSnapshot(
    val song: SongBean?,
    val queue: List<SongBean>,
    val index: Int,
    val progress: State<Int>,
    val duration: Int,
    val paused: Boolean,
)

internal data class PlaybackSongKey(val sourceId: String?, val data: String)

internal val SongBean.playbackKey get() = PlaybackSongKey(sourceId, data)
