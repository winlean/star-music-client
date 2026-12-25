package com.zxhhyj.music.ui.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LyricMotionTest {

    @Test
    fun autoFollowAlphaTapersByDistance() {
        val active = lyricLineTargetAlpha(distance = 0, active = true, browsing = false)
        val near = lyricLineTargetAlpha(distance = 1, active = false, browsing = false)
        val mid = lyricLineTargetAlpha(distance = 2, active = false, browsing = false)
        val far = lyricLineTargetAlpha(distance = 4, active = false, browsing = false)
        assertEquals(1f, active)
        assertTrue(active > near)
        assertTrue(near > mid)
        assertTrue(mid > far)
        assertTrue(far > 0f)
    }

    @Test
    fun browsingRaisesNonActiveLineClarity() {
        val farAuto = lyricLineTargetAlpha(distance = 3, active = false, browsing = false)
        val farBrowsing = lyricLineTargetAlpha(distance = 3, active = false, browsing = true)
        assertTrue(farBrowsing > farAuto)
        assertEquals(1f, lyricLineTargetAlpha(distance = 0, active = true, browsing = true))
    }

    @Test
    fun scaleEmphasizesActiveLineAndTapersFarLines() {
        val active = lyricLineTargetScale(distance = 0, active = true, browsing = false)
        val near = lyricLineTargetScale(distance = 1, active = false, browsing = false)
        val far = lyricLineTargetScale(distance = 3, active = false, browsing = false)
        assertTrue(active > near)
        assertTrue(near > far)
        assertEquals(1f, lyricLineTargetScale(distance = 3, active = false, browsing = true))
    }

    @Test
    fun seekHoldKeepsClickedLineUntilPlaybackCatchesUp() {
        val hold = LyricSeekHold()
        hold.request(index = 40, timeMs = 150_000L, currentPlaybackIndex = 5)

        // 异步 seek 尚未生效前，继续锁定在用户点击的目标行与时间
        assertEquals(40, hold.resolveDisplayIndex(playbackIndex = 5))
        assertEquals(150_000L, hold.resolveDisplayTimeMs(playbackTimeMs = 20_050L))
        assertFalse(hold.isSettled(playbackIndex = 5, playbackTimeMs = 20_050L))

        // 命中时间容差或切到目标行时立即释放
        assertTrue(hold.isSettled(playbackIndex = 39, playbackTimeMs = 149_920L))
        assertTrue(hold.isSettled(playbackIndex = 40, playbackTimeMs = 150_300L))

        hold.clear()
        assertEquals(5, hold.resolveDisplayIndex(playbackIndex = 5))
        assertEquals(20_050L, hold.resolveDisplayTimeMs(playbackTimeMs = 20_050L))
    }

    @Test
    fun seekHoldWaitsForTimeMatchWhenReplayingCurrentLine() {
        val hold = LyricSeekHold()
        hold.request(index = 5, timeMs = 20_000L, currentPlaybackIndex = 5)

        // 点击当前行重播该句时，不能因为行号相同就立刻放行旧时间
        assertFalse(hold.isSettled(playbackIndex = 5, playbackTimeMs = 24_000L))
        assertTrue(hold.isSettled(playbackIndex = 5, playbackTimeMs = 20_080L))
    }
}
