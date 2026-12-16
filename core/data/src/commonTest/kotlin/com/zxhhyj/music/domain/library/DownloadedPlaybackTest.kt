package com.zxhhyj.music.domain.library

import com.zxhhyj.sae.domain.model.media.MediaItemRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DownloadedPlaybackTest {

    private val sourceId = "star-music-cloud:https%3A%2F%2Fmusic.example:user-a"
    private val ref = MediaItemRef(sourceId, "track-1")
    private val track = DownloadedTrack(
        cacheKey = "$sourceId|track-1",
        location = "/downloads/track-1.flac",
        size = 10L,
        songName = "Track",
        sourceId = sourceId,
        itemKey = "track-1",
    )

    @Test
    fun `offline local copy resolves for its persisted account without a provider call`() {
        val playback = resolveDownloadedPlayback(
            ref = ref,
            identity = sourceId,
            playable = { source, item -> track.takeIf { source == sourceId && item == "track-1" } },
        )

        assertNotNull(playback)
        assertEquals("/downloads/track-1.flac", playback.uri)
        assertEquals(sourceId, playback.sourceId)
        assertEquals("track-1", playback.itemKey)
        assertNull(playback.expiresAtEpochMs)
    }

    @Test
    fun `local copy is denied for another account and when no session is persisted`() {
        assertNull(
            resolveDownloadedPlayback(ref, identity = "source-other") { _, _ -> track },
        )
        assertNull(
            resolveDownloadedPlayback(ref, identity = null) { _, _ -> track },
        )
        assertNull(
            resolveDownloadedPlayback(ref, identity = sourceId) { _, _ -> null },
        )
    }

    @Test
    fun `a fake registration pointing at another source is rejected`() {
        val wrong = track.copy(sourceId = "source-other")
        assertNull(
            resolveDownloadedPlayback(ref, identity = sourceId) { _, _ -> wrong },
        )
    }

    @Test
    fun `download record without explicit source and item identifiers is not visible or playable`() {
        val incomplete = DownloadedTrack(cacheKey = "$sourceId|track-1", location = "/downloads/legacy.mp3")
        assertFalse(incomplete.isValid)
        assertFalse(incomplete.belongsTo(sourceId))
        assertEquals("Track", track.toSongBean().songName)
        assertEquals("track-1", track.toSongBean().data)
        assertEquals(sourceId, track.toSongBean().sourceId)
    }
}
