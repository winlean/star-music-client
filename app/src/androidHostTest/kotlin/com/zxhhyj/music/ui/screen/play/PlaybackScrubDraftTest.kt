package com.zxhhyj.music.ui.screen.play

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlaybackScrubDraftTest {
    private val track = PlaybackScrubTrack(PlaybackSongKey("local", "/music/song.flac"), 0)

    @Test
    fun onlyLastPreviewCommitsAndCanBeConsumedOnce() {
        val draft = PlaybackScrubDraft(track)
        draft.preview(0.25f)
        draft.preview(0.75f)
        assertEquals(0.75f, draft.fraction)
        assertEquals(3_000, draft.finish(track, durationMs = 4_000, enabled = true))
        assertNull(draft.fraction)
        assertEquals(0.75f, draft.heldFraction)
        assertNull(draft.finish(track, durationMs = 4_000, enabled = true))
        assertNull(draft.heldFraction)
    }

    @Test
    fun releaseHoldOnlyClearsMatchingTarget() {
        val draft = PlaybackScrubDraft(track)
        draft.preview(0.75f)
        assertEquals(3_000, draft.finish(track, durationMs = 4_000, enabled = true))

        draft.releaseHold(0.25f)
        assertEquals(0.75f, draft.heldFraction)
        draft.releaseHold(0.75f)
        assertNull(draft.heldFraction)

        draft.preview(0.5f)
        assertEquals(2_000, draft.finish(track, durationMs = 4_000, enabled = true))
        draft.preview(0.25f)
        assertNull(draft.heldFraction)
        assertEquals(0.25f, draft.fraction)
    }

    @Test
    fun switchingSourceOrQueueOccurrenceDiscardsDraft() {
        val draft = PlaybackScrubDraft(track)
        draft.preview(0.5f)
        assertNull(draft.finish(track.copy(song = track.song.copy(sourceId = "other")), 5_000, enabled = true))
        assertNull(draft.fraction)

        draft.preview(0.5f)
        assertNull(draft.finish(track.copy(index = 1), 5_000, enabled = true))
        assertNull(draft.fraction)
    }

    @Test
    fun disabledControlsAndMissingDurationDoNotSeek() {
        val draft = PlaybackScrubDraft(track)
        draft.preview(0.5f)
        assertNull(draft.finish(track, 5_000, enabled = false))
        assertNull(draft.fraction)

        draft.preview(0.5f)
        assertNull(draft.finish(track, 0, enabled = true))
        assertNull(draft.fraction)
    }

    @Test
    fun disposedDraftCannotBeRevivedByOldGestureCallbacks() {
        val draft = PlaybackScrubDraft(track)
        draft.preview(0.5f)
        draft.dispose()
        draft.preview(0.75f)
        assertNull(draft.finish(track, 2_000, enabled = true))
    }

    @Test
    fun positionIsClampedAndNonFiniteInputIsIgnored() {
        val draft = PlaybackScrubDraft(track)
        draft.preview(Float.NaN)
        assertNull(draft.finish(track, 4_000, enabled = true))
        draft.preview(-0.5f)
        assertEquals(0, draft.finish(track, 4_000, enabled = true))
        draft.preview(1.5f)
        assertEquals(Int.MAX_VALUE, draft.finish(track, Int.MAX_VALUE, enabled = true))
    }
}
