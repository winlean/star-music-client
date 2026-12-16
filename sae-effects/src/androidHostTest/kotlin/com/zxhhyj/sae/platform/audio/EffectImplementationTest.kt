package com.zxhhyj.sae.platform.audio

import kotlin.math.abs
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EqualizerEffectTest {

    private fun prepared(): EqualizerEffect = EqualizerEffect().apply {
        prepare(EffectContext(sampleRate = 48_000, channels = 2, maxBlockFrames = 256))
    }

    @Test
    fun flatEqualizerIsIdentity() {
        val effect = prepared()
        val buffer = FloatArray(512) { 0.25f }
        effect.process(buffer, frames = 256)
        assertTrue(buffer.all { it == 0.25f })
    }

    @Test
    fun disabledEqualizerIsBypass() {
        val effect = prepared().apply { setEnableEqualizer(false) }
        val buffer = FloatArray(512) { 0.25f }
        effect.process(buffer, frames = 256)
        assertTrue(buffer.all { it == 0.25f })
    }

    @Test
    fun boostingABandChangesTheImpulseResponse() {
        val effect = prepared().apply { setBandLevel(5, 1_200) }
        val buffer = FloatArray(512).apply {
            this[0] = 1f
            this[1] = 1f
        }
        effect.process(buffer, frames = 256)
        assertTrue(buffer.drop(2).any { abs(it) > 1e-6f })
    }

    @Test
    fun exposesTenBandsAndExpectedUnits() {
        val effect = prepared()
        assertEquals(10, effect.getNumberOfBands())
        assertEquals(-1_200..1_200, effect.getBandRange())
        assertEquals(31_000, effect.getBandFreqRange(0).single())
        assertEquals(16_000, effect.getBandFreqRange(9).single() / 1_000)
        effect.setBandLevel(3, 600)
        assertEquals(600, effect.getBandLevel(3))
    }
}

class LimiterEffectTest {

    @Test
    fun disabledLimiterLeavesSamplesUntouched() {
        val limiter = LimiterEffect().apply { enabled = false }
        limiter.prepare(EffectContext(sampleRate = 48_000, channels = 2, maxBlockFrames = 1_024))
        val buffer = FloatArray(2_048) { 0.5f }
        limiter.process(buffer, frames = 1_024)
        assertEquals(0.5f, buffer.first())
    }

    @Test
    fun enabledLimiterKeepsPeaksUnderCeiling() {
        val limiter = LimiterEffect().apply { enabled = true }
        limiter.prepare(EffectContext(sampleRate = 48_000, channels = 2, maxBlockFrames = 1_024))
        assertEquals(0, limiter.latencyFrames)

        val buffer = FloatArray(2_048) { 2f }
        limiter.process(buffer, frames = 1_024)

        val ceiling = 10f.pow(-1f / 20f)
        val peak = buffer.maxOf { abs(it) }
        assertTrue(peak > 0f)
        assertTrue(peak <= ceiling + 1e-4f, "peak=$peak ceiling=$ceiling")
    }
}

class EffectRegistryTest {

    @Test
    fun defaultsRegisterEqualizerAndLimiter() {
        EffectRegistry.registerDefaults()
        val ids = EffectRegistry.descriptors().map { it.id }
        assertTrue("equalizer" in ids)
        assertTrue("limiter" in ids)
        assertTrue(EffectRegistry.create("equalizer") is EqualizerEffect)
        assertTrue(EffectRegistry.create("limiter") is LimiterEffect)
    }
}
