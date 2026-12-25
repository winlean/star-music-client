package com.zxhhyj.sae.platform.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * WSOLA 时域变速不变调处理器（0.5×..4.0×）。
 *
 * 1.0× 时调用方应直接透传；变速时通过周期 Hann 窗 50% 重叠相加与互相关对齐保持音调自然且幅度恒定。
 * WSOLA time-scale modification preserving pitch across 0.5×..4.0×.
 */
internal class WsolaTempoShifter(
    private val sampleRate: Int,
    private val channels: Int,
) {
    // 40ms 窗口、20ms 合成步进、10ms 搜索范围（保持偶数以便严格满足 COLA）。
    private val synthesisHop = ((sampleRate * 0.020).roundToInt()).coerceIn(128, 4_096)
    private val windowFrames = synthesisHop * 2
    private val seekRange = ((sampleRate * 0.010).roundToInt()).coerceIn(64, synthesisHop)

    private val hann: FloatArray = FloatArray(windowFrames) { index ->
        (0.5 * (1.0 - cos(2.0 * PI * index / windowFrames))).toFloat()
    }

    private var input = FloatArray(max(windowFrames * 8, 8_192) * channels)
    private var inputFrames = 0
    private var nextExpected = 0.0
    private var eof = false

    private val overlapTail = FloatArray(synthesisHop * channels)
    private val expectedRef = FloatArray(synthesisHop * channels)
    private var initialized = false

    private var pendingOut = FloatArray(synthesisHop * 4 * channels)
    private var pendingRead = 0
    private var pendingWrite = 0

    private var readScratch = FloatArray(synthesisHop * 4 * channels)

    /** 累计向解码器消费掉的原始输入帧数（供变速进度计算）。 */
    var consumedInputFrames: Long = 0L
        private set

    fun hasPendingOutput(): Boolean = pendingWrite > pendingRead

    fun reset() {
        inputFrames = 0
        nextExpected = 0.0
        eof = false
        initialized = false
        overlapTail.fill(0f)
        expectedRef.fill(0f)
        pendingRead = 0
        pendingWrite = 0
        consumedInputFrames = 0L
    }

    /**
     * 按 [speed] 产出最多 [maxOutputFrames] 帧交错 PCM 到 [target]。
     * @param readMore 从上游读取原始 PCM 帧到传入数组，返回实际帧数（0 表示 EOF）。
     */
    fun read(
        target: FloatArray,
        maxOutputFrames: Int,
        speed: Float,
        readMore: (buffer: FloatArray, maxFrames: Int) -> Int,
    ): Int {
        val clampedSpeed = speed.coerceIn(MIN_SPEED, MAX_SPEED).toDouble()
        var outFrames = 0
        while (outFrames < maxOutputFrames) {
            if (pendingRead < pendingWrite) {
                val copyFrames = min(maxOutputFrames - outFrames, pendingWrite - pendingRead)
                pendingOut.copyInto(
                    destination = target,
                    destinationOffset = outFrames * channels,
                    startIndex = pendingRead * channels,
                    endIndex = (pendingRead + copyFrames) * channels,
                )
                pendingRead += copyFrames
                outFrames += copyFrames
                if (pendingRead == pendingWrite) {
                    pendingRead = 0
                    pendingWrite = 0
                }
                continue
            }
            if (!produceHop(clampedSpeed, readMore)) break
        }
        return outFrames
    }

    private fun produceHop(
        speed: Double,
        readMore: (buffer: FloatArray, maxFrames: Int) -> Int,
    ): Boolean {
        val analysisHop = synthesisHop * speed
        val minNeeded = (nextExpected.roundToInt() + seekRange + windowFrames).coerceAtLeast(windowFrames + seekRange)
        while (!eof && inputFrames < minNeeded) {
            val want = max(synthesisHop * 2, minNeeded - inputFrames)
            if (readScratch.size < want * channels) readScratch = FloatArray(want * channels)
            val got = readMore(readScratch, want)
            if (got <= 0) {
                eof = true
            } else {
                appendInput(readScratch, got)
            }
        }

        if (inputFrames < windowFrames || (eof && nextExpected.roundToInt() > inputFrames - windowFrames)) {
            // 输入耗尽：先把未输出的残余尾部吐出（若已有重叠尾缓冲，先平滑过渡）。
            if (initialized && inputFrames <= 0) {
                enqueueTail()
                initialized = false
                return pendingWrite > pendingRead
            }
            val start = nextExpected.roundToInt().coerceIn(0, inputFrames)
            val remaining = (inputFrames - start).coerceAtLeast(0)
            if (remaining <= 0) {
                if (initialized) {
                    enqueueTail()
                    initialized = false
                    return true
                }
                return false
            }
            ensurePendingCapacity(remaining)
            for (frame in 0 until remaining) {
                val dst = (pendingWrite + frame) * channels
                val src = (start + frame) * channels
                if (initialized && frame < synthesisHop) {
                    val tailIdx = frame * channels
                    val win = hann[frame]
                    for (ch in 0 until channels) {
                        pendingOut[dst + ch] = overlapTail[tailIdx + ch] + input[src + ch] * win
                    }
                } else {
                    for (ch in 0 until channels) {
                        pendingOut[dst + ch] = input[src + ch]
                    }
                }
            }
            overlapTail.fill(0f)
            pendingWrite += remaining
            consumedInputFrames += inputFrames
            inputFrames = 0
            nextExpected = 0.0
            initialized = false
            return true
        }

        val maxStart = inputFrames - windowFrames
        val expected = nextExpected.roundToInt().coerceIn(0, maxStart)
        val bestStart = if (!initialized) {
            0
        } else {
            findBestOffset(expected, maxStart)
        }

        ensurePendingCapacity(synthesisHop)
        if (!initialized) {
            // 首块直接输出前半窗，并保存后半窗作为重叠基准。
            for (frame in 0 until synthesisHop) {
                val src = (bestStart + frame) * channels
                val dst = (pendingWrite + frame) * channels
                for (ch in 0 until channels) {
                    pendingOut[dst + ch] = input[src + ch]
                }
            }
            pendingWrite += synthesisHop
            initialized = true
        } else {
            for (frame in 0 until synthesisHop) {
                val src = (bestStart + frame) * channels
                val tailIdx = frame * channels
                val dst = (pendingWrite + frame) * channels
                val win = hann[frame]
                for (ch in 0 until channels) {
                    pendingOut[dst + ch] = overlapTail[tailIdx + ch] + input[src + ch] * win
                }
            }
            pendingWrite += synthesisHop
        }

        // 保存本窗口的后半段（加窗作为下一次重叠，未加窗作为波形相关参考）。
        for (frame in 0 until synthesisHop) {
            val src = (bestStart + synthesisHop + frame) * channels
            val tailIdx = frame * channels
            val win = hann[synthesisHop + frame]
            for (ch in 0 until channels) {
                val sample = input[src + ch]
                overlapTail[tailIdx + ch] = sample * win
                expectedRef[tailIdx + ch] = sample
            }
        }

        nextExpected += analysisHop
        // 丢弃已不再可能被 search 窗口访问的历史帧，保持缓冲有界。
        val drop = (nextExpected.roundToInt() - seekRange).coerceIn(0, maxStart)
        if (drop > 0) {
            val remaining = inputFrames - drop
            input.copyInto(input, destinationOffset = 0, startIndex = drop * channels, endIndex = inputFrames * channels)
            inputFrames = remaining
            nextExpected -= drop
            consumedInputFrames += drop
        }
        return true
    }

    private fun findBestOffset(expected: Int, maxStart: Int): Int {
        val lo = max(0, expected - seekRange)
        val hi = min(maxStart, expected + seekRange)
        var best = expected
        var bestScore = Double.NEGATIVE_INFINITY
        val step = if (sampleRate >= 96_000) 4 else 2
        for (candidate in lo..hi step 2) {
            var cross = 0.0
            var energy = 0.0
            var frame = 0
            while (frame < synthesisHop) {
                val refBase = frame * channels
                val candBase = (candidate + frame) * channels
                var refMono = expectedRef[refBase]
                var candMono = input[candBase]
                if (channels >= 2) {
                    refMono = 0.5f * (refMono + expectedRef[refBase + 1])
                    candMono = 0.5f * (candMono + input[candBase + 1])
                }
                cross += (refMono * candMono).toDouble()
                energy += (candMono * candMono).toDouble()
                frame += step
            }
            val score = if (energy > 1e-9) cross / sqrt(energy) else 0.0
            if (score > bestScore) {
                bestScore = score
                best = candidate
            }
        }
        return best
    }

    private fun enqueueTail() {
        ensurePendingCapacity(synthesisHop)
        for (frame in 0 until synthesisHop) {
            val tailIdx = frame * channels
            val dst = (pendingWrite + frame) * channels
            for (ch in 0 until channels) {
                pendingOut[dst + ch] = overlapTail[tailIdx + ch]
            }
        }
        pendingWrite += synthesisHop
        overlapTail.fill(0f)
    }

    private fun appendInput(source: FloatArray, frames: Int) {
        val needed = (inputFrames + frames) * channels
        if (input.size < needed) {
            input = input.copyOf(max(needed, input.size * 2))
        }
        source.copyInto(input, destinationOffset = inputFrames * channels, startIndex = 0, endIndex = frames * channels)
        inputFrames += frames
    }

    private fun ensurePendingCapacity(extraFrames: Int) {
        val needed = (pendingWrite + extraFrames) * channels
        if (pendingOut.size < needed) {
            pendingOut = pendingOut.copyOf(max(needed, pendingOut.size * 2))
        }
    }

    companion object {
        const val MIN_SPEED = 0.5f
        const val MAX_SPEED = 4.0f
    }
}
