package com.zxhhyj.music.platform

import kotlin.test.Test
import kotlin.test.assertEquals

class PlaybackBridgeStateTest {
    private val state = PlaybackBridgeState()
    private val track = BridgeTrack("a", "Title", "Artist", "Album", "cover", 1000000)
    private val initial = BridgePlayback(track, 0, true, 1f)
    private val snapshots = mutableListOf<BridgePlayback>()
    private val progress = mutableListOf<BridgePlayback>()

    private fun send(update: BridgePlayback) = state.publish(update, snapshots::add, progress::add)

    @Test
    fun sendsOnlyOneSnapshotForOneThousandTicksAndForwardsPauseSeekAndSpeed() {
        repeat(1000) { send(initial.copy(track = track.copy(), positionMs = it * 1000L)) }
        assertEquals(listOf(initial), snapshots)
        assertEquals(999, progress.size)
        val paused = initial.copy(positionMs = 250, playing = false, speed = 1.25f)
        send(paused)
        assertEquals(paused, progress.last())
        assertEquals(paused, state.latest)
    }

    @Test
    fun metadataChangeStopAndReplacementRequireNewSnapshots() {
        val updates = listOf(
            initial,
            initial.copy(track = track.copy(coverUrl = "new")),
            initial.copy(track = track.copy(assetId = "b")),
            initial.copy(track = null, playing = false),
            initial,
        )
        updates.forEach(::send)
        state.resetReceiver()
        send(state.latest!!)
        assertEquals(updates + initial, snapshots)
        assertEquals(0, progress.size)
    }

    @Test
    fun failedDispatchInvalidatesTheNextDelta() {
        state.publish(initial, { false }, { error("no receiver") })
        send(initial)
        state.publish(initial, { error("track unchanged") }, { false })
        send(initial)
        assertEquals(listOf(initial, initial), snapshots)
    }
}
