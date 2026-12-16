package com.zxhhyj.sae.platform.audio

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertContentEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EffectChainTest {

    private class GainEffect(private val gain: Float) : PcmEffect {
        override val id: String = "gain"
        override val params: List<EffectParam> = emptyList()
        override var enabled: Boolean = true
        var processCount: Int = 0

        override fun prepare(context: EffectContext) = Unit

        override fun process(buffer: FloatArray, frames: Int) {
            processCount += 1
            for (index in 0 until frames * 2) {
                buffer[index] *= gain
            }
        }

        override fun setParam(key: String, value: Float) = Unit
    }

    @Test
    fun emptyChainLeavesPcm16Untouched() {
        val buffer = shortArrayOf(16_384, -16_384, 8_192, -8_192)
        EffectChain.EMPTY.processPcm16(buffer, buffer.size, channels = 2)
        assertEquals(listOf(16_384, -16_384, 8_192, -8_192), buffer.map { it.toInt() })
    }

    @Test
    fun chainProcessesInterleavedStereoPcm16() {
        val effect = GainEffect(0.5f)
        val chain = EffectChain().withEffect(effect)
        chain.prepare(EffectContext(sampleRate = 44_100, channels = 2, maxBlockFrames = 4))

        val buffer = shortArrayOf(16_384, -16_384, 8_192, -8_192)
        chain.processPcm16(buffer, buffer.size, channels = 2)

        assertTrue(abs(buffer[0].toInt() - 8_192) <= 1, "left channel was ${buffer[0]}")
        assertTrue(abs(buffer[1].toInt() + 8_192) <= 1, "right channel was ${buffer[1]}")
        assertTrue(abs(buffer[2].toInt() - 4_096) <= 1, "left channel was ${buffer[2]}")
        assertTrue(abs(buffer[3].toInt() + 4_096) <= 1, "right channel was ${buffer[3]}")
        assertEquals(1, effect.processCount)
    }

    @Test
    fun identityEffectPreservesPcm16Exactly() {
        val chain = EffectChain().withEffect(GainEffect(1f))
        chain.prepare(EffectContext(sampleRate = 44_100, channels = 2, maxBlockFrames = 4))

        val buffer = shortArrayOf(Short.MIN_VALUE, Short.MAX_VALUE, -12_345, 12_345)
        val expected = buffer.copyOf()
        chain.processPcm16(buffer, buffer.size, channels = 2)

        assertContentEquals(expected, buffer)
    }

    @Test
    fun disabledEffectIsSkipped() {
        val effect = GainEffect(0.5f).apply { enabled = false }
        val chain = EffectChain().withEffect(effect)
        chain.prepare(EffectContext(sampleRate = 44_100, channels = 2, maxBlockFrames = 4))

        chain.process(FloatArray(4), frames = 2)

        assertEquals(0, effect.processCount)
    }

    @Test
    fun unknownConfigsAreIgnored() {
        val chain = EffectChain.fromConfigs(listOf(EffectConfig(id = "missing")))
        assertTrue(chain.isEmpty)
        assertFalse(chain.latencyFrames > 0)
    }
}
