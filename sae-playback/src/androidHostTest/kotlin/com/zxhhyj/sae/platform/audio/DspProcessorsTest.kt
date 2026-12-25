package com.zxhhyj.sae.platform.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DspProcessorsTest {

    @Test
    fun sincResamplerPreservesDcGainAndRateRatio() {
        for (quality in ResamplerQuality.entries) {
            val inputFrames = 4_410
            val channels = 2
            val resampler = SincResampler(44_100, 96_000, channels, quality)
            val output = readAllResampled(resampler, inputFrames, channels) { _, idx ->
                if (idx % channels == 0) 0.5f else -0.25f
            }
            val outFrames = output.size / channels
            val expectedFrames = inputFrames * 96_000 / 44_100
            assertTrue(abs(outFrames - expectedFrames) <= 4, "${quality.name}: got $outFrames, expected ~$expectedFrames")

            // 跳过首尾抽头过渡区，验证直流增益保持为 1。
            val margin = quality.taps * 4
            for (frame in margin until outFrames - margin) {
                assertEquals(0.5f, output[frame * channels], 0.01f, "${quality.name} L@$frame")
                assertEquals(-0.25f, output[frame * channels + 1], 0.01f, "${quality.name} R@$frame")
            }

            // reset() 后能重新产出一致长度。
            resampler.reset()
            val replay = readAllResampled(resampler, 1_000, channels) { _, _ -> 0.2f }
            val replayExpected = 1_000 * 96_000 / 44_100
            assertTrue(abs(replay.size / channels - replayExpected) <= 4, "${quality.name} after reset")
        }

        // 下采样长度比例校验。
        val down = SincResampler(96_000, 48_000, 2, ResamplerQuality.SINC_16)
        val downOut = readAllResampled(down, 4_000, 2) { _, _ -> 0.3f }
        assertTrue(abs(downOut.size / 2 - 2_000) <= 4, "Downsample got ${downOut.size / 2}")
    }

    @Test
    fun wsolaTempoShifterScalesDurationAndKeepsSignalBounded() {
        val sampleRate = 48_000
        val channels = 2
        val inputFrames = sampleRate // 1s

        val slow = WsolaTempoShifter(sampleRate, channels)
        val slowOut = readAllTempo(slow, inputFrames, channels, speed = 0.5f, sampleRate)
        val slowFrames = slowOut.size / channels
        assertTrue(slowFrames in (inputFrames * 1.85).toInt()..(inputFrames * 2.15).toInt(), "0.5x got $slowFrames")
        assertTrue(slowOut.all { it.isFinite() && abs(it) <= 1.2f })

        val fast = WsolaTempoShifter(sampleRate, channels)
        val fastOut = readAllTempo(fast, inputFrames, channels, speed = 2.0f, sampleRate)
        val fastFrames = fastOut.size / channels
        assertTrue(fastFrames in (inputFrames * 0.42).toInt()..(inputFrames * 0.58).toInt(), "2.0x got $fastFrames")
        assertTrue(fastOut.all { it.isFinite() && abs(it) <= 1.2f })

        fast.reset()
        val afterReset = readAllTempo(fast, inputFrames / 2, channels, speed = 1.0f, sampleRate)
        val resetFrames = afterReset.size / channels
        assertTrue(resetFrames in (inputFrames * 0.42).toInt()..(inputFrames * 0.58).toInt(), "reset got $resetFrames")
    }

    private fun readAllResampled(
        resampler: SincResampler,
        totalInputFrames: Int,
        channels: Int,
        sampleAt: (frame: Int, sampleIndex: Int) -> Float,
    ): FloatArray {
        var cursor = 0
        val out = ArrayList<Float>()
        val chunk = FloatArray(512 * channels)
        while (true) {
            val got = resampler.read(chunk, 512) { buffer, maxFrames ->
                val count = minOf(maxFrames, totalInputFrames - cursor)
                for (f in 0 until count) {
                    val frame = cursor + f
                    for (ch in 0 until channels) {
                        val idx = f * channels + ch
                        buffer[idx] = sampleAt(frame, idx)
                    }
                }
                cursor += count
                count
            }
            if (got <= 0) break
            for (i in 0 until got * channels) out.add(chunk[i])
        }
        return out.toFloatArray()
    }

    private fun readAllTempo(
        shifter: WsolaTempoShifter,
        totalInputFrames: Int,
        channels: Int,
        speed: Float,
        sampleRate: Int,
    ): FloatArray {
        var cursor = 0
        val out = ArrayList<Float>()
        val chunk = FloatArray(1_024 * channels)
        while (true) {
            val got = shifter.read(chunk, 1_024, speed) { buffer, maxFrames ->
                val count = minOf(maxFrames, totalInputFrames - cursor)
                for (f in 0 until count) {
                    val t = (cursor + f).toDouble() / sampleRate
                    val sample = (0.5 * sin(2.0 * PI * 440.0 * t)).toFloat()
                    for (ch in 0 until channels) {
                        buffer[f * channels + ch] = sample
                    }
                }
                cursor += count
                count
            }
            if (got <= 0) break
            for (i in 0 until got * channels) out.add(chunk[i])
        }
        return out.toFloatArray()
    }
}
