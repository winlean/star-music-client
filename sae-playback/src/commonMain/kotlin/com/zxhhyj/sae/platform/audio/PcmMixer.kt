package com.zxhhyj.sae.platform.audio

import kotlin.math.roundToInt

/**
 * 轻量 PCM 混音器：把多路 s16 交错 PCM 按增益累加到同一输出缓冲。
 * Lightweight PCM mixer that accumulates multiple interleaved s16 inputs into one output buffer.
 *
 * 只负责“相加”，不做重采样、时间对齐或设备管理；这些留在播放器 / DSP 层。
 * It only sums; resampling, timing alignment and device management stay in the player/DSP layer.
 */
class PcmMixer {

    /**
     * 将 [input] 的前 [inputCount] 个 short 以 [gain] 混入 [output]。
     * Mix the first [inputCount] shorts of [input] into [output] with [gain].
     *
     * @return 实际写入的 short 数。 / Number of shorts actually mixed.
     */
    fun mixPcm16(
        input: ShortArray,
        inputCount: Int,
        gain: Float,
        output: ShortArray,
        outputCount: Int,
    ): Int {
        val count = minOf(inputCount, outputCount, input.size, output.size)
        if (count <= 0 || gain == 0f) return 0
        for (index in 0 until count) {
            val mixed = output[index] + input[index] * gain
            output[index] = mixed.roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return count
    }

    /** 两个等长缓冲的等功率交叉淡化。 / Equal-power crossfade between two equal-length buffers. */
    fun crossfadePcm16(
        from: ShortArray,
        to: ShortArray,
        frameCount: Int,
        position: Float,
        output: ShortArray,
    ) {
        val frames = frameCount.coerceAtMost(minOf(from.size, to.size, output.size) / CHANNELS)
        val t = position.coerceIn(0f, 1f)
        val fromGain = kotlin.math.cos(t * kotlin.math.PI.toFloat() / 2f)
        val toGain = kotlin.math.sin(t * kotlin.math.PI.toFloat() / 2f)
        for (frame in 0 until frames) {
            val base = frame * CHANNELS
            for (channel in 0 until CHANNELS) {
                val index = base + channel
                val mixed = from[index] * fromGain + to[index] * toGain
                output[index] = mixed.roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }
        }
    }

    private companion object {
        const val CHANNELS = 2
    }
}
