package com.zxhhyj.music.platform

internal data class BridgeTrack(
    val assetId: String?,
    val title: String?,
    val artist: String?,
    val album: String?,
    val coverUrl: String?,
    val durationMs: Long,
)

internal data class BridgePlayback(val track: BridgeTrack?, val positionMs: Long, val playing: Boolean, val speed: Float)

/** A receiver must accept a complete snapshot before receiving numeric updates. */
internal class PlaybackBridgeState {
    var latest: BridgePlayback? = null
        private set
    private var deliveredTrack: BridgeTrack? = null

    fun resetReceiver() {
        deliveredTrack = null
    }

    fun publish(
        update: BridgePlayback,
        snapshot: (BridgePlayback) -> Boolean,
        progress: (BridgePlayback) -> Boolean,
    ) {
        latest = update
        val accepted = if (update.track != null && update.track == deliveredTrack) {
            progress(update)
        } else {
            snapshot(update)
        }
        deliveredTrack = if (accepted) update.track else null
    }
}
