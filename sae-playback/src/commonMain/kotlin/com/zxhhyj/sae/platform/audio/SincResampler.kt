package com.zxhhyj.sae.platform.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * 多相 Blackman 窗 Sinc 重采样器（支持 Linear / Sinc 8 / Sinc 16 / Sinc 32）。
 *
 * 采样率相同时调用方直接透传；不同时用预计算多相表完成高质量重采样，下采样时自动降低截止频率防混叠。
 * Polyphase Blackman-windowed sinc resampler with low-pass cutoff scaling for downsampling.
 */
internal class SincResampler(
    val inputRate: Int,
    val outputRate: Int,
    private val channels: Int,
    quality: ResamplerQuality,
) {
    private val quality = quality
    private val taps = quality.taps
    private val halfTaps = taps / 2
    private val phases = PHASES
    private val ratio = inputRate.toDouble() / outputRate.toDouble()
    private val cutoff = minOf(1.0, outputRate.toDouble() / inputRate.toDouble())
    private val table: FloatArray = buildTable(taps, phases, cutoff)

    // 交错输入滑窗；保留足够的左右上下文抽头，块间无缝衔接。
    private var input = FloatArray(0)
    private var readScratch = FloatArray(0)
    private var inputFrames = 0
    private var position = 0.0 // 下一个输出帧在 input 中的小数帧位置（相对 input[0]）
    private var eof = false

    fun reset() {
        inputFrames = 0
        position = 0.0
        eof = false
    }

    /**
     * 读取最多 [maxOutputFrames] 帧重采样后的交错 PCM 到 [target]。
     * @param readMore 从上游解码器拉取原始帧到传入缓冲，返回实际读到的帧数（0 表示 EOF）。
     */
    fun read(
        target: FloatArray,
        maxOutputFrames: Int,
        readMore: (buffer: FloatArray, maxFrames: Int) -> Int,
    ): Int {
        if (maxOutputFrames <= 0) return 0
        var produced = 0
        while (produced < maxOutputFrames) {
            val baseIndex = floor(position).toInt()
            val requiredEnd = baseIndex + halfTaps + 1
            if (!eof && inputFrames < requiredEnd) {
                val need = maxOf(CHUNK_FRAMES, requiredEnd - inputFrames)
                if (readScratch.size < need * channels) readScratch = FloatArray(need * channels)
                val got = readMore(readScratch, need)
                if (got <= 0) {
                    eof = true
                } else {
                    appendInput(readScratch, got)
                }
                continue
            }
            if (eof && baseIndex >= inputFrames) break

            val frac = position - baseIndex
            val phaseIndex = (frac * phases).toInt().coerceIn(0, phases - 1)
            val outBase = produced * channels
            if (quality == ResamplerQuality.LINEAR) {
                val i0 = baseIndex.coerceIn(0, (inputFrames - 1).coerceAtLeast(0))
                val i1 = (baseIndex + 1).coerceIn(0, (inputFrames - 1).coerceAtLeast(0))
                val f = frac.toFloat()
                val invF = 1f - f
                val s0 = i0 * channels
                val s1 = i1 * channels
                for (ch in 0 until channels) {
                    target[outBase + ch] = input[s0 + ch] * invF + input[s1 + ch] * f
                }
            } else {
                val tableOffset = phaseIndex * taps
                for (ch in 0 until channels) {
                    var sum = 0f
                    var weightSum = 0f
                    var clipped = false
                    for (t in 0 until taps) {
                        val srcIndex = (baseIndex - halfTaps + 1 + t)
                        if (srcIndex in 0 until inputFrames) {
                            val weight = table[tableOffset + t]
                            sum += input[srcIndex * channels + ch] * weight
                            weightSum += weight
                        } else {
                            clipped = true
                        }
                    }
                    target[outBase + ch] = if (clipped && weightSum > 1e-6f) sum / weightSum else sum
                }
            }
            produced++
            position += ratio
            compactIfNeeded()
        }
        return produced
    }

    private fun appendInput(source: FloatArray, frames: Int) {
        val neededSamples = (inputFrames + frames) * channels
        if (input.size < neededSamples) {
            val newCapacity = maxOf(neededSamples, input.size * 2, CHUNK_FRAMES * channels * 2)
            input = input.copyOf(newCapacity)
        }
        source.copyInto(input, destinationOffset = inputFrames * channels, startIndex = 0, endIndex = frames * channels)
        inputFrames += frames
    }

    private fun compactIfNeeded() {
        val keepFrom = (floor(position).toInt() - halfTaps - 1).coerceAtLeast(0)
        if (keepFrom < COMPACT_THRESHOLD_FRAMES) return
        val remainingFrames = (inputFrames - keepFrom).coerceAtLeast(0)
        if (remainingFrames > 0) {
            input.copyInto(input, destinationOffset = 0, startIndex = keepFrom * channels, endIndex = inputFrames * channels)
        }
        inputFrames = remainingFrames
        position -= keepFrom
    }

    companion object {
        private const val PHASES = 256
        private const val CHUNK_FRAMES = 1_024
        private const val COMPACT_THRESHOLD_FRAMES = 1_024

        private fun buildTable(taps: Int, phases: Int, cutoff: Double): FloatArray {
            if (taps <= 2) return FloatArray(0)
            val half = taps / 2
            val table = FloatArray(phases * taps)
            for (phase in 0 until phases) {
                val frac = phase.toDouble() / phases.toDouble()
                var sum = 0.0
                val rowOffset = phase * taps
                for (t in 0 until taps) {
                    val x = (t - half + 1) - frac
                    val u = (t + 0.5 - frac) / taps.toDouble()
                    val window = if (u in 0.0..1.0) {
                        0.42 - 0.5 * cos(2.0 * PI * u) + 0.08 * cos(4.0 * PI * u)
                    } else {
                        0.0
                    }
                    val sx = x * cutoff
                    val sinc = if (kotlin.math.abs(sx) < 1e-8) 1.0 else sin(PI * sx) / (PI * sx)
                    val coeff = sinc * cutoff * window
                    table[rowOffset + t] = coeff.toFloat()
                    sum += coeff
                }
                // 每相位归一化，确保直流增益恒等于 1。
                if (sum != 0.0) {
                    val inv = (1.0 / sum).toFloat()
                    for (t in 0 until taps) {
                        table[rowOffset + t] *= inv
                    }
                }
            }
            return table
        }
    }
}
