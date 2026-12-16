package com.zxhhyj.sae.platform.audio

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PcmMixerTest {

    private val mixer = PcmMixer()

    @Test
    fun mixAddsScaledInputAndClamps() {
        val output = shortArrayOf(1_000, -1_000)
        val mixed = mixer.mixPcm16(shortArrayOf(2_000, -2_000), 2, 0.5f, output, output.size)
        assertEquals(2, mixed)
        assertEquals(listOf(2_000, -2_000), output.map { it.toInt() })

        val loud = shortArrayOf(0, 0)
        mixer.mixPcm16(shortArrayOf(30_000, -30_000), 2, 2f, loud, loud.size)
        assertEquals(listOf(Short.MAX_VALUE.toInt(), Short.MIN_VALUE.toInt()), loud.map { it.toInt() })
    }

    @Test
    fun zeroGainIsNoOp() {
        val output = shortArrayOf(123, -456)
        mixer.mixPcm16(shortArrayOf(10_000, -10_000), 2, 0f, output, output.size)
        assertEquals(listOf(123, -456), output.map { it.toInt() })
    }

    @Test
    fun crossfadeEndpointsMatchSources() {
        val from = shortArrayOf(10_000, -10_000, 20_000, -20_000)
        val to = shortArrayOf(-5_000, 5_000, -15_000, 15_000)
        val start = ShortArray(4)
        mixer.crossfadePcm16(from, to, frameCount = 2, position = 0f, output = start)
        assertEquals(from.map { it.toInt() }, start.map { it.toInt() })

        val end = ShortArray(4)
        mixer.crossfadePcm16(from, to, frameCount = 2, position = 1f, output = end)
        assertEquals(to.map { it.toInt() }, end.map { it.toInt() })

        val middle = ShortArray(4)
        mixer.crossfadePcm16(from, to, frameCount = 2, position = 0.5f, output = middle)
        assertTrue(abs(middle[0].toInt()) <= 10_000)
        assertTrue(abs(middle[1].toInt()) <= 10_000)
    }
}
