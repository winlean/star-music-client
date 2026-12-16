package com.zxhhyj.sae.platform.audio

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SpatialEffectTest {

    private fun effect(width: Float = 1.35f, crossfeed: Float = 0.12f) =
        SpatialEffect().apply {
            prepare(EffectContext(48_000, 2, 8))
            setParam("width", width)
            setParam("crossfeed", crossfeed)
            enabled = true
        }

    @Test
    fun disabledLeavesStereoUntouched() {
        val effect = SpatialEffect()
        effect.prepare(EffectContext(48_000, 2, 8))
        effect.enabled = false
        val buffer = floatArrayOf(0.5f, -0.25f)
        effect.process(buffer, 1)
        assertEquals(listOf(0.5f, -0.25f), buffer.toList())
    }

    @Test
    fun widerSettingIncreasesSideEnergy() {
        val effect = effect(width = 2f, crossfeed = 0f)
        val buffer = floatArrayOf(0.5f, -0.5f)
        effect.process(buffer, 1)
        assertTrue(abs(buffer[0]) > 0.5f)
        assertTrue(abs(buffer[1]) > 0.5f)
    }

    @Test
    fun fullCrossfeedCollapsesStereoToMono() {
        val effect = effect(width = 1f, crossfeed = 0.5f)
        val buffer = floatArrayOf(1f, -1f)
        effect.process(buffer, 1)
        assertTrue(abs(buffer[0]) < 1e-5f)
        assertTrue(abs(buffer[1]) < 1e-5f)
    }
}
