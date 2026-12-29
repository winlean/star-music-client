package com.zxhhyj.music.ui.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LyricPlaybackClockTest {

    @Test
    fun clockInterpolatesSmoothlyWithoutDriftAndSnapsOnSeekOrPause() {
        val clock = LyricPlaybackClock(resyncThresholdMs = 350L, maxExtrapolationMs = 500L)

        assertEquals(1_000L, clock.updateAnchor(playbackMs = 1_000L, frameNanos = 0L, paused = false))
        assertEquals(1_120L, clock.currentMs(frameNanos = 120_000_000L, paused = false))
        assertEquals(1_260L, clock.currentMs(frameNanos = 260_000_000L, paused = false))

        // 外部进度略低于刚插值出的帧时间时保持单调不回跳，并重置锚点避免累计漂移。
        assertEquals(1_260L, clock.updateAnchor(playbackMs = 1_250L, frameNanos = 260_000_000L, paused = false))
        assertEquals(1_260L, clock.currentMs(frameNanos = 268_000_000L, paused = false))
        assertEquals(1_270L, clock.currentMs(frameNanos = 280_000_000L, paused = false))

        // 停滞超过 maxExtrapolationMs 时封顶。
        assertEquals(1_750L, clock.currentMs(frameNanos = 2_000_000_000L, paused = false))

        assertTrue(clock.exhausted(2_000_000_000L))

        // 前进 seek 与小幅回退 seek 均立即对齐。
        assertEquals(8_000L, clock.updateAnchor(playbackMs = 8_000L, frameNanos = 2_016_000_000L, paused = false))
        assertFalse(clock.exhausted(2_016_000_000L))
        assertEquals(7_900L, clock.updateAnchor(playbackMs = 7_900L, frameNanos = 2_032_000_000L, paused = false))

        // 暂停时冻结在外部进度，不再外推。
        assertEquals(7_950L, clock.updateAnchor(playbackMs = 7_950L, frameNanos = 2_048_000_000L, paused = true))
        assertEquals(7_950L, clock.currentMs(frameNanos = 3_000_000_000L, paused = true))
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
