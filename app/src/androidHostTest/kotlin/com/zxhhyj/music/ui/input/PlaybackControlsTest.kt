package com.zxhhyj.music.ui.input

import com.zxhhyj.sae.domain.model.playback.PlayMode
import kotlin.test.Test
import kotlin.test.assertEquals

class PlaybackControlsTest {
    @Test
    fun seekClampAndPlayModeCycleWorkAsExpected() {
        assertEquals(0, seekTargetMs(2_000, -5_000, 60_000))
        assertEquals(60_000, seekTargetMs(58_000, 5_000, 60_000))
        assertEquals(20_000, seekTargetMs(10_000, 10_000, 60_000))
        assertEquals(0, seekTargetMs(10_000, 5_000, 0))

        assertEquals(PlayMode.RANDOM, nextPlayMode(PlayMode.LIST_LOOP))
        assertEquals(PlayMode.SINGLE_LOOP, nextPlayMode(PlayMode.RANDOM))
        assertEquals(PlayMode.LIST_LOOP, nextPlayMode(PlayMode.SINGLE_LOOP))

        assertEquals(0.90f, steppedVolume(0.85f, VOLUME_STEP), 0.0001f)
        assertEquals(1.0f, steppedVolume(0.98f, VOLUME_STEP), 0.0001f)
        assertEquals(0.0f, steppedVolume(0.02f, -VOLUME_STEP), 0.0001f)
    }
}
