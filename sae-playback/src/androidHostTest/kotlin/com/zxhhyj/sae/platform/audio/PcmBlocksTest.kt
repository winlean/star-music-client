package com.zxhhyj.sae.platform.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PcmBlocksTest {

    @Test
    fun f32RampAccumulatesIntoOutputAndReturnsTheNextGain() {
        val input = floatArrayOf(0.5f, -0.5f, 0.5f, -0.5f)
        val output = FloatArray(4) { 1f }

        val next = mixF32Ramp(input, input.size, channels = 2, output = output, startGain = 0f, targetGain = 1f, stepPerFrame = 0.25f)

        assertEquals(1f, output[0], 1e-6f)
        assertEquals(1f, output[1], 1e-6f)
        assertEquals(1.125f, output[2], 1e-6f)
        assertEquals(0.875f, output[3], 1e-6f)
        assertEquals(0.5f, next, 1e-6f)
    }

    @Test
    fun f32RampClampsAtTheTargetGain() {
        val output = FloatArray(4) { 0f }
        val next = mixF32Ramp(floatArrayOf(1f, 1f, 1f, 1f), 4, channels = 2, output = output, startGain = 0.9f, targetGain = 1f, stepPerFrame = 0.25f)

        // 第 1 帧整帧都用起点增益，第 2 帧被 target 截断为 1。 / Frame 1 keeps the start gain; frame 2 clamps at the target.
        assertEquals(0.9f, output[0], 1e-6f)
        assertEquals(0.9f, output[1], 1e-6f)
        assertEquals(1f, output[2], 1e-6f)
        assertEquals(1f, output[3], 1e-6f)
        assertEquals(1f, next, 1e-6f)
    }

    @Test
    fun f32RampRejectsAStepThatPointsAwayFromItsTarget() {
        assertFailsWith<IllegalArgumentException> {
            mixF32Ramp(FloatArray(2), 2, channels = 2, output = FloatArray(2), startGain = 0f, targetGain = 1f, stepPerFrame = -0.1f)
        }
    }

    @Test
    fun pcmRampAccumulatesS16SamplesDirectlyIntoTheFloatMix() {
        val input = shortArrayOf(16_384, -16_384, 8_192, -8_192)
        val output = FloatArray(4) { 0f }

        val next = mixPcmRamp(input, 4, channels = 2, output = output, startGain = 0.5f, targetGain = 0.5f, stepPerFrame = 0f)

        assertEquals(listOf(8_192f, -8_192f, 4_096f, -4_096f), output.toList())
        assertEquals(0.5f, next, 1e-6f)
    }
}
