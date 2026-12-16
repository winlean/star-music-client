package com.zxhhyj.sae.domain.playback

import com.zxhhyj.sae.data.media.MediaEngine
import com.zxhhyj.sae.platform.MusicPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Composes media discovery and playback without choosing any concrete platform backend. */
class StarAudioEngine(
    private val mediaEngineFactory: () -> MediaEngine,
    private val playerFactory: () -> MusicPlayer,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {

    val mediaEngine: MediaEngine by lazy(mediaEngineFactory)

    val player: MusicPlayer by lazy(playerFactory)

    val playbackEngine: PlaybackEngine by lazy {
        DefaultPlaybackEngine(
            player = player,
            resolvePlayback = { ref -> mediaEngine.resolvePlayback(ref) },
            scope = scope,
        )
    }

    /** 队列释放；不关闭媒体索引（索引归调用方的生命周期）。 / Releases the queue; media index lifecycle stays with the caller. */
    fun releasePlayback() {
        playbackEngine.release()
    }
}
